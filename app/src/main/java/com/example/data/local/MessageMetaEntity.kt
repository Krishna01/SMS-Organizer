package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "message_meta")
data class MessageMetaEntity(
    @PrimaryKey val smsId: Long,
    val threadId: Long,
    val address: String,
    val displayName: String,
    val body: String,
    val timestamp: Long,
    val isIncoming: Boolean,
    val isStarred: Boolean = false,
    val isArchived: Boolean = false,
    val isDeleted: Boolean = false,
    val hasReminder: Boolean = false,
    val deletedAt: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis()
)
