package ai.sakana.aura.gallery.data.agent

import ai.sakana.aura.gallery.domain.agent.AgentConversationBudgetPolicy
import ai.sakana.aura.gallery.domain.agent.AgentNativeToolCall
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
        assertEquals(AgentConversationBudgetPolicy.CUSTOM_MODEL_MAX_CONTEXT_TOKENS, runtime.lastMaxContextTokens)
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
    fun exposesNativeContextTokenCountAndClearsItWhenSessionCloses() {
        val runtime = FakeRuntime().apply { currentTokenCount = 1_234 }
        val gateway = AgentConversationGateway(runtime)
        assertEquals(null, gateway.currentTokenCount)
        gateway.initialize("/models/aura.task", "/cache", "system")
        assertEquals(1_234, gateway.currentTokenCount)
        gateway.close()
        assertEquals(null, gateway.currentTokenCount)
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
        Unit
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


    @Test
    fun recoversOneTransientModelFailureAndResendsTheIdenticalPromptOnce() = runBlocking {
        val runtime = FakeRuntime()
        val gateway = AgentConversationGateway(runtime)
        gateway.initialize("/models/first.task", "/cache", "system")
        val firstSession = runtime.sessions.single()
        runtime.failNextSend = IllegalStateException("stale native conversation")
        var recoveryCalls = 0

        val response = gateway.sendMessageWithRecovery("original user prompt") {
            recoveryCalls++
            gateway.initialize("/models/recovered.task", "/cache", "system")
        }

        assertEquals(1, recoveryCalls)
        assertTrue(firstSession.closed)
        assertEquals(2, runtime.sessions.size)
        assertEquals(
            listOf("original user prompt", "original user prompt"),
            runtime.prompts,
        )
        assertEquals("response: original user prompt", response)
        assertTrue(gateway.isReady)
    }

    @Test
    fun doesNotRecoverForOrdinaryRequestErrors() = runBlocking {
        val runtime = FakeRuntime()
        val gateway = AgentConversationGateway(runtime)
        gateway.initialize("/models/aura.task", "/cache", "system")
        runtime.failNextSend = IllegalArgumentException("invalid request")
        var recoveryCalls = 0

        val error = runCatching {
            gateway.sendMessageWithRecovery("bad prompt") { recoveryCalls++ }
        }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        assertEquals(0, recoveryCalls)
        assertTrue(gateway.isReady)
    }

    @Test
    fun doesNotRetryWhenRecoveryFailsToCreateAReadySession() = runBlocking {
        val runtime = FakeRuntime()
        val gateway = AgentConversationGateway(runtime)
        gateway.initialize("/models/aura.task", "/cache", "system")
        runtime.failNextSend = IllegalStateException("stale native conversation")
        runtime.failNextCreate = true
        var recoveryCalls = 0

        val error = runCatching {
            gateway.sendMessageWithRecovery("original prompt") {
                recoveryCalls++
                gateway.initialize("/models/retry.task", "/cache", "system")
            }
        }.exceptionOrNull()

        assertTrue(error is IllegalStateException)
        assertEquals(1, recoveryCalls)
        assertFalse(gateway.isReady)
        assertEquals(1, runtime.prompts.size)
    }


    @Test
    fun streamsResponseDeltasFromTheActiveSession() = runBlocking {
        val runtime = FakeRuntime()
        val gateway = AgentConversationGateway(runtime)
        gateway.initialize("/models/aura.task", "/cache", "system")
        val chunks = mutableListOf<String>()

        val response = gateway.streamMessage("stream this", chunks::add)

        assertEquals("response: stream this", response)
        assertEquals(listOf("response: stream this"), chunks)
    }

    @Test
    fun forwardsApprovedToolResponsesAndPreservesTheNativeFollowUpTurn() = runBlocking {
        val runtime = FakeRuntime()
        val gateway = AgentConversationGateway(runtime)
        gateway.initialize("/models/aura.task", "/cache", "system")
        val session = runtime.sessions.single()
        session.toolResponseTurn = AgentConversationTurn("The requested search is complete.")
        val results = listOf("search_media" to """{"ok":true,"count":1}""")

        val response = gateway.sendToolResponses(results)

        assertEquals(results, session.receivedToolResponses)
        assertEquals("The requested search is complete.", response?.text)
    }

    @Test
    fun mismatchedNativeToolResultsRebuildTheSessionAndAllowSafePromptFallback() = runBlocking {
        val runtime = FakeRuntime()
        val gateway = AgentConversationGateway(runtime)
        gateway.initialize("/models/aura.task", "/cache", "system")
        val firstSession = runtime.sessions.single()
        firstSession.nextTurn = AgentConversationTurn(
            text = "I can search for that.",
            toolCalls = listOf(AgentNativeToolCall("search_media", mapOf("query" to "summer"))),
        )
        gateway.sendTurn("Find a summer photo")
        firstSession.leavePendingOnNullToolResponse = true
        var recoveryCount = 0

        val result = gateway.sendToolResponsesWithRecovery(
            listOf("open_latest_media" to """{"ok":true}"""),
        ) {
            recoveryCount++
            gateway.initialize("/models/recovered.task", "/cache", "rebuilt history")
        }

        assertEquals(1, recoveryCount)
        assertTrue(firstSession.cancelled)
        assertNull(result)
        assertTrue(gateway.isReady)
        assertFalse(gateway.hasPendingNativeToolCalls)
        assertEquals(2, runtime.sessions.size)
    }

    @Test
    fun cancellationWhileSendingNativeToolResultsDiscardsTheSession() = runBlocking {
        val runtime = FakeRuntime()
        val gateway = AgentConversationGateway(runtime)
        gateway.initialize("/models/aura.task", "/cache", "system")
        val session = runtime.sessions.single()
        session.nextTurn = AgentConversationTurn(
            text = "I can search for that.",
            toolCalls = listOf(AgentNativeToolCall("search_media", mapOf("query" to "summer"))),
        )
        gateway.sendTurn("Find a summer photo")
        session.cancelWhenSendingToolResponse = true

        val failure = runCatching {
            gateway.sendToolResponsesWithRecovery(listOf("search_media" to "{}")) {
                error("Cancellation must not trigger model recovery")
            }
        }.exceptionOrNull()

        assertTrue(failure is kotlinx.coroutines.CancellationException)
        assertTrue(session.cancelled)
        assertFalse(gateway.isReady)
    }

    @Test
    fun pendingNativeToolCallSurvivesTheApprovalBoundaryEvenAboveTheRebuildThreshold() = runBlocking {
        val runtime = FakeRuntime().apply { currentTokenCount = AgentConversationBudgetPolicy.REBUILD_AT_TOKENS }
        val gateway = AgentConversationGateway(runtime)
        gateway.initialize("/models/aura.task", "/cache", "system")
        val session = runtime.sessions.single()
        session.nextTurn = AgentConversationTurn(
            text = "I found a matching item.",
            toolCalls = listOf(AgentNativeToolCall("search_media", mapOf("query" to "summer"))),
        )

        val proposedTurn = gateway.sendTurn("Find my summer photo")

        assertEquals("I found a matching item.", proposedTurn.text)
        assertTrue(gateway.hasPendingNativeToolCalls)
        assertFalse(
            AgentConversationBudgetPolicy.shouldRebuild(
                gateway.currentTokenCount,
                gateway.hasPendingNativeToolCalls,
            ),
        )

        session.toolResponseTurn = AgentConversationTurn("The search result is ready.")
        val followUp = gateway.sendToolResponses(listOf("search_media" to """{"ok":true}"""))

        assertEquals("The search result is ready.", followUp?.text)
        assertFalse(gateway.hasPendingNativeToolCalls)
    }

    @Test
    fun closingSessionClearsPendingNativeToolCallState() = runBlocking {
        val runtime = FakeRuntime()
        val gateway = AgentConversationGateway(runtime)
        gateway.initialize("/models/aura.task", "/cache", "system")
        val first = runtime.sessions.single()
        first.nextTurn = AgentConversationTurn(
            text = "I can search for that.",
            toolCalls = listOf(AgentNativeToolCall("search_media", mapOf("query" to "summer"))),
        )

        gateway.sendTurn("Find a summer photo")

        assertTrue(gateway.hasPendingNativeToolCalls)
        gateway.close()

        assertFalse(gateway.isReady)
        assertFalse(gateway.hasPendingNativeToolCalls)
        gateway.initialize("/models/aura.task", "/cache", "rebuilt system")
        assertFalse(gateway.hasPendingNativeToolCalls)
    }

    @Test
    fun cancellingGenerationCancelsAndDiscardsTheActiveSession() {
        val runtime = FakeRuntime()
        val gateway = AgentConversationGateway(runtime)
        gateway.initialize("/models/aura.task", "/cache", "system")
        val session = runtime.sessions.single()

        gateway.cancel()

        assertTrue(session.cancelled)
        assertTrue(session.closed)
        assertFalse(gateway.isReady)
    }

    @Test
    fun mismatchedNativeToolResultsDiscardThePendingSessionInsteadOfLeavingItStuck() = runBlocking {
        val runtime = FakeRuntime()
        val gateway = AgentConversationGateway(runtime)
        gateway.initialize("/models/aura.task", "/cache", "system")
        val session = runtime.sessions.single()
        session.nextTurn = AgentConversationTurn(
            text = "I can search for that.",
            toolCalls = listOf(AgentNativeToolCall("search_media", mapOf("query" to "summer"))),
        )
        gateway.sendTurn("Find a summer photo")
        session.leavePendingOnNullToolResponse = true

        val failure = runCatching {
            gateway.sendToolResponses(listOf("open_latest_media" to """{"ok":true}"""))
        }.exceptionOrNull()

        assertTrue("A mismatched response must be rejected", failure is IllegalStateException)
        assertFalse("The invalid native session must not remain ready", gateway.isReady)
        assertTrue("The pending session must be cancelled", session.cancelled)
    }

    private class FakeRuntime : AgentConversationRuntime {
        val sessions = mutableListOf<FakeSession>()
        val prompts = mutableListOf<String>()
        var lastArguments: List<String>? = null
        var lastPrompt: String? = null
        var lastMaxContextTokens: Int? = null
        var failNextCreate: Boolean = false
        var failNextSend: Exception? = null
        var currentTokenCount: Int? = null

        override fun create(modelPath: String, cacheDir: String, systemPrompt: String, maxContextTokens: Int): AgentConversationSession {
            if (failNextCreate) {
                failNextCreate = false
                error("Simulated runtime initialization failure")
            }
            lastArguments = listOf(modelPath, cacheDir, systemPrompt)
            lastMaxContextTokens = maxContextTokens
            return FakeSession { prompt ->
                prompts += prompt
                lastPrompt = prompt
                failNextSend?.let { failure ->
                    failNextSend = null
                    throw failure
                }
                "response: $prompt"
            }.also { session ->
                session.tokenCount = currentTokenCount
                sessions += session
            }
        }
    }

    private class FakeSession(
        private val responder: (String) -> String,
    ) : AgentConversationSession {
        var closed = false
        var cancelled = false
        var tokenCount: Int? = null
        var receivedToolResponses: List<Pair<String, String>>? = null
        var toolResponseTurn: AgentConversationTurn? = null
        var nextTurn: AgentConversationTurn? = null
        var leavePendingOnNullToolResponse: Boolean = false
        var cancelWhenSendingToolResponse: Boolean = false
        private var nativeToolCallsPending = false
        override val hasPendingNativeToolCalls: Boolean get() = nativeToolCallsPending
        override fun currentTokenCount(): Int? = tokenCount
        override suspend fun sendTurn(prompt: String): AgentConversationTurn {
            val turn = nextTurn ?: AgentConversationTurn(sendMessage(prompt))
            nativeToolCallsPending = turn.toolCalls.isNotEmpty()
            return turn
        }
        override suspend fun sendToolResponses(results: List<Pair<String, String>>): AgentConversationTurn? {
            receivedToolResponses = results
            if (cancelWhenSendingToolResponse) throw kotlinx.coroutines.CancellationException("simulated native tool-response cancellation")
            if (leavePendingOnNullToolResponse) return null
            return toolResponseTurn.also { turn ->
                nativeToolCallsPending = turn?.toolCalls?.isNotEmpty() == true
            }
        }
        override suspend fun sendMessage(prompt: String): String {
            check(!closed) { "Session is closed" }
            return responder(prompt)
        }
        override fun cancel() {
            cancelled = true
            close()
        }
        override fun close() {
            closed = true
        }
    }
}
