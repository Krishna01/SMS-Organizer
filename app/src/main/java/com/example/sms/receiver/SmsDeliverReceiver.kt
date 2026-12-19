package com.example.sms.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.example.data.SmsRepository
import com.example.data.UserPreferencesRepository
import com.example.data.local.SmsManagerDatabase
import com.example.domain.SmsClassifierEngine
import com.example.sms.notification.SmsNotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Mandatory Default SMS BroadcastReceiver handling android.provider.Telephony.SMS_DELIVER.
 * Reassembles multipart PDUs, persists incoming SMS into Telephony.Sms.Inbox,
 * classifies offline, and dispatches category-aware notifications.
 */
class SmsDeliverReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return

        val smsParts = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (smsParts.isNullOrEmpty()) return

        // Group multipart SMS fragments by originating sender address
        val groupedBySender = LinkedHashMap<String, StringBuilder>()
        val timestampBySender = HashMap<String, Long>()

        for (part in smsParts) {
            val sender = part.displayOriginatingAddress ?: part.originatingAddress ?: continue
            val text = part.displayMessageBody ?: part.messageBody.orEmpty()
            groupedBySender.getOrPut(sender) { StringBuilder() }.append(text)
            if (!timestampBySender.containsKey(sender)) {
                val ts = part.timestampMillis
                timestampBySender[sender] = if (ts > 0L) ts else System.currentTimeMillis()
            }
        }

        if (groupedBySender.isEmpty()) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repository = SmsRepository(appContext)
                val prefs = UserPreferencesRepository(appContext).getCurrentPreferences()
                val db = SmsManagerDatabase.getInstance(appContext)
                val senderMetaDao = db.senderMetaDao()
                val reminderDao = db.reminderDao()
                val messageMetaDao = db.messageMetaDao()

                for ((sender, bodyBuilder) in groupedBySender) {
                    val fullBody = bodyBuilder.toString()
                    val timestamp = timestampBySender[sender] ?: System.currentTimeMillis()
                    val normalized = SmsClassifierEngine.normalizeAddress(sender)
                    val senderMeta = senderMetaDao.getByNormalizedAddress(normalized)
                    val isBlocked = senderMeta?.isBlocked == true
                    val isMuted = senderMeta?.isMuted == true

                    val inserted = repository.insertIncomingSms(
                        address = sender,
                        body = fullBody,
                        timestamp = timestamp,
                        read = isBlocked
                    )

                    val (displayName, isSavedContact) = repository.resolveContactInfo(sender)

                    // Auto-extract travel/bill reminders for non-blocked incoming SMS
                    if (!isBlocked && inserted.messageId > 0L) {
                        val parsed = com.example.domain.ReminderParser.parse(
                            address = sender,
                            displayName = displayName,
                            body = fullBody,
                            referenceTimestamp = timestamp
                        )
                        if (parsed != null) {
                            val (reminderId, _) = reminderDao.upsertDeduplicated(
                                com.example.data.local.ReminderEntity(
                                    smsId = inserted.messageId,
                                    threadId = inserted.threadId,
                                    address = sender,
                                    displayName = displayName,
                                    type = parsed.type.code,
                                    title = parsed.title,
                                    subtitle = parsed.subtitle,
                                    amountDisplay = parsed.amountDisplay,
                                    minDueDisplay = parsed.minDueDisplay,
                                    pnr = parsed.pnr,
                                    fromLocation = parsed.fromLocation,
                                    toLocation = parsed.toLocation,
                                    journeyTimeDisplay = parsed.journeyTimeDisplay,
                                    dueTimestamp = parsed.dueTimestamp
                                )
                            )
                            val savedReminder = reminderDao.getById(reminderId)
                            if (savedReminder != null && !savedReminder.isIgnored) {
                                val existingMeta = messageMetaDao.getBySmsId(inserted.messageId)
                                messageMetaDao.upsert(
                                    (existingMeta ?: com.example.data.local.MessageMetaEntity(
                                        smsId = inserted.messageId,
                                        threadId = inserted.threadId,
                                        address = sender,
                                        displayName = displayName,
                                        body = fullBody,
                                        timestamp = timestamp,
                                        isIncoming = true
                                    )).copy(
                                        hasReminder = true,
                                        updatedAt = System.currentTimeMillis()
                                    )
                                )
                                if (!savedReminder.isCompleted) {
                                    com.example.sms.worker.ReminderNotificationScheduler.scheduleForReminder(
                                        context = appContext,
                                        reminder = savedReminder
                                    )
                                }
                            }
                        }
                    }

                    if (!isBlocked && !isMuted) {
                        val classification = SmsClassifierEngine.classify(
                            address = sender,
                            body = fullBody,
                            isSavedContact = isSavedContact,
                            manualOverrides = prefs.senderCategoryOverrides
                        )

                        SmsNotificationHelper.showIncomingSmsNotification(
                            context = appContext,
                            messageId = inserted.messageId,
                            threadId = inserted.threadId,
                            address = sender,
                            displayName = displayName,
                            body = fullBody,
                            classification = classification,
                            showOtpOnLockScreen = prefs.showOtpOnLockScreen
                        )
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error processing incoming SMS_DELIVER", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "SmsDeliverReceiver"
    }
}
