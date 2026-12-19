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
import com.example.data.local.MessageMetaEntity
import com.example.data.local.SenderMetaEntity
import com.example.domain.SmsClassifierEngine
import com.example.domain.sortConversationThreads
import com.example.model.ContactItem
import com.example.model.ConversationThread
import com.example.model.OtpListItem
import com.example.model.SmsCategory
import com.example.model.SmsDeliveryStatus
import com.example.model.SmsMessageItem
import com.example.model.TransactionInfo
import com.example.sms.receiver.SmsStatusReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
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

data class IncomingSmsScanRecord(
    val smsId: Long,
    val threadId: Long,
    val address: String,
    val normalizedAddress: String,
    val displayName: String,
    val body: String,
    val timestamp: Long
)

data class RawSmsBackupRecord(
    val address: String,
    val body: String,
    val date: Long,
    val dateSent: Long,
    val read: Int,
    val seen: Int,
    val type: Int,
    val status: Int
)

class SmsRepository(private val context: Context) {

    private val contactNameCache = ConcurrentHashMap<String, Pair<String, Boolean>>()

    fun observeSmsDatabaseChanges(): Flow<Unit> =
        observeSmsDatabaseUriChanges().map { }

    fun observeSmsDatabaseUriChanges(): Flow<Uri?> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(null)
            }

            override fun onChange(selfChange: Boolean, uri: Uri?) {
                trySend(uri)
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
        awaitClose {
            runCatching { context.contentResolver.unregisterContentObserver(observer) }
        }
    }

    suspend fun resolveThreadIdForUri(uri: Uri): Long? = withContext(Dispatchers.IO) {
        if (!DefaultSmsRoleHelper.hasReadSmsPermission(context)) return@withContext null
        val segments = uri.pathSegments
        val convIndex = segments.indexOf("conversations")
        if (convIndex >= 0 && convIndex + 1 < segments.size) {
            return@withContext segments[convIndex + 1].toLongOrNull()?.takeIf { it > 0L }
        }
        if (uri.authority == Telephony.Sms.CONTENT_URI.authority) {
            val smsId = uri.lastPathSegment?.toLongOrNull()?.takeIf { it > 0L }
                ?: return@withContext null
            return@withContext runCatching {
                context.contentResolver.query(
                    Telephony.Sms.CONTENT_URI,
                    arrayOf(Telephony.Sms.THREAD_ID),
                    "${Telephony.Sms._ID} = ?",
                    arrayOf(smsId.toString()),
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getLong(0).takeIf { it > 0L } else null
                }
            }.getOrNull()
        }
        null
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
        manualOverrides: Map<String, SmsCategory>,
        senderMetaByNormalized: Map<String, SenderMetaEntity> = emptyMap(),
        messageMetaBySmsId: Map<Long, MessageMetaEntity> = emptyMap(),
        otpSmsIds: Set<Long> = emptySet(),
        reminderSmsIds: Set<Long> = emptySet(),
        reminderThreadIds: Set<Long> = emptySet(),
        localReadTimestamps: Map<Long, Long> = emptyMap(),
        localUnreadThreadIds: Set<Long> = emptySet(),
        includeHidden: Boolean = false
    ): List<ConversationThread> = withContext(Dispatchers.IO) {
        queryConversationsInternal(
            manualOverrides = manualOverrides,
            senderMetaByNormalized = senderMetaByNormalized,
            messageMetaBySmsId = messageMetaBySmsId,
            otpSmsIds = otpSmsIds,
            reminderSmsIds = reminderSmsIds,
            reminderThreadIds = reminderThreadIds,
            localReadTimestamps = localReadTimestamps,
            localUnreadThreadIds = localUnreadThreadIds,
            includeHidden = includeHidden,
            filterThreadId = null
        )
    }

    suspend fun loadSingleConversation(
        threadId: Long,
        manualOverrides: Map<String, SmsCategory>,
        senderMetaByNormalized: Map<String, SenderMetaEntity> = emptyMap(),
        messageMetaBySmsId: Map<Long, MessageMetaEntity> = emptyMap(),
        otpSmsIds: Set<Long> = emptySet(),
        reminderSmsIds: Set<Long> = emptySet(),
        reminderThreadIds: Set<Long> = emptySet(),
        localReadTimestamps: Map<Long, Long> = emptyMap(),
        localUnreadThreadIds: Set<Long> = emptySet(),
        includeHidden: Boolean = false
    ): ConversationThread? = withContext(Dispatchers.IO) {
        queryConversationsInternal(
            manualOverrides = manualOverrides,
            senderMetaByNormalized = senderMetaByNormalized,
            messageMetaBySmsId = messageMetaBySmsId,
            otpSmsIds = otpSmsIds,
            reminderSmsIds = reminderSmsIds,
            reminderThreadIds = reminderThreadIds,
            localReadTimestamps = localReadTimestamps,
            localUnreadThreadIds = localUnreadThreadIds,
            includeHidden = includeHidden,
            filterThreadId = threadId
        ).firstOrNull()
    }

    private fun queryConversationsInternal(
        manualOverrides: Map<String, SmsCategory>,
        senderMetaByNormalized: Map<String, SenderMetaEntity>,
        messageMetaBySmsId: Map<Long, MessageMetaEntity>,
        @Suppress("UNUSED_PARAMETER") otpSmsIds: Set<Long>,
        reminderSmsIds: Set<Long>,
        reminderThreadIds: Set<Long>,
        localReadTimestamps: Map<Long, Long>,
        localUnreadThreadIds: Set<Long>,
        includeHidden: Boolean,
        filterThreadId: Long?
    ): List<ConversationThread> {
        if (!DefaultSmsRoleHelper.hasReadSmsPermission(context)) {
            return emptyList()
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
            val latestSmsId: Long,
            val latestBody: String,
            val latestTimestamp: Long,
            var unreadCount: Int = 0,
            var messageCount: Int = 0,
            var latestOtp: String? = null,
            var latestTransaction: TransactionInfo? = null,
            var latestCategory: SmsCategory? = null,
            var isManualOverride: Boolean = false,
            var hasOtp: Boolean = false,
            var hasStarred: Boolean = false,
            var hasReminder: Boolean = false
        )

        val threadMap = LinkedHashMap<Long, ThreadAccumulator>()
        val selection = if (filterThreadId != null) "${Telephony.Sms.THREAD_ID} = ?" else null
        val selectionArgs = if (filterThreadId != null) arrayOf(filterThreadId.toString()) else null

        runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${Telephony.Sms.DATE} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(Telephony.Sms._ID)
                val threadIdIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.THREAD_ID)
                val addressIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
                val readIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.READ)
                val typeIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.TYPE)

                while (cursor.moveToNext()) {
                    val smsId = cursor.getLong(idIdx)
                    val msgMeta = messageMetaBySmsId[smsId]
                    if (msgMeta != null && (msgMeta.isDeleted || (!includeHidden && msgMeta.isArchived))) {
                        continue
                    }

                    val threadId = cursor.getLong(threadIdIdx)
                    val address = cursor.getString(addressIdx)?.trim().orEmpty()
                    if (address.isEmpty()) continue

                    val normalized = SmsClassifierEngine.normalizeAddress(address)
                    val senderMeta = senderMetaByNormalized[normalized]
                    if (!includeHidden && senderMeta != null && (senderMeta.isBlocked || senderMeta.isArchived)) {
                        continue
                    }

                    val body = cursor.getString(bodyIdx).orEmpty()
                    val timestamp = cursor.getLong(dateIdx)
                    val providerRead = cursor.getInt(readIdx) == 1
                    val localReadThrough = localReadTimestamps[threadId]
                    val isRead = providerRead || (localReadThrough != null && timestamp <= localReadThrough)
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
                        val incomingOtp = if (isIncoming) classification.extractedOtp else null
                        val created = ThreadAccumulator(
                            threadId = threadId,
                            address = address,
                            normalizedAddress = normalized,
                            latestSmsId = smsId,
                            latestBody = body,
                            latestTimestamp = timestamp,
                            unreadCount = if (isIncoming && !isRead) 1 else 0,
                            messageCount = 1,
                            latestOtp = incomingOtp,
                            latestTransaction = if (isIncoming) classification.transactionInfo else null,
                            latestCategory = classification.category,
                            isManualOverride = classification.isManualOverride,
                            hasOtp = !incomingOtp.isNullOrBlank(),
                            hasStarred = msgMeta?.isStarred == true,
                            hasReminder = (msgMeta?.hasReminder == true) ||
                                (smsId in reminderSmsIds) ||
                                (threadId in reminderThreadIds)
                        )
                        threadMap[threadId] = created
                    } else {
                        acc.messageCount += 1
                        if (isIncoming && !isRead) {
                            acc.unreadCount += 1
                        }
                        if (msgMeta?.isStarred == true) acc.hasStarred = true
                        if (msgMeta?.hasReminder == true || smsId in reminderSmsIds) acc.hasReminder = true
                    }
                }
            }
        }.onFailure { e ->
            Log.e(TAG, "Failed querying conversations", e)
        }

        return sortConversationThreads(
            threadMap.values.map { acc ->
                val (displayName, isSavedContact) = resolveContactInfo(acc.address)
                val senderMeta = senderMetaByNormalized[acc.normalizedAddress]
                val finalUnreadCount = if (acc.threadId in localUnreadThreadIds) {
                    maxOf(acc.unreadCount, 1)
                } else {
                    acc.unreadCount
                }
                ConversationThread(
                    threadId = acc.threadId,
                    address = acc.address,
                    normalizedAddress = acc.normalizedAddress,
                    displayName = displayName,
                    isSavedContact = isSavedContact,
                    latestSnippet = acc.latestBody.replace('\n', ' ').trim(),
                    timestamp = acc.latestTimestamp,
                    unreadCount = finalUnreadCount,
                    messageCount = acc.messageCount,
                    category = acc.latestCategory ?: SmsCategory.PERSONAL,
                    isManualOverride = acc.isManualOverride,
                    latestOtp = acc.latestOtp,
                    latestTransaction = acc.latestTransaction,
                    isPinned = senderMeta?.isPinned == true,
                    pinnedAt = senderMeta?.pinnedAt ?: 0L,
                    isMuted = senderMeta?.isMuted == true,
                    isBlocked = senderMeta?.isBlocked == true,
                    isArchived = senderMeta?.isArchived == true,
                    hasOtp = acc.hasOtp,
                    hasStarred = acc.hasStarred,
                    hasReminder = acc.hasReminder,
                    latestSmsId = acc.latestSmsId,
                    latestBody = acc.latestBody
                )
            }
        )
    }

    suspend fun loadMessagesForThread(
        threadId: Long,
        addressFallback: String,
        manualOverrides: Map<String, SmsCategory>,
        messageMetaBySmsId: Map<Long, MessageMetaEntity> = emptyMap(),
        otpSmsIds: Set<Long> = emptySet(),
        reminderSmsIds: Set<Long> = emptySet(),
        includeHidden: Boolean = false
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
                    val meta = messageMetaBySmsId[id]
                    if (!includeHidden && meta != null && (meta.isDeleted || meta.isArchived)) {
                        continue
                    }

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

                    val extractedOtp = if (isIncoming) classification.extractedOtp else null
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
                        extractedOtp = extractedOtp,
                        transactionInfo = if (isIncoming) classification.transactionInfo else null,
                        isStarred = meta?.isStarred == true,
                        isArchived = meta?.isArchived == true,
                        isDeleted = meta?.isDeleted == true,
                        hasReminder = (meta?.hasReminder == true) || (id in reminderSmsIds),
                        hasOtp = !extractedOtp.isNullOrBlank()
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

    suspend fun setThreadsReadState(threadIds: Set<Long>, read: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (threadIds.isEmpty() || !DefaultSmsRoleHelper.isDefaultSmsApp(context)) return@withContext false
        val values = ContentValues().apply {
            put(Telephony.Sms.READ, if (read) 1 else 0)
            put(Telephony.Sms.SEEN, if (read) 1 else 0)
        }
        var anyOk = false
        threadIds.filter { it > 0L }.forEach { threadId ->
            val updated = runCatching {
                if (read) {
                    val countAll = context.contentResolver.update(
                        Telephony.Sms.CONTENT_URI,
                        values,
                        "${Telephony.Sms.THREAD_ID} = ? AND (${Telephony.Sms.READ} = 0 OR ${Telephony.Sms.SEEN} = 0)",
                        arrayOf(threadId.toString())
                    )
                    val countInbox = context.contentResolver.update(
                        Telephony.Sms.Inbox.CONTENT_URI,
                        values,
                        "${Telephony.Sms.THREAD_ID} = ? AND ${Telephony.Sms.READ} = 0",
                        arrayOf(threadId.toString())
                    )
                    maxOf(countAll, countInbox)
                } else {
                    context.contentResolver.update(
                        Telephony.Sms.CONTENT_URI,
                        values,
                        "${Telephony.Sms.THREAD_ID} = ? AND ${Telephony.Sms.TYPE} = ?",
                        arrayOf(threadId.toString(), Telephony.Sms.MESSAGE_TYPE_INBOX.toString())
                    )
                }
            }.getOrDefault(-1)
            if (updated >= 0) anyOk = true
        }
        anyOk
    }

    suspend fun markThreadAsRead(threadId: Long): Boolean = setThreadsReadState(setOf(threadId), read = true)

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

    suspend fun deleteMessagePermanently(smsId: Long): Boolean = withContext(Dispatchers.IO) {
        if (smsId <= 0L || !DefaultSmsRoleHelper.isDefaultSmsApp(context)) return@withContext false
        runCatching {
            context.contentResolver.delete(
                ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, smsId),
                null,
                null
            ) > 0
        }.getOrDefault(false)
    }

    suspend fun loadMessagesForNormalizedAddresses(
        normalizedAddresses: Set<String>,
        manualOverrides: Map<String, SmsCategory>
    ): List<SmsMessageItem> = withContext(Dispatchers.IO) {
        if (normalizedAddresses.isEmpty() || !DefaultSmsRoleHelper.hasReadSmsPermission(context)) {
            return@withContext emptyList()
        }
        val result = mutableListOf<SmsMessageItem>()
        runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(
                    Telephony.Sms._ID,
                    Telephony.Sms.THREAD_ID,
                    Telephony.Sms.ADDRESS,
                    Telephony.Sms.BODY,
                    Telephony.Sms.DATE,
                    Telephony.Sms.READ,
                    Telephony.Sms.TYPE,
                    Telephony.Sms.STATUS
                ),
                null,
                null,
                "${Telephony.Sms.DATE} DESC"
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
                    val addr = cursor.getString(addrIdx)?.trim().orEmpty()
                    if (addr.isEmpty()) continue
                    if (SmsClassifierEngine.normalizeAddress(addr) !in normalizedAddresses) continue

                    val body = cursor.getString(bodyIdx).orEmpty()
                    val type = cursor.getInt(typeIdx)
                    val status = cursor.getInt(statusIdx)
                    val isIncoming = type == Telephony.Sms.MESSAGE_TYPE_INBOX
                    val (_, isSaved) = resolveContactInfo(addr)
                    val classification = SmsClassifierEngine.classify(
                        address = addr,
                        body = body,
                        isSavedContact = isSaved,
                        manualOverrides = manualOverrides
                    )
                    result += SmsMessageItem(
                        id = cursor.getLong(idIdx),
                        threadId = cursor.getLong(threadIdx),
                        address = addr,
                        body = body,
                        timestamp = cursor.getLong(dateIdx),
                        isIncoming = isIncoming,
                        isRead = cursor.getInt(readIdx) == 1,
                        deliveryStatus = mapDeliveryStatus(type, status),
                        category = classification.category,
                        extractedOtp = if (isIncoming) classification.extractedOtp else null,
                        transactionInfo = if (isIncoming) classification.transactionInfo else null
                    )
                }
            }
        }.onFailure { e ->
            Log.e(TAG, "Failed loading messages for blocked senders", e)
        }
        result
    }

    suspend fun loadOtpMessages(
        manualOverrides: Map<String, SmsCategory>
    ): List<OtpListItem> = withContext(Dispatchers.IO) {
        if (!DefaultSmsRoleHelper.hasReadSmsPermission(context)) return@withContext emptyList()
        val otpItems = mutableListOf<OtpListItem>()

        runCatching {
            context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(
                    Telephony.Sms._ID,
                    Telephony.Sms.THREAD_ID,
                    Telephony.Sms.ADDRESS,
                    Telephony.Sms.BODY,
                    Telephony.Sms.DATE,
                    Telephony.Sms.READ
                ),
                null,
                null,
                "${Telephony.Sms.DATE} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(Telephony.Sms._ID)
                val threadIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.THREAD_ID)
                val addrIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
                val readIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.READ)

                while (cursor.moveToNext()) {
                    val address = cursor.getString(addrIdx)?.trim().orEmpty()
                    if (address.isEmpty()) continue
                    val body = cursor.getString(bodyIdx).orEmpty()
                    val (displayName, isSavedContact) = resolveContactInfo(address)
                    val classification = SmsClassifierEngine.classify(
                        address = address,
                        body = body,
                        isSavedContact = isSavedContact,
                        manualOverrides = manualOverrides
                    )
                    val code = classification.extractedOtp
                    if (classification.category == SmsCategory.OTPS && !code.isNullOrBlank()) {
                        otpItems += OtpListItem(
                            smsId = cursor.getLong(idIdx),
                            threadId = cursor.getLong(threadIdx),
                            address = address,
                            displayName = displayName,
                            body = body,
                            otpCode = code,
                            timestamp = cursor.getLong(dateIdx),
                            isRead = cursor.getInt(readIdx) == 1
                        )
                    }
                }
            }
        }.onFailure { e ->
            Log.e(TAG, "Failed loading OTP messages", e)
        }
        return@withContext otpItems
    }

    suspend fun loadRecentIncomingSmsForReminders(
        limit: Int = 400
    ): List<IncomingSmsScanRecord> = withContext(Dispatchers.IO) {
        if (!DefaultSmsRoleHelper.hasReadSmsPermission(context)) return@withContext emptyList()
        val records = mutableListOf<IncomingSmsScanRecord>()
        runCatching {
            context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(
                    Telephony.Sms._ID,
                    Telephony.Sms.THREAD_ID,
                    Telephony.Sms.ADDRESS,
                    Telephony.Sms.BODY,
                    Telephony.Sms.DATE
                ),
                null,
                null,
                "${Telephony.Sms.DATE} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(Telephony.Sms._ID)
                val threadIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.THREAD_ID)
                val addrIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)

                while (cursor.moveToNext() && records.size < limit) {
                    val address = cursor.getString(addrIdx)?.trim().orEmpty()
                    if (address.isEmpty()) continue
                    val body = cursor.getString(bodyIdx).orEmpty()
                    if (body.length < 12) continue
                    val (displayName, _) = resolveContactInfo(address)
                    records += IncomingSmsScanRecord(
                        smsId = cursor.getLong(idIdx),
                        threadId = cursor.getLong(threadIdx),
                        address = address,
                        normalizedAddress = SmsClassifierEngine.normalizeAddress(address),
                        displayName = displayName,
                        body = body,
                        timestamp = cursor.getLong(dateIdx)
                    )
                }
            }
        }.onFailure { e ->
            Log.e(TAG, "Failed scanning incoming SMS for reminders", e)
        }
        return@withContext records
    }

    suspend fun exportAllSmsForBackup(
        onProgress: (processed: Int, total: Int) -> Unit = { _, _ -> }
    ): List<RawSmsBackupRecord> = withContext(Dispatchers.IO) {
        if (!DefaultSmsRoleHelper.hasReadSmsPermission(context)) return@withContext emptyList()
        val exported = mutableListOf<RawSmsBackupRecord>()
        runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(
                    Telephony.Sms.ADDRESS,
                    Telephony.Sms.BODY,
                    Telephony.Sms.DATE,
                    Telephony.Sms.DATE_SENT,
                    Telephony.Sms.READ,
                    Telephony.Sms.SEEN,
                    Telephony.Sms.TYPE,
                    Telephony.Sms.STATUS
                ),
                null,
                null,
                "${Telephony.Sms.DATE} ASC"
            )?.use { cursor ->
                val total = cursor.count.coerceAtLeast(1)
                val addrIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
                val dateSentIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE_SENT)
                val readIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.READ)
                val seenIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.SEEN)
                val typeIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.TYPE)
                val statusIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.STATUS)

                var count = 0
                while (cursor.moveToNext()) {
                    val addr = cursor.getString(addrIdx)?.trim().orEmpty()
                    if (addr.isEmpty()) continue
                    exported += RawSmsBackupRecord(
                        address = addr,
                        body = cursor.getString(bodyIdx).orEmpty(),
                        date = cursor.getLong(dateIdx),
                        dateSent = cursor.getLong(dateSentIdx),
                        read = cursor.getInt(readIdx),
                        seen = cursor.getInt(seenIdx),
                        type = cursor.getInt(typeIdx),
                        status = cursor.getInt(statusIdx)
                    )
                    count++
                    if (count % 50 == 0 || count == total) {
                        onProgress(count, total)
                    }
                }
            }
        }.onFailure { e ->
            Log.e(TAG, "Failed exporting SMS messages for backup", e)
        }
        exported
    }

    suspend fun restoreSmsFromBackup(
        records: List<RawSmsBackupRecord>,
        onProgress: (processed: Int, total: Int) -> Unit = { _, _ -> }
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        if (records.isEmpty() || !DefaultSmsRoleHelper.isDefaultSmsApp(context)) {
            return@withContext 0 to 0
        }

        // Build fingerprint set of existing messages to prevent duplicate insertions on re-restore
        val existingFingerprints = HashSet<String>()
        runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.DATE, Telephony.Sms.TYPE, Telephony.Sms.BODY),
                null,
                null,
                null
            )?.use { cursor ->
                val addrIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val dateIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
                val typeIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.TYPE)
                val bodyIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
                while (cursor.moveToNext()) {
                    val key = smsFingerprint(
                        address = cursor.getString(addrIdx).orEmpty(),
                        date = cursor.getLong(dateIdx),
                        type = cursor.getInt(typeIdx),
                        body = cursor.getString(bodyIdx).orEmpty()
                    )
                    existingFingerprints.add(key)
                }
            }
        }

        var inserted = 0
        var skipped = 0
        val total = records.size
        records.forEachIndexed { idx, rec ->
            val key = smsFingerprint(rec.address, rec.date, rec.type, rec.body)
            if (existingFingerprints.contains(key)) {
                skipped++
            } else {
                val values = ContentValues().apply {
                    put(Telephony.Sms.ADDRESS, rec.address)
                    put(Telephony.Sms.BODY, rec.body)
                    put(Telephony.Sms.DATE, rec.date)
                    put(Telephony.Sms.DATE_SENT, if (rec.dateSent > 0L) rec.dateSent else rec.date)
                    put(Telephony.Sms.READ, rec.read)
                    put(Telephony.Sms.SEEN, rec.seen)
                    put(Telephony.Sms.TYPE, rec.type)
                    put(Telephony.Sms.STATUS, rec.status)
                }
                val uri = runCatching {
                    context.contentResolver.insert(Telephony.Sms.CONTENT_URI, values)
                }.getOrNull()
                if (uri != null) {
                    inserted++
                    existingFingerprints.add(key)
                }
            }
            if ((idx + 1) % 25 == 0 || idx + 1 == total) {
                onProgress(idx + 1, total)
            }
        }
        inserted to skipped
    }

    private fun smsFingerprint(address: String, date: Long, type: Int, body: String): String {
        return "${SmsClassifierEngine.normalizeAddress(address)}|$date|$type|${body.hashCode()}"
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
