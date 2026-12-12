package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DefaultSmsRoleHelper
import com.example.data.SmsRepository
import com.example.data.UserPreferencesRepository
import com.example.domain.SmsClassifierEngine
import com.example.model.ContactItem
import com.example.model.ConversationThread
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

data class SmsUiState(
    val isLoading: Boolean = true,
    val isDefaultSmsApp: Boolean = false,
    val hasReadSmsPermission: Boolean = false,
    val hasSendSmsPermission: Boolean = false,
    val hasContactsPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val selectedCategory: SmsCategory = SmsCategory.PERSONAL,
    val searchQuery: String = "",
    val allThreads: List<ConversationThread> = emptyList(),
    val expiredOtpCount: Int = 0,
    val isSweepingOtps: Boolean = false,
    val preferences: UserPreferences = UserPreferences(),
    val bannerDismissed: Boolean = false
) {
    val unreadCountByCategory: Map<SmsCategory, Int>
        get() = SmsCategory.entries.associateWith { cat ->
            allThreads.filter { it.category == cat }.sumOf { it.unreadCount }
        }

    val totalCountByCategory: Map<SmsCategory, Int>
        get() = SmsCategory.entries.associateWith { cat ->
            allThreads.count { it.category == cat }
        }

    val visibleThreads: List<ConversationThread>
        get() {
            val q = searchQuery.trim()
            return if (q.isEmpty()) {
                allThreads.filter { it.category == selectedCategory }
            } else {
                // Global offline search across all tabs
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
    val messages: List<SmsMessageItem> = emptyList(),
    val isLoading: Boolean = false,
    val isSending: Boolean = false
)

@OptIn(FlowPreview::class)
class SmsAppViewModel(application: Application) : AndroidViewModel(application) {

    private val smsRepository = SmsRepository(application)
    private val prefsRepository = UserPreferencesRepository(application)

    private val _uiState = MutableStateFlow(SmsUiState())
    val uiState: StateFlow<SmsUiState> = _uiState.asStateFlow()

    private val _activeChat = MutableStateFlow(ActiveChatState())
    val activeChat: StateFlow<ActiveChatState> = _activeChat.asStateFlow()

    private val _contacts = MutableStateFlow<List<ContactItem>>(emptyList())
    val contacts: StateFlow<List<ContactItem>> = _contacts.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private val refreshTrigger = MutableSharedFlow<Unit>(replay = 1, extraBufferCapacity = 4)

    init {
        refreshPermissionsAndRole()
        refreshTrigger.tryEmit(Unit)

        // Observe system SMS database changes via ContentObserver
        viewModelScope.launch {
            smsRepository.observeSmsDatabaseChanges()
                .debounce(180L)
                .collectLatest {
                    refreshTrigger.tryEmit(Unit)
                }
        }

        // Observe preferences + database refreshes together
        viewModelScope.launch {
            combine(prefsRepository.preferencesFlow, refreshTrigger) { prefs, _ -> prefs }
                .collectLatest { prefs ->
                    _uiState.update { it.copy(preferences = prefs) }
                    reloadInboxAndActiveChat(prefs)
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

    private suspend fun reloadInboxAndActiveChat(prefs: UserPreferences) {
        if (!_uiState.value.hasReadSmsPermission) {
            _uiState.update { it.copy(isLoading = false, allThreads = emptyList(), expiredOtpCount = 0) }
            return
        }

        val threads = smsRepository.loadConversations(prefs.senderCategoryOverrides)
        val expiredCount = smsRepository.countExpiredOtps(prefs.senderCategoryOverrides, olderThanHours = 24L)
        _uiState.update {
            it.copy(
                isLoading = false,
                allThreads = threads,
                expiredOtpCount = expiredCount
            )
        }

        val currentChat = _activeChat.value
        if (currentChat.threadId > 0L || currentChat.address.isNotBlank()) {
            loadChatInternal(currentChat.threadId, currentChat.address, prefs.senderCategoryOverrides)
        }
    }

    fun selectCategory(category: SmsCategory) {
        _uiState.update { it.copy(selectedCategory = category) }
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
            loadChatInternal(resolvedThreadId, address, prefs.senderCategoryOverrides)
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
        overrides: Map<String, SmsCategory>
    ) {
        val messages = smsRepository.loadMessagesForThread(threadId, address, overrides)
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
        _activeChat.update {
            it.copy(
                threadId = messages.lastOrNull()?.threadId ?: threadId,
                address = effectiveAddress,
                normalizedAddress = normalized,
                displayName = displayName,
                isSavedContact = isSaved,
                category = classification.category,
                isManualOverride = classification.isManualOverride,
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

    fun copyOtp(otp: String, threadId: Long = -1L) {
        SmsNotificationHelper.copyOtpToClipboard(getApplication(), otp)
        _snackbarEvents.tryEmit("Copied OTP $otp")
        if (threadId > 0L) {
            viewModelScope.launch {
                smsRepository.markThreadAsRead(threadId)
                SmsNotificationHelper.cancelThreadNotification(getApplication(), threadId)
                refreshTrigger.tryEmit(Unit)
            }
        }
    }

    fun markThreadAsRead(threadId: Long) {
        viewModelScope.launch {
            val ok = smsRepository.markThreadAsRead(threadId)
            if (ok) {
                SmsNotificationHelper.cancelThreadNotification(getApplication(), threadId)
                refreshTrigger.tryEmit(Unit)
                _snackbarEvents.emit("Marked as read")
            } else {
                _snackbarEvents.emit("Set Sms Manager as Default SMS App to mark messages read.")
            }
        }
    }

    fun deleteThread(threadId: Long, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            val ok = smsRepository.deleteThread(threadId)
            if (ok) {
                SmsNotificationHelper.cancelThreadNotification(getApplication(), threadId)
                refreshTrigger.tryEmit(Unit)
                _snackbarEvents.emit("Conversation deleted")
                onDeleted()
            } else {
                _snackbarEvents.emit("Set Sms Manager as Default SMS App to delete conversations.")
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

    fun loadContacts(query: String = "") {
        viewModelScope.launch {
            _contacts.value = smsRepository.loadDeviceContacts(query)
        }
    }

    fun resolveThreadIdForAddress(address: String): Long {
        return smsRepository.getOrCreateThreadId(address)
    }
}
