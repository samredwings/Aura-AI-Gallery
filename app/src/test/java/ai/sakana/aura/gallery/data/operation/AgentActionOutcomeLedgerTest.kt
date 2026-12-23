package ai.sakana.aura.gallery.data.operation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentActionOutcomeLedgerTest {
    @Test fun empty_outcome_ledger_cannot_be_marked_successful() {
        assertEquals(OperationJobStatus.FAILED, AgentActionOutcomeLedger().terminalStatus)
    }

    @Test fun all_successful_tool_results_complete_as_succeeded() {
        val ledger = AgentActionOutcomeLedger().plus(listOf(
            "search_media" to """{"ok":true,"count":2,"items":[]}""",
            "open_latest_media" to """{"ok":true,"result":"Opened photo"}""",
        ))
        assertEquals(2, ledger.successfulCount)
        assertEquals(0, ledger.failedCount)
        assertEquals(OperationJobStatus.SUCCEEDED, ledger.terminalStatus)
    }

    @Test fun all_failed_tool_results_complete_as_failed() {
        val ledger = AgentActionOutcomeLedger().plus(
            listOf("open_video_editor" to """{"ok":false,"error":"No video found"}"""),
        )
        assertEquals(0, ledger.successfulCount)
        assertEquals(1, ledger.failedCount)
        assertEquals(OperationJobStatus.FAILED, ledger.terminalStatus)
        assertTrue(ledger.summary().contains("open_video_editor"))
    }

    @Test fun mixed_results_complete_as_partial() {
        val ledger = AgentActionOutcomeLedger().plus(listOf(
            "search_media" to """{"ok":true,"items":[]}""",
            "open_video_editor" to """{"ok":false,"error":"No video found"}""",
        ))
        assertEquals(OperationJobStatus.PARTIAL, ledger.terminalStatus)
        assertEquals(1, ledger.successfulCount)
        assertEquals(1, ledger.failedCount)
    }

    @Test fun outcomes_accumulate_across_multiple_approval_rounds() {
        val firstRound = AgentActionOutcomeLedger().plus(listOf(
            "search_media" to """{"ok":true,"items":[]}""",
            "open_video_editor" to """{"ok":false,"error":"No video found"}""",
        ))
        val restored = AgentActionOutcomeLedger.decode(firstRound.encode())!!
        val secondRound = restored.plus(
            listOf("open_settings" to """{"ok":true,"result":"Opened settings"}"""),
        )
        assertEquals(2, secondRound.successfulCount)
        assertEquals(1, secondRound.failedCount)
        assertEquals(OperationJobStatus.PARTIAL, secondRound.terminalStatus)
    }

    @Test fun malformed_or_unstructured_results_fail_closed() {
        val ledger = AgentActionOutcomeLedger().plus(listOf(
            "search_media" to "not-json",
            "open_settings" to """{"result":"Opened settings"}""",
        ))
        assertEquals(0, ledger.successfulCount)
        assertEquals(2, ledger.failedCount)
        assertEquals(OperationJobStatus.FAILED, ledger.terminalStatus)
    }

    @Test fun persisted_ledger_contains_no_tool_payload_or_media_uri() {
        val ledger = AgentActionOutcomeLedger().plus(
            listOf("search_media" to """{"ok":false,"error":"content://private/photo"}"""),
        )
        val encoded = ledger.encode()
        assertFalse(encoded.contains("content://"))
        assertTrue(encoded.startsWith("AURA_AGENT_OUTCOMES_V1:"))
        assertEquals(ledger, AgentActionOutcomeLedger.decode(encoded))
    }

    @Test fun user_cancellation_remains_cancelled_and_preserves_the_outcome_summary() {
        val ledger = AgentActionOutcomeLedger().plus(listOf(
            "search_media" to """{"ok":true,"items":[]}""",
            "open_video_editor" to """{"ok":false,"error":"No video found"}""",
        ))
        val job = OperationJob(
            id = "agent",
            operation = "AGENT_TURN",
            status = OperationJobStatus.RUNNING,
            createdAtEpochMillis = 1,
            updatedAtEpochMillis = 2,
            error = ledger.encode(),
        )

        val cancelled = OperationJobOutcomePolicy.cancelled(job, "Cancelled by user", 99)

        assertEquals(OperationJobStatus.CANCELLED, cancelled.status)
        assertEquals(99L, cancelled.finishedAtEpochMillis)
        assertEquals("Cancelled by user", cancelled.message)
        assertEquals(ledger.encode(), cancelled.error)
    }

    @Test fun display_details_keeps_specific_errors_for_non_agent_operations() {
        val details = AgentActionOutcomeLedger.displayDetails(
            error = "Colab timed out after 30 seconds",
            message = "Failed",
        )
        assertEquals("Failed Colab timed out after 30 seconds", details)
    }

    @Test fun display_details_decodes_the_agent_ledger_without_showing_its_storage_prefix() {
        val ledger = AgentActionOutcomeLedger().plus(listOf(
            "search_media" to """{"ok":true,"items":[]}""",
            "open_video_editor" to """{"ok":false,"error":"No video found"}""",
        ))
        val details = AgentActionOutcomeLedger.displayDetails(ledger.encode(), ledger.summary())
        assertTrue(details.contains("1 approved action(s) succeeded; 1 failed"))
        assertFalse(details.contains("AURA_AGENT_OUTCOMES_V1:"))
    }
}
