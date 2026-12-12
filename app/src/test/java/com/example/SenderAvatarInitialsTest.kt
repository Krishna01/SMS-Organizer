package com.example

import com.example.ui.components.computeSenderAvatarInitials
import org.junit.Assert.assertEquals
import org.junit.Test

class SenderAvatarInitialsTest {

    @Test
    fun stripsOperatorCirclePrefixAndSuffixFromDltSenders() {
        assertEquals("HD", computeSenderAvatarInitials("VM-HDFCBK"))
        assertEquals("SB", computeSenderAvatarInitials("AD-SBIINB-T"))
        assertEquals("MY", computeSenderAvatarInitials("JM-MYNTRA-P"))
        assertEquals("IC", computeSenderAvatarInitials("VK-ICICIB-S"))
        assertEquals("HD", computeSenderAvatarInitials("HDFCBK-T"))
    }

    @Test
    fun usesFirstLettersOfFirstTwoWordsForContactNames() {
        assertEquals("RS", computeSenderAvatarInitials("Rahul Sharma"))
        assertEquals("HB", computeSenderAvatarInitials("HDFC Bank"))
        assertEquals("AM", computeSenderAvatarInitials("Anne-Marie"))
        assertEquals("DP", computeSenderAvatarInitials("Dr. Priya Nair"))
    }

    @Test
    fun usesFirstTwoLettersForSingleWordSenders() {
        assertEquals("AL", computeSenderAvatarInitials("Alice"))
        assertEquals("ZO", computeSenderAvatarInitials("Zomato"))
        assertEquals("HD", computeSenderAvatarInitials("HDFCBK"))
        assertEquals("A", computeSenderAvatarInitials("A"))
    }

    @Test
    fun returnsEmptyForNumericOrSymbolOnlySendersToTriggerIconFallback() {
        assertEquals("", computeSenderAvatarInitials("+91 98765 43210"))
        assertEquals("", computeSenderAvatarInitials("567678"))
        assertEquals("", computeSenderAvatarInitials("BZ-123456"))
        assertEquals("", computeSenderAvatarInitials("   "))
    }
}
