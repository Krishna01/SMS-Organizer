package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "otp_records")
data class OtpRecordEntity(
    @PrimaryKey val smsId: Long,
    val threadId: Long,
    val address: String,
    val displayName: String,
    val body: String,
    val otpCode: String,
    val timestamp: Long,
    val copiedAt: Long = System.currentTimeMillis()
)
