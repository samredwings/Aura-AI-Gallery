package ai.sakana.aura.gallery.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ZoomableMediaGestureTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun horizontalSwipeAtFitScaleReachesViewerNavigation() {
        val navigationCount = AtomicInteger()
        setViewer(navigationCount)

        composeRule.onNodeWithTag("viewer-surface").performTouchInput {
            swipe(start = centerRight, end = centerLeft, durationMillis = 300)
        }

        composeRule.runOnIdle {
            assertEquals("A 1x horizontal swipe should navigate to the next media item", 1, navigationCount.get())
        }
    }

    @Test
    fun pinchZoomThenOneFingerDragPansWithoutNavigating() {
        val navigationCount = AtomicInteger()
        setViewer(navigationCount)
        val media = composeRule.onNodeWithTag("media-content")
        val initialBounds = media.fetchSemanticsNode().boundsInRoot
        val viewport = composeRule.onNodeWithTag("viewer-surface")

        viewport.performTouchInput {
            val origin = center
            down(pointerId = 0, position = origin + Offset(-48f, 0f))
            down(pointerId = 1, position = origin + Offset(48f, 0f))
            moveTo(pointerId = 0, position = origin + Offset(-108f, 0f), delayMillis = 80)
            moveTo(pointerId = 1, position = origin + Offset(108f, 0f), delayMillis = 80)
            up(pointerId = 1)
            up(pointerId = 0)
        }

        val zoomedBounds = media.fetchSemanticsNode().boundsInRoot
        assertTrue("Pinch should enlarge the rendered media", zoomedBounds.width > initialBounds.width * 1.5f)

        viewport.performTouchInput {
            swipe(start = center, end = center + Offset(72f, 8f), durationMillis = 300)
        }

        val pannedBounds = media.fetchSemanticsNode().boundsInRoot
        composeRule.runOnIdle {
            assertTrue("A one-finger drag while zoomed should pan the media", pannedBounds.center.x > zoomedBounds.center.x + 20f)
            assertEquals("A zoomed pan must not trigger previous/next navigation", 0, navigationCount.get())
        }
    }

    @Test
    fun doubleTapZoomsAndASecondDoubleTapReturnsToFit() {
        val navigationCount = AtomicInteger()
        setViewer(navigationCount)
        val media = composeRule.onNodeWithTag("media-content")
        val initialWidth = media.fetchSemanticsNode().boundsInRoot.width
        val viewport = composeRule.onNodeWithTag("viewer-surface")

        viewport.performTouchInput { doubleClick(center) }
        val zoomedWidth = media.fetchSemanticsNode().boundsInRoot.width
        assertTrue("Double tap should zoom the media", zoomedWidth > initialWidth * 2f)

        viewport.performTouchInput { doubleClick(center) }
        val restoredWidth = media.fetchSemanticsNode().boundsInRoot.width
        composeRule.runOnIdle {
            assertEquals("The next double tap should restore fit scale", initialWidth, restoredWidth, 1f)
            assertEquals(0, navigationCount.get())
        }
    }

    private fun setViewer(navigationCount: AtomicInteger) {
        composeRule.setContent {
            val density = LocalDensity.current
            val threshold = with(density) { 64.dp.toPx() }
            Box(
                Modifier
                    .fillMaxSize()
                    .testTag("viewer-surface")
                    .pointerInput(threshold) {
                        var dragDistance = 0f
                        var navigated = false
                        detectHorizontalDragGestures(
                            onDragEnd = { dragDistance = 0f; navigated = false },
                            onDragCancel = { dragDistance = 0f; navigated = false },
                            onHorizontalDrag = { change, amount ->
                                dragDistance += amount
                                if (!navigated && kotlin.math.abs(dragDistance) >= threshold) {
                                    if (dragDistance < 0f) navigationCount.incrementAndGet()
                                    navigated = true
                                    change.consume()
                                }
                            },
                        )
                    },
            ) {
                ZoomableMedia(mediaKey = "photo-1") {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.White)
                            .testTag("media-content"),
                    )
                }
            }
        }
    }
}
