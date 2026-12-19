package com.example

import com.example.domain.diffConversationsByThreadId
import com.example.domain.mergeSingleThreadUpdate
import com.example.domain.sortConversationThreads
import com.example.model.ConversationThread
import com.example.model.SmsCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationListDiffTest {

    private fun thread(
        id: Long,
        ts: Long,
        snippet: String = "Hi $id",
        unread: Int = 0,
        category: SmsCategory = SmsCategory.PERSONAL,
        isPinned: Boolean = false,
        pinnedAt: Long = 0L
    ) = ConversationThread(
        threadId = id,
        address = "+9199999999$id",
        normalizedAddress = "9199999999$id",
        displayName = "Sender $id",
        isSavedContact = true,
        latestSnippet = snippet,
        timestamp = ts,
        unreadCount = unread,
        messageCount = 1,
        category = category,
        isManualOverride = false,
        isPinned = isPinned,
        pinnedAt = pinnedAt,
        latestSmsId = id * 10,
        latestBody = snippet
    )

    @Test
    fun diffReturnsSameListReferenceWhenNothingChanged() {
        val t1 = thread(1, ts = 2000L)
        val t2 = thread(2, ts = 1000L)
        val cached = listOf(t1, t2)
        val fresh = listOf(t1.copy(), t2.copy())

        val diff = diffConversationsByThreadId(cached, fresh)
        assertFalse(diff.hasChanges)
        assertTrue(diff.upserts.isEmpty())
        assertTrue(diff.deletedThreadIds.isEmpty())
        assertSame(cached, diff.mergedThreads)
    }

    @Test
    fun diffDetectsOnlyAddedUpdatedAndDeletedThreadsAndPreservesUnchangedInstances() {
        val unchanged = thread(1, ts = 3000L)
        val modifiedOld = thread(2, ts = 2000L, unread = 1, snippet = "Old")
        val deleted = thread(3, ts = 1000L)
        val modifiedNew = thread(2, ts = 2500L, unread = 2, snippet = "New")
        val added = thread(4, ts = 4000L)

        val cached = listOf(unchanged, modifiedOld, deleted)
        val fresh = listOf(added, unchanged.copy(), modifiedNew)

        val diff = diffConversationsByThreadId(cached, fresh)
        assertTrue(diff.hasChanges)
        assertEquals(listOf(4L, 2L), diff.upserts.map { it.threadId })
        assertEquals(listOf(3L), diff.deletedThreadIds)
        assertSame(unchanged, diff.mergedThreads[1])
        assertEquals(listOf(4L, 1L, 2L), diff.mergedThreads.map { it.threadId })
    }

    @Test
    fun mergeSingleThreadUpdateHandlesInsertUpdateDeleteAndNoOp() {
        val t1 = thread(1, ts = 3000L)
        val t2 = thread(2, ts = 1000L)
        val current = listOf(t1, t2)

        val noOp = mergeSingleThreadUpdate(current, threadId = 1L, updated = t1.copy())
        assertFalse(noOp.hasChanges)
        assertSame(current, noOp.mergedThreads)

        val updatedT2 = t2.copy(timestamp = 5000L, latestSnippet = "Newest")
        val updated = mergeSingleThreadUpdate(current, threadId = 2L, updated = updatedT2)
        assertTrue(updated.hasChanges)
        assertEquals(listOf(2L, 1L), updated.mergedThreads.map { it.threadId })
        assertEquals(listOf(2L), updated.upserts.map { it.threadId })

        val t3 = thread(3, ts = 4000L)
        val inserted = mergeSingleThreadUpdate(current, threadId = 3L, updated = t3)
        assertTrue(inserted.hasChanges)
        assertEquals(listOf(3L, 1L, 2L), inserted.mergedThreads.map { it.threadId })

        val removed = mergeSingleThreadUpdate(current, threadId = 1L, updated = null)
        assertTrue(removed.hasChanges)
        assertEquals(listOf(2L), removed.mergedThreads.map { it.threadId })
        assertEquals(listOf(1L), removed.deletedThreadIds)
    }

    @Test
    fun sortOrdersPinnedPersonalAndTransactionsFirstAndIgnoresPinnedPromotions() {
        val pinnedPersonal = thread(1, ts = 1000L, category = SmsCategory.PERSONAL, isPinned = true, pinnedAt = 10L)
        val pinnedTx = thread(2, ts = 500L, category = SmsCategory.TRANSACTIONS, isPinned = true, pinnedAt = 20L)
        val pinnedPromo = thread(3, ts = 2000L, category = SmsCategory.PROMOTIONS, isPinned = true, pinnedAt = 99L)
        val newerPersonal = thread(4, ts = 3000L, category = SmsCategory.PERSONAL)

        val sorted = sortConversationThreads(listOf(pinnedPersonal, pinnedTx, pinnedPromo, newerPersonal))
        assertEquals(listOf(2L, 1L, 4L, 3L), sorted.map { it.threadId })
    }
}
