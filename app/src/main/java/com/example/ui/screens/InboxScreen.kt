package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoDelete
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ConversationThread
import com.example.model.SmsCategory
import com.example.ui.components.CategoryEmptyState
import com.example.ui.components.DefaultSmsSetupBanner
import com.example.ui.components.OtpCopyPill
import com.example.ui.components.PermissionOnboardingView
import com.example.ui.components.SenderAvatar
import com.example.ui.components.SenderCategoryOverrideDialog
import com.example.ui.components.TransactionBadgesRow
import com.example.ui.components.categoryIcon
import com.example.ui.components.formatRelativeTimestamp
import com.example.ui.theme.LocalSmsSemanticColors
import com.example.ui.theme.TimestampMonoStyle
import com.example.ui.viewmodel.SmsUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(
    uiState: SmsUiState,
    snackbarHostState: SnackbarHostState,
    onSelectCategory: (SmsCategory) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onOpenThread: (ConversationThread) -> Unit,
    onCopyOtp: (String, Long) -> Unit,
    onMarkThreadRead: (Long) -> Unit,
    onDeleteThread: (Long) -> Unit,
    onSetSenderOverride: (String, SmsCategory?) -> Unit,
    onSweepExpiredOtps: () -> Unit,
    onOpenCompose: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestPermissions: () -> Unit,
    onRequestDefaultSms: () -> Unit,
    onDismissDefaultBanner: () -> Unit
) {
    var actionSheetThread by remember { mutableStateOf<ConversationThread?>(null) }
    var overrideDialogThread by remember { mutableStateOf<ConversationThread?>(null) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            if (useRail) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxHeight()
                ) {
                    Spacer(modifier = Modifier.height(16.dp))
                    SmsCategory.entries.forEach { category ->
                        val unread = uiState.unreadCountByCategory[category] ?: 0
                        NavigationRailItem(
                            selected = uiState.selectedCategory == category,
                            onClick = { onSelectCategory(category) },
                            icon = {
                                CategoryTabIcon(category = category, unreadCount = unread)
                            },
                            label = { Text(category.label, maxLines = 1) },
                            modifier = Modifier.testTag("tab_${category.name.lowercase()}")
                        )
                    }
                }
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                floatingActionButton = {
                    if (uiState.hasReadSmsPermission) {
                        ExtendedFloatingActionButton(
                            onClick = onOpenCompose,
                            icon = {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = stringResource(R.string.new_message)
                                )
                            },
                            text = { Text("New SMS") },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.testTag("compose_fab")
                        )
                    }
                },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            SmsCategory.entries.forEach { category ->
                                val unread = uiState.unreadCountByCategory[category] ?: 0
                                NavigationBarItem(
                                    selected = uiState.selectedCategory == category,
                                    onClick = { onSelectCategory(category) },
                                    icon = {
                                        CategoryTabIcon(category = category, unreadCount = unread)
                                    },
                                    label = {
                                        Text(
                                            text = category.label,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    modifier = Modifier.testTag("tab_${category.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .widthIn(max = 760.dp)
                ) {
                    InboxTopHeader(
                        searchQuery = uiState.searchQuery,
                        onSearchQueryChange = onSearchQueryChange,
                        onOpenSettings = onOpenSettings,
                        showSearch = uiState.hasReadSmsPermission
                    )

                    if (!uiState.hasReadSmsPermission) {
                        PermissionOnboardingView(
                            isDefaultSmsApp = uiState.isDefaultSmsApp,
                            onGrantPermissions = onRequestPermissions,
                            onSetDefaultSms = onRequestDefaultSms
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 8.dp,
                                bottom = 96.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (!uiState.isDefaultSmsApp && !uiState.bannerDismissed) {
                                item(key = "default_banner") {
                                    DefaultSmsSetupBanner(
                                        onSetDefaultClick = onRequestDefaultSms,
                                        onDismiss = onDismissDefaultBanner
                                    )
                                }
                            }

                            if (uiState.selectedCategory == SmsCategory.OTPS &&
                                uiState.searchQuery.isBlank() &&
                                uiState.expiredOtpCount > 0
                            ) {
                                item(key = "otp_sweep_bar") {
                                    OtpSweepBanner(
                                        expiredCount = uiState.expiredOtpCount,
                                        isSweeping = uiState.isSweepingOtps,
                                        onSweepNow = onSweepExpiredOtps
                                    )
                                }
                            }

                            if (uiState.searchQuery.isNotBlank()) {
                                item(key = "search_summary") {
                                    Text(
                                        text = "${uiState.visibleThreads.size} matching conversations across all tabs",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            if (uiState.isLoading) {
                                item(key = "loading") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(48.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator()
                                    }
                                }
                            } else if (uiState.visibleThreads.isEmpty()) {
                                item(key = "empty") {
                                    CategoryEmptyState(
                                        category = uiState.selectedCategory,
                                        searchQuery = uiState.searchQuery
                                    )
                                }
                            } else {
                                items(
                                    items = uiState.visibleThreads,
                                    key = { it.threadId }
                                ) { thread ->
                                    ConversationCard(
                                        thread = thread,
                                        showCategoryBadge = uiState.searchQuery.isNotBlank(),
                                        onClick = { onOpenThread(thread) },
                                        onLongClick = { actionSheetThread = thread },
                                        onCopyOtp = { otp -> onCopyOtp(otp, thread.threadId) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Long-press quick actions bottom sheet
    actionSheetThread?.let { thread ->
        ModalBottomSheet(onDismissRequest = { actionSheetThread = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = thread.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                HorizontalDivider()
                ListItem(
                    headlineContent = { Text(stringResource(R.string.move_category)) },
                    supportingContent = { Text("Currently in ${thread.category.label}") },
                    leadingContent = {
                        Icon(Icons.Filled.DriveFileMove, contentDescription = null)
                    },
                    modifier = Modifier
                        .clickable {
                            actionSheetThread = null
                            overrideDialogThread = thread
                        }
                        .testTag("sheet_move_category")
                )
                if (thread.unreadCount > 0) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.mark_as_read)) },
                        leadingContent = {
                            Icon(Icons.Filled.DoneAll, contentDescription = null)
                        },
                        modifier = Modifier
                            .clickable {
                                onMarkThreadRead(thread.threadId)
                                actionSheetThread = null
                            }
                            .testTag("sheet_mark_read")
                    )
                }
                ListItem(
                    headlineContent = {
                        Text(
                            text = stringResource(R.string.delete_thread),
                            color = MaterialTheme.colorScheme.error
                        )
                    },
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                    },
                    modifier = Modifier
                        .clickable {
                            onDeleteThread(thread.threadId)
                            actionSheetThread = null
                        }
                        .testTag("sheet_delete_thread")
                )
            }
        }
    }

    overrideDialogThread?.let { thread ->
        SenderCategoryOverrideDialog(
            senderDisplayName = thread.displayName,
            currentCategory = thread.category,
            isManualOverride = thread.isManualOverride,
            onSelectCategory = { cat -> onSetSenderOverride(thread.normalizedAddress, cat) },
            onResetAuto = { onSetSenderOverride(thread.normalizedAddress, null) },
            onDismiss = { overrideDialogThread = null }
        )
    }
}

@Composable
private fun CategoryTabIcon(category: SmsCategory, unreadCount: Int) {
    BadgedBox(
        badge = {
            if (unreadCount > 0) {
                Badge {
                    Text(if (unreadCount > 99) "99+" else unreadCount.toString())
                }
            }
        }
    ) {
        Icon(
            imageVector = categoryIcon(category),
            contentDescription = category.label
        )
    }
}

@Composable
private fun InboxTopHeader(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onOpenSettings: () -> Unit,
    showSearch: Boolean
) {
    val cs = MaterialTheme.colorScheme
    val semantics = LocalSmsSemanticColors.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    color = cs.onBackground
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = semantics.privacyBadgeContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = "Offline private mode",
                            tint = semantics.onPrivacyBadgeContainer,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = "Offline",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = semantics.onPrivacyBadgeContainer
                        )
                    }
                }
            }
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("settings_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = stringResource(R.string.settings_title),
                    tint = cs.onSurfaceVariant
                )
            }
        }

        AnimatedVisibility(visible = showSearch) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = {
                    Text(
                        text = stringResource(R.string.search_placeholder),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = cs.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchQueryChange("") },
                            modifier = Modifier.testTag("clear_search_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.search_clear)
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = cs.surface,
                    unfocusedContainerColor = cs.surfaceContainerLow,
                    unfocusedBorderColor = semantics.cardBorder,
                    focusedBorderColor = cs.primary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .testTag("search_input")
            )
        }
    }
}

@Composable
private fun OtpSweepBanner(
    expiredCount: Int,
    isSweeping: Boolean,
    onSweepNow: () -> Unit
) {
    val semantics = LocalSmsSemanticColors.current
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = semantics.otpContainer.copy(alpha = 0.65f)),
        border = BorderStroke(1.dp, semantics.otpAccent.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("otp_sweep_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoDelete,
                    contentDescription = null,
                    tint = semantics.onOtpContainer,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = "$expiredCount expired OTP${if (expiredCount == 1) "" else "s"} (>24h)",
                        style = MaterialTheme.typography.titleSmall,
                        color = semantics.onOtpContainer
                    )
                    Text(
                        text = "Clean up old verification codes",
                        style = MaterialTheme.typography.bodySmall,
                        color = semantics.onOtpContainer.copy(alpha = 0.8f)
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            FilledTonalButton(
                onClick = onSweepNow,
                enabled = !isSweeping,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("inbox_sweep_now_button")
            ) {
                if (isSweeping) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(stringResource(R.string.sweep_now))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationCard(
    thread: ConversationThread,
    showCategoryBadge: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onCopyOtp: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val semantics = LocalSmsSemanticColors.current
    val isUnread = thread.unreadCount > 0

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isUnread) cs.surface else cs.surfaceContainerLow
        ),
        border = BorderStroke(
            width = if (isUnread) 1.2.dp else 1.dp,
            color = if (isUnread) cs.primary.copy(alpha = 0.35f) else semantics.cardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("conversation_card_${thread.threadId}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                SenderAvatar(
                    displayName = thread.displayName,
                    category = thread.category
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = thread.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = if (isUnread) FontWeight.Bold else FontWeight.SemiBold,
                                color = cs.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (showCategoryBadge) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = cs.surfaceContainerHigh
                                ) {
                                    Text(
                                        text = thread.category.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = formatRelativeTimestamp(thread.timestamp),
                            style = TimestampMonoStyle,
                            color = if (isUnread) cs.primary else cs.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = thread.latestSnippet,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isUnread) FontWeight.Medium else FontWeight.Normal,
                            color = if (isUnread) cs.onSurface else cs.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isUnread) {
                            Spacer(modifier = Modifier.width(10.dp))
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(cs.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (thread.unreadCount > 9) "9+" else thread.unreadCount.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = cs.onPrimary
                                )
                            }
                        }
                    }

                    // Prominent 1-tap Copy OTP button right on OTP cards
                    val otpCode = thread.latestOtp
                    if (!otpCode.isNullOrBlank() && thread.category == SmsCategory.OTPS) {
                        Spacer(modifier = Modifier.height(10.dp))
                        OtpCopyPill(
                            otpCode = otpCode,
                            onCopy = { onCopyOtp(otpCode) },
                            testTag = "card_copy_otp_${thread.threadId}"
                        )
                    }

                    // Bank & Amount badges right on Transaction cards
                    val txInfo = thread.latestTransaction
                    if (txInfo != null && thread.category == SmsCategory.TRANSACTIONS) {
                        Spacer(modifier = Modifier.height(10.dp))
                        TransactionBadgesRow(info = txInfo)
                    }
                }
            }
        }
    }
}
