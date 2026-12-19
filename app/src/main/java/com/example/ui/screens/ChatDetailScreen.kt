package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.telephony.SmsMessage
import androidx.activity.compose.BackHandler
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.example.R
import com.example.model.SmsCategory
import com.example.model.SmsDeliveryStatus
import com.example.model.SmsMessageItem
import com.example.ui.components.MessageDetailsDialog
import com.example.ui.components.MessageSelectionTopBar
import com.example.ui.components.MessageStatusBadgesRow
import com.example.ui.components.OtpCopyPill
import com.example.ui.components.SenderAvatar
import com.example.ui.components.SenderCategoryOverrideDialog
import com.example.ui.components.TransactionBadgesRow
import com.example.ui.components.formatBubbleTime
import com.example.ui.components.formatChatDateDivider
import com.example.ui.theme.LocalSmsSemanticColors
import com.example.ui.theme.TimestampMonoStyle
import com.example.ui.viewmodel.ActiveChatState
import com.example.ui.viewmodel.PendingManualReminderDraft
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatDetailScreen(
    chatState: ActiveChatState,
    initialDraft: String,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onSendMessage: (String) -> Unit,
    onRetryMessage: (SmsMessageItem) -> Unit,
    onCopyOtp: (SmsMessageItem) -> Unit,
    onSoftDeleteMessages: (List<SmsMessageItem>) -> Unit,
    onCopyMessagesText: (List<SmsMessageItem>) -> Unit,
    onToggleStarMessages: (List<SmsMessageItem>) -> Unit,
    onArchiveMessages: (List<SmsMessageItem>) -> Unit,
    onAddReminderFromMessage: (SmsMessageItem) -> Unit,
    pendingManualReminder: PendingManualReminderDraft?,
    onConfirmManualReminder: (PendingManualReminderDraft, String, Long) -> Unit,
    onDismissManualReminder: () -> Unit,
    onForwardMessage: (String) -> Unit,
    onTogglePinSender: () -> Unit,
    onToggleMuteSender: () -> Unit,
    onBlockSender: () -> Unit,
    onSetSenderOverride: (SmsCategory?) -> Unit,
    onDeleteThread: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val cs = MaterialTheme.colorScheme
    val semantics = LocalSmsSemanticColors.current

    var draft by rememberSaveable(chatState.address, initialDraft) { mutableStateOf(initialDraft) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showOverrideDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showBlockConfirm by remember { mutableStateOf(false) }
    var selectedMessageIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var detailsMessage by remember { mutableStateOf<SmsMessageItem?>(null) }

    val isSelectionMode = selectedMessageIds.isNotEmpty()
    val selectedMessages = remember(selectedMessageIds, chatState.messages) {
        chatState.messages.filter { it.id in selectedMessageIds }
    }
    val otpInSelection = remember(selectedMessages) {
        selectedMessages.firstOrNull { !it.extractedOtp.isNullOrBlank() }
    }

    BackHandler(enabled = isSelectionMode) {
        selectedMessageIds = emptySet()
    }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val reversedMessages = remember(chatState.messages) { chatState.messages.asReversed() }
    val isScrolledUp by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 120
        }
    }
    val isNearBottom by remember {
        derivedStateOf { listState.firstVisibleItemIndex <= 1 }
    }

    var lastSeenLatestId by remember(chatState.threadId, chatState.address) {
        mutableStateOf<Long?>(null)
    }
    var pendingScrollOnSend by remember(chatState.threadId, chatState.address) {
        mutableStateOf(false)
    }
    var unreadArrivedWhileScrolledUp by remember(chatState.threadId, chatState.address) {
        mutableIntStateOf(0)
    }

    LaunchedEffect(isScrolledUp) {
        if (!isScrolledUp) {
            unreadArrivedWhileScrolledUp = 0
        }
    }

    LaunchedEffect(reversedMessages.firstOrNull()?.id, pendingScrollOnSend) {
        val newest = reversedMessages.firstOrNull() ?: return@LaunchedEffect
        val prevLatestId = lastSeenLatestId
        if (prevLatestId == null) {
            // Initial load: reverseLayout=true anchors index 0 (newest) at the bottom with no animation
            lastSeenLatestId = newest.id
            if (pendingScrollOnSend) {
                pendingScrollOnSend = false
            }
            return@LaunchedEffect
        }
        if (newest.id != prevLatestId) {
            val prevIndex = reversedMessages.indexOfFirst { it.id == prevLatestId }
            val arrivedCount = if (prevIndex > 0) prevIndex else 1
            lastSeenLatestId = newest.id
            if (pendingScrollOnSend || isNearBottom || !newest.isIncoming) {
                pendingScrollOnSend = false
                unreadArrivedWhileScrolledUp = 0
                listState.animateScrollToItem(0)
            } else {
                unreadArrivedWhileScrolledUp += arrivedCount
            }
        } else if (pendingScrollOnSend) {
            pendingScrollOnSend = false
            unreadArrivedWhileScrolledUp = 0
            listState.animateScrollToItem(0)
        }
    }

    Scaffold(
        containerColor = cs.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            if (isSelectionMode) {
                MessageSelectionTopBar(
                    selectedCount = selectedMessages.size,
                    allStarred = selectedMessages.isNotEmpty() && selectedMessages.all { it.isStarred },
                    otpMessage = otpInSelection,
                    showDetailsAction = selectedMessages.size == 1,
                    onClearSelection = { selectedMessageIds = emptySet() },
                    onDelete = {
                        onSoftDeleteMessages(selectedMessages)
                        selectedMessageIds = emptySet()
                    },
                    onCopy = {
                        onCopyMessagesText(selectedMessages)
                        selectedMessageIds = emptySet()
                    },
                    onStarToggle = {
                        onToggleStarMessages(selectedMessages)
                        selectedMessageIds = emptySet()
                    },
                    onMoveTo = {
                        selectedMessageIds = emptySet()
                        showOverrideDialog = true
                    },
                    onAddReminder = {
                        selectedMessages.firstOrNull()?.let(onAddReminderFromMessage)
                        selectedMessageIds = emptySet()
                    },
                    onArchive = {
                        onArchiveMessages(selectedMessages)
                        selectedMessageIds = emptySet()
                    },
                    onForward = {
                        val forwardText = selectedMessages.sortedBy { it.timestamp }.joinToString("\n\n") { it.body }
                        selectedMessageIds = emptySet()
                        onForwardMessage(forwardText)
                    },
                    onMessageDetails = {
                        detailsMessage = selectedMessages.firstOrNull()
                        selectedMessageIds = emptySet()
                    },
                    onCopyOtp = { otpMsg ->
                        onCopyOtp(otpMsg)
                        selectedMessageIds = emptySet()
                    },
                    onBlockSender = {
                        selectedMessageIds = emptySet()
                        showBlockConfirm = true
                    }
                )
            } else {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = cs.surface,
                        scrolledContainerColor = cs.surfaceContainer
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testTag("chat_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.navigate_back)
                            )
                        }
                    },
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SenderAvatar(
                                displayName = chatState.displayName.ifBlank { chatState.address },
                                category = chatState.category,
                                size = 38.dp
                            )
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = chatState.displayName.ifBlank { chatState.address },
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (chatState.isPinned) {
                                        Icon(
                                            imageVector = Icons.Filled.PushPin,
                                            contentDescription = stringResource(R.string.badge_pinned),
                                            tint = cs.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    if (chatState.isMuted) {
                                        Icon(
                                            imageVector = Icons.Filled.NotificationsOff,
                                            contentDescription = "Muted",
                                            tint = cs.onSurfaceVariant,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (chatState.isSavedContact && chatState.address != chatState.displayName) {
                                        Text(
                                            text = chatState.address,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Surface(
                                        onClick = { showOverrideDialog = true },
                                        shape = RoundedCornerShape(6.dp),
                                        color = cs.surfaceContainerHigh,
                                        modifier = Modifier.testTag("chat_category_chip")
                                    ) {
                                        Text(
                                            text = chatState.category.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.primary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    },
                    actions = {
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.testTag("chat_more_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MoreVert,
                                    contentDescription = stringResource(R.string.more_options)
                                )
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                if (chatState.category == SmsCategory.PERSONAL || chatState.category == SmsCategory.TRANSACTIONS) {
                                    DropdownMenuItem(
                                        text = { Text(if (chatState.isPinned) "Unpin sender" else "Pin sender") },
                                        leadingIcon = { Icon(Icons.Filled.PushPin, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            onTogglePinSender()
                                        },
                                        modifier = Modifier.testTag("chat_menu_pin")
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(if (chatState.isMuted) "Unmute notifications" else "Mute notifications") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (chatState.isMuted) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsOff,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onToggleMuteSender()
                                    },
                                    modifier = Modifier.testTag("chat_menu_mute")
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.move_category)) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        showOverrideDialog = true
                                    }
                                )
                                if (chatState.address.any { it.isDigit() }) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.dial_contact)) },
                                        leadingIcon = { Icon(Icons.Filled.Call, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            val dialIntent = Intent(
                                                Intent.ACTION_DIAL,
                                                Uri.parse("tel:${Uri.encode(chatState.address)}")
                                            )
                                            runCatching { context.startActivity(dialIntent) }
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Block sender",
                                            color = cs.error
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.Block,
                                            contentDescription = null,
                                            tint = cs.error
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        showBlockConfirm = true
                                    },
                                    modifier = Modifier.testTag("chat_menu_block")
                                )
                                if (chatState.threadId > 0L) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = stringResource(R.string.delete_thread),
                                                color = cs.error
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Filled.DeleteOutline,
                                                contentDescription = null,
                                                tint = cs.error
                                            )
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            showDeleteConfirm = true
                                        }
                                    )
                                }
                            }
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            if (chatState.isMuted) {
                Surface(
                    color = cs.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chat_muted_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsOff,
                                contentDescription = null,
                                tint = cs.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Notifications muted for this sender",
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onSurfaceVariant
                            )
                        }
                        TextButton(
                            onClick = onToggleMuteSender,
                            modifier = Modifier.testTag("chat_banner_unmute")
                        ) {
                            Text("Unmute")
                        }
                    }
                }
            }
            if (chatState.isLoading) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    LazyColumn(
                        state = listState,
                        reverseLayout = true,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 14.dp,
                            end = 14.dp,
                            top = 12.dp,
                            bottom = 12.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (reversedMessages.isEmpty()) {
                            item(key = "empty_chat") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 48.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Start your conversation with ${chatState.displayName.ifBlank { chatState.address }}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = cs.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            itemsIndexed(
                                items = reversedMessages,
                                key = { _, msg -> msg.id }
                            ) { index, message ->
                                val currentDateLabel = formatChatDateDivider(message.timestamp)
                                val olderMessage = reversedMessages.getOrNull(index + 1)
                                val olderDateLabel = olderMessage?.let { formatChatDateDivider(it.timestamp) }
                                val showDateDivider = currentDateLabel != olderDateLabel
                                val isSelected = message.id in selectedMessageIds

                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (showDateDivider) {
                                        DateDividerPill(label = currentDateLabel)
                                    }
                                    MessageBubbleItem(
                                        message = message,
                                        isSelected = isSelected,
                                        onClick = {
                                            if (isSelectionMode) {
                                                selectedMessageIds = if (isSelected) {
                                                    selectedMessageIds - message.id
                                                } else {
                                                    selectedMessageIds + message.id
                                                }
                                            } else if (message.deliveryStatus == SmsDeliveryStatus.FAILED) {
                                                onRetryMessage(message)
                                            }
                                        },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            selectedMessageIds = if (isSelected) {
                                                selectedMessageIds - message.id
                                            } else {
                                                selectedMessageIds + message.id
                                            }
                                        },
                                        onCopyOtp = { onCopyOtp(message) },
                                        onRetry = { onRetryMessage(message) }
                                    )
                                }
                            }
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = isScrolledUp && reversedMessages.isNotEmpty(),
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 12.dp, bottom = 12.dp)
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            SmallFloatingActionButton(
                                onClick = {
                                    unreadArrivedWhileScrolledUp = 0
                                    coroutineScope.launch {
                                        listState.animateScrollToItem(0)
                                    }
                                },
                                shape = CircleShape,
                                containerColor = cs.surfaceContainerHigh,
                                contentColor = cs.primary,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("chat_scroll_to_bottom_fab")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowDown,
                                    contentDescription = stringResource(R.string.chat_scroll_to_bottom),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            if (unreadArrivedWhileScrolledUp > 0) {
                                Box(
                                    modifier = Modifier
                                        .offset(x = 2.dp, y = (-2).dp)
                                        .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
                                        .clip(CircleShape)
                                        .background(cs.primary)
                                        .padding(horizontal = 4.dp)
                                        .testTag("chat_scroll_to_bottom_badge"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (unreadArrivedWhileScrolledUp > 9) "9+" else unreadArrivedWhileScrolledUp.toString(),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            lineHeight = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = cs.onPrimary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Surface(
                color = cs.surface,
                tonalElevation = 3.dp,
                border = BorderStroke(1.dp, semantics.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    val segmentHint = remember(draft) {
                        if (draft.isEmpty()) "" else {
                            val calc = runCatching { SmsMessage.calculateLength(draft, false) }.getOrNull()
                            if (calc != null && calc.size >= 3) {
                                val segments = calc[0]
                                val remaining = calc[2]
                                if (segments > 1) "$remaining left · $segments SMS" else "${draft.length}/160 · 1 SMS"
                            } else {
                                "${draft.length} chars"
                            }
                        }
                    }
                    if (segmentHint.isNotEmpty()) {
                        Text(
                            text = segmentHint,
                            style = TimestampMonoStyle,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier
                                .align(Alignment.End)
                                .padding(end = 6.dp, bottom = 4.dp)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            placeholder = {
                                Text(stringResource(R.string.message_input_placeholder))
                            },
                            maxLines = 5,
                            shape = RoundedCornerShape(22.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = cs.surfaceContainerLow,
                                unfocusedContainerColor = cs.surfaceContainerLow,
                                unfocusedBorderColor = semantics.cardBorder,
                                focusedBorderColor = cs.primary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chat_message_input")
                        )

                        FilledIconButton(
                            onClick = {
                                val textToSend = draft.trim()
                                if (textToSend.isNotEmpty()) {
                                    pendingScrollOnSend = true
                                    onSendMessage(textToSend)
                                    draft = ""
                                }
                            },
                            enabled = draft.isNotBlank() && !chatState.isSending,
                            shape = CircleShape,
                            modifier = Modifier
                                .size(50.dp)
                                .testTag("chat_send_button")
                        ) {
                            if (chatState.isSending) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = cs.onPrimary
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = stringResource(R.string.send_message)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showOverrideDialog) {
        SenderCategoryOverrideDialog(
            senderDisplayName = chatState.displayName.ifBlank { chatState.address },
            currentCategory = chatState.category,
            isManualOverride = chatState.isManualOverride,
            onSelectCategory = { cat -> onSetSenderOverride(cat) },
            onResetAuto = { onSetSenderOverride(null) },
            onDismiss = { showOverrideDialog = false }
        )
    }

    detailsMessage?.let { msg ->
        MessageDetailsDialog(
            message = msg,
            senderDisplayName = chatState.displayName.ifBlank { chatState.address },
            onDismiss = { detailsMessage = null }
        )
    }

    if (showBlockConfirm) {
        val targetName = chatState.displayName.ifBlank { chatState.address }
        AlertDialog(
            onDismissRequest = { showBlockConfirm = false },
            title = { Text("Block $targetName?") },
            text = {
                Text("All messages from $targetName will be hidden from your inbox and moved to Blocked. Future messages will arrive silently with no notification.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBlockConfirm = false
                        onBlockSender()
                    }
                ) {
                    Text("Block", color = cs.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBlockConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (pendingManualReminder != null) {
        ManualReminderPickerDialog(
            draft = pendingManualReminder,
            onDismiss = onDismissManualReminder,
            onConfirm = { customTitle, dueMillis ->
                onConfirmManualReminder(pendingManualReminder, customTitle, dueMillis)
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Move conversation to Deleted?") },
            text = {
                Text("Messages in this conversation with ${chatState.displayName} will be moved to Deleted and can be restored anytime.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteThread()
                    }
                ) {
                    Text("Delete", color = cs.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun DateDividerPill(label: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubbleItem(
    message: SmsMessageItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onCopyOtp: () -> Unit,
    onRetry: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val semantics = LocalSmsSemanticColors.current
    val isOutgoing = !message.isIncoming

    val bubbleBg = if (isOutgoing) semantics.outgoingBubble else semantics.incomingBubble
    val bubbleFg = if (isOutgoing) semantics.onOutgoingBubble else semantics.onIncomingBubble
    val bubbleShape = if (isOutgoing) {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 4.dp)
    } else {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 4.dp, bottomEnd = 18.dp)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (isSelected) cs.primaryContainer.copy(alpha = 0.45f)
                else androidx.compose.ui.graphics.Color.Transparent
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 4.dp, vertical = 3.dp),
        horizontalAlignment = if (isOutgoing) Alignment.End else Alignment.Start
    ) {
        Surface(
            shape = bubbleShape,
            color = bubbleBg,
            border = when {
                isSelected -> BorderStroke(2.dp, cs.primary)
                !isOutgoing -> BorderStroke(1.dp, semantics.cardBorder)
                else -> null
            },
            modifier = Modifier
                .widthIn(max = 320.dp)
                .testTag("message_bubble_${message.id}")
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                if (!isOutgoing && message.transactionInfo != null) {
                    TransactionBadgesRow(info = message.transactionInfo)
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Text(
                    text = message.body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = bubbleFg
                )

                if (!isOutgoing && !message.extractedOtp.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OtpCopyPill(
                        otpCode = message.extractedOtp,
                        onCopy = onCopyOtp,
                        testTag = "bubble_copy_otp_${message.id}"
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    MessageStatusBadgesRow(
                        hasOtp = message.hasOtp,
                        isStarred = message.isStarred,
                        hasReminder = message.hasReminder,
                        messageId = message.id,
                        isOnOutgoingBubble = isOutgoing
                    )
                    Text(
                        text = formatBubbleTime(message.timestamp),
                        style = TimestampMonoStyle,
                        color = bubbleFg.copy(alpha = 0.72f)
                    )
                    if (isOutgoing) {
                        DeliveryStatusBadge(
                            status = message.deliveryStatus,
                            tint = bubbleFg.copy(alpha = 0.88f)
                        )
                    }
                }
            }
        }

        if (isOutgoing && message.deliveryStatus == SmsDeliveryStatus.FAILED) {
            Text(
                text = stringResource(R.string.status_failed),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = cs.error,
                modifier = Modifier
                    .padding(top = 4.dp, end = 4.dp)
                    .clickable(onClick = onRetry)
                    .testTag("retry_failed_sms_${message.id}")
            )
        }
    }
}

@Composable
private fun DeliveryStatusBadge(
    status: SmsDeliveryStatus,
    tint: androidx.compose.ui.graphics.Color
) {
    when (status) {
        SmsDeliveryStatus.SENDING -> Icon(
            imageVector = Icons.Filled.Schedule,
            contentDescription = stringResource(R.string.status_sending),
            tint = tint,
            modifier = Modifier.size(14.dp)
        )
        SmsDeliveryStatus.SENT -> Icon(
            imageVector = Icons.Filled.Check,
            contentDescription = stringResource(R.string.status_sent),
            tint = tint,
            modifier = Modifier.size(14.dp)
        )
        SmsDeliveryStatus.DELIVERED -> Icon(
            imageVector = Icons.Filled.DoneAll,
            contentDescription = stringResource(R.string.status_delivered),
            tint = tint,
            modifier = Modifier.size(15.dp)
        )
        SmsDeliveryStatus.FAILED -> Icon(
            imageVector = Icons.Filled.ErrorOutline,
            contentDescription = stringResource(R.string.status_failed),
            tint = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.size(15.dp)
        )
        SmsDeliveryStatus.NONE -> Unit
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManualReminderPickerDialog(
    draft: PendingManualReminderDraft,
    onDismiss: () -> Unit,
    onConfirm: (customTitle: String, dueTimestamp: Long) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    // Start with no pre-selected date so the user explicitly chooses a due date (no "now + 1 day" default).
    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = null)
    val nowCal = remember { Calendar.getInstance() }
    val timePickerState = rememberTimePickerState(
        initialHour = nowCal.get(Calendar.HOUR_OF_DAY),
        initialMinute = nowCal.get(Calendar.MINUTE),
        is24Hour = false
    )
    var stepPickTime by remember(draft.message.id) { mutableStateOf(false) }
    var titleInput by rememberSaveable(draft.message.id) { mutableStateOf("") }

    if (!stepPickTime) {
        DatePickerDialog(
            onDismissRequest = onDismiss,
            confirmButton = {
                TextButton(
                    onClick = { stepPickTime = true },
                    enabled = datePickerState.selectedDateMillis != null,
                    modifier = Modifier.testTag("manual_reminder_date_next_button")
                ) {
                    Text("Next: Time & Title")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("manual_reminder_date_cancel_button")
                ) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(
                state = datePickerState,
                title = {
                    Text(
                        text = "Choose reminder due date",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 24.dp, top = 16.dp, end = 24.dp)
                    )
                },
                modifier = Modifier.testTag("manual_reminder_date_picker")
            )
        }
    } else {
        val selectedUtcDateMillis = datePickerState.selectedDateMillis
        val dateLabel = remember(selectedUtcDateMillis) {
            if (selectedUtcDateMillis == null) {
                ""
            } else {
                SimpleDateFormat("EEE, dd MMM yyyy", Locale.getDefault()).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.format(Date(selectedUtcDateMillis))
            }
        }

        AlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Text(
                    text = "Set time & optional title",
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cs.primaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { stepPickTime = false }
                            .testTag("manual_reminder_change_date_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CalendarMonth,
                                    contentDescription = null,
                                    tint = cs.onPrimaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = dateLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onPrimaryContainer
                                )
                            }
                            Text(
                                text = "Change",
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.primary
                            )
                        }
                    }

                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = { Text("Title (optional)") },
                        placeholder = { Text(draft.suggestedTitle) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_reminder_title_input")
                    )

                    TimePicker(
                        state = timePickerState,
                        modifier = Modifier.testTag("manual_reminder_time_picker")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val utcMillis = datePickerState.selectedDateMillis ?: return@Button
                        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                            timeInMillis = utcMillis
                        }
                        val localDueMillis = Calendar.getInstance().apply {
                            clear()
                            set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
                            set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
                            set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
                            set(Calendar.HOUR_OF_DAY, timePickerState.hour)
                            set(Calendar.MINUTE, timePickerState.minute)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }.timeInMillis
                        onConfirm(titleInput, localDueMillis)
                    },
                    enabled = datePickerState.selectedDateMillis != null,
                    modifier = Modifier.testTag("manual_reminder_save_button")
                ) {
                    Text("Save Reminder")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { stepPickTime = false },
                    modifier = Modifier.testTag("manual_reminder_back_button")
                ) {
                    Text("Back")
                }
            }
        )
    }
}
