package ai.sakana.aura.gallery.domain.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AgentLocalCommandRouterTest {
    @Test
    fun routesExplicitSettingsNavigationCommandsWithoutModelInference() {
        listOf(
            "Open Settings",
            "open settings screen",
            "Please open the settings",
            "Go to Settings",
            "Show Settings.",
            "settings",
        ).forEach { prompt ->
            assertEquals(prompt, "open_settings", AgentLocalCommandRouter.resolve(prompt)?.tool)
        }
    }

    @Test
    fun doesNotTurnQuestionsOrGeneralDiscussionIntoNavigation() {
        listOf(
            "How do I open settings?",
            "Where can I find settings?",
            "Tell me about the settings screen",
            "Can settings change the gallery theme?",
            "Open my photo settings album",
        ).forEach { prompt ->
            assertNull(prompt, AgentLocalCommandRouter.resolve(prompt))
        }
    }
}
