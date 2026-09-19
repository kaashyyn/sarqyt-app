package com.sarqyt.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Возврат свайпом от левого края экрана.
 *
 * На iOS «назад» ведут двумя способами: кнопкой и жестом от края, и
 * второй для многих — основной. Системного жеста у нас нет: полноэкранные
 * слои приложения рисует Compose поверх вкладок, а не `UINavigationController`,
 * которому этот жест принадлежит. Поэтому человек, привыкший тянуть от
 * края, упирался в экран, который не реагирует, и искал кнопку глазами.
 *
 * Жест начинается только у самого края ([EDGE]) — дальше по экрану
 * горизонтальные карусели и карта должны получать касание как обычно.
 * Срабатывание — после [THRESHOLD]: короткое движение чаще всего промах,
 * а не намерение уйти назад.
 *
 * Перехват идёт в [PointerEventPass.Initial], то есть до того, как жест
 * увидят карусели и списки под слоем: иначе тяга от края читалась бы
 * как прокрутка ленты, и назад бы не срабатывало.
 *
 * @param enabled ложь — жест выключен, событие уходит обычным порядком
 */
fun Modifier.swipeBackFromLeftEdge(
    enabled: Boolean = true,
    onBack: () -> Unit,
): Modifier = if (!enabled) this else pointerInput(onBack) {
    val edge = EDGE.toPx()
    val threshold = THRESHOLD.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (down.position.x > edge) return@awaitEachGesture

        var dx = 0f
        var dy = 0f
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
            if (!change.pressed) return@awaitEachGesture

            dx += change.positionChange().x
            dy += change.positionChange().y

            // Движение вниз — это прокрутка, начатая у края, а не возврат.
            if (abs(dy) > abs(dx)) return@awaitEachGesture

            if (dx > threshold) {
                change.consume()
                onBack()
                return@awaitEachGesture
            }
            // Пока порог не взят, событие не потребляем: если человек
            // передумает и потянет вниз, список прокрутится как обычно.
            if (dx > 0) change.consume()
        }
    }
}

/** Ширина полосы у края, с которой начинается жест. */
private val EDGE = 24.dp

/** Сколько нужно протащить, чтобы это считалось возвратом. */
private val THRESHOLD = 72.dp
