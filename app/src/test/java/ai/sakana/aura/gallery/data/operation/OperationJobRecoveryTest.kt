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

        val recovered = OperationJobRecovery.markInterrupted(listOf(running, review, completed), nowEpochMillis = 99)

        assertEquals(OperationJobStatus.INTERRUPTED, recovered[0].status)
        assertEquals(45, recovered[0].progress)
        assertEquals(99L, recovered[0].finishedAtEpochMillis)
        assertEquals(OperationJobStatus.INTERRUPTED, recovered[1].status)
        assertEquals(OperationJobStatus.SUCCEEDED, recovered[2].status)
        assertEquals(6L, recovered[2].finishedAtEpochMillis)
    }

    @Test fun terminal_statuses_are_not_replayed() {
        assertTrue(OperationJobStatus.SUCCEEDED.isTerminal)
        assertTrue(OperationJobStatus.FAILED.isTerminal)
        assertTrue(OperationJobStatus.CANCELLED.isTerminal)
        assertTrue(OperationJobStatus.INTERRUPTED.isTerminal)
        assertNull(OperationJobStatus.RUNNING.takeIf { it.isTerminal })
        assertNull(OperationJobStatus.AWAITING_REVIEW.takeIf { it.isTerminal })
    }
}
