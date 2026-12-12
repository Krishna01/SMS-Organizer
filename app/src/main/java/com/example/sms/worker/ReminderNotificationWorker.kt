package com.example.sms.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.ReminderEntity
import com.example.data.local.SmsManagerDatabase
import com.example.domain.ReminderType
import com.example.sms.notification.SmsNotificationHelper
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

enum class ReminderNotificationStage {
    BEFORE_24H,
    DUE_DATE,
    OVERDUE
}

data class ReminderNotificationSchedule(
    val before24hAt: Long,
    val dueDateAt: Long,
    val overdueAt: Long?
)

/**
 * Pure-Kotlin, deterministic schedule calculator for reminder notifications:
 * - Bills: 24h before 9 AM due date, 9 AM on due date, and once as Overdue at 9 AM the day after if unpaid.
 * - Travel (known journey time): 24h before journey time and 3h before journey time.
 * - Travel (unknown journey time): 24h before 8 AM travel day and 8 AM on travel day.
 * - Manual: 24h before chosen due timestamp and at chosen due timestamp.
 *
 * Per-stage non-repetition uses ReminderEntity.lastNotifiedAt without extra schema columns
 * because stage trigger timestamps are strictly increasing (before24hAt < dueDateAt < overdueAt).
 */
object ReminderNotificationScheduleCalculator {

    val SNOOZE_OPTION_HOURS: List<Long> = listOf(3L, 6L, 12L, 24L)

    private val ONE_DAY_MS = TimeUnit.HOURS.toMillis(24L)
    private val THREE_HOURS_MS = TimeUnit.HOURS.toMillis(3L)
    private val MAX_NON_BILL_GRACE_MS = TimeUnit.HOURS.toMillis(24L)
    private val MAX_OVERDUE_WINDOW_MS = TimeUnit.DAYS.toMillis(7L)

    fun computeSnoozedUntil(now: Long, hours: Long): Long {
        val safeHours = hours.coerceAtLeast(1L)
        return now + TimeUnit.HOURS.toMillis(safeHours)
    }

    fun formatSnoozedUntilLabel(
        snoozedUntil: Long,
        now: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.getDefault()
    ): String {
        val nowCal = Calendar.getInstance(timeZone).apply { timeInMillis = now }
        val targetCal = Calendar.getInstance(timeZone).apply { timeInMillis = snoozedUntil }
        val sameYear = nowCal.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR)
        val sameDay = sameYear && nowCal.get(Calendar.DAY_OF_YEAR) == targetCal.get(Calendar.DAY_OF_YEAR)

        val tomorrowCal = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
        val isTomorrow = tomorrowCal.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR) &&
            tomorrowCal.get(Calendar.DAY_OF_YEAR) == targetCal.get(Calendar.DAY_OF_YEAR)

        val timeFmt = SimpleDateFormat("h:mm a", locale).apply { this.timeZone = timeZone }
        val dateTimeFmt = SimpleDateFormat("dd MMM, h:mm a", locale).apply { this.timeZone = timeZone }
        val date = Date(snoozedUntil)

        return when {
            sameDay -> "Snoozed till ${timeFmt.format(date)}"
            isTomorrow -> "Snoozed till Tomorrow, ${timeFmt.format(date)}"
            else -> "Snoozed till ${dateTimeFmt.format(date)}"
        }
    }

    fun computeSchedule(
        reminder: ReminderEntity,
        timeZone: TimeZone = TimeZone.getDefault()
    ): ReminderNotificationSchedule {
        val reminderType = ReminderType.fromCode(reminder.type)
        val isTravel = reminderType == ReminderType.TRAVEL_TRAIN || reminderType == ReminderType.TRAVEL_BUS

        return when {
            reminderType.isBill -> {
                val dueDate9Am = atLocalTimeOnDay(
                    timestamp = reminder.dueTimestamp,
                    dayOffset = 0,
                    hourOfDay = 9,
                    minute = 0,
                    timeZone = timeZone
                )
                val overdue9Am = atLocalTimeOnDay(
                    timestamp = reminder.dueTimestamp,
                    dayOffset = 1,
                    hourOfDay = 9,
                    minute = 0,
                    timeZone = timeZone
                )
                ReminderNotificationSchedule(
                    before24hAt = dueDate9Am - ONE_DAY_MS,
                    dueDateAt = dueDate9Am,
                    overdueAt = overdue9Am
                )
            }

            isTravel && !reminder.journeyTimeDisplay.isNullOrBlank() -> {
                ReminderNotificationSchedule(
                    before24hAt = reminder.dueTimestamp - ONE_DAY_MS,
                    dueDateAt = reminder.dueTimestamp - THREE_HOURS_MS,
                    overdueAt = null
                )
            }

            isTravel -> {
                val travelDay8Am = atLocalTimeOnDay(
                    timestamp = reminder.dueTimestamp,
                    dayOffset = 0,
                    hourOfDay = 8,
                    minute = 0,
                    timeZone = timeZone
                )
                ReminderNotificationSchedule(
                    before24hAt = travelDay8Am - ONE_DAY_MS,
                    dueDateAt = travelDay8Am,
                    overdueAt = null
                )
            }

            else -> {
                ReminderNotificationSchedule(
                    before24hAt = reminder.dueTimestamp - ONE_DAY_MS,
                    dueDateAt = reminder.dueTimestamp,
                    overdueAt = null
                )
            }
        }
    }

    /**
     * Returns the notification stage that should fire right now at [now], or null if
     * completed, snoozed, outside alert windows, or already notified for this stage.
     */
    fun evaluateDueStage(
        reminder: ReminderEntity,
        now: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): ReminderNotificationStage? {
        if (reminder.isCompleted || reminder.isIgnored) return null
        if (reminder.snoozedUntil > now) return null

        val schedule = computeSchedule(reminder, timeZone)
        val (stage, triggerAt) = when {
            schedule.overdueAt != null && now >= schedule.overdueAt -> {
                if (now > schedule.overdueAt + MAX_OVERDUE_WINDOW_MS) return null
                ReminderNotificationStage.OVERDUE to schedule.overdueAt
            }

            now >= schedule.dueDateAt -> {
                if (schedule.overdueAt == null && now > schedule.dueDateAt + MAX_NON_BILL_GRACE_MS) {
                    return null
                }
                ReminderNotificationStage.DUE_DATE to schedule.dueDateAt
            }

            now >= schedule.before24hAt -> {
                ReminderNotificationStage.BEFORE_24H to schedule.before24hAt
            }

            else -> return null
        }

        val alreadyNotifiedForStage =
            reminder.lastNotifiedAt >= triggerAt && reminder.lastNotifiedAt >= reminder.snoozedUntil
        if (alreadyNotifiedForStage) return null

        return stage
    }

    /**
     * Computes the next timestamp when WorkManager should wake up for [reminder], or null
     * if completed or no future notification stages remain.
     */
    fun nextTriggerAt(
        reminder: ReminderEntity,
        now: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long? {
        if (reminder.isCompleted || reminder.isIgnored) return null
        if (reminder.snoozedUntil > now) return reminder.snoozedUntil
        if (evaluateDueStage(reminder, now, timeZone) != null) return now + 5_000L

        val schedule = computeSchedule(reminder, timeZone)
        return listOfNotNull(schedule.before24hAt, schedule.dueDateAt, schedule.overdueAt)
            .firstOrNull { triggerAt -> triggerAt > now && reminder.lastNotifiedAt < triggerAt }
    }

    private fun atLocalTimeOnDay(
        timestamp: Long,
        dayOffset: Int,
        hourOfDay: Int,
        minute: Int,
        timeZone: TimeZone
    ): Long {
        return Calendar.getInstance(timeZone).apply {
            timeInMillis = timestamp
            if (dayOffset != 0) {
                add(Calendar.DAY_OF_YEAR, dayOffset)
            }
            set(Calendar.HOUR_OF_DAY, hourOfDay)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}

/**
 * Local, offline WorkManager worker that checks upcoming, due-date, and overdue bill/travel
 * reminders and posts stage-aware local notifications with Snooze and Mark Paid/Done actions.
 */
class ReminderNotificationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val db = SmsManagerDatabase.getInstance(applicationContext)
        val reminderDao = db.reminderDao()
        val now = System.currentTimeMillis()

        val activeReminders = reminderDao.getAllSync().filter { !it.isCompleted && !it.isIgnored }
        for (reminder in activeReminders) {
            val stage = ReminderNotificationScheduleCalculator.evaluateDueStage(
                reminder = reminder,
                now = now
            )
            if (stage != null) {
                SmsNotificationHelper.showReminderNotification(
                    context = applicationContext,
                    reminder = reminder,
                    stage = stage
                )
                reminderDao.setLastNotifiedAt(reminder.id, now)
                ReminderNotificationScheduler.scheduleForReminder(
                    context = applicationContext,
                    reminder = reminder.copy(lastNotifiedAt = now)
                )
            } else if (reminder.snoozedUntil in 1L..now) {
                // Snooze expired before the next stage window opened; schedule the upcoming stage.
                ReminderNotificationScheduler.scheduleForReminder(
                    context = applicationContext,
                    reminder = reminder
                )
            }
        }
        return Result.success()
    }
}

object ReminderNotificationScheduler {
    private const val PERIODIC_WORK_NAME = "sms_manager_reminder_periodic_check"
    private const val ONE_TIME_WORK_PREFIX = "sms_manager_reminder_once_"

    fun ensurePeriodicSchedule(context: Context) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        val request = PeriodicWorkRequestBuilder<ReminderNotificationWorker>(
            repeatInterval = 1L,
            repeatIntervalTimeUnit = TimeUnit.HOURS
        ).build()
        workManager.enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun scheduleCheckAfterDelay(context: Context, uniqueKey: String, delayMillis: Long) {
        val safeDelay = delayMillis.coerceAtLeast(0L)
        val request = OneTimeWorkRequestBuilder<ReminderNotificationWorker>()
            .setInitialDelay(safeDelay, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            ONE_TIME_WORK_PREFIX + uniqueKey,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun scheduleForReminder(context: Context, reminder: ReminderEntity) {
        if (reminder.isCompleted || reminder.isIgnored) {
            cancelForReminder(context, reminder.id)
            return
        }
        val now = System.currentTimeMillis()
        val targetTrigger = ReminderNotificationScheduleCalculator.nextTriggerAt(
            reminder = reminder,
            now = now
        ) ?: return
        val delay = (targetTrigger - now).coerceAtLeast(0L)
        // Schedule only if within 30 days so WorkManager stays lightweight
        if (delay <= TimeUnit.DAYS.toMillis(30L)) {
            scheduleCheckAfterDelay(context, uniqueKey = reminder.id.toString(), delayMillis = delay)
        }
    }

    fun cancelForReminder(context: Context, reminderId: Long) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork(ONE_TIME_WORK_PREFIX + reminderId.toString())
    }
}
