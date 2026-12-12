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
import com.example.MainActivity
import com.example.R
import com.example.data.DefaultSmsRoleHelper
import com.example.model.ClassificationResult
import com.example.model.SmsCategory

object SmsNotificationHelper {

    const val CHANNEL_PERSONAL = "sms_channel_personal"
    const val CHANNEL_OTP = "sms_channel_otp"
    const val CHANNEL_TRANSACTIONS = "sms_channel_transactions"
    const val CHANNEL_PROMOTIONS = "sms_channel_promotions"

    const val EXTRA_OPEN_THREAD_ID = "extra_open_thread_id"
    const val EXTRA_OPEN_ADDRESS = "extra_open_address"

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
        classification: ClassificationResult
    ) {
        if (!DefaultSmsRoleHelper.hasNotificationPermission(context)) return
        createNotificationChannels(context)

        val channelId = when (classification.category) {
            SmsCategory.PERSONAL -> CHANNEL_PERSONAL
            SmsCategory.OTPS -> CHANNEL_OTP
            SmsCategory.TRANSACTIONS -> CHANNEL_TRANSACTIONS
            SmsCategory.PROMOTIONS -> CHANNEL_PROMOTIONS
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
            .setContentTitle(displayName)
            .setContentText(body)
            .setContentIntent(contentPendingIntent)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(
                when (classification.category) {
                    SmsCategory.PERSONAL, SmsCategory.OTPS -> NotificationCompat.PRIORITY_HIGH
                    SmsCategory.TRANSACTIONS -> NotificationCompat.PRIORITY_DEFAULT
                    SmsCategory.PROMOTIONS -> NotificationCompat.PRIORITY_LOW
                }
            )

        if (classification.category == SmsCategory.PERSONAL) {
            val senderPerson = Person.Builder().setName(displayName).build()
            val messagingStyle = NotificationCompat.MessagingStyle(
                Person.Builder().setName("Me").build()
            ).addMessage(body, System.currentTimeMillis(), senderPerson)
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

        // Inline Copy OTP action when an OTP code is extracted
        val otpCode = classification.extractedOtp
        if (!otpCode.isNullOrBlank()) {
            val copyOtpIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_COPY_OTP
                putExtra(NotificationActionReceiver.EXTRA_OTP_CODE, otpCode)
                putExtra(NotificationActionReceiver.EXTRA_MESSAGE_ID, messageId)
                putExtra(NotificationActionReceiver.EXTRA_THREAD_ID, threadId)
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
                context.getString(R.string.notif_action_copy_otp, otpCode),
                copyOtpPendingIntent
            )
        }

        // Inline Mark as Read action
        builder.addAction(
            android.R.drawable.ic_menu_view,
            context.getString(R.string.notif_action_mark_read),
            markReadPendingIntent
        )

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        }
    }

    fun cancelThreadNotification(context: Context, threadId: Long, address: String = "") {
        val id = computeNotificationId(threadId, address)
        NotificationManagerCompat.from(context).cancel(id)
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

    private fun computeNotificationId(threadId: Long, address: String): Int {
        return if (threadId > 0L) {
            (threadId % Int.MAX_VALUE).toInt().coerceAtLeast(100)
        } else {
            (address.hashCode() and 0x7FFFFFFF).coerceAtLeast(100)
        }
    }
}
