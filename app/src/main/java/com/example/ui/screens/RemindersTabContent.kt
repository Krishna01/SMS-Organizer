package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ReminderEntity
import com.example.domain.ReminderType
import com.example.sms.worker.ReminderNotificationScheduleCalculator
import com.example.ui.theme.AmountBadgeTextStyle
import com.example.ui.theme.LocalSmsSemanticColors
import com.example.ui.theme.TimestampMonoStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

@Composable
fun RemindersTabContent(
    reminders: List<ReminderEntity>,
    isScanning: Boolean,
    onScanSms: () -> Unit,
    onMarkCompleted: (ReminderEntity, Boolean) -> Unit,
    onSnooze: (ReminderEntity, Long) -> Unit,
    onIgnore: (ReminderEntity) -> Unit,
    onOpenSourceThread: (Long, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val semantics = LocalSmsSemanticColors.current
    val now = remember(reminders) { System.currentTimeMillis() }

    val visibleReminders = remember(reminders) {
        reminders.filter { !it.isIgnored }
    }
    val overdue = remember(visibleReminders, now) {
        visibleReminders.filter { !it.isCompleted && it.dueTimestamp < now }
            .sortedBy { it.dueTimestamp }
    }
    val upcoming = remember(visibleReminders, now) {
        visibleReminders.filter { !it.isCompleted && it.dueTimestamp >= now }
            .sortedBy { it.dueTimestamp }
    }
    val completed = remember(visibleReminders) {
        visibleReminders.filter { it.isCompleted }
            .sortedByDescending { it.dueTimestamp }
    }

    var completedExpanded by remember(overdue.size, upcoming.size) {
        mutableStateOf(overdue.isEmpty() && upcoming.isEmpty())
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("reminders_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "reminders_summary_bar") {
            RemindersSummaryCard(
                overdueCount = overdue.size,
                upcomingCount = upcoming.size,
                completedCount = completed.size,
                isScanning = isScanning,
                onScanSms = onScanSms
            )
        }

        if (visibleReminders.isEmpty()) {
            item(key = "reminders_empty") {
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
                            modifier = Modifier.size(64.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.EventNote,
                                    contentDescription = null,
                                    tint = cs.onPrimaryContainer,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "No bill or travel reminders yet",
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Train & bus tickets, electricity/water/gas/broadband/mobile/DTH bills, and credit card due dates are auto-detected locally. You can also long-press any SMS to add a reminder.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            if (overdue.isNotEmpty()) {
                item(key = "header_overdue") {
                    ReminderSectionHeader(
                        title = "Overdue",
                        count = overdue.size,
                        accentColor = cs.error
                    )
                }
                items(items = overdue, key = { "overdue_${it.id}" }) { reminder ->
                    ReminderCard(
                        reminder = reminder,
                        now = now,
                        isOverdue = true,
                        onMarkCompleted = { onMarkCompleted(reminder, true) },
                        onReopen = { onMarkCompleted(reminder, false) },
                        onSnoozeHours = { hours -> onSnooze(reminder, hours) },
                        onIgnore = { onIgnore(reminder) },
                        onClick = { onOpenSourceThread(reminder.threadId, reminder.address) }
                    )
                }
            }

            if (upcoming.isNotEmpty()) {
                item(key = "header_upcoming") {
                    ReminderSectionHeader(
                        title = "Upcoming",
                        count = upcoming.size,
                        accentColor = cs.primary
                    )
                }
                items(items = upcoming, key = { "upcoming_${it.id}" }) { reminder ->
                    ReminderCard(
                        reminder = reminder,
                        now = now,
                        isOverdue = false,
                        onMarkCompleted = { onMarkCompleted(reminder, true) },
                        onReopen = { onMarkCompleted(reminder, false) },
                        onSnoozeHours = { hours -> onSnooze(reminder, hours) },
                        onIgnore = { onIgnore(reminder) },
                        onClick = { onOpenSourceThread(reminder.threadId, reminder.address) }
                    )
                }
            }

            if (completed.isNotEmpty()) {
                item(key = "header_completed") {
                    Surface(
                        onClick = { completedExpanded = !completedExpanded },
                        shape = RoundedCornerShape(12.dp),
                        color = cs.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("completed_section_toggle")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = cs.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Completed (${completed.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = cs.onSurface
                                )
                            }
                            Icon(
                                imageVector = if (completedExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = if (completedExpanded) "Collapse completed" else "Expand completed",
                                tint = cs.onSurfaceVariant
                            )
                        }
                    }
                }
                if (completedExpanded) {
                    items(items = completed, key = { "completed_${it.id}" }) { reminder ->
                        ReminderCard(
                            reminder = reminder,
                            now = now,
                            isOverdue = false,
                            onMarkCompleted = { onMarkCompleted(reminder, true) },
                            onReopen = { onMarkCompleted(reminder, false) },
                            onSnoozeHours = { hours -> onSnooze(reminder, hours) },
                            onIgnore = { onIgnore(reminder) },
                            onClick = { onOpenSourceThread(reminder.threadId, reminder.address) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RemindersSummaryCard(
    overdueCount: Int,
    upcomingCount: Int,
    completedCount: Int,
    isScanning: Boolean,
    onScanSms: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val semantics = LocalSmsSemanticColors.current

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerLow),
        border = BorderStroke(1.dp, semantics.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SummaryStatChip(
                    label = "Overdue",
                    count = overdueCount,
                    color = if (overdueCount > 0) cs.error else cs.onSurfaceVariant
                )
                SummaryStatChip(
                    label = "Upcoming",
                    count = upcomingCount,
                    color = cs.primary
                )
                SummaryStatChip(
                    label = "Done",
                    count = completedCount,
                    color = cs.secondary
                )
            }

            FilledTonalButton(
                onClick = onScanSms,
                enabled = !isScanning,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.testTag("scan_reminders_button")
            ) {
                if (isScanning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.reminder_scan_sms),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

@Composable
private fun SummaryStatChip(label: String, count: Int, color: Color) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ReminderSectionHeader(title: String, count: Int, accentColor: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = accentColor
        )
        Surface(
            shape = RoundedCornerShape(50),
            color = accentColor.copy(alpha = 0.14f)
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = accentColor,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderCard(
    reminder: ReminderEntity,
    now: Long,
    isOverdue: Boolean,
    onMarkCompleted: () -> Unit,
    onReopen: () -> Unit,
    onSnoozeHours: (Long) -> Unit,
    onIgnore: () -> Unit,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val semantics = LocalSmsSemanticColors.current
    val reminderType = remember(reminder.type) { ReminderType.fromCode(reminder.type) }
    val countdownLabel = remember(reminder.dueTimestamp, now, reminder.isCompleted) {
        formatCountdown(reminder.dueTimestamp, now, reminder.isCompleted)
    }
    val dateLabel = remember(reminder.dueTimestamp, reminderType, reminder.journeyTimeDisplay) {
        val pattern = if (!reminderType.isBill || !reminder.journeyTimeDisplay.isNullOrBlank()) {
            "dd MMM yyyy · h:mm a"
        } else {
            "dd MMM yyyy"
        }
        SimpleDateFormat(pattern, Locale.getDefault()).format(Date(reminder.dueTimestamp))
    }
    val isSnoozed = !reminder.isCompleted && reminder.snoozedUntil > now

    val (iconContainer, iconTint) = when {
        reminder.isCompleted -> cs.surfaceContainerHigh to cs.onSurfaceVariant
        isOverdue -> semantics.debitContainer to semantics.onDebitContainer
        reminderType == ReminderType.TRAVEL_TRAIN || reminderType == ReminderType.TRAVEL_BUS ->
            cs.primaryContainer to cs.onPrimaryContainer
        reminderType == ReminderType.BILL_CREDIT_CARD ->
            semantics.otpContainer to semantics.onOtpContainer
        else -> cs.secondaryContainer to cs.onSecondaryContainer
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (reminder.isCompleted) cs.surfaceContainerLow else cs.surface
        ),
        border = BorderStroke(
            width = if (isOverdue && !reminder.isCompleted) 1.4.dp else 1.dp,
            color = if (isOverdue && !reminder.isCompleted) cs.error.copy(alpha = 0.5f) else semantics.cardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = reminder.threadId > 0L || reminder.address.isNotBlank(), onClick = onClick)
            .testTag("reminder_card_${reminder.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = iconContainer,
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = reminderTypeIcon(reminderType),
                            contentDescription = reminderType.label,
                            tint = iconTint,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = reminder.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (reminder.isCompleted) cs.onSurfaceVariant else cs.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = when {
                                reminder.isCompleted -> semantics.creditContainer
                                isOverdue -> semantics.debitContainer
                                else -> cs.primaryContainer
                            }
                        ) {
                            Text(
                                text = countdownLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = when {
                                    reminder.isCompleted -> semantics.onCreditContainer
                                    isOverdue -> semantics.onDebitContainer
                                    else -> cs.onPrimaryContainer
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = buildString {
                            append(reminder.displayName.ifBlank { reminder.address })
                            if (reminder.displayName.isNotBlank() && reminder.address != reminder.displayName) {
                                append(" · ")
                                append(reminder.address)
                            }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Schedule,
                            contentDescription = null,
                            tint = if (isOverdue && !reminder.isCompleted) cs.error else cs.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (reminderType.isBill) "Due $dateLabel" else dateLabel,
                            style = TimestampMonoStyle,
                            color = if (isOverdue && !reminder.isCompleted) cs.error else cs.onSurfaceVariant
                        )
                    }
                }
            }

            // Structured badges (Amount, Min Due, PNR, Route, Snoozed)
            val hasPills = !reminder.amountDisplay.isNullOrBlank() ||
                !reminder.minDueDisplay.isNullOrBlank() ||
                !reminder.pnr.isNullOrBlank() ||
                (!reminder.fromLocation.isNullOrBlank() && !reminder.toLocation.isNullOrBlank()) ||
                isSnoozed

            if (hasPills) {
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!reminder.amountDisplay.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (reminderType.isBill) semantics.debitContainer else cs.secondaryContainer
                        ) {
                            Text(
                                text = if (reminderType == ReminderType.BILL_CREDIT_CARD) {
                                    "Total ${reminder.amountDisplay}"
                                } else {
                                    reminder.amountDisplay
                                },
                                style = AmountBadgeTextStyle,
                                color = if (reminderType.isBill) semantics.onDebitContainer else cs.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (!reminder.minDueDisplay.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = semantics.otpContainer
                        ) {
                            Text(
                                text = "Min ${reminder.minDueDisplay}",
                                style = AmountBadgeTextStyle,
                                color = semantics.onOtpContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (!reminder.pnr.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = cs.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ConfirmationNumber,
                                    contentDescription = null,
                                    tint = cs.onSurfaceVariant,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "PNR ${reminder.pnr}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurface
                                )
                            }
                        }
                    }
                    if (!reminder.fromLocation.isNullOrBlank() && !reminder.toLocation.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = cs.primaryContainer
                        ) {
                            Text(
                                text = "${reminder.fromLocation} → ${reminder.toLocation}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (isSnoozed) {
                        val snoozeLabel = remember(reminder.snoozedUntil, now) {
                            ReminderNotificationScheduleCalculator.formatSnoozedUntilLabel(
                                snoozedUntil = reminder.snoozedUntil,
                                now = now
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = cs.tertiaryContainer,
                            modifier = Modifier.testTag("reminder_snoozed_pill_${reminder.id}")
                        ) {
                            Text(
                                text = snoozeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            if (reminder.subtitle.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = reminder.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            var snoozeMenuExpanded by remember(reminder.id) { mutableStateOf(false) }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!reminder.isCompleted) {
                    FilledTonalButton(
                        onClick = onMarkCompleted,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("reminder_complete_btn_${reminder.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (reminderType.isBill) {
                                stringResource(R.string.reminder_mark_paid)
                            } else {
                                stringResource(R.string.reminder_mark_done)
                            },
                            style = MaterialTheme.typography.labelMedium
                        )
                    }

                    Box {
                        OutlinedButton(
                            onClick = { snoozeMenuExpanded = true },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("reminder_snooze_btn_${reminder.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Snooze,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.reminder_snooze),
                                style = MaterialTheme.typography.labelMedium
                            )
                            Icon(
                                imageVector = Icons.Filled.ArrowDropDown,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = snoozeMenuExpanded,
                            onDismissRequest = { snoozeMenuExpanded = false }
                        ) {
                            ReminderNotificationScheduleCalculator.SNOOZE_OPTION_HOURS.forEach { hours ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(R.string.reminder_snooze_hours, hours),
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.Snooze,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        snoozeMenuExpanded = false
                                        onSnoozeHours(hours)
                                    },
                                    modifier = Modifier.testTag("reminder_snooze_opt_${hours}h_${reminder.id}")
                                )
                            }
                        }
                    }
                } else {
                    TextButton(
                        onClick = onReopen,
                        modifier = Modifier.testTag("reminder_reopen_btn_${reminder.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Replay,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.reminder_reopen))
                    }
                }

                FilledTonalButton(
                    onClick = onIgnore,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = cs.error,
                        contentColor = cs.onError
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("reminder_ignore_btn_${reminder.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Block,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.reminder_ignore),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

private fun reminderTypeIcon(type: ReminderType): ImageVector = when (type) {
    ReminderType.TRAVEL_TRAIN -> Icons.Filled.Train
    ReminderType.TRAVEL_BUS -> Icons.Filled.DirectionsBus
    ReminderType.BILL_ELECTRICITY -> Icons.Filled.Bolt
    ReminderType.BILL_WATER -> Icons.Filled.WaterDrop
    ReminderType.BILL_GAS -> Icons.Filled.LocalFireDepartment
    ReminderType.BILL_BROADBAND -> Icons.Filled.Wifi
    ReminderType.BILL_MOBILE -> Icons.Filled.Smartphone
    ReminderType.BILL_DTH -> Icons.Filled.LiveTv
    ReminderType.BILL_CREDIT_CARD -> Icons.Filled.CreditCard
    ReminderType.MANUAL -> Icons.AutoMirrored.Filled.EventNote
}

private fun formatCountdown(dueTimestamp: Long, now: Long, isCompleted: Boolean): String {
    if (isCompleted) return "Completed"
    val diffMs = dueTimestamp - now
    val absHours = TimeUnit.MILLISECONDS.toHours(abs(diffMs))
    val absDays = TimeUnit.MILLISECONDS.toDays(abs(diffMs))

    return when {
        diffMs < 0L -> when {
            absDays >= 1L -> "Overdue ${absDays}d"
            absHours >= 1L -> "Overdue ${absHours}h"
            else -> "Overdue"
        }
        absHours < 1L -> "Due soon"
        absHours < 24L -> "In ${absHours}h"
        absDays == 1L -> "Tomorrow"
        else -> "In ${absDays}d"
    }
}
