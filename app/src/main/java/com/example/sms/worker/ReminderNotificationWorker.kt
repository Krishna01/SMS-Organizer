package com.example.sms.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.SmsManagerDatabase
import com.example.sms.notification.SmsNotificationHelper
import java.util.concurrent.TimeUnit

/**
 * Local, offline WorkManager worker that checks upcoming and overdue bill/travel
 * reminders and posts local due-date notifications with Snooze and Mark Paid/Done actions.
 */
class ReminderNotificationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val db = SmsManagerDatabase.getInstance(applicationContext)
        val reminderDao = db.reminderDao()
        val now = System.currentTimeMillis()
        val lookaheadWindowMs = TimeUnit.HOURS.toMillis(24L)
        val maxOverdueWindowMs = TimeUnit.DAYS.toMillis(7L)

        val activeReminders = reminderDao.getAllSync().filter { !it.isCompleted }
        for (reminder in activeReminders) {
            if (reminder.snoozedUntil > now) continue

            val timeUntilDue = reminder.dueTimestamp - now
            val isWithinAlertWindow = timeUntilDue <= lookaheadWindowMs && timeUntilDue >= -maxOverdueWindowMs
            if (!isWithinAlertWindow) continue

            val alreadyNotified = reminder.lastNotifiedAt > 0L && reminder.lastNotifiedAt >= reminder.snoozedUntil
            if (alreadyNotified) continue

            SmsNotificationHelper.showReminderNotification(
                context = applicationContext,
                reminder = reminder,
                isOverdue = timeUntilDue < 0L
            )
            reminderDao.setLastNotifiedAt(reminder.id, now)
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

    fun scheduleForReminder(context: Context, reminderId: Long, dueTimestamp: Long, snoozedUntil: Long = 0L) {
        val now = System.currentTimeMillis()
        val targetTrigger = when {
            snoozedUntil > now -> snoozedUntil
            else -> (dueTimestamp - TimeUnit.HOURS.toMillis(24L)).coerceAtLeast(now + 5_000L)
        }
        val delay = (targetTrigger - now).coerceAtLeast(0L)
        // Schedule only if within 30 days so WorkManager stays lightweight
        if (delay <= TimeUnit.DAYS.toMillis(30L)) {
            scheduleCheckAfterDelay(context, uniqueKey = reminderId.toString(), delayMillis = delay)
        }
    }
}
