package com.voicedialer.service

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.voicedialer.MainActivity
import com.voicedialer.R
import kotlinx.coroutines.launch

class CallService : Service() {

    private var mediaPlayer: android.media.MediaPlayer? = null
    private lateinit var database: com.voicedialer.data.AppDatabase
    private lateinit var userManager: com.voicedialer.data.UserManager
    private lateinit var signalingClient: com.voicedialer.data.SignalingClient
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main)

    override fun onCreate() {
        super.onCreate()
        userManager = com.voicedialer.data.UserManager(this)
        signalingClient = com.voicedialer.data.SignalingClient(userManager)
        database = com.voicedialer.data.AppDatabase.getDatabase(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        Log.d("CallService", "onStartCommand: $action")

        when (action) {
            ACTION_INCOMING_CALL -> {
                val callId = intent.getStringExtra(EXTRA_CALL_ID)
                val fromName = intent.getStringExtra(EXTRA_FROM_NAME)
                val fromId = intent.getStringExtra(EXTRA_FROM_ID)
                
                if (callId != null && fromId != null) {
                    com.voicedialer.data.CallStateManager.onIncomingCall(callId, fromId, fromName)
                }

                // Lookup contact name
                scope.launch {
                    val contact = if (fromId != null) database.contactDao().getContact(fromId) else null
                    val displayName = contact?.displayName ?: fromName
                    
                    // Update manager with resolved name if feasible? 
                    // Actually, Manager stores raw info for now. 
                    
                    startForegroundCompat(callId, displayName, fromId)
                    startRinging()
                }
            }
            ACTION_START_CALL -> {
                startForegroundCompat(null, "Outgoing call...", null)
                // Manager outgoing state?
            }
            ACTION_ACCEPT_CALL -> {
                val callId = intent.getStringExtra(EXTRA_CALL_ID)
                val fromId = intent.getStringExtra(EXTRA_FROM_ID)
                val fromName = intent.getStringExtra(EXTRA_FROM_NAME)
                
                stopRinging()
                com.voicedialer.data.CallStateManager.onCallAccepted()
                // Activity launch is now handled by PendingIntent directly or activity is already open
            }
            ACTION_DECLINE_CALL -> {
                val callId = intent.getStringExtra(EXTRA_CALL_ID)
                val fromId = intent.getStringExtra(EXTRA_FROM_ID)
                
                stopRinging()
                com.voicedialer.data.CallStateManager.onCallEnded()
                
                // Send decline signal
                signalingClient.send(com.voicedialer.data.SignalingMessage(
                    type = "CALL_DECLINE",
                    callId = callId,
                    to = fromId
                ))
                
                stopSelf()
            }
            ACTION_END_CALL -> {
                stopRinging()
                com.voicedialer.data.CallStateManager.onCallEnded()
                stopSelf()
            }
        }

        return START_NOT_STICKY
    }
    
    private fun startForegroundCompat(callId: String?, name: String?, fromId: String?) {
        createNotificationChannel()
        
        val notification = buildNotification(callId, name, fromId)
        
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
             if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && e is ForegroundServiceStartNotAllowedException) {
                Log.e("CallService", "Foreground service start not allowed", e)
             }
        }
    }
    
    private fun buildNotification(callId: String?, fromName: String?, fromId: String?): Notification {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra("EXTRA_CALL_ID", callId)
            putExtra("EXTRA_FROM_NAME", fromName)
            putExtra("EXTRA_FROM_ID", fromId)
            putExtra("EXTRA_TYPE", "INCOMING_CALL")
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 
            0, 
            intent, 
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Accept Intent
        // Accept Intent (Direct Activity Launch)
        val acceptIntent = Intent(this, MainActivity::class.java).apply {
            action = ACTION_ACCEPT_CALL
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_CALL_ID, callId)
            putExtra(EXTRA_FROM_ID, fromId)
            putExtra(EXTRA_FROM_NAME, fromName)
            putExtra("EXTRA_TYPE", "INCOMING_CALL")
        }
        val acceptPendingIntent = PendingIntent.getActivity(
            this, 1, acceptIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Decline Intent
        val declineIntent = Intent(this, CallService::class.java).apply {
            action = ACTION_DECLINE_CALL
            putExtra(EXTRA_CALL_ID, callId)
            putExtra(EXTRA_FROM_ID, fromId)
        }
        val declinePendingIntent = PendingIntent.getService(
            this, 2, declineIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Incoming Call")
            .setContentText(fromName ?: "Someone is calling")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(pendingIntent)
            .setFullScreenIntent(pendingIntent, true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .addAction(R.mipmap.ic_launcher, "Accept", acceptPendingIntent)
            .addAction(R.mipmap.ic_launcher, "Decline", declinePendingIntent)
            .build()
    }
    
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Calls",
                NotificationManager.IMPORTANCE_HIGH
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun startRinging() {
        try {
            val ringtoneUri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE)
            mediaPlayer = android.media.MediaPlayer.create(this, ringtoneUri).apply {
                isLooping = true
                start()
            }
        } catch (e: Exception) {
            Log.e("CallService", "Failed to start ringtone", e)
        }
    }
    
    private fun stopRinging() {
        mediaPlayer?.stop()
        mediaPlayer?.release()
        mediaPlayer = null
    }

    override fun onDestroy() {
        stopRinging()
        super.onDestroy()
    }

    companion object {
        const val ACTION_INCOMING_CALL = "ACTION_INCOMING_CALL"
        const val ACTION_START_CALL = "ACTION_START_CALL"
        const val ACTION_ACCEPT_CALL = "ACTION_ACCEPT_CALL"
        const val ACTION_DECLINE_CALL = "ACTION_DECLINE_CALL"
        const val ACTION_END_CALL = "ACTION_END_CALL"
        
        const val EXTRA_CALL_ID = "EXTRA_CALL_ID"
        const val EXTRA_FROM_NAME = "EXTRA_FROM_NAME"
        const val EXTRA_FROM_ID = "EXTRA_FROM_ID"
        
        const val CHANNEL_ID = "voice_call_channel"
        const val NOTIFICATION_ID = 1
    }
}
