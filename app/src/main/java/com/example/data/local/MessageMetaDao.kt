package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageMetaDao {
    @Query("SELECT * FROM message_meta")
    fun observeAll(): Flow<List<MessageMetaEntity>>

    @Query("SELECT * FROM message_meta")
    suspend fun getAllSync(): List<MessageMetaEntity>

    @Query("SELECT * FROM message_meta WHERE smsId = :smsId LIMIT 1")
    suspend fun getBySmsId(smsId: Long): MessageMetaEntity?

    @Query("SELECT * FROM message_meta WHERE isStarred = 1 AND isDeleted = 0 ORDER BY timestamp DESC")
    fun observeStarred(): Flow<List<MessageMetaEntity>>

    @Query("SELECT * FROM message_meta WHERE isArchived = 1 AND isDeleted = 0 ORDER BY timestamp DESC")
    fun observeArchivedMessages(): Flow<List<MessageMetaEntity>>

    @Query("SELECT * FROM message_meta WHERE isDeleted = 1 ORDER BY deletedAt DESC")
    fun observeDeleted(): Flow<List<MessageMetaEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MessageMetaEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<MessageMetaEntity>)

    @Query("DELETE FROM message_meta WHERE smsId = :smsId")
    suspend fun deleteBySmsId(smsId: Long)

    @Query("DELETE FROM message_meta")
    suspend fun clearAll()
}
