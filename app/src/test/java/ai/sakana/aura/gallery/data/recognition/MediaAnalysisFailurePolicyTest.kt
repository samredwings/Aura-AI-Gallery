package ai.sakana.aura.gallery.data.recognition

import java.io.IOException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionFailurePolicyTest {
    @Test
    fun `unreadable media input is skipped instead of failing the whole scan`() {
        assertTrue(MediaAnalysisFailurePolicy.shouldSkip(IOException("No readable video frames were found.")))
        assertTrue(MediaAnalysisFailurePolicy.shouldSkip(SecurityException("Media URI permission was revoked.")))
    }

    @Test
    fun `model and unexpected runtime failures remain retryable failures`() {
        assertFalse(MediaAnalysisFailurePolicy.shouldSkip(IllegalStateException("Model returned no embedding.")))
        assertFalse(MediaAnalysisFailurePolicy.shouldSkip(IllegalArgumentException("Invalid model output.")))
    }

}
