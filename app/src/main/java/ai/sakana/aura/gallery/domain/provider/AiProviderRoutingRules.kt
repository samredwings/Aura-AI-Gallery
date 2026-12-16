package ai.sakana.aura.gallery.domain.provider

/** Operations are deliberately granular: image editing does not imply video editing. */
enum class MediaAiOperation {
    IMAGE_GENERATION,
    IMAGE_TO_IMAGE,
    IMAGE_INPAINTING,
    OBJECT_REMOVAL,
    BACKGROUND_REMOVAL,
    IMAGE_UPSCALING,
    IMAGE_ENHANCEMENT,
    VIDEO_INPAINTING,
    VIDEO_OBJECT_REMOVAL,
    VIDEO_ENHANCEMENT,
    VIDEO_UPSCALING,
}

enum class AiExecutionPreference {
    /** Never send media to a remote service, even when the user has previously consented. */
    OFFLINE_ONLY,
    /** Prefer a ready local provider; remote execution still requires consent for this job. */
    AUTO,
    /** Use a remote provider only; consent is required for every routing decision. */
    REMOTE_ONLY,
}

enum class AiProviderKind {
    ON_DEVICE,
    REMOTE,
}

data class AiProviderCapability(
    val providerId: String,
    val kind: AiProviderKind,
    val operations: Set<MediaAiOperation>,
    val isConfigured: Boolean,
    val priority: Int = 0,
) {
    init {
        require(providerId.matches(Regex("[a-z0-9][a-z0-9._-]{0,63}"))) {
            "Provider ID must be a safe stable identifier."
        }
    }
}

data class AiProviderRoutingRequest(
    val operation: MediaAiOperation,
    val preference: AiExecutionPreference,
    /** Consent is scoped to this routing request; callers must not persist it as blanket consent. */
    val remoteConsentGrantedForThisJob: Boolean,
)

sealed interface AiProviderRoutingDecision {
    data class Selected(val providerId: String, val kind: AiProviderKind) : AiProviderRoutingDecision
    data object RemoteConsentRequired : AiProviderRoutingDecision
    data object NoCompatibleProvider : AiProviderRoutingDecision
    data object CompatibleProviderNotConfigured : AiProviderRoutingDecision
}

/**
 * Pure routing policy shared by image/video use cases. It never invents provider capabilities
 * and never treats prior consent as a substitute for consent on the current media job.
 */
object AiProviderRoutingRules {
    fun select(
        request: AiProviderRoutingRequest,
        providers: List<AiProviderCapability>,
    ): AiProviderRoutingDecision {
        val compatible = providers.filter { request.operation in it.operations }
        if (compatible.isEmpty()) return AiProviderRoutingDecision.NoCompatibleProvider

        val eligibleKinds = when (request.preference) {
            AiExecutionPreference.OFFLINE_ONLY -> setOf(AiProviderKind.ON_DEVICE)
            AiExecutionPreference.AUTO -> setOf(AiProviderKind.ON_DEVICE, AiProviderKind.REMOTE)
            AiExecutionPreference.REMOTE_ONLY -> setOf(AiProviderKind.REMOTE)
        }
        val eligible = compatible.filter { it.kind in eligibleKinds }
        if (eligible.isEmpty()) return AiProviderRoutingDecision.NoCompatibleProvider

        val configured = eligible.filter(AiProviderCapability::isConfigured)
        if (configured.isEmpty()) {
            return AiProviderRoutingDecision.CompatibleProviderNotConfigured
        }

        val local = configured
            .filter { it.kind == AiProviderKind.ON_DEVICE }
            .maxByOrNull(AiProviderCapability::priority)
        if (local != null) {
            return AiProviderRoutingDecision.Selected(local.providerId, local.kind)
        }

        if (request.preference == AiExecutionPreference.OFFLINE_ONLY) {
            return AiProviderRoutingDecision.NoCompatibleProvider
        }
        if (!request.remoteConsentGrantedForThisJob) {
            return AiProviderRoutingDecision.RemoteConsentRequired
        }

        val remote = configured
            .filter { it.kind == AiProviderKind.REMOTE }
            .maxByOrNull(AiProviderCapability::priority)
            ?: return AiProviderRoutingDecision.NoCompatibleProvider
        return AiProviderRoutingDecision.Selected(remote.providerId, remote.kind)
    }
}
