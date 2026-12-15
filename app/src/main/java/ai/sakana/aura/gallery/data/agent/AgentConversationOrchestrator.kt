package ai.sakana.aura.gallery.data.agent

import ai.sakana.aura.gallery.domain.agent.AgentResponse
import ai.sakana.aura.gallery.domain.agent.AgentResponseParser
import ai.sakana.aura.gallery.domain.agent.AgentResponseStyle
import ai.sakana.aura.gallery.domain.agent.AgentToolResultSanitizer

/**
 * Pure conversation-turn orchestration around a supplied local prompt sender.
 * It keeps skill and tool-result prompt construction testable without Android, Room or JNI.
 */
internal class AgentConversationOrchestrator(
    private val streamPrompt: (suspend (String, (String) -> Unit) -> String)? = null,
    private val sendPrompt: suspend (String) -> String,
) {
    private suspend fun send(prompt: String, onMessageDelta: (String) -> Unit): String {
        val stream = streamPrompt
        if (stream != null) return stream(prompt, onMessageDelta)
        return sendPrompt(prompt).also { complete -> if (complete.isNotEmpty()) onMessageDelta(complete) }
    }
    suspend fun respondToUserPrompt(
        userPrompt: String,
        skills: List<Pair<String, String>>,
        memories: List<String> = emptyList(),
        responseStyle: AgentResponseStyle = AgentResponseStyle.BALANCED,
        onMessageDelta: (String) -> Unit = {},
    ): AgentResponse {
        require(userPrompt.isNotBlank()) { "A user prompt is required." }
        val modelPrompt = AgentPromptBudget.composeUserMessage(
            userRequest = userPrompt,
            skills = skills,
            memories = memories,
            responseStyle = responseStyle,
        )
        return AgentResponseParser.parse(send(withQwenNonThinkingMode(modelPrompt), onMessageDelta))
    }

    suspend fun continueAfterToolResults(
        results: List<Pair<String, String>>,
        originalUserPrompt: String,
        skills: List<Pair<String, String>> = emptyList(),
        memories: List<String> = emptyList(),
        responseStyle: AgentResponseStyle = AgentResponseStyle.BALANCED,
        onMessageDelta: (String) -> Unit = {},
    ): AgentResponse {
        require(results.isNotEmpty()) { "At least one tool result is required." }
        require(originalUserPrompt.isNotBlank()) { "The original user request is required." }
        val toolResultJson = AgentToolResultSanitizer.serialize(results)
        val continuationPrompt = AgentPromptBudget.composeToolContinuation(
            toolResults = toolResultJson,
            originalUserPrompt = originalUserPrompt,
            skills = skills,
            memories = memories,
            responseStyle = responseStyle,
        )
        return AgentResponseParser.parse(send(withQwenNonThinkingMode(continuationPrompt), onMessageDelta))
    }
}

/** Qwen3 thinks by default; disable its hidden reasoning preamble for low-latency JSON turns. */
private fun withQwenNonThinkingMode(prompt: String): String = prompt.trimEnd() + "\n/no_think"
