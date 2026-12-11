package ai.sakana.aura.gallery.presentation

import org.junit.Assert.assertEquals
import org.junit.Test

class RecognitionWorkProgressPolicyTest {
    @Test fun retainsKnownTotalBeforeWorkManagerPublishesProgress() {
        assertEquals(3_144, RecognitionWorkProgressPolicy.resolveTotal(0, 3_144, 3_144, true))
    }
    @Test fun fallsBackToIndexedMediaCountWhenNoProgressWasPreviouslyKnown() {
        assertEquals(820, RecognitionWorkProgressPolicy.resolveTotal(0, 0, 820, true))
    }
    @Test fun trustsPositiveTotalFromWorkManager() {
        assertEquals(1_250, RecognitionWorkProgressPolicy.resolveTotal(1_250, 3_144, 3_144, true))
    }
    @Test fun `uses the published model stage instead of a generic preparing label`() {
        assertEquals("Preparing on-device models", RecognitionWorkProgressPolicy.stageLabel(" Preparing on-device models ", true))
        assertEquals("Analyzing media", RecognitionWorkProgressPolicy.stageLabel("Analyzing media", true))
    }
    @Test fun `provides a useful queued label before worker progress is available`() {
        assertEquals("Queued for on-device analysis", RecognitionWorkProgressPolicy.stageLabel(null, true))
        assertEquals("Analysis complete", RecognitionWorkProgressPolicy.stageLabel(null, false))
    }

    @Test fun retainsCompletedTotalWhenTerminalOutputOmitsIt() {
        assertEquals(3_144, RecognitionWorkProgressPolicy.resolveTotal(0, 3_144, 0, false))
    }
}
