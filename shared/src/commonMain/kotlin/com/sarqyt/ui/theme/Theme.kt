package com.sarqyt.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// ── Палитра ──────────────────────────────────────────────
//
// Один в один токены сайта (webApp/.../Styles.kt, `--sq-*`): приложение
// и sarqytapp.com — один продукт, и синий slate из старого прототипа
// делал их похожими на два разных сервиса. Тёмная тема — тот же
// «ночной изумруд» #07100D, что и на сайте, а не сине-серый #0F172A.

// Брендовые
val SarqytGreen = Color(0xFF10B981)      // green500
val SarqytGreenDark = Color(0xFF02625E)  // green600
val SarqytGreenDarker = Color(0xFF064E3B) // green900
val SarqytGreenLight = Color(0xFFD1FAE5)
val SarqytGreenExtraLight = Color(0xFFECFDF5)

/** Верх градиентов и свечений — им же залит логотип на сайте. */
val SarqytMint = Color(0xFF6EE7B7)       // green300
val SarqytGreenBright = Color(0xFF34D399) // green400

/** Приглушённый зелёный самого знака. Он пришёл из макета логотипа
 *  со своим цветом — подгонять его под UI значит рисовать не тот знак. */
val SarqytBrandMark = Color(0xFF5F9774)

/** Красный цвет платёжной кнопки Kaspi; не смешиваем его с акцентами Sarqyt. */
val KaspiRed = Color(0xFFF14635)

// Светлая тема (html[data-theme='light'])
val SlateBackground = Color(0xFFFFFFFF)
val SlateCard = Color(0xFFFFFFFF)
/** Подложка выделенных блоков: мятная, а не серая. */
val SlateSurfaceAlt = Color(0xFFECFDF5)
val SlateText = Color(0xFF0F172A)
val SlateTextMuted = Color(0xFF64748B)
val SlateTextLight = Color(0xFF94A3B8)
val SlateBorder = Color(0xFFF1F5F9)

// Тёмная тема (html[data-theme='dark'])
val DarkBackground = Color(0xFF07100D)
/** Приподнятый фон: шапка, нижняя навигация, липкие панели. */
val DarkBackgroundElevated = Color(0xFF0E1A16)
val DarkCard = Color(0xFF12211C)
/** Вторая поверхность: вложенные блоки внутри карточки. */
val DarkSurfaceAlt = Color(0xFF182C25)
val DarkText = Color(0xFFECF6F1)
val DarkTextMuted = Color(0xFF8FA69C)
val DarkTextLight = Color(0xFF63776E)
val DarkBorder = Color(0x17FFFFFF)

private val LightColorScheme = lightColorScheme(
    primary = SarqytGreen,
    onPrimary = Color.White,
    primaryContainer = SarqytGreenLight,
    secondary = SarqytGreenDark,
    background = SlateBackground,
    surface = SlateCard,
    surfaceVariant = SlateSurfaceAlt,
    onBackground = SlateText,
    onSurface = SlateText,
    outline = SlateBorder
)

private val DarkColorScheme = darkColorScheme(
    // Акцент на тёмном — светлее брендового, как `--sq-accent` на сайте:
    // green500 на #07100D не дотягивает по контрасту.
    primary = SarqytGreenBright,
    onPrimary = Color(0xFF04140F),
    primaryContainer = SarqytGreenDarker,
    secondary = SarqytGreenBright,
    background = DarkBackground,
    surface = DarkCard,
    surfaceVariant = DarkSurfaceAlt,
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

/**
 * Акцент для текста, иконок и рамок поверх фона темы.
 *
 * Экраны раньше писали `if (isDark) SarqytGreen else SarqytGreenDark`
 * в каждом втором месте — и половина мест про это забывала, отчего цены
 * и ссылки уезжали в тёмно-зелёный, неразличимый на ночном фоне.
 */
@Composable
fun sarqytAccent(): Color = if (LocalDarkTheme.current) SarqytGreenBright else SarqytGreenDark
