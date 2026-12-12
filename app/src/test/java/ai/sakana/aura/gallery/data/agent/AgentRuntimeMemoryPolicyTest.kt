package ai.sakana.aura.gallery.data.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.runBlocking

class AgentRuntimeMemoryPolicyTest {
    @Test
    fun lowMemorySignalBlocksLlmEvenWhenTotalRamIsHigh() {
        val profile = AgentDeviceProfile(6_144, 384, setOf("arm64-v8a"), 2_000, true)
        val result = AgentModelDevicePolicy.evaluate(AgentModelCatalog.LOCAL_LLM, profile)
        assertFalse(result.isSupported)
        assertTrue(result.reason.orEmpty().contains("low-memory"))
    }

    @Test
    fun lowAvailableRamBlocksLlmEvenWhenTotalRamIsHigh() {
        val profile = AgentDeviceProfile(8_192, 512, setOf("arm64-v8a"), 700, false)
        val result = AgentModelDevicePolicy.evaluate(AgentModelCatalog.LOCAL_LLM, profile)
        assertFalse(result.isSupported)
        assertTrue(result.reason.orEmpty().contains("available RAM"))
    }

    @Test
    fun sufficientLiveRamAllowsLlm() {
        val profile = AgentDeviceProfile(8_192, 512, setOf("arm64-v8a"), 1_600, false)
        assertTrue(AgentModelDevicePolicy.evaluate(AgentModelCatalog.LOCAL_LLM, profile).isSupported)
    }

    @Test
    fun creativeModeAddsDirectHarmlessContentGuidanceWithoutChangingToolAllowlist() = runBlocking {
        val prompts = mutableListOf<String>()
        val orchestrator = AgentConversationOrchestrator { prompt ->
            prompts += prompt
            """{"message":"I can help with that fictional scene.","actions":[]}"""
        }
        orchestrator.respondToUserPrompt(
            userPrompt = "Write a dark fictional scene.",
            skills = emptyList(),
            creativeModeEnabled = true,
        )
        assertTrue(prompts.single().contains("CREATIVE RESPONSE MODE"))
        assertTrue(prompts.single().contains("without moral lectures or generic disclaimers"))
        assertTrue(prompts.single().contains("does not remove safety limits"))
        assertTrue(prompts.single().contains("CURRENT USER REQUEST (the only source of action intent):"))
    }

    @Test
    fun creativeModeCanBeDisabled() = runBlocking {
        val prompts = mutableListOf<String>()
        val orchestrator = AgentConversationOrchestrator { prompt ->
            prompts += prompt
            """{"message":"Ready.","actions":[]}"""
        }
        orchestrator.respondToUserPrompt("Hello", emptyList(), creativeModeEnabled = false)
        assertFalse(prompts.single().contains("CREATIVE RESPONSE MODE"))
    }
}
