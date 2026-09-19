package com.sarqyt.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Возврат свайпом от левого края экрана — страница едет за пальцем.
 *
 * На iOS «назад» ведут двумя способами: кнопкой и жестом от края, и
 * второй для многих — основной. Системного жеста у нас нет: полноэкранные
 * слои приложения рисует Compose поверх вкладок, а не `UINavigationController`,
 * которому этот жест принадлежит.
 *
 * Жест начинается только у самого края ([EDGE]) — дальше по экрану
 * горизонтальные карусели и карта должны получать касание как обычно.
 * Пока палец на экране, страница сдвигается вместе с ним ([progress]:
 * 0 — на месте, 1 — за правым краем). Отпустили дальше [DISMISS_FRACTION]
 * ширины или резким броском — [onBack], и уезд доигрывает тот, кто
 * анимирует закрытие. Иначе страница возвращается на место.
 *
 * Перехват идёт в [PointerEventPass.Initial], то есть до того, как жест
 * увидят карусели и списки под слоем: иначе тяга от края читалась бы
 * как прокрутка ленты.
 */
fun Modifier.swipeBackFromLeftEdge(
    progress: Animatable<Float, AnimationVector1D>,
    scope: CoroutineScope,
    enabled: Boolean = true,
    onBack: () -> Unit,
): Modifier = if (!enabled) this else pointerInput(onBack) {
    val edge = EDGE.toPx()
    val slop = viewConfiguration.touchSlop
    val flingVelocity = FLING_VELOCITY.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (down.position.x > edge) return@awaitEachGesture
        val width = size.width.toFloat().coerceAtLeast(1f)
        val velocity = VelocityTracker()
        velocity.addPosition(down.uptimeMillis, down.position)

        var dx = 0f
        var dy = 0f
        var dragging = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            velocity.addPosition(change.uptimeMillis, change.position)

            dx += change.positionChange().x
            dy += change.positionChange().y

            if (!dragging) {
                // Движение вниз — это прокрутка, начатая у края, а не возврат.
                if (abs(dy) > abs(dx) && abs(dy) > slop) return@awaitEachGesture
                if (dx > slop) dragging = true
            }
            if (dragging) {
                change.consume()
                val fraction = (dx / width).coerceIn(0f, 1f)
                scope.launch { progress.snapTo(fraction) }
            }
        }
        if (!dragging) return@awaitEachGesture

        val thrown = velocity.calculateVelocity().x > flingVelocity
        if (thrown || dx / width > DISMISS_FRACTION) {
            onBack()
        } else {
            scope.launch { progress.animateTo(0f, tween(SETTLE_MS)) }
        }
    }
}

/** Ширина полосы у края, с которой начинается жест. */
private val EDGE = 24.dp

/** Дальше этой доли ширины отпущенная страница закрывается. */
private const val DISMISS_FRACTION = 0.35f

/** Бросок быстрее этого закрывает страницу, даже если протащили мало. */
private val FLING_VELOCITY = 600.dp

private const val SETTLE_MS = 220
