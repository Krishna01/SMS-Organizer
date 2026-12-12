package com.example.sms.receiver

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.example.data.SmsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Internal explicit BroadcastReceiver updating sent and delivered statuses in Telephony.Sms.
 */
class SmsStatusReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val messageId = intent.getLongExtra(EXTRA_MESSAGE_ID, -1L)
        if (messageId <= 0L) return

        val pendingResult = goAsync()
        val statusResultCode = resultCode
        val appContext = context.applicationContext

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = SmsRepository(appContext)
                when (action) {
                    ACTION_SMS_SENT -> {
                        if (statusResultCode == Activity.RESULT_OK) {
                            repo.updateMessageStatus(
                                messageId = messageId,
                                type = Telephony.Sms.MESSAGE_TYPE_SENT,
                                status = Telephony.Sms.STATUS_PENDING
                            )
                        } else {
                            repo.updateMessageStatus(
                                messageId = messageId,
                                type = Telephony.Sms.MESSAGE_TYPE_FAILED,
                                status = Telephony.Sms.STATUS_FAILED
                            )
                        }
                    }

                    ACTION_SMS_DELIVERED -> {
                        if (statusResultCode == Activity.RESULT_OK) {
                            repo.updateMessageStatus(
                                messageId = messageId,
                                type = Telephony.Sms.MESSAGE_TYPE_SENT,
                                status = Telephony.Sms.STATUS_COMPLETE
                            )
                        } else {
                            repo.updateMessageStatus(
                                messageId = messageId,
                                type = Telephony.Sms.MESSAGE_TYPE_SENT,
                                status = Telephony.Sms.STATUS_FAILED
                            )
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_SMS_SENT = "com.example.action.SMS_SENT"
        const val ACTION_SMS_DELIVERED = "com.example.action.SMS_DELIVERED"
        const val EXTRA_MESSAGE_ID = "extra_message_id"
        const val EXTRA_PART_INDEX = "extra_part_index"
        const val EXTRA_TOTAL_PARTS = "extra_total_parts"
    }
}
