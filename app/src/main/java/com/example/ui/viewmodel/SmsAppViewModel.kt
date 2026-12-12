package com.example.ui.viewmodel

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.example.data.BackupRestoreManager
import com.example.data.ConversationPagingSource
import com.example.data.DefaultSmsRoleHelper
import com.example.data.SmsRepository
import com.example.data.UserPreferencesRepository
import com.example.data.ValidatedBackupPreview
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
import com.example.model.SearchCategoryFilter
import com.example.model.SmsCategory
import com.example.model.SmsMessageItem
import com.example.model.ThemeMode
import com.example.model.ThemePalette
import com.example.model.UserPreferences
import com.example.sms.notification.SmsNotificationHelper
import com.example.sms.worker.OtpCleanupScheduler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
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
    val searchCategoryFilter: SearchCategoryFilter = SearchCategoryFilter.ALL,
    val allThreads: List<ConversationThread> = emptyList(),
    val otpItems: List<OtpListItem> = emptyList(),
    val expiredOtpCount: Int = 0,
    val isSweepingOtps: Boolean = false,
    val preferences: UserPreferences = UserPreferences(),
    val bannerDismissed: Boolean = false,
    val activeReminderCount: Int = 0,
    val reminders: List<ReminderEntity> = emptyList(),
    val isScanningReminders: Boolean = false
) {
    val isSearchActive: Boolean
        get() = searchQuery.isNotBlank() || searchCategoryFilter != SearchCategoryFilter.ALL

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
            return if (!isSearchActive) {
                val targetCategory = when (selectedTab) {
                    InboxTab.PERSONAL -> SmsCategory.PERSONAL
                    InboxTab.TRANSACTIONS -> SmsCategory.TRANSACTIONS
                    InboxTab.PROMOTIONS -> SmsCategory.PROMOTIONS
                    InboxTab.REMINDERS -> return emptyList()
                }
                allThreads.filter { it.category == targetCategory }
            } else {
                val filterCategory = searchCategoryFilter.category
                allThreads.filter { thread ->
                    val categoryMatches = when (filterCategory) {
                        null -> true
                        SmsCategory.OTPS -> thread.category == SmsCategory.OTPS || thread.hasOtp
                        else -> thread.category == filterCategory
                    }
                    if (!categoryMatches) return@filter false
                    if (q.isEmpty()) return@filter true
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
    val mutedSenders: List<SenderMetaEntity> = emptyList(),
    val deletedMessages: List<MessageMetaEntity> = emptyList()
)

data class BackupUiState(
    val isWorking: Boolean = false,
    val progress: Float = 0f,
    val statusMessage: String = "",
    val pendingRestorePreview: ValidatedBackupPreview? = null,
    val validationError: String? = null,
    val lastOperationMessage: String? = null
)

data class PendingManualReminderDraft(
    val message: SmsMessageItem,
    val displayName: String,
    val suggestedTitle: String
)

private data class CombinedLocalData(
    val prefs: UserPreferences,
    val otpRecords: List<OtpRecordEntity>,
    val senderMeta: Map<String, SenderMetaEntity>,
    val messageMeta: Map<Long, MessageMetaEntity>,
    val reminders: List<ReminderEntity>
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SmsAppViewModel(application: Application) : AndroidViewModel(application) {

    private val smsRepository = SmsRepository(application)
    private val prefsRepository = UserPreferencesRepository(application)
    private val database = SmsManagerDatabase.getInstance(application)
    private val otpRecordDao = database.otpRecordDao()
    private val senderMetaDao = database.senderMetaDao()
    private val messageMetaDao = database.messageMetaDao()
    private val reminderDao = database.reminderDao()
    private val backupRestoreManager = BackupRestoreManager(
        context = application,
        database = database,
        prefsRepository = prefsRepository,
        smsRepository = smsRepository
    )

    private val _uiState = MutableStateFlow(SmsUiState())
    val uiState: StateFlow<SmsUiState> = _uiState.asStateFlow()

    val pagedVisibleThreads: Flow<PagingData<ConversationThread>> = _uiState
        .map { it.visibleThreads }
        .distinctUntilChanged()
        .flatMapLatest { threads ->
            Pager(
                config = PagingConfig(
                    pageSize = ConversationPagingSource.DEFAULT_PAGE_SIZE,
                    prefetchDistance = ConversationPagingSource.DEFAULT_PREFETCH_DISTANCE,
                    initialLoadSize = ConversationPagingSource.DEFAULT_INITIAL_LOAD_SIZE,
                    enablePlaceholders = false
                ),
                pagingSourceFactory = { ConversationPagingSource(threads) }
            ).flow
        }
        .cachedIn(viewModelScope)

    private val _activeChat = MutableStateFlow(ActiveChatState())
    val activeChat: StateFlow<ActiveChatState> = _activeChat.asStateFlow()

    private val _collections = MutableStateFlow(CollectionsState())
    val collections: StateFlow<CollectionsState> = _collections.asStateFlow()

    private val _backupState = MutableStateFlow(BackupUiState())
    val backupState: StateFlow<BackupUiState> = _backupState.asStateFlow()

    private val _pendingManualReminder = MutableStateFlow<PendingManualReminderDraft?>(null)
    val pendingManualReminder: StateFlow<PendingManualReminderDraft?> = _pendingManualReminder.asStateFlow()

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

    @Volatile
    private var initialReminderScanStarted: Boolean = false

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
                            activeReminderCount = data.reminders.count { r -> !r.isCompleted },
                            reminders = data.reminders
                        )
                    }
                    reloadInboxAndActiveChat(data)
                    if (_uiState.value.hasReadSmsPermission && !initialReminderScanStarted) {
                        initialReminderScanStarted = true
                        scanExistingSmsForReminders(showFeedback = false)
                    }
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

        val hasArchivedSenders = data.senderMeta.values.any { it.isArchived && !it.isBlocked }
        val archivedThreads = if (hasArchivedSenders) {
            smsRepository.loadConversations(
                manualOverrides = data.prefs.senderCategoryOverrides,
                senderMetaByNormalized = data.senderMeta,
                messageMetaBySmsId = data.messageMeta,
                otpSmsIds = otpSmsIds,
                reminderSmsIds = reminderSmsIds,
                reminderThreadIds = reminderThreadIds,
                includeHidden = true
            ).filter { it.isArchived && !it.isBlocked }
        } else {
            emptyList()
        }
        val blockedSenders = data.senderMeta.values
            .filter { it.isBlocked }
            .sortedByDescending { it.updatedAt }
        val mutedSenders = data.senderMeta.values
            .filter { it.isMuted && !it.isBlocked }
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
            mutedSenders = mutedSenders,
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
        _uiState.update { state ->
            state.copy(searchQuery = query)
        }
    }

    fun updateSearchCategoryFilter(filter: SearchCategoryFilter) {
        _uiState.update { it.copy(searchCategoryFilter = filter) }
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

    fun togglePinSenderByAddress(address: String, displayName: String) {
        val normalized = SmsClassifierEngine.normalizeAddress(address)
        if (normalized.isBlank()) return
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            val existing = senderMetaDao.getByNormalizedAddress(normalized)
            val shouldPin = existing?.isPinned != true
            senderMetaDao.upsert(
                (existing ?: SenderMetaEntity(
                    normalizedAddress = normalized,
                    address = address,
                    displayName = displayName.ifBlank { address }
                )).copy(
                    address = address,
                    displayName = displayName.ifBlank { address },
                    isPinned = shouldPin,
                    pinnedAt = if (shouldPin) now else 0L,
                    updatedAt = now
                )
            )
            _snackbarEvents.emit(
                if (shouldPin) "Pinned ${displayName.ifBlank { address }} to top"
                else "Unpinned ${displayName.ifBlank { address }}"
            )
        }
    }

    fun toggleMuteSenderByAddress(address: String, displayName: String, threadId: Long = -1L) {
        val normalized = SmsClassifierEngine.normalizeAddress(address)
        if (normalized.isBlank()) return
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            val existing = senderMetaDao.getByNormalizedAddress(normalized)
            val shouldMute = existing?.isMuted != true
            senderMetaDao.upsert(
                (existing ?: SenderMetaEntity(
                    normalizedAddress = normalized,
                    address = address,
                    displayName = displayName.ifBlank { address }
                )).copy(
                    address = address,
                    displayName = displayName.ifBlank { address },
                    isMuted = shouldMute,
                    updatedAt = now
                )
            )
            if (shouldMute) {
                SmsNotificationHelper.cancelThreadNotification(getApplication(), threadId, address)
            }
            _snackbarEvents.emit(
                if (shouldMute) "Muted ${displayName.ifBlank { address }} — messages will arrive silently"
                else "Unmuted ${displayName.ifBlank { address }}"
            )
        }
    }

    fun unmuteSender(normalizedAddress: String) {
        viewModelScope.launch {
            val existing = senderMetaDao.getByNormalizedAddress(normalizedAddress) ?: return@launch
            senderMetaDao.upsert(existing.copy(isMuted = false, updatedAt = System.currentTimeMillis()))
            _snackbarEvents.emit("Unmuted ${existing.displayName}")
        }
    }

    fun blockSenderByAddress(address: String, displayName: String, threadId: Long = -1L, onBlocked: () -> Unit = {}) {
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
                    pinnedAt = 0L,
                    updatedAt = now
                )
            )
            SmsNotificationHelper.cancelThreadNotification(getApplication(), threadId, address)
            _snackbarEvents.emit("Blocked ${displayName.ifBlank { address }}. Future messages will arrive silently.")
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
        val senderLabel = displayName.ifBlank { message.address }
        val parsed = com.example.domain.ReminderParser.parse(
            address = message.address,
            displayName = senderLabel,
            body = message.body,
            referenceTimestamp = message.timestamp.takeIf { it > 0L } ?: now
        )
        if (parsed == null) {
            _pendingManualReminder.value = PendingManualReminderDraft(
                message = message,
                displayName = senderLabel,
                suggestedTitle = "Reminder · $senderLabel"
            )
            return
        }

        viewModelScope.launch {
            val (reminderId, wasInsertedNew) = reminderDao.upsertDeduplicated(
                ReminderEntity(
                    smsId = message.id,
                    threadId = message.threadId,
                    address = message.address,
                    displayName = senderLabel,
                    type = parsed.type.code,
                    title = parsed.title,
                    subtitle = parsed.subtitle,
                    amountDisplay = parsed.amountDisplay ?: message.transactionInfo?.amountDisplay,
                    minDueDisplay = parsed.minDueDisplay,
                    pnr = parsed.pnr,
                    fromLocation = parsed.fromLocation,
                    toLocation = parsed.toLocation,
                    journeyTimeDisplay = parsed.journeyTimeDisplay,
                    dueTimestamp = parsed.dueTimestamp,
                    isCompleted = false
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
            val savedReminder = reminderDao.getById(reminderId)
            if (savedReminder != null && !savedReminder.isCompleted) {
                com.example.sms.worker.ReminderNotificationScheduler.scheduleForReminder(
                    context = getApplication(),
                    reminder = savedReminder
                )
            }
            _snackbarEvents.emit(
                if (wasInsertedNew) "Reminder saved: ${parsed.title}"
                else "Updated existing reminder: ${parsed.title}"
            )
        }
    }

    fun dismissManualReminderDialog() {
        _pendingManualReminder.value = null
    }

    fun saveManualReminder(
        draft: PendingManualReminderDraft,
        customTitle: String,
        dueTimestamp: Long
    ) {
        _pendingManualReminder.value = null
        val now = System.currentTimeMillis()
        val message = draft.message
        val senderLabel = draft.displayName.ifBlank { message.address }
        val finalTitle = customTitle.trim().ifBlank { draft.suggestedTitle }
        val amount = message.transactionInfo?.amountDisplay
            ?: com.example.domain.ReminderParser.extractFirstAmount(message.body)

        viewModelScope.launch {
            val (reminderId, wasInsertedNew) = reminderDao.upsertDeduplicated(
                ReminderEntity(
                    smsId = message.id,
                    threadId = message.threadId,
                    address = message.address,
                    displayName = senderLabel,
                    type = com.example.domain.ReminderType.MANUAL.code,
                    title = finalTitle,
                    subtitle = message.body.replace('\n', ' ').trim().take(120),
                    amountDisplay = amount,
                    dueTimestamp = dueTimestamp,
                    isCompleted = false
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
            val savedReminder = reminderDao.getById(reminderId)
            if (savedReminder != null && !savedReminder.isCompleted) {
                com.example.sms.worker.ReminderNotificationScheduler.scheduleForReminder(
                    context = getApplication(),
                    reminder = savedReminder
                )
            }
            _snackbarEvents.emit(
                if (wasInsertedNew) "Reminder saved: $finalTitle"
                else "Updated existing reminder: $finalTitle"
            )
        }
    }

    fun scanExistingSmsForReminders(showFeedback: Boolean = true) {
        if (!_uiState.value.hasReadSmsPermission) return
        viewModelScope.launch {
            _uiState.update { it.copy(isScanningReminders = true) }

            // Process chronologically (oldest -> newest) so newer SMS updates (e.g., chart prepared,
            // revised bill amount or updated due date) supersede older messages on deduplication.
            val candidates = smsRepository.loadRecentIncomingSmsForReminders(limit = 400).asReversed()
            var addedCount = 0
            val now = System.currentTimeMillis()
            val maxLookbackMs = TimeUnit.DAYS.toMillis(90L)

            for (sms in candidates) {
                if (latestSenderMeta[sms.normalizedAddress]?.isBlocked == true) continue
                if (latestMessageMeta[sms.smsId]?.isDeleted == true) continue

                val parsed = com.example.domain.ReminderParser.parse(
                    address = sms.address,
                    displayName = sms.displayName,
                    body = sms.body,
                    referenceTimestamp = sms.timestamp
                ) ?: continue

                // Skip ancient expired reminders older than 90 days during initial scan
                if (parsed.dueTimestamp < now - maxLookbackMs) continue

                val (reminderId, wasInsertedNew) = reminderDao.upsertDeduplicated(
                    ReminderEntity(
                        smsId = sms.smsId,
                        threadId = sms.threadId,
                        address = sms.address,
                        displayName = sms.displayName,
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
                val existingMeta = messageMetaDao.getBySmsId(sms.smsId)
                messageMetaDao.upsert(
                    (existingMeta ?: MessageMetaEntity(
                        smsId = sms.smsId,
                        threadId = sms.threadId,
                        address = sms.address,
                        displayName = sms.displayName,
                        body = sms.body,
                        timestamp = sms.timestamp,
                        isIncoming = true
                    )).copy(
                        displayName = sms.displayName,
                        hasReminder = true,
                        updatedAt = now
                    )
                )
                val savedReminder = reminderDao.getById(reminderId)
                if (savedReminder != null && !savedReminder.isCompleted) {
                    com.example.sms.worker.ReminderNotificationScheduler.scheduleForReminder(
                        context = getApplication(),
                        reminder = savedReminder
                    )
                }
                if (wasInsertedNew) {
                    addedCount++
                }
            }

            _uiState.update { it.copy(isScanningReminders = false) }
            if (showFeedback) {
                _snackbarEvents.emit(
                    when (addedCount) {
                        0 -> "All recent SMS are up to date — no new reminders found."
                        1 -> "Extracted 1 new reminder from SMS."
                        else -> "Extracted $addedCount new reminders from SMS."
                    }
                )
            }
        }
    }

    fun markReminderCompleted(reminder: ReminderEntity, completed: Boolean) {
        viewModelScope.launch {
            reminderDao.setCompleted(reminder.id, completed)
            if (completed) {
                SmsNotificationHelper.cancelReminderNotification(getApplication(), reminder.id)
                com.example.sms.worker.ReminderNotificationScheduler.cancelForReminder(
                    context = getApplication(),
                    reminderId = reminder.id
                )
                val isBill = com.example.domain.ReminderType.fromCode(reminder.type).isBill
                _snackbarEvents.emit(if (isBill) "Marked as paid" else "Marked as done")
            } else {
                com.example.sms.worker.ReminderNotificationScheduler.scheduleForReminder(
                    context = getApplication(),
                    reminder = reminder.copy(isCompleted = false)
                )
                _snackbarEvents.emit("Moved reminder back to active")
            }
        }
    }

    fun snoozeReminder(reminder: ReminderEntity, hours: Long = 3L) {
        viewModelScope.launch {
            val delayMs = TimeUnit.HOURS.toMillis(hours)
            val snoozedUntil = System.currentTimeMillis() + delayMs
            reminderDao.setSnoozedUntil(reminder.id, snoozedUntil)
            SmsNotificationHelper.cancelReminderNotification(getApplication(), reminder.id)
            com.example.sms.worker.ReminderNotificationScheduler.scheduleCheckAfterDelay(
                context = getApplication(),
                uniqueKey = reminder.id.toString(),
                delayMillis = delayMs
            )
            _snackbarEvents.emit("Snoozed for $hours hours")
        }
    }

    fun deleteReminder(reminder: ReminderEntity) {
        viewModelScope.launch {
            reminderDao.deleteById(reminder.id)
            SmsNotificationHelper.cancelReminderNotification(getApplication(), reminder.id)
            com.example.sms.worker.ReminderNotificationScheduler.cancelForReminder(
                context = getApplication(),
                reminderId = reminder.id
            )
            if (reminder.smsId > 0L) {
                val existingMeta = messageMetaDao.getBySmsId(reminder.smsId)
                if (existingMeta != null) {
                    messageMetaDao.upsert(
                        existingMeta.copy(
                            hasReminder = false,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
            }
            _snackbarEvents.emit("Reminder deleted")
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
        if (normalizedAddress.isBlank()) return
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

    fun moveSendersToCategory(threads: List<ConversationThread>, category: SmsCategory?) {
        val addresses = threads.map { it.normalizedAddress }.filter { it.isNotBlank() }.distinct()
        if (addresses.isEmpty()) return
        viewModelScope.launch {
            prefsRepository.setSenderCategoryOverrides(addresses, category)
            val count = addresses.size
            val msg = if (category == null) {
                if (count == 1) "Reset sender to automatic sorting"
                else "Reset $count senders to automatic sorting"
            } else {
                if (count == 1) "Moved sender to ${category.label}"
                else "Moved $count senders to ${category.label}"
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

    // --- On-Device Backup & Restore (Storage Access Framework) ---

    fun exportBackupToUri(uri: Uri, includeSmsMessages: Boolean) {
        if (_backupState.value.isWorking) return
        viewModelScope.launch {
            _backupState.update {
                it.copy(
                    isWorking = true,
                    progress = 0.05f,
                    statusMessage = "Preparing backup...",
                    validationError = null,
                    lastOperationMessage = null
                )
            }
            val result = backupRestoreManager.exportToUri(
                uri = uri,
                includeSmsMessages = includeSmsMessages
            ) { progress, message ->
                _backupState.update {
                    it.copy(progress = progress, statusMessage = message)
                }
            }
            result.fold(
                onSuccess = { summary ->
                    _backupState.update {
                        it.copy(
                            isWorking = false,
                            progress = 1f,
                            statusMessage = "",
                            lastOperationMessage = summary,
                            validationError = null
                        )
                    }
                    _snackbarEvents.emit(summary)
                },
                onFailure = { error ->
                    val errMsg = error.localizedMessage ?: "Backup export failed."
                    _backupState.update {
                        it.copy(
                            isWorking = false,
                            progress = 0f,
                            statusMessage = "",
                            validationError = errMsg
                        )
                    }
                    _snackbarEvents.emit(errMsg)
                }
            )
        }
    }

    fun inspectBackupFileForRestore(uri: Uri) {
        if (_backupState.value.isWorking) return
        viewModelScope.launch {
            _backupState.update {
                it.copy(
                    isWorking = true,
                    progress = 0.35f,
                    statusMessage = "Validating backup file...",
                    validationError = null,
                    lastOperationMessage = null,
                    pendingRestorePreview = null
                )
            }
            val result = backupRestoreManager.validateFromUri(uri)
            result.fold(
                onSuccess = { preview ->
                    _backupState.update {
                        it.copy(
                            isWorking = false,
                            progress = 0f,
                            statusMessage = "",
                            pendingRestorePreview = preview,
                            validationError = null
                        )
                    }
                },
                onFailure = { error ->
                    val errMsg = error.localizedMessage ?: "Selected file is not a valid backup."
                    _backupState.update {
                        it.copy(
                            isWorking = false,
                            progress = 0f,
                            statusMessage = "",
                            pendingRestorePreview = null,
                            validationError = errMsg
                        )
                    }
                    _snackbarEvents.emit(errMsg)
                }
            )
        }
    }

    fun dismissRestorePreview() {
        _backupState.update { it.copy(pendingRestorePreview = null) }
    }

    fun clearBackupStatusBanner() {
        _backupState.update { it.copy(validationError = null, lastOperationMessage = null) }
    }

    fun confirmRestoreFromPreview(restoreSmsMessages: Boolean) {
        val preview = _backupState.value.pendingRestorePreview ?: return
        if (_backupState.value.isWorking) return
        viewModelScope.launch {
            _backupState.update {
                it.copy(
                    isWorking = true,
                    progress = 0.08f,
                    statusMessage = "Starting restore...",
                    pendingRestorePreview = null,
                    validationError = null,
                    lastOperationMessage = null
                )
            }
            val result = backupRestoreManager.restoreFromPayload(
                payload = preview.payload,
                restoreSmsMessages = restoreSmsMessages
            ) { progress, message ->
                _backupState.update {
                    it.copy(progress = progress, statusMessage = message)
                }
            }
            result.fold(
                onSuccess = { message ->
                    refreshTrigger.tryEmit(Unit)
                    _backupState.update {
                        it.copy(
                            isWorking = false,
                            progress = 1f,
                            statusMessage = "",
                            lastOperationMessage = message,
                            validationError = null
                        )
                    }
                    _snackbarEvents.emit(message)
                },
                onFailure = { error ->
                    val errMsg = error.localizedMessage ?: "Restore failed."
                    _backupState.update {
                        it.copy(
                            isWorking = false,
                            progress = 0f,
                            statusMessage = "",
                            validationError = errMsg
                        )
                    }
                    _snackbarEvents.emit(errMsg)
                }
            )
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
