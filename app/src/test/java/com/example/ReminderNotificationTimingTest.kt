package com.example

import com.example.data.local.ReminderEntity
import com.example.domain.ReminderParser
import com.example.domain.ReminderType
import com.example.sms.worker.ReminderNotificationScheduleCalculator
import com.example.sms.worker.ReminderNotificationStage
import com.example.ui.viewmodel.SmsAppViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class ReminderNotificationTimingTest {

    private val ist = TimeZone.getTimeZone("Asia/Kolkata")

    private fun ts(year: Int, monthZeroBased: Int, day: Int, hour: Int, minute: Int = 0): Long {
        return Calendar.getInstance(ist).apply {
            set(year, monthZeroBased, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun billReminder(
        dueTimestamp: Long,
        isCompleted: Boolean = false,
        isIgnored: Boolean = false,
        snoozedUntil: Long = 0L,
        lastNotifiedAt: Long = 0L
    ) = ReminderEntity(
        id = 1L,
        address = "VM-HDFCBK",
        displayName = "HDFC Bank",
        type = ReminderType.BILL_CREDIT_CARD.code,
        title = "HDFC Credit Card Bill",
        amountDisplay = "₹18,450",
        dueTimestamp = dueTimestamp,
        isCompleted = isCompleted,
        isIgnored = isIgnored,
        snoozedUntil = snoozedUntil,
        lastNotifiedAt = lastNotifiedAt
    )

    private fun travelReminder(
        dueTimestamp: Long,
        journeyTimeDisplay: String? = null,
        isCompleted: Boolean = false,
        isIgnored: Boolean = false,
        snoozedUntil: Long = 0L,
        lastNotifiedAt: Long = 0L
    ) = ReminderEntity(
        id = 2L,
        address = "AD-IRCTCi",
        displayName = "IRCTC",
        type = ReminderType.TRAVEL_TRAIN.code,
        title = "Train 12951",
        pnr = "4512369870",
        journeyTimeDisplay = journeyTimeDisplay,
        dueTimestamp = dueTimestamp,
        isCompleted = isCompleted,
        isIgnored = isIgnored,
        snoozedUntil = snoozedUntil,
        lastNotifiedAt = lastNotifiedAt
    )

    @Test
    fun billReminder_fires24hBefore_9amDueDate_andOnceOverdueNextDay() {
        // Due date: 20 May 2026 (even if stored dueTimestamp is 18:30, bill schedule normalizes to 9 AM)
        val initial = billReminder(dueTimestamp = ts(2026, Calendar.MAY, 20, 18, 30))
        val schedule = ReminderNotificationScheduleCalculator.computeSchedule(initial, ist)

        assertEquals(ts(2026, Calendar.MAY, 19, 9, 0), schedule.before24hAt)
        assertEquals(ts(2026, Calendar.MAY, 20, 9, 0), schedule.dueDateAt)
        assertEquals(ts(2026, Calendar.MAY, 21, 9, 0), schedule.overdueAt)

        // Too early (19 May 08:59) -> no notification
        assertNull(
            ReminderNotificationScheduleCalculator.evaluateDueStage(
                initial,
                now = ts(2026, Calendar.MAY, 19, 8, 59),
                timeZone = ist
            )
        )

        // Stage 1: 19 May 09:00 -> BEFORE_24H
        val tBefore24h = ts(2026, Calendar.MAY, 19, 9, 5)
        assertEquals(
            ReminderNotificationStage.BEFORE_24H,
            ReminderNotificationScheduleCalculator.evaluateDueStage(initial, now = tBefore24h, timeZone = ist)
        )
        val afterStage1 = initial.copy(lastNotifiedAt = tBefore24h)
        // Must not repeat within BEFORE_24H window
        assertNull(
            ReminderNotificationScheduleCalculator.evaluateDueStage(
                afterStage1,
                now = ts(2026, Calendar.MAY, 19, 15, 0),
                timeZone = ist
            )
        )
        // Next scheduled trigger must be dueDateAt (20 May 09:00)
        assertEquals(
            schedule.dueDateAt,
            ReminderNotificationScheduleCalculator.nextTriggerAt(
                afterStage1,
                now = ts(2026, Calendar.MAY, 19, 15, 0),
                timeZone = ist
            )
        )

        // Stage 2: 20 May 09:00 -> DUE_DATE
        val tDueDate = ts(2026, Calendar.MAY, 20, 9, 2)
        assertEquals(
            ReminderNotificationStage.DUE_DATE,
            ReminderNotificationScheduleCalculator.evaluateDueStage(afterStage1, now = tDueDate, timeZone = ist)
        )
        val afterStage2 = afterStage1.copy(lastNotifiedAt = tDueDate)
        // Must not repeat within DUE_DATE window
        assertNull(
            ReminderNotificationScheduleCalculator.evaluateDueStage(
                afterStage2,
                now = ts(2026, Calendar.MAY, 20, 18, 0),
                timeZone = ist
            )
        )
        // Next scheduled trigger must be overdueAt (21 May 09:00)
        assertEquals(
            schedule.overdueAt,
            ReminderNotificationScheduleCalculator.nextTriggerAt(
                afterStage2,
                now = ts(2026, Calendar.MAY, 20, 18, 0),
                timeZone = ist
            )
        )

        // Stage 3: 21 May 09:00 (still unpaid) -> OVERDUE once
        val tOverdue = ts(2026, Calendar.MAY, 21, 9, 1)
        assertEquals(
            ReminderNotificationStage.OVERDUE,
            ReminderNotificationScheduleCalculator.evaluateDueStage(afterStage2, now = tOverdue, timeZone = ist)
        )
        val afterStage3 = afterStage2.copy(lastNotifiedAt = tOverdue)
        // Must NEVER repeat Overdue notification
        assertNull(
            ReminderNotificationScheduleCalculator.evaluateDueStage(
                afterStage3,
                now = ts(2026, Calendar.MAY, 21, 14, 0),
                timeZone = ist
            )
        )
        assertNull(
            ReminderNotificationScheduleCalculator.evaluateDueStage(
                afterStage3,
                now = ts(2026, Calendar.MAY, 22, 9, 0),
                timeZone = ist
            )
        )
        assertNull(
            ReminderNotificationScheduleCalculator.nextTriggerAt(
                afterStage3,
                now = ts(2026, Calendar.MAY, 21, 14, 0),
                timeZone = ist
            )
        )
    }

    @Test
    fun billReminder_paidDoesNotFireDueOrOverdue() {
        val paidBill = billReminder(
            dueTimestamp = ts(2026, Calendar.MAY, 20, 9, 0),
            isCompleted = true
        )
        assertNull(
            ReminderNotificationScheduleCalculator.evaluateDueStage(
                paidBill,
                now = ts(2026, Calendar.MAY, 20, 9, 0),
                timeZone = ist
            )
        )
        assertNull(
            ReminderNotificationScheduleCalculator.evaluateDueStage(
                paidBill,
                now = ts(2026, Calendar.MAY, 21, 9, 0),
                timeZone = ist
            )
        )
        assertNull(
            ReminderNotificationScheduleCalculator.nextTriggerAt(
                paidBill,
                now = ts(2026, Calendar.MAY, 19, 9, 0),
                timeZone = ist
            )
        )
    }

    @Test
    fun billReminder_respectsSnoozedUntilAndReFiresOnceAfterSnooze() {
        val due = ts(2026, Calendar.MAY, 20, 9, 0)
        val snoozedUntil = ts(2026, Calendar.MAY, 20, 12, 0)
        val snoozed = billReminder(
            dueTimestamp = due,
            snoozedUntil = snoozedUntil,
            lastNotifiedAt = 0L
        )

        // While snoozed (10:00 AM) -> suppressed
        assertNull(
            ReminderNotificationScheduleCalculator.evaluateDueStage(
                snoozed,
                now = ts(2026, Calendar.MAY, 20, 10, 0),
                timeZone = ist
            )
        )
        assertEquals(
            snoozedUntil,
            ReminderNotificationScheduleCalculator.nextTriggerAt(
                snoozed,
                now = ts(2026, Calendar.MAY, 20, 10, 0),
                timeZone = ist
            )
        )

        // At snooze expiry (12:00 PM) -> fires DUE_DATE
        assertEquals(
            ReminderNotificationStage.DUE_DATE,
            ReminderNotificationScheduleCalculator.evaluateDueStage(
                snoozed,
                now = snoozedUntil,
                timeZone = ist
            )
        )

        // Once notified after snooze expiry -> does not repeat
        val notifiedAfterSnooze = snoozed.copy(lastNotifiedAt = snoozedUntil)
        assertNull(
            ReminderNotificationScheduleCalculator.evaluateDueStage(
                notifiedAfterSnooze,
                now = ts(2026, Calendar.MAY, 20, 15, 0),
                timeZone = ist
            )
        )
    }

    @Test
    fun travelReminder_withJourneyTime_fires24hBeforeAnd3hBefore_noOverdue() {
        // Train departs 25 May 2026 at 16:30
        val departure = ts(2026, Calendar.MAY, 25, 16, 30)
        val train = travelReminder(dueTimestamp = departure, journeyTimeDisplay = "16:30")
        val schedule = ReminderNotificationScheduleCalculator.computeSchedule(train, ist)

        assertEquals(departure - TimeUnit.HOURS.toMillis(24L), schedule.before24hAt)
        assertEquals(departure - TimeUnit.HOURS.toMillis(3L), schedule.dueDateAt)
        assertNull(schedule.overdueAt)

        // 24 May 16:30 -> BEFORE_24H
        assertEquals(
            ReminderNotificationStage.BEFORE_24H,
            ReminderNotificationScheduleCalculator.evaluateDueStage(
                train,
                now = ts(2026, Calendar.MAY, 24, 16, 30),
                timeZone = ist
            )
        )
        val afterBefore24h = train.copy(lastNotifiedAt = ts(2026, Calendar.MAY, 24, 16, 30))

        // 25 May 13:29 (3h 1m before) -> still null
        assertNull(
            ReminderNotificationScheduleCalculator.evaluateDueStage(
                afterBefore24h,
                now = ts(2026, Calendar.MAY, 25, 13, 29),
                timeZone = ist
            )
        )

        // 25 May 13:30 (3h before) -> DUE_DATE
        assertEquals(
            ReminderNotificationStage.DUE_DATE,
            ReminderNotificationScheduleCalculator.evaluateDueStage(
                afterBefore24h,
                now = ts(2026, Calendar.MAY, 25, 13, 30),
                timeZone = ist
            )
        )
        val afterDueDate = afterBefore24h.copy(lastNotifiedAt = ts(2026, Calendar.MAY, 25, 13, 30))

        // Day after travel -> NO overdue notification
        assertNull(
            ReminderNotificationScheduleCalculator.evaluateDueStage(
                afterDueDate,
                now = ts(2026, Calendar.MAY, 26, 9, 0),
                timeZone = ist
            )
        )
    }

    @Test
    fun travelReminder_withoutJourneyTime_fires24hBeforeAnd8amOnTravelDay_noOverdue() {
        // Bus date 25 May 2026, no explicit departure time known
        val travel = travelReminder(
            dueTimestamp = ts(2026, Calendar.MAY, 25, 0, 0),
            journeyTimeDisplay = null
        )
        val schedule = ReminderNotificationScheduleCalculator.computeSchedule(travel, ist)

        assertEquals(ts(2026, Calendar.MAY, 24, 8, 0), schedule.before24hAt)
        assertEquals(ts(2026, Calendar.MAY, 25, 8, 0), schedule.dueDateAt)
        assertNull(schedule.overdueAt)

        assertEquals(
            ReminderNotificationStage.BEFORE_24H,
            ReminderNotificationScheduleCalculator.evaluateDueStage(
                travel,
                now = ts(2026, Calendar.MAY, 24, 8, 5),
                timeZone = ist
            )
        )
        val afterStage1 = travel.copy(lastNotifiedAt = ts(2026, Calendar.MAY, 24, 8, 5))

        assertNull(
            ReminderNotificationScheduleCalculator.evaluateDueStage(
                afterStage1,
                now = ts(2026, Calendar.MAY, 25, 7, 59),
                timeZone = ist
            )
        )
        assertEquals(
            ReminderNotificationStage.DUE_DATE,
            ReminderNotificationScheduleCalculator.evaluateDueStage(
                afterStage1,
                now = ts(2026, Calendar.MAY, 25, 8, 0),
                timeZone = ist
            )
        )
        val afterStage2 = afterStage1.copy(lastNotifiedAt = ts(2026, Calendar.MAY, 25, 8, 0))

        // No overdue alert on 26 May
        assertNull(
            ReminderNotificationScheduleCalculator.evaluateDueStage(
                afterStage2,
                now = ts(2026, Calendar.MAY, 26, 9, 0),
                timeZone = ist
            )
        )
    }

    @Test
    fun ignoredReminder_neverFiresNotificationsAndHasNoNextTrigger() {
        val ignoredBill = billReminder(
            dueTimestamp = ts(2026, Calendar.MAY, 20, 9, 0),
            isIgnored = true
        )
        assertNull(
            ReminderNotificationScheduleCalculator.evaluateDueStage(
                ignoredBill,
                now = ts(2026, Calendar.MAY, 19, 9, 0),
                timeZone = ist
            )
        )
        assertNull(
            ReminderNotificationScheduleCalculator.evaluateDueStage(
                ignoredBill,
                now = ts(2026, Calendar.MAY, 20, 9, 0),
                timeZone = ist
            )
        )
        assertNull(
            ReminderNotificationScheduleCalculator.evaluateDueStage(
                ignoredBill,
                now = ts(2026, Calendar.MAY, 21, 9, 0),
                timeZone = ist
            )
        )
        assertNull(
            ReminderNotificationScheduleCalculator.nextTriggerAt(
                ignoredBill,
                now = ts(2026, Calendar.MAY, 18, 9, 0),
                timeZone = ist
            )
        )
    }

    @Test
    fun snoozeOptions_support3_6_12_24HoursAndScheduleExactTarget() {
        assertEquals(listOf(3L, 6L, 12L, 24L), ReminderNotificationScheduleCalculator.SNOOZE_OPTION_HOURS)

        val now = ts(2026, Calendar.MAY, 20, 9, 0)
        val baseBill = billReminder(dueTimestamp = ts(2026, Calendar.MAY, 20, 9, 0))

        for (hours in ReminderNotificationScheduleCalculator.SNOOZE_OPTION_HOURS) {
            val target = ReminderNotificationScheduleCalculator.computeSnoozedUntil(now, hours)
            assertEquals(now + TimeUnit.HOURS.toMillis(hours), target)

            val snoozed = baseBill.copy(snoozedUntil = target, lastNotifiedAt = 0L)
            // Suppressed 1 minute before snooze expires
            assertNull(
                ReminderNotificationScheduleCalculator.evaluateDueStage(
                    snoozed,
                    now = target - TimeUnit.MINUTES.toMillis(1L),
                    timeZone = ist
                )
            )
            // Next scheduled trigger equals snoozedUntil
            assertEquals(
                target,
                ReminderNotificationScheduleCalculator.nextTriggerAt(
                    snoozed,
                    now = now + TimeUnit.MINUTES.toMillis(5L),
                    timeZone = ist
                )
            )
            // Fires once snooze expires (DUE_DATE for 3/6/12h, OVERDUE for 24h)
            val expectedStage = if (hours == 24L) {
                ReminderNotificationStage.OVERDUE
            } else {
                ReminderNotificationStage.DUE_DATE
            }
            assertEquals(
                expectedStage,
                ReminderNotificationScheduleCalculator.evaluateDueStage(
                    snoozed,
                    now = target,
                    timeZone = ist
                )
            )
        }
    }

    @Test
    fun formatSnoozedUntilLabel_handlesSameDayTomorrowAndLater() {
        val morning = ts(2026, Calendar.MAY, 20, 9, 0)
        val plus3h = ReminderNotificationScheduleCalculator.computeSnoozedUntil(morning, 3L)
        val plus24h = ReminderNotificationScheduleCalculator.computeSnoozedUntil(morning, 24L)
        val plus48h = ReminderNotificationScheduleCalculator.computeSnoozedUntil(morning, 48L)

        assertEquals(
            "Snoozed till 12:00 PM",
            ReminderNotificationScheduleCalculator.formatSnoozedUntilLabel(plus3h, morning, ist, Locale.US)
        )
        assertEquals(
            "Snoozed till Tomorrow, 9:00 AM",
            ReminderNotificationScheduleCalculator.formatSnoozedUntilLabel(plus24h, morning, ist, Locale.US)
        )
        assertEquals(
            "Snoozed till 22 May, 9:00 AM",
            ReminderNotificationScheduleCalculator.formatSnoozedUntilLabel(plus48h, morning, ist, Locale.US)
        )
    }

    @Test
    fun ignoreAndUnignoreOnScan_optimisticStateAndDedupeKeyStayConsistent() {
        val due = ts(2026, Calendar.MAY, 20, 9, 0)
        val key1 = ReminderParser.computeDedupeKey(
            type = ReminderType.BILL_CREDIT_CARD.code,
            address = "VM-HDFCBK",
            dueTimestamp = due,
            pnr = null,
            amountDisplay = "₹18,450"
        )
        val bill = billReminder(dueTimestamp = due).copy(id = 10L, dedupeKey = key1)
        val train = travelReminder(dueTimestamp = ts(2026, Calendar.MAY, 25, 16, 30)).copy(id = 11L)
        val completed = billReminder(dueTimestamp = due, isCompleted = true).copy(id = 12L)
        val initial = listOf(bill, train, completed)

        assertEquals(2, SmsAppViewModel.countActiveReminders(initial))

        // Ignore bill -> immediately excluded from active count & visible list
        val afterIgnore = SmsAppViewModel.applyReminderIgnoredOptimistically(initial, reminderId = 10L, ignored = true)
        assertTrue(afterIgnore.first { it.id == 10L }.isIgnored)
        assertEquals(1, SmsAppViewModel.countActiveReminders(afterIgnore))

        // Complete train -> active count drops to 0 immediately
        val afterComplete = SmsAppViewModel.applyReminderCompletedOptimistically(afterIgnore, reminderId = 11L, completed = true)
        assertTrue(afterComplete.first { it.id == 11L }.isCompleted)
        assertEquals(0, SmsAppViewModel.countActiveReminders(afterComplete))

        // Snooze bill with 6h -> snoozedUntil updated and lastNotifiedAt reset
        val snoozedTarget = ReminderNotificationScheduleCalculator.computeSnoozedUntil(due, 6L)
        val afterSnooze = SmsAppViewModel.applyReminderSnoozedOptimistically(initial, reminderId = 10L, snoozedUntil = snoozedTarget)
        assertEquals(snoozedTarget, afterSnooze.first { it.id == 10L }.snoozedUntil)
        assertEquals(0L, afterSnooze.first { it.id == 10L }.lastNotifiedAt)

        // Scan SMS unignores all ignored reminders while preserving the exact same dedupeKey
        val afterScanUnignore = SmsAppViewModel.applyUnignoreAllOptimistically(afterIgnore)
        val restoredBill = afterScanUnignore.first { it.id == 10L }
        assertFalse(restoredBill.isIgnored)
        assertEquals(key1, restoredBill.dedupeKey)
        assertEquals(2, SmsAppViewModel.countActiveReminders(afterScanUnignore))
    }
}
