package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.MessageMetaEntity
import com.example.data.local.SenderMetaEntity
import com.example.model.ConversationThread
import com.example.model.SmsCategory
import com.example.model.SmsMessageItem
import com.example.ui.components.SenderAvatar
import com.example.ui.components.formatRelativeTimestamp
import com.example.ui.theme.LocalSmsSemanticColors
import com.example.ui.theme.TimestampMonoStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StarredMessagesScreen(
    starredMessages: List<MessageMetaEntity>,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onOpenThread: (threadId: Long, address: String) -> Unit,
    onUnstar: (smsId: Long) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Scaffold(
        containerColor = cs.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.surface),
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("starred_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back))
                    }
                },
                title = { Text("Starred (${starredMessages.size})", style = MaterialTheme.typography.titleLarge) }
            )
        }
    ) { innerPadding ->
        if (starredMessages.isEmpty()) {
            CollectionEmptyCard(
                icon = Icons.Filled.Star,
                title = "No starred messages",
                subtitle = "Long-press any message in a chat and tap Star to keep a copy here while it stays in your inbox.",
                modifier = Modifier.padding(innerPadding)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(items = starredMessages, key = { it.smsId }) { item ->
                    MessageCollectionCard(
                        displayName = item.displayName,
                        address = item.address,
                        body = item.body,
                        timestamp = item.timestamp,
                        onClick = { onOpenThread(item.threadId, item.address) },
                        actions = {
                            OutlinedButton(
                                onClick = { onUnstar(item.smsId) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("unstar_btn_${item.smsId}")
                            ) {
                                Icon(Icons.Filled.StarOutline, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("Unstar", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchivedScreen(
    archivedThreads: List<ConversationThread>,
    archivedMessages: List<MessageMetaEntity>,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onOpenThread: (threadId: Long, address: String) -> Unit,
    onUnarchiveSender: (normalizedAddress: String) -> Unit,
    onUnarchiveMessage: (smsId: Long) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val totalCount = archivedThreads.size + archivedMessages.size

    Scaffold(
        containerColor = cs.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.surface),
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("archived_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back))
                    }
                },
                title = { Text("Archived ($totalCount)", style = MaterialTheme.typography.titleLarge) }
            )
        }
    ) { innerPadding ->
        if (totalCount == 0) {
            CollectionEmptyCard(
                icon = Icons.Filled.Archive,
                title = "No archived items",
                subtitle = "Archived conversations and individual messages are hidden from your inbox and stored here.",
                modifier = Modifier.padding(innerPadding)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (archivedThreads.isNotEmpty()) {
                    item(key = "header_archived_threads") {
                        CollectionSectionHeader("Archived Conversations (${archivedThreads.size})")
                    }
                    items(items = archivedThreads, key = { "thread_${it.threadId}" }) { thread ->
                        MessageCollectionCard(
                            displayName = thread.displayName,
                            address = thread.address,
                            body = thread.latestSnippet,
                            timestamp = thread.timestamp,
                            onClick = { onOpenThread(thread.threadId, thread.address) },
                            actions = {
                                FilledTonalButton(
                                    onClick = { onUnarchiveSender(thread.normalizedAddress) },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("unarchive_thread_${thread.threadId}")
                                ) {
                                    Icon(Icons.Filled.Unarchive, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text("Unarchive", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        )
                    }
                }

                if (archivedMessages.isNotEmpty()) {
                    item(key = "header_archived_messages") {
                        Spacer(modifier = Modifier.height(4.dp))
                        CollectionSectionHeader("Archived Messages (${archivedMessages.size})")
                    }
                    items(items = archivedMessages, key = { "msg_${it.smsId}" }) { msg ->
                        MessageCollectionCard(
                            displayName = msg.displayName,
                            address = msg.address,
                            body = msg.body,
                            timestamp = msg.timestamp,
                            onClick = { onOpenThread(msg.threadId, msg.address) },
                            actions = {
                                FilledTonalButton(
                                    onClick = { onUnarchiveMessage(msg.smsId) },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("unarchive_msg_${msg.smsId}")
                                ) {
                                    Icon(Icons.Filled.Unarchive, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text("Unarchive", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockedScreen(
    blockedSenders: List<SenderMetaEntity>,
    blockedMessages: List<SmsMessageItem>,
    resolveDisplayName: (String) -> String,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onUnblockSender: (normalizedAddress: String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val semantics = LocalSmsSemanticColors.current

    Scaffold(
        containerColor = cs.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.surface),
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("blocked_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back))
                    }
                },
                title = { Text("Blocked (${blockedSenders.size})", style = MaterialTheme.typography.titleLarge) }
            )
        }
    ) { innerPadding ->
        if (blockedSenders.isEmpty()) {
            CollectionEmptyCard(
                icon = Icons.Filled.Block,
                title = "No blocked senders",
                subtitle = "Messages from blocked senders are hidden from your inbox and arrive silently with no notification.",
                modifier = Modifier.padding(innerPadding)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item(key = "header_blocked_senders") {
                    CollectionSectionHeader("Blocked Senders (${blockedSenders.size})")
                }
                items(items = blockedSenders, key = { it.normalizedAddress }) { sender ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = cs.surface),
                        border = BorderStroke(1.dp, semantics.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 58.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SenderAvatar(
                                    displayName = sender.displayName,
                                    category = SmsCategory.PROMOTIONS,
                                    size = 40.dp
                                )
                                Column {
                                    Text(
                                        text = sender.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (sender.address != sender.displayName) {
                                        Text(
                                            text = sender.address,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = { onUnblockSender(sender.normalizedAddress) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("unblock_${sender.normalizedAddress}")
                            ) {
                                Text("Unblock", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                if (blockedMessages.isNotEmpty()) {
                    item(key = "header_blocked_messages") {
                        Spacer(modifier = Modifier.height(4.dp))
                        CollectionSectionHeader("Blocked Messages (${blockedMessages.size})")
                    }
                    items(items = blockedMessages, key = { "blocked_msg_${it.id}" }) { msg ->
                        val senderName = remember(msg.address) { resolveDisplayName(msg.address) }
                        MessageCollectionCard(
                            displayName = senderName,
                            address = msg.address,
                            body = msg.body,
                            timestamp = msg.timestamp,
                            onClick = {},
                            actions = null
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeletedMessagesScreen(
    deletedMessages: List<MessageMetaEntity>,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onRestore: (smsId: Long) -> Unit,
    onDeletePermanently: (smsId: Long) -> Unit,
    onEmptyDeleted: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var showEmptyConfirm by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = cs.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.surface),
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("deleted_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back))
                    }
                },
                title = { Text("Deleted (${deletedMessages.size})", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    if (deletedMessages.isNotEmpty()) {
                        TextButton(
                            onClick = { showEmptyConfirm = true },
                            modifier = Modifier.testTag("empty_deleted_button")
                        ) {
                            Text("Empty", color = cs.error)
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (deletedMessages.isEmpty()) {
            CollectionEmptyCard(
                icon = Icons.Filled.DeleteOutline,
                title = "Deleted folder is empty",
                subtitle = "Soft-deleted messages appear here so you can restore them anytime or delete them permanently.",
                modifier = Modifier.padding(innerPadding)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(items = deletedMessages, key = { it.smsId }) { item ->
                    MessageCollectionCard(
                        displayName = item.displayName,
                        address = item.address,
                        body = item.body,
                        timestamp = item.timestamp,
                        onClick = {},
                        actions = {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(
                                    onClick = { onRestore(item.smsId) },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("restore_msg_${item.smsId}")
                                ) {
                                    Icon(Icons.Filled.RestoreFromTrash, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text("Restore", style = MaterialTheme.typography.labelMedium)
                                }
                                OutlinedButton(
                                    onClick = { onDeletePermanently(item.smsId) },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("perm_delete_msg_${item.smsId}")
                                ) {
                                    Icon(
                                        Icons.Filled.DeleteForever,
                                        contentDescription = null,
                                        tint = cs.error,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Delete", color = cs.error, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    )
                }
            }
        }
    }

    if (showEmptyConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyConfirm = false },
            title = { Text("Empty Deleted folder?") },
            text = {
                Text("This will permanently remove all ${deletedMessages.size} deleted message(s) from your device.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showEmptyConfirm = false
                        onEmptyDeleted()
                    }
                ) {
                    Text("Empty permanently", color = cs.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun CollectionSectionHeader(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@Composable
private fun MessageCollectionCard(
    displayName: String,
    address: String,
    body: String,
    timestamp: Long,
    onClick: () -> Unit,
    actions: (@Composable () -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    val semantics = LocalSmsSemanticColors.current

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surface),
        border = BorderStroke(1.dp, semantics.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 58.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = if (actions == null) Alignment.CenterVertically else Alignment.Top
        ) {
            SenderAvatar(
                displayName = displayName.ifBlank { address },
                category = SmsCategory.PERSONAL,
                size = 40.dp
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = displayName.ifBlank { address },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (address != displayName && address.isNotBlank()) {
                            Text(
                                text = address,
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = formatRelativeTimestamp(timestamp),
                        style = TimestampMonoStyle,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = body.replace('\n', ' ').trim(),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (actions != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    actions()
                }
            }
        }
    }
}

@Composable
private fun CollectionEmptyCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val semantics = LocalSmsSemanticColors.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = cs.surface),
            border = BorderStroke(1.dp, semantics.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = cs.primaryContainer,
                    modifier = Modifier.size(60.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = cs.onPrimaryContainer,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(text = title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
