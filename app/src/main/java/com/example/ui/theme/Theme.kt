package com.example.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.model.ThemeMode
import com.example.model.ThemePalette

@Composable
fun SmsManagerTheme(
    palette: ThemePalette = ThemePalette.CRISP_EDITORIAL,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when {
        // OLED Dark Privacy defaults to pure dark unless user explicitly forces Light
        palette == ThemePalette.OLED_DARK && themeMode == ThemeMode.SYSTEM -> true
        themeMode == ThemeMode.DARK -> true
        themeMode == ThemeMode.LIGHT -> false
        else -> systemDark
    }

    val context = LocalContext.current
    val colorScheme = when (palette) {
        ThemePalette.CRISP_EDITORIAL -> if (useDark) EditorialDarkColors else EditorialLightColors
        ThemePalette.OLED_DARK -> if (useDark) OledDarkColors else OledLightFallbackColors
        ThemePalette.WARM_ORGANIC -> if (useDark) WarmOrganicDarkColors else WarmOrganicLightColors
        ThemePalette.MATERIAL_YOU -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (useDark) EditorialDarkColors else EditorialLightColors
            }
        }
    }

    val semanticColors = when (palette) {
        ThemePalette.OLED_DARK -> if (useDark) OledSemanticColors else LightSemanticColors
        ThemePalette.WARM_ORGANIC -> if (useDark) WarmDarkSemanticColors else WarmLightSemanticColors
        ThemePalette.MATERIAL_YOU -> {
            if (useDark) {
                DarkSemanticColors.copy(
                    outgoingBubble = colorScheme.primary,
                    onOutgoingBubble = colorScheme.onPrimary
                )
            } else {
                LightSemanticColors.copy(
                    outgoingBubble = colorScheme.primary,
                    onOutgoingBubble = colorScheme.onPrimary
                )
            }
        }
        ThemePalette.CRISP_EDITORIAL -> if (useDark) DarkSemanticColors else LightSemanticColors
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !useDark
                controller.isAppearanceLightNavigationBars = !useDark
            }
        }
    }

    CompositionLocalProvider(LocalSmsSemanticColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            content = content
        )
    }
}
