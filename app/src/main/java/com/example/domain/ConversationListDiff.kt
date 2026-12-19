package com.example.domain

import com.example.model.ConversationThread
import com.example.model.SmsCategory

data class ConversationDiffResult(
    val mergedThreads: List<ConversationThread>,
    val upserts: List<ConversationThread>,
    val deletedThreadIds: List<Long>,
    val hasChanges: Boolean
)

fun sortConversationThreads(threads: List<ConversationThread>): List<ConversationThread> {
    return threads.sortedWith(
        compareByDescending<ConversationThread> {
            it.isPinned && (it.category == SmsCategory.PERSONAL || it.category == SmsCategory.TRANSACTIONS)
        }.thenByDescending {
            if (it.isPinned && (it.category == SmsCategory.PERSONAL || it.category == SmsCategory.TRANSACTIONS)) {
                it.pinnedAt
            } else {
                0L
            }
        }.thenByDescending { it.timestamp }
    )
}

fun diffConversationsByThreadId(
    cached: List<ConversationThread>,
    fresh: List<ConversationThread>
): ConversationDiffResult {
    val cachedById = cached.associateBy { it.threadId }
    val freshIds = HashSet<Long>(fresh.size)
    val upserts = mutableListOf<ConversationThread>()
    val merged = ArrayList<ConversationThread>(fresh.size)

    for (thread in fresh) {
        freshIds.add(thread.threadId)
        val existing = cachedById[thread.threadId]
        if (existing == thread) {
            merged.add(existing)
        } else {
            upserts.add(thread)
            merged.add(thread)
        }
    }

    val deletedIds = cached.mapNotNull { thread ->
        if (thread.threadId !in freshIds) thread.threadId else null
    }

    val orderChanged = cached.size != fresh.size ||
        cached.indices.any { idx -> cached[idx].threadId != fresh[idx].threadId }
    val hasChanges = upserts.isNotEmpty() || deletedIds.isNotEmpty() || orderChanged

    return ConversationDiffResult(
        mergedThreads = if (hasChanges) merged else cached,
        upserts = upserts,
        deletedThreadIds = deletedIds,
        hasChanges = hasChanges
    )
}

fun mergeSingleThreadUpdate(
    current: List<ConversationThread>,
    threadId: Long,
    updated: ConversationThread?
): ConversationDiffResult {
    val existing = current.firstOrNull { it.threadId == threadId }
    if (updated == null) {
        if (existing == null) {
            return ConversationDiffResult(
                mergedThreads = current,
                upserts = emptyList(),
                deletedThreadIds = emptyList(),
                hasChanges = false
            )
        }
        val filtered = current.filterNot { it.threadId == threadId }
        return ConversationDiffResult(
            mergedThreads = filtered,
            upserts = emptyList(),
            deletedThreadIds = listOf(threadId),
            hasChanges = true
        )
    }

    if (existing == updated) {
        return ConversationDiffResult(
            mergedThreads = current,
            upserts = emptyList(),
            deletedThreadIds = emptyList(),
            hasChanges = false
        )
    }

    val replaced = if (existing == null) {
        current + updated
    } else {
        current.map { if (it.threadId == threadId) updated else it }
    }
    return ConversationDiffResult(
        mergedThreads = sortConversationThreads(replaced),
        upserts = listOf(updated),
        deletedThreadIds = emptyList(),
        hasChanges = true
    )
}
