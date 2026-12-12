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
    fun adultMediaOrganizationPromptIsNotWrappedInCreativeContentRestrictions() = runBlocking {
        val prompts = mutableListOf<String>()
        val orchestrator = AgentConversationOrchestrator { prompt ->
            prompts += prompt
            """{"message":"Ready.","actions":[]}"""
        }

        orchestrator.respondToUserPrompt(
            userPrompt = "Organize adult photos by content category.",
            skills = emptyList(),
        )

        assertTrue(prompts.single().contains("Organize adult photos by content category."))
        assertFalse(prompts.single().contains("CREATIVE RESPONSE MODE"))
        assertFalse(prompts.single().contains("harmless fiction"))
        assertFalse(prompts.single().contains("safety boundary"))
    }
}
