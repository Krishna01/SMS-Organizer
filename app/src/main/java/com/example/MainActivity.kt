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
import com.example.data.DefaultSmsRoleHelper
import com.example.sms.notification.SmsNotificationHelper
import com.example.ui.navigation.ChatRoute
import com.example.ui.navigation.ComposeRoute
import com.example.ui.navigation.InboxRoute
import com.example.ui.navigation.SettingsRoute
import com.example.ui.screens.ChatDetailScreen
import com.example.ui.screens.ComposeNewScreen
import com.example.ui.screens.InboxScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.SmsManagerTheme
import com.example.ui.viewmodel.SmsAppViewModel
import kotlinx.coroutines.flow.collectLatest

sealed interface DeepLinkTarget {
    data class OpenChat(val threadId: Long, val address: String, val draft: String = "") : DeepLinkTarget
    data class OpenCompose(val prefillAddress: String = "", val prefillBody: String = "") : DeepLinkTarget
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

        // 1. Deep-link from SMS notification tap
        val notifThreadId = intent.getLongExtra(SmsNotificationHelper.EXTRA_OPEN_THREAD_ID, -1L)
        val notifAddress = intent.getStringExtra(SmsNotificationHelper.EXTRA_OPEN_ADDRESS).orEmpty()
        if (notifThreadId > 0L || notifAddress.isNotBlank()) {
            pendingDeepLink.value = DeepLinkTarget.OpenChat(
                threadId = notifThreadId,
                address = notifAddress
            )
            return
        }

        // 2. Mandatory Default SMS App SEND / SENDTO handler (sms:, smsto:, mms:, mmsto:)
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
    val activeChat by viewModel.activeChat.collectAsStateWithLifecycle()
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
                snackbarHostState = snackbarHostState,
                onSelectCategory = viewModel::selectCategory,
                onSearchQueryChange = viewModel::updateSearchQuery,
                onOpenThread = { thread ->
                    navController.navigate(
                        ChatRoute(
                            threadId = thread.threadId,
                            address = thread.address
                        )
                    )
                },
                onCopyOtp = { otp, threadId -> viewModel.copyOtp(otp, threadId) },
                onMarkThreadRead = viewModel::markThreadAsRead,
                onDeleteThread = { threadId -> viewModel.deleteThread(threadId) },
                onSetSenderOverride = viewModel::setSenderCategoryOverride,
                onSweepExpiredOtps = viewModel::sweepExpiredOtpsNow,
                onOpenCompose = { navController.navigate(ComposeRoute()) },
                onOpenSettings = { navController.navigate(SettingsRoute) },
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
                onCopyOtp = { otp -> viewModel.copyOtp(otp, activeChat.threadId) },
                onSetSenderOverride = { cat ->
                    viewModel.setSenderCategoryOverride(activeChat.normalizedAddress, cat)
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
                snackbarHostState = snackbarHostState,
                onNavigateBack = { navController.popBackStack() },
                onRequestDefaultSms = {
                    val intent = DefaultSmsRoleHelper.createRequestDefaultSmsIntent(context)
                    defaultSmsRoleLauncher.launch(intent)
                },
                onRequestPermissions = {
                    permissionLauncher.launch(DefaultSmsRoleHelper.requiredRuntimePermissions())
                },
                onSelectThemePalette = viewModel::setThemePalette,
                onSelectThemeMode = viewModel::setThemeMode,
                onToggleAutoDeleteOtps = viewModel::setAutoDeleteOtps,
                onSweepExpiredOtpsNow = viewModel::sweepExpiredOtpsNow,
                onResetSenderOverride = { normalized ->
                    viewModel.setSenderCategoryOverride(normalized, null)
                }
            )
        }
    }
}
