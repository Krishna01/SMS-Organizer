package com.example.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class SmsSemanticColors(
    val debitContainer: Color,
    val onDebitContainer: Color,
    val creditContainer: Color,
    val onCreditContainer: Color,
    val otpContainer: Color,
    val onOtpContainer: Color,
    val otpAccent: Color,
    val promoContainer: Color,
    val onPromoContainer: Color,
    val outgoingBubble: Color,
    val onOutgoingBubble: Color,
    val incomingBubble: Color,
    val onIncomingBubble: Color,
    val privacyBadgeContainer: Color,
    val onPrivacyBadgeContainer: Color,
    val cardBorder: Color
)

// 1. CRISP EDITORIAL (Default)
val EditorialLightColors = lightColorScheme(
    primary = Color(0xFF1D4ED8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = Color(0xFF0F766E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCCFBF1),
    onSecondaryContainer = Color(0xFF134E4A),
    tertiary = Color(0xFFD97706),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFEF3C7),
    onTertiaryContainer = Color(0xFF78350F),
    background = Color(0xFFF6F8FC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFEAF0F8),
    onSurfaceVariant = Color(0xFF475569),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = Color(0xFFF1F5F9),
    surfaceContainerHigh = Color(0xFFE8EEF6),
    surfaceContainerHighest = Color(0xFFDEE7F2),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

val EditorialDarkColors = darkColorScheme(
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF0A2457),
    primaryContainer = Color(0xFF1E3A8A),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF2DD4BF),
    onSecondary = Color(0xFF042F2E),
    secondaryContainer = Color(0xFF115E59),
    onSecondaryContainer = Color(0xFFCCFBF1),
    tertiary = Color(0xFFFBBF24),
    onTertiary = Color(0xFF451A03),
    tertiaryContainer = Color(0xFF78350F),
    onTertiaryContainer = Color(0xFFFEF3C7),
    background = Color(0xFF0B1120),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF111827),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLowest = Color(0xFF090E1A),
    surfaceContainerLow = Color(0xFF111827),
    surfaceContainer = Color(0xFF162033),
    surfaceContainerHigh = Color(0xFF1E2B42),
    surfaceContainerHighest = Color(0xFF273652),
    outline = Color(0xFF334155),
    outlineVariant = Color(0xFF1E293B),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2)
)

// 2. OLED DARK PRIVACY
val OledDarkColors = darkColorScheme(
    primary = Color(0xFF22D3EE),
    onPrimary = Color(0xFF00242B),
    primaryContainer = Color(0xFF083344),
    onPrimaryContainer = Color(0xFFCFFAFE),
    secondary = Color(0xFF34D399),
    onSecondary = Color(0xFF022C22),
    secondaryContainer = Color(0xFF064E3B),
    onSecondaryContainer = Color(0xFFD1FAE5),
    tertiary = Color(0xFFFACC15),
    onTertiary = Color(0xFF422006),
    tertiaryContainer = Color(0xFF422006),
    onTertiaryContainer = Color(0xFFFEF9C3),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF12161D),
    onSurfaceVariant = Color(0xFF9CA3AF),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0B0D12),
    surfaceContainer = Color(0xFF11141B),
    surfaceContainerHigh = Color(0xFF181C25),
    surfaceContainerHighest = Color(0xFF202531),
    outline = Color(0xFF2D3340),
    outlineVariant = Color(0xFF1A1E27),
    error = Color(0xFFFB7185),
    onError = Color(0xFF4C0519),
    errorContainer = Color(0xFF4C0519),
    onErrorContainer = Color(0xFFFFE4E6)
)

val OledLightFallbackColors = lightColorScheme(
    primary = Color(0xFF0891B2),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCFFAFE),
    onPrimaryContainer = Color(0xFF164E63),
    secondary = Color(0xFF059669),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD1FAE5),
    onSecondaryContainer = Color(0xFF064E3B),
    tertiary = Color(0xFFCA8A04),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFEF9C3),
    onTertiaryContainer = Color(0xFF713F12),
    background = Color(0xFFF8FAFB),
    onBackground = Color(0xFF090D16),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF090D16),
    surfaceVariant = Color(0xFFECF1F4),
    onSurfaceVariant = Color(0xFF4B5563),
    surfaceContainerLow = Color(0xFFF4F7F9),
    surfaceContainer = Color(0xFFEDF2F5),
    surfaceContainerHigh = Color(0xFFE3EAEF),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0)
)

// 3. WARM ORGANIC DAYLIGHT
val WarmOrganicLightColors = lightColorScheme(
    primary = Color(0xFFC2593F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFCE4DC),
    onPrimaryContainer = Color(0xFF6B2412),
    secondary = Color(0xFF3F7D58),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDCF2E4),
    onSecondaryContainer = Color(0xFF19452B),
    tertiary = Color(0xFFB7791F),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFAECD2),
    onTertiaryContainer = Color(0xFF5F3A05),
    background = Color(0xFFFAF6F0),
    onBackground = Color(0xFF1F1A17),
    surface = Color(0xFFFFFDF9),
    onSurface = Color(0xFF1F1A17),
    surfaceVariant = Color(0xFFF1E9DF),
    onSurfaceVariant = Color(0xFF5D534B),
    surfaceContainerLowest = Color(0xFFFFFDF9),
    surfaceContainerLow = Color(0xFFF8F2EA),
    surfaceContainer = Color(0xFFF3ECE2),
    surfaceContainerHigh = Color(0xFFECE3D6),
    surfaceContainerHighest = Color(0xFFE4D9C9),
    outline = Color(0xFFD5C8B8),
    outlineVariant = Color(0xFFE8DED1),
    error = Color(0xFFC53030),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF742A2A)
)

val WarmOrganicDarkColors = darkColorScheme(
    primary = Color(0xFFE88B73),
    onPrimary = Color(0xFF471509),
    primaryContainer = Color(0xFF7C2E1B),
    onPrimaryContainer = Color(0xFFFCE4DC),
    secondary = Color(0xFF7BC499),
    onSecondary = Color(0xFF0E341D),
    secondaryContainer = Color(0xFF235337),
    onSecondaryContainer = Color(0xFFDCF2E4),
    tertiary = Color(0xFFE9B96E),
    onTertiary = Color(0xFF3E2604),
    tertiaryContainer = Color(0xFF69430C),
    onTertiaryContainer = Color(0xFFFAECD2),
    background = Color(0xFF171310),
    onBackground = Color(0xFFF5EFE6),
    surface = Color(0xFF1F1A16),
    onSurface = Color(0xFFF5EFE6),
    surfaceVariant = Color(0xFF2D2621),
    onSurfaceVariant = Color(0xFFB5A89C),
    surfaceContainerLowest = Color(0xFF120F0C),
    surfaceContainerLow = Color(0xFF1F1A16),
    surfaceContainer = Color(0xFF26201B),
    surfaceContainerHigh = Color(0xFF302822),
    surfaceContainerHighest = Color(0xFF3A312A),
    outline = Color(0xFF4B4037),
    outlineVariant = Color(0xFF302822),
    error = Color(0xFFFCA5A5),
    onError = Color(0xFF450A0A)
)

val LightSemanticColors = SmsSemanticColors(
    debitContainer = Color(0xFFFEE2E2),
    onDebitContainer = Color(0xFFB91C1C),
    creditContainer = Color(0xFFD1FAE5),
    onCreditContainer = Color(0xFF047857),
    otpContainer = Color(0xFFFEF3C7),
    onOtpContainer = Color(0xFF92400E),
    otpAccent = Color(0xFFD97706),
    promoContainer = Color(0xFFF1F5F9),
    onPromoContainer = Color(0xFF475569),
    outgoingBubble = Color(0xFF1D4ED8),
    onOutgoingBubble = Color(0xFFFFFFFF),
    incomingBubble = Color(0xFFFFFFFF),
    onIncomingBubble = Color(0xFF0F172A),
    privacyBadgeContainer = Color(0xFFDCFCE7),
    onPrivacyBadgeContainer = Color(0xFF166534),
    cardBorder = Color(0xFFE2E8F0)
)

val DarkSemanticColors = SmsSemanticColors(
    debitContainer = Color(0xFF45121B),
    onDebitContainer = Color(0xFFFCA5A5),
    creditContainer = Color(0xFF083B2C),
    onCreditContainer = Color(0xFF6EE7B7),
    otpContainer = Color(0xFF3F2907),
    onOtpContainer = Color(0xFFFCD34D),
    otpAccent = Color(0xFFFBBF24),
    promoContainer = Color(0xFF1E293B),
    onPromoContainer = Color(0xFF94A3B8),
    outgoingBubble = Color(0xFF2563EB),
    onOutgoingBubble = Color(0xFFFFFFFF),
    incomingBubble = Color(0xFF1E293B),
    onIncomingBubble = Color(0xFFF1F5F9),
    privacyBadgeContainer = Color(0xFF064E3B),
    onPrivacyBadgeContainer = Color(0xFFA7F3D0),
    cardBorder = Color(0xFF243044)
)

val OledSemanticColors = DarkSemanticColors.copy(
    otpContainer = Color(0xFF063B32),
    onOtpContainer = Color(0xFF6EE7B7),
    otpAccent = Color(0xFF34D399),
    outgoingBubble = Color(0xFF0891B2),
    onOutgoingBubble = Color(0xFFFFFFFF),
    incomingBubble = Color(0xFF12161E),
    onIncomingBubble = Color(0xFFF8FAFC),
    cardBorder = Color(0xFF1F2430)
)

val WarmLightSemanticColors = LightSemanticColors.copy(
    outgoingBubble = Color(0xFFC2593F),
    onOutgoingBubble = Color(0xFFFFFFFF),
    incomingBubble = Color(0xFFFFFDF9),
    onIncomingBubble = Color(0xFF1F1A17),
    promoContainer = Color(0xFFF3ECE2),
    onPromoContainer = Color(0xFF5D534B),
    cardBorder = Color(0xFFE8DED1)
)

val WarmDarkSemanticColors = DarkSemanticColors.copy(
    outgoingBubble = Color(0xFFC2593F),
    onOutgoingBubble = Color(0xFFFFFFFF),
    incomingBubble = Color(0xFF2A231E),
    onIncomingBubble = Color(0xFFF5EFE6),
    cardBorder = Color(0xFF3A312A)
)

val LocalSmsSemanticColors = staticCompositionLocalOf { LightSemanticColors }
