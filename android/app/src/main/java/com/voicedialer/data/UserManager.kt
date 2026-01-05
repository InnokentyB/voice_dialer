package com.voicedialer.data

import android.content.Context
import android.content.SharedPreferences
import java.util.UUID

class UserManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("user_prefs", Context.MODE_PRIVATE)

    fun getUserId(): String {
        var id = prefs.getString("user_id", null)
        if (id == null) {
            id = UUID.randomUUID().toString()
            prefs.edit().putString("user_id", id).apply()
        }
        return id!!
    }

    fun getDisplayName(): String {
        return prefs.getString("display_name", "User-${getUserId().take(4)}")!!
    }
    
    fun setDisplayName(name: String) {
        prefs.edit().putString("display_name", name).apply()
    }

    // Temporary placeholder for FCM token
    fun getFcmToken(): String? {
        return prefs.getString("fcm_token", null)
    }

    fun setFcmToken(token: String) {
        prefs.edit().putString("fcm_token", token).apply()
    }

    fun getSignalingUrl(): String {
        return prefs.getString("signaling_url", "ws://192.168.1.16:8080/ws")!!
    }

    fun setSignalingUrl(url: String) {
        prefs.edit().putString("signaling_url", url).apply()
    }
}
