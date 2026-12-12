package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface OtpRecordDao {
    @Query("SELECT * FROM otp_records ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<OtpRecordEntity>>

    @Query("SELECT * FROM otp_records ORDER BY timestamp DESC")
    suspend fun getAllSync(): List<OtpRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: OtpRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(records: List<OtpRecordEntity>)

    @Query("DELETE FROM otp_records WHERE timestamp < :cutoffMillis")
    suspend fun deleteOlderThan(cutoffMillis: Long): Int

    @Query("DELETE FROM otp_records WHERE smsId = :smsId")
    suspend fun deleteBySmsId(smsId: Long)

    @Query("DELETE FROM otp_records")
    suspend fun clearAll()
}
