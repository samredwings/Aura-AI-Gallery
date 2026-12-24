package ai.sakana.aura.gallery.presentation

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job

/**
 * Cancels the active approval and any follow-up model turn that may briefly overlap its callback.
 * The native conversation is cancelled only when a follow-up model turn is actually running.
 */
internal object AgentExecutionStopper {
    fun cancelActiveJobs(
        approvalJob: Job?,
        followUpJob: Job?,
        cause: CancellationException,
        cancelConversation: () -> Unit,
    ): Boolean {
        val activeApproval = approvalJob?.takeIf { it.isActive }
        val activeFollowUp = followUpJob?.takeIf { it.isActive }
        if (activeApproval == null && activeFollowUp == null) return false

        activeApproval?.cancel(cause)
        activeFollowUp?.let { job ->
            job.cancel(cause)
            cancelConversation()
        }
        return true
    }
}
