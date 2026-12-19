package com.example.ui.viewmodel

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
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
import com.example.data.local.toCacheEntity
import com.example.domain.SmsClassifierEngine
import com.example.domain.diffConversationsByThreadId
import com.example.domain.mergeSingleThreadUpdate
import com.example.domain.sortConversationThreads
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
import com.example.sms.worker.ReminderNotificationScheduleCalculator
import com.example.sms.worker.ReminderNotificationScheduler
import kotlinx.coroutines.Dispatchers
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
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

data class SmsUiState(
    val isLoading: Boolean = true,
    val isDefaultSmsApp: Boolean = false,
    val hasReadSmsPermission: Boolean = false,
    val hasSendSmsPermission: Boolean = false,
    val hasContactsPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val selectedTab: InboxTab = InboxTab.PERSONAL,
    val searchQuery: String = "",
    val unreadOnlyFilter: Boolean = false,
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
        get() = searchQuery.isNotBlank()

    val unreadCountByTab: Map<InboxTab, Int>
        get() = mapOf(
            InboxTab.PERSONAL to allThreads.filter { it.category == SmsCategory.PERSONAL }.sumOf { it.unreadCount },
            InboxTab.TRANSACTIONS to allThreads.filter { it.category == SmsCategory.TRANSACTIONS }.sumOf { it.unreadCount },
            InboxTab.PROMOTIONS to allThreads.filter { it.category == SmsCategory.PROMOTIONS }.sumOf { it.unreadCount },
            InboxTab.REMINDERS to activeReminderCount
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
                allThreads.filter { thread ->
                    thread.category == targetCategory && (!unreadOnlyFilter || thread.unreadCount > 0)
                }
            } else {
                val qNormalizedAmount = q.replace(",", "")
                allThreads.filter { thread ->
                    (!unreadOnlyFilter || thread.unreadCount > 0) && (
                        thread.displayName.contains(q, ignoreCase = true) ||
                            thread.address.contains(q, ignoreCase = true) ||
                            thread.latestSnippet.contains(q, ignoreCase = true) ||
                            thread.latestBody.contains(q, ignoreCase = true) ||
                            (thread.latestOtp?.contains(q, ignoreCase = true) == true) ||
                            (thread.latestTransaction?.bankName?.contains(q, ignoreCase = true) == true) ||
                            (thread.latestTransaction?.amountDisplay?.contains(q, ignoreCase = true) == true) ||
                            (thread.latestTransaction?.amountDisplay?.replace(",", "")?.contains(qNormalizedAmount, ignoreCase = true) == true)
                        )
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
    val messageMeta: Map<Long, MessageMetaEntity>
)

private data class OptimisticReminderPatch(
    val seq: Long,
    val isCompleted: Boolean? = null,
    val isIgnored: Boolean? = null,
    val snoozedUntil: Long? = null,
    val resetLastNotifiedAt: Boolean = false
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SmsAppViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {

    private val smsRepository = SmsRepository(application)
    private val prefsRepository = UserPreferencesRepository(application)
    private val database = SmsManagerDatabase.getInstance(application)
    private val otpRecordDao = database.otpRecordDao()
    private val senderMetaDao = database.senderMetaDao()
    private val messageMetaDao = database.messageMetaDao()
    private val reminderDao = database.reminderDao()
    private val conversationCacheDao = database.conversationCacheDao()
    private val backupRestoreManager = BackupRestoreManager(
        context = application,
        database = database,
        prefsRepository = prefsRepository,
        smsRepository = smsRepository
    )

    private val _uiState = MutableStateFlow(
        SmsUiState(
            selectedTab = restoreSelectedTab(savedStateHandle.get<String>(KEY_SELECTED_TAB))
        )
    )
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
    private var latestReminderThreadIds: Set<Long> = emptySet()

    @Volatile
    private var remindersInitialized: Boolean = false

    @Volatile
    private var hasLoadedInboxOnce: Boolean = false

    @Volatile
    private var initialReminderScanStarted: Boolean = false

    @Volatile
    private var latestCombinedData: CombinedLocalData? = null

    @Volatile
    private var lastKnownIsDefaultSmsApp: Boolean? = null

    @Volatile
    private var lastKnownHasReadSmsPermission: Boolean? = null

    private val viewModelCreatedAtMs: Long = SystemClock.elapsedRealtime()

    @Volatile
    private var cacheRenderedLogged: Boolean = false

    @Volatile
    private var firstProviderRefreshLogged: Boolean = false

    private val sessionReadOverrides = ConcurrentHashMap<Long, Long>()
    private val optimisticPatchSeq = AtomicLong(0L)
    private val pendingReminderPatches = ConcurrentHashMap<Long, OptimisticReminderPatch>()

    private fun applyPendingReminderPatches(reminders: List<ReminderEntity>): List<ReminderEntity> {
        if (pendingReminderPatches.isEmpty()) return reminders
        return reminders.map { item ->
            val patch = pendingReminderPatches[item.id] ?: return@map item
            item.copy(
                isCompleted = patch.isCompleted ?: item.isCompleted,
                isIgnored = patch.isIgnored ?: item.isIgnored,
                snoozedUntil = patch.snoozedUntil ?: item.snoozedUntil,
                lastNotifiedAt = if (patch.resetLastNotifiedAt) 0L else item.lastNotifiedAt
            )
        }
    }

    private fun effectiveReadState(prefs: UserPreferences): Pair<Map<Long, Long>, Set<Long>> {
        val readMap = prefs.localReadTimestamps.toMutableMap()
        val unreadSet = prefs.localUnreadThreadIds.toMutableSet()
        sessionReadOverrides.forEach { (threadId, value) ->
            if (value == LOCAL_UNREAD_SENTINEL) {
                readMap.remove(threadId)
                unreadSet.add(threadId)
            } else {
                unreadSet.remove(threadId)
                val prev = readMap[threadId] ?: 0L
                readMap[threadId] = maxOf(prev, value)
            }
        }
        return readMap to unreadSet
    }

    private fun applyOptimisticReadState(threadIds: Set<Long>, read: Boolean) {
        if (threadIds.isEmpty()) return
        _uiState.update { state ->
            var changed = false
            val updated = state.allThreads.map { thread ->
                if (thread.threadId in threadIds) {
                    val targetUnread = if (read) 0 else maxOf(thread.unreadCount, 1)
                    if (thread.unreadCount != targetUnread) {
                        changed = true
                        thread.copy(unreadCount = targetUnread)
                    } else {
                        thread
                    }
                } else {
                    thread
                }
            }
            if (changed) state.copy(allThreads = updated) else state
        }
    }

    init {
        val initialIsDefault = DefaultSmsRoleHelper.isDefaultSmsApp(application)
        val initialHasRead = DefaultSmsRoleHelper.hasReadSmsPermission(application)
        lastKnownIsDefaultSmsApp = initialIsDefault
        lastKnownHasReadSmsPermission = initialHasRead

        refreshPermissionsAndRole()
        refreshTrigger.tryEmit(Unit)

        // Render immediately from Room summary cache on startup without waiting on Telephony.Sms
        if (initialHasRead) {
            viewModelScope.launch(Dispatchers.IO) {
                val cached = sortConversationThreads(
                    conversationCacheDao.getAllSync().map { it.toConversationThread() }
                )
                if (cached.isNotEmpty() && !hasLoadedInboxOnce) {
                    _uiState.update { state ->
                        if (state.hasReadSmsPermission && !hasLoadedInboxOnce && state.allThreads.isEmpty()) {
                            if (!cacheRenderedLogged) {
                                cacheRenderedLogged = true
                                val elapsedMs = SystemClock.elapsedRealtime() - viewModelCreatedAtMs
                                Log.i(STARTUP_LOG_TAG, "Cache render: ${cached.size} threads in ${elapsedMs}ms")
                            }
                            state.copy(isLoading = false, allThreads = cached)
                        } else {
                            state
                        }
                    }
                }
            }
        } else {
            viewModelScope.launch(Dispatchers.IO) {
                conversationCacheDao.clearAll()
            }
        }

        viewModelScope.launch {
            smsRepository.observeSmsDatabaseUriChanges()
                .debounce(180L)
                .collectLatest { uri ->
                    val currentData = latestCombinedData
                    if (uri != null && hasLoadedInboxOnce && currentData != null && _uiState.value.hasReadSmsPermission) {
                        val handled = tryIncrementalThreadRefresh(uri, currentData)
                        if (!handled) {
                            refreshTrigger.tryEmit(Unit)
                        }
                    } else {
                        refreshTrigger.tryEmit(Unit)
                    }
                }
        }

        // Observe reminders independently so completing, ignoring, or snoozing a reminder
        // never triggers a full Telephony.Sms conversation list reload.
        viewModelScope.launch {
            reminderDao.observeAll().collectLatest { dbReminders ->
                val effectiveReminders = applyPendingReminderPatches(dbReminders)
                val newSmsIds = dbReminders.asSequence()
                    .filter { !it.isIgnored && it.smsId > 0L }
                    .mapTo(HashSet()) { it.smsId }
                val newThreadIds = dbReminders.asSequence()
                    .filter { !it.isIgnored && it.threadId > 0L }
                    .mapTo(HashSet()) { it.threadId }
                val linksChanged = remindersInitialized &&
                    (newSmsIds != latestReminderSmsIds || newThreadIds != latestReminderThreadIds)
                latestReminderSmsIds = newSmsIds
                latestReminderThreadIds = newThreadIds
                remindersInitialized = true
                _uiState.update { state ->
                    state.copy(
                        reminders = effectiveReminders,
                        activeReminderCount = countActiveReminders(effectiveReminders)
                    )
                }
                if (linksChanged && hasLoadedInboxOnce) {
                    refreshTrigger.tryEmit(Unit)
                }
            }
        }

        val roomAndPrefsFlow = combine(
            prefsRepository.preferencesFlow,
            otpRecordDao.observeAll(),
            senderMetaDao.observeAll(),
            messageMetaDao.observeAll()
        ) { prefs, otps, senders, messages ->
            CombinedLocalData(
                prefs = prefs,
                otpRecords = otps,
                senderMeta = senders.associateBy { it.normalizedAddress },
                messageMeta = messages.associateBy { it.smsId }
            )
        }

        viewModelScope.launch {
            combine(roomAndPrefsFlow, refreshTrigger) { data, _ -> data }
                .collectLatest { data ->
                    latestCombinedData = data
                    latestSenderMeta = data.senderMeta
                    latestMessageMeta = data.messageMeta
                    latestOtpSmsIds = data.otpRecords.mapTo(HashSet()) { it.smsId }
                    _uiState.update { it.copy(preferences = data.prefs) }
                    reloadInboxAndActiveChat(data)
                    if (_uiState.value.hasReadSmsPermission && !initialReminderScanStarted) {
                        initialReminderScanStarted = true
                        scanExistingSmsForReminders(showFeedback = false, restoreIgnored = false)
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

        val roleChanged = lastKnownIsDefaultSmsApp != null && lastKnownIsDefaultSmsApp != isDefault
        val readPermChanged = lastKnownHasReadSmsPermission != null && lastKnownHasReadSmsPermission != hasRead
        lastKnownIsDefaultSmsApp = isDefault
        lastKnownHasReadSmsPermission = hasRead

        if (roleChanged || readPermChanged || !hasRead) {
            viewModelScope.launch(Dispatchers.IO) {
                conversationCacheDao.clearAll()
            }
        }

        if (hasContacts) {
            smsRepository.clearContactCache()
        }

        _uiState.update {
            it.copy(
                isDefaultSmsApp = isDefault,
                hasReadSmsPermission = hasRead,
                hasSendSmsPermission = hasSend,
                hasContactsPermission = hasContacts,
                hasNotificationPermission = hasNotif,
                allThreads = if (!hasRead) emptyList() else it.allThreads
            )
        }
        refreshTrigger.tryEmit(Unit)
    }

    private suspend fun tryIncrementalThreadRefresh(
        uri: Uri,
        data: CombinedLocalData
    ): Boolean {
        val threadId = smsRepository.resolveThreadIdForUri(uri) ?: return false
        val otpSmsIds = latestOtpSmsIds
        val reminderSmsIds = latestReminderSmsIds
        val reminderThreadIds = latestReminderThreadIds
        val (effectiveLocalRead, effectiveLocalUnread) = effectiveReadState(data.prefs)

        val updatedThread = smsRepository.loadSingleConversation(
            threadId = threadId,
            manualOverrides = data.prefs.senderCategoryOverrides,
            senderMetaByNormalized = data.senderMeta,
            messageMetaBySmsId = data.messageMeta,
            otpSmsIds = otpSmsIds,
            reminderSmsIds = reminderSmsIds,
            reminderThreadIds = reminderThreadIds,
            localReadTimestamps = effectiveLocalRead,
            localUnreadThreadIds = effectiveLocalUnread
        )

        val diff = withContext(Dispatchers.IO) {
            val result = mergeSingleThreadUpdate(_uiState.value.allThreads, threadId, updatedThread)
            if (result.deletedThreadIds.isNotEmpty()) {
                conversationCacheDao.deleteByThreadIds(result.deletedThreadIds)
            }
            if (result.upserts.isNotEmpty()) {
                conversationCacheDao.upsertAll(result.upserts.map { it.toCacheEntity() })
            }
            result
        }

        if (diff.hasChanges) {
            _uiState.update { it.copy(allThreads = diff.mergedThreads) }
        }

        if (updatedThread?.hasOtp == true) {
            val liveOtps = smsRepository.loadOtpMessages(data.prefs.senderCategoryOverrides)
                .filterNot { otp -> data.messageMeta[otp.smsId]?.isDeleted == true }
            val mergedOtps = mergeOtpItems(liveOtps, data.otpRecords)
            val expiredCount = smsRepository.countExpiredOtps(
                data.prefs.senderCategoryOverrides,
                olderThanHours = 24L
            )
            _uiState.update { it.copy(otpItems = mergedOtps, expiredOtpCount = expiredCount) }
        }

        val currentChat = _activeChat.value
        if (currentChat.threadId == threadId) {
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
        return true
    }

    private suspend fun reloadInboxAndActiveChat(data: CombinedLocalData) {
        if (!_uiState.value.hasReadSmsPermission) {
            withContext(Dispatchers.IO) {
                conversationCacheDao.clearAll()
            }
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
        if (!remindersInitialized) {
            val initialReminders = reminderDao.getAllSync()
            latestReminderSmsIds = initialReminders
                .asSequence()
                .filter { !it.isIgnored && it.smsId > 0L }
                .mapTo(HashSet()) { it.smsId }
            latestReminderThreadIds = initialReminders
                .asSequence()
                .filter { !it.isIgnored && it.threadId > 0L }
                .mapTo(HashSet()) { it.threadId }
            remindersInitialized = true
        }
        val reminderSmsIds = latestReminderSmsIds
        val reminderThreadIds = latestReminderThreadIds

        val (effectiveLocalRead, effectiveLocalUnread) = effectiveReadState(data.prefs)
        val threads = smsRepository.loadConversations(
            manualOverrides = data.prefs.senderCategoryOverrides,
            senderMetaByNormalized = data.senderMeta,
            messageMetaBySmsId = data.messageMeta,
            otpSmsIds = otpSmsIds,
            reminderSmsIds = reminderSmsIds,
            reminderThreadIds = reminderThreadIds,
            localReadTimestamps = effectiveLocalRead,
            localUnreadThreadIds = effectiveLocalUnread
        )
        hasLoadedInboxOnce = true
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
                localReadTimestamps = effectiveLocalRead,
                localUnreadThreadIds = effectiveLocalUnread,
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

        val diff = withContext(Dispatchers.IO) {
            val result = diffConversationsByThreadId(
                cached = _uiState.value.allThreads,
                fresh = threads
            )
            if (result.deletedThreadIds.isNotEmpty()) {
                conversationCacheDao.deleteByThreadIds(result.deletedThreadIds)
            }
            if (result.upserts.isNotEmpty()) {
                conversationCacheDao.upsertAll(result.upserts.map { it.toCacheEntity() })
            }
            result
        }

        if (!firstProviderRefreshLogged) {
            firstProviderRefreshLogged = true
            val elapsedMs = SystemClock.elapsedRealtime() - viewModelCreatedAtMs
            Log.i(
                STARTUP_LOG_TAG,
                "Provider refresh: ${threads.size} threads in ${elapsedMs}ms " +
                    "(cacheHit=$cacheRenderedLogged, upserts=${diff.upserts.size}, deleted=${diff.deletedThreadIds.size})"
            )
        }

        _uiState.update {
            it.copy(
                isLoading = false,
                allThreads = diff.mergedThreads,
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
        savedRecords
            .filter { com.example.domain.OtpDetectionPolicy.isOtpCandidate(it.body) }
            .forEach { record ->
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
        savedStateHandle[KEY_SELECTED_TAB] = tab.name
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { state ->
            state.copy(searchQuery = query)
        }
    }

    fun setUnreadOnlyFilter(unreadOnly: Boolean) {
        _uiState.update { it.copy(unreadOnlyFilter = unreadOnly) }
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

        val knownThreadTs = _uiState.value.allThreads
            .firstOrNull { it.threadId == resolvedThreadId }
            ?.timestamp
            ?.takeIf { it > 0L }
            ?: System.currentTimeMillis()

        // Immediately clear unread UI badges & cancel posted notification for this thread
        if (resolvedThreadId > 0L) {
            sessionReadOverrides[resolvedThreadId] = knownThreadTs
            applyOptimisticReadState(setOf(resolvedThreadId), read = true)
            SmsNotificationHelper.cancelThreadNotification(getApplication(), resolvedThreadId, address)
        } else if (address.isNotBlank()) {
            SmsNotificationHelper.cancelThreadNotification(getApplication(), -1L, address)
        }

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
            val loadedChat = _activeChat.value
            val effectiveThreadId = loadedChat.threadId.takeIf { it > 0L } ?: resolvedThreadId
            val effectiveAddress = loadedChat.address.ifBlank { address }
            val latestMessageTs = loadedChat.messages
                .maxOfOrNull { it.timestamp }
                ?.takeIf { it > 0L }
                ?: knownThreadTs

            if (effectiveThreadId > 0L) {
                sessionReadOverrides[effectiveThreadId] = latestMessageTs
                applyOptimisticReadState(setOf(effectiveThreadId), read = true)
                SmsNotificationHelper.cancelThreadNotification(getApplication(), effectiveThreadId, effectiveAddress)
                smsRepository.markThreadAsRead(effectiveThreadId)
                prefsRepository.markThreadsLocallyRead(mapOf(effectiveThreadId to latestMessageTs))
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
                        pinnedAt = 0L,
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
        val validIds = threadIds.filter { it > 0L }.toSet()
        if (validIds.isEmpty()) return
        val threadTimestamps = _uiState.value.allThreads
            .filter { it.threadId in validIds }
            .associate { it.threadId to (it.timestamp.takeIf { ts -> ts > 0L } ?: System.currentTimeMillis()) }
        val now = System.currentTimeMillis()
        val readMap = validIds.associateWith { id -> threadTimestamps[id] ?: now }

        if (read) {
            readMap.forEach { (id, ts) -> sessionReadOverrides[id] = ts }
            validIds.forEach { id -> SmsNotificationHelper.cancelThreadNotification(getApplication(), id) }
        } else {
            validIds.forEach { id -> sessionReadOverrides[id] = LOCAL_UNREAD_SENTINEL }
        }
        applyOptimisticReadState(validIds, read = read)

        viewModelScope.launch {
            smsRepository.setThreadsReadState(validIds, read)
            if (read) {
                prefsRepository.markThreadsLocallyRead(readMap)
            } else {
                prefsRepository.markThreadsLocallyUnread(validIds)
            }
            refreshTrigger.tryEmit(Unit)
            _snackbarEvents.emit(if (read) "Marked as read" else "Marked as unread")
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
                candidate = ReminderEntity(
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
                ),
                unignoreIfMatched = true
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
            if (savedReminder != null && !savedReminder.isCompleted && !savedReminder.isIgnored) {
                ReminderNotificationScheduler.scheduleForReminder(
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
                candidate = ReminderEntity(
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
                ),
                unignoreIfMatched = true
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
            if (savedReminder != null && !savedReminder.isCompleted && !savedReminder.isIgnored) {
                ReminderNotificationScheduler.scheduleForReminder(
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

    fun scanExistingSmsForReminders(
        showFeedback: Boolean = true,
        restoreIgnored: Boolean = showFeedback
    ) {
        if (!_uiState.value.hasReadSmsPermission) return
        if (restoreIgnored) {
            pendingReminderPatches.entries.removeIf { it.value.isIgnored == true }
            _uiState.update { state ->
                val unignored = applyUnignoreAllOptimistically(state.reminders)
                state.copy(
                    reminders = unignored,
                    activeReminderCount = countActiveReminders(unignored),
                    isScanningReminders = true
                )
            }
        } else {
            _uiState.update { it.copy(isScanningReminders = true) }
        }

        viewModelScope.launch(Dispatchers.IO) {
            var restoredIgnoredCount = 0
            if (restoreIgnored) {
                restoredIgnoredCount = reminderDao.clearAllIgnored()
                if (restoredIgnoredCount > 0) {
                    reminderDao.getAllSync()
                        .filter { !it.isCompleted && !it.isIgnored }
                        .forEach { reminder ->
                            ReminderNotificationScheduler.scheduleForReminder(
                                context = getApplication(),
                                reminder = reminder
                            )
                        }
                }
            }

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

                // Skip ancient expired reminders older than 90 days during scan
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
                val savedReminder = reminderDao.getById(reminderId)
                if (savedReminder != null && !savedReminder.isIgnored) {
                    val existingMeta = messageMetaDao.getBySmsId(sms.smsId)
                    if (existingMeta == null || !existingMeta.hasReminder || existingMeta.displayName != sms.displayName) {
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
                    }
                    if (!savedReminder.isCompleted) {
                        ReminderNotificationScheduler.scheduleForReminder(
                            context = getApplication(),
                            reminder = savedReminder
                        )
                    }
                }
                if (wasInsertedNew) {
                    addedCount++
                }
            }

            _uiState.update { it.copy(isScanningReminders = false) }
            if (showFeedback) {
                val msg = when {
                    restoredIgnoredCount > 0 && addedCount > 0 ->
                        "Restored $restoredIgnoredCount ignored and extracted $addedCount new reminder${if (addedCount == 1) "" else "s"}."
                    restoredIgnoredCount > 0 ->
                        "Restored $restoredIgnoredCount ignored reminder${if (restoredIgnoredCount == 1) "" else "s"}."
                    addedCount == 1 -> "Extracted 1 new reminder from SMS."
                    addedCount > 1 -> "Extracted $addedCount new reminders from SMS."
                    else -> "All recent SMS are up to date — no new reminders found."
                }
                _snackbarEvents.emit(msg)
            }
        }
    }

    fun markReminderCompleted(reminder: ReminderEntity, completed: Boolean) {
        val patch = OptimisticReminderPatch(
            seq = optimisticPatchSeq.incrementAndGet(),
            isCompleted = completed
        )
        pendingReminderPatches[reminder.id] = patch
        _uiState.update { state ->
            val updated = applyReminderCompletedOptimistically(state.reminders, reminder.id, completed)
            state.copy(
                reminders = updated,
                activeReminderCount = countActiveReminders(updated)
            )
        }
        val isBill = com.example.domain.ReminderType.fromCode(reminder.type).isBill
        _snackbarEvents.tryEmit(
            when {
                completed && isBill -> "Marked as paid"
                completed -> "Marked as done"
                else -> "Moved reminder back to active"
            }
        )

        viewModelScope.launch(Dispatchers.IO) {
            try {
                reminderDao.setCompleted(reminder.id, completed)
                if (completed) {
                    SmsNotificationHelper.cancelReminderNotification(getApplication(), reminder.id)
                    ReminderNotificationScheduler.cancelForReminder(
                        context = getApplication(),
                        reminderId = reminder.id
                    )
                } else if (!reminder.isIgnored) {
                    ReminderNotificationScheduler.scheduleForReminder(
                        context = getApplication(),
                        reminder = reminder.copy(isCompleted = false)
                    )
                }
            } finally {
                pendingReminderPatches.remove(reminder.id, patch)
            }
        }
    }

    fun ignoreReminder(reminder: ReminderEntity) {
        val patch = OptimisticReminderPatch(
            seq = optimisticPatchSeq.incrementAndGet(),
            isIgnored = true
        )
        pendingReminderPatches[reminder.id] = patch
        _uiState.update { state ->
            val updated = applyReminderIgnoredOptimistically(state.reminders, reminder.id, ignored = true)
            state.copy(
                reminders = updated,
                activeReminderCount = countActiveReminders(updated)
            )
        }
        _snackbarEvents.tryEmit("Reminder ignored")

        viewModelScope.launch(Dispatchers.IO) {
            try {
                // Keep the reminder row (and never touch the SMS) so Scan SMS can restore it
                // cleanly without creating duplicates, while hiding the inbox/chat reminder indicator.
                reminderDao.setIgnored(reminder.id, true)
                if (reminder.smsId > 0L) {
                    val hasOtherVisibleReminder = reminderDao.getAllSync().any {
                        !it.isIgnored && it.id != reminder.id && it.smsId == reminder.smsId
                    }
                    if (!hasOtherVisibleReminder) {
                        messageMetaDao.getBySmsId(reminder.smsId)?.takeIf { it.hasReminder }?.let { meta ->
                            messageMetaDao.upsert(
                                meta.copy(
                                    hasReminder = false,
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                        }
                    }
                }
                SmsNotificationHelper.cancelReminderNotification(getApplication(), reminder.id)
                ReminderNotificationScheduler.cancelForReminder(
                    context = getApplication(),
                    reminderId = reminder.id
                )
            } finally {
                pendingReminderPatches.remove(reminder.id, patch)
            }
        }
    }

    fun snoozeReminder(reminder: ReminderEntity, hours: Long) {
        val safeHours = hours.coerceAtLeast(1L)
        val delayMs = TimeUnit.HOURS.toMillis(safeHours)
        val snoozedUntil = ReminderNotificationScheduleCalculator.computeSnoozedUntil(
            now = System.currentTimeMillis(),
            hours = safeHours
        )
        val patch = OptimisticReminderPatch(
            seq = optimisticPatchSeq.incrementAndGet(),
            snoozedUntil = snoozedUntil,
            resetLastNotifiedAt = true
        )
        pendingReminderPatches[reminder.id] = patch
        _uiState.update { state ->
            val updated = applyReminderSnoozedOptimistically(state.reminders, reminder.id, snoozedUntil)
            state.copy(reminders = updated)
        }
        _snackbarEvents.tryEmit("Snoozed for $safeHours hrs")

        viewModelScope.launch(Dispatchers.IO) {
            try {
                reminderDao.setSnoozedUntil(reminder.id, snoozedUntil)
                SmsNotificationHelper.cancelReminderNotification(getApplication(), reminder.id)
                ReminderNotificationScheduler.scheduleCheckAfterDelay(
                    context = getApplication(),
                    uniqueKey = reminder.id.toString(),
                    delayMillis = delayMs
                )
            } finally {
                pendingReminderPatches.remove(reminder.id, patch)
            }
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
                val readTs = timestamp.takeIf { it > 0L } ?: System.currentTimeMillis()
                sessionReadOverrides[threadId] = readTs
                applyOptimisticReadState(setOf(threadId), read = true)
                SmsNotificationHelper.cancelThreadNotification(getApplication(), threadId, address)
                smsRepository.markThreadAsRead(threadId)
                prefsRepository.markThreadsLocallyRead(mapOf(threadId to readTs))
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

    fun setShowOtpOnLockScreen(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setShowOtpOnLockScreen(enabled) }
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
            if (!_uiState.value.isDefaultSmsApp) {
                _snackbarEvents.emit("Set Sms Manager as Default SMS App to permanently delete messages.")
                return@launch
            }
            smsRepository.deleteMessagePermanently(smsId)
            messageMetaDao.deleteBySmsId(smsId)
            refreshTrigger.tryEmit(Unit)
            _snackbarEvents.emit("Message permanently deleted")
        }
    }

    fun emptyDeletedMessages() {
        viewModelScope.launch {
            if (!_uiState.value.isDefaultSmsApp) {
                _snackbarEvents.emit("Set Sms Manager as Default SMS App to permanently delete messages.")
                return@launch
            }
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

    companion object {
        private const val LOCAL_UNREAD_SENTINEL = -1L
        internal const val KEY_SELECTED_TAB = "selected_inbox_tab"

        internal fun restoreSelectedTab(savedTabName: String?): InboxTab {
            if (savedTabName.isNullOrBlank()) return InboxTab.PERSONAL
            return InboxTab.entries.firstOrNull { it.name == savedTabName } ?: InboxTab.PERSONAL
        }

        fun countActiveReminders(reminders: List<ReminderEntity>): Int {
            return reminders.count { !it.isCompleted && !it.isIgnored }
        }

        fun applyReminderCompletedOptimistically(
            reminders: List<ReminderEntity>,
            reminderId: Long,
            completed: Boolean
        ): List<ReminderEntity> {
            return reminders.map { item ->
                if (item.id == reminderId) item.copy(isCompleted = completed) else item
            }
        }

        fun applyReminderIgnoredOptimistically(
            reminders: List<ReminderEntity>,
            reminderId: Long,
            ignored: Boolean
        ): List<ReminderEntity> {
            return reminders.map { item ->
                if (item.id == reminderId) item.copy(isIgnored = ignored) else item
            }
        }

        fun applyReminderSnoozedOptimistically(
            reminders: List<ReminderEntity>,
            reminderId: Long,
            snoozedUntil: Long
        ): List<ReminderEntity> {
            return reminders.map { item ->
                if (item.id == reminderId) {
                    item.copy(snoozedUntil = snoozedUntil, lastNotifiedAt = 0L)
                } else {
                    item
                }
            }
        }

        fun applyUnignoreAllOptimistically(reminders: List<ReminderEntity>): List<ReminderEntity> {
            return reminders.map { item ->
                if (item.isIgnored) item.copy(isIgnored = false) else item
            }
        }

        private const val STARTUP_LOG_TAG = "SmsStartup"
    }
}
