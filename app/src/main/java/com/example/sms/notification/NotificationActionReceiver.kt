package com.example.sms.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import com.example.R
import com.example.data.SmsRepository
import com.example.data.UserPreferencesRepository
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
                        }
                        if (prefs.autoMarkReadOnOtpCopy) {
                            SmsRepository(appContext).markMessageAsReadSync(messageId, threadId)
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
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        SmsRepository(context.applicationContext).markMessageAsReadSync(messageId, threadId)
                    } finally {
                        if (notificationId >= 0) {
                            NotificationManagerCompat.from(context).cancel(notificationId)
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
        const val EXTRA_MESSAGE_ID = "extra_message_id"
        const val EXTRA_THREAD_ID = "extra_thread_id"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val EXTRA_OTP_CODE = "extra_otp_code"
    }
}
