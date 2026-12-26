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

    @Test fun ordered_plan_steps_round_trip_and_keep_only_safe_step_summaries() {
        val ledger = AgentActionOutcomeLedger()
            .appendPlan(
                listOf(
                    AgentActionStep("action-1", 0, "search_media"),
                    AgentActionStep("action-2", 1, "open_tone_editor"),
                    AgentActionStep("action-3", 2, "refresh_library"),
                ),
            )
            .updateStep("action-1", AgentActionStepStatus.SUCCEEDED, "Completed")
            .updateStep("action-2", AgentActionStepStatus.EDITOR_HANDOFF, "Editor opened; user review required")
            .updateStep("action-3", AgentActionStepStatus.SKIPPED, "Not run after editor handoff")

        val restored = AgentActionOutcomeLedger.decode(ledger.encode())!!

        assertEquals(2, restored.successfulCount)
        assertEquals(0, restored.failedCount)
        assertEquals(
            listOf(
                AgentActionStepStatus.SUCCEEDED,
                AgentActionStepStatus.EDITOR_HANDOFF,
                AgentActionStepStatus.SKIPPED,
            ),
            restored.steps.map { it.status },
        )
        assertTrue(restored.summary().contains("2/3 plan step(s) completed"))
        assertTrue(restored.summary().contains("1 not run"))
        assertFalse(restored.encode().contains("content://"))
    }

    @Test fun failed_plan_step_makes_the_parent_partial_when_an_earlier_step_succeeded() {
        val ledger = AgentActionOutcomeLedger()
            .appendPlan(
                listOf(
                    AgentActionStep("action-1", 0, "search_media"),
                    AgentActionStep("action-2", 1, "open_latest_media"),
                    AgentActionStep("action-3", 2, "refresh_library"),
                ),
            )
            .updateStep("action-1", AgentActionStepStatus.SUCCEEDED)
            .updateStep("action-2", AgentActionStepStatus.FAILED)
            .updateStep("action-3", AgentActionStepStatus.SKIPPED)

        assertEquals(OperationJobStatus.PARTIAL, ledger.terminalStatus)
        assertEquals(1, ledger.successfulCount)
        assertEquals(1, ledger.failedCount)
    }

    @Test fun process_recovery_marks_running_steps_interrupted_and_pending_steps_skipped() {
        val ledger = AgentActionOutcomeLedger().appendPlan(
            listOf(
                AgentActionStep("running", 0, "open_video_editor", AgentActionStepStatus.RUNNING),
                AgentActionStep("pending", 1, "refresh_library", AgentActionStepStatus.PENDING),
                AgentActionStep("done", 2, "search_media", AgentActionStepStatus.SUCCEEDED),
            ),
        )

        val recovered = AgentActionOutcomeLedger.decode(
            ledger.markInterruptedByProcessDeath().encode(),
        )!!

        assertEquals(
            listOf(
                AgentActionStepStatus.INTERRUPTED,
                AgentActionStepStatus.SKIPPED,
                AgentActionStepStatus.SUCCEEDED,
            ),
            recovered.steps.map { it.status },
        )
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
        assertTrue(encoded.startsWith("AURA_AGENT_OUTCOMES_V3:"))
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

    @Test fun cancellation_preserves_step_history_even_when_no_step_succeeded_or_failed() {
        val ledger = AgentActionOutcomeLedger().appendPlan(
            listOf(
                AgentActionStep("running", 0, "open_video_editor", AgentActionStepStatus.INTERRUPTED),
                AgentActionStep("pending", 1, "refresh_library", AgentActionStepStatus.SKIPPED),
            ),
        )
        val job = OperationJob(
            id = "cancelled-plan",
            operation = "AGENT_TURN",
            status = OperationJobStatus.RUNNING,
            createdAtEpochMillis = 1,
            updatedAtEpochMillis = 2,
            error = ledger.encode(),
        )

        val cancelled = OperationJobOutcomePolicy.cancelled(job, "Cancelled by user", 99)

        assertEquals(ledger.encode(), cancelled.error)
        assertEquals(2, AgentActionOutcomeLedger.decode(cancelled.error)?.steps?.size)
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
        assertFalse(details.contains("AURA_AGENT_OUTCOMES_V3:"))
    }
    @Test fun version_three_step_metadata_round_trips_without_persisting_arguments() {
        val step = AgentActionStep(
            actionId = "step-1",
            sequence = 0,
            tool = "open_video_editor",
            dependsOnActionIds = listOf("step-0"),
            riskTier = "EXTERNAL_TRANSFER",
            requiredPreconditions = listOf("EXACT_APPROVED_PROPOSAL", "DOWNSTREAM_EXPLICIT_EFFECT_CONSENT"),
            postcondition = "Video Studio opens; remote upload needs separate consent.",
            idempotencyKey = "step-1",
            argumentsSha256 = "a".repeat(64),
        )
        val ledger = AgentActionOutcomeLedger().appendPlan(listOf(step))
        val encoded = ledger.encode()
        val restored = AgentActionOutcomeLedger.decode(encoded)!!

        assertEquals(step, restored.steps.single())
        assertFalse(encoded.contains("content://private"))
        assertFalse(encoded.contains("raw prompt text"))
        assertTrue(encoded.startsWith("AURA_AGENT_OUTCOMES_V3:"))
    }

    @Test fun version_two_history_remains_readable_with_safe_metadata_defaults() {
        val legacy = """AURA_AGENT_OUTCOMES_V2:{"successful":0,"failed":0,"failed_tools":[],"steps":[{"id":"legacy-step","sequence":0,"tool":"refresh_library","status":"PENDING","summary":""}]}"""
        val restored = AgentActionOutcomeLedger.decode(legacy)!!

        assertEquals("legacy-step", restored.steps.single().actionId)
        assertEquals("UNKNOWN", restored.steps.single().riskTier)
        assertEquals("legacy-step", restored.steps.single().idempotencyKey)
        assertEquals(null, restored.steps.single().argumentsSha256)
    }

    @Test fun interrupted_external_effects_are_marked_unknown_and_never_replayed() {
        val plan = AgentActionOutcomeLedger().appendPlan(
            listOf(
                AgentActionStep(
                    actionId = "remote-step",
                    sequence = 0,
                    tool = "open_video_editor",
                    status = AgentActionStepStatus.RUNNING,
                    riskTier = "EXTERNAL_TRANSFER",
                ),
                AgentActionStep(
                    actionId = "local-step",
                    sequence = 1,
                    tool = "refresh_library",
                    status = AgentActionStepStatus.PENDING,
                    riskTier = "READ_ONLY",
                ),
            ),
        )

        val recovered = AgentActionOutcomeLedger.decode(plan.markInterruptedByProcessDeath().encode())!!

        assertEquals(AgentActionStepStatus.UNKNOWN_OUTCOME, recovered.steps[0].status)
        assertEquals(AgentActionStepStatus.SKIPPED, recovered.steps[1].status)
        assertTrue(recovered.steps[0].status.isFinished)
        assertTrue(recovered.summary().contains("unknown outcome; reconcile before retrying"))
    }

}
