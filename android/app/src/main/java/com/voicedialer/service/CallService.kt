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

class CallService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        Log.d("CallService", "onStartCommand: $action")

        when (action) {
            ACTION_INCOMING_CALL -> {
                val callId = intent.getStringExtra(EXTRA_CALL_ID)
                val fromName = intent.getStringExtra(EXTRA_FROM_NAME)
                val fromId = intent.getStringExtra(EXTRA_FROM_ID)
                startForegroundCompat(callId, fromName, fromId)
                // TODO: Play ringtone
            }
            ACTION_START_CALL -> {
                startForegroundCompat(null, "Outgoing call...", null)
            }
            ACTION_ACCEPT_CALL -> {
                val callId = intent.getStringExtra(EXTRA_CALL_ID)
                // TODO: Tell WebRTC/Signaling to accept
                stopRinging()
                // Update notification to "In Call"
            }
            ACTION_DECLINE_CALL -> {
                stopSelf()
            }
            ACTION_END_CALL -> {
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
                // Handle Android 12+ background start restrictions (often need to start from high priority FCM)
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

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Voice Dialer")
            .setContentText(fromName ?: "Unknown Caller")
            .setSmallIcon(R.mipmap.ic_launcher) // Accessing R class might be issue if not compiled yet, assume standard
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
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
    
    private fun stopRinging() {
        // Stop media player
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
