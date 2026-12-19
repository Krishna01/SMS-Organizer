package com.example

import com.example.ui.components.formatRelativeTimestamp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.Calendar
import java.util.Locale

class RelativeTimestampTest {

    private lateinit var originalLocale: Locale

    @Before
    fun setUp() {
        originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @After
    fun tearDown() {
        Locale.setDefault(originalLocale)
    }

    private fun millis(year: Int, monthZeroBased: Int, day: Int, hour24: Int, minute: Int): Long {
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour24)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun returnsEmptyForZeroOrNegativeTimestamp() {
        val now = millis(2026, Calendar.DECEMBER, 18, 16, 0)
        assertEquals("", formatRelativeTimestamp(0L, nowMillis = now))
        assertEquals("", formatRelativeTimestamp(-100L, nowMillis = now))
    }

    @Test
    fun formatsTodayWithPrefixAndTime() {
        val now = millis(2026, Calendar.DECEMBER, 18, 16, 0)
        val ts = millis(2026, Calendar.DECEMBER, 18, 15, 45)
        assertEquals("Today, 3:45 PM", formatRelativeTimestamp(ts, nowMillis = now))
    }

    @Test
    fun formatsYesterdayWithPrefixAndTime() {
        val now = millis(2026, Calendar.DECEMBER, 18, 10, 0)
        val ts = millis(2026, Calendar.DECEMBER, 17, 18, 20)
        assertEquals("Yesterday, 6:20 PM", formatRelativeTimestamp(ts, nowMillis = now))
    }

    @Test
    fun formatsYesterdayAcrossYearBoundary() {
        val now = millis(2026, Calendar.JANUARY, 1, 9, 0)
        val ts = millis(2025, Calendar.DECEMBER, 31, 23, 15)
        assertEquals("Yesterday, 11:15 PM", formatRelativeTimestamp(ts, nowMillis = now))
    }

    @Test
    fun formatsSameYearEarlierDateAsDayAndShortMonth() {
        val now = millis(2026, Calendar.DECEMBER, 20, 12, 0)
        val ts = millis(2026, Calendar.DECEMBER, 17, 14, 5)
        assertEquals("17 Dec", formatRelativeTimestamp(ts, nowMillis = now))
    }

    @Test
    fun formatsOlderYearAsDdMmYy() {
        val now = millis(2026, Calendar.DECEMBER, 18, 12, 0)
        val ts = millis(2025, Calendar.DECEMBER, 17, 14, 5)
        assertEquals("17/12/25", formatRelativeTimestamp(ts, nowMillis = now))
    }
}
