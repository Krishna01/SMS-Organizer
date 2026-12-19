package com.example.sms.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.example.R
import com.example.data.SmsRepository
import com.example.data.UserPreferencesRepository
import com.example.data.local.MessageMetaEntity
import com.example.data.local.OtpRecordEntity
import com.example.data.local.SmsManagerDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val messageId = intent.getLongExtra(EXTRA_MESSAGE_ID, -1L)
        val threadId = intent.getLongExtra(EXTRA_THREAD_ID, -1L)
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)

        when (action) {
            ACTION_COPY_OTP -> {
                val otp = intent.getStringExtra(EXTRA_OTP_CODE).orEmpty()
                val address = intent.getStringExtra(EXTRA_ADDRESS).orEmpty()
                val displayName = intent.getStringExtra(EXTRA_DISPLAY_NAME).orEmpty()
                val body = intent.getStringExtra(EXTRA_BODY).orEmpty()
                val timestamp = intent.getLongExtra(EXTRA_TIMESTAMP, System.currentTimeMillis())
                val pendingResult = goAsync()
                val appContext = context.applicationContext
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val prefs = UserPreferencesRepository(appContext).getCurrentPreferences()
                        if (otp.isNotBlank()) {
                            withContext(Dispatchers.Main) {
                                SmsNotificationHelper.copyOtpToClipboard(
                                    context = appContext,
                                    otp = otp,
                                    markSensitive = prefs.sensitiveOtpClipboard
                                )
                                Toast.makeText(
                                    appContext,
                                    appContext.getString(R.string.otp_copied_toast, otp),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            if (messageId > 0L && body.isNotBlank()) {
                                SmsManagerDatabase.getInstance(appContext).otpRecordDao().upsert(
                                    OtpRecordEntity(
                                        smsId = messageId,
                                        threadId = threadId,
                                        address = address,
                                        displayName = displayName.ifBlank { address.ifBlank { "Unknown" } },
                                        body = body,
                                        otpCode = otp,
                                        timestamp = timestamp
                                    )
                                )
                            }
                        }
                        if (prefs.autoMarkReadOnOtpCopy) {
                            SmsRepository(appContext).markMessageAsReadSync(messageId, threadId)
                            if (threadId > 0L) {
                                UserPreferencesRepository(appContext).markThreadsLocallyRead(
                                    mapOf(threadId to maxOf(timestamp, System.currentTimeMillis()))
                                )
                            }
                        }
                    } finally {
                        if (notificationId >= 0) {
                            NotificationManagerCompat.from(appContext).cancel(notificationId)
                        }
                        pendingResult.finish()
                    }
                }
            }

            ACTION_DIRECT_REPLY -> {
                val replyText = RemoteInput.getResultsFromIntent(intent)
                    ?.getCharSequence(SmsNotificationHelper.KEY_DIRECT_REPLY)
                    ?.toString()
                    ?.trim()
                    .orEmpty()
                val address = intent.getStringExtra(EXTRA_ADDRESS).orEmpty()
                if (replyText.isBlank() || address.isBlank()) return
                val pendingResult = goAsync()
                val appContext = context.applicationContext
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val repo = SmsRepository(appContext)
                        val sendResult = repo.sendSms(address = address, body = replyText)
                        if (threadId > 0L) {
                            repo.markMessageAsReadSync(-1L, threadId)
                        }
                        withContext(Dispatchers.Main) {
                            val toastMsg = if (sendResult.success) {
                                "Reply sent"
                            } else {
                                sendResult.errorMessage ?: "Could not send reply"
                            }
                            Toast.makeText(appContext, toastMsg, Toast.LENGTH_SHORT).show()
                        }
                    } finally {
                        if (notificationId >= 0) {
                            NotificationManagerCompat.from(appContext).cancel(notificationId)
                        }
                        pendingResult.finish()
                    }
                }
            }

            ACTION_DELETE_MESSAGE -> {
                val address = intent.getStringExtra(EXTRA_ADDRESS).orEmpty()
                val displayName = intent.getStringExtra(EXTRA_DISPLAY_NAME).orEmpty()
                val body = intent.getStringExtra(EXTRA_BODY).orEmpty()
                val timestamp = intent.getLongExtra(EXTRA_TIMESTAMP, System.currentTimeMillis())
                val pendingResult = goAsync()
                val appContext = context.applicationContext
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val db = SmsManagerDatabase.getInstance(appContext)
                        val now = System.currentTimeMillis()
                        if (messageId > 0L) {
                            val existing = db.messageMetaDao().getBySmsId(messageId)
                            db.messageMetaDao().upsert(
                                (existing ?: MessageMetaEntity(
                                    smsId = messageId,
                                    threadId = threadId,
                                    address = address,
                                    displayName = displayName.ifBlank { address.ifBlank { "Unknown" } },
                                    body = body,
                                    timestamp = timestamp,
                                    isIncoming = true
                                )).copy(
                                    displayName = displayName.ifBlank { existing?.displayName ?: address.ifBlank { "Unknown" } },
                                    isDeleted = true,
                                    deletedAt = now,
                                    updatedAt = now
                                )
                            )
                        }
                        SmsRepository(appContext).markMessageAsReadSync(messageId, threadId)
                        if (threadId > 0L) {
                            UserPreferencesRepository(appContext).markThreadsLocallyRead(
                                mapOf(threadId to maxOf(timestamp, now))
                            )
                            db.conversationCacheDao().deleteByThreadIds(listOf(threadId))
                        } else {
                            db.conversationCacheDao().clearAll()
                        }
                        withContext(Dispatchers.Main) {
                            Toast.makeText(
                                appContext,
                                appContext.getString(R.string.otp_deleted_toast),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    } finally {
                        if (notificationId >= 0) {
                            NotificationManagerCompat.from(appContext).cancel(notificationId)
                        }
                        pendingResult.finish()
                    }
                }
            }

            ACTION_MARK_READ -> {
                val pendingResult = goAsync()
                val appContext = context.applicationContext
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        SmsRepository(appContext).markMessageAsReadSync(messageId, threadId)
                        if (threadId > 0L) {
                            UserPreferencesRepository(appContext).markThreadsLocallyRead(
                                mapOf(threadId to System.currentTimeMillis())
                            )
                        }
                    } finally {
                        if (notificationId >= 0) {
                            NotificationManagerCompat.from(appContext).cancel(notificationId)
                        }
                        pendingResult.finish()
                    }
                }
            }

            ACTION_REMINDER_SNOOZE -> {
                val reminderId = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
                if (reminderId <= 0L) return
                val pendingResult = goAsync()
                val appContext = context.applicationContext
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val dao = com.example.data.local.SmsManagerDatabase.getInstance(appContext).reminderDao()
                        val existing = dao.getById(reminderId)
                        if (existing != null && !existing.isCompleted && !existing.isIgnored) {
                            val snoozeDelayMs = java.util.concurrent.TimeUnit.HOURS.toMillis(3L)
                            val snoozedUntil = System.currentTimeMillis() + snoozeDelayMs
                            dao.setSnoozedUntil(reminderId, snoozedUntil)
                            com.example.sms.worker.ReminderNotificationScheduler.scheduleCheckAfterDelay(
                                context = appContext,
                                uniqueKey = reminderId.toString(),
                                delayMillis = snoozeDelayMs
                            )
                            withContext(Dispatchers.Main) {
                                Toast.makeText(appContext, "Reminder snoozed for 3 hours", Toast.LENGTH_SHORT).show()
                            }
                        }
                    } finally {
                        if (notificationId >= 0) {
                            NotificationManagerCompat.from(appContext).cancel(notificationId)
                        }
                        pendingResult.finish()
                    }
                }
            }

            ACTION_REMINDER_COMPLETE -> {
                val reminderId = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
                if (reminderId <= 0L) return
                val pendingResult = goAsync()
                val appContext = context.applicationContext
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val dao = com.example.data.local.SmsManagerDatabase.getInstance(appContext).reminderDao()
                        dao.setCompleted(reminderId, true)
                        com.example.sms.worker.ReminderNotificationScheduler.cancelForReminder(
                            context = appContext,
                            reminderId = reminderId
                        )
                        SmsNotificationHelper.cancelReminderNotification(appContext, reminderId)
                        withContext(Dispatchers.Main) {
                            Toast.makeText(appContext, "Reminder marked completed", Toast.LENGTH_SHORT).show()
                        }
                    } finally {
                        if (notificationId >= 0) {
                            NotificationManagerCompat.from(appContext).cancel(notificationId)
                        }
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_MARK_READ = "com.example.action.NOTIFICATION_MARK_READ"
        const val ACTION_COPY_OTP = "com.example.action.NOTIFICATION_COPY_OTP"
        const val ACTION_DELETE_MESSAGE = "com.example.action.NOTIFICATION_DELETE_MESSAGE"
        const val ACTION_DIRECT_REPLY = "com.example.action.NOTIFICATION_DIRECT_REPLY"
        const val ACTION_REMINDER_SNOOZE = "com.example.action.REMINDER_SNOOZE"
        const val ACTION_REMINDER_COMPLETE = "com.example.action.REMINDER_COMPLETE"
        const val EXTRA_MESSAGE_ID = "extra_message_id"
        const val EXTRA_THREAD_ID = "extra_thread_id"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val EXTRA_OTP_CODE = "extra_otp_code"
        const val EXTRA_ADDRESS = "extra_address"
        const val EXTRA_DISPLAY_NAME = "extra_display_name"
        const val EXTRA_BODY = "extra_body"
        const val EXTRA_TIMESTAMP = "extra_timestamp"
        const val EXTRA_REMINDER_ID = "extra_reminder_id"
    }
}
