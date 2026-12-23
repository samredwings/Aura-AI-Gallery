package ai.sakana.aura.gallery.domain.editing

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentEditJobStageTest {
    @Test
    fun aPlanMustBeApprovedBeforeTheEditorCanOpen() {
        assertTrue(AgentEditJobLifecyclePolicy.canTransition(AgentEditJobStage.REQUESTED, AgentEditJobStage.PLANNED))
        assertTrue(AgentEditJobLifecyclePolicy.canTransition(AgentEditJobStage.PLANNED, AgentEditJobStage.APPROVED))
        assertTrue(AgentEditJobLifecyclePolicy.canTransition(AgentEditJobStage.APPROVED, AgentEditJobStage.EDITOR_OPEN))
        assertFalse(AgentEditJobLifecyclePolicy.canTransition(AgentEditJobStage.PLANNED, AgentEditJobStage.EDITOR_OPEN))
        assertFalse(AgentEditJobLifecyclePolicy.canTransition(AgentEditJobStage.REQUESTED, AgentEditJobStage.COMMITTED))
    }

    @Test
    fun aResultCanBeCommittedFromTheReviewStage() {
        assertTrue(AgentEditJobLifecyclePolicy.canTransition(AgentEditJobStage.PROCESSING, AgentEditJobStage.PREVIEW_READY))
        assertTrue(AgentEditJobLifecyclePolicy.canTransition(AgentEditJobStage.EDITOR_OPEN, AgentEditJobStage.PREVIEW_READY))
        assertTrue(AgentEditJobLifecyclePolicy.canTransition(AgentEditJobStage.PREVIEW_READY, AgentEditJobStage.COMMITTED))
        assertFalse(AgentEditJobLifecyclePolicy.canTransition(AgentEditJobStage.EDITOR_OPEN, AgentEditJobStage.COMMITTED))
        assertFalse(AgentEditJobLifecyclePolicy.canTransition(AgentEditJobStage.PROCESSING, AgentEditJobStage.COMMITTED))
        assertFalse(AgentEditJobLifecyclePolicy.canTransition(AgentEditJobStage.PLANNED, AgentEditJobStage.COMMITTED))
    }

    @Test
    fun previewReadyJobsBecomeInterruptedAfterTheirTemporaryPreviewIsLost() {
        assertTrue(AgentEditJobLifecyclePolicy.canTransition(AgentEditJobStage.PREVIEW_READY, AgentEditJobStage.INTERRUPTED))
        assertFalse(AgentEditJobLifecyclePolicy.canTransition(AgentEditJobStage.INTERRUPTED, AgentEditJobStage.COMMITTED))
    }

    @Test
    fun terminalJobsCannotBeReplayed() {
        listOf(AgentEditJobStage.COMMITTED, AgentEditJobStage.DISCARDED, AgentEditJobStage.CANCELLED, AgentEditJobStage.INTERRUPTED).forEach { terminal ->
            assertFalse(AgentEditJobLifecyclePolicy.canTransition(terminal, AgentEditJobStage.PROCESSING))
            assertFalse(AgentEditJobLifecyclePolicy.canTransition(terminal, AgentEditJobStage.COMMITTED))
        }
    }
}
