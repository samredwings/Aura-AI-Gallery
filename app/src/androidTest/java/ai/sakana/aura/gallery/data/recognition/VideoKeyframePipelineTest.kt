package ai.sakana.aura.gallery.data.recognition

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ai.sakana.aura.gallery.domain.model.MediaItem
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VideoKeyframePipelineTest {
    @Test
    fun localMp4ProducesPersistableSceneKeyframeVectors() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val fixture = File(context.cacheDir, "video-index-smoke.mp4")
        instrumentation.context.assets.open("video-index-smoke.mp4").use { input ->
            fixture.outputStream().use(input::copyTo)
        }

        val uri = Uri.fromFile(fixture)
        val item = MediaItem(
            id = 42L,
            contentUri = uri.toString(),
            displayName = fixture.name,
            mimeType = "video/mp4",
            sizeBytes = fixture.length(),
            dateTakenEpochMillis = 1L,
            width = 320,
            height = 240,
            isFavorite = false,
            mediaType = "VIDEO",
            durationMillis = 3_000L,
            dateModifiedEpochMillis = fixture.lastModified(),
        )
        val extractor = VideoFrameExtractor(context)
        val analyzer = OnDeviceMediaAnalyzer(
            context = context,
            faceEmbedder = SFaceFaceEmbedder(context),
            videoFrameExtractor = extractor,
        )

        val vectors = withContext(Dispatchers.IO) {
            analyzer.analyzeVideoFramesWithDedup(
                item = item,
                videoFrameExtractor = extractor,
                embedSceneBitmap = analyzer::embedSceneFrame,
                allowLargeVideos = true,
            )
        }

        assertFalse("The MP4 must yield at least one readable scene vector", vectors.isEmpty())
        assertTrue(vectors.size <= VideoFrameExtractor.MAX_GENERATION_FRAME_COUNT)
        assertTrue(vectors.all { it.videoUri == item.contentUri })
        assertTrue(vectors.all { it.timestampMillis in 0 until item.durationMillis })
        assertTrue(vectors.all { it.vector.isNotEmpty() && it.vector.all(Float::isFinite) })
        fixture.delete()
        Unit
    }
}
