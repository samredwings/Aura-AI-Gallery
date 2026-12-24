package ai.sakana.aura.gallery.presentation

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job

/**
 * Cancels the active approval and any follow-up model turn that may briefly overlap its callback.
 * An approval can also hold an unresolved native tool call before the follow-up job starts; that
 * session must be discarded too, or the next user turn would reuse an incomplete conversation.
 */
internal object AgentExecutionStopper {
    fun cancelActiveJobs(
        approvalJob: Job?,
        followUpJob: Job?,
        hasPendingNativeToolCalls: Boolean = false,
        cause: CancellationException,
        cancelConversation: () -> Unit,
    ): Boolean {
        val activeApproval = approvalJob?.takeIf { it.isActive }
        val activeFollowUp = followUpJob?.takeIf { it.isActive }
        if (activeApproval == null && activeFollowUp == null) return false

        activeApproval?.cancel(cause)
        activeFollowUp?.cancel(cause)
        if (activeFollowUp != null || hasPendingNativeToolCalls) cancelConversation()
        return true
    }
}
