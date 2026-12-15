package ai.sakana.aura.gallery.data.agent

import ai.sakana.aura.gallery.domain.agent.AgentResponseStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentPromptBudgetTest {
    @Test
    fun userPromptIsBoundedByUtf8BytesAndPreservesTheBeginningOfTheCurrentRequest() {
        val request = "Open my private gallery " + "📷".repeat(2_000)
        val prompt = AgentPromptBudget.composeUserMessage(
            userRequest = request,
            skills = listOf("Large skill" to "x".repeat(20_000)),
            memories = listOf("y".repeat(2_000)),
            responseStyle = AgentResponseStyle.DETAILED,
        )

        assertTrue(prompt.toByteArray(Charsets.UTF_8).size <= AgentPromptBudget.MAX_TURN_PROMPT_BYTES)
        assertTrue(prompt.contains("Open my private gallery"))
        assertFalse(prompt.contains("x".repeat(300)))
    }

    @Test
    fun toolContinuationDoesNotDuplicateTheOriginalRequestAndCapsToolResults() {
        val request = "Find the photo named summer and open it"
        val prompt = AgentPromptBudget.composeToolContinuation(
            toolResults = "[" + "x".repeat(4_000) + "]",
            originalUserPrompt = request,
            skills = emptyList(),
            memories = emptyList(),
            responseStyle = AgentResponseStyle.BALANCED,
        )

        assertTrue(prompt.toByteArray(Charsets.UTF_8).size <= AgentPromptBudget.MAX_TURN_PROMPT_BYTES)
        assertEquals(1, Regex(Regex.escape(request)).findAll(prompt).count())
        assertTrue(prompt.contains("Tool results exceeded the safe context limit"))
    }

    @Test
    fun utf8TruncationNeverSplitsAMultibyteCharacter() {
        val prompt = AgentPromptBudget.composeUserMessage(
            userRequest = "📷".repeat(2_000),
            skills = emptyList(),
        )

        assertTrue(prompt.toByteArray(Charsets.UTF_8).size <= AgentPromptBudget.MAX_TURN_PROMPT_BYTES)
        assertFalse(prompt.contains("\uFFFD"))
        assertEquals(0, prompt.toByteArray(Charsets.UTF_8).size % 4)
    }
}
