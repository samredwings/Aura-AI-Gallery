package ai.sakana.aura.gallery.data.agent

import android.content.ComponentCallbacks2
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@Suppress("DEPRECATION")
class AgentMemoryTrimPolicyTest {
    @Test
    fun uiHiddenBackgroundAndCachedLevelsDoNotCancelAnActiveGeneration() {
        assertFalse(AgentMemoryTrimPolicy.shouldCancelActiveGeneration(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN))
        assertFalse(AgentMemoryTrimPolicy.shouldCancelActiveGeneration(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND))
        assertFalse(AgentMemoryTrimPolicy.shouldCancelActiveGeneration(ComponentCallbacks2.TRIM_MEMORY_MODERATE))
        assertFalse(AgentMemoryTrimPolicy.shouldCancelActiveGeneration(ComponentCallbacks2.TRIM_MEMORY_COMPLETE))
    }

    @Test
    fun onlyRunningCriticalMemoryTrimCancelsAnActiveGeneration() {
        assertTrue(AgentMemoryTrimPolicy.shouldCancelActiveGeneration(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL))
        assertFalse(AgentMemoryTrimPolicy.shouldCancelActiveGeneration(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW))
    }
}
