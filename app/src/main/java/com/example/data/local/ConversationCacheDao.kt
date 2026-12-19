package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationCacheDao {

    @Query("SELECT * FROM conversation_cache")
    fun observeAll(): Flow<List<ConversationCacheEntity>>

    @Query("SELECT * FROM conversation_cache")
    suspend fun getAllSync(): List<ConversationCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<ConversationCacheEntity>)

    @Query("DELETE FROM conversation_cache WHERE threadId IN (:threadIds)")
    suspend fun deleteByThreadIds(threadIds: List<Long>)

    @Query("DELETE FROM conversation_cache")
    suspend fun clearAll()
}
