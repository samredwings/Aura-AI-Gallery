package ai.sakana.aura.gallery.presentation

import android.media.MediaMetadataRetriever
import android.graphics.Color
import ai.sakana.aura.gallery.domain.editing.NormalizedVideoPoint
import ai.sakana.aura.gallery.domain.editing.VideoMaskCoordinateMapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VideoFrameRotationBehaviorTest {
    @Test
    fun rotatedPreviewMapsBackToTheEncodedSourceFrameCoordinates() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val testContext = instrumentation.context
        val targetContext = instrumentation.targetContext
        val cacheDirectory = targetContext.cacheDir.apply { mkdirs() }
        val file = File(cacheDirectory, "video-rotation-90.mp4")
        testContext.assets.open("video-rotation-90.mp4").use { input -> file.outputStream().use(input::copyTo) }
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()
            val frame = retriever.getScaledFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST, 1280, 1280)
            assertEquals(640, width)
            assertEquals(360, height)
            assertEquals(270, rotation)
            assertNotNull(frame)
            frame!!
            assertEquals(720, frame.width)
            assertEquals(1280, frame.height)
            // Source quadrants are red, green / blue, yellow. The portrait preview
            // is green, yellow / red, blue on Android API 35 for this 90° matrix.
            assertDominant(frame.getPixel(frame.width / 4, frame.height / 4), Color.GREEN)
            assertDominant(frame.getPixel(3 * frame.width / 4, frame.height / 4), Color.YELLOW)
            assertDominant(frame.getPixel(frame.width / 4, 3 * frame.height / 4), Color.RED)
            assertDominant(frame.getPixel(3 * frame.width / 4, 3 * frame.height / 4), Color.BLUE)

            assertEquals(
                NormalizedVideoPoint(0.75f, 0.25f),
                VideoMaskCoordinateMapper.toEncodedFrame(NormalizedVideoPoint(0.25f, 0.25f), rotation!!),
            )
            assertEquals(
                NormalizedVideoPoint(0.75f, 0.75f),
                VideoMaskCoordinateMapper.toEncodedFrame(NormalizedVideoPoint(0.75f, 0.25f), rotation),
            )
            frame.recycle()
        } finally {
            retriever.release()
            file.delete()
        }
    }

    private fun assertDominant(actual: Int, expected: Int) {
        val red = Color.red(actual)
        val green = Color.green(actual)
        val blue = Color.blue(actual)
        when (expected) {
            Color.RED -> assertTrue("Expected red quadrant, got #${Integer.toHexString(actual)}", red > 180 && green < 80 && blue < 80)
            Color.GREEN -> assertTrue("Expected green quadrant, got #${Integer.toHexString(actual)}", green > 180 && red < 80 && blue < 80)
            Color.BLUE -> assertTrue("Expected blue quadrant, got #${Integer.toHexString(actual)}", blue > 180 && red < 80 && green < 80)
            Color.YELLOW -> assertTrue("Expected yellow quadrant, got #${Integer.toHexString(actual)}", red > 180 && green > 180 && blue < 80)
        }
    }
}
