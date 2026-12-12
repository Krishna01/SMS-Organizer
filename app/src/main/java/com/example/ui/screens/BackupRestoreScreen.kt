package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ValidatedBackupPreview
import com.example.ui.theme.LocalSmsSemanticColors
import com.example.ui.viewmodel.BackupUiState
import com.example.ui.viewmodel.SmsUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupRestoreScreen(
    uiState: SmsUiState,
    backupState: BackupUiState,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onExportToUri: (Uri, Boolean) -> Unit,
    onInspectBackupUri: (Uri) -> Unit,
    onConfirmRestore: (Boolean) -> Unit,
    onDismissRestorePreview: () -> Unit,
    onClearBackupBanner: () -> Unit,
    onRequestDefaultSms: () -> Unit,
    onRequestPermissions: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val semantics = LocalSmsSemanticColors.current
    val prefs = uiState.preferences

    var includeSmsInBackup by rememberSaveable { mutableStateOf(false) }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            onExportToUri(uri, includeSmsInBackup)
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onInspectBackupUri(uri)
        }
    }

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
                        modifier = Modifier.testTag("backup_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = {
                    Text(
                        text = "Backup & Restore",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("backup_screen_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Last Backup Status & On-Device Privacy Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerLow),
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = cs.primaryContainer,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.History,
                                    contentDescription = null,
                                    tint = cs.onPrimaryContainer,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Last Backup",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = cs.onSurfaceVariant
                                )
                                Text(
                                    text = if (prefs.lastBackupTimestamp > 0L) {
                                        formatBackupTimestamp(prefs.lastBackupTimestamp)
                                    } else {
                                        "Never backed up"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurface,
                                    modifier = Modifier.testTag("last_backup_time_text")
                                )
                            }
                        }

                        if (prefs.lastBackupSummary.isNotBlank()) {
                            Text(
                                text = prefs.lastBackupSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = semantics.privacyBadgeContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = null,
                                    tint = semantics.onPrivacyBadgeContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "100% On-Device · Saved via Storage Access Framework · No network",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantics.onPrivacyBadgeContainer
                                )
                            }
                        }
                    }
                }
            }

            // 2. Live Progress Card
            item {
                AnimatedVisibility(visible = backupState.isWorking) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("backup_progress_card"),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = cs.secondaryContainer)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = backupState.statusMessage.ifBlank { "Working..." },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = cs.onSecondaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${(backupState.progress.coerceIn(0f, 1f) * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSecondaryContainer
                                )
                            }
                            LinearProgressIndicator(
                                progress = { backupState.progress.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("backup_progress_indicator")
                            )
                        }
                    }
                }
            }

            // 3. Inline Validation Error or Operation Status Banner
            if (!backupState.validationError.isNullOrBlank() || !backupState.lastOperationMessage.isNullOrBlank()) {
                item {
                    val isError = !backupState.validationError.isNullOrBlank()
                    val bannerText = backupState.validationError ?: backupState.lastOperationMessage.orEmpty()
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(if (isError) "backup_error_banner" else "backup_success_banner"),
                        shape = RoundedCornerShape(14.dp),
                        color = if (isError) cs.errorContainer else semantics.creditContainer,
                        border = BorderStroke(
                            1.dp,
                            if (isError) cs.error.copy(alpha = 0.4f) else semantics.onCreditContainer.copy(alpha = 0.4f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (isError) Icons.Filled.ErrorOutline else Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = if (isError) cs.onErrorContainer else semantics.onCreditContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = bannerText,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isError) cs.onErrorContainer else semantics.onCreditContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onClearBackupBanner,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Dismiss message",
                                    tint = if (isError) cs.onErrorContainer else cs.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 4. Export Backup Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = cs.surface),
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FileUpload,
                                contentDescription = null,
                                tint = cs.primary
                            )
                            Text(
                                text = "Export Backup",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Text(
                            text = "Saves all starred, archived, blocked, pinned, and muted senders, reminders and their status, saved OTPs, sender labels, and app settings into a single file in the folder you choose.",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )

                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.4f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = "Include SMS messages",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "Exports your full on-device SMS history so it can be restored through the Default SMS role.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = includeSmsInBackup,
                                onCheckedChange = { includeSmsInBackup = it },
                                enabled = !backupState.isWorking,
                                modifier = Modifier.testTag("include_sms_backup_switch")
                            )
                        }

                        if (includeSmsInBackup && !uiState.hasReadSmsPermission) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = cs.tertiaryContainer
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.WarningAmber,
                                        contentDescription = null,
                                        tint = cs.onTertiaryContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "SMS permission is required to include SMS messages.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onTertiaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = onRequestPermissions) {
                                        Text("Grant")
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = {
                                val fileName = buildSuggestedBackupFileName()
                                createDocumentLauncher.launch(fileName)
                            },
                            enabled = !backupState.isWorking,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("export_backup_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Backup,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (includeSmsInBackup) {
                                    "Choose Location & Export (+ SMS)"
                                } else {
                                    "Choose Location & Export"
                                }
                            )
                        }
                    }
                }
            }

            // 5. Restore Backup Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = cs.surface),
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FileDownload,
                                contentDescription = null,
                                tint = cs.primary
                            )
                            Text(
                                text = "Restore from File",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Text(
                            text = "Select a previously exported Sms Manager backup file. The file will be validated and you will review its contents before anything is overwritten.",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )

                        if (!uiState.isDefaultSmsApp) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = cs.surfaceContainerHighest
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Sms,
                                        contentDescription = null,
                                        tint = cs.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "App data restores anytime. Restoring SMS messages requires Sms Manager to be the Default SMS App.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        FilledTonalButton(
                            onClick = {
                                openDocumentLauncher.launch(
                                    arrayOf("application/json", "text/plain", "*/*")
                                )
                            },
                            enabled = !backupState.isWorking,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("restore_backup_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FileDownload,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Select Backup File to Restore")
                        }
                    }
                }
            }
        }
    }

    val preview = backupState.pendingRestorePreview
    if (preview != null) {
        RestoreConfirmationDialog(
            preview = preview,
            isDefaultSmsApp = uiState.isDefaultSmsApp,
            onRequestDefaultSms = onRequestDefaultSms,
            onDismiss = onDismissRestorePreview,
            onConfirm = onConfirmRestore
        )
    }
}

@Composable
private fun RestoreConfirmationDialog(
    preview: ValidatedBackupPreview,
    isDefaultSmsApp: Boolean,
    onRequestDefaultSms: () -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (restoreSmsMessages: Boolean) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var restoreSmsChecked by remember(preview.uriString) {
        mutableStateOf(preview.smsMessageCount > 0 && isDefaultSmsApp)
    }

    LaunchedEffect(isDefaultSmsApp) {
        if (isDefaultSmsApp && preview.smsMessageCount > 0) {
            restoreSmsChecked = true
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Filled.WarningAmber,
                contentDescription = null,
                tint = cs.error
            )
        },
        title = {
            Text(
                text = "Overwrite & Restore Backup?",
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Backup created: ${formatBackupTimestamp(preview.payload.exportedAt)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = cs.primary
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = cs.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        PreviewCountRow("Starred messages", preview.starredCount)
                        PreviewCountRow("Archived items", preview.archivedCount)
                        PreviewCountRow("Blocked senders", preview.blockedCount)
                        PreviewCountRow("Pinned senders", preview.pinnedCount)
                        PreviewCountRow("Muted senders", preview.mutedCount)
                        PreviewCountRow("Deleted messages", preview.deletedCount)
                        PreviewCountRow(
                            "Reminders",
                            preview.reminderCount,
                            suffix = if (preview.activeReminderCount > 0) " (${preview.activeReminderCount} active)" else ""
                        )
                        PreviewCountRow("Saved OTP records", preview.otpRecordCount)
                        PreviewCountRow("Sender labels", preview.labelOverrideCount)
                        PreviewCountRow("SMS messages included", preview.smsMessageCount)
                    }
                }

                if (preview.smsMessageCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cs.secondaryContainer.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = "Restore ${preview.smsMessageCount} SMS messages",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "Existing identical SMS are skipped to avoid duplicates.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = restoreSmsChecked && isDefaultSmsApp,
                                    onCheckedChange = { restoreSmsChecked = it },
                                    enabled = isDefaultSmsApp,
                                    modifier = Modifier.testTag("restore_sms_dialog_switch")
                                )
                            }

                            if (!isDefaultSmsApp) {
                                Text(
                                    text = "Set Sms Manager as Default SMS App to restore SMS messages.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.error
                                )
                                OutlinedButton(
                                    onClick = onRequestDefaultSms,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Set Default SMS App")
                                }
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = cs.errorContainer
                ) {
                    Text(
                        text = "Restoring will overwrite your current starred, archived, blocked, pinned, muted, reminder, label, and theme settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onErrorContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(restoreSmsChecked && isDefaultSmsApp) },
                colors = ButtonDefaults.buttonColors(containerColor = cs.error),
                modifier = Modifier.testTag("confirm_overwrite_restore_button")
            ) {
                Text("Overwrite & Restore")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_restore_button")
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun PreviewCountRow(
    label: String,
    count: Int,
    suffix: String = ""
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "$count$suffix",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

private fun formatBackupTimestamp(timestampMillis: Long): String {
    val formatter = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
    return formatter.format(Date(timestampMillis))
}

private fun buildSuggestedBackupFileName(): String {
    val formatter = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US)
    return "sms_manager_backup_${formatter.format(Date())}.json"
}
