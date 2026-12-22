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
    private val streamTurnPrompt: (suspend (String, (String) -> Unit) -> AgentConversationTurn)? = null,
    private val sendNativeToolResponses: (suspend (List<Pair<String, String>>) -> AgentConversationTurn?)? = null,
    private val resetNativeConversation: (suspend () -> Unit)? = null,
    private val sendPrompt: suspend (String) -> String,
) {
    private suspend fun send(prompt: String, onMessageDelta: (String) -> Unit): AgentConversationTurn {
        val structuredStream = streamTurnPrompt
        if (structuredStream != null) return structuredStream(prompt, onMessageDelta)
        val stream = streamPrompt
        if (stream != null) return AgentConversationTurn(stream(prompt, onMessageDelta))
        return sendPrompt(prompt).also { complete -> if (complete.isNotEmpty()) onMessageDelta(complete) }
            .let(::AgentConversationTurn)
    }

    private suspend fun parseTurn(turn: AgentConversationTurn): AgentResponse {
        if (turn.toolCalls.isNotEmpty() && !AgentResponseParser.canRepresentNativeToolCalls(turn.toolCalls)) {
            resetNativeConversation?.invoke()
            return AgentResponse(
                message = "This model requested a tool action Aura cannot safely execute. The local conversation was refreshed; please retry your request.",
                actions = emptyList(),
            )
        }
        return AgentResponseParser.withNativeToolCalls(AgentResponseParser.parse(turn.text), turn.toolCalls)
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
        return parseTurn(send(modelPrompt, onMessageDelta))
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
        val nativeResults = results.map { (tool, raw) ->
            tool to AgentToolResultSanitizer.sanitizeForNativeToolResponse(tool, raw)
        }
        val nativeTurn = sendNativeToolResponses?.invoke(nativeResults)
        if (nativeTurn != null) {
            if (nativeTurn.text.isNotEmpty()) onMessageDelta(nativeTurn.text)
            return parseTurn(nativeTurn)
        }
        val continuationPrompt = AgentPromptBudget.composeToolContinuation(
            toolResults = toolResultJson,
            originalUserPrompt = originalUserPrompt,
            skills = skills,
            memories = memories,
            responseStyle = responseStyle,
        )
        return parseTurn(send(continuationPrompt, onMessageDelta))
    }
}
