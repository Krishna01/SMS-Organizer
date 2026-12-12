package com.example.sms.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.example.R
import com.example.data.SmsRepository
import com.example.model.ClassificationResult
import com.example.model.SmsCategory
import com.example.sms.notification.SmsNotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Mandatory Default SMS BroadcastReceiver handling android.provider.Telephony.WAP_PUSH_DELIVER
 * for incoming MMS payloads (application/vnd.wap.mms-message).
 */
class MmsWapPushReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION) return
        if (intent.type != MMS_MIME_TYPE) return

        val pduData = intent.getByteArrayExtra("data")
        Log.i(TAG, "Received MMS WAP Push (${pduData?.size ?: 0} bytes)")

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val sender = extractSenderHint(pduData) ?: "MMS"
                val placeholderBody = appContext.getString(R.string.mms_placeholder_body)
                val repository = SmsRepository(appContext)
                val inserted = repository.insertIncomingSms(
                    address = sender,
                    body = placeholderBody,
                    timestamp = System.currentTimeMillis(),
                    read = false
                )
                val (displayName, _) = repository.resolveContactInfo(sender)
                SmsNotificationHelper.showIncomingSmsNotification(
                    context = appContext,
                    messageId = inserted.messageId,
                    threadId = inserted.threadId,
                    address = sender,
                    displayName = displayName,
                    body = placeholderBody,
                    classification = ClassificationResult(category = SmsCategory.PERSONAL)
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed handling WAP_PUSH_DELIVER", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun extractSenderHint(pdu: ByteArray?): String? {
        if (pdu == null || pdu.isEmpty()) return null
        // Extract printable phone/address token from WAP Push notification PDU if present
        val ascii = String(pdu, Charsets.ISO_8859_1)
        val match = Regex("""\+?\d{10,15}""").find(ascii)
        return match?.value
    }

    companion object {
        private const val TAG = "MmsWapPushReceiver"
        private const val MMS_MIME_TYPE = "application/vnd.wap.mms-message"
    }
}
