package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.domain.ReminderParser
import kotlinx.coroutines.flow.Flow

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY dueTimestamp ASC")
    fun observeAll(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders")
    suspend fun getAllSync(): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ReminderEntity?

    @Query("SELECT * FROM reminders WHERE smsId = :smsId LIMIT 1")
    suspend fun findBySmsId(smsId: Long): ReminderEntity?

    @Query("SELECT * FROM reminders WHERE dedupeKey = :dedupeKey LIMIT 1")
    suspend fun findByDedupeKey(dedupeKey: String): ReminderEntity?

    @Query("SELECT * FROM reminders WHERE dedupeKey = :baseKey OR dedupeKey LIKE :baseKeyPrefix")
    suspend fun findByBaseKey(baseKey: String, baseKeyPrefix: String): List<ReminderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ReminderEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<ReminderEntity>)

    /**
     * Inserts or updates a reminder using deduplication rules:
     * 1. Exact PNR match when present
     * 2. Exact (type, normalizedSender, dayBucket, amount?) match, or same (type, normalizedSender, dayBucket)
     *    when one side lacks an amount
     * 3. Existing smsId match
     * On duplicate, merges newer details while preserving isCompleted if already marked paid/done
     * and preserving isIgnored unless [unignoreIfMatched] is true.
     * Returns Pair(reminderId, wasInsertedNew).
     */
    @Transaction
    suspend fun upsertDeduplicated(
        candidate: ReminderEntity,
        unignoreIfMatched: Boolean = false
    ): Pair<Long, Boolean> {
        val computedKey = candidate.dedupeKey.ifBlank {
            ReminderParser.computeDedupeKey(
                type = candidate.type,
                address = candidate.address,
                dueTimestamp = candidate.dueTimestamp,
                pnr = candidate.pnr,
                amountDisplay = candidate.amountDisplay
            )
        }
        val baseKey = ReminderParser.computeBaseKey(
            type = candidate.type,
            address = candidate.address,
            dueTimestamp = candidate.dueTimestamp
        )

        val byKey = findByDedupeKey(computedKey)
        val bySms = if (candidate.smsId > 0L) findBySmsId(candidate.smsId) else null
        val byBase = if (byKey == null && bySms == null && candidate.pnr.isNullOrBlank()) {
            findByBaseKey(baseKey = baseKey, baseKeyPrefix = "$baseKey|%")
                .firstOrNull { existing ->
                    existing.amountDisplay.isNullOrBlank() || candidate.amountDisplay.isNullOrBlank()
                }
        } else {
            null
        }

        val existing = byKey ?: bySms ?: byBase
        if (existing == null) {
            val insertedId = upsert(
                candidate.copy(
                    isIgnored = if (unignoreIfMatched) false else candidate.isIgnored,
                    dedupeKey = computedKey
                )
            )
            return insertedId to true
        }

        val secondary = if (byKey != null && bySms != null && byKey.id != bySms.id) bySms else null
        val preservedCompleted = existing.isCompleted || (secondary?.isCompleted == true) || candidate.isCompleted
        val preservedIgnored = if (unignoreIfMatched) {
            false
        } else {
            existing.isIgnored || (secondary?.isIgnored == true) || candidate.isIgnored
        }

        val mergedType = candidate.type.ifBlank { existing.type }
        val mergedAddress = candidate.address.ifBlank { existing.address }
        val mergedDisplayName = candidate.displayName.ifBlank { existing.displayName }
        val mergedAmount = candidate.amountDisplay?.takeIf { it.isNotBlank() } ?: existing.amountDisplay
        val mergedMinDue = candidate.minDueDisplay?.takeIf { it.isNotBlank() } ?: existing.minDueDisplay
        val mergedPnr = candidate.pnr?.takeIf { it.isNotBlank() } ?: existing.pnr
        val mergedFrom = candidate.fromLocation?.takeIf { it.isNotBlank() } ?: existing.fromLocation
        val mergedTo = candidate.toLocation?.takeIf { it.isNotBlank() } ?: existing.toLocation
        val mergedJourneyTime = candidate.journeyTimeDisplay?.takeIf { it.isNotBlank() } ?: existing.journeyTimeDisplay
        val mergedTitle = candidate.title.ifBlank { existing.title }
        val mergedSubtitle = candidate.subtitle.ifBlank { existing.subtitle }
        val mergedDueTimestamp = if (candidate.dueTimestamp > 0L) candidate.dueTimestamp else existing.dueTimestamp

        val finalKey = ReminderParser.computeDedupeKey(
            type = mergedType,
            address = mergedAddress,
            dueTimestamp = mergedDueTimestamp,
            pnr = mergedPnr,
            amountDisplay = mergedAmount
        )

        if (secondary != null) {
            deleteById(secondary.id)
        }
        var extraCompleted = false
        var extraIgnored = false
        if (finalKey != existing.dedupeKey) {
            findByDedupeKey(finalKey)?.takeIf { it.id != existing.id }?.let { conflict ->
                if (conflict.isCompleted) extraCompleted = true
                if (!unignoreIfMatched && conflict.isIgnored) extraIgnored = true
                deleteById(conflict.id)
            }
        }

        val updated = existing.copy(
            smsId = if (candidate.smsId > 0L) candidate.smsId else existing.smsId,
            threadId = if (candidate.threadId > 0L) candidate.threadId else existing.threadId,
            address = mergedAddress,
            displayName = mergedDisplayName,
            type = mergedType,
            title = mergedTitle,
            subtitle = mergedSubtitle,
            amountDisplay = mergedAmount,
            minDueDisplay = mergedMinDue,
            pnr = mergedPnr,
            fromLocation = mergedFrom,
            toLocation = mergedTo,
            journeyTimeDisplay = mergedJourneyTime,
            dueTimestamp = mergedDueTimestamp,
            isCompleted = preservedCompleted || extraCompleted,
            isIgnored = preservedIgnored || extraIgnored,
            snoozedUntil = existing.snoozedUntil,
            lastNotifiedAt = if (mergedDueTimestamp == existing.dueTimestamp) existing.lastNotifiedAt else 0L,
            dedupeKey = finalKey
        )
        val updatedId = upsert(updated)
        return updatedId to false
    }

    @Query("UPDATE reminders SET isCompleted = :completed WHERE id = :id")
    suspend fun setCompleted(id: Long, completed: Boolean)

    @Query("UPDATE reminders SET isIgnored = :ignored WHERE id = :id")
    suspend fun setIgnored(id: Long, ignored: Boolean)

    @Query("UPDATE reminders SET isIgnored = 0 WHERE isIgnored = 1")
    suspend fun clearAllIgnored(): Int

    @Query("UPDATE reminders SET snoozedUntil = :snoozedUntil, lastNotifiedAt = 0 WHERE id = :id")
    suspend fun setSnoozedUntil(id: Long, snoozedUntil: Long)

    @Query("UPDATE reminders SET lastNotifiedAt = :timestamp WHERE id = :id")
    suspend fun setLastNotifiedAt(id: Long, timestamp: Long)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM reminders")
    suspend fun clearAll()
}
