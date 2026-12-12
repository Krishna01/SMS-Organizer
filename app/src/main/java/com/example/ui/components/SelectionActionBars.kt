package com.example.ui.components

import android.telephony.SmsMessage
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.filled.AlarmAdd
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.MarkChatRead
import androidx.compose.material.icons.filled.MarkChatUnread
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.SmsMessageItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SenderSelectionTopBar(
    selectedCount: Int,
    allPinned: Boolean,
    allMuted: Boolean,
    anyUnread: Boolean,
    showPinAction: Boolean = true,
    onClearSelection: () -> Unit,
    onPinToggle: () -> Unit,
    onMoveTo: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
    onMuteToggle: () -> Unit,
    onBlock: () -> Unit,
    onReadToggle: () -> Unit,
    onSelectAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    var overflowExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cs.primaryContainer,
        tonalElevation = 6.dp,
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.25f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("sender_selection_top_bar")
    ) {
        Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onClearSelection,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("sender_selection_close")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Exit selection",
                            tint = cs.onPrimaryContainer
                        )
                    }
                    Text(
                        text = "$selectedCount selected",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = cs.onPrimaryContainer
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showPinAction) {
                        IconButton(
                            onClick = onPinToggle,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("sender_action_pin")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PushPin,
                                contentDescription = if (allPinned) "Unpin sender" else "Pin sender",
                                tint = cs.onPrimaryContainer
                            )
                        }
                    }
                    IconButton(
                        onClick = onMoveTo,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("sender_action_move_to")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.DriveFileMove,
                            contentDescription = "Move to category",
                            tint = cs.onPrimaryContainer
                        )
                    }
                    IconButton(
                        onClick = onArchive,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("sender_action_archive")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Archive,
                            contentDescription = "Archive conversation",
                            tint = cs.onPrimaryContainer
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("sender_action_delete")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Delete conversation",
                            tint = cs.error
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { overflowExpanded = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("sender_action_overflow")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = "More sender actions",
                                tint = cs.onPrimaryContainer
                            )
                        }
                        DropdownMenu(
                            expanded = overflowExpanded,
                            onDismissRequest = { overflowExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Select all") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.SelectAll,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    overflowExpanded = false
                                    onSelectAll()
                                },
                                modifier = Modifier.testTag("sender_action_select_all")
                            )
                            DropdownMenuItem(
                                text = { Text(if (anyUnread) "Mark as read" else "Mark as unread") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (anyUnread) Icons.Filled.MarkChatRead else Icons.Filled.MarkChatUnread,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    overflowExpanded = false
                                    onReadToggle()
                                },
                                modifier = Modifier.testTag("sender_action_read_toggle")
                            )
                            DropdownMenuItem(
                                text = { Text(if (allMuted) "Unmute sender" else "Mute sender") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (allMuted) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsOff,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    overflowExpanded = false
                                    onMuteToggle()
                                },
                                modifier = Modifier.testTag("sender_action_mute")
                            )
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
                                    overflowExpanded = false
                                    onBlock()
                                },
                                modifier = Modifier.testTag("sender_action_block")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MessageSelectionTopBar(
    selectedCount: Int,
    allStarred: Boolean,
    otpMessage: SmsMessageItem?,
    showDetailsAction: Boolean,
    onClearSelection: () -> Unit,
    onDelete: () -> Unit,
    onCopy: () -> Unit,
    onStarToggle: () -> Unit,
    onMoveTo: () -> Unit,
    onAddReminder: () -> Unit,
    onArchive: () -> Unit,
    onForward: () -> Unit,
    onMessageDetails: () -> Unit,
    onCopyOtp: (SmsMessageItem) -> Unit,
    onBlockSender: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    var overflowExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cs.primaryContainer,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.25f)),
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("message_selection_top_bar")
    ) {
        Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
            // Top Row: Close + Count + Primary quick actions + Overflow
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onClearSelection,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("message_selection_close")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Clear message selection",
                            tint = cs.onPrimaryContainer
                        )
                    }
                    Text(
                        text = "$selectedCount selected",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = cs.onPrimaryContainer
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("msg_action_delete")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Delete",
                            tint = cs.error
                        )
                    }
                    IconButton(
                        onClick = onCopy,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("msg_action_copy")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = "Copy",
                            tint = cs.onPrimaryContainer
                        )
                    }
                    IconButton(
                        onClick = onStarToggle,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("msg_action_star")
                    ) {
                        Icon(
                            imageVector = if (allStarred) Icons.Filled.Star else Icons.Filled.StarOutline,
                            contentDescription = if (allStarred) "Unstar" else "Star",
                            tint = cs.onPrimaryContainer
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { overflowExpanded = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("msg_action_overflow")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = "More message actions",
                                tint = cs.onPrimaryContainer
                            )
                        }
                        DropdownMenu(
                            expanded = overflowExpanded,
                            onDismissRequest = { overflowExpanded = false }
                        ) {
                            if (otpMessage != null && !otpMessage.extractedOtp.isNullOrBlank()) {
                                DropdownMenuItem(
                                    text = { Text("Copy OTP (${otpMessage.extractedOtp})") },
                                    leadingIcon = {
                                        Icon(Icons.Filled.Key, contentDescription = null)
                                    },
                                    onClick = {
                                        overflowExpanded = false
                                        onCopyOtp(otpMessage)
                                    },
                                    modifier = Modifier.testTag("msg_action_copy_otp")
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
                                    overflowExpanded = false
                                    onBlockSender()
                                },
                                modifier = Modifier.testTag("msg_action_block_sender")
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = cs.onPrimaryContainer.copy(alpha = 0.12f))

            // Second Row: Scrollable floating chips for Move to, Add reminder, Archive, Forward SMS, Message details
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SelectionActionChip(
                    icon = Icons.AutoMirrored.Filled.DriveFileMove,
                    label = "Move to",
                    onClick = onMoveTo,
                    testTag = "msg_action_move_to"
                )
                SelectionActionChip(
                    icon = Icons.Filled.AlarmAdd,
                    label = "Add reminder",
                    onClick = onAddReminder,
                    testTag = "msg_action_add_reminder"
                )
                SelectionActionChip(
                    icon = Icons.Filled.Archive,
                    label = "Archive",
                    onClick = onArchive,
                    testTag = "msg_action_archive"
                )
                SelectionActionChip(
                    icon = Icons.AutoMirrored.Filled.Forward,
                    label = "Forward SMS",
                    onClick = onForward,
                    testTag = "msg_action_forward"
                )
                if (showDetailsAction) {
                    SelectionActionChip(
                        icon = Icons.Filled.Info,
                        label = "Message details",
                        onClick = onMessageDetails,
                        testTag = "msg_action_details"
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectionActionChip(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = cs.surface.copy(alpha = 0.85f),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = cs.onSurface,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = cs.onSurface
            )
        }
    }
}

@Composable
fun MessageDetailsDialog(
    message: SmsMessageItem,
    senderDisplayName: String,
    onDismiss: () -> Unit
) {
    val dateFormatted = remember(message.timestamp) {
        SimpleDateFormat("EEE, dd MMM yyyy · hh:mm:ss a", Locale.getDefault())
            .format(Date(message.timestamp))
    }
    val segmentCount = remember(message.body) {
        runCatching { SmsMessage.calculateLength(message.body, false)[0] }.getOrDefault(1)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Message details", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailRow("Type", if (message.isIncoming) "Received SMS" else "Sent SMS")
                DetailRow("Sender", senderDisplayName)
                DetailRow("Address", message.address)
                DetailRow("Timestamp", dateFormatted)
                DetailRow("Category", message.category.label)
                if (!message.isIncoming) {
                    DetailRow("Delivery status", message.deliveryStatus.name)
                }
                DetailRow("Length", "${message.body.length} chars ($segmentCount SMS)")
                if (!message.extractedOtp.isNullOrBlank()) {
                    DetailRow("Detected OTP", message.extractedOtp)
                }
                message.transactionInfo?.let { tx ->
                    if (!tx.bankName.isNullOrBlank()) DetailRow("Issuer", tx.bankName)
                    if (!tx.amountDisplay.isNullOrBlank()) DetailRow("Amount", "${tx.amountDisplay} (${tx.direction.name})")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(1.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
