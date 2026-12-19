package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import com.example.R
import com.example.data.local.ReminderEntity
import com.example.model.ConversationThread
import com.example.model.InboxTab
import com.example.model.SmsCategory
import com.example.ui.components.CategoryEmptyState
import com.example.ui.components.ConversationStatusBadgesRow
import com.example.ui.components.DefaultSmsSetupBanner
import com.example.ui.components.InlineOtpReminderIcons
import com.example.ui.components.InlineTransactionAmountBadge
import com.example.ui.components.OtpCopyPill
import com.example.ui.components.PermissionOnboardingView
import com.example.ui.components.SenderAvatar
import com.example.ui.components.SenderCategoryOverrideDialog
import com.example.ui.components.SenderSelectionTopBar
import com.example.ui.components.formatRelativeTimestamp
import com.example.ui.components.inboxTabIcon
import com.example.ui.theme.LocalSmsSemanticColors
import com.example.ui.viewmodel.SmsUiState

enum class InboxOverflowMenuItem {
    STARRED,
    ARCHIVED,
    DELETED,
    SETTINGS
}

internal val INBOX_OVERFLOW_MENU_ORDER: List<InboxOverflowMenuItem> = listOf(
    InboxOverflowMenuItem.STARRED,
    InboxOverflowMenuItem.ARCHIVED,
    InboxOverflowMenuItem.DELETED,
    InboxOverflowMenuItem.SETTINGS
)

internal fun shouldShowTopBarUnreadToggle(
    hasReadSmsPermission: Boolean,
    isSelectionMode: Boolean,
    isSearchOpen: Boolean,
    selectedTab: InboxTab
): Boolean = hasReadSmsPermission && !isSelectionMode && (
    isSearchOpen || selectedTab != InboxTab.REMINDERS
)

@Composable
fun InboxScreen(
    uiState: SmsUiState,
    pagedThreads: LazyPagingItems<ConversationThread>,
    snackbarHostState: SnackbarHostState,
    onSelectTab: (InboxTab) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onUnreadOnlyFilterChange: (Boolean) -> Unit,
    onOpenThread: (ConversationThread) -> Unit,
    onCopyOtp: (String, ConversationThread) -> Unit,
    onPinToggleSenders: (List<ConversationThread>) -> Unit,
    onMoveSenders: (List<ConversationThread>, SmsCategory?) -> Unit,
    onArchiveSenders: (List<ConversationThread>) -> Unit,
    onSoftDeleteSenders: (List<ConversationThread>) -> Unit,
    onMuteToggleSenders: (List<ConversationThread>) -> Unit,
    onBlockSenders: (List<ConversationThread>) -> Unit,
    onSetThreadsReadState: (Set<Long>, Boolean) -> Unit,
    onOpenCompose: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenStarred: () -> Unit,
    onOpenArchived: () -> Unit,
    onOpenDeleted: () -> Unit,
    onScanReminders: () -> Unit,
    onMarkReminderCompleted: (ReminderEntity, Boolean) -> Unit,
    onSnoozeReminder: (ReminderEntity, Long) -> Unit,
    onIgnoreReminder: (ReminderEntity) -> Unit,
    onOpenReminderSourceThread: (Long, String) -> Unit,
    onRequestPermissions: () -> Unit,
    onRequestDefaultSms: () -> Unit,
    onDismissDefaultBanner: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var selectedThreadIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var pendingBlockThreads by remember { mutableStateOf<List<ConversationThread>>(emptyList()) }
    var pendingMoveThreads by remember { mutableStateOf<List<ConversationThread>>(emptyList()) }
    var isSearchExpanded by rememberSaveable { mutableStateOf(false) }
    val showSearchField = isSearchExpanded || uiState.searchQuery.isNotBlank()
    val isSelectionMode = selectedThreadIds.isNotEmpty()

    BackHandler(enabled = isSelectionMode) {
        selectedThreadIds = emptySet()
    }
    BackHandler(enabled = !isSelectionMode && showSearchField) {
        isSearchExpanded = false
        onSearchQueryChange("")
    }

    val visibleThreads = uiState.visibleThreads
    val selectedThreads = remember(selectedThreadIds, visibleThreads) {
        visibleThreads.filter { it.threadId in selectedThreadIds }
    }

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
                    InboxTab.entries.forEach { tab ->
                        val unread = uiState.unreadCountByTab[tab] ?: 0
                        NavigationRailItem(
                            selected = uiState.selectedTab == tab,
                            onClick = {
                                selectedThreadIds = emptySet()
                                onSelectTab(tab)
                            },
                            icon = { InboxTabBadgeIcon(tab = tab, badgeCount = unread) },
                            label = { Text(tab.label, maxLines = 1) },
                            modifier = Modifier.testTag("tab_${tab.name.lowercase()}")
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
                    if (uiState.hasReadSmsPermission &&
                        uiState.selectedTab != InboxTab.REMINDERS &&
                        !isSelectionMode
                    ) {
                        SmallFloatingActionButton(
                            onClick = onOpenCompose,
                            shape = CircleShape,
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("compose_fab")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = stringResource(R.string.new_message),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            InboxTab.entries.forEach { tab ->
                                val unread = uiState.unreadCountByTab[tab] ?: 0
                                NavigationBarItem(
                                    selected = uiState.selectedTab == tab,
                                    onClick = {
                                        selectedThreadIds = emptySet()
                                        onSelectTab(tab)
                                    },
                                    icon = { InboxTabBadgeIcon(tab = tab, badgeCount = unread) },
                                    label = {
                                        Text(
                                            text = tab.label,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    modifier = Modifier.testTag("tab_${tab.name.lowercase()}")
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
                    if (isSelectionMode) {
                        val pinnableSelection = selectedThreads.filter {
                            it.category == SmsCategory.PERSONAL || it.category == SmsCategory.TRANSACTIONS
                        }
                        SenderSelectionTopBar(
                            selectedCount = selectedThreads.size,
                            allPinned = pinnableSelection.isNotEmpty() && pinnableSelection.all { it.isPinned },
                            allMuted = selectedThreads.isNotEmpty() && selectedThreads.all { it.isMuted },
                            anyUnread = selectedThreads.any { it.unreadCount > 0 },
                            showPinAction = pinnableSelection.isNotEmpty(),
                            onClearSelection = { selectedThreadIds = emptySet() },
                            onPinToggle = {
                                onPinToggleSenders(pinnableSelection)
                                selectedThreadIds = emptySet()
                            },
                            onMoveTo = {
                                pendingMoveThreads = selectedThreads
                                selectedThreadIds = emptySet()
                            },
                            onArchive = {
                                onArchiveSenders(selectedThreads)
                                selectedThreadIds = emptySet()
                            },
                            onDelete = {
                                onSoftDeleteSenders(selectedThreads)
                                selectedThreadIds = emptySet()
                            },
                            onMuteToggle = {
                                onMuteToggleSenders(selectedThreads)
                                selectedThreadIds = emptySet()
                            },
                            onBlock = {
                                pendingBlockThreads = selectedThreads
                                selectedThreadIds = emptySet()
                            },
                            onReadToggle = {
                                val markAsRead = selectedThreads.any { it.unreadCount > 0 }
                                onSetThreadsReadState(selectedThreadIds, markAsRead)
                                selectedThreadIds = emptySet()
                            },
                            onSelectAll = {
                                selectedThreadIds = visibleThreads.map { it.threadId }.toSet()
                            }
                        )
                    } else {
                        val showUnreadToggle = shouldShowTopBarUnreadToggle(
                            hasReadSmsPermission = uiState.hasReadSmsPermission,
                            isSelectionMode = false,
                            isSearchOpen = showSearchField,
                            selectedTab = uiState.selectedTab
                        )
                        InboxTopHeader(
                            searchQuery = uiState.searchQuery,
                            isSearchOpen = showSearchField,
                            unreadOnly = uiState.unreadOnlyFilter,
                            showUnreadToggle = showUnreadToggle,
                            onToggleUnreadOnly = { onUnreadOnlyFilterChange(!uiState.unreadOnlyFilter) },
                            onOpenSearch = { isSearchExpanded = true },
                            onCloseSearch = {
                                isSearchExpanded = false
                                onSearchQueryChange("")
                            },
                            onSearchQueryChange = onSearchQueryChange,
                            onOpenStarred = onOpenStarred,
                            onOpenArchived = onOpenArchived,
                            onOpenDeleted = onOpenDeleted,
                            onOpenSettings = onOpenSettings,
                            showSearchAction = uiState.hasReadSmsPermission
                        )
                    }

                    if (!uiState.hasReadSmsPermission) {
                        PermissionOnboardingView(
                            isDefaultSmsApp = uiState.isDefaultSmsApp,
                            onGrantPermissions = onRequestPermissions,
                            onSetDefaultSms = onRequestDefaultSms
                        )
                    } else if (uiState.selectedTab == InboxTab.REMINDERS && !uiState.isSearchActive) {
                        RemindersTabContent(
                            reminders = uiState.reminders,
                            isScanning = uiState.isScanningReminders,
                            onScanSms = onScanReminders,
                            onMarkCompleted = onMarkReminderCompleted,
                            onSnooze = onSnoozeReminder,
                            onIgnore = onIgnoreReminder,
                            onOpenSourceThread = onOpenReminderSourceThread,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 12.dp,
                                end = 12.dp,
                                top = 4.dp,
                                bottom = 88.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (!uiState.isDefaultSmsApp && !uiState.bannerDismissed && !isSelectionMode) {
                                item(key = "default_banner") {
                                    DefaultSmsSetupBanner(
                                        onSetDefaultClick = onRequestDefaultSms,
                                        onDismiss = onDismissDefaultBanner
                                    )
                                }
                            }

                            if (uiState.isSearchActive) {
                                item(key = "search_summary") {
                                    val unreadPrefix = if (uiState.unreadOnlyFilter) "unread " else ""
                                    Text(
                                        text = "${visibleThreads.size} ${unreadPrefix}matching conversation${if (visibleThreads.size == 1) "" else "s"} across all categories",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                            .testTag("search_results_summary")
                                    )
                                }
                            }

                            val isInitialLoading = uiState.isLoading && visibleThreads.isEmpty()
                            val isPagingFirstFrame = !uiState.isLoading &&
                                visibleThreads.isNotEmpty() &&
                                pagedThreads.itemCount == 0 &&
                                pagedThreads.loadState.refresh is LoadState.Loading

                            if (isInitialLoading) {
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
                            } else if (isPagingFirstFrame) {
                                // Cached rows are ready; wait for first Paging emission without spinner or empty flash
                            } else if (visibleThreads.isEmpty()) {
                                item(key = "empty") {
                                    if (uiState.unreadOnlyFilter) {
                                        UnreadEmptyState(
                                            tabLabel = if (uiState.isSearchActive) {
                                                "results for \"${uiState.searchQuery.trim()}\""
                                            } else {
                                                uiState.selectedTab.label
                                            },
                                            onShowAll = { onUnreadOnlyFilterChange(false) }
                                        )
                                    } else {
                                        val emptyCategory = when (uiState.selectedTab) {
                                            InboxTab.PERSONAL -> SmsCategory.PERSONAL
                                            InboxTab.TRANSACTIONS -> SmsCategory.TRANSACTIONS
                                            InboxTab.PROMOTIONS -> SmsCategory.PROMOTIONS
                                            InboxTab.REMINDERS -> SmsCategory.PERSONAL
                                        }
                                        CategoryEmptyState(
                                            category = emptyCategory,
                                            searchQuery = uiState.searchQuery
                                        )
                                    }
                                }
                            } else {
                                items(
                                    count = pagedThreads.itemCount,
                                    key = pagedThreads.itemKey { it.threadId }
                                ) { index ->
                                    val thread = pagedThreads[index] ?: return@items
                                    val isSelected = thread.threadId in selectedThreadIds
                                    ConversationCard(
                                        thread = thread,
                                        isSelected = isSelected,
                                        showCategoryBadge = uiState.isSearchActive,
                                        onClick = {
                                            if (isSelectionMode) {
                                                selectedThreadIds = if (isSelected) {
                                                    selectedThreadIds - thread.threadId
                                                } else {
                                                    selectedThreadIds + thread.threadId
                                                }
                                            } else {
                                                onOpenThread(thread)
                                            }
                                        },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            selectedThreadIds = if (isSelected) {
                                                selectedThreadIds - thread.threadId
                                            } else {
                                                selectedThreadIds + thread.threadId
                                            }
                                        },
                                        onCopyOtp = { otp -> onCopyOtp(otp, thread) }
                                    )
                                }

                                if (pagedThreads.loadState.append is LoadState.Loading) {
                                    item(key = "paging_append_loader") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 14.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (pendingBlockThreads.isNotEmpty()) {
        val count = pendingBlockThreads.size
        val titleText = if (count == 1) {
            "Block ${pendingBlockThreads.first().displayName}?"
        } else {
            "Block $count senders?"
        }
        AlertDialog(
            onDismissRequest = { pendingBlockThreads = emptyList() },
            title = { Text(titleText) },
            text = {
                Text("Messages from blocked senders are hidden from your inbox and moved to Blocked. Future messages will arrive silently with no notification.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val toBlock = pendingBlockThreads
                        pendingBlockThreads = emptyList()
                        onBlockSenders(toBlock)
                    }
                ) {
                    Text("Block", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingBlockThreads = emptyList() }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (pendingMoveThreads.isNotEmpty()) {
        val count = pendingMoveThreads.size
        val single = pendingMoveThreads.singleOrNull()
        val distinctCategories = pendingMoveThreads.map { it.category }.distinct()
        val sharedCategory = distinctCategories.singleOrNull()
        SenderCategoryOverrideDialog(
            senderDisplayName = single?.displayName.orEmpty(),
            currentCategory = sharedCategory,
            isManualOverride = pendingMoveThreads.any { it.isManualOverride },
            titleOverride = if (single != null) "Move \"${single.displayName}\"" else "Move $count senders",
            subtitleOverride = if (single != null) {
                "Choose which tab future and existing messages from this sender appear in:"
            } else {
                "Choose which tab future and existing messages from these $count senders appear in:"
            },
            onSelectCategory = { cat ->
                val targets = pendingMoveThreads
                pendingMoveThreads = emptyList()
                onMoveSenders(targets, cat)
            },
            onResetAuto = {
                val targets = pendingMoveThreads
                pendingMoveThreads = emptyList()
                onMoveSenders(targets, null)
            },
            onDismiss = { pendingMoveThreads = emptyList() }
        )
    }
}

@Composable
private fun TopBarUnreadToggle(
    unreadOnly: Boolean,
    onToggle: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val semantics = LocalSmsSemanticColors.current
    val accessibilityLabel = if (unreadOnly) {
        "Showing unread messages only. Tap to show all"
    } else {
        "Filter unread messages"
    }

    IconButton(
        onClick = onToggle,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .semantics {
                selected = unreadOnly
                contentDescription = accessibilityLabel
            }
            .testTag("inbox_filter_unread")
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = if (unreadOnly) cs.primaryContainer else cs.surfaceContainerLow,
            border = BorderStroke(
                width = 1.dp,
                color = if (unreadOnly) cs.primary.copy(alpha = 0.45f) else semantics.cardBorder
            ),
            modifier = Modifier.size(width = 36.dp, height = 32.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (unreadOnly) {
                        Icons.Filled.MarkEmailUnread
                    } else {
                        Icons.Outlined.MarkEmailUnread
                    },
                    contentDescription = null,
                    tint = if (unreadOnly) cs.onPrimaryContainer else cs.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun UnreadEmptyState(
    tabLabel: String,
    onShowAll: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "No unread messages",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = cs.onSurface
        )
        Text(
            text = "All conversations in $tabLabel are read.",
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant
        )
        TextButton(
            onClick = onShowAll,
            modifier = Modifier.testTag("unread_empty_show_all")
        ) {
            Text("Show all")
        }
    }
}

@Composable
private fun InboxTabBadgeIcon(tab: InboxTab, badgeCount: Int) {
    BadgedBox(
        badge = {
            if (badgeCount > 0) {
                Badge {
                    Text(if (badgeCount > 99) "99+" else badgeCount.toString())
                }
            }
        }
    ) {
        Icon(
            imageVector = inboxTabIcon(tab),
            contentDescription = tab.label
        )
    }
}

@Composable
private fun InboxTopHeader(
    searchQuery: String,
    isSearchOpen: Boolean,
    unreadOnly: Boolean,
    showUnreadToggle: Boolean,
    onToggleUnreadOnly: () -> Unit,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onOpenStarred: () -> Unit,
    onOpenArchived: () -> Unit,
    onOpenDeleted: () -> Unit,
    onOpenSettings: () -> Unit,
    showSearchAction: Boolean
) {
    val cs = MaterialTheme.colorScheme
    val semantics = LocalSmsSemanticColors.current
    var overflowExpanded by remember { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(isSearchOpen) {
        if (isSearchOpen) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        if (isSearchOpen && showSearchAction) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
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
                        IconButton(
                            onClick = onCloseSearch,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("close_search_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Close search",
                                tint = cs.onSurfaceVariant
                            )
                        }
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { onSearchQueryChange("") },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("clear_search_button")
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
                        .weight(1f)
                        .focusRequester(searchFocusRequester)
                        .testTag("search_input")
                )
                if (showUnreadToggle) {
                    TopBarUnreadToggle(
                        unreadOnly = unreadOnly,
                        onToggle = onToggleUnreadOnly
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                        color = cs.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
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
                                color = semantics.onPrivacyBadgeContainer,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showUnreadToggle) {
                        TopBarUnreadToggle(
                            unreadOnly = unreadOnly,
                            onToggle = onToggleUnreadOnly
                        )
                    }

                    if (showSearchAction) {
                        IconButton(
                            onClick = onOpenSearch,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("inbox_search_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = "Search messages",
                                tint = cs.onSurfaceVariant
                            )
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { overflowExpanded = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("inbox_overflow_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = stringResource(R.string.more_options),
                                tint = cs.onSurfaceVariant
                            )
                        }
                        DropdownMenu(
                            expanded = overflowExpanded,
                            onDismissRequest = { overflowExpanded = false },
                            modifier = Modifier.testTag("inbox_overflow_menu")
                        ) {
                            INBOX_OVERFLOW_MENU_ORDER.forEach { item ->
                                if (item == InboxOverflowMenuItem.SETTINGS) {
                                    HorizontalDivider()
                                }
                                when (item) {
                                    InboxOverflowMenuItem.STARRED -> DropdownMenuItem(
                                        text = { Text(stringResource(R.string.menu_starred)) },
                                        leadingIcon = { Icon(Icons.Filled.Star, contentDescription = null) },
                                        onClick = {
                                            overflowExpanded = false
                                            onOpenStarred()
                                        },
                                        modifier = Modifier.testTag("menu_item_starred")
                                    )
                                    InboxOverflowMenuItem.ARCHIVED -> DropdownMenuItem(
                                        text = { Text(stringResource(R.string.menu_archived)) },
                                        leadingIcon = { Icon(Icons.Filled.Archive, contentDescription = null) },
                                        onClick = {
                                            overflowExpanded = false
                                            onOpenArchived()
                                        },
                                        modifier = Modifier.testTag("menu_item_archived")
                                    )
                                    InboxOverflowMenuItem.DELETED -> DropdownMenuItem(
                                        text = { Text(stringResource(R.string.menu_deleted)) },
                                        leadingIcon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null) },
                                        onClick = {
                                            overflowExpanded = false
                                            onOpenDeleted()
                                        },
                                        modifier = Modifier.testTag("menu_item_deleted")
                                    )
                                    InboxOverflowMenuItem.SETTINGS -> DropdownMenuItem(
                                        text = { Text(stringResource(R.string.menu_settings)) },
                                        leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                                        onClick = {
                                            overflowExpanded = false
                                            onOpenSettings()
                                        },
                                        modifier = Modifier.testTag("menu_item_settings")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationCard(
    thread: ConversationThread,
    isSelected: Boolean,
    showCategoryBadge: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onCopyOtp: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val semantics = LocalSmsSemanticColors.current
    val isUnread = thread.unreadCount > 0
    val txInfo = thread.latestTransaction
    val hasTxSummaryLine = txInfo != null && thread.category == SmsCategory.TRANSACTIONS

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = when {
                isSelected -> cs.primaryContainer.copy(alpha = 0.55f)
                isUnread -> cs.surface
                else -> cs.surfaceContainerLow
            }
        ),
        border = BorderStroke(
            width = when {
                isSelected -> 2.dp
                isUnread || thread.isPinned -> 1.2.dp
                else -> 1.dp
            },
            color = when {
                isSelected -> cs.primary
                isUnread -> cs.primary.copy(alpha = 0.35f)
                thread.isPinned -> cs.primary.copy(alpha = 0.25f)
                else -> semantics.cardBorder
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 58.dp)
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("conversation_card_${thread.threadId}")
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(cs.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = "Selected",
                            tint = cs.onPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else {
                    SenderAvatar(
                        displayName = thread.displayName,
                        category = thread.category,
                        size = 40.dp
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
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
                            if (thread.isMuted) {
                                Icon(
                                    imageVector = Icons.Filled.NotificationsOff,
                                    contentDescription = "Muted",
                                    tint = cs.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            if (hasTxSummaryLine && txInfo != null) {
                                InlineTransactionAmountBadge(
                                    info = txInfo,
                                    threadId = thread.threadId
                                )
                            }
                            if (thread.hasOtp || thread.hasReminder) {
                                InlineOtpReminderIcons(
                                    hasOtp = thread.hasOtp,
                                    hasReminder = thread.hasReminder,
                                    threadId = thread.threadId
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = formatRelativeTimestamp(thread.timestamp),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                lineHeight = 13.sp,
                                letterSpacing = (-0.1).sp,
                                fontFeatureSettings = "tnum"
                            ),
                            color = if (isUnread) cs.primary else cs.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = thread.latestSnippet,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (isUnread) FontWeight.Medium else FontWeight.Normal,
                            color = if (isUnread) cs.onSurface else cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isUnread) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(cs.primary)
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (thread.unreadCount > 99) "99+" else thread.unreadCount.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = cs.onPrimary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    if (thread.isPinned || thread.hasStarred || showCategoryBadge) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (thread.isPinned || thread.hasStarred) {
                                ConversationStatusBadgesRow(
                                    isPinned = thread.isPinned,
                                    hasOtp = false,
                                    hasStarred = thread.hasStarred,
                                    hasReminder = false,
                                    threadId = thread.threadId
                                )
                            }
                            if (showCategoryBadge) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = cs.surfaceContainerHigh
                                ) {
                                    Text(
                                        text = thread.category.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }

                    val otpCode = thread.latestOtp
                    if (!otpCode.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        OtpCopyPill(
                            otpCode = otpCode,
                            onCopy = { onCopyOtp(otpCode) },
                            testTag = "card_copy_otp_${thread.threadId}"
                        )
                    }
                }
            }
        }
    }
}
