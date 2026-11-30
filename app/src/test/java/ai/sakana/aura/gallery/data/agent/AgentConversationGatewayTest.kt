package ai.sakana.aura.gallery.data.agent

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentConversationGatewayTest {
    @Test
    fun initializesRuntimeAndForwardsTheOriginalPrompt() = runBlocking {
        val runtime = FakeRuntime()
        val gateway = AgentConversationGateway(runtime)

        gateway.initialize("/models/aura.task", "/cache", "Aura system prompt")
        val response = gateway.sendMessage("Keep this prompt unchanged")

        assertTrue(gateway.isReady)
        assertEquals("Keep this prompt unchanged", runtime.lastPrompt)
        assertEquals("response: Keep this prompt unchanged", response)
        assertEquals(
            listOf("/models/aura.task", "/cache", "Aura system prompt"),
            runtime.lastArguments,
        )
    }

    @Test
    fun reinitializingClosesThePreviousSessionBeforeCreatingAnother() {
        val runtime = FakeRuntime()
        val gateway = AgentConversationGateway(runtime)

        gateway.initialize("/models/first.task", "/cache", "system")
        val firstSession = runtime.sessions.single()
        gateway.initialize("/models/second.task", "/cache", "system")

        assertTrue(firstSession.closed)
        assertEquals(2, runtime.sessions.size)
        assertTrue(gateway.isReady)
    }

    @Test
    fun closeReleasesSessionAndMakesFurtherMessagesFail() = runBlocking {
        val runtime = FakeRuntime()
        val gateway = AgentConversationGateway(runtime)
        gateway.initialize("/models/aura.task", "/cache", "system")
        val session = runtime.sessions.single()

        gateway.close()

        assertTrue(session.closed)
        assertFalse(gateway.isReady)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { gateway.sendMessage("not ready") }
        }
    }


    @Test
    fun failedReinitializationLeavesGatewayUnreadyAndClosesPreviousSession() {
        val runtime = FakeRuntime()
        val gateway = AgentConversationGateway(runtime)
        gateway.initialize("/models/first.task", "/cache", "system")
        val firstSession = runtime.sessions.single()
        runtime.failNextCreate = true

        val error = runCatching {
            gateway.initialize("/models/second.task", "/cache", "system")
        }.exceptionOrNull()

        assertTrue(error is IllegalStateException)
        assertTrue(firstSession.closed)
        assertFalse(gateway.isReady)
        assertEquals(1, runtime.sessions.size)
    }

    @Test
    fun closingAnUninitializedGatewayIsSafeAndIdempotent() {
        val gateway = AgentConversationGateway(FakeRuntime())

        gateway.close()
        gateway.close()

        assertFalse(gateway.isReady)
    }

    private class FakeRuntime : AgentConversationRuntime {
        val sessions = mutableListOf<FakeSession>()
        var lastArguments: List<String>? = null
        var lastPrompt: String? = null
        var failNextCreate: Boolean = false

        override fun create(modelPath: String, cacheDir: String, systemPrompt: String): AgentConversationSession {
            if (failNextCreate) {
                failNextCreate = false
                error("Simulated runtime initialization failure")
            }
            lastArguments = listOf(modelPath, cacheDir, systemPrompt)
            return FakeSession { prompt ->
                lastPrompt = prompt
                "response: $prompt"
            }.also(sessions::add)
        }
    }

    private class FakeSession(
        private val responder: (String) -> String,
    ) : AgentConversationSession {
        var closed = false
        override suspend fun sendMessage(prompt: String): String {
            check(!closed) { "Session is closed" }
            return responder(prompt)
        }
        override fun close() {
            closed = true
        }
    }
}
