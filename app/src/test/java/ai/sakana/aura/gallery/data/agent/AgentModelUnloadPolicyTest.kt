package ai.sakana.aura.gallery.data.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AgentModelUnloadPolicyTest {
    @Test
    fun keepSettingDisablesOnlyOrdinaryIdleUnload() {
        assertNull(AgentModelUnloadPolicy.delayMillis(AgentModelUnloadReason.IDLE_TIMEOUT, 0))
        assertEquals(300_000L, AgentModelUnloadPolicy.delayMillis(AgentModelUnloadReason.IDLE_TIMEOUT, 300))
    }

    @Test
    fun backgroundAndMemoryPressureStillReleaseModelAfterAnActiveTurn() {
        assertEquals(500L, AgentModelUnloadPolicy.delayMillis(AgentModelUnloadReason.APP_BACKGROUND, 0))
        assertEquals(500L, AgentModelUnloadPolicy.delayMillis(AgentModelUnloadReason.MEMORY_PRESSURE, 300))
    }

    @Test
    fun navigationAndManualUnloadHaveExplicitReasons() {
        assertEquals("Agent screen closed", AgentModelUnloadReason.NAVIGATION.statusLabel)
        assertEquals("manually unloaded", AgentModelUnloadReason.MANUAL.statusLabel)
    }
}
