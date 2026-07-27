package com.sarqyt.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Sarqyt brand colors
val SarqytGreen = Color(0xFF10B981)
val SarqytGreenDark = Color(0xFF059669)
val SarqytGreenDarker = Color(0xFF064E3B)
val SarqytGreenLight = Color(0xFFD1FAE5)
val SarqytGreenExtraLight = Color(0xFFECFDF5)
val KaspiYellow = Color(0xFFF1C40F)

// Light palette
val SlateBackground = Color(0xFFF8FAFC)
val SlateCard = Color(0xFFFFFFFF)
val SlateText = Color(0xFF1E293B)
val SlateTextMuted = Color(0xFF64748B)
val SlateTextLight = Color(0xFF94A3B8)
val SlateBorder = Color(0xFFE2E8F0)

// Dark palette
val DarkBackground = Color(0xFF0F172A)
val DarkCard = Color(0xFF1E293B)
val DarkText = Color(0xFFF1F5F9)
val DarkTextMuted = Color(0xFF94A3B8)
val DarkTextLight = Color(0xFF64748B)
val DarkBorder = Color(0xFF334155)

private val LightColorScheme = lightColorScheme(
    primary = SarqytGreen,
    onPrimary = Color.White,
    primaryContainer = SarqytGreenLight,
    secondary = SarqytGreenDark,
    background = SlateBackground,
    surface = SlateCard,
    onBackground = SlateText,
    onSurface = SlateText,
    outline = SlateBorder
)

private val DarkColorScheme = darkColorScheme(
    primary = SarqytGreen,
    onPrimary = Color.White,
    primaryContainer = SarqytGreenDarker,
    secondary = SarqytGreen,
    background = DarkBackground,
    surface = DarkCard,
    onBackground = DarkText,
    onSurface = DarkText,
    outline = DarkBorder
)

/**
 * Актуальный флаг тёмной темы с учётом ручного переопределения в профиле.
 * Экраны должны читать его вместо isSystemInDarkTheme().
 */
val LocalDarkTheme = staticCompositionLocalOf { false }

@Composable
fun SarqytTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalDarkTheme provides darkTheme) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
            content = content
        )
    }
}
