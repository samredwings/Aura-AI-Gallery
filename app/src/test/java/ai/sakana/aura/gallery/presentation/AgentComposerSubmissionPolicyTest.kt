package ai.sakana.aura.gallery.presentation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentComposerSubmissionPolicyTest {
    @Test
    fun offlineLatestPhotoCommandCanBeSubmittedWithoutLoadingTheLlm() {
        assertTrue(
            AgentComposerSubmissionPolicy.canSubmitPrompt(
                prompt = "Show the most recent photo",
                isModelReady = false,
                isThinking = false,
            ),
        )
    }

    @Test
    fun arbitraryChatStillRequiresTheLocalModel() {
        assertFalse(
            AgentComposerSubmissionPolicy.canSubmitPrompt(
                prompt = "Explain how the photo library is organized",
                isModelReady = false,
                isThinking = false,
            ),
        )
    }

    @Test
    fun readyModelCanHandleNaturalLanguagePrompts() {
        assertTrue(
            AgentComposerSubmissionPolicy.canSubmitPrompt(
                prompt = "Explain how the photo library is organized",
                isModelReady = true,
                isThinking = false,
            ),
        )
    }

    @Test
    fun pendingAgentTurnBlocksAnotherSubmission() {
        assertFalse(
            AgentComposerSubmissionPolicy.canSubmitPrompt(
                prompt = "Show the most recent photo",
                isModelReady = false,
                isThinking = true,
            ),
        )
    }

    @Test
    fun blankPromptCannotBeSubmittedWithoutAReadyModel() {
        assertFalse(
            AgentComposerSubmissionPolicy.canSubmitPrompt(
                prompt = "   ",
                isModelReady = false,
                isThinking = false,
            ),
        )
    }
}
