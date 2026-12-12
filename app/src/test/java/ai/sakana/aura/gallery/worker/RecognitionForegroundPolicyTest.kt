package ai.sakana.aura.gallery.worker

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionForegroundPolicyTest {
    @Test
    fun `only explicit user initiated work requests foreground execution`() {
        assertFalse(RecognitionForegroundPolicy.shouldRequestForeground(userInitiated = false))
        assertTrue(RecognitionForegroundPolicy.shouldRequestForeground(userInitiated = true))
    }
}
