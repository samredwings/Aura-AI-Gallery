package ai.sakana.aura.gallery.presentation

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize

/**
 * Pinch zoom and zoomed pan for a single media page.
 *
 * A one-finger horizontal drag at 1x is deliberately left unconsumed so the
 * MediaViewer's parent can keep its existing previous/next swipe navigation.
 */
@Composable
internal fun ZoomableMedia(
    mediaKey: String,
    content: @Composable () -> Unit,
) {
    var scale by remember(mediaKey) { mutableFloatStateOf(MediaViewerZoomPolicy.MIN_SCALE) }
    var offset by remember(mediaKey) { mutableStateOf(Offset.Zero) }
    var viewport by remember(mediaKey) { mutableStateOf(IntSize.Zero) }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { viewport = it },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(mediaKey, viewport) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            when {
                                pressed.size >= 2 -> {
                                    val currentCentroid = pressed.fold(Offset.Zero) { total, change ->
                                        total + change.position
                                    } / pressed.size.toFloat()
                                    val previousCentroid = pressed.fold(Offset.Zero) { total, change ->
                                        total + change.previousPosition
                                    } / pressed.size.toFloat()
                                    val currentRadius = pressed.sumOf {
                                        (it.position - currentCentroid).getDistance().toDouble()
                                    }.toFloat() / pressed.size
                                    val previousRadius = pressed.sumOf {
                                        (it.previousPosition - previousCentroid).getDistance().toDouble()
                                    }.toFloat() / pressed.size
                                    val zoomChange = if (previousRadius > 0f) currentRadius / previousRadius else 1f
                                    val nextScale = MediaViewerZoomPolicy.clampScale(scale * zoomChange)
                                    val pan = currentCentroid - previousCentroid
                                    scale = nextScale
                                    val nextOffset = if (nextScale > MediaViewerZoomPolicy.MIN_SCALE) {
                                        MediaViewerZoomPolicy.clampOffset(
                                            x = offset.x + pan.x,
                                            y = offset.y + pan.y,
                                            scale = nextScale,
                                            viewportWidth = viewport.width.toFloat(),
                                            viewportHeight = viewport.height.toFloat(),
                                        )
                                    } else {
                                        MediaViewerZoomPolicy.PanOffset(0f, 0f)
                                    }
                                    offset = Offset(nextOffset.x, nextOffset.y)
                                    event.changes.forEach { it.consume() }
                                }
                                pressed.size == 1 && scale > MediaViewerZoomPolicy.MIN_SCALE -> {
                                    val change = pressed.single()
                                    val delta = change.position - change.previousPosition
                                    if (delta != Offset.Zero) {
                                        val nextOffset = MediaViewerZoomPolicy.clampOffset(
                                            x = offset.x + delta.x,
                                            y = offset.y + delta.y,
                                            scale = scale,
                                            viewportWidth = viewport.width.toFloat(),
                                            viewportHeight = viewport.height.toFloat(),
                                        )
                                        offset = Offset(nextOffset.x, nextOffset.y)
                                        change.consume()
                                    }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
                .pointerInput(mediaKey) {
                    detectTapGestures(
                        onDoubleTap = {
                            scale = MediaViewerZoomPolicy.nextDoubleTapScale(scale)
                            offset = Offset.Zero
                        },
                    )
                }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}
