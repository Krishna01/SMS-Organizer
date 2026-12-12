package com.example.data

import android.app.PendingIntent
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.Telephony
import android.telephony.SmsManager
import android.util.Log
import com.example.domain.SmsClassifierEngine
import com.example.model.ContactItem
import com.example.model.ConversationThread
import com.example.model.SmsCategory
import com.example.model.SmsDeliveryStatus
import com.example.model.SmsMessageItem
import com.example.model.TransactionInfo
import com.example.sms.receiver.SmsStatusReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class InsertedSmsRecord(
    val messageId: Long,
    val threadId: Long
)

data class SendSmsResult(
    val success: Boolean,
    val threadId: Long,
    val messageId: Long,
    val errorMessage: String? = null
)

class SmsRepository(private val context: Context) {

    private val contactNameCache = ConcurrentHashMap<String, Pair<String, Boolean>>()

    fun observeSmsDatabaseChanges(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        val uris = listOf(
            Telephony.Sms.CONTENT_URI,
            Uri.parse("content://mms-sms/")
        )
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.registerContentObserver(uri, true, observer)
            }
        }
        trySend(Unit)
        awaitClose {
            runCatching { context.contentResolver.unregisterContentObserver(observer) }
        }
    }

    fun resolveContactInfo(address: String): Pair<String, Boolean> {
        val trimmed = address.trim()
        if (trimmed.isEmpty()) return "Unknown" to false

        contactNameCache[trimmed]?.let { return it }

        if (!DefaultSmsRoleHelper.hasContactsPermission(context)) {
            return trimmed to false
        }

        val resolved = runCatching {
            val lookupUri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(trimmed)
            )
            context.contentResolver.query(
                lookupUri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = cursor.getString(0)
                    if (!name.isNullOrBlank()) name to true else null
                } else {
                    null
                }
            }
        }.getOrNull() ?: (trimmed to false)

        contactNameCache[trimmed] = resolved
        return resolved
    }

    fun clearContactCache() {
        contactNameCache.clear()
    }

    suspend fun loadConversations(
        manualOverrides: Map<String, SmsCategory>
    ): List<ConversationThread> = withContext(Dispatchers.IO) {
        if (!DefaultSmsRoleHelper.hasReadSmsPermission(context)) {
            return@withContext emptyList()
        }

        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.THREAD_ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.READ,
            Telephony.Sms.TYPE
        )

        class ThreadAccumulator(
            val threadId: Long,
            val address: String,
            val normalizedAddress: String,
            val latestBody: String,
            val latestTimestamp: Long,
            var unreadCount: Int = 0,
            var messageCount: Int = 0,
            var latestOtp: String? = null,
            var latestTransaction: TransactionInfo? = null,
            var latestCategory: SmsCategory? = null,
            var isManualOverride: Boolean = false
        )

        val threadMap = LinkedHashMap<Long, ThreadAccumulator>()

        runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                null,
                null,
                "${Telephony.Sms.DATE} DESC"
            )?.use { cursor ->
                val threadIdIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.THREAD_ID)
                val addressIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
                val readIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.READ)
                val typeIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.TYPE)

                while (cursor.moveToNext()) {
                    val threadId = cursor.getLong(threadIdIdx)
                    val address = cursor.getString(addressIdx)?.trim().orEmpty()
                    if (address.isEmpty()) continue
                    val body = cursor.getString(bodyIdx).orEmpty()
                    val timestamp = cursor.getLong(dateIdx)
                    val isRead = cursor.getInt(readIdx) == 1
                    val type = cursor.getInt(typeIdx)
                    val isIncoming = type == Telephony.Sms.MESSAGE_TYPE_INBOX

                    val acc = threadMap[threadId]
                    if (acc == null) {
                        val (_, isSavedContact) = resolveContactInfo(address)
                        val classification = SmsClassifierEngine.classify(
                            address = address,
                            body = body,
                            isSavedContact = isSavedContact,
                            manualOverrides = manualOverrides
                        )
                        val created = ThreadAccumulator(
                            threadId = threadId,
                            address = address,
                            normalizedAddress = SmsClassifierEngine.normalizeAddress(address),
                            latestBody = body,
                            latestTimestamp = timestamp,
                            unreadCount = if (isIncoming && !isRead) 1 else 0,
                            messageCount = 1,
                            latestOtp = classification.extractedOtp,
                            latestTransaction = classification.transactionInfo,
                            latestCategory = classification.category,
                            isManualOverride = classification.isManualOverride
                        )
                        threadMap[threadId] = created
                    } else {
                        acc.messageCount += 1
                        if (isIncoming && !isRead) {
                            acc.unreadCount += 1
                        }
                    }
                }
            }
        }.onFailure { e ->
            Log.e(TAG, "Failed querying conversations", e)
        }

        threadMap.values.map { acc ->
            val (displayName, isSavedContact) = resolveContactInfo(acc.address)
            ConversationThread(
                threadId = acc.threadId,
                address = acc.address,
                normalizedAddress = acc.normalizedAddress,
                displayName = displayName,
                isSavedContact = isSavedContact,
                latestSnippet = acc.latestBody.replace('\n', ' ').trim(),
                timestamp = acc.latestTimestamp,
                unreadCount = acc.unreadCount,
                messageCount = acc.messageCount,
                category = acc.latestCategory ?: SmsCategory.PERSONAL,
                isManualOverride = acc.isManualOverride,
                latestOtp = acc.latestOtp,
                latestTransaction = acc.latestTransaction
            )
        }
    }

    suspend fun loadMessagesForThread(
        threadId: Long,
        addressFallback: String,
        manualOverrides: Map<String, SmsCategory>
    ): List<SmsMessageItem> = withContext(Dispatchers.IO) {
        if (!DefaultSmsRoleHelper.hasReadSmsPermission(context)) {
            return@withContext emptyList()
        }

        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.THREAD_ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.READ,
            Telephony.Sms.TYPE,
            Telephony.Sms.STATUS
        )

        val selection: String
        val selectionArgs: Array<String>
        if (threadId > 0L) {
            selection = "${Telephony.Sms.THREAD_ID} = ?"
            selectionArgs = arrayOf(threadId.toString())
        } else if (addressFallback.isNotBlank()) {
            selection = "${Telephony.Sms.ADDRESS} = ?"
            selectionArgs = arrayOf(addressFallback)
        } else {
            return@withContext emptyList()
        }

        val messages = mutableListOf<SmsMessageItem>()
        runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${Telephony.Sms.DATE} ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(Telephony.Sms._ID)
                val threadIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.THREAD_ID)
                val addrIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
                val readIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.READ)
                val typeIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.TYPE)
                val statusIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.STATUS)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIdx)
                    val msgThreadId = cursor.getLong(threadIdx)
                    val addr = cursor.getString(addrIdx).orEmpty().ifBlank { addressFallback }
                    val body = cursor.getString(bodyIdx).orEmpty()
                    val date = cursor.getLong(dateIdx)
                    val isRead = cursor.getInt(readIdx) == 1
                    val type = cursor.getInt(typeIdx)
                    val status = cursor.getInt(statusIdx)
                    val isIncoming = type == Telephony.Sms.MESSAGE_TYPE_INBOX
                    val (_, isSavedContact) = resolveContactInfo(addr)
                    val classification = SmsClassifierEngine.classify(
                        address = addr,
                        body = body,
                        isSavedContact = isSavedContact,
                        manualOverrides = manualOverrides
                    )

                    messages += SmsMessageItem(
                        id = id,
                        threadId = msgThreadId,
                        address = addr,
                        body = body,
                        timestamp = date,
                        isIncoming = isIncoming,
                        isRead = isRead,
                        deliveryStatus = mapDeliveryStatus(type, status),
                        category = classification.category,
                        extractedOtp = if (isIncoming) classification.extractedOtp else null,
                        transactionInfo = if (isIncoming) classification.transactionInfo else null
                    )
                }
            }
        }.onFailure { e ->
            Log.e(TAG, "Failed loading messages for thread $threadId", e)
        }
        messages
    }

    private fun mapDeliveryStatus(type: Int, status: Int): SmsDeliveryStatus {
        return when (type) {
            Telephony.Sms.MESSAGE_TYPE_INBOX -> SmsDeliveryStatus.NONE
            Telephony.Sms.MESSAGE_TYPE_FAILED -> SmsDeliveryStatus.FAILED
            Telephony.Sms.MESSAGE_TYPE_OUTBOX,
            Telephony.Sms.MESSAGE_TYPE_QUEUED -> SmsDeliveryStatus.SENDING
            Telephony.Sms.MESSAGE_TYPE_SENT -> when (status) {
                Telephony.Sms.STATUS_COMPLETE -> SmsDeliveryStatus.DELIVERED
                Telephony.Sms.STATUS_FAILED -> SmsDeliveryStatus.FAILED
                else -> SmsDeliveryStatus.SENT
            }
            else -> SmsDeliveryStatus.NONE
        }
    }

    suspend fun loadDeviceContacts(query: String = ""): List<ContactItem> = withContext(Dispatchers.IO) {
        if (!DefaultSmsRoleHelper.hasContactsPermission(context)) {
            return@withContext emptyList()
        }
        val contacts = mutableListOf<ContactItem>()
        val seenNumbers = HashSet<String>()
        val trimmedQuery = query.trim()

        val selection = if (trimmedQuery.isNotEmpty()) {
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ? OR ${ContactsContract.CommonDataKinds.Phone.NUMBER} LIKE ?"
        } else null
        val selectionArgs = if (trimmedQuery.isNotEmpty()) {
            arrayOf("%$trimmedQuery%", "%$trimmedQuery%")
        } else null

        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                selection,
                selectionArgs,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)

                while (cursor.moveToNext() && contacts.size < 150) {
                    val number = cursor.getString(numIdx)?.trim().orEmpty()
                    if (number.isBlank()) continue
                    val normalized = SmsClassifierEngine.normalizeAddress(number)
                    if (seenNumbers.add(normalized)) {
                        contacts += ContactItem(
                            id = cursor.getString(idIdx) ?: normalized,
                            name = cursor.getString(nameIdx)?.trim().orEmpty().ifBlank { number },
                            phoneNumber = number,
                            normalizedNumber = normalized
                        )
                    }
                }
            }
        }.onFailure { e ->
            Log.e(TAG, "Failed querying contacts", e)
        }
        contacts
    }

    fun getOrCreateThreadId(address: String): Long {
        if (address.isBlank()) return -1L
        return runCatching {
            Telephony.Threads.getOrCreateThreadId(context, address)
        }.getOrElse { -1L }
    }

    fun insertIncomingSms(
        address: String,
        body: String,
        timestamp: Long = System.currentTimeMillis(),
        read: Boolean = false
    ): InsertedSmsRecord {
        val values = ContentValues().apply {
            put(Telephony.Sms.ADDRESS, address)
            put(Telephony.Sms.BODY, body)
            put(Telephony.Sms.DATE, timestamp)
            put(Telephony.Sms.DATE_SENT, timestamp)
            put(Telephony.Sms.READ, if (read) 1 else 0)
            put(Telephony.Sms.SEEN, if (read) 1 else 0)
            put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
        }

        val insertedUri = runCatching {
            context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)
        }.onFailure { e ->
            Log.e(TAG, "Failed inserting incoming SMS into Telephony.Sms.Inbox", e)
        }.getOrNull()

        val messageId = insertedUri?.let { runCatching { ContentUris.parseId(it) }.getOrDefault(-1L) } ?: -1L
        val threadId = if (insertedUri != null) {
            queryThreadIdForMessageUri(insertedUri)
        } else {
            getOrCreateThreadId(address)
        }
        return InsertedSmsRecord(messageId = messageId, threadId = threadId)
    }

    private fun queryThreadIdForMessageUri(uri: Uri): Long {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(Telephony.Sms.THREAD_ID),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(0) else -1L
            } ?: -1L
        }.getOrDefault(-1L)
    }

    suspend fun sendSms(
        address: String,
        body: String,
        retryMessageId: Long? = null
    ): SendSmsResult = withContext(Dispatchers.IO) {
        val cleanAddress = address.trim()
        val cleanBody = body.trim()
        if (cleanAddress.isEmpty() || cleanBody.isEmpty()) {
            return@withContext SendSmsResult(false, -1L, -1L, "Recipient and message cannot be empty.")
        }
        if (!DefaultSmsRoleHelper.hasSendSmsPermission(context)) {
            return@withContext SendSmsResult(false, -1L, -1L, "SEND_SMS permission is required.")
        }

        val isDefault = DefaultSmsRoleHelper.isDefaultSmsApp(context)
        var messageId = retryMessageId ?: -1L
        var threadId = getOrCreateThreadId(cleanAddress)

        if (isDefault) {
            if (retryMessageId != null && retryMessageId > 0L) {
                val updateValues = ContentValues().apply {
                    put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_OUTBOX)
                    put(Telephony.Sms.STATUS, Telephony.Sms.STATUS_PENDING)
                    put(Telephony.Sms.DATE, System.currentTimeMillis())
                }
                runCatching {
                    context.contentResolver.update(
                        ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, retryMessageId),
                        updateValues,
                        null,
                        null
                    )
                }
            } else {
                val insertValues = ContentValues().apply {
                    put(Telephony.Sms.ADDRESS, cleanAddress)
                    put(Telephony.Sms.BODY, cleanBody)
                    put(Telephony.Sms.DATE, System.currentTimeMillis())
                    put(Telephony.Sms.READ, 1)
                    put(Telephony.Sms.SEEN, 1)
                    put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_OUTBOX)
                    put(Telephony.Sms.STATUS, Telephony.Sms.STATUS_PENDING)
                }
                val uri = runCatching {
                    context.contentResolver.insert(Telephony.Sms.CONTENT_URI, insertValues)
                }.getOrNull()
                if (uri != null) {
                    messageId = runCatching { ContentUris.parseId(uri) }.getOrDefault(-1L)
                    val queriedThread = queryThreadIdForMessageUri(uri)
                    if (queriedThread > 0L) threadId = queriedThread
                }
            }
        }

        val smsManager = getSmsManagerInstance()
        val parts = smsManager.divideMessage(cleanBody)

        val requestCodeBase = ((if (messageId > 0L) messageId else System.currentTimeMillis()) and 0xFFFFFFL).toInt()
        val sentIntents = ArrayList<PendingIntent>(parts.size)
        val deliveredIntents = ArrayList<PendingIntent>(parts.size)

        parts.indices.forEach { index ->
            val sentIntent = Intent(context, SmsStatusReceiver::class.java).apply {
                action = SmsStatusReceiver.ACTION_SMS_SENT
                putExtra(SmsStatusReceiver.EXTRA_MESSAGE_ID, messageId)
                putExtra(SmsStatusReceiver.EXTRA_PART_INDEX, index)
                putExtra(SmsStatusReceiver.EXTRA_TOTAL_PARTS, parts.size)
            }
            val deliveredIntent = Intent(context, SmsStatusReceiver::class.java).apply {
                action = SmsStatusReceiver.ACTION_SMS_DELIVERED
                putExtra(SmsStatusReceiver.EXTRA_MESSAGE_ID, messageId)
                putExtra(SmsStatusReceiver.EXTRA_PART_INDEX, index)
                putExtra(SmsStatusReceiver.EXTRA_TOTAL_PARTS, parts.size)
            }

            // Explicit component intents + FLAG_MUTABLE comply with Android 14/15 security checks
            val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0

            sentIntents += PendingIntent.getBroadcast(
                context,
                requestCodeBase + index * 2,
                sentIntent,
                piFlags
            )
            deliveredIntents += PendingIntent.getBroadcast(
                context,
                requestCodeBase + index * 2 + 1,
                deliveredIntent,
                piFlags
            )
        }

        return@withContext runCatching {
            if (parts.size == 1) {
                smsManager.sendTextMessage(
                    cleanAddress,
                    null,
                    cleanBody,
                    sentIntents.first(),
                    deliveredIntents.first()
                )
            } else {
                smsManager.sendMultipartTextMessage(
                    cleanAddress,
                    null,
                    parts,
                    sentIntents,
                    deliveredIntents
                )
            }
            SendSmsResult(success = true, threadId = threadId, messageId = messageId)
        }.getOrElse { e ->
            Log.e(TAG, "SmsManager failed to send message", e)
            if (isDefault && messageId > 0L) {
                updateMessageStatus(
                    messageId = messageId,
                    type = Telephony.Sms.MESSAGE_TYPE_FAILED,
                    status = Telephony.Sms.STATUS_FAILED
                )
            }
            SendSmsResult(
                success = false,
                threadId = threadId,
                messageId = messageId,
                errorMessage = e.localizedMessage ?: "Failed to send SMS"
            )
        }
    }

    fun updateMessageStatus(messageId: Long, type: Int? = null, status: Int? = null) {
        if (messageId <= 0L || !DefaultSmsRoleHelper.isDefaultSmsApp(context)) return
        val values = ContentValues().apply {
            if (type != null) put(Telephony.Sms.TYPE, type)
            if (status != null) put(Telephony.Sms.STATUS, status)
        }
        if (values.size() == 0) return
        runCatching {
            context.contentResolver.update(
                ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, messageId),
                values,
                null,
                null
            )
        }.onFailure { e ->
            Log.e(TAG, "Failed updating SMS status for id=$messageId", e)
        }
    }

    suspend fun markThreadAsRead(threadId: Long): Boolean = withContext(Dispatchers.IO) {
        if (threadId <= 0L || !DefaultSmsRoleHelper.isDefaultSmsApp(context)) return@withContext false
        val values = ContentValues().apply {
            put(Telephony.Sms.READ, 1)
            put(Telephony.Sms.SEEN, 1)
        }
        runCatching {
            context.contentResolver.update(
                Telephony.Sms.CONTENT_URI,
                values,
                "${Telephony.Sms.THREAD_ID} = ? AND ${Telephony.Sms.READ} = 0",
                arrayOf(threadId.toString())
            )
            true
        }.getOrDefault(false)
    }

    fun markMessageAsReadSync(messageId: Long, threadId: Long = -1L): Boolean {
        if (!DefaultSmsRoleHelper.isDefaultSmsApp(context)) return false
        val values = ContentValues().apply {
            put(Telephony.Sms.READ, 1)
            put(Telephony.Sms.SEEN, 1)
        }
        return runCatching {
            when {
                messageId > 0L -> context.contentResolver.update(
                    ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, messageId),
                    values,
                    null,
                    null
                )
                threadId > 0L -> context.contentResolver.update(
                    Telephony.Sms.CONTENT_URI,
                    values,
                    "${Telephony.Sms.THREAD_ID} = ? AND ${Telephony.Sms.READ} = 0",
                    arrayOf(threadId.toString())
                )
                else -> 0
            } >= 0
        }.getOrDefault(false)
    }

    suspend fun deleteThread(threadId: Long): Boolean = withContext(Dispatchers.IO) {
        if (threadId <= 0L || !DefaultSmsRoleHelper.isDefaultSmsApp(context)) return@withContext false
        runCatching {
            context.contentResolver.delete(
                Telephony.Sms.CONTENT_URI,
                "${Telephony.Sms.THREAD_ID} = ?",
                arrayOf(threadId.toString())
            ) > 0
        }.getOrDefault(false)
    }

    suspend fun countExpiredOtps(
        manualOverrides: Map<String, SmsCategory>,
        olderThanHours: Long = 24L
    ): Int = withContext(Dispatchers.IO) {
        findExpiredOtpMessageIds(manualOverrides, olderThanHours).size
    }

    suspend fun deleteExpiredOtps(
        manualOverrides: Map<String, SmsCategory>,
        olderThanHours: Long = 24L
    ): Int = withContext(Dispatchers.IO) {
        if (!DefaultSmsRoleHelper.isDefaultSmsApp(context)) return@withContext 0
        val idsToDelete = findExpiredOtpMessageIds(manualOverrides, olderThanHours)
        var deleted = 0
        idsToDelete.forEach { id ->
            val rows = runCatching {
                context.contentResolver.delete(
                    ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, id),
                    null,
                    null
                )
            }.getOrDefault(0)
            deleted += rows
        }
        deleted
    }

    private fun findExpiredOtpMessageIds(
        manualOverrides: Map<String, SmsCategory>,
        olderThanHours: Long
    ): List<Long> {
        if (!DefaultSmsRoleHelper.hasReadSmsPermission(context)) return emptyList()
        val cutoffMillis = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(olderThanHours)
        val expiredIds = mutableListOf<Long>()

        runCatching {
            context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
                "${Telephony.Sms.DATE} < ?",
                arrayOf(cutoffMillis.toString()),
                null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(Telephony.Sms._ID)
                val addrIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIdx)
                    val address = cursor.getString(addrIdx).orEmpty()
                    val body = cursor.getString(bodyIdx).orEmpty()
                    val (_, isSavedContact) = resolveContactInfo(address)
                    val result = SmsClassifierEngine.classify(
                        address = address,
                        body = body,
                        isSavedContact = isSavedContact,
                        manualOverrides = manualOverrides
                    )
                    if (result.category == SmsCategory.OTPS) {
                        expiredIds += id
                    }
                }
            }
        }.onFailure { e ->
            Log.e(TAG, "Failed scanning expired OTP messages", e)
        }
        return expiredIds
    }

    @Suppress("DEPRECATION")
    private fun getSmsManagerInstance(): SmsManager {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(SmsManager::class.java)
        } else {
            SmsManager.getDefault()
        }
    }

    companion object {
        private const val TAG = "SmsRepository"
    }
}
