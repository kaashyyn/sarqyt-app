package com.sarqyt.android.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

// Sarqyt brand colors matching index.html
val SarqytGreen = Color(0xFF10B981)
val SarqytGreenDark = Color(0xFF059669)
val SarqytGreenDarker = Color(0xFF064E3B)
val SarqytGreenLight = Color(0xFFD1FAE5)
val SarqytGreenExtraLight = Color(0xFFECFDF5)
val SlateBackground = Color(0xFFF8FAFC)
val SlateCard = Color(0xFFFFFFFF)
val SlateText = Color(0xFF1E293B)
val SlateTextMuted = Color(0xFF64748B)
val SlateTextLight = Color(0xFF94A3B8)
val SlateBorder = Color(0xFFE2E8F0)
val KaspiYellow = Color(0xFFF1C40F)

private val SarqytColorScheme = lightColorScheme(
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

@Composable
fun SarqytTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SarqytColorScheme,
        content = content
    )
}
