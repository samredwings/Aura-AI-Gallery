package ai.sakana.aura.gallery.domain.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentMemoryPolicyTest {
    @Test
    fun normalizeTrimsLimitsLengthAndRemovesControlCharactersAndPromptMarkers() {
        val normalized = AgentMemoryPolicy.normalize("  prefer metric\u0000 units ${AgentMemoryPolicy.BEGIN_REFERENCE} ${AgentMemoryPolicy.END_REFERENCE}  ")
        assertTrue(normalized.startsWith("prefer metric  units"))
        assertFalse(normalized.contains(AgentMemoryPolicy.BEGIN_REFERENCE))
        assertFalse(normalized.contains(AgentMemoryPolicy.END_REFERENCE))
        assertTrue(normalized.length <= AgentMemoryPolicy.MAX_MEMORY_LENGTH)
        assertEquals(AgentMemoryPolicy.MAX_MEMORY_LENGTH, AgentMemoryPolicy.normalize("x".repeat(500)).length)
    }

    @Test
    fun boundedForPromptLimitsCountAndTotalCharacters() {
        val result = AgentMemoryPolicy.boundedForPrompt(List(AgentMemoryPolicy.MAX_MEMORIES_PER_TURN + 4) { "m".repeat(300) })
        assertTrue(result.size <= AgentMemoryPolicy.MAX_MEMORIES_PER_TURN)
        assertTrue(result.sumOf(String::length) <= AgentMemoryPolicy.MAX_TOTAL_MEMORY_CHARS)
    }

    @Test
    fun boundedForPromptDropsBlankNotes() {
        assertEquals(listOf("one"), AgentMemoryPolicy.boundedForPrompt(listOf("  ", "one", "\n")))
    }

    @Test
    fun unknownStoredResponseStyleFallsBackToBalanced() {
        assertEquals(AgentResponseStyle.BALANCED, AgentResponseStyle.fromStoredValue("unknown"))
        assertEquals(AgentResponseStyle.CONCISE, AgentResponseStyle.fromStoredValue("concise"))
        assertEquals(AgentResponseStyle.DETAILED, AgentResponseStyle.fromStoredValue("DETAILED"))
    }
}
