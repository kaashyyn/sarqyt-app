package com.sarqyt.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Фон приложения.
 *
 * Раньше под всем лежала плоская заливка: #07100D ночью и #F6F9F7 днём.
 * Экран из карточек на такой подложке выглядит как таблица: карточки —
 * единственное, что на нём происходит, а всё между ними мертво.
 *
 * Здесь та же подложка, но с двумя мягкими пятнами света: мятное сверху
 * слева и изумрудное снизу справа. Пятна намеренно слабые — сильнее они
 * начали бы спорить с фотографиями еды, а еда на витрине главнее фона.
 * Заметно это не как «градиент», а как глубина: края экрана темнее
 * середины, и карточка на нём лежит, а не приклеена.
 *
 * Один фон на все экраны и обе платформы — код общий, поэтому Android
 * получает ровно то же, что и iOS.
 */
@Composable
fun SarqytBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier.fillMaxSize().sarqytBackground(), content = content)
}

/**
 * Тот же фон модификатором — для экранов со своим корнем: профиль
 * рисует себя сам и в [SarqytBackground] не заворачивается.
 *
 * Рисуется через [drawBehind], а не двумя `background(...)`: положение
 * пятен задано в долях от размера экрана, а размер здесь уже известен.
 * С долями внутри `Brush.radialGradient` пятно считается от меньшей
 * стороны и на планшете сжимается в кружок посреди экрана.
 */
@Composable
fun Modifier.sarqytBackground(): Modifier {
    val isDark = LocalDarkTheme.current
    val base = if (isDark) DarkBackground else SlateBackground
    // Ночью свет добавляем, днём — подкрашиваем: на белом фоне то же
    // свечение мятой читается как грязь, а мягкая заливка — как воздух.
    val topGlow = if (isDark) SarqytMint.copy(alpha = 0.16f) else SarqytGreenExtraLight
    val bottomGlow = if (isDark) SarqytGreen.copy(alpha = 0.13f) else SarqytGreenLight.copy(alpha = 0.55f)

    return drawBehind {
        drawRect(base)
        drawRect(
            Brush.radialGradient(
                colors = listOf(topGlow, Color.Transparent),
                center = Offset(size.width * 0.12f, size.height * 0.02f),
                radius = size.minDimension * 1.15f,
            ),
        )
        drawRect(
            Brush.radialGradient(
                colors = listOf(bottomGlow, Color.Transparent),
                center = Offset(size.width * 0.95f, size.height * 0.88f),
                radius = size.minDimension * 0.95f,
            ),
        )
    }
}
