package com.sarqyt.ui.screen

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.icons.SqUi
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Фото на весь экран, как в карточке товара маркетплейса: чёрный фон,
 * щипок и двойное касание увеличивают, увеличенное двигается пальцем,
 * смахивание вниз или крестик закрывают.
 */
@Composable
internal fun PhotoViewer(url: String, description: String, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = com.sarqyt.platform.fullScreenDialogProperties()) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        var size by remember { mutableStateOf(IntSize.Zero) }
        val dragY = remember { Animatable(0f) }
        val scope = rememberCoroutineScope()
        val dismissPx = with(LocalDensity.current) { 120.dp.toPx() }

        // Увеличенное фото не уезжает за свои края.
        fun clamp(o: Offset, s: Float): Offset {
            val maxX = (size.width * (s - 1f)) / 2f
            val maxY = (size.height * (s - 1f)) / 2f
            return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
        }

        val transform = rememberTransformableState { zoom, pan, _ ->
            val next = (scale * zoom).coerceIn(1f, 5f)
            scale = next
            offset = if (next == 1f) Offset.Zero else clamp(offset + pan, next)
        }
        // Пока тянут вниз, фон светлеет — видно, что фото сейчас закроется.
        val backdrop = (1f - abs(dragY.value) / (dismissPx * 3f)).coerceIn(0.4f, 1f)

        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = backdrop)).onSizeChanged { size = it }) {
            AsyncImage(
                model = url,
                contentDescription = description,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onDoubleTap = { tap ->
                            if (scale > 1f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                // Увеличиваем туда, куда коснулись.
                                val target = 2.5f
                                val center = Offset(size.width / 2f, size.height / 2f)
                                scale = target
                                offset = clamp((center - tap) * (target - 1f), target)
                            }
                        })
                    }
                    .transformable(transform, canPan = { scale > 1f })
                    .draggable(
                        state = rememberDraggableState { delta -> scope.launch { dragY.snapTo(dragY.value + delta) } },
                        orientation = Orientation.Vertical,
                        enabled = scale == 1f,
                        onDragStopped = {
                            if (abs(dragY.value) > dismissPx) onClose() else dragY.animateTo(0f)
                        },
                    )
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y + dragY.value
                    },
            )
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.9f))
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(SqUi.Close, t("Закрыть", "Жабу", "Close"), tint = Color.Black, modifier = Modifier.size(24.dp))
            }
        }
    }
}
