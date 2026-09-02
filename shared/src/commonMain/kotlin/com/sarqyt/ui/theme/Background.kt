package com.sarqyt.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp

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

    // Орнамент тот же, что на сайте: пары бараньих рогов (қошқар мүйіз)
    // по углам и в центре плитки, ромбы-тұмарша на серединах сторон.
    // Контуры строятся один раз — дальше плитка просто повторяется.
    val horns = remember { hornsTile() }
    val diamonds = remember { diamondsTile() }
    val ornamentColor = if (isDark) Color.White else SarqytGreenDarker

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
        drawOrnament(horns, diamonds, ornamentColor, isDark)
    }
}

/** Тёмно-зелёное бренд-полотно для входа: глубина и ою, но без листьев. */
@Composable
fun Modifier.sarqytBrandBackground(): Modifier {
    val horns = remember { hornsTile() }
    val diamonds = remember { diamondsTile() }
    return drawBehind {
        drawRect(
            Brush.linearGradient(
                listOf(Color(0xFF119D70), Color(0xFF075036)),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            )
        )
        drawRect(
            Brush.radialGradient(
                listOf(Color(0xFF78D8A4).copy(alpha = 0.18f), Color.Transparent),
                center = Offset(size.width * 0.92f, size.height * 0.08f),
                radius = size.minDimension * 0.7f,
            )
        )
        drawRect(
            Brush.radialGradient(
                listOf(Color.Black.copy(alpha = 0.20f), Color.Transparent),
                center = Offset(size.width * 0.15f, size.height * 0.85f),
                radius = size.minDimension * 0.75f,
            )
        )
        drawOrnament(horns, diamonds, Color.White, true)
    }
}

// ── Орнамент ─────────────────────────────────────────────────

/** Сторона плитки. Та же, что в маске на сайте (`mask-size: 215px`). */
private val ORNAMENT_TILE = 215.dp

/** Размер, в котором нарисован сам мотив: рога и ромбы заданы в этих единицах. */
private const val MOTIF_SIZE = 220f

/**
 * Орнамент поверх фона.
 *
 * Виден на грани различимости и тает к низу экрана: наверху он держит
 * шапку и заголовок, а ниже начинается еда — фотографии боксов не должны
 * соревноваться с узором. На сайте ровно то же делает радиальная маска
 * сверху (`ornamentFade`).
 */
private fun DrawScope.drawOrnament(horns: Path, diamonds: Path, color: Color, isDark: Boolean) {
    val tile = ORNAMENT_TILE.toPx()
    val scale = tile / MOTIF_SIZE
    val stroke = Stroke(width = 2.2f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
    // Ночью узор светлее фона, днём — темнее его; в обоих случаях это
    // те же значения, что у `--sq-line-strong` на сайте.
    val baseAlpha = if (isDark) 0.13f else 0.10f

    var y = -tile
    while (y < size.height) {
        // Затухание считается по плитке, а не по каждому пикселю: узор
        // и так на грани видимости, а плавность здесь дороже точности.
        val fade = (1f - (y + tile) / size.height * 1.15f).coerceIn(0f, 1f)
        if (fade > 0.01f) {
            val paint = color.copy(alpha = baseAlpha * fade)
            var x = -tile
            while (x < size.width) {
                translate(left = x, top = y) {
                    scale(scale, scale, pivot = Offset.Zero) {
                        drawPath(horns, paint, style = stroke)
                        drawPath(diamonds, paint)
                    }
                }
                x += tile
            }
        }
        y += tile
    }
}

/**
 * Половина мотива: рог растёт от основания вверх-вбок и заворачивается
 * внутрь. Начинается ровно на оси x=0, поэтому зеркальная копия
 * стыкуется без шва — получается пара рогов, а не два отдельных завитка.
 * Кривые слово в слово те же, что в SVG на сайте.
 */
private fun horn(): Path = Path().apply {
    moveTo(0f, 16f)
    cubicTo(1f, 0f, 18f, -11f, 31f, -2f)
    cubicTo(42f, 6f, 41f, 23f, 29f, 26f)
    cubicTo(21f, 28f, 15f, 22f, 18f, 15f)
    cubicTo(21f, 9f, 28f, 10f, 30f, 15f)
}

/**
 * Все рога плитки одним контуром: розетка в центре развёрнута на 180°,
 * такие же по всем четырём углам. То, что выходит за край, дорисовывает
 * соседняя плитка — узор сходится без швов.
 */
private fun hornsTile(): Path {
    val base = horn()
    val out = Path()
    val places = listOf(
        Triple(110f, 110f, 180f),
        Triple(0f, 0f, 0f),
        Triple(MOTIF_SIZE, 0f, 0f),
        Triple(0f, MOTIF_SIZE, 0f),
        Triple(MOTIF_SIZE, MOTIF_SIZE, 0f),
    )
    for ((cx, cy, turn) in places) {
        for (mirror in listOf(1f, -1f)) {
            out.addPath(
                Path().apply {
                    addPath(base)
                    transform(
                        Matrix().apply {
                            translate(cx, cy)
                            rotateZ(turn)
                            scale(mirror, 1f)
                        },
                    )
                },
            )
        }
    }
    return out
}

/** Ромбы-тұмарша на серединах сторон плитки. */
private fun diamondsTile(): Path {
    val out = Path()
    val half = MOTIF_SIZE / 2f
    for ((cx, cy) in listOf(half to 0f, 0f to half, MOTIF_SIZE to half, half to MOTIF_SIZE)) {
        out.moveTo(cx, cy - 9f)
        out.lineTo(cx + 9f, cy)
        out.lineTo(cx, cy + 9f)
        out.lineTo(cx - 9f, cy)
        out.close()
    }
    return out
}
