package com.voicedialer

import android.os.Bundle
import android.os.Build
import android.content.Intent
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.voicedialer.ui.screens.HomeScreen
import com.voicedialer.ui.screens.CallScreen
import com.voicedialer.ui.theme.VoiceDialerTheme
import androidx.compose.material3.ButtonDefaults  
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.content.Context
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.core.app.ActivityCompat
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.compose.material3.*

class MainActivity : ComponentActivity() {
    private lateinit var userManager: com.voicedialer.data.UserManager
    private lateinit var signalingClient: com.voicedialer.data.SignalingClient
    private lateinit var webRtcClient: com.voicedialer.webrtc.WebRtcClient
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    
    // For handling intents in Composable
    private var pendingIntentData by mutableStateOf<com.voicedialer.data.SignalingMessage?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        userManager = com.voicedialer.data.UserManager(this)
        signalingClient = com.voicedialer.data.SignalingClient(userManager)
        webRtcClient = com.voicedialer.webrtc.WebRtcClient(this, signalingClient)
        
        checkPermissions()
        
        // Fetch FCM token
        com.google.firebase.messaging.FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            if (task.isSuccessful) {
                val token = task.result
                Log.d("MainActivity", "FCM Token: $token")
                userManager.setFcmToken(token)
                
                // If already connected, update the token on the server
                if (signalingClient.state.value == "Connected") {
                    signalingClient.send(com.voicedialer.data.SignalingMessage(
                        type = "HELLO",
                        from = userManager.getUserId(),
                        displayName = userManager.getDisplayName(),
                        deviceTokenFcm = token
                    ))
                } else {
                    signalingClient.connect()
                }
            } else {
                Log.w("MainActivity", "Fetching FCM registration token failed", task.exception)
                signalingClient.connect() // Connect anyway
            }
        }
        
        setContent {
            val connectionState by signalingClient.state.collectAsState(initial = "Disconnected")
            
            VoiceDialerTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    VoiceDialerApp(
                        userManager = userManager,
                        signalingClient = signalingClient,
                        webRtcClient = webRtcClient,
                        database = com.voicedialer.data.AppDatabase.getDatabase(this@MainActivity),
                        connectionState = connectionState,
                        intentData = pendingIntentData,
                        onIntentProcessed = { pendingIntentData = null }
                    )
                }
            }
        }
        
        registerNetworkCallback()
        
        // Handle starting intent
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val action = intent?.action
        val type = intent?.getStringExtra("EXTRA_TYPE")
        
        if (type == "INCOMING_CALL" || action == com.voicedialer.service.CallService.ACTION_ACCEPT_CALL) {
            val callId = intent?.getStringExtra(com.voicedialer.service.CallService.EXTRA_CALL_ID)
            val fromName = intent?.getStringExtra(com.voicedialer.service.CallService.EXTRA_FROM_NAME)
            val fromId = intent?.getStringExtra(com.voicedialer.service.CallService.EXTRA_FROM_ID)
            
            Log.d("MainActivity", "Handling call intent: action=$action, $callId from $fromName ($fromId)")
            
            if (action == com.voicedialer.service.CallService.ACTION_ACCEPT_CALL) {
                // Directly trigger acceptance logic if coming from "Accept" button
                pendingIntentData = com.voicedialer.data.SignalingMessage(
                    type = "ACCEPT_AND_NAVIGATE", // Special type to trigger immediate accept
                    callId = callId,
                    from = fromId,
                    displayName = fromName
                )
            } else {
                pendingIntentData = com.voicedialer.data.SignalingMessage(
                    type = "INCOMING_CALL",
                    callId = callId,
                    from = fromId,
                    displayName = fromName
                )
            }
            
            android.widget.Toast.makeText(this, "Call Intent Received", android.widget.Toast.LENGTH_SHORT).show()
        } else if (type != null) {
            Log.d("MainActivity", "Received other intent type: $type")
        }
    }

    private fun checkPermissions() {
        val permissionsList = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.MODIFY_AUDIO_SETTINGS
        )
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionsList.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        
        val missingPermissions = permissionsList.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missingPermissions.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missingPermissions.toTypedArray(), 101)
        }
    }
    
    private fun registerNetworkCallback() {
        val connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        
        networkCallback = object : ConnectivityManager.NetworkCallback() {
            private var isFirstCallback = true
            
            override fun onAvailable(network: Network) {
                Log.d("MainActivity", "Network available (first=$isFirstCallback)")
                if (isFirstCallback) {
                    isFirstCallback = false
                    // Optionally just ensure connected, don't force kill
                    signalingClient.connect() 
                } else {
                    Log.d("MainActivity", "Network change detected, triggering reconnect")
                    signalingClient.forceReconnect()
                }
            }
            
            override fun onLost(network: Network) {
                Log.d("MainActivity", "Network lost")
            }
        }
        
        val networkRequest = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
            
        connectivityManager.registerNetworkCallback(networkRequest, networkCallback!!)
    }
    
    override fun onDestroy() {
        super.onDestroy()
        
        // Unregister network callback
        networkCallback?.let {
            val connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            connectivityManager.unregisterNetworkCallback(it)
        }
        
        signalingClient.disconnect()
        webRtcClient.endCall()
    }
}

@Composable
fun VoiceDialerApp(
    userManager: com.voicedialer.data.UserManager,
    signalingClient: com.voicedialer.data.SignalingClient,
    webRtcClient: com.voicedialer.webrtc.WebRtcClient,
    database: com.voicedialer.data.AppDatabase,
    connectionState: String,
    intentData: com.voicedialer.data.SignalingMessage? = null,
    onIntentProcessed: () -> Unit = {}
) {
    val navController = rememberNavController()
    var incomingCallData by remember { mutableStateOf<com.voicedialer.data.SignalingMessage?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    
    // Track call timing for history
    var callStartTime by remember { mutableStateOf<Long?>(null) }
    var currentRemoteUserId by remember { mutableStateOf<String?>(null) }
    var currentRemoteDisplayName by remember { mutableStateOf<String?>(null) }
    var currentCallDirection by remember { mutableStateOf<String>("OUTGOING") }
    
    // Handle intent data
    LaunchedEffect(intentData) {
        if (intentData != null) {
            Log.d("MainActivity", "Processing intentData: ${intentData.type} from ${intentData.from}")
            currentRemoteUserId = intentData.from
            currentRemoteDisplayName = intentData.displayName
            currentCallDirection = "INCOMING"
            callStartTime = System.currentTimeMillis()
            
            if (intentData.type == "ACCEPT_AND_NAVIGATE") {
                Log.d("MainActivity", "Immediate accept requested from notification")
                val from = intentData.from!!
                val callId = intentData.callId!!
                
                // Stop ringing service
                val stopIntent = Intent(context, com.voicedialer.service.CallService::class.java).apply {
                    action = com.voicedialer.service.CallService.ACTION_ACCEPT_CALL
                    putExtra(com.voicedialer.service.CallService.EXTRA_CALL_ID, callId)
                }
                context.startService(stopIntent)
                
                context.startService(stopIntent)
                
                try {
                    webRtcClient.acceptCall(callId, from)
                    navController.navigate("call/$from")
                    
                    // Update Manager
                    com.voicedialer.data.CallStateManager.onCallAccepted()
                } catch (e: Exception) {
                    Log.e("MainActivity", "Failed to accept call", e)
                    android.widget.Toast.makeText(context, "Failed to accept call", android.widget.Toast.LENGTH_SHORT).show()
                }
                
                incomingCallData = null
            } else {
                incomingCallData = intentData
            }
            
            android.widget.Toast.makeText(context, "UI Reacting to Intent Data", android.widget.Toast.LENGTH_SHORT).show()
            onIntentProcessed()
        }
    }

    // Observe Global Call State (e.g. if app opened from icon while ringing)
    val globalCallState by com.voicedialer.data.CallStateManager.callState.collectAsState()
    val globalIncomingInfo by com.voicedialer.data.CallStateManager.incomingCallInfo.collectAsState()

    LaunchedEffect(globalCallState, globalIncomingInfo) {
        if (globalCallState == com.voicedialer.data.CallStateManager.CallState.INCOMING && globalIncomingInfo != null) {
            val info = globalIncomingInfo!!
            Log.d("MainActivity", "Global state INCOMING: ${info.fromId}")
            
            // Only update if not already showing
            if (incomingCallData == null && navController.currentBackStackEntry?.destination?.route?.startsWith("call/") != true) {
                incomingCallData = com.voicedialer.data.SignalingMessage(
                    type = "INCOMING_CALL",
                    callId = info.callId,
                    from = info.fromId,
                    displayName = info.fromName
                )
                currentRemoteUserId = info.fromId
                currentRemoteDisplayName = info.fromName
                currentCallDirection = "INCOMING"
            }
        } else if (globalCallState == com.voicedialer.data.CallStateManager.CallState.IDLE) {
             if (incomingCallData != null) {
                 Log.d("MainActivity", "Global state IDLE, dismissing dialog")
                 incomingCallData = null
             }
        }
    }
    

    fun saveCallRecord(status: String) {
        val remoteId = currentRemoteUserId ?: return
        val displayName = currentRemoteDisplayName
        val direction = currentCallDirection
        val startTime = callStartTime ?: System.currentTimeMillis()
        val duration = if (status == "ANSWERED") (System.currentTimeMillis() - startTime) / 1000 else 0
        
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                Log.d("MainActivity", "Saving $status call to $remoteId")
                database.callHistoryDao().insertCall(
                    com.voicedialer.data.CallRecord(
                        remoteUserId = remoteId,
                        displayName = displayName,
                        timestamp = startTime,
                        duration = duration,
                        direction = direction,
                        status = status
                    )
                )
                Log.d("MainActivity", "Call record saved successfully")
            } catch (e: Exception) {
                Log.e("MainActivity", "Failed to save call record", e)
            }
        }
        
        // Reset call tracking
        callStartTime = null
        currentRemoteUserId = null
        currentRemoteDisplayName = null
    }
    
    // Debug: Show toast when incoming call data changes
    LaunchedEffect(incomingCallData) {
        if (incomingCallData != null) {
            Log.d("MainActivity", "incomingCallData changed to non-null, showing toast")
            android.widget.Toast.makeText(
                context,
                "INCOMING CALL from ${incomingCallData?.from}",
                android.widget.Toast.LENGTH_LONG
            ).show()
        }
    }
    
    // Wire Signaling Events
    LaunchedEffect(Unit) {
        signalingClient.events.collect { message ->
            when (message.type) {
                "INCOMING_CALL" -> {
                    android.widget.Toast.makeText(context, "WS: Incoming call from ${message.from}", android.widget.Toast.LENGTH_SHORT).show()
                    Log.d("MainActivity", "INCOMING_CALL received from ${message.from}, displayName=${message.displayName}")
                    currentRemoteUserId = message.from
                    currentRemoteDisplayName = message.displayName
                    currentCallDirection = "INCOMING"
                    incomingCallData = message
                }
                "CALL_ACCEPT" -> {
                    android.widget.Toast.makeText(context, "Call accepted", android.widget.Toast.LENGTH_SHORT).show()
                    callStartTime = System.currentTimeMillis()
                    webRtcClient.onCallAccepted()
                }
                "CALL_DECLINE" -> {
                    android.widget.Toast.makeText(context, "Call declined", android.widget.Toast.LENGTH_SHORT).show()
                    saveCallRecord("DECLINED")
                    webRtcClient.onRemoteHangup()
                    navController.navigate("home") {
                        popUpTo("home") { inclusive = true }
                    }
                }
                "SDP_OFFER" -> {
                    webRtcClient.onOfferReceived(message.sdp!!)
                }
                "SDP_ANSWER" -> {
                    webRtcClient.onAnswerReceived(message.sdp!!)
                }
                "ICE_CANDIDATE" -> {
                    webRtcClient.onIceCandidateReceived(message.candidate!!)
                }
                "HELLO_ACK" -> {
                    android.widget.Toast.makeText(context, "Connected & Registered", android.widget.Toast.LENGTH_SHORT).show()
                }
                "CALL_END" -> {
                    android.widget.Toast.makeText(context, "Call ended", android.widget.Toast.LENGTH_SHORT).show()
                    saveCallRecord("ANSWERED")
                    webRtcClient.onRemoteHangup()
                    incomingCallData = null
                    // Force navigation to home if in call
                    if (navController.currentBackStackEntry?.destination?.route?.startsWith("call/") == true) {
                        navController.navigate("home") {
                            popUpTo("home") { inclusive = true }
                        }
                    }
                }
            }
        }
    }
    
    // Incoming Call Dialog
    incomingCallData?.let { data ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { 
                Log.d("MainActivity", "Dialog dismissed")
                saveCallRecord("MISSED")
                incomingCallData = null 
            },
            title = { Text("Incoming Call") },
            text = { Text("Call from ${data.displayName ?: data.from}") },
            confirmButton = {
                Button(onClick = {
                    Log.d("MainActivity", "Answer button clicked")
                    val from = data.from!!
                    val callId = data.callId!!
                    incomingCallData = null
                    
                    // Stop service if it's running
                    val stopIntent = Intent(context, com.voicedialer.service.CallService::class.java).apply {
                        action = com.voicedialer.service.CallService.ACTION_ACCEPT_CALL
                        putExtra(com.voicedialer.service.CallService.EXTRA_CALL_ID, callId)
                        putExtra(com.voicedialer.service.CallService.EXTRA_FROM_ID, from)
                    }
                    context.startService(stopIntent)
                    
                    callStartTime = System.currentTimeMillis()
                    
                    webRtcClient.acceptCall(callId, from)
                    navController.navigate("call/$from")
                    // Note: In a real app, we'd probably Bind to the service and let it handle WebRTC,
                    // but for now we follow the existing pattern where WebRtcClient lives in Activity.
                }) {
                    Text("Answer")
                }
            },
            dismissButton = {
                Button(
                    onClick = {
                        val stopIntent = Intent(context, com.voicedialer.service.CallService::class.java).apply {
                            action = com.voicedialer.service.CallService.ACTION_DECLINE_CALL
                            putExtra(com.voicedialer.service.CallService.EXTRA_CALL_ID, data.callId)
                            putExtra(com.voicedialer.service.CallService.EXTRA_FROM_ID, data.from)
                        }
                        context.startService(stopIntent)
                        incomingCallData = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = androidx.compose.ui.graphics.Color.Red)
                ) {
                    Text("Decline")
                }
            }
        )
    }
    
    NavHost(navController = navController, startDestination = "home") {
        composable("home") {
            HomeScreen(
                userManager = userManager,
                connectionState = connectionState,
                onCallStart = { contactId -> 
                    currentRemoteUserId = contactId
                    currentRemoteDisplayName = null // Update this if you have contact name
                    currentCallDirection = "OUTGOING"
                    callStartTime = System.currentTimeMillis()
                    
                    webRtcClient.startCall(contactId)
                    navController.navigate("call/$contactId") 
                },
                onInvite = { /* Handle invite */ },
                onHistoryClick = {
                    navController.navigate("history")
                },
                onContactsClick = {
                    navController.navigate("contacts")
                },
                onReconnect = {
                    signalingClient.forceReconnect()
                }
            )
        }
        composable("call/{contactId}") { backStackEntry ->
            val contactId = backStackEntry.arguments?.getString("contactId")
            val iceState by webRtcClient.iceConnectionState.collectAsState()
            
            CallScreen(
                contactId = contactId,
                iceState = iceState.toString(),
                onEndCall = { 
                    saveCallRecord("ANSWERED")
                    webRtcClient.endCall()
                    navController.navigate("home") {
                        popUpTo("home") { inclusive = true }
                    }
                }
            )
        }
        
        composable("history") {
            com.voicedialer.ui.screens.CallHistoryScreen(
                database = database,
                onBackClick = { navController.popBackStack() },
                onCallClick = { remoteId ->
                    currentRemoteUserId = remoteId
                    currentRemoteDisplayName = null
                    currentCallDirection = "OUTGOING"
                    callStartTime = System.currentTimeMillis()
                    
                    webRtcClient.startCall(remoteId)
                    navController.navigate("call/$remoteId")
                },
                onSaveContactClick = { remoteId ->
                    navController.navigate("contacts?userId=$remoteId")
                }
            )
        }
        
        composable(
            "contacts?userId={userId}",
            arguments = listOf(androidx.navigation.navArgument("userId") { 
                nullable = true 
                defaultValue = null
                type = androidx.navigation.NavType.StringType
            })
        ) { backStackEntry ->
            val initialUserId = backStackEntry.arguments?.getString("userId")
            com.voicedialer.ui.screens.ContactsScreen(
                database = database,
                initialUserId = initialUserId,
                onBackClick = { navController.popBackStack() },
                onContactClick = { targetId ->
                    navController.popBackStack()
                    if (initialUserId != null) {
                         // If we came here to save, maybe just go back to history?
                         // Or if we selected someone, maybe we wanted to call them?
                         // Let's stick to returning the result just in case.
                    }
                    navController.previousBackStackEntry?.savedStateHandle?.set("contact_id_result", targetId)
                }
            )
        }
    }
}
