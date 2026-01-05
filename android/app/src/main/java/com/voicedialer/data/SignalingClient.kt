package com.voicedialer.data

import android.util.Log
import com.google.gson.Gson
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.min

data class SignalingMessage(
    val type: String,
    val callId: String? = null,
    val from: String? = null,
    val to: String? = null,
    val payload: Any? = null,
    val sdp: String? = null,
    val candidate: Map<String, Any>? = null, // simplified ICE candidate
    val reason: String? = null,
    val displayName: String? = null,
    val deviceTokenFcm: String? = null
)

class SignalingClient(
    private val userManager: UserManager
) {
    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(30, TimeUnit.SECONDS)
        .build()

    private var webSocket: WebSocket? = null
    private val gson = Gson()

    private val _events = Channel<SignalingMessage>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private val _state = MutableStateFlow("Disconnected")
    val state = _state.asStateFlow()
    
    private var reconnectAttempts = 0
    private val maxReconnectAttempts = 10
    private var isReconnecting = false
    private var shouldReconnect = true
    private val scope = CoroutineScope(Dispatchers.IO)
    private val pendingMessages = mutableListOf<SignalingMessage>()

    fun connect() {
        if (webSocket != null) {
            Log.d("SignalingClient", "Already connected or connecting")
            return
        }
        
        reconnectAttempts = 0
        shouldReconnect = true
        attemptConnection()
    }
    
    private fun attemptConnection() {
        val url = userManager.getSignalingUrl()
        Log.d("SignalingClient", "Attempting connection to $url")
        val request = Request.Builder()
            .url(url) 
            .build()
        
        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.d("SignalingClient", "Connected")
                _state.value = "Connected"
                reconnectAttempts = 0
                isReconnecting = false
                
                send(SignalingMessage(
                    type = "HELLO",
                    from = userManager.getUserId(),
                    displayName = userManager.getDisplayName(),
                    deviceTokenFcm = userManager.getFcmToken()
                ))
                
                // Flush pending messages
                synchronized(pendingMessages) {
                    pendingMessages.forEach { msg ->
                        Log.d("SignalingClient", "Re-sending queued message: ${msg.type}")
                        val json = gson.toJson(msg)
                        webSocket.send(json)
                    }
                    pendingMessages.clear()
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                Log.d("SignalingClient", "Received: $text")
                try {
                    val message = gson.fromJson(text, SignalingMessage::class.java)
                    _events.trySend(message)
                } catch (e: Exception) {
                    Log.e("SignalingClient", "Json parse error", e)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                Log.d("SignalingClient", "Closed: $reason")
                _state.value = "Disconnected"
                if (this@SignalingClient.webSocket === webSocket) {
                    this@SignalingClient.webSocket = null
                }
                scheduleReconnect()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.e("SignalingClient", "Connection failed: ${t.message}")
                _state.value = "Connecting..."
                if (this@SignalingClient.webSocket === webSocket) {
                    this@SignalingClient.webSocket = null
                }
                scheduleReconnect()
            }
        })
    }
    
    private fun scheduleReconnect() {
        if (!shouldReconnect || isReconnecting) return
        
        if (reconnectAttempts >= maxReconnectAttempts) {
            Log.e("SignalingClient", "Max reconnect attempts reached")
            _state.value = "Error: Failed to connect"
            return
        }
        
        isReconnecting = true
        reconnectAttempts++
        
        // Exponential backoff: 1s, 2s, 4s, 8s, max 30s
        val delayMs = min(1000L * (1 shl (reconnectAttempts - 1)), 30000L)
        Log.d("SignalingClient", "Reconnecting in ${delayMs}ms (attempt $reconnectAttempts)")
        
        scope.launch {
            delay(delayMs)
            isReconnecting = false
            attemptConnection()
        }
    }

    fun send(message: SignalingMessage) {
        val json = gson.toJson(message)
        val socket = webSocket
        if (socket != null && _state.value == "Connected") {
            Log.d("SignalingClient", "Sending: $json")
            socket.send(json)
        } else {
            Log.d("SignalingClient", "Queueing message: ${message.type}")
            synchronized(pendingMessages) {
                pendingMessages.add(message)
            }
        }
    }

    fun disconnect() {
        shouldReconnect = false
        webSocket?.close(1000, "User disconnected")
        webSocket = null
    }
    
    fun forceReconnect() {
        disconnect()
        reconnectAttempts = 0
        connect()
    }
}
