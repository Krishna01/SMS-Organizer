package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sender_meta")
data class SenderMetaEntity(
    @PrimaryKey val normalizedAddress: String,
    val address: String,
    val displayName: String,
    val isPinned: Boolean = false,
    val pinnedAt: Long = 0L,
    val isArchived: Boolean = false,
    val isMuted: Boolean = false,
    val isBlocked: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)
