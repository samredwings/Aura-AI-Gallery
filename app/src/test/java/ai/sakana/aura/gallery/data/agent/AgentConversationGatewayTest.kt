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

    private class FakeRuntime : AgentConversationRuntime {
        val sessions = mutableListOf<FakeSession>()
        var lastArguments: List<String>? = null
        var lastPrompt: String? = null

        override fun create(modelPath: String, cacheDir: String, systemPrompt: String): AgentConversationSession {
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
