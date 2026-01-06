package com.voicedialer.service

import android.content.Intent
import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.voicedialer.data.UserManager

class MyFirebaseMessagingService : FirebaseMessagingService() {
    
    override fun onNewToken(token: String) {
        Log.d("FCM", "Refreshed token: $token")
        UserManager(this).setFcmToken(token)
        // TODO: Send to server if user is logged in
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        Log.d("FCM", "Message received! From: ${remoteMessage.from}")
        Log.d("FCM", "Data payload: ${remoteMessage.data}")

        if (remoteMessage.data.isNotEmpty()) {
            val data = remoteMessage.data
            val type = data["type"]
            Log.d("FCM", "Message type: $type")
            
            if (type == "incoming_call") {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    android.widget.Toast.makeText(this, "FCM: Incoming Call Wake-up!", android.widget.Toast.LENGTH_LONG).show()
                }
                val callId = data["call_id"]
                val fromName = data["from_display_name"]
                val fromId = data["from_id"]
                Log.d("FCM", "Incoming call from $fromName ($fromId, callId: $callId)")
                
                val intent = Intent(this, CallService::class.java).apply {
                    action = CallService.ACTION_INCOMING_CALL
                    putExtra(CallService.EXTRA_CALL_ID, callId)
                    putExtra(CallService.EXTRA_FROM_NAME, fromName)
                    putExtra(CallService.EXTRA_FROM_ID, fromId)
                }
                
                try {
                    Log.d("FCM", "Starting CallService as foreground service")
                    startForegroundService(intent)
                } catch (e: Exception) {
                    Log.e("FCM", "Failed to start call service", e)
                }
            } else if (type == "call_end") {
                Log.d("FCM", "Received call_end signal. Stopping CallService.")
                val intent = Intent(this, CallService::class.java).apply {
                    action = CallService.ACTION_END_CALL
                }
                startService(intent) // stopSelf inside service will handle it
            }
        }
    }
}
