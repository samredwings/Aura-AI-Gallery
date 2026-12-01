package ai.sakana.aura.gallery.worker

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionProgressPolicyTest {
    @Test
    fun `does not persist every item during large analysis runs`() {
        assertFalse(RecognitionProgressPolicy.shouldPublish(1, 100))
        assertFalse(RecognitionProgressPolicy.shouldPublish(4, 100))
        assertTrue(RecognitionProgressPolicy.shouldPublish(5, 100))
    }

    @Test
    fun `always persists the final progress update`() {
        assertTrue(RecognitionProgressPolicy.shouldPublish(3, 3))
        assertTrue(RecognitionProgressPolicy.shouldPublish(101, 100))
    }
}
