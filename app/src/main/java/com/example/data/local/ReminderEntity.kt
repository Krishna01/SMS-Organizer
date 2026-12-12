package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "reminders",
    indices = [Index(value = ["dedupeKey"], unique = true)]
)
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val smsId: Long = -1L,
    val threadId: Long = -1L,
    val address: String,
    val displayName: String,
    val type: String, // TRAVEL_TRAIN, TRAVEL_BUS, BILL_ELECTRICITY, BILL_CREDIT_CARD, MANUAL
    val title: String,
    val subtitle: String = "",
    val amountDisplay: String? = null,
    val minDueDisplay: String? = null,
    val pnr: String? = null,
    val fromLocation: String? = null,
    val toLocation: String? = null,
    val journeyTimeDisplay: String? = null,
    val dueTimestamp: Long,
    val isCompleted: Boolean = false,
    val isIgnored: Boolean = false,
    val snoozedUntil: Long = 0L,
    val lastNotifiedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val dedupeKey: String = ""
)
