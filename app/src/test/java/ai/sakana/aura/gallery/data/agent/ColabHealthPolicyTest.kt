package ai.sakana.aura.gallery.data.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ColabHealthPolicyTest {
    @Test
    fun healthChecksRunOnlyForAnEstablishedConnectionThatIsNotAlreadyChecking() {
        assertTrue(ColabHealthPolicy.shouldCheck(isConnected = true, isChecking = false))
        assertFalse(ColabHealthPolicy.shouldCheck(isConnected = false, isChecking = false))
        assertFalse(ColabHealthPolicy.shouldCheck(isConnected = true, isChecking = true))
        assertFalse(ColabHealthPolicy.shouldCheck(isConnected = false, isChecking = true))
    }

    @Test
    fun resultsFromAnOlderForegroundSessionAreDiscarded() {
        assertTrue(ColabHealthPolicy.shouldApplyResult(requestGeneration = 4L, currentGeneration = 4L))
        assertFalse(ColabHealthPolicy.shouldApplyResult(requestGeneration = 4L, currentGeneration = 5L))
    }

    @Test
    fun healthCheckCadenceIsOneMinute() {
        assertEquals(60_000L, ColabHealthPolicy.CHECK_INTERVAL_MS)
    }
}
