package com.sarqyt.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource
import sarqyt.shared.generated.resources.Res
import sarqyt.shared.generated.resources.sarqyt_splash_art
import sarqyt.shared.generated.resources.sarqyt_splash_ipad_landscape

/**
 * Заставка запуска — общая для покупательского приложения и кабинета
 * партнёра. Оба продукта открываются одинаково: та же картинка, та же
 * выдержка, то же затухание. Кабинет жил без неё и на холодном старте
 * показывал экран «Возвращаем вас в кабинет» — служебное состояние
 * вместо первого кадра продукта.
 *
 * Заставка держится, пока поднимается сохранённая сессия, но не меньше
 * [SPLASH_MINIMUM_MS]: на быстром старте она иначе моргает, а моргание
 * читается как сбой, а не как запуск.
 */
private const val SPLASH_MINIMUM_MS = 250L

/** Столько длится затухание — ровно `exit` анимации ниже. */
private const val SPLASH_FADE_MS = 150L

@Stable
class SarqytSplashState internal constructor(enabled: Boolean) {
    /** Картинка на экране. Снимается первой, [finished] — после затухания. */
    var visible by mutableStateOf(enabled)
        internal set

    /**
     * Заставка отыграла и ушла. До этого момента дерево под ней строить
     * незачем: непрозрачная картинка всё равно его закрывает, а работа
     * CPU/GPU на холодном старте заметна.
     */
    var finished by mutableStateOf(!enabled)
        internal set

    internal var minimumElapsed by mutableStateOf(false)
}

/**
 * @param restoring идёт восстановление сессии — заставку держим дольше
 *   минимальной выдержки, чтобы экран входа не мелькнул у того, кто уже вошёл.
 * @param enabled `false` — заставки нет вовсе (режим съёмки картинок
 *   для магазинов: на снимках нужен сам продукт).
 */
@Composable
fun rememberSarqytSplash(restoring: Boolean, enabled: Boolean = true): SarqytSplashState {
    val state = remember { SarqytSplashState(enabled) }

    LaunchedEffect(enabled) {
        if (!enabled) return@LaunchedEffect
        delay(SPLASH_MINIMUM_MS)
        state.minimumElapsed = true
    }

    LaunchedEffect(enabled, restoring, state.minimumElapsed) {
        if (enabled && !restoring && state.minimumElapsed) {
            state.visible = false
            delay(SPLASH_FADE_MS)
            state.finished = true
        }
    }

    return state
}

/**
 * @param artwork своя картинка заставки; `null` — прежний рисунок
 *   (его оставляет партнёрское приложение, редизайн его не касался).
 */
@Composable
fun SarqytSplash(state: SarqytSplashState, artwork: (@Composable () -> Unit)? = null) {
    AnimatedVisibility(
        visible = state.visible,
        modifier = Modifier.fillMaxSize(),
        enter = fadeIn(tween(120)) + scaleIn(
            animationSpec = tween(180),
            initialScale = 0.96f,
        ),
        exit = fadeOut(tween(SPLASH_FADE_MS.toInt())) + scaleOut(
            animationSpec = tween(SPLASH_FADE_MS.toInt()),
            targetScale = 1.025f,
        ),
    ) {
        if (artwork != null) artwork() else SplashArtwork()
    }
}

@Composable
private fun SplashArtwork() {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val artwork = if (maxWidth > maxHeight) {
            Res.drawable.sarqyt_splash_ipad_landscape
        } else {
            Res.drawable.sarqyt_splash_art
        }
        Image(
            painter = painterResource(artwork),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
