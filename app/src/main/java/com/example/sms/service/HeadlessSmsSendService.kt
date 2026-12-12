package com.example.sms.service

import android.app.Service
import android.content.Intent
import android.net.Uri
import android.os.IBinder
import android.telephony.TelephonyManager
import android.util.Log
import com.example.data.SmsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Mandatory Default SMS Service handling android.intent.action.RESPOND_VIA_MESSAGE
 * so users can reject incoming calls with a quick SMS reply.
 */
class HeadlessSmsSendService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != TelephonyManager.ACTION_RESPOND_VIA_MESSAGE) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val message = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        val recipients = extractRecipients(intent.data)

        if (message.isBlank() || recipients.isEmpty()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        serviceScope.launch {
            try {
                val repo = SmsRepository(applicationContext)
                for (recipient in recipients) {
                    repo.sendSms(address = recipient, body = message)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed sending RESPOND_VIA_MESSAGE SMS", e)
            } finally {
                stopSelf(startId)
            }
        }

        return START_NOT_STICKY
    }

    private fun extractRecipients(uri: Uri?): List<String> {
        val raw = uri?.schemeSpecificPart?.substringBefore('?') ?: return emptyList()
        return raw.split(';', ',')
            .map { Uri.decode(it).trim() }
            .filter { it.isNotEmpty() }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        private const val TAG = "HeadlessSmsSendService"
    }
}
