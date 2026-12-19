package com.example.sms.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import com.example.MainActivity
import com.example.R
import com.example.data.DefaultSmsRoleHelper
import com.example.data.local.ReminderEntity
import com.example.domain.OtpDetectionPolicy
import com.example.domain.ReminderType
import com.example.model.ClassificationResult
import com.example.model.SmsCategory
import com.example.sms.worker.ReminderNotificationStage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class OtpNotificationSpec(
    val title: String,
    val subText: String,
    val collapsedText: String,
    val bigText: String,
    val isPrivateOnLockScreen: Boolean,
    val publicTitle: String,
    val publicText: String,
    val actions: List<String>
)

fun buildOtpNotificationSpec(
    otpCode: String,
    senderDisplayName: String,
    body: String,
    showOtpOnLockScreen: Boolean
): OtpNotificationSpec = OtpNotificationSpec(
    title = "OTP $otpCode",
    subText = senderDisplayName,
    collapsedText = "$senderDisplayName · $body",
    bigText = body,
    isPrivateOnLockScreen = !showOtpOnLockScreen,
    publicTitle = "OTP received",
    publicText = "Unlock to view message",
    actions = listOf(
        NotificationActionReceiver.ACTION_COPY_OTP,
        NotificationActionReceiver.ACTION_DELETE_MESSAGE,
        NotificationActionReceiver.ACTION_MARK_READ
    )
)

object SmsNotificationHelper {

    const val CHANNEL_PERSONAL = "sms_channel_personal"
    const val CHANNEL_OTP = "sms_channel_otp"
    const val CHANNEL_TRANSACTIONS = "sms_channel_transactions"
    const val CHANNEL_PROMOTIONS = "sms_channel_promotions"
    const val CHANNEL_REMINDERS = "sms_channel_reminders"

    const val GROUP_SMS_MESSAGES = "com.example.sms.GROUP_INCOMING"
    const val KEY_DIRECT_REPLY = "key_sms_direct_reply"

    const val EXTRA_OPEN_THREAD_ID = "extra_open_thread_id"
    const val EXTRA_OPEN_ADDRESS = "extra_open_address"
    const val EXTRA_OPEN_REMINDERS_TAB = "extra_open_reminders_tab"

    fun createNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val channels = listOf(
            NotificationChannel(
                CHANNEL_PERSONAL,
                context.getString(R.string.channel_personal_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_personal_desc)
                enableVibration(true)
            },
            NotificationChannel(
                CHANNEL_OTP,
                context.getString(R.string.channel_otp_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_otp_desc)
                enableVibration(true)
            },
            NotificationChannel(
                CHANNEL_TRANSACTIONS,
                context.getString(R.string.channel_transactions_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.channel_transactions_desc)
            },
            NotificationChannel(
                CHANNEL_PROMOTIONS,
                context.getString(R.string.channel_promotions_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.channel_promotions_desc)
            },
            NotificationChannel(
                CHANNEL_REMINDERS,
                context.getString(R.string.channel_reminders_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_reminders_desc)
                enableVibration(true)
            }
        )
        manager.createNotificationChannels(channels)
    }

    fun showIncomingSmsNotification(
        context: Context,
        messageId: Long,
        threadId: Long,
        address: String,
        displayName: String,
        body: String,
        classification: ClassificationResult,
        showOtpOnLockScreen: Boolean = false
    ) {
        if (!DefaultSmsRoleHelper.hasNotificationPermission(context)) return
        createNotificationChannels(context)

        val otpCode = classification.extractedOtp
            ?.takeIf { it.isNotBlank() && OtpDetectionPolicy.isOtpCandidate(body) }
        val isOtpNotification = otpCode != null
        val timestamp = System.currentTimeMillis()

        val channelId = if (isOtpNotification) {
            CHANNEL_OTP
        } else {
            when (classification.category) {
                SmsCategory.PERSONAL -> CHANNEL_PERSONAL
                SmsCategory.OTPS -> CHANNEL_OTP
                SmsCategory.TRANSACTIONS -> CHANNEL_TRANSACTIONS
                SmsCategory.PROMOTIONS -> CHANNEL_PROMOTIONS
            }
        }

        val notificationId = computeNotificationId(threadId, address)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_THREAD_ID, threadId)
            putExtra(EXTRA_OPEN_ADDRESS, address)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val markReadIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_MARK_READ
            putExtra(NotificationActionReceiver.EXTRA_MESSAGE_ID, messageId)
            putExtra(NotificationActionReceiver.EXTRA_THREAD_ID, threadId)
            putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val markReadPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId + 10_000,
            markReadIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.sym_action_chat)
            .setContentIntent(contentPendingIntent)
            .setAutoCancel(true)
            .setGroup(GROUP_SMS_MESSAGES)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(
                when {
                    isOtpNotification -> NotificationCompat.PRIORITY_HIGH
                    classification.category == SmsCategory.PERSONAL ||
                        classification.category == SmsCategory.OTPS -> NotificationCompat.PRIORITY_HIGH
                    classification.category == SmsCategory.TRANSACTIONS -> NotificationCompat.PRIORITY_DEFAULT
                    else -> NotificationCompat.PRIORITY_LOW
                }
            )

        if (isOtpNotification && otpCode != null) {
            val spec = buildOtpNotificationSpec(
                otpCode = otpCode,
                senderDisplayName = displayName,
                body = body,
                showOtpOnLockScreen = showOtpOnLockScreen
            )
            val titleText = context.getString(R.string.notif_otp_title, otpCode)
            builder
                .setContentTitle(titleText)
                .setSubText(spec.subText)
                .setContentText(spec.collapsedText)
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .setBigContentTitle(titleText)
                        .setSummaryText(spec.subText)
                        .bigText(spec.bigText)
                )

            if (spec.isPrivateOnLockScreen) {
                val publicNotification = NotificationCompat.Builder(context, channelId)
                    .setSmallIcon(android.R.drawable.sym_action_chat)
                    .setContentTitle(context.getString(R.string.notif_otp_public_title))
                    .setContentText(context.getString(R.string.notif_otp_public_text))
                    .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .build()
                builder
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setPublicVersion(publicNotification)
            } else {
                builder.setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            }

            // Action 1: Copy OTP (sensitive clipboard, replicates to Manage OTPs, dismisses)
            val copyOtpIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_COPY_OTP
                putExtra(NotificationActionReceiver.EXTRA_OTP_CODE, otpCode)
                putExtra(NotificationActionReceiver.EXTRA_MESSAGE_ID, messageId)
                putExtra(NotificationActionReceiver.EXTRA_THREAD_ID, threadId)
                putExtra(NotificationActionReceiver.EXTRA_ADDRESS, address)
                putExtra(NotificationActionReceiver.EXTRA_DISPLAY_NAME, displayName)
                putExtra(NotificationActionReceiver.EXTRA_BODY, body)
                putExtra(NotificationActionReceiver.EXTRA_TIMESTAMP, timestamp)
                putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            }
            val copyOtpPendingIntent = PendingIntent.getBroadcast(
                context,
                notificationId + 20_000,
                copyOtpIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(
                android.R.drawable.ic_menu_edit,
                context.getString(R.string.notif_action_copy),
                copyOtpPendingIntent
            )

            // Action 2: Delete (soft-deletes into Deleted, dismisses, updates unread/badges)
            val deleteIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_DELETE_MESSAGE
                putExtra(NotificationActionReceiver.EXTRA_MESSAGE_ID, messageId)
                putExtra(NotificationActionReceiver.EXTRA_THREAD_ID, threadId)
                putExtra(NotificationActionReceiver.EXTRA_ADDRESS, address)
                putExtra(NotificationActionReceiver.EXTRA_DISPLAY_NAME, displayName)
                putExtra(NotificationActionReceiver.EXTRA_BODY, body)
                putExtra(NotificationActionReceiver.EXTRA_TIMESTAMP, timestamp)
                putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            }
            val deletePendingIntent = PendingIntent.getBroadcast(
                context,
                notificationId + 60_000,
                deleteIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(
                android.R.drawable.ic_menu_delete,
                context.getString(R.string.notif_action_delete),
                deletePendingIntent
            )

            // Action 3: Mark as Read
            builder.addAction(
                android.R.drawable.ic_menu_view,
                context.getString(R.string.notif_action_mark_read),
                markReadPendingIntent
            )
        } else {
            builder
                .setContentTitle(displayName)
                .setContentText(body)

            if (classification.category == SmsCategory.PERSONAL) {
                val senderPerson = Person.Builder().setName(displayName).build()
                val messagingStyle = NotificationCompat.MessagingStyle(
                    Person.Builder().setName("Me").build()
                ).addMessage(body, timestamp, senderPerson)
                builder.setStyle(messagingStyle)
            } else {
                val subHeader = buildString {
                    append(classification.category.label)
                    classification.transactionInfo?.amountDisplay?.let {
                        append(" · ")
                        append(it)
                    }
                }
                builder.setSubText(subHeader)
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(body))
            }

            // Inline Quick Reply on Personal SMS when Default SMS App with SEND_SMS permission
            if (classification.category == SmsCategory.PERSONAL &&
                address.isNotBlank() &&
                DefaultSmsRoleHelper.hasSendSmsPermission(context)
            ) {
                val remoteInput = RemoteInput.Builder(KEY_DIRECT_REPLY)
                    .setLabel("Reply to $displayName")
                    .build()
                val replyIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                    action = NotificationActionReceiver.ACTION_DIRECT_REPLY
                    putExtra(NotificationActionReceiver.EXTRA_ADDRESS, address)
                    putExtra(NotificationActionReceiver.EXTRA_THREAD_ID, threadId)
                    putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
                }
                val replyFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val replyPendingIntent = PendingIntent.getBroadcast(
                    context,
                    notificationId + 50_000,
                    replyIntent,
                    replyFlags
                )
                val replyAction = NotificationCompat.Action.Builder(
                    android.R.drawable.ic_menu_send,
                    "Reply",
                    replyPendingIntent
                )
                    .addRemoteInput(remoteInput)
                    .setAllowGeneratedReplies(true)
                    .build()
                builder.addAction(replyAction)
            }

            // Inline Mark as Read action
            builder.addAction(
                android.R.drawable.ic_menu_view,
                context.getString(R.string.notif_action_mark_read),
                markReadPendingIntent
            )
        }

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        }
    }

    fun cancelThreadNotification(context: Context, threadId: Long, address: String = "") {
        val id = computeNotificationId(threadId, address)
        NotificationManagerCompat.from(context).cancel(id)
    }

    fun showReminderNotification(
        context: Context,
        reminder: ReminderEntity,
        stage: ReminderNotificationStage
    ) {
        if (!DefaultSmsRoleHelper.hasNotificationPermission(context)) return
        createNotificationChannels(context)

        val isOverdueStage = stage == ReminderNotificationStage.OVERDUE
        val notifId = if (isOverdueStage) {
            computeOverdueReminderNotificationId(reminder.id)
        } else {
            computeReminderNotificationId(reminder.id)
        }
        val reminderType = ReminderType.fromCode(reminder.type)
        val isTravel = reminderType == ReminderType.TRAVEL_TRAIN || reminderType == ReminderType.TRAVEL_BUS
        val datePattern = if (reminderType.isBill || (isTravel && reminder.journeyTimeDisplay.isNullOrBlank())) {
            "dd MMM"
        } else {
            "dd MMM, h:mm a"
        }
        val dueFormatted = SimpleDateFormat(datePattern, Locale.getDefault())
            .format(Date(reminder.dueTimestamp))

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_REMINDERS_TAB, true)
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_REMINDER_SNOOZE
            putExtra(NotificationActionReceiver.EXTRA_REMINDER_ID, reminder.id)
            putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notifId)
        }
        val snoozePendingIntent = PendingIntent.getBroadcast(
            context,
            notifId + 30_000,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val completeIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_REMINDER_COMPLETE
            putExtra(NotificationActionReceiver.EXTRA_REMINDER_ID, reminder.id)
            putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notifId)
        }
        val completePendingIntent = PendingIntent.getBroadcast(
            context,
            notifId + 40_000,
            completeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val titlePrefix = when (stage) {
            ReminderNotificationStage.BEFORE_24H -> if (reminderType.isBill) "Due Tomorrow: " else "Tomorrow: "
            ReminderNotificationStage.DUE_DATE -> when {
                reminderType.isBill -> "Due Today: "
                isTravel && !reminder.journeyTimeDisplay.isNullOrBlank() -> "Departing in 3h: "
                else -> "Today: "
            }
            ReminderNotificationStage.OVERDUE -> "Overdue Bill: "
        }

        val subText = when (stage) {
            ReminderNotificationStage.BEFORE_24H -> "24h reminder"
            ReminderNotificationStage.DUE_DATE -> when {
                reminderType.isBill -> "Due today"
                isTravel -> "Travel reminder"
                else -> "Reminder"
            }
            ReminderNotificationStage.OVERDUE -> "Overdue · Still unpaid"
        }

        val detailLine = buildString {
            if (isOverdueStage) {
                append("Payment overdue · ")
            }
            if (!reminder.amountDisplay.isNullOrBlank()) {
                append(reminder.amountDisplay)
                if (!reminder.minDueDisplay.isNullOrBlank()) {
                    append(" (Min ")
                    append(reminder.minDueDisplay)
                    append(")")
                }
                append(" · ")
            }
            if (!reminder.fromLocation.isNullOrBlank() && !reminder.toLocation.isNullOrBlank()) {
                append(reminder.fromLocation)
                append(" → ")
                append(reminder.toLocation)
                append(" · ")
            }
            if (!reminder.pnr.isNullOrBlank()) {
                append("PNR ")
                append(reminder.pnr)
                append(" · ")
            }
            append(if (isOverdueStage) "Was due $dueFormatted" else dueFormatted)
            if (!reminder.journeyTimeDisplay.isNullOrBlank()) {
                append(" (")
                append(reminder.journeyTimeDisplay)
                append(")")
            }
            if (reminder.displayName.isNotBlank()) {
                append(" · ")
                append(reminder.displayName)
            }
        }

        val completeLabel = if (reminderType.isBill) {
            context.getString(R.string.reminder_mark_paid)
        } else {
            context.getString(R.string.reminder_mark_done)
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(
                if (isOverdueStage) android.R.drawable.stat_sys_warning
                else android.R.drawable.ic_lock_idle_alarm
            )
            .setSubText(subText)
            .setContentTitle(titlePrefix + reminder.title)
            .setContentText(detailLine)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detailLine))
            .setContentIntent(openPendingIntent)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(
                android.R.drawable.ic_menu_recent_history,
                context.getString(R.string.reminder_snooze_3h),
                snoozePendingIntent
            )
            .addAction(
                android.R.drawable.ic_menu_save,
                completeLabel,
                completePendingIntent
            )
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        }
    }

    fun cancelReminderNotification(context: Context, reminderId: Long) {
        val manager = NotificationManagerCompat.from(context)
        manager.cancel(computeReminderNotificationId(reminderId))
        manager.cancel(computeOverdueReminderNotificationId(reminderId))
    }

    fun copyOtpToClipboard(context: Context, otp: String, markSensitive: Boolean = true) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = ClipData.newPlainText("OTP Code", otp).apply {
            if (markSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
        }
        clipboard.setPrimaryClip(clip)
    }

    private fun computeReminderNotificationId(reminderId: Long): Int {
        return 500_000 + ((reminderId % 100_000L).toInt().coerceAtLeast(1))
    }

    private fun computeOverdueReminderNotificationId(reminderId: Long): Int {
        return 600_000 + ((reminderId % 100_000L).toInt().coerceAtLeast(1))
    }

    private fun computeNotificationId(threadId: Long, address: String): Int {
        return if (threadId > 0L) {
            (threadId % Int.MAX_VALUE).toInt().coerceAtLeast(100)
        } else {
            (address.hashCode() and 0x7FFFFFFF).coerceAtLeast(100)
        }
    }
}
