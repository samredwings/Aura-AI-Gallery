package ai.sakana.aura.gallery.presentation

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentExecutionStopperTest {
    @Test
    fun stopCancelsApprovalAndOverlappingFollowUpTurn() {
        val approval = Job()
        val followUp = Job()
        var conversationCancelCount = 0

        val cancelled = AgentExecutionStopper.cancelActiveJobs(
            approvalJob = approval,
            followUpJob = followUp,
            cause = CancellationException("user pressed Stop"),
            cancelConversation = { conversationCancelCount++ },
        )

        assertTrue(cancelled)
        assertTrue(approval.isCancelled)
        assertTrue(followUp.isCancelled)
        assertEquals(1, conversationCancelCount)
    }

    @Test
    fun stopDuringApprovalDoesNotCancelAnIdleConversation() {
        val approval = Job()
        var conversationCancelCount = 0

        val cancelled = AgentExecutionStopper.cancelActiveJobs(
            approvalJob = approval,
            followUpJob = null,
            cause = CancellationException("user pressed Stop"),
            cancelConversation = { conversationCancelCount++ },
        )

        assertTrue(cancelled)
        assertTrue(approval.isCancelled)
        assertEquals(0, conversationCancelCount)
    }

    @Test
    fun stopDuringApprovalCancelsPendingNativeToolCallBeforeFollowUpStarts() {
        val approval = Job()
        var conversationCancelCount = 0

        val cancelled = AgentExecutionStopper.cancelActiveJobs(
            approvalJob = approval,
            followUpJob = null,
            hasPendingNativeToolCalls = true,
            cause = CancellationException("user pressed Stop"),
            cancelConversation = { conversationCancelCount++ },
        )

        assertTrue(cancelled)
        assertTrue(approval.isCancelled)
        assertEquals(1, conversationCancelCount)
    }

    @Test
    fun stopOfFollowUpTurnCancelsNativeConversationEvenIfApprovalAlreadyFinished() {
        val followUp = Job()
        var conversationCancelCount = 0

        val cancelled = AgentExecutionStopper.cancelActiveJobs(
            approvalJob = null,
            followUpJob = followUp,
            cause = CancellationException("user pressed Stop"),
            cancelConversation = { conversationCancelCount++ },
        )

        assertTrue(cancelled)
        assertTrue(followUp.isCancelled)
        assertEquals(1, conversationCancelCount)
    }

    @Test
    fun noActiveJobsDoesNotTriggerCancellationSideEffects() {
        val completedApproval = Job().apply { complete() }
        val completedFollowUp = Job().apply { complete() }
        var conversationCancelCount = 0

        val cancelled = AgentExecutionStopper.cancelActiveJobs(
            approvalJob = completedApproval,
            followUpJob = completedFollowUp,
            cause = CancellationException("user pressed Stop"),
            cancelConversation = { conversationCancelCount++ },
        )

        assertFalse(cancelled)
        assertFalse(completedApproval.isCancelled)
        assertFalse(completedFollowUp.isCancelled)
        assertEquals(0, conversationCancelCount)
    }
}
