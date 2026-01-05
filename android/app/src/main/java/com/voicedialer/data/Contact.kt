package com.voicedialer.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "contacts")
data class Contact(
    @PrimaryKey
    val userId: String,
    val displayName: String,
    val addedAt: Long = System.currentTimeMillis()
)
