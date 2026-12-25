package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.domain.agent.AgentLocalCommandRouter

/** Allows explicitly recognized, deterministic Agent actions without loading the local LLM. */
internal object AgentComposerSubmissionPolicy {
    fun canSubmitPrompt(
        prompt: String,
        isModelReady: Boolean,
        isThinking: Boolean,
        hasCurrentVideo: Boolean = false,
    ): Boolean {
        if (prompt.isBlank() || isThinking) return false
        return isModelReady || AgentLocalCommandRouter.resolve(prompt, hasCurrentVideo) != null
    }
}
