package com.voicedialer.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "call_records")
data class CallRecord(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val remoteUserId: String,
    val displayName: String?,
    val timestamp: Long,
    val duration: Long, // in seconds
    val direction: String, // "INCOMING" or "OUTGOING"
    val status: String // "ANSWERED", "DECLINED", "MISSED"
)
