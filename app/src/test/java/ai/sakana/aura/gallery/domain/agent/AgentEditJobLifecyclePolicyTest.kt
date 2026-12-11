package ai.sakana.aura.gallery.domain.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentEditJobLifecyclePolicyTest {
    @Test fun allowsReviewedLifecycle() {
        assertTrue(AgentEditJobLifecyclePolicy.canTransition(AgentEditJobStage.REQUEST,AgentEditJobStage.PLAN))
        assertTrue(AgentEditJobLifecyclePolicy.canTransition(AgentEditJobStage.PLAN,AgentEditJobStage.PREVIEW))
        assertTrue(AgentEditJobLifecyclePolicy.canTransition(AgentEditJobStage.PREVIEW,AgentEditJobStage.REVIEW))
        assertTrue(AgentEditJobLifecyclePolicy.canTransition(AgentEditJobStage.REVIEW,AgentEditJobStage.COMMIT))
        assertTrue(AgentEditJobLifecyclePolicy.canTransition(AgentEditJobStage.COMMIT,AgentEditJobStage.COMPLETE))
    }
    @Test fun rejectsSkippedAndTerminalTransitions() {
        assertFalse(AgentEditJobLifecyclePolicy.canTransition(AgentEditJobStage.PLAN,AgentEditJobStage.COMMIT))
        assertFalse(AgentEditJobLifecyclePolicy.canTransition(AgentEditJobStage.CANCELLED,AgentEditJobStage.PLAN))
    }
    @Test fun nonLocalProvidersRequireConsent() {
        assertFalse(AgentEditJobLifecyclePolicy.requiresCloudApproval("local",false))
        assertTrue(AgentEditJobLifecyclePolicy.requiresCloudApproval("colab",false))
        assertTrue(AgentEditJobLifecyclePolicy.requiresCloudApproval("huggingface",false))
    }
    @Test fun commitRequiresApprovalAndArtifacts() {
        assertFalse(AgentEditJobLifecyclePolicy.canCommit(AgentEditJobStage.REVIEW,true,null))
        assertTrue(AgentEditJobLifecyclePolicy.canCommit(AgentEditJobStage.REVIEW,true,123L))
        assertFalse(AgentEditJobLifecyclePolicy.canCommit(AgentEditJobStage.REVIEW,false,null,hasPreview=false))
    }
}
