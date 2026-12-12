package com.example.ui.viewmodel

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DefaultSmsRoleHelper
import com.example.data.SmsRepository
import com.example.data.UserPreferencesRepository
import com.example.data.local.MessageMetaEntity
import com.example.data.local.OtpRecordEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.SenderMetaEntity
import com.example.data.local.SmsManagerDatabase
import com.example.domain.SmsClassifierEngine
import com.example.model.ContactItem
import com.example.model.ConversationThread
import com.example.model.InboxTab
import com.example.model.OtpListItem
import com.example.model.SmsCategory
import com.example.model.SmsMessageItem
import com.example.model.ThemeMode
import com.example.model.ThemePalette
import com.example.model.UserPreferences
import com.example.sms.notification.SmsNotificationHelper
import com.example.sms.worker.OtpCleanupScheduler
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

data class SmsUiState(
    val isLoading: Boolean = true,
    val isDefaultSmsApp: Boolean = false,
    val hasReadSmsPermission: Boolean = false,
    val hasSendSmsPermission: Boolean = false,
    val hasContactsPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val selectedTab: InboxTab = InboxTab.PERSONAL,
    val searchQuery: String = "",
    val allThreads: List<ConversationThread> = emptyList(),
    val otpItems: List<OtpListItem> = emptyList(),
    val expiredOtpCount: Int = 0,
    val isSweepingOtps: Boolean = false,
    val preferences: UserPreferences = UserPreferences(),
    val bannerDismissed: Boolean = false,
    val activeReminderCount: Int = 0
) {
    val unreadCountByTab: Map<InboxTab, Int>
        get() = mapOf(
            InboxTab.PERSONAL to allThreads.filter { it.category == SmsCategory.PERSONAL }.sumOf { it.unreadCount },
            InboxTab.TRANSACTIONS to allThreads.filter { it.category == SmsCategory.TRANSACTIONS }.sumOf { it.unreadCount },
            InboxTab.REMINDERS to activeReminderCount,
            InboxTab.PROMOTIONS to allThreads.filter { it.category == SmsCategory.PROMOTIONS }.sumOf { it.unreadCount }
        )

    val visibleThreads: List<ConversationThread>
        get() {
            val q = searchQuery.trim()
            return if (q.isEmpty()) {
                val targetCategory = when (selectedTab) {
                    InboxTab.PERSONAL -> SmsCategory.PERSONAL
                    InboxTab.TRANSACTIONS -> SmsCategory.TRANSACTIONS
                    InboxTab.PROMOTIONS -> SmsCategory.PROMOTIONS
                    InboxTab.REMINDERS -> return emptyList()
                }
                allThreads.filter { it.category == targetCategory }
            } else {
                allThreads.filter { thread ->
                    thread.displayName.contains(q, ignoreCase = true) ||
                        thread.address.contains(q, ignoreCase = true) ||
                        thread.latestSnippet.contains(q, ignoreCase = true) ||
                        (thread.latestOtp?.contains(q, ignoreCase = true) == true) ||
                        (thread.latestTransaction?.bankName?.contains(q, ignoreCase = true) == true) ||
                        (thread.latestTransaction?.amountDisplay?.contains(q, ignoreCase = true) == true)
                }
            }
        }
}

data class ActiveChatState(
    val threadId: Long = -1L,
    val address: String = "",
    val normalizedAddress: String = "",
    val displayName: String = "",
    val isSavedContact: Boolean = false,
    val category: SmsCategory = SmsCategory.PERSONAL,
    val isManualOverride: Boolean = false,
    val isPinned: Boolean = false,
    val isMuted: Boolean = false,
    val isBlocked: Boolean = false,
    val messages: List<SmsMessageItem> = emptyList(),
    val isLoading: Boolean = false,
    val isSending: Boolean = false
)

data class CollectionsState(
    val starredMessages: List<MessageMetaEntity> = emptyList(),
    val archivedThreads: List<ConversationThread> = emptyList(),
    val archivedMessages: List<MessageMetaEntity> = emptyList(),
    val blockedSenders: List<SenderMetaEntity> = emptyList(),
    val blockedMessages: List<SmsMessageItem> = emptyList(),
    val deletedMessages: List<MessageMetaEntity> = emptyList()
)

private data class CombinedLocalData(
    val prefs: UserPreferences,
    val otpRecords: List<OtpRecordEntity>,
    val senderMeta: Map<String, SenderMetaEntity>,
    val messageMeta: Map<Long, MessageMetaEntity>,
    val reminders: List<ReminderEntity>
)

@OptIn(FlowPreview::class)
class SmsAppViewModel(application: Application) : AndroidViewModel(application) {

    private val smsRepository = SmsRepository(application)
    private val prefsRepository = UserPreferencesRepository(application)
    private val database = SmsManagerDatabase.getInstance(application)
    private val otpRecordDao = database.otpRecordDao()
    private val senderMetaDao = database.senderMetaDao()
    private val messageMetaDao = database.messageMetaDao()
    private val reminderDao = database.reminderDao()

    private val _uiState = MutableStateFlow(SmsUiState())
    val uiState: StateFlow<SmsUiState> = _uiState.asStateFlow()

    private val _activeChat = MutableStateFlow(ActiveChatState())
    val activeChat: StateFlow<ActiveChatState> = _activeChat.asStateFlow()

    private val _collections = MutableStateFlow(CollectionsState())
    val collections: StateFlow<CollectionsState> = _collections.asStateFlow()

    private val _contacts = MutableStateFlow<List<ContactItem>>(emptyList())
    val contacts: StateFlow<List<ContactItem>> = _contacts.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private val refreshTrigger = MutableSharedFlow<Unit>(replay = 1, extraBufferCapacity = 4)

    @Volatile
    private var latestSenderMeta: Map<String, SenderMetaEntity> = emptyMap()

    @Volatile
    private var latestMessageMeta: Map<Long, MessageMetaEntity> = emptyMap()

    @Volatile
    private var latestOtpSmsIds: Set<Long> = emptySet()

    @Volatile
    private var latestReminderSmsIds: Set<Long> = emptySet()

    init {
        refreshPermissionsAndRole()
        refreshTrigger.tryEmit(Unit)

        viewModelScope.launch {
            smsRepository.observeSmsDatabaseChanges()
                .debounce(180L)
                .collectLatest {
                    refreshTrigger.tryEmit(Unit)
                }
        }

        val roomAndPrefsFlow = combine(
            prefsRepository.preferencesFlow,
            otpRecordDao.observeAll(),
            senderMetaDao.observeAll(),
            messageMetaDao.observeAll(),
            reminderDao.observeAll()
        ) { prefs, otps, senders, messages, reminders ->
            CombinedLocalData(
                prefs = prefs,
                otpRecords = otps,
                senderMeta = senders.associateBy { it.normalizedAddress },
                messageMeta = messages.associateBy { it.smsId },
                reminders = reminders
            )
        }

        viewModelScope.launch {
            combine(roomAndPrefsFlow, refreshTrigger) { data, _ -> data }
                .collectLatest { data ->
                    latestSenderMeta = data.senderMeta
                    latestMessageMeta = data.messageMeta
                    latestOtpSmsIds = data.otpRecords.mapTo(HashSet()) { it.smsId }
                    latestReminderSmsIds = data.reminders
                        .asSequence()
                        .filter { it.smsId > 0L }
                        .mapTo(HashSet()) { it.smsId }
                    _uiState.update {
                        it.copy(
                            preferences = data.prefs,
                            activeReminderCount = data.reminders.count { r -> !r.isCompleted }
                        )
                    }
                    reloadInboxAndActiveChat(data)
                }
        }
    }

    fun refreshPermissionsAndRole() {
        val ctx = getApplication<Application>()
        val isDefault = DefaultSmsRoleHelper.isDefaultSmsApp(ctx)
        val hasRead = DefaultSmsRoleHelper.hasReadSmsPermission(ctx)
        val hasSend = DefaultSmsRoleHelper.hasSendSmsPermission(ctx)
        val hasContacts = DefaultSmsRoleHelper.hasContactsPermission(ctx)
        val hasNotif = DefaultSmsRoleHelper.hasNotificationPermission(ctx)

        if (hasContacts) {
            smsRepository.clearContactCache()
        }

        _uiState.update {
            it.copy(
                isDefaultSmsApp = isDefault,
                hasReadSmsPermission = hasRead,
                hasSendSmsPermission = hasSend,
                hasContactsPermission = hasContacts,
                hasNotificationPermission = hasNotif
            )
        }
        refreshTrigger.tryEmit(Unit)
    }

    private suspend fun reloadInboxAndActiveChat(data: CombinedLocalData) {
        if (!_uiState.value.hasReadSmsPermission) {
            val replicatedOnly = data.otpRecords.map { it.toOtpListItem() }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    allThreads = emptyList(),
                    otpItems = replicatedOnly,
                    expiredOtpCount = 0
                )
            }
            return
        }

        val otpSmsIds = data.otpRecords.mapTo(HashSet()) { it.smsId }
        val reminderSmsIds = data.reminders
            .asSequence()
            .filter { it.smsId > 0L }
            .mapTo(HashSet()) { it.smsId }
        val reminderThreadIds = data.reminders
            .asSequence()
            .filter { it.threadId > 0L }
            .mapTo(HashSet()) { it.threadId }

        val threads = smsRepository.loadConversations(
            manualOverrides = data.prefs.senderCategoryOverrides,
            senderMetaByNormalized = data.senderMeta,
            messageMetaBySmsId = data.messageMeta,
            otpSmsIds = otpSmsIds,
            reminderSmsIds = reminderSmsIds,
            reminderThreadIds = reminderThreadIds
        )
        val liveOtps = smsRepository.loadOtpMessages(data.prefs.senderCategoryOverrides)
            .filterNot { otp ->
                val meta = data.messageMeta[otp.smsId]
                meta?.isDeleted == true
            }
        val mergedOtps = mergeOtpItems(liveOtps, data.otpRecords)
        val expiredCount = smsRepository.countExpiredOtps(
            data.prefs.senderCategoryOverrides,
            olderThanHours = 24L
        )

        val allThreadsIncludingHidden = smsRepository.loadConversations(
            manualOverrides = data.prefs.senderCategoryOverrides,
            senderMetaByNormalized = data.senderMeta,
            messageMetaBySmsId = data.messageMeta,
            otpSmsIds = otpSmsIds,
            reminderSmsIds = reminderSmsIds,
            reminderThreadIds = reminderThreadIds,
            includeHidden = true
        )
        val archivedThreads = allThreadsIncludingHidden.filter { it.isArchived && !it.isBlocked }
        val blockedSenders = data.senderMeta.values
            .filter { it.isBlocked }
            .sortedByDescending { it.updatedAt }
        val blockedMessages = smsRepository.loadMessagesForNormalizedAddresses(
            normalizedAddresses = blockedSenders.map { it.normalizedAddress }.toSet(),
            manualOverrides = data.prefs.senderCategoryOverrides
        )

        _collections.value = CollectionsState(
            starredMessages = data.messageMeta.values
                .filter { it.isStarred && !it.isDeleted }
                .sortedByDescending { it.timestamp },
            archivedThreads = archivedThreads,
            archivedMessages = data.messageMeta.values
                .filter { it.isArchived && !it.isDeleted }
                .sortedByDescending { it.timestamp },
            blockedSenders = blockedSenders,
            blockedMessages = blockedMessages,
            deletedMessages = data.messageMeta.values
                .filter { it.isDeleted }
                .sortedByDescending { it.deletedAt }
        )

        _uiState.update {
            it.copy(
                isLoading = false,
                allThreads = threads,
                otpItems = mergedOtps,
                expiredOtpCount = expiredCount
            )
        }

        val currentChat = _activeChat.value
        if (currentChat.threadId > 0L || currentChat.address.isNotBlank()) {
            loadChatInternal(
                threadId = currentChat.threadId,
                address = currentChat.address,
                overrides = data.prefs.senderCategoryOverrides,
                senderMeta = data.senderMeta,
                messageMeta = data.messageMeta,
                otpSmsIds = otpSmsIds,
                reminderSmsIds = reminderSmsIds
            )
        }
    }

    private fun mergeOtpItems(
        liveOtps: List<OtpListItem>,
        savedRecords: List<OtpRecordEntity>
    ): List<OtpListItem> {
        val byId = LinkedHashMap<Long, OtpListItem>()
        liveOtps.forEach { byId[it.smsId] = it }
        savedRecords.forEach { record ->
            if (!byId.containsKey(record.smsId)) {
                byId[record.smsId] = record.toOtpListItem()
            } else {
                byId[record.smsId] = byId.getValue(record.smsId).copy(isReplicatedRecord = true)
            }
        }
        return byId.values.sortedByDescending { it.timestamp }
    }

    private fun OtpRecordEntity.toOtpListItem(): OtpListItem = OtpListItem(
        smsId = smsId,
        threadId = threadId,
        address = address,
        displayName = displayName,
        body = body,
        otpCode = otpCode,
        timestamp = timestamp,
        isRead = true,
        isReplicatedRecord = true
    )

    fun selectTab(tab: InboxTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun dismissDefaultSmsBanner() {
        _uiState.update { it.copy(bannerDismissed = true) }
    }

    fun openChat(threadId: Long, address: String) {
        val resolvedThreadId = if (threadId > 0L) threadId else smsRepository.getOrCreateThreadId(address)
        val (displayName, isSaved) = smsRepository.resolveContactInfo(address)
        val normalized = SmsClassifierEngine.normalizeAddress(address)
        _activeChat.value = ActiveChatState(
            threadId = resolvedThreadId,
            address = address,
            normalizedAddress = normalized,
            displayName = displayName,
            isSavedContact = isSaved,
            isLoading = true
        )

        viewModelScope.launch {
            val prefs = _uiState.value.preferences
            loadChatInternal(
                threadId = resolvedThreadId,
                address = address,
                overrides = prefs.senderCategoryOverrides,
                senderMeta = latestSenderMeta,
                messageMeta = latestMessageMeta,
                otpSmsIds = latestOtpSmsIds,
                reminderSmsIds = latestReminderSmsIds
            )
            if (resolvedThreadId > 0L) {
                smsRepository.markThreadAsRead(resolvedThreadId)
                SmsNotificationHelper.cancelThreadNotification(getApplication(), resolvedThreadId, address)
                refreshTrigger.tryEmit(Unit)
            }
        }
    }

    fun closeChat() {
        _activeChat.value = ActiveChatState()
    }

    private suspend fun loadChatInternal(
        threadId: Long,
        address: String,
        overrides: Map<String, SmsCategory>,
        senderMeta: Map<String, SenderMetaEntity>,
        messageMeta: Map<Long, MessageMetaEntity>,
        otpSmsIds: Set<Long> = emptySet(),
        reminderSmsIds: Set<Long> = emptySet()
    ) {
        val messages = smsRepository.loadMessagesForThread(
            threadId = threadId,
            addressFallback = address,
            manualOverrides = overrides,
            messageMetaBySmsId = messageMeta,
            otpSmsIds = otpSmsIds,
            reminderSmsIds = reminderSmsIds
        )
        val effectiveAddress = messages.lastOrNull()?.address?.ifBlank { address } ?: address
        val (displayName, isSaved) = smsRepository.resolveContactInfo(effectiveAddress)
        val normalized = SmsClassifierEngine.normalizeAddress(effectiveAddress)
        val latestMsg = messages.lastOrNull()
        val classification = SmsClassifierEngine.classify(
            address = effectiveAddress,
            body = latestMsg?.body.orEmpty(),
            isSavedContact = isSaved,
            manualOverrides = overrides
        )
        val meta = senderMeta[normalized]
        _activeChat.update {
            it.copy(
                threadId = messages.lastOrNull()?.threadId ?: threadId,
                address = effectiveAddress,
                normalizedAddress = normalized,
                displayName = displayName,
                isSavedContact = isSaved,
                category = classification.category,
                isManualOverride = classification.isManualOverride,
                isPinned = meta?.isPinned == true,
                isMuted = meta?.isMuted == true,
                isBlocked = meta?.isBlocked == true,
                messages = messages,
                isLoading = false
            )
        }
    }

    fun sendSmsMessage(address: String, body: String, retryMessageId: Long? = null) {
        val cleanBody = body.trim()
        val cleanAddress = address.trim()
        if (cleanBody.isEmpty() || cleanAddress.isEmpty()) return

        viewModelScope.launch {
            _activeChat.update { it.copy(isSending = true) }
            val result = smsRepository.sendSms(
                address = cleanAddress,
                body = cleanBody,
                retryMessageId = retryMessageId
            )
            _activeChat.update { it.copy(isSending = false) }
            if (result.success) {
                if (result.threadId > 0L && _activeChat.value.threadId <= 0L) {
                    _activeChat.update { it.copy(threadId = result.threadId) }
                }
                if (!_uiState.value.isDefaultSmsApp) {
                    _snackbarEvents.emit("SMS sent. Set Sms Manager as Default SMS to save & track delivery.")
                }
                refreshTrigger.tryEmit(Unit)
            } else {
                _snackbarEvents.emit(result.errorMessage ?: "Could not send SMS.")
            }
        }
    }

    // --- Sender Multi-Select Contextual Actions (Inbox) ---

    fun togglePinSenders(threads: List<ConversationThread>) {
        if (threads.isEmpty()) return
        val shouldPin = threads.any { !it.isPinned }
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            threads.forEach { thread ->
                val existing = senderMetaDao.getByNormalizedAddress(thread.normalizedAddress)
                senderMetaDao.upsert(
                    (existing ?: SenderMetaEntity(
                        normalizedAddress = thread.normalizedAddress,
                        address = thread.address,
                        displayName = thread.displayName
                    )).copy(
                        address = thread.address,
                        displayName = thread.displayName,
                        isPinned = shouldPin,
                        pinnedAt = if (shouldPin) now else 0L,
                        updatedAt = now
                    )
                )
            }
            _snackbarEvents.emit(
                if (shouldPin) "Pinned ${threads.size} sender${if (threads.size == 1) "" else "s"}"
                else "Unpinned ${threads.size} sender${if (threads.size == 1) "" else "s"}"
            )
        }
    }

    fun archiveThreads(threads: List<ConversationThread>) {
        if (threads.isEmpty()) return
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            threads.forEach { thread ->
                val existing = senderMetaDao.getByNormalizedAddress(thread.normalizedAddress)
                senderMetaDao.upsert(
                    (existing ?: SenderMetaEntity(
                        normalizedAddress = thread.normalizedAddress,
                        address = thread.address,
                        displayName = thread.displayName
                    )).copy(
                        address = thread.address,
                        displayName = thread.displayName,
                        isArchived = true,
                        updatedAt = now
                    )
                )
                SmsNotificationHelper.cancelThreadNotification(getApplication(), thread.threadId, thread.address)
            }
            _snackbarEvents.emit("Archived ${threads.size} conversation${if (threads.size == 1) "" else "s"}")
        }
    }

    fun softDeleteThreads(threads: List<ConversationThread>, onDone: () -> Unit = {}) {
        if (threads.isEmpty()) return
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            val overrides = _uiState.value.preferences.senderCategoryOverrides
            var totalMessages = 0
            threads.forEach { thread ->
                val rawMessages = smsRepository.loadMessagesForThread(
                    threadId = thread.threadId,
                    addressFallback = thread.address,
                    manualOverrides = overrides,
                    messageMetaBySmsId = latestMessageMeta,
                    includeHidden = false
                )
                rawMessages.forEach { msg ->
                    val existing = messageMetaDao.getBySmsId(msg.id)
                    messageMetaDao.upsert(
                        (existing ?: MessageMetaEntity(
                            smsId = msg.id,
                            threadId = msg.threadId,
                            address = msg.address,
                            displayName = thread.displayName,
                            body = msg.body,
                            timestamp = msg.timestamp,
                            isIncoming = msg.isIncoming
                        )).copy(
                            displayName = thread.displayName,
                            isDeleted = true,
                            deletedAt = now,
                            updatedAt = now
                        )
                    )
                    totalMessages++
                }
                SmsNotificationHelper.cancelThreadNotification(getApplication(), thread.threadId, thread.address)
            }
            refreshTrigger.tryEmit(Unit)
            _snackbarEvents.emit("Moved $totalMessages message${if (totalMessages == 1) "" else "s"} to Deleted")
            onDone()
        }
    }

    fun toggleMuteSenders(threads: List<ConversationThread>) {
        if (threads.isEmpty()) return
        val shouldMute = threads.any { !it.isMuted }
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            threads.forEach { thread ->
                val existing = senderMetaDao.getByNormalizedAddress(thread.normalizedAddress)
                senderMetaDao.upsert(
                    (existing ?: SenderMetaEntity(
                        normalizedAddress = thread.normalizedAddress,
                        address = thread.address,
                        displayName = thread.displayName
                    )).copy(
                        address = thread.address,
                        displayName = thread.displayName,
                        isMuted = shouldMute,
                        updatedAt = now
                    )
                )
            }
            _snackbarEvents.emit(
                if (shouldMute) "Muted ${threads.size} sender${if (threads.size == 1) "" else "s"}"
                else "Unmuted ${threads.size} sender${if (threads.size == 1) "" else "s"}"
            )
        }
    }

    fun blockSenders(threads: List<ConversationThread>) {
        if (threads.isEmpty()) return
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            threads.forEach { thread ->
                val existing = senderMetaDao.getByNormalizedAddress(thread.normalizedAddress)
                senderMetaDao.upsert(
                    (existing ?: SenderMetaEntity(
                        normalizedAddress = thread.normalizedAddress,
                        address = thread.address,
                        displayName = thread.displayName
                    )).copy(
                        address = thread.address,
                        displayName = thread.displayName,
                        isBlocked = true,
                        isPinned = false,
                        updatedAt = now
                    )
                )
                SmsNotificationHelper.cancelThreadNotification(getApplication(), thread.threadId, thread.address)
            }
            _snackbarEvents.emit("Blocked ${threads.size} sender${if (threads.size == 1) "" else "s"}. Future messages will arrive silently.")
        }
    }

    fun blockSenderByAddress(address: String, displayName: String, onBlocked: () -> Unit = {}) {
        val normalized = SmsClassifierEngine.normalizeAddress(address)
        if (normalized.isBlank()) return
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            val existing = senderMetaDao.getByNormalizedAddress(normalized)
            senderMetaDao.upsert(
                (existing ?: SenderMetaEntity(
                    normalizedAddress = normalized,
                    address = address,
                    displayName = displayName.ifBlank { address }
                )).copy(
                    address = address,
                    displayName = displayName.ifBlank { address },
                    isBlocked = true,
                    isPinned = false,
                    updatedAt = now
                )
            )
            _snackbarEvents.emit("Blocked ${displayName.ifBlank { address }}")
            onBlocked()
        }
    }

    fun setThreadsReadState(threadIds: Set<Long>, read: Boolean) {
        if (threadIds.isEmpty()) return
        viewModelScope.launch {
            val ok = smsRepository.setThreadsReadState(threadIds, read)
            if (ok) {
                if (read) {
                    threadIds.forEach { id -> SmsNotificationHelper.cancelThreadNotification(getApplication(), id) }
                }
                refreshTrigger.tryEmit(Unit)
                _snackbarEvents.emit(if (read) "Marked as read" else "Marked as unread")
            } else {
                _snackbarEvents.emit("Set Sms Manager as Default SMS App to change read status.")
            }
        }
    }

    // --- Message Multi-Select Contextual Actions (Chat) ---

    fun softDeleteMessages(messages: List<SmsMessageItem>, displayName: String) {
        if (messages.isEmpty()) return
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            messages.forEach { msg ->
                val existing = messageMetaDao.getBySmsId(msg.id)
                messageMetaDao.upsert(
                    (existing ?: MessageMetaEntity(
                        smsId = msg.id,
                        threadId = msg.threadId,
                        address = msg.address,
                        displayName = displayName.ifBlank { msg.address },
                        body = msg.body,
                        timestamp = msg.timestamp,
                        isIncoming = msg.isIncoming
                    )).copy(
                        displayName = displayName.ifBlank { msg.address },
                        isDeleted = true,
                        deletedAt = now,
                        updatedAt = now
                    )
                )
            }
            refreshTrigger.tryEmit(Unit)
            _snackbarEvents.emit("Moved ${messages.size} message${if (messages.size == 1) "" else "s"} to Deleted")
        }
    }

    fun copyMessagesText(messages: List<SmsMessageItem>) {
        if (messages.isEmpty()) return
        val combined = messages.sortedBy { it.timestamp }.joinToString("\n\n") { it.body }
        val clipboard = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("SMS Message", combined))
        _snackbarEvents.tryEmit(
            if (messages.size == 1) "Message copied" else "Copied ${messages.size} messages"
        )
    }

    fun toggleStarMessages(messages: List<SmsMessageItem>, displayName: String) {
        if (messages.isEmpty()) return
        val shouldStar = messages.any { !it.isStarred }
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            messages.forEach { msg ->
                val existing = messageMetaDao.getBySmsId(msg.id)
                messageMetaDao.upsert(
                    (existing ?: MessageMetaEntity(
                        smsId = msg.id,
                        threadId = msg.threadId,
                        address = msg.address,
                        displayName = displayName.ifBlank { msg.address },
                        body = msg.body,
                        timestamp = msg.timestamp,
                        isIncoming = msg.isIncoming
                    )).copy(
                        displayName = displayName.ifBlank { msg.address },
                        isStarred = shouldStar,
                        updatedAt = now
                    )
                )
            }
            _snackbarEvents.emit(
                if (shouldStar) "Starred ${messages.size} message${if (messages.size == 1) "" else "s"}"
                else "Removed star from ${messages.size} message${if (messages.size == 1) "" else "s"}"
            )
        }
    }

    fun archiveMessages(messages: List<SmsMessageItem>, displayName: String) {
        if (messages.isEmpty()) return
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            messages.forEach { msg ->
                val existing = messageMetaDao.getBySmsId(msg.id)
                messageMetaDao.upsert(
                    (existing ?: MessageMetaEntity(
                        smsId = msg.id,
                        threadId = msg.threadId,
                        address = msg.address,
                        displayName = displayName.ifBlank { msg.address },
                        body = msg.body,
                        timestamp = msg.timestamp,
                        isIncoming = msg.isIncoming
                    )).copy(
                        displayName = displayName.ifBlank { msg.address },
                        isArchived = true,
                        updatedAt = now
                    )
                )
            }
            refreshTrigger.tryEmit(Unit)
            _snackbarEvents.emit("Archived ${messages.size} message${if (messages.size == 1) "" else "s"}")
        }
    }

    fun addReminderFromMessage(message: SmsMessageItem, displayName: String) {
        val now = System.currentTimeMillis()
        val defaultDue = now + TimeUnit.DAYS.toMillis(1L)
        viewModelScope.launch {
            val senderLabel = displayName.ifBlank { message.address }
            val tx = message.transactionInfo
            val title = buildString {
                if (!tx?.bankName.isNullOrBlank()) {
                    append(tx?.bankName)
                    append(" reminder")
                } else {
                    append("Reminder from ")
                    append(senderLabel)
                }
            }
            reminderDao.upsert(
                ReminderEntity(
                    smsId = message.id,
                    threadId = message.threadId,
                    address = message.address,
                    displayName = senderLabel,
                    type = if (tx != null) "BILL_UTILITY" else "MANUAL",
                    title = title,
                    subtitle = message.body.take(120),
                    amountDisplay = tx?.amountDisplay,
                    dueTimestamp = defaultDue
                )
            )
            val existing = messageMetaDao.getBySmsId(message.id)
            messageMetaDao.upsert(
                (existing ?: MessageMetaEntity(
                    smsId = message.id,
                    threadId = message.threadId,
                    address = message.address,
                    displayName = senderLabel,
                    body = message.body,
                    timestamp = message.timestamp,
                    isIncoming = message.isIncoming
                )).copy(
                    displayName = senderLabel,
                    hasReminder = true,
                    updatedAt = now
                )
            )
            _snackbarEvents.emit("Reminder added from message")
        }
    }

    fun copyOtp(
        otp: String,
        threadId: Long = -1L,
        smsId: Long = -1L,
        address: String = "",
        displayName: String = "",
        body: String = "",
        timestamp: Long = System.currentTimeMillis()
    ) {
        val prefs = _uiState.value.preferences
        SmsNotificationHelper.copyOtpToClipboard(
            context = getApplication(),
            otp = otp,
            markSensitive = prefs.sensitiveOtpClipboard
        )
        _snackbarEvents.tryEmit("Copied OTP $otp (saved in Manage OTPs)")

        viewModelScope.launch {
            if (smsId > 0L && body.isNotBlank()) {
                val resolvedName = displayName.ifBlank {
                    if (address.isNotBlank()) smsRepository.resolveContactInfo(address).first else "Unknown"
                }
                otpRecordDao.upsert(
                    OtpRecordEntity(
                        smsId = smsId,
                        threadId = threadId,
                        address = address,
                        displayName = resolvedName,
                        body = body,
                        otpCode = otp,
                        timestamp = timestamp
                    )
                )
            }
            if (prefs.autoMarkReadOnOtpCopy && threadId > 0L) {
                smsRepository.markThreadAsRead(threadId)
                SmsNotificationHelper.cancelThreadNotification(getApplication(), threadId)
                refreshTrigger.tryEmit(Unit)
            }
        }
    }

    fun deleteThread(threadId: Long, onDeleted: () -> Unit = {}) {
        val matched = _uiState.value.allThreads.firstOrNull { it.threadId == threadId }
        if (matched != null) {
            softDeleteThreads(listOf(matched), onDone = onDeleted)
        } else {
            val chat = _activeChat.value
            if (chat.threadId == threadId && chat.messages.isNotEmpty()) {
                softDeleteMessages(chat.messages, chat.displayName)
                onDeleted()
            }
        }
    }

    fun setSenderCategoryOverride(normalizedAddress: String, category: SmsCategory?) {
        viewModelScope.launch {
            prefsRepository.setSenderCategoryOverride(normalizedAddress, category)
            val msg = if (category == null) {
                "Reset sender to automatic sorting"
            } else {
                "Moved sender to ${category.label}"
            }
            _snackbarEvents.emit(msg)
        }
    }

    fun setThemePalette(palette: ThemePalette) {
        viewModelScope.launch { prefsRepository.setThemePalette(palette) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefsRepository.setThemeMode(mode) }
    }

    fun setAutoDeleteOtps(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepository.setAutoDeleteOtps(enabled)
            OtpCleanupScheduler.syncSchedule(getApplication(), enabled)
            _snackbarEvents.emit(
                if (enabled) "Auto-delete OTPs (>24h) enabled"
                else "Auto-delete OTPs paused"
            )
        }
    }

    fun setAutoMarkReadOnOtpCopy(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setAutoMarkReadOnOtpCopy(enabled) }
    }

    fun setSensitiveOtpClipboard(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setSensitiveOtpClipboard(enabled) }
    }

    fun sweepExpiredOtpsNow() {
        viewModelScope.launch {
            if (!_uiState.value.isDefaultSmsApp) {
                _snackbarEvents.emit("Set Sms Manager as Default SMS App to delete expired OTPs.")
                return@launch
            }
            _uiState.update { it.copy(isSweepingOtps = true) }
            val deleted = smsRepository.deleteExpiredOtps(
                manualOverrides = _uiState.value.preferences.senderCategoryOverrides,
                olderThanHours = 24L
            )
            val cutoff = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(24L)
            otpRecordDao.deleteOlderThan(cutoff)
            prefsRepository.recordOtpSweep(deletedCount = deleted)
            _uiState.update { it.copy(isSweepingOtps = false) }
            refreshTrigger.tryEmit(Unit)
            _snackbarEvents.emit(
                when (deleted) {
                    0 -> "No OTP messages older than 24 hours found."
                    1 -> "Swept 1 expired OTP message."
                    else -> "Swept $deleted expired OTP messages."
                }
            )
        }
    }

    // --- Starred, Archived, Blocked & Deleted Screen Actions ---

    fun unstarMessage(smsId: Long) {
        viewModelScope.launch {
            val existing = messageMetaDao.getBySmsId(smsId) ?: return@launch
            messageMetaDao.upsert(existing.copy(isStarred = false, updatedAt = System.currentTimeMillis()))
            _snackbarEvents.emit("Removed from Starred")
        }
    }

    fun unarchiveSender(normalizedAddress: String) {
        viewModelScope.launch {
            val existing = senderMetaDao.getByNormalizedAddress(normalizedAddress) ?: return@launch
            senderMetaDao.upsert(existing.copy(isArchived = false, updatedAt = System.currentTimeMillis()))
            _snackbarEvents.emit("Conversation moved back to inbox")
        }
    }

    fun unarchiveMessage(smsId: Long) {
        viewModelScope.launch {
            val existing = messageMetaDao.getBySmsId(smsId) ?: return@launch
            messageMetaDao.upsert(existing.copy(isArchived = false, updatedAt = System.currentTimeMillis()))
            _snackbarEvents.emit("Message unarchived")
        }
    }

    fun unblockSender(normalizedAddress: String) {
        viewModelScope.launch {
            val existing = senderMetaDao.getByNormalizedAddress(normalizedAddress) ?: return@launch
            senderMetaDao.upsert(existing.copy(isBlocked = false, updatedAt = System.currentTimeMillis()))
            _snackbarEvents.emit("Unblocked ${existing.displayName}")
        }
    }

    fun restoreDeletedMessage(smsId: Long) {
        viewModelScope.launch {
            val existing = messageMetaDao.getBySmsId(smsId) ?: return@launch
            messageMetaDao.upsert(
                existing.copy(
                    isDeleted = false,
                    deletedAt = 0L,
                    updatedAt = System.currentTimeMillis()
                )
            )
            refreshTrigger.tryEmit(Unit)
            _snackbarEvents.emit("Message restored to inbox")
        }
    }

    fun permanentlyDeleteMessage(smsId: Long) {
        viewModelScope.launch {
            smsRepository.deleteMessagePermanently(smsId)
            messageMetaDao.deleteBySmsId(smsId)
            refreshTrigger.tryEmit(Unit)
            _snackbarEvents.emit("Message permanently deleted")
        }
    }

    fun emptyDeletedMessages() {
        viewModelScope.launch {
            val deleted = _collections.value.deletedMessages
            deleted.forEach { item ->
                smsRepository.deleteMessagePermanently(item.smsId)
                messageMetaDao.deleteBySmsId(item.smsId)
            }
            refreshTrigger.tryEmit(Unit)
            _snackbarEvents.emit("Emptied Deleted messages")
        }
    }

    fun resolveDisplayNameForAddress(address: String): String {
        return smsRepository.resolveContactInfo(address).first
    }

    fun loadContacts(query: String = "") {
        viewModelScope.launch {
            _contacts.value = smsRepository.loadDeviceContacts(query)
        }
    }

    fun resolveThreadIdForAddress(address: String): Long {
        return smsRepository.getOrCreateThreadId(address)
    }
}
