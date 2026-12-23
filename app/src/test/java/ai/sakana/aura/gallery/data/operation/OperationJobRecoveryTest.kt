package ai.sakana.aura.gallery.data.operation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OperationJobRecoveryTest {
    @Test fun only_non_terminal_jobs_are_marked_interrupted_on_restart() {
        val running = OperationJob("running", "VIDEO_EDIT", OperationJobStatus.RUNNING, 1, 2, startedAtEpochMillis = 2, progress = 45)
        val review = OperationJob("review", "AI_ERASE", OperationJobStatus.AWAITING_REVIEW, 3, 4)
        val completed = OperationJob("done", "TEXT_TO_IMAGE", OperationJobStatus.SUCCEEDED, 5, 6, finishedAtEpochMillis = 6, progress = 100)
        val outcomes = AgentActionOutcomeLedger().plus(
            listOf(
                "search_media" to """{"ok":true,"items":[]}""",
                "open_video_editor" to """{"ok":false,"error":"No video found"}""",
            ),
        )
        val interruptedAgent = OperationJob(
            "agent", "AGENT_TURN", OperationJobStatus.AWAITING_REVIEW, 7, 8,
            error = outcomes.encode(),
        )

        val recovered = OperationJobRecovery.markInterrupted(
            listOf(running, review, completed, interruptedAgent),
            nowEpochMillis = 99,
        )

        assertEquals(OperationJobStatus.INTERRUPTED, recovered[0].status)
        assertEquals(45, recovered[0].progress)
        assertEquals(99L, recovered[0].finishedAtEpochMillis)
        assertEquals(OperationJobStatus.INTERRUPTED, recovered[1].status)
        assertEquals(OperationJobStatus.SUCCEEDED, recovered[2].status)
        assertEquals(6L, recovered[2].finishedAtEpochMillis)
        assertEquals(OperationJobStatus.INTERRUPTED, recovered[3].status)
        assertEquals(outcomes.encode(), recovered[3].error)
        assertTrue(recovered[3].message.orEmpty().contains("1 approved action(s) succeeded; 1 failed"))
    }

    @Test fun terminal_statuses_are_not_replayed() {
        assertTrue(OperationJobStatus.SUCCEEDED.isTerminal)
        assertTrue(OperationJobStatus.PARTIAL.isTerminal)
        assertTrue(OperationJobStatus.FAILED.isTerminal)
        assertTrue(OperationJobStatus.CANCELLED.isTerminal)
        assertTrue(OperationJobStatus.INTERRUPTED.isTerminal)
        assertNull(OperationJobStatus.RUNNING.takeIf { it.isTerminal })
        assertNull(OperationJobStatus.AWAITING_REVIEW.takeIf { it.isTerminal })
    }
}
