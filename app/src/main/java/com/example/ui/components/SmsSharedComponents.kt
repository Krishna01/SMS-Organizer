package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.InboxTab
import com.example.model.SmsCategory
import com.example.model.TransactionDirection
import com.example.model.TransactionInfo
import com.example.ui.theme.AmountBadgeTextStyle
import com.example.ui.theme.LocalSmsSemanticColors
import com.example.ui.theme.OtpCodeTextStyle
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

fun categoryIcon(category: SmsCategory): ImageVector = when (category) {
    SmsCategory.PERSONAL -> Icons.Filled.Person
    SmsCategory.TRANSACTIONS -> Icons.Filled.AccountBalance
    SmsCategory.OTPS -> Icons.Filled.Key
    SmsCategory.PROMOTIONS -> Icons.Filled.LocalOffer
}

fun inboxTabIcon(tab: InboxTab): ImageVector = when (tab) {
    InboxTab.PERSONAL -> Icons.Filled.Person
    InboxTab.TRANSACTIONS -> Icons.Filled.AccountBalance
    InboxTab.PROMOTIONS -> Icons.Filled.LocalOffer
    InboxTab.REMINDERS -> Icons.AutoMirrored.Filled.EventNote
}

fun formatRelativeTimestamp(
    timestamp: Long,
    nowMillis: Long = System.currentTimeMillis()
): String {
    if (timestamp <= 0L) return ""
    val now = Calendar.getInstance().apply { timeInMillis = nowMillis }
    val target = Calendar.getInstance().apply { timeInMillis = timestamp }
    val yesterdayCal = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }

    val sameYear = now.get(Calendar.YEAR) == target.get(Calendar.YEAR)
    val sameDay = sameYear && now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
    val isYesterday = yesterdayCal.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        yesterdayCal.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
    val timeText = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(timestamp))

    return when {
        sameDay -> "Today, $timeText"
        isYesterday -> "Yesterday, $timeText"
        sameYear -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(timestamp))
        else -> SimpleDateFormat("dd/MM/yy", Locale.getDefault()).format(Date(timestamp))
    }
}

fun formatChatDateDivider(timestamp: Long): String {
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = timestamp }
    val sameYear = now.get(Calendar.YEAR) == target.get(Calendar.YEAR)
    val sameDay = sameYear && now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
    val yesterday = sameYear && now.get(Calendar.DAY_OF_YEAR) - target.get(Calendar.DAY_OF_YEAR) == 1

    return when {
        sameDay -> "Today"
        yesterday -> "Yesterday"
        sameYear -> SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date(timestamp))
        else -> SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(timestamp))
    }
}

fun formatBubbleTime(timestamp: Long): String {
    return SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(timestamp))
}

private val avatarDltPrefixedRegex = Regex(
    """^[A-Za-z]{2}-([A-Za-z0-9]{3,11})(?:-[STPGstpg])?$"""
)
private val avatarDltSuffixOnlyRegex = Regex(
    """^([A-Za-z0-9]{3,11})-[STPGstpg]$"""
)

fun computeSenderAvatarInitials(displayName: String): String {
    val clean = displayName.trim()
    if (clean.isEmpty()) return ""

    // 1. Indian TRAI DLT header with 2-letter operator/circle prefix (e.g. VM-HDFCBK, AD-SBIINB-T)
    val dltMatch = avatarDltPrefixedRegex.matchEntire(clean)
        ?: avatarDltSuffixOnlyRegex.matchEntire(clean)
    if (dltMatch != null) {
        val coreLetters = dltMatch.groupValues[1].filter { it.isLetter() }
        return coreLetters.take(2).uppercase(Locale.US)
    }

    // 2. Contact / sender names: first letters of first two words, or first 2 letters of single word
    val letterWords = clean
        .split(Regex("""[\s-]+"""))
        .mapNotNull { token ->
            val lettersOnly = token.filter { it.isLetter() }
            lettersOnly.takeIf { it.isNotEmpty() }
        }

    return when {
        letterWords.size >= 2 ->
            "${letterWords[0].first().uppercaseChar()}${letterWords[1].first().uppercaseChar()}"
        letterWords.size == 1 ->
            letterWords[0].take(2).uppercase(Locale.getDefault())
        else -> ""
    }
}

@Composable
fun SenderAvatar(
    displayName: String,
    category: SmsCategory,
    size: Dp = 46.dp,
    modifier: Modifier = Modifier
) {
    val semantics = LocalSmsSemanticColors.current
    val cs = MaterialTheme.colorScheme

    val (containerColor, contentColor) = when (category) {
        SmsCategory.TRANSACTIONS -> cs.secondaryContainer to cs.onSecondaryContainer
        SmsCategory.OTPS -> semantics.otpContainer to semantics.onOtpContainer
        SmsCategory.PROMOTIONS -> semantics.promoContainer to semantics.onPromoContainer
        SmsCategory.PERSONAL -> {
            val palette = listOf(
                cs.primaryContainer to cs.onPrimaryContainer,
                cs.secondaryContainer to cs.onSecondaryContainer,
                cs.tertiaryContainer to cs.onTertiaryContainer
            )
            palette[abs(displayName.hashCode()) % palette.size]
        }
    }

    val initials = remember(displayName) {
        computeSenderAvatarInitials(displayName)
    }

    val cornerRadius = if (size <= 40.dp) 12.dp else 14.dp
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val baseSp = if (size <= 40.dp) 14f else 16f
    val maxEffectiveSp = if (size <= 40.dp) 18f else 21f
    val avatarFontSize = ((baseSp * fontScale).coerceAtMost(maxEffectiveSp) / fontScale).sp
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        if (initials.isNotEmpty()) {
            Text(
                text = initials,
                style = (if (size <= 40.dp) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium)
                    .copy(fontSize = avatarFontSize, lineHeight = avatarFontSize * 1.15f),
                fontWeight = FontWeight.Bold,
                color = contentColor,
                maxLines = 1,
                softWrap = false
            )
        } else {
            Icon(
                imageVector = categoryIcon(category),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(size * 0.48f)
            )
        }
    }
}

@Composable
fun CompactActionPill(
    text: String,
    onClick: () -> Unit,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    leadingIconDescription: String? = null,
    trailingIcon: ImageVector? = null,
    border: BorderStroke? = null,
    textStyle: TextStyle = MaterialTheme.typography.labelMedium,
    cornerRadius: Dp = 9.dp,
    testTag: String? = null
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .clickable(onClick = onClick)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
    ) {
        Surface(
            shape = shape,
            color = containerColor,
            border = border,
            modifier = Modifier.heightIn(min = 34.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = leadingIconDescription,
                        tint = contentColor,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Text(
                    text = text,
                    style = textStyle,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (trailingIcon != null) {
                    Icon(
                        imageVector = trailingIcon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun OtpCopyPill(
    otpCode: String,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "copy_otp_button"
) {
    val semantics = LocalSmsSemanticColors.current
    val haptic = LocalHapticFeedback.current
    var copiedRecently by remember(otpCode) { mutableStateOf(false) }

    LaunchedEffect(copiedRecently) {
        if (copiedRecently) {
            delay(2000L)
            copiedRecently = false
        }
    }

    val bgColor by animateColorAsState(
        targetValue = if (copiedRecently) semantics.creditContainer else semantics.otpContainer,
        label = "otp_pill_bg"
    )
    val fgColor by animateColorAsState(
        targetValue = if (copiedRecently) semantics.onCreditContainer else semantics.onOtpContainer,
        label = "otp_pill_fg"
    )

    CompactActionPill(
        text = if (copiedRecently) "Copied $otpCode" else "Copy $otpCode",
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            copiedRecently = true
            onCopy()
        },
        containerColor = bgColor,
        contentColor = fgColor,
        leadingIcon = if (copiedRecently) Icons.Filled.Check else Icons.Filled.ContentCopy,
        leadingIconDescription = stringResource(R.string.copy_otp, otpCode),
        border = BorderStroke(1.dp, fgColor.copy(alpha = 0.22f)),
        textStyle = OtpCodeTextStyle.copy(
            fontSize = MaterialTheme.typography.labelMedium.fontSize,
            lineHeight = MaterialTheme.typography.labelMedium.lineHeight,
            letterSpacing = 0.6.sp
        ),
        cornerRadius = 9.dp,
        testTag = testTag,
        modifier = modifier
    )
}

@Composable
fun InlineOtpReminderIcons(
    hasOtp: Boolean,
    hasReminder: Boolean,
    threadId: Long,
    modifier: Modifier = Modifier
) {
    if (!hasOtp && !hasReminder) return
    val cs = MaterialTheme.colorScheme
    val semantics = LocalSmsSemanticColors.current

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (hasOtp) {
            Icon(
                imageVector = Icons.Filled.Key,
                contentDescription = stringResource(R.string.badge_otp),
                tint = semantics.otpAccent,
                modifier = Modifier
                    .size(15.dp)
                    .testTag("thread_badge_otp_$threadId")
            )
        }
        if (hasReminder) {
            Icon(
                imageVector = Icons.Filled.Alarm,
                contentDescription = stringResource(R.string.badge_reminder),
                tint = cs.secondary,
                modifier = Modifier
                    .size(15.dp)
                    .testTag("thread_badge_reminder_$threadId")
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransactionBadgesRow(
    info: TransactionInfo,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    hasOtp: Boolean = false,
    hasReminder: Boolean = false,
    threadId: Long = -1L
) {
    val semantics = LocalSmsSemanticColors.current
    val cs = MaterialTheme.colorScheme
    val pillHorizontalPadding = if (compact) 6.dp else 8.dp
    val pillVerticalPadding = if (compact) 2.dp else 4.dp
    val itemSpacing = if (compact) 5.dp else 6.dp

    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(itemSpacing),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Bank / UPI issuer pill
        if (!info.bankName.isNullOrBlank()) {
            Surface(
                modifier = Modifier.align(Alignment.CenterVertically),
                shape = RoundedCornerShape(if (compact) 6.dp else 8.dp),
                color = cs.surfaceContainerHigh
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = pillHorizontalPadding, vertical = pillVerticalPadding),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AccountBalance,
                        contentDescription = null,
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = buildString {
                            append(info.bankName)
                            if (!info.accountHint.isNullOrBlank()) {
                                append(" ")
                                append(info.accountHint)
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Amount + Direction semantic pill
        val (dirBg, dirFg, dirLabel, dirIcon) = transactionDirectionVisuals(info.direction)

        Surface(
            modifier = Modifier.align(Alignment.CenterVertically),
            shape = RoundedCornerShape(if (compact) 6.dp else 8.dp),
            color = dirBg
        ) {
            Row(
                modifier = Modifier.padding(horizontal = pillHorizontalPadding, vertical = pillVerticalPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = dirIcon,
                    contentDescription = dirLabel,
                    tint = dirFg,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = if (!info.amountDisplay.isNullOrBlank()) {
                        "$dirLabel ${info.amountDisplay}"
                    } else {
                        dirLabel
                    },
                    style = if (compact) {
                        AmountBadgeTextStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize)
                    } else {
                        AmountBadgeTextStyle
                    },
                    color = dirFg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (hasOtp || hasReminder) {
            InlineOtpReminderIcons(
                hasOtp = hasOtp,
                hasReminder = hasReminder,
                threadId = threadId,
                modifier = Modifier.align(Alignment.CenterVertically)
            )
        }
    }
}

@Composable
fun InlineTransactionAmountBadge(
    info: TransactionInfo,
    threadId: Long,
    modifier: Modifier = Modifier
) {
    val (dirBg, dirFg, dirLabel, dirIcon) = transactionDirectionVisuals(info.direction)
    val labelText = if (!info.amountDisplay.isNullOrBlank()) {
        "$dirLabel ${info.amountDisplay}"
    } else {
        dirLabel
    }

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = dirBg,
        modifier = modifier.testTag("thread_badge_tx_$threadId")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(
                imageVector = dirIcon,
                contentDescription = dirLabel,
                tint = dirFg,
                modifier = Modifier.size(11.dp)
            )
            Text(
                text = labelText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum"
                ),
                color = dirFg,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip
            )
        }
    }
}

@Composable
private fun transactionDirectionVisuals(
    direction: TransactionDirection
): Quad<Color, Color, String, ImageVector> {
    val semantics = LocalSmsSemanticColors.current
    val cs = MaterialTheme.colorScheme
    return when (direction) {
        TransactionDirection.DEBIT -> Quad(
            semantics.debitContainer,
            semantics.onDebitContainer,
            stringResource(R.string.tx_debited),
            Icons.AutoMirrored.Filled.CallMade
        )
        TransactionDirection.CREDIT -> Quad(
            semantics.creditContainer,
            semantics.onCreditContainer,
            stringResource(R.string.tx_credited),
            Icons.AutoMirrored.Filled.CallReceived
        )
        TransactionDirection.INFO -> Quad(
            cs.primaryContainer,
            cs.onPrimaryContainer,
            stringResource(R.string.tx_alert),
            Icons.Filled.AccountBalance
        )
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
fun StatusIconBadge(
    icon: ImageVector,
    contentDescription: String,
    containerColor: Color,
    iconTint: Color,
    testTag: String,
    badgeSize: Dp = 20.dp,
    iconSize: Dp = 12.dp,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = containerColor,
        modifier = modifier
            .size(badgeSize)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
fun ConversationStatusBadgesRow(
    isPinned: Boolean,
    hasOtp: Boolean,
    hasStarred: Boolean,
    hasReminder: Boolean,
    threadId: Long,
    modifier: Modifier = Modifier
) {
    if (!isPinned && !hasOtp && !hasStarred && !hasReminder) return
    val cs = MaterialTheme.colorScheme
    val semantics = LocalSmsSemanticColors.current

    Row(
        modifier = modifier.testTag("conversation_badges_$threadId"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (isPinned) {
            StatusIconBadge(
                icon = Icons.Filled.PushPin,
                contentDescription = stringResource(R.string.badge_pinned),
                containerColor = cs.primaryContainer,
                iconTint = cs.onPrimaryContainer,
                testTag = "thread_badge_pinned_$threadId"
            )
        }
        if (hasOtp) {
            StatusIconBadge(
                icon = Icons.Filled.Key,
                contentDescription = stringResource(R.string.badge_otp),
                containerColor = semantics.otpContainer,
                iconTint = semantics.onOtpContainer,
                testTag = "thread_badge_otp_$threadId"
            )
        }
        if (hasStarred) {
            StatusIconBadge(
                icon = Icons.Filled.Star,
                contentDescription = stringResource(R.string.badge_starred),
                containerColor = cs.tertiaryContainer,
                iconTint = cs.onTertiaryContainer,
                testTag = "thread_badge_starred_$threadId"
            )
        }
        if (hasReminder) {
            StatusIconBadge(
                icon = Icons.Filled.Alarm,
                contentDescription = stringResource(R.string.badge_reminder),
                containerColor = cs.secondaryContainer,
                iconTint = cs.onSecondaryContainer,
                testTag = "thread_badge_reminder_$threadId"
            )
        }
    }
}

@Composable
fun MessageStatusBadgesRow(
    hasOtp: Boolean,
    isStarred: Boolean,
    hasReminder: Boolean,
    messageId: Long,
    isOnOutgoingBubble: Boolean,
    modifier: Modifier = Modifier
) {
    if (!hasOtp && !isStarred && !hasReminder) return
    val cs = MaterialTheme.colorScheme
    val semantics = LocalSmsSemanticColors.current
    val outgoingBg = semantics.onOutgoingBubble.copy(alpha = 0.20f)
    val outgoingFg = semantics.onOutgoingBubble

    Row(
        modifier = modifier.testTag("message_badges_$messageId"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (hasOtp) {
            StatusIconBadge(
                icon = Icons.Filled.Key,
                contentDescription = stringResource(R.string.badge_otp),
                containerColor = if (isOnOutgoingBubble) outgoingBg else semantics.otpContainer,
                iconTint = if (isOnOutgoingBubble) outgoingFg else semantics.onOtpContainer,
                testTag = "msg_badge_otp_$messageId",
                badgeSize = 18.dp,
                iconSize = 11.dp
            )
        }
        if (isStarred) {
            StatusIconBadge(
                icon = Icons.Filled.Star,
                contentDescription = stringResource(R.string.badge_starred),
                containerColor = if (isOnOutgoingBubble) outgoingBg else cs.tertiaryContainer,
                iconTint = if (isOnOutgoingBubble) outgoingFg else cs.onTertiaryContainer,
                testTag = "msg_badge_starred_$messageId",
                badgeSize = 18.dp,
                iconSize = 11.dp
            )
        }
        if (hasReminder) {
            StatusIconBadge(
                icon = Icons.Filled.Alarm,
                contentDescription = stringResource(R.string.badge_reminder),
                containerColor = if (isOnOutgoingBubble) outgoingBg else cs.secondaryContainer,
                iconTint = if (isOnOutgoingBubble) outgoingFg else cs.onSecondaryContainer,
                testTag = "msg_badge_reminder_$messageId",
                badgeSize = 18.dp,
                iconSize = 11.dp
            )
        }
    }
}

@Composable
fun DefaultSmsSetupBanner(
    onSetDefaultClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("default_sms_banner"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cs.primaryContainer),
        border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.2f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = cs.primary,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Sms,
                                contentDescription = null,
                                tint = cs.onPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.default_sms_banner_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = cs.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.default_sms_banner_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("dismiss_default_banner_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Dismiss banner",
                        tint = cs.onPrimaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = onSetDefaultClick,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("set_default_sms_button")
            ) {
                Text(stringResource(R.string.set_default_sms_action))
            }
        }
    }
}

@Composable
fun PermissionOnboardingView(
    isDefaultSmsApp: Boolean,
    onGrantPermissions: () -> Unit,
    onSetDefaultSms: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val semantics = LocalSmsSemanticColors.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerLow),
            border = BorderStroke(1.dp, semantics.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_offline_inbox_art_1796883693415),
                    contentDescription = "Offline sorted SMS illustration",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .clip(RoundedCornerShape(16.dp))
                )
                Spacer(modifier = Modifier.height(18.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = semantics.privacyBadgeContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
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
                            text = stringResource(R.string.privacy_offline_badge),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = semantics.onPrivacyBadgeContainer
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.grant_permissions_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = cs.onSurface,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.grant_permissions_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(20.dp))
                Button(
                    onClick = onGrantPermissions,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("grant_permissions_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.grant_permissions_action))
                }
                if (!isDefaultSmsApp) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onSetDefaultSms,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("onboarding_default_sms_button")
                    ) {
                        Text(stringResource(R.string.default_sms_banner_title))
                    }
                }
            }
        }
    }
}

@Composable
fun CategoryEmptyState(
    category: SmsCategory,
    searchQuery: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = cs.surfaceContainerHigh,
            modifier = Modifier.size(68.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = categoryIcon(category),
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(32.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = if (searchQuery.isNotBlank()) {
                "No matches for \"$searchQuery\""
            } else {
                "No ${category.label} messages yet"
            },
            style = MaterialTheme.typography.titleMedium,
            color = cs.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (searchQuery.isNotBlank()) {
                "Try searching a contact name, phone number, bank name, or OTP code."
            } else when (category) {
                SmsCategory.PERSONAL -> "Conversations with your contacts and 10-digit numbers will appear here."
                SmsCategory.TRANSACTIONS -> "Bank, UPI, debit, credit, and balance alerts are automatically grouped here."
                SmsCategory.OTPS -> "Verification codes with 1-tap Copy OTP pills will appear here."
                SmsCategory.PROMOTIONS -> "Bulk offers and marketing sender IDs stay quietly tucked away here."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun SenderCategoryOverrideDialog(
    senderDisplayName: String,
    currentCategory: SmsCategory?,
    isManualOverride: Boolean,
    onSelectCategory: (SmsCategory) -> Unit,
    onResetAuto: () -> Unit,
    onDismiss: () -> Unit,
    titleOverride: String? = null,
    subtitleOverride: String? = null
) {
    val inboxCategories = remember {
        listOf(SmsCategory.PERSONAL, SmsCategory.TRANSACTIONS, SmsCategory.PROMOTIONS)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = titleOverride ?: "Sort \"$senderDisplayName\"",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = subtitleOverride
                        ?: "Choose which tab future and existing messages from this sender appear in:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                inboxCategories.forEach { cat ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onSelectCategory(cat)
                                onDismiss()
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp)
                            .testTag("override_category_${cat.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = currentCategory == cat,
                            onClick = null
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Icon(
                            imageVector = categoryIcon(cat),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = cat.label,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (isManualOverride) {
                FilledTonalButton(
                    onClick = {
                        onResetAuto()
                        onDismiss()
                    },
                    modifier = Modifier.testTag("reset_auto_category_button")
                ) {
                    Text(stringResource(R.string.reset_auto_category))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
