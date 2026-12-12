package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.ui.components.formatRelativeTimestamp
import com.example.ui.theme.LocalSmsSemanticColors
import com.example.ui.viewmodel.SmsUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: SmsUiState,
    blockedCount: Int,
    mutedCount: Int,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onOpenDefaultSmsPermissions: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenManageOtps: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenBlocked: () -> Unit,
    onOpenCategoryOverrides: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val semantics = LocalSmsSemanticColors.current
    val prefs = uiState.preferences

    val defaultSmsSummary = when {
        uiState.isDefaultSmsApp && mutedCount > 0 ->
            "Active default SMS · $mutedCount muted sender${if (mutedCount == 1) "" else "s"}"
        uiState.isDefaultSmsApp ->
            "Active default SMS app · Permissions & alerts"
        else ->
            "Not default SMS app · Tap to configure"
    }

    val appearanceSummary = "${prefs.themePalette.displayName} · ${prefs.themeMode.displayName} mode"

    val manageOtpsSummary =
        "${uiState.otpItems.size} OTPs · Auto-delete 24h ${if (prefs.autoDeleteOtpsEnabled) "On" else "Off"}"

    val backupSummary = if (prefs.lastBackupTimestamp > 0L) {
        "Last backup: ${formatRelativeTimestamp(prefs.lastBackupTimestamp)}"
    } else {
        "Export & restore local JSON backups"
    }

    val blockedSummary = if (blockedCount == 0) {
        "No blocked senders"
    } else {
        "$blockedCount blocked · Messages stored silently"
    }

    val overrideCount = prefs.senderCategoryOverrides.size
    val overridesSummary = if (overrideCount == 0) {
        "Automatic sorting active for all senders"
    } else {
        "$overrideCount custom sender rule${if (overrideCount == 1) "" else "s"}"
    }

    val aboutSummary = "Version ${BuildConfig.VERSION_NAME} · Offline SMS organizer"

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
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.navigate_back)
                        )
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "settings_list_card") {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = cs.surface),
                    border = BorderStroke(1.dp, semantics.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SettingsNavigationRow(
                            icon = Icons.Filled.Sms,
                            iconContainer = if (uiState.isDefaultSmsApp) semantics.creditContainer else semantics.otpContainer,
                            iconTint = if (uiState.isDefaultSmsApp) semantics.onCreditContainer else semantics.onOtpContainer,
                            title = stringResource(R.string.settings_row_default_sms),
                            summary = defaultSmsSummary,
                            testTag = "settings_default_sms_row",
                            onClick = onOpenDefaultSmsPermissions
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SettingsNavigationRow(
                            icon = Icons.Filled.Palette,
                            iconContainer = cs.tertiaryContainer,
                            iconTint = cs.onTertiaryContainer,
                            title = stringResource(R.string.settings_row_appearance),
                            summary = appearanceSummary,
                            testTag = "settings_appearance_row",
                            onClick = onOpenAppearance
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SettingsNavigationRow(
                            icon = Icons.Filled.Key,
                            iconContainer = semantics.otpContainer,
                            iconTint = semantics.onOtpContainer,
                            title = stringResource(R.string.manage_otps_title),
                            summary = manageOtpsSummary,
                            testTag = "settings_manage_otps_row",
                            onClick = onOpenManageOtps
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SettingsNavigationRow(
                            icon = Icons.Filled.Backup,
                            iconContainer = cs.primaryContainer,
                            iconTint = cs.onPrimaryContainer,
                            title = stringResource(R.string.settings_row_backup),
                            summary = backupSummary,
                            testTag = "settings_backup_row",
                            onClick = onOpenBackup
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SettingsNavigationRow(
                            icon = Icons.Filled.Block,
                            iconContainer = cs.errorContainer,
                            iconTint = cs.onErrorContainer,
                            title = stringResource(R.string.settings_row_blocked),
                            summary = blockedSummary,
                            testTag = "settings_blocked_senders_row",
                            onClick = onOpenBlocked
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SettingsNavigationRow(
                            icon = Icons.Filled.SwapHoriz,
                            iconContainer = cs.secondaryContainer,
                            iconTint = cs.onSecondaryContainer,
                            title = stringResource(R.string.settings_row_category_overrides),
                            summary = overridesSummary,
                            testTag = "settings_category_overrides_row",
                            onClick = onOpenCategoryOverrides
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SettingsNavigationRow(
                            icon = Icons.Filled.Info,
                            iconContainer = cs.surfaceContainerHigh,
                            iconTint = cs.onSurfaceVariant,
                            title = stringResource(R.string.settings_row_about),
                            summary = aboutSummary,
                            testTag = "settings_about_row",
                            onClick = onOpenAbout
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsNavigationRow(
    icon: ImageVector,
    iconContainer: Color,
    iconTint: Color,
    title: String,
    summary: String,
    testTag: String,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = iconContainer,
            modifier = Modifier.size(42.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "Open $title",
            tint = cs.onSurfaceVariant
        )
    }
}
