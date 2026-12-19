package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.paging.compose.collectAsLazyPagingItems
import com.example.data.DefaultSmsRoleHelper
import com.example.sms.notification.SmsNotificationHelper
import com.example.ui.navigation.ArchivedRoute
import com.example.ui.navigation.BackupRoute
import com.example.ui.navigation.BlockedRoute
import com.example.ui.navigation.ChatRoute
import com.example.ui.navigation.ComposeRoute
import com.example.ui.navigation.DeletedRoute
import com.example.ui.navigation.InboxRoute
import com.example.ui.navigation.ManageOtpsRoute
import com.example.ui.navigation.SettingsAboutRoute
import com.example.ui.navigation.SettingsAppearanceRoute
import com.example.ui.navigation.SettingsCategoryOverridesRoute
import com.example.ui.navigation.SettingsDefaultSmsRoute
import com.example.ui.navigation.SettingsRoute
import com.example.ui.navigation.StarredRoute
import com.example.ui.screens.AboutSettingsScreen
import com.example.ui.screens.AppearanceSettingsScreen
import com.example.ui.screens.ArchivedScreen
import com.example.ui.screens.BackupRestoreScreen
import com.example.ui.screens.BlockedScreen
import com.example.ui.screens.CategoryOverridesSettingsScreen
import com.example.ui.screens.ChatDetailScreen
import com.example.ui.screens.ComposeNewScreen
import com.example.ui.screens.DefaultSmsPermissionsScreen
import com.example.ui.screens.DeletedMessagesScreen
import com.example.ui.screens.InboxScreen
import com.example.ui.screens.ManageOtpsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StarredMessagesScreen
import com.example.ui.theme.SmsManagerTheme
import com.example.ui.viewmodel.SmsAppViewModel
import kotlinx.coroutines.flow.collectLatest

sealed interface DeepLinkTarget {
    data class OpenChat(val threadId: Long, val address: String, val draft: String = "") : DeepLinkTarget
    data class OpenCompose(val prefillAddress: String = "", val prefillBody: String = "") : DeepLinkTarget
    data object OpenRemindersTab : DeepLinkTarget
}

class MainActivity : ComponentActivity() {

    private val viewModel: SmsAppViewModel by viewModels()
    private val pendingDeepLink = mutableStateOf<DeepLinkTarget?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        parseIncomingIntent(intent)

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            SmsManagerTheme(
                palette = uiState.preferences.themePalette,
                themeMode = uiState.preferences.themeMode
            ) {
                SmsManagerAppContent(
                    viewModel = viewModel,
                    deepLink = pendingDeepLink.value,
                    onConsumeDeepLink = { pendingDeepLink.value = null }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissionsAndRole()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseIncomingIntent(intent)
    }

    private fun parseIncomingIntent(intent: Intent?) {
        if (intent == null) return

        if (intent.getBooleanExtra(SmsNotificationHelper.EXTRA_OPEN_REMINDERS_TAB, false)) {
            pendingDeepLink.value = DeepLinkTarget.OpenRemindersTab
            return
        }

        val notifThreadId = intent.getLongExtra(SmsNotificationHelper.EXTRA_OPEN_THREAD_ID, -1L)
        val notifAddress = intent.getStringExtra(SmsNotificationHelper.EXTRA_OPEN_ADDRESS).orEmpty()
        if (notifThreadId > 0L || notifAddress.isNotBlank()) {
            pendingDeepLink.value = DeepLinkTarget.OpenChat(
                threadId = notifThreadId,
                address = notifAddress
            )
            return
        }

        val action = intent.action
        if (action == Intent.ACTION_SENDTO || action == Intent.ACTION_SEND) {
            val dataUri = intent.data
            val body = intent.getStringExtra("sms_body")
                ?: intent.getStringExtra(Intent.EXTRA_TEXT)
                ?: extractQueryBody(dataUri)
                ?: ""

            val rawAddress = extractAddressFromUri(dataUri)
            if (rawAddress.isNotBlank()) {
                val threadId = viewModel.resolveThreadIdForAddress(rawAddress)
                pendingDeepLink.value = DeepLinkTarget.OpenChat(
                    threadId = threadId,
                    address = rawAddress,
                    draft = body
                )
            } else {
                pendingDeepLink.value = DeepLinkTarget.OpenCompose(
                    prefillAddress = "",
                    prefillBody = body
                )
            }
        }
    }

    private fun extractAddressFromUri(uri: Uri?): String {
        if (uri == null) return ""
        val scheme = uri.scheme?.lowercase() ?: return ""
        if (scheme !in setOf("sms", "smsto", "mms", "mmsto")) return ""
        val ssp = uri.schemeSpecificPart.orEmpty().substringBefore('?')
        return Uri.decode(ssp)
            .split(';', ',')
            .firstOrNull { it.isNotBlank() }
            ?.trim()
            .orEmpty()
    }

    private fun extractQueryBody(uri: Uri?): String? {
        if (uri == null) return null
        val query = uri.schemeSpecificPart?.substringAfter('?', "") ?: return null
        if (query.isBlank()) return null
        return query.split('&')
            .mapNotNull { param ->
                val parts = param.split('=', limit = 2)
                if (parts.size == 2 && parts[0].equals("body", ignoreCase = true)) {
                    Uri.decode(parts[1])
                } else null
            }
            .firstOrNull()
    }
}

@Composable
private fun SmsManagerAppContent(
    viewModel: SmsAppViewModel,
    deepLink: DeepLinkTarget?,
    onConsumeDeepLink: () -> Unit
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val pagedThreads = viewModel.pagedVisibleThreads.collectAsLazyPagingItems()
    val activeChat by viewModel.activeChat.collectAsStateWithLifecycle()
    val collections by viewModel.collections.collectAsStateWithLifecycle()
    val backupState by viewModel.backupState.collectAsStateWithLifecycle()
    val pendingManualReminder by viewModel.pendingManualReminder.collectAsStateWithLifecycle()
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissionsAndRole()
    }

    val defaultSmsRoleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshPermissionsAndRole()
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collectLatest { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(deepLink) {
        when (deepLink) {
            is DeepLinkTarget.OpenChat -> {
                navController.navigate(
                    ChatRoute(
                        threadId = deepLink.threadId,
                        address = deepLink.address,
                        initialDraft = deepLink.draft
                    )
                ) {
                    launchSingleTop = true
                }
                onConsumeDeepLink()
            }
            is DeepLinkTarget.OpenCompose -> {
                navController.navigate(
                    ComposeRoute(
                        prefillAddress = deepLink.prefillAddress,
                        prefillBody = deepLink.prefillBody
                    )
                ) {
                    launchSingleTop = true
                }
                onConsumeDeepLink()
            }
            is DeepLinkTarget.OpenRemindersTab -> {
                viewModel.selectTab(com.example.model.InboxTab.REMINDERS)
                navController.popBackStack(InboxRoute, inclusive = false)
                onConsumeDeepLink()
            }
            null -> Unit
        }
    }

    NavHost(
        navController = navController,
        startDestination = InboxRoute
    ) {
        composable<InboxRoute> {
            InboxScreen(
                uiState = uiState,
                pagedThreads = pagedThreads,
                snackbarHostState = snackbarHostState,
                onSelectTab = viewModel::selectTab,
                onSearchQueryChange = viewModel::updateSearchQuery,
                onUnreadOnlyFilterChange = viewModel::setUnreadOnlyFilter,
                onOpenThread = { thread ->
                    navController.navigate(
                        ChatRoute(
                            threadId = thread.threadId,
                            address = thread.address
                        )
                    )
                },
                onCopyOtp = { otp, thread ->
                    viewModel.copyOtp(
                        otp = otp,
                        threadId = thread.threadId,
                        smsId = thread.latestSmsId,
                        address = thread.address,
                        displayName = thread.displayName,
                        body = thread.latestBody.ifBlank { thread.latestSnippet },
                        timestamp = thread.timestamp
                    )
                },
                onPinToggleSenders = viewModel::togglePinSenders,
                onMoveSenders = viewModel::moveSendersToCategory,
                onArchiveSenders = viewModel::archiveThreads,
                onSoftDeleteSenders = { threads -> viewModel.softDeleteThreads(threads) },
                onMuteToggleSenders = viewModel::toggleMuteSenders,
                onBlockSenders = viewModel::blockSenders,
                onSetThreadsReadState = viewModel::setThreadsReadState,
                onOpenCompose = { navController.navigate(ComposeRoute()) },
                onOpenSettings = { navController.navigate(SettingsRoute) },
                onOpenStarred = { navController.navigate(StarredRoute) },
                onOpenArchived = { navController.navigate(ArchivedRoute) },
                onOpenDeleted = { navController.navigate(DeletedRoute) },
                onScanReminders = {
                    viewModel.scanExistingSmsForReminders(showFeedback = true, restoreIgnored = true)
                },
                onMarkReminderCompleted = viewModel::markReminderCompleted,
                onSnoozeReminder = viewModel::snoozeReminder,
                onIgnoreReminder = viewModel::ignoreReminder,
                onOpenReminderSourceThread = { threadId, address ->
                    if (threadId > 0L || address.isNotBlank()) {
                        navController.navigate(ChatRoute(threadId = threadId, address = address))
                    }
                },
                onRequestPermissions = {
                    permissionLauncher.launch(DefaultSmsRoleHelper.requiredRuntimePermissions())
                },
                onRequestDefaultSms = {
                    val intent = DefaultSmsRoleHelper.createRequestDefaultSmsIntent(context)
                    defaultSmsRoleLauncher.launch(intent)
                },
                onDismissDefaultBanner = viewModel::dismissDefaultSmsBanner
            )
        }

        composable<ChatRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<ChatRoute>()
            LaunchedEffect(route.threadId, route.address) {
                viewModel.openChat(route.threadId, route.address)
            }
            ChatDetailScreen(
                chatState = activeChat,
                initialDraft = route.initialDraft,
                snackbarHostState = snackbarHostState,
                onNavigateBack = {
                    viewModel.closeChat()
                    navController.popBackStack()
                },
                onSendMessage = { text ->
                    val targetAddress = activeChat.address.ifBlank { route.address }
                    viewModel.sendSmsMessage(address = targetAddress, body = text)
                },
                onRetryMessage = { msg ->
                    viewModel.sendSmsMessage(
                        address = msg.address,
                        body = msg.body,
                        retryMessageId = msg.id
                    )
                },
                onCopyOtp = { msg ->
                    val code = msg.extractedOtp
                    if (!code.isNullOrBlank()) {
                        viewModel.copyOtp(
                            otp = code,
                            threadId = msg.threadId,
                            smsId = msg.id,
                            address = msg.address,
                            displayName = activeChat.displayName,
                            body = msg.body,
                            timestamp = msg.timestamp
                        )
                    }
                },
                onSoftDeleteMessages = { msgs ->
                    viewModel.softDeleteMessages(msgs, activeChat.displayName)
                },
                onCopyMessagesText = viewModel::copyMessagesText,
                onToggleStarMessages = { msgs ->
                    viewModel.toggleStarMessages(msgs, activeChat.displayName)
                },
                onArchiveMessages = { msgs ->
                    viewModel.archiveMessages(msgs, activeChat.displayName)
                },
                onAddReminderFromMessage = { msg ->
                    viewModel.addReminderFromMessage(msg, activeChat.displayName)
                },
                pendingManualReminder = pendingManualReminder,
                onConfirmManualReminder = viewModel::saveManualReminder,
                onDismissManualReminder = viewModel::dismissManualReminderDialog,
                onForwardMessage = { body ->
                    navController.navigate(ComposeRoute(prefillBody = body))
                },
                onTogglePinSender = {
                    val targetAddr = activeChat.address.ifBlank { route.address }
                    viewModel.togglePinSenderByAddress(targetAddr, activeChat.displayName)
                },
                onToggleMuteSender = {
                    val targetAddr = activeChat.address.ifBlank { route.address }
                    viewModel.toggleMuteSenderByAddress(
                        address = targetAddr,
                        displayName = activeChat.displayName,
                        threadId = activeChat.threadId
                    )
                },
                onBlockSender = {
                    viewModel.blockSenderByAddress(
                        address = activeChat.address.ifBlank { route.address },
                        displayName = activeChat.displayName,
                        threadId = activeChat.threadId
                    ) {
                        viewModel.closeChat()
                        navController.popBackStack()
                    }
                },
                onSetSenderOverride = { cat ->
                    val targetNormalized = activeChat.normalizedAddress.ifBlank {
                        com.example.domain.SmsClassifierEngine.normalizeAddress(
                            activeChat.address.ifBlank { route.address }
                        )
                    }
                    viewModel.setSenderCategoryOverride(targetNormalized, cat)
                },
                onDeleteThread = {
                    viewModel.deleteThread(activeChat.threadId) {
                        viewModel.closeChat()
                        navController.popBackStack()
                    }
                }
            )
        }

        composable<ComposeRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<ComposeRoute>()
            ComposeNewScreen(
                contacts = contacts,
                prefillAddress = route.prefillAddress,
                prefillBody = route.prefillBody,
                onQueryContacts = viewModel::loadContacts,
                onSelectRecipient = { address, draft ->
                    val threadId = viewModel.resolveThreadIdForAddress(address)
                    navController.navigate(
                        ChatRoute(
                            threadId = threadId,
                            address = address,
                            initialDraft = draft
                        )
                    ) {
                        popUpTo<ComposeRoute> { inclusive = true }
                    }
                },
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable<SettingsRoute> {
            SettingsScreen(
                uiState = uiState,
                blockedCount = collections.blockedSenders.size,
                mutedCount = collections.mutedSenders.size,
                snackbarHostState = snackbarHostState,
                onNavigateBack = { navController.popBackStack() },
                onOpenDefaultSmsPermissions = { navController.navigate(SettingsDefaultSmsRoute) },
                onOpenAppearance = { navController.navigate(SettingsAppearanceRoute) },
                onOpenManageOtps = { navController.navigate(ManageOtpsRoute) },
                onOpenBackup = { navController.navigate(BackupRoute) },
                onOpenBlocked = { navController.navigate(BlockedRoute) },
                onOpenCategoryOverrides = { navController.navigate(SettingsCategoryOverridesRoute) },
                onOpenAbout = { navController.navigate(SettingsAboutRoute) }
            )
        }

        composable<SettingsDefaultSmsRoute> {
            DefaultSmsPermissionsScreen(
                uiState = uiState,
                mutedSenders = collections.mutedSenders,
                snackbarHostState = snackbarHostState,
                onNavigateBack = { navController.popBackStack() },
                onRequestDefaultSms = {
                    val intent = DefaultSmsRoleHelper.createRequestDefaultSmsIntent(context)
                    defaultSmsRoleLauncher.launch(intent)
                },
                onRequestPermissions = {
                    permissionLauncher.launch(DefaultSmsRoleHelper.requiredRuntimePermissions())
                },
                onUnmuteSender = viewModel::unmuteSender
            )
        }

        composable<SettingsAppearanceRoute> {
            AppearanceSettingsScreen(
                selectedMode = uiState.preferences.themeMode,
                selectedPalette = uiState.preferences.themePalette,
                snackbarHostState = snackbarHostState,
                onNavigateBack = { navController.popBackStack() },
                onSelectThemeMode = viewModel::setThemeMode,
                onSelectThemePalette = viewModel::setThemePalette
            )
        }

        composable<SettingsCategoryOverridesRoute> {
            CategoryOverridesSettingsScreen(
                overrides = uiState.preferences.senderCategoryOverrides,
                snackbarHostState = snackbarHostState,
                onNavigateBack = { navController.popBackStack() },
                onResetSenderOverride = { normalized ->
                    viewModel.setSenderCategoryOverride(normalized, null)
                }
            )
        }

        composable<SettingsAboutRoute> {
            AboutSettingsScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable<ManageOtpsRoute> {
            ManageOtpsScreen(
                uiState = uiState,
                snackbarHostState = snackbarHostState,
                onNavigateBack = { navController.popBackStack() },
                onCopyOtp = { item ->
                    viewModel.copyOtp(
                        otp = item.otpCode,
                        threadId = item.threadId,
                        smsId = item.smsId,
                        address = item.address,
                        displayName = item.displayName,
                        body = item.body,
                        timestamp = item.timestamp
                    )
                },
                onOpenOtpThread = { item ->
                    navController.navigate(
                        ChatRoute(
                            threadId = item.threadId,
                            address = item.address
                        )
                    )
                },
                onToggleAutoMarkReadOnCopy = viewModel::setAutoMarkReadOnOtpCopy,
                onToggleSensitiveClipboard = viewModel::setSensitiveOtpClipboard,
                onToggleShowOtpOnLockScreen = viewModel::setShowOtpOnLockScreen,
                onToggleAutoDeleteOtps = viewModel::setAutoDeleteOtps,
                onSweepExpiredOtpsNow = viewModel::sweepExpiredOtpsNow
            )
        }

        composable<StarredRoute> {
            StarredMessagesScreen(
                starredMessages = collections.starredMessages,
                snackbarHostState = snackbarHostState,
                onNavigateBack = { navController.popBackStack() },
                onOpenThread = { threadId, address ->
                    navController.navigate(ChatRoute(threadId = threadId, address = address))
                },
                onUnstar = viewModel::unstarMessage
            )
        }

        composable<ArchivedRoute> {
            ArchivedScreen(
                archivedThreads = collections.archivedThreads,
                archivedMessages = collections.archivedMessages,
                snackbarHostState = snackbarHostState,
                onNavigateBack = { navController.popBackStack() },
                onOpenThread = { threadId, address ->
                    navController.navigate(ChatRoute(threadId = threadId, address = address))
                },
                onUnarchiveSender = viewModel::unarchiveSender,
                onUnarchiveMessage = viewModel::unarchiveMessage
            )
        }

        composable<BlockedRoute> {
            BlockedScreen(
                blockedSenders = collections.blockedSenders,
                blockedMessages = collections.blockedMessages,
                resolveDisplayName = viewModel::resolveDisplayNameForAddress,
                snackbarHostState = snackbarHostState,
                onNavigateBack = { navController.popBackStack() },
                onUnblockSender = viewModel::unblockSender
            )
        }

        composable<BackupRoute> {
            BackupRestoreScreen(
                uiState = uiState,
                backupState = backupState,
                snackbarHostState = snackbarHostState,
                onNavigateBack = { navController.popBackStack() },
                onExportToUri = viewModel::exportBackupToUri,
                onInspectBackupUri = viewModel::inspectBackupFileForRestore,
                onConfirmRestore = viewModel::confirmRestoreFromPreview,
                onDismissRestorePreview = viewModel::dismissRestorePreview,
                onClearBackupBanner = viewModel::clearBackupStatusBanner,
                onRequestDefaultSms = {
                    val intent = DefaultSmsRoleHelper.createRequestDefaultSmsIntent(context)
                    defaultSmsRoleLauncher.launch(intent)
                },
                onRequestPermissions = {
                    permissionLauncher.launch(DefaultSmsRoleHelper.requiredRuntimePermissions())
                }
            )
        }

        composable<DeletedRoute> {
            DeletedMessagesScreen(
                deletedMessages = collections.deletedMessages,
                snackbarHostState = snackbarHostState,
                onNavigateBack = { navController.popBackStack() },
                onRestore = viewModel::restoreDeletedMessage,
                onDeletePermanently = viewModel::permanentlyDeleteMessage,
                onEmptyDeleted = viewModel::emptyDeletedMessages
            )
        }
    }
}
