package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SenderMetaDao {
    @Query("SELECT * FROM sender_meta")
    fun observeAll(): Flow<List<SenderMetaEntity>>

    @Query("SELECT * FROM sender_meta")
    suspend fun getAllSync(): List<SenderMetaEntity>

    @Query("SELECT * FROM sender_meta WHERE normalizedAddress = :normalizedAddress LIMIT 1")
    suspend fun getByNormalizedAddress(normalizedAddress: String): SenderMetaEntity?

    @Query("SELECT * FROM sender_meta WHERE isBlocked = 1 ORDER BY updatedAt DESC")
    fun observeBlocked(): Flow<List<SenderMetaEntity>>

    @Query("SELECT * FROM sender_meta WHERE isArchived = 1 AND isBlocked = 0 ORDER BY updatedAt DESC")
    fun observeArchived(): Flow<List<SenderMetaEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SenderMetaEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<SenderMetaEntity>)

    @Query("DELETE FROM sender_meta")
    suspend fun clearAll()
}
