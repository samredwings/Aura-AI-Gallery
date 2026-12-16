package ai.sakana.aura.gallery.domain.provider

import org.junit.Assert.assertEquals
import org.junit.Test

class AiProviderRoutingRulesTest {
    private val local = AiProviderCapability(
        providerId = "lama-local",
        kind = AiProviderKind.ON_DEVICE,
        operations = setOf(MediaAiOperation.IMAGE_INPAINTING),
        isConfigured = true,
    )
    private val remote = AiProviderCapability(
        providerId = "colab",
        kind = AiProviderKind.REMOTE,
        operations = setOf(MediaAiOperation.IMAGE_INPAINTING, MediaAiOperation.VIDEO_INPAINTING),
        isConfigured = true,
    )

    @Test
    fun offlineOnlyNeverSelectsRemoteEvenWhenConsentWasGranted() {
        assertEquals(
            AiProviderRoutingDecision.Selected("lama-local", AiProviderKind.ON_DEVICE),
            AiProviderRoutingRules.select(
                AiProviderRoutingRequest(MediaAiOperation.IMAGE_INPAINTING, AiExecutionPreference.OFFLINE_ONLY, true),
                listOf(local, remote),
            ),
        )
        assertEquals(
            AiProviderRoutingDecision.NoCompatibleProvider,
            AiProviderRoutingRules.select(
                AiProviderRoutingRequest(MediaAiOperation.VIDEO_INPAINTING, AiExecutionPreference.OFFLINE_ONLY, true),
                listOf(remote),
            ),
        )
    }

    @Test
    fun autoPrefersConfiguredLocalProviderWithoutRequestingRemoteConsent() {
        assertEquals(
            AiProviderRoutingDecision.Selected("lama-local", AiProviderKind.ON_DEVICE),
            AiProviderRoutingRules.select(
                AiProviderRoutingRequest(MediaAiOperation.IMAGE_INPAINTING, AiExecutionPreference.AUTO, false),
                listOf(remote, local),
            ),
        )
    }

    @Test
    fun autoRequiresPerJobConsentBeforeSelectingRemoteFallback() {
        val request = AiProviderRoutingRequest(
            MediaAiOperation.VIDEO_INPAINTING,
            AiExecutionPreference.AUTO,
            remoteConsentGrantedForThisJob = false,
        )
        assertEquals(AiProviderRoutingDecision.RemoteConsentRequired, AiProviderRoutingRules.select(request, listOf(remote)))
        assertEquals(
            AiProviderRoutingDecision.Selected("colab", AiProviderKind.REMOTE),
            AiProviderRoutingRules.select(request.copy(remoteConsentGrantedForThisJob = true), listOf(remote)),
        )
    }

    @Test
    fun remoteOnlyRequiresConsentAndNeverSelectsLocalProvider() {
        val request = AiProviderRoutingRequest(
            MediaAiOperation.IMAGE_INPAINTING,
            AiExecutionPreference.REMOTE_ONLY,
            remoteConsentGrantedForThisJob = false,
        )
        assertEquals(AiProviderRoutingDecision.RemoteConsentRequired, AiProviderRoutingRules.select(request, listOf(local, remote)))
        assertEquals(
            AiProviderRoutingDecision.Selected("colab", AiProviderKind.REMOTE),
            AiProviderRoutingRules.select(request.copy(remoteConsentGrantedForThisJob = true), listOf(local, remote)),
        )
    }

    @Test
    fun imageCapabilityDoesNotImplyVideoCapability() {
        assertEquals(
            AiProviderRoutingDecision.NoCompatibleProvider,
            AiProviderRoutingRules.select(
                AiProviderRoutingRequest(MediaAiOperation.VIDEO_UPSCALING, AiExecutionPreference.AUTO, true),
                listOf(local, remote),
            ),
        )
    }

    @Test
    fun compatibleButUnconfiguredProviderIsReportedSeparately() {
        val unavailable = remote.copy(isConfigured = false)
        assertEquals(
            AiProviderRoutingDecision.CompatibleProviderNotConfigured,
            AiProviderRoutingRules.select(
                AiProviderRoutingRequest(MediaAiOperation.VIDEO_INPAINTING, AiExecutionPreference.REMOTE_ONLY, true),
                listOf(unavailable),
            ),
        )
    }
}
