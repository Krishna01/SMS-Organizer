package com.example

import com.example.model.ConversationThread
import com.example.model.InboxTab
import com.example.model.SmsCategory
import com.example.model.TransactionDirection
import com.example.model.TransactionInfo
import com.example.ui.screens.INBOX_OVERFLOW_MENU_ORDER
import com.example.ui.screens.InboxOverflowMenuItem
import com.example.ui.screens.shouldShowTopBarUnreadToggle
import com.example.ui.viewmodel.SmsAppViewModel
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
    fun inboxTabOrderMatchesFourTabBottomBarSpec() {
        assertEquals(
            listOf(
                InboxTab.PERSONAL,
                InboxTab.TRANSACTIONS,
                InboxTab.PROMOTIONS,
                InboxTab.REMINDERS
            ),
            InboxTab.entries.toList()
        )
    }

    @Test
    fun overflowMenuPlacesSettingsLastAfterStarredArchivedDeleted() {
        assertEquals(
            listOf(
                InboxOverflowMenuItem.STARRED,
                InboxOverflowMenuItem.ARCHIVED,
                InboxOverflowMenuItem.DELETED,
                InboxOverflowMenuItem.SETTINGS
            ),
            INBOX_OVERFLOW_MENU_ORDER
        )
        assertEquals(InboxOverflowMenuItem.SETTINGS, INBOX_OVERFLOW_MENU_ORDER.last())
    }

    @Test
    fun topBarUnreadToggleShowsOnMessageTabsAndSearchButHidesOnReminders() {
        assertTrue(shouldShowTopBarUnreadToggle(true, isSelectionMode = false, isSearchOpen = false, selectedTab = InboxTab.PERSONAL))
        assertTrue(shouldShowTopBarUnreadToggle(true, isSelectionMode = false, isSearchOpen = false, selectedTab = InboxTab.TRANSACTIONS))
        assertTrue(shouldShowTopBarUnreadToggle(true, isSelectionMode = false, isSearchOpen = false, selectedTab = InboxTab.PROMOTIONS))
        assertFalse(shouldShowTopBarUnreadToggle(true, isSelectionMode = false, isSearchOpen = false, selectedTab = InboxTab.REMINDERS))

        // Remains visible when search field is open (even if opened from Reminders)
        assertTrue(shouldShowTopBarUnreadToggle(true, isSelectionMode = false, isSearchOpen = true, selectedTab = InboxTab.REMINDERS))
        assertTrue(shouldShowTopBarUnreadToggle(true, isSelectionMode = false, isSearchOpen = true, selectedTab = InboxTab.PERSONAL))

        // Hidden without permission or in selection mode
        assertFalse(shouldShowTopBarUnreadToggle(false, isSelectionMode = false, isSearchOpen = false, selectedTab = InboxTab.PERSONAL))
        assertFalse(shouldShowTopBarUnreadToggle(true, isSelectionMode = true, isSearchOpen = false, selectedTab = InboxTab.PERSONAL))
    }

    @Test
    fun unreadCountByTabMatchesFourTabOrderAndCounts() {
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
                InboxTab.REMINDERS
            ),
            state.unreadCountByTab.keys.toList()
        )
        assertEquals(2, state.unreadCountByTab[InboxTab.PERSONAL])
        assertEquals(3, state.unreadCountByTab[InboxTab.TRANSACTIONS])
        assertEquals(4, state.unreadCountByTab[InboxTab.PROMOTIONS])
        assertEquals(5, state.unreadCountByTab[InboxTab.REMINDERS])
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

    @Test
    fun searchMatchesSenderBodyOtpBankAndAmountAcrossAllCategories() {
        val threads = listOf(
            thread(1L, "Rahul Sharma", "+919876543210", "Preview text", SmsCategory.PERSONAL)
                .copy(latestBody = "Preview text\nHidden second line invoice"),
            thread(2L, "Bank Alert", "AD-HDFCBK", "Transaction alert", SmsCategory.TRANSACTIONS)
                .copy(
                    latestTransaction = TransactionInfo(
                        bankName = "HDFC Bank",
                        amountDisplay = "₹1,250.00",
                        direction = TransactionDirection.DEBIT
                    )
                ),
            thread(3L, "SBI Auth", "VM-SBIINB", "Security code", SmsCategory.OTPS, otp = "739204")
        )
        val base = SmsUiState(selectedTab = InboxTab.PERSONAL, allThreads = threads)

        assertEquals(listOf(1L), base.copy(searchQuery = "Rahul").visibleThreads.map { it.threadId })
        assertEquals(listOf(1L), base.copy(searchQuery = "invoice").visibleThreads.map { it.threadId })
        assertEquals(listOf(2L), base.copy(searchQuery = "HDFC").visibleThreads.map { it.threadId })
        assertEquals(listOf(2L), base.copy(searchQuery = "1250").visibleThreads.map { it.threadId })
        assertEquals(listOf(3L), base.copy(searchQuery = "739204").visibleThreads.map { it.threadId })
    }

    @Test
    fun selectedTabRestoresAfterProcessDeathWithSafeFallback() {
        assertEquals(InboxTab.TRANSACTIONS, SmsAppViewModel.restoreSelectedTab("TRANSACTIONS"))
        assertEquals(InboxTab.PROMOTIONS, SmsAppViewModel.restoreSelectedTab("PROMOTIONS"))
        assertEquals(InboxTab.REMINDERS, SmsAppViewModel.restoreSelectedTab("REMINDERS"))
        assertEquals(InboxTab.PERSONAL, SmsAppViewModel.restoreSelectedTab(null))
        assertEquals(InboxTab.PERSONAL, SmsAppViewModel.restoreSelectedTab("SETTINGS"))
    }
}
