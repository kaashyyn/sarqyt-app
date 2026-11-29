package com.sarqyt.ui.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.floor

/** На сколько отъезжает список, когда идёт обновление. */
val SqRefreshDistance = 56.dp

/** Размер «лепесткового» спиннера. */
val SqRefreshSpinnerSize = 22.dp

private const val Spokes = 8

/** Серый системного индикатора iOS. */
private val SpokeColor = Color(0xFF8E8E93)

/**
 * Насколько сдвинуть содержимое под индикатором, px: до порога — вслед за
 * пальцем, дальше — вдвое туже и не больше чем на полторы дистанции, как
 * резинка у UIScrollView.
 */
@OptIn(ExperimentalMaterial3Api::class)
fun PullToRefreshState.pullOffset(distancePx: Float): Float {
    val f = distanceFraction.coerceAtLeast(0f)
    return if (f <= 1f) f * distancePx else (distancePx + (f - 1f) * distancePx * 0.5f).coerceAtMost(distancePx * 1.5f)
}

/**
 * Индикатор обновления в духе UIActivityIndicatorView: восемь серых
 * лепестков без подложки и тени. Пока тянут — лепестки появляются по
 * одному, при отпускании за порогом — бегут по кругу.
 */
@Composable
fun SqRefreshSpinner(progress: () -> Float, refreshing: Boolean, modifier: Modifier = Modifier) {
    val head: State<Float>? = if (refreshing) {
        rememberInfiniteTransition(label = "refresh").animateFloat(
            initialValue = 0f,
            targetValue = Spokes.toFloat(),
            animationSpec = infiniteRepeatable(tween(durationMillis = 800, easing = LinearEasing), RepeatMode.Restart),
            label = "head",
        )
    } else null
    // Для VoiceOver/TalkBack индикатор существует, только пока идёт обновление.
    val semanticsModifier = if (refreshing) Modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate } else Modifier
    Canvas(modifier.size(SqRefreshSpinnerSize).then(semanticsModifier)) {
        val p = progress().coerceIn(0f, 1f)
        if (p <= 0f && !refreshing) return@Canvas
        val visible = if (refreshing) Spokes else (p * Spokes).toInt().coerceAtLeast(1)
        val step = head?.value?.let { floor(it).toInt() % Spokes }
        val outer = size.minDimension / 2f
        val inner = outer * 0.45f
        val stroke = size.minDimension * 0.11f
        for (i in 0 until visible) {
            // У бегущего индикатора ярче «голова», хвост тускнеет; у
            // тянущегося — все лепестки ровные, а весь он проявляется.
            val alpha = if (step != null) 1f - ((step - i + Spokes) % Spokes) / Spokes.toFloat() * 0.75f else 1f
            rotate(degrees = i * 360f / Spokes - 90f) {
                drawLine(
                    color = SpokeColor.copy(alpha = alpha * p.coerceAtLeast(if (refreshing) 1f else 0f).coerceAtMost(1f)),
                    start = Offset(center.x + inner, center.y),
                    end = Offset(center.x + outer, center.y),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
