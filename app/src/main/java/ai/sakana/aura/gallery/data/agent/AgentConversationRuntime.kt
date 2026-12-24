package ai.sakana.aura.gallery.data.agent

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.Content
import com.google.gson.JsonParser
import ai.sakana.aura.gallery.domain.agent.AgentNativeToolCall
import ai.sakana.aura.gallery.domain.agent.AgentInferenceRetryPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import javax.inject.Inject
import javax.inject.Singleton

/** Narrow seam around LiteRT-LM so the local conversation lifecycle can be tested without JNI. */
data class AgentConversationTurn(
    val text: String,
    val toolCalls: List<AgentNativeToolCall> = emptyList(),
)

internal class AgentNativeToolResponseMismatchException(message: String) : IllegalStateException(message)

interface AgentConversationSession {
    suspend fun sendMessage(prompt: String): String

    suspend fun sendTurn(prompt: String): AgentConversationTurn = AgentConversationTurn(sendMessage(prompt))

    /** Streams text deltas while preserving any native structured tool calls in the final message. */
    suspend fun streamTurn(prompt: String, onText: (String) -> Unit): AgentConversationTurn {
        val response = streamMessage(prompt, onText)
        return AgentConversationTurn(response)
    }

    /** Sends approved results as native tool-role messages when this session has pending calls. */
    suspend fun sendToolResponses(results: List<Pair<String, String>>): AgentConversationTurn? = null

    /** True while this session is waiting for the results of native tool calls it emitted. */
    val hasPendingNativeToolCalls: Boolean get() = false

    /** Streams text deltas; test sessions may use this default whole-response implementation. */
    suspend fun streamMessage(prompt: String, onText: (String) -> Unit): String {
        val response = sendMessage(prompt)
        if (response.isNotEmpty()) onText(response)
        return response
    }

    /** Current native KV-cache usage when the runtime exposes it. */
    fun currentTokenCount(): Int? = null

    /** A cancelled native generation is not reused; implementations should release its session. */
    fun cancel() = close()
    fun close()
}

interface AgentConversationRuntime {
    fun create(
        modelPath: String,
        cacheDir: String,
        systemPrompt: String,
        maxContextTokens: Int = ai.sakana.aura.gallery.domain.agent.AgentConversationBudgetPolicy.CUSTOM_MODEL_MAX_CONTEXT_TOKENS,
    ): AgentConversationSession
}

/** Owns the native engine and conversation and guarantees cleanup if initialization fails. */
@Singleton
class LiteRtAgentConversationRuntime @Inject constructor() : AgentConversationRuntime {
    override fun create(
        modelPath: String,
        cacheDir: String,
        systemPrompt: String,
        maxContextTokens: Int,
    ): AgentConversationSession {
        require(maxContextTokens in 1..ai.sakana.aura.gallery.domain.agent.AgentConversationBudgetPolicy.MAX_CONTEXT_TOKENS) {
            "The requested local context limit is outside Aura's supported range."
        }
        val engine = Engine(
            EngineConfig(
                modelPath = modelPath,
                backend = Backend.CPU(),
                cacheDir = cacheDir,
                // Bound the KV cache for phones with limited memory; long chats still persist in Room.
                maxNumTokens = maxContextTokens,
            ),
        )
        try {
            engine.initialize()
            val conversation = engine.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of(systemPrompt),
                    tools = AuraAgentToolProvider.providers(),
                    samplerConfig = SamplerConfig(topK = 20, topP = 0.8, temperature = 0.7),
                    // Aura persists model proposals and waits for explicit user approval.
                    automaticToolCalling = false,
                    // Qwen3.5 tool calling was validated with thinking enabled and a bounded 256-token budget.
                    thinkingConfig = ThinkingConfig(enableThinking = true, thinkingTokenBudget = 256),
                ),
            )
            return LiteRtAgentConversationSession(engine, conversation)
        } catch (error: Throwable) {
            runCatching { engine.close() }
            throw error
        }
    }
}

private class LiteRtAgentConversationSession(
    private val engine: Engine,
    private val conversation: Conversation,
) : AgentConversationSession {
    private var pendingNativeToolNames: List<String> = emptyList()
    override val hasPendingNativeToolCalls: Boolean
        get() = pendingNativeToolNames.isNotEmpty()
    override suspend fun sendMessage(prompt: String): String = sendTurn(prompt).text

    override suspend fun sendTurn(prompt: String): AgentConversationTurn =
        conversation.sendMessage(Message.user(prompt)).toAgentConversationTurn().also(::rememberPendingToolCalls)

    override suspend fun sendToolResponses(results: List<Pair<String, String>>): AgentConversationTurn? {
        if (pendingNativeToolNames.isEmpty()) return null
        if (results.map { it.first }.sorted() != pendingNativeToolNames.sorted()) {
            throw AgentNativeToolResponseMismatchException(
                "Approved Aura actions do not match the native tool calls pending in this conversation.",
            )
        }
        val responses = results.map { (name, safeJson) ->
            Content.ToolResponse(name, JsonParser.parseString(safeJson))
        }
        val response = conversation.sendMessage(Message.tool(Contents.of(responses))).toAgentConversationTurn()
        rememberPendingToolCalls(response)
        return response
    }

    private fun rememberPendingToolCalls(turn: AgentConversationTurn) {
        pendingNativeToolNames = turn.toolCalls.map(AgentNativeToolCall::name)
    }

    override suspend fun streamMessage(prompt: String, onText: (String) -> Unit): String =
        streamTurn(prompt, onText).text

    override suspend fun streamTurn(prompt: String, onText: (String) -> Unit): AgentConversationTurn {
        val response = StringBuilder()
        var toolCalls: List<AgentNativeToolCall> = emptyList()
        conversation.sendMessageAsync(Message.user(prompt)).collect { message ->
            val delta = message.contents.contents
                .filterIsInstance<com.google.ai.edge.litertlm.Content.Text>()
                .joinToString("") { it.text }
            if (delta.isNotEmpty()) {
                response.append(delta)
                onText(delta)
            }
            if (message.toolCalls.isNotEmpty()) toolCalls = message.toolCalls.map { call ->
                AgentNativeToolCall(call.name, call.arguments)
            }
        }
        return AgentConversationTurn(response.toString(), toolCalls).also(::rememberPendingToolCalls)
    }

    private fun Message.toAgentConversationTurn() = AgentConversationTurn(
        text = contents.contents.filterIsInstance<com.google.ai.edge.litertlm.Content.Text>().joinToString("") { it.text },
        toolCalls = toolCalls.map { call -> AgentNativeToolCall(call.name, call.arguments) },
    )

    override fun currentTokenCount(): Int = conversation.getTokenCount()

    override fun cancel() {
        runCatching { conversation.cancelProcess() }
        close()
    }

    override fun close() {
        runCatching { conversation.close() }
        runCatching { engine.close() }
    }
}

/** Testable lifecycle owner used by LocalAgentViewModel. */
internal class AgentConversationGateway(
    private val runtime: AgentConversationRuntime,
) {
    private var session: AgentConversationSession? = null
    val isReady: Boolean get() = session != null
    val currentTokenCount: Int? get() = session?.currentTokenCount()
    val hasPendingNativeToolCalls: Boolean get() = session?.hasPendingNativeToolCalls == true

    fun initialize(
        modelPath: String,
        cacheDir: String,
        systemPrompt: String,
        maxContextTokens: Int = ai.sakana.aura.gallery.domain.agent.AgentConversationBudgetPolicy.CUSTOM_MODEL_MAX_CONTEXT_TOKENS,
    ) {
        close()
        session = runtime.create(modelPath, cacheDir, systemPrompt, maxContextTokens)
    }

    suspend fun sendMessage(prompt: String): String =
        requireNotNull(session) { "The local conversation is not ready." }.sendMessage(prompt)

    suspend fun sendTurn(prompt: String): AgentConversationTurn =
        requireNotNull(session) { "The local conversation is not ready." }.sendTurn(prompt)

    suspend fun streamMessage(prompt: String, onText: (String) -> Unit): String =
        requireNotNull(session) { "The local conversation is not ready." }.streamMessage(prompt, onText)

    suspend fun streamTurn(prompt: String, onText: (String) -> Unit): AgentConversationTurn =
        requireNotNull(session) { "The local conversation is not ready." }.streamTurn(prompt, onText)

    suspend fun sendToolResponses(results: List<Pair<String, String>>): AgentConversationTurn? {
        val activeSession = session ?: return null
        return try {
            val response = activeSession.sendToolResponses(results)
            if (response == null && activeSession.hasPendingNativeToolCalls) {
                throw AgentNativeToolResponseMismatchException(
                    "Aura could not provide a complete response for the native tool calls pending in this conversation.",
                )
            }
            response
        } catch (cancelled: CancellationException) {
            if (session === activeSession) {
                runCatching { activeSession.cancel() }
                session = null
            }
            throw cancelled
        } catch (mismatch: AgentNativeToolResponseMismatchException) {
            if (session === activeSession) {
                runCatching { activeSession.cancel() }
                session = null
            }
            throw mismatch
        }
    }

    /**
     * Retries exactly once after a recoverable LiteRT state error. Cancellation and ordinary
     * request/session failures are propagated without rebuilding the native runtime.
     */
    suspend fun sendMessageWithRecovery(
        prompt: String,
        recover: suspend (Exception) -> Unit,
    ): String {
        try {
            return sendMessage(prompt)
        } catch (cancelled: CancellationException) {
            cancel()
            throw cancelled
        } catch (error: Exception) {
            if (!AgentInferenceRetryPolicy.shouldRetry(error)) throw error
            close()
            recover(error)
            if (!isReady) throw error
            return sendMessage(prompt)
        }
    }

    suspend fun streamMessageWithRecovery(
        prompt: String,
        onText: (String) -> Unit,
        recover: suspend (Exception) -> Unit,
    ): String {
        var emittedChunks = false
        val guardedOnText: (String) -> Unit = { delta ->
            emittedChunks = true
            onText(delta)
        }
        try {
            return streamMessage(prompt, guardedOnText)
        } catch (cancelled: CancellationException) {
            cancel()
            throw cancelled
        } catch (error: Exception) {
            // Do not concatenate two partial JSON responses; a retry is safe only before the
            // first token has escaped the failed generation.
            if (emittedChunks || !AgentInferenceRetryPolicy.shouldRetry(error)) throw error
            close()
            recover(error)
            if (!isReady) throw error
            return streamMessage(prompt, onText)
        }
    }

    suspend fun sendToolResponsesWithRecovery(
        results: List<Pair<String, String>>,
        recover: suspend (Exception) -> Unit,
    ): AgentConversationTurn? {
        try {
            return sendToolResponses(results)
        } catch (cancelled: CancellationException) {
            cancel()
            throw cancelled
        } catch (mismatch: AgentNativeToolResponseMismatchException) {
            cancel()
            recover(mismatch)
            if (!isReady) throw mismatch
            return sendToolResponses(results)
        } catch (error: Exception) {
            if (!AgentInferenceRetryPolicy.shouldRetry(error)) throw error
            close()
            recover(error)
            if (!isReady) throw error
            return sendToolResponses(results)
        }
    }

    suspend fun streamTurnWithRecovery(
        prompt: String,
        onText: (String) -> Unit,
        recover: suspend (Exception) -> Unit,
    ): AgentConversationTurn {
        var emittedChunks = false
        val guardedOnText: (String) -> Unit = { delta -> emittedChunks = true; onText(delta) }
        try {
            return streamTurn(prompt, guardedOnText)
        } catch (cancelled: CancellationException) {
            cancel()
            throw cancelled
        } catch (error: Exception) {
            if (emittedChunks || !AgentInferenceRetryPolicy.shouldRetry(error)) throw error
            close()
            recover(error)
            if (!isReady) throw error
            return streamTurn(prompt, onText)
        }
    }

    /** Interrupts native decoding and discards the cancelled conversation session. */
    fun cancel() {
        session?.let { runCatching { it.cancel() } }
        session = null
    }

    fun close() {
        session?.let { runCatching { it.close() } }
        session = null
    }
}
