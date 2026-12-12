package com.example

import com.example.model.ConversationThread
import com.example.model.InboxTab
import com.example.model.SmsCategory
import com.example.ui.viewmodel.SmsUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InboxNavigationAndSearchTest {

    private fun thread(
        id: Long,
        name: String,
        address: String,
        snippet: String,
        category: SmsCategory,
        unread: Int = 0,
        otp: String? = null
    ) = ConversationThread(
        threadId = id,
        address = address,
        normalizedAddress = address,
        displayName = name,
        isSavedContact = category == SmsCategory.PERSONAL,
        latestSnippet = snippet,
        timestamp = 1_700_000_000_000L + id,
        unreadCount = unread,
        messageCount = 1,
        category = category,
        isManualOverride = false,
        latestOtp = otp
    )

    @Test
    fun inboxTabOrderMatchesBottomBarSpec() {
        assertEquals(
            listOf(
                InboxTab.PERSONAL,
                InboxTab.TRANSACTIONS,
                InboxTab.PROMOTIONS,
                InboxTab.REMINDERS,
                InboxTab.SETTINGS
            ),
            InboxTab.entries.toList()
        )
    }

    @Test
    fun unreadCountByTabMatchesOrderAndCounts() {
        val state = SmsUiState(
            allThreads = listOf(
                thread(1L, "Alice", "+919876543210", "Hey", SmsCategory.PERSONAL, unread = 2),
                thread(2L, "HDFC", "AD-HDFCBK", "Debited Rs 500", SmsCategory.TRANSACTIONS, unread = 3),
                thread(3L, "Myntra", "JM-MYNTRA", "50% off", SmsCategory.PROMOTIONS, unread = 4)
            ),
            activeReminderCount = 5
        )
        assertEquals(
            listOf(
                InboxTab.PERSONAL,
                InboxTab.TRANSACTIONS,
                InboxTab.PROMOTIONS,
                InboxTab.REMINDERS,
                InboxTab.SETTINGS
            ),
            state.unreadCountByTab.keys.toList()
        )
        assertEquals(2, state.unreadCountByTab[InboxTab.PERSONAL])
        assertEquals(3, state.unreadCountByTab[InboxTab.TRANSACTIONS])
        assertEquals(4, state.unreadCountByTab[InboxTab.PROMOTIONS])
        assertEquals(5, state.unreadCountByTab[InboxTab.REMINDERS])
        assertEquals(0, state.unreadCountByTab[InboxTab.SETTINGS])
    }

    @Test
    fun searchRunsAcrossAllCategoriesWithoutFilterChips() {
        val threads = listOf(
            thread(1L, "Alice", "+919876543210", "Pay rent tomorrow", SmsCategory.PERSONAL),
            thread(2L, "HDFC Bank", "AD-HDFCBK", "Pay Rs 1200 bill", SmsCategory.TRANSACTIONS),
            thread(3L, "Myntra", "JM-MYNTRA", "Pay later sale", SmsCategory.PROMOTIONS),
            thread(4L, "SBI OTP", "VM-SBIINB", "Use 482910 to pay", SmsCategory.OTPS, otp = "482910")
        )
        val idle = SmsUiState(selectedTab = InboxTab.PERSONAL, allThreads = threads)
        assertFalse(idle.isSearchActive)
        assertEquals(listOf(1L), idle.visibleThreads.map { it.threadId })

        val searching = idle.copy(searchQuery = "pay")
        assertTrue(searching.isSearchActive)
        assertEquals(listOf(1L, 2L, 3L, 4L), searching.visibleThreads.map { it.threadId })
    }

    @Test
    fun unreadOnlyFilterAppliesToPersonalTransactionsAndPromotionsBeforePaging() {
        val threads = listOf(
            thread(1L, "Alice", "+919876543210", "Unread personal", SmsCategory.PERSONAL, unread = 2),
            thread(2L, "Bob", "+919876543211", "Read personal", SmsCategory.PERSONAL, unread = 0),
            thread(3L, "HDFC", "AD-HDFCBK", "Unread tx", SmsCategory.TRANSACTIONS, unread = 1),
            thread(4L, "SBI", "VM-SBIINB", "Read tx", SmsCategory.TRANSACTIONS, unread = 0),
            thread(5L, "Myntra", "JM-MYNTRA", "Unread promo", SmsCategory.PROMOTIONS, unread = 3),
            thread(6L, "Ajio", "JM-AJIO", "Read promo", SmsCategory.PROMOTIONS, unread = 0)
        )
        val personalUnread = SmsUiState(
            selectedTab = InboxTab.PERSONAL,
            unreadOnlyFilter = true,
            allThreads = threads
        )
        assertEquals(listOf(1L), personalUnread.visibleThreads.map { it.threadId })

        val txUnread = personalUnread.copy(selectedTab = InboxTab.TRANSACTIONS)
        assertEquals(listOf(3L), txUnread.visibleThreads.map { it.threadId })

        val promoUnread = personalUnread.copy(selectedTab = InboxTab.PROMOTIONS)
        assertEquals(listOf(5L), promoUnread.visibleThreads.map { it.threadId })

        // Marking thread 3 as read immediately clears it from unread filter and tab badge
        val afterRead = txUnread.copy(
            allThreads = threads.map { if (it.threadId == 3L) it.copy(unreadCount = 0) else it }
        )
        assertTrue(afterRead.visibleThreads.isEmpty())
        assertEquals(0, afterRead.unreadCountByTab[InboxTab.TRANSACTIONS])
    }

    @Test
    fun unreadOnlyFilterCombinesWithSearchAcrossAllCategories() {
        val threads = listOf(
            thread(1L, "Alice", "+919876543210", "Pay rent tomorrow", SmsCategory.PERSONAL, unread = 1),
            thread(2L, "Bob", "+919876543211", "Pay coffee split", SmsCategory.PERSONAL, unread = 0),
            thread(3L, "HDFC Bank", "AD-HDFCBK", "Pay Rs 1200 bill", SmsCategory.TRANSACTIONS, unread = 2),
            thread(4L, "Myntra", "JM-MYNTRA", "Pay later sale", SmsCategory.PROMOTIONS, unread = 0)
        )
        val state = SmsUiState(
            selectedTab = InboxTab.PERSONAL,
            searchQuery = "pay",
            unreadOnlyFilter = true,
            allThreads = threads
        )
        assertTrue(state.isSearchActive)
        assertEquals(listOf(1L, 3L), state.visibleThreads.map { it.threadId })

        val allSearch = state.copy(unreadOnlyFilter = false)
        assertEquals(listOf(1L, 2L, 3L, 4L), allSearch.visibleThreads.map { it.threadId })
    }
}
