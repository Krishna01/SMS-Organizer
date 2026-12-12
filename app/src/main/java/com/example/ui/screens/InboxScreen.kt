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
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.example.ui.components.OtpCopyPill
import com.example.ui.components.PermissionOnboardingView
import com.example.ui.components.SenderAvatar
import com.example.ui.components.SenderCategoryOverrideDialog
import com.example.ui.components.SenderSelectionTopBar
import com.example.ui.components.TransactionBadgesRow
import com.example.ui.components.formatRelativeTimestamp
import com.example.ui.components.inboxTabIcon
import com.example.ui.theme.LocalSmsSemanticColors
import com.example.ui.theme.TimestampMonoStyle
import com.example.ui.viewmodel.SmsUiState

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
                            selected = tab != InboxTab.SETTINGS && uiState.selectedTab == tab,
                            onClick = {
                                selectedThreadIds = emptySet()
                                if (tab == InboxTab.SETTINGS) {
                                    onOpenSettings()
                                } else {
                                    onSelectTab(tab)
                                }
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
                            InboxTab.entries.forEach { tab ->
                                val unread = uiState.unreadCountByTab[tab] ?: 0
                                NavigationBarItem(
                                    selected = tab != InboxTab.SETTINGS && uiState.selectedTab == tab,
                                    onClick = {
                                        selectedThreadIds = emptySet()
                                        if (tab == InboxTab.SETTINGS) {
                                            onOpenSettings()
                                        } else {
                                            onSelectTab(tab)
                                        }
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
                        InboxTopHeader(
                            searchQuery = uiState.searchQuery,
                            isSearchOpen = showSearchField,
                            onOpenSearch = { isSearchExpanded = true },
                            onCloseSearch = {
                                isSearchExpanded = false
                                onSearchQueryChange("")
                            },
                            onSearchQueryChange = onSearchQueryChange,
                            onOpenStarred = onOpenStarred,
                            onOpenArchived = onOpenArchived,
                            onOpenDeleted = onOpenDeleted,
                            showSearchAction = uiState.hasReadSmsPermission
                        )
                    }

                    val showUnreadToggle = uiState.hasReadSmsPermission &&
                        !isSelectionMode &&
                        (
                            uiState.isSearchActive ||
                                uiState.selectedTab in setOf(
                                    InboxTab.PERSONAL,
                                    InboxTab.TRANSACTIONS,
                                    InboxTab.PROMOTIONS
                                )
                            )

                    if (showUnreadToggle) {
                        val unreadBadgeCount = if (uiState.isSearchActive) {
                            uiState.allThreads.sumOf { it.unreadCount }
                        } else {
                            uiState.unreadCountByTab[uiState.selectedTab] ?: 0
                        }
                        InboxAllUnreadFilterBar(
                            unreadOnly = uiState.unreadOnlyFilter,
                            unreadCount = unreadBadgeCount,
                            onSelectUnreadOnly = onUnreadOnlyFilterChange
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
                                start = 16.dp,
                                end = 16.dp,
                                top = 8.dp,
                                bottom = 96.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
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

                            val isInitialLoading = uiState.isLoading ||
                                (pagedThreads.loadState.refresh is LoadState.Loading && pagedThreads.itemCount == 0 && visibleThreads.isNotEmpty())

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
                                            InboxTab.REMINDERS, InboxTab.SETTINGS -> SmsCategory.PERSONAL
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
private fun InboxAllUnreadFilterBar(
    unreadOnly: Boolean,
    unreadCount: Int,
    onSelectUnreadOnly: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier.testTag("inbox_unread_segmented_toggle")
        ) {
            SegmentedButton(
                selected = !unreadOnly,
                onClick = { onSelectUnreadOnly(false) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                icon = {},
                modifier = Modifier.testTag("inbox_filter_all")
            ) {
                Text(
                    text = "All",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1
                )
            }
            SegmentedButton(
                selected = unreadOnly,
                onClick = { onSelectUnreadOnly(true) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                icon = {},
                modifier = Modifier.testTag("inbox_filter_unread")
            ) {
                val label = if (unreadCount > 0) "Unread ($unreadCount)" else "Unread"
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1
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
            text = "All caught up",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = cs.onSurface
        )
        Text(
            text = "No unread conversations in $tabLabel.",
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant
        )
        TextButton(
            onClick = onShowAll,
            modifier = Modifier.testTag("unread_empty_show_all")
        ) {
            Text("Show all messages")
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
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onOpenStarred: () -> Unit,
    onOpenArchived: () -> Unit,
    onOpenDeleted: () -> Unit,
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
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        if (isSearchOpen && showSearchAction) {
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
                    .fillMaxWidth()
                    .focusRequester(searchFocusRequester)
                    .testTag("search_input")
            )
        } else {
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

                Row(verticalAlignment = Alignment.CenterVertically) {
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
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_starred)) },
                                leadingIcon = { Icon(Icons.Filled.Star, contentDescription = null) },
                                onClick = {
                                    overflowExpanded = false
                                    onOpenStarred()
                                },
                                modifier = Modifier.testTag("menu_item_starred")
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_archived)) },
                                leadingIcon = { Icon(Icons.Filled.Archive, contentDescription = null) },
                                onClick = {
                                    overflowExpanded = false
                                    onOpenArchived()
                                },
                                modifier = Modifier.testTag("menu_item_archived")
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_deleted)) },
                                leadingIcon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null) },
                                onClick = {
                                    overflowExpanded = false
                                    onOpenDeleted()
                                },
                                modifier = Modifier.testTag("menu_item_deleted")
                            )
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

    Card(
        shape = RoundedCornerShape(18.dp),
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
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(cs.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = "Selected",
                            tint = cs.onPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                } else {
                    SenderAvatar(
                        displayName = thread.displayName,
                        category = thread.category
                    )
                }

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
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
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
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isUnread) {
                            Spacer(modifier = Modifier.width(10.dp))
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 22.dp, minHeight = 22.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(cs.primary)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (thread.unreadCount > 99) "99+" else thread.unreadCount.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = cs.onPrimary
                                )
                            }
                        }
                    }

                    if (thread.isPinned || thread.hasOtp || thread.hasStarred || thread.hasReminder) {
                        Spacer(modifier = Modifier.height(6.dp))
                        ConversationStatusBadgesRow(
                            isPinned = thread.isPinned,
                            hasOtp = thread.hasOtp,
                            hasStarred = thread.hasStarred,
                            hasReminder = thread.hasReminder,
                            threadId = thread.threadId
                        )
                    }

                    val otpCode = thread.latestOtp
                    if (!otpCode.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        OtpCopyPill(
                            otpCode = otpCode,
                            onCopy = { onCopyOtp(otpCode) },
                            testTag = "card_copy_otp_${thread.threadId}"
                        )
                    }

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
