package ai.sakana.aura.gallery.data.agent

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import ai.sakana.aura.gallery.domain.agent.AgentInferenceRetryPolicy
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/** Narrow seam around LiteRT-LM so the local conversation lifecycle can be tested without JNI. */
interface AgentConversationSession {
    suspend fun sendMessage(prompt: String): String
    fun close()
}

interface AgentConversationRuntime {
    fun create(modelPath: String, cacheDir: String, systemPrompt: String): AgentConversationSession
}

/** Owns the native engine and conversation and guarantees cleanup if initialization fails. */
@Singleton
class LiteRtAgentConversationRuntime @Inject constructor() : AgentConversationRuntime {
    override fun create(
        modelPath: String,
        cacheDir: String,
        systemPrompt: String,
    ): AgentConversationSession {
        val engine = Engine(
            EngineConfig(
                modelPath = modelPath,
                backend = Backend.CPU(),
                cacheDir = cacheDir,
            ),
        )
        try {
            engine.initialize()
            val conversation = engine.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of(systemPrompt),
                    samplerConfig = SamplerConfig(topK = 40, topP = 0.9, temperature = 0.4),
                    automaticToolCalling = false,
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
    override suspend fun sendMessage(prompt: String): String =
        conversation.sendMessage(prompt).contents.contents
            .filterIsInstance<com.google.ai.edge.litertlm.Content.Text>()
            .joinToString("") { it.text }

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

    fun initialize(modelPath: String, cacheDir: String, systemPrompt: String) {
        close()
        session = runtime.create(modelPath, cacheDir, systemPrompt)
    }

    suspend fun sendMessage(prompt: String): String =
        requireNotNull(session) { "The local conversation is not ready." }.sendMessage(prompt)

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
            throw cancelled
        } catch (error: Exception) {
            if (!AgentInferenceRetryPolicy.shouldRetry(error)) throw error
            close()
            recover(error)
            if (!isReady) throw error
            return sendMessage(prompt)
        }
    }

    fun close() {
        session?.let { runCatching { it.close() } }
        session = null
    }
}
