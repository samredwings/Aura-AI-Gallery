package ai.sakana.aura.gallery.domain.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentResponseTruthPolicyTest {
    @Test
    fun `blank structured response does not claim the request completed`() {
        val response = AgentResponseParser.parse("""{"message":"  ","actions":[]}""")

        assertTrue(response.message.isNotBlank())
        assertTrue(response.message.contains("couldn't", ignoreCase = true))
    }

    @Test
    fun `editor navigation response cannot claim that image pixels were edited or saved`() {
        val response = AgentResponseParser.parse(
            """{"message":"I've processed your image and the edited photo is already displayed.","actions":[{"tool":"open_ai_erase","arguments":{"query":"current photo","operation":"remove watermark"}}]}""",
        )

        assertEquals(AgentResponseTruthPolicy.EDIT_NOT_COMPLETED_MESSAGE, response.message)
    }

    @Test
    fun `accurate editor instructions are preserved`() {
        val message = "I opened the photo in AI Erase. Review the mask and save a separate copy."
        val response = AgentResponseParser.parse(
            """{"message":${com.google.gson.Gson().toJson(message)},"actions":[{"tool":"open_ai_erase","arguments":{"query":"current photo"}}]}""",
        )

        assertEquals(message, response.message)
    }

    @Test
    fun common_displayed_ready_and_finished_edit_claims_are_corrected() {
        listOf(
            "Your edited image is ready and displayed above.",
            "I've finished editing your photo.",
            "Here's your modified image.",
        ).forEach { claim ->
            assertEquals(AgentResponseTruthPolicy.EDIT_NOT_COMPLETED_MESSAGE, AgentResponseTruthPolicy.normalize(claim))
        }
    }

    @Test
    fun a_clear_statement_that_editing_has_not_happened_is_not_rewritten() {
        val message = "I haven't edited the photo yet. The editor is ready for you to review."
        assertEquals(message, AgentResponseTruthPolicy.normalize(message))
    }
}
