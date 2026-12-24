package ai.sakana.aura.gallery.domain.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentRemoteUploadApprovalPolicyTest {
    @Test
    fun exactProviderOperationSourceEffectAndByteCeilingMustMatchBeforeExpiry() {
        val now = 10_000L
        val source = AgentRemoteUploadApprovalPolicy.sha256("source bytes".toByteArray())
        val effect = AgentRemoteUploadApprovalPolicy.effectDigest("inpaint", "mask-1", "prompt-1")
        val approval = AgentRemoteUploadApprovalPolicy.issue(
            operationId = "job-1",
            providerId = "colab-ai-erase",
            sourceSha256 = source,
            effectSha256 = effect,
            maxUploadBytes = 500L,
            nowEpochMillis = now,
        )

        assertTrue(AgentRemoteUploadApprovalPolicy.matches(approval, "job-1", "colab-ai-erase", 500L, now + 1))
        assertFalse(AgentRemoteUploadApprovalPolicy.matches(approval, "job-2", "colab-ai-erase", 500L, now + 1))
        assertFalse(AgentRemoteUploadApprovalPolicy.matches(approval, "job-1", "colab-video", 500L, now + 1))
        assertFalse(AgentRemoteUploadApprovalPolicy.matches(approval, "job-1", "colab-ai-erase", 501L, now + 1))
        assertFalse(AgentRemoteUploadApprovalPolicy.matches(approval, "job-1", "colab-ai-erase", 500L, now + 120_000L))
    }

    @Test
    fun changedSourceOrEffectProducesDifferentConsentDigest() {
        val sourceA = AgentRemoteUploadApprovalPolicy.sha256("source-a".toByteArray())
        val sourceB = AgentRemoteUploadApprovalPolicy.sha256("source-b".toByteArray())
        val effectA = AgentRemoteUploadApprovalPolicy.effectDigest("remove", "mask-a")
        val effectB = AgentRemoteUploadApprovalPolicy.effectDigest("remove", "mask-b")
        val grantA = AgentRemoteUploadApprovalPolicy.issue("job", "colab-video", sourceA, effectA, 100L, 1_000L)

        val changedSource = grantA.copy(sourceSha256 = sourceB)
        val changedEffect = grantA.copy(effectSha256 = effectB)

        assertFalse(AgentRemoteUploadApprovalPolicy.matches(changedSource, "job", "colab-video", 100L, 1_001L))
        assertFalse(AgentRemoteUploadApprovalPolicy.matches(changedEffect, "job", "colab-video", 100L, 1_001L))
    }

    @Test
    fun effectDigestUsesLengthPrefixedFieldsRatherThanAmbiguousConcatenation() {
        val first = AgentRemoteUploadApprovalPolicy.effectDigest("ab", "c")
        val second = AgentRemoteUploadApprovalPolicy.effectDigest("a", "bc")
        assertFalse(first == second)
    }
}
