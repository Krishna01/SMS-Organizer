package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoDelete
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ThemeMode
import com.example.model.ThemePalette
import com.example.ui.components.formatRelativeTimestamp
import com.example.ui.theme.LocalSmsSemanticColors
import com.example.ui.viewmodel.SmsUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: SmsUiState,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onRequestDefaultSms: () -> Unit,
    onRequestPermissions: () -> Unit,
    onSelectThemePalette: (ThemePalette) -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleAutoDeleteOtps: (Boolean) -> Unit,
    onSweepExpiredOtpsNow: () -> Unit,
    onResetSenderOverride: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val semantics = LocalSmsSemanticColors.current
    val prefs = uiState.preferences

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
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Default SMS & Offline Privacy Section
            item(key = "section_role") {
                SettingsSectionHeader(title = stringResource(R.string.settings_section_role))
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = cs.surface),
                    border = BorderStroke(1.dp, semantics.cardBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = if (uiState.isDefaultSmsApp) Icons.Filled.CheckCircle else Icons.Filled.WarningAmber,
                                contentDescription = null,
                                tint = if (uiState.isDefaultSmsApp) semantics.onCreditContainer else semantics.otpAccent
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (uiState.isDefaultSmsApp) {
                                        stringResource(R.string.default_sms_active)
                                    } else {
                                        stringResource(R.string.default_sms_inactive)
                                    },
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = if (uiState.isDefaultSmsApp) {
                                        "Receiving SMS/MMS, delivery tracking, and OTP auto-cleanup are fully active."
                                    } else {
                                        "Set Sms Manager as Default SMS to enable receiving, deletion, and mark-as-read."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                        }

                        if (!uiState.isDefaultSmsApp) {
                            Button(
                                onClick = onRequestDefaultSms,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_set_default_button")
                            ) {
                                Icon(Icons.Filled.Sms, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.default_sms_banner_title))
                            }
                        }

                        if (!uiState.hasReadSmsPermission || !uiState.hasContactsPermission || !uiState.hasNotificationPermission) {
                            FilledTonalButton(
                                onClick = onRequestPermissions,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_grant_permissions_button")
                            ) {
                                Text("Review Missing Runtime Permissions")
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = semantics.privacyBadgeContainer
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = null,
                                    tint = semantics.onPrivacyBadgeContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "No INTERNET permission in manifest · 100% local regex sorting",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = semantics.onPrivacyBadgeContainer
                                )
                            }
                        }
                    }
                }
            }

            // 2. Theme Studio Section (All 4 Themes + Mode Posture)
            item(key = "section_theme") {
                SettingsSectionHeader(title = stringResource(R.string.settings_section_appearance))
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = cs.surface),
                    border = BorderStroke(1.dp, semantics.cardBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Palette,
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Color Posture",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }

                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            ThemeMode.entries.forEachIndexed { index, mode ->
                                SegmentedButton(
                                    selected = prefs.themeMode == mode,
                                    onClick = { onSelectThemeMode(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = ThemeMode.entries.size
                                    ),
                                    modifier = Modifier.testTag("theme_mode_${mode.name.lowercase()}")
                                ) {
                                    Text(mode.displayName)
                                }
                            }
                        }

                        Text(
                            text = "Theme Palette",
                            style = MaterialTheme.typography.titleSmall
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            ThemePalette.entries.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    pair.forEach { palette ->
                                        ThemeSwatchCard(
                                            palette = palette,
                                            selected = prefs.themePalette == palette,
                                            onClick = { onSelectThemePalette(palette) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. OTP Auto-Cleanup (>24h) Section
            item(key = "section_otp_cleanup") {
                SettingsSectionHeader(title = stringResource(R.string.settings_section_otp))
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = cs.surface),
                    border = BorderStroke(1.dp, semantics.cardBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.auto_delete_otps_title),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = stringResource(R.string.auto_delete_otps_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = prefs.autoDeleteOtpsEnabled,
                                onCheckedChange = onToggleAutoDeleteOtps,
                                modifier = Modifier.testTag("auto_delete_otp_switch")
                            )
                        }

                        HorizontalDivider()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${uiState.expiredOtpCount} OTP${if (uiState.expiredOtpCount == 1) "" else "s"} older than 24 hours",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                val lastSweepText = if (prefs.lastOtpSweepTimestamp > 0L) {
                                    "Last sweep: ${formatRelativeTimestamp(prefs.lastOtpSweepTimestamp)} (${prefs.lastOtpSweepCount} removed)"
                                } else {
                                    "No cleanup sweeps run yet"
                                }
                                Text(
                                    text = lastSweepText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            FilledTonalButton(
                                onClick = onSweepExpiredOtpsNow,
                                enabled = !uiState.isSweepingOtps,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("settings_sweep_now_button")
                            ) {
                                if (uiState.isSweepingOtps) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.AutoDelete,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.sweep_now))
                                }
                            }
                        }
                    }
                }
            }

            // 4. Custom Sender Category Overrides
            item(key = "section_overrides") {
                SettingsSectionHeader(title = stringResource(R.string.settings_section_overrides))
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = cs.surface),
                    border = BorderStroke(1.dp, semantics.cardBorder)
                ) {
                    if (prefs.senderCategoryOverrides.isEmpty()) {
                        Text(
                            text = "No manual sender overrides yet. Long-press any conversation in your inbox to pin a sender to a specific tab.",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    } else {
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            prefs.senderCategoryOverrides.entries.forEachIndexed { idx, (sender, cat) ->
                                if (idx > 0) HorizontalDivider()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = sender,
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = "Pinned to ${cat.label}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.primary
                                        )
                                    }
                                    IconButton(
                                        onClick = { onResetSenderOverride(sender) },
                                        modifier = Modifier.testTag("reset_override_$sender")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Reset override for $sender"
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
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@Composable
private fun ThemeSwatchCard(
    palette: ThemePalette,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val (swatchBg, swatchPrimary, swatchAccent) = when (palette) {
        ThemePalette.CRISP_EDITORIAL -> Triple(Color(0xFFF6F8FC), Color(0xFF1D4ED8), Color(0xFFD97706))
        ThemePalette.OLED_DARK -> Triple(Color(0xFF000000), Color(0xFF22D3EE), Color(0xFF34D399))
        ThemePalette.WARM_ORGANIC -> Triple(Color(0xFFFAF6F0), Color(0xFFC2593F), Color(0xFF3F7D58))
        ThemePalette.MATERIAL_YOU -> Triple(cs.surfaceContainerHigh, cs.primary, cs.tertiary)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) cs.primaryContainer.copy(alpha = 0.45f) else cs.surfaceContainerLow,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) cs.primary else cs.outlineVariant
        ),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("theme_palette_${palette.name.lowercase()}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(swatchBg)
                    )
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(swatchPrimary)
                    )
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(swatchAccent)
                    )
                }
                if (selected) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "Selected",
                        tint = cs.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = palette.displayName,
                style = MaterialTheme.typography.titleSmall,
                color = cs.onSurface
            )
            Text(
                text = palette.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
                maxLines = 2
            )
        }
    }
}
