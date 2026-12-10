package ai.sakana.aura.gallery.data.vision.ncnn

import java.net.URI

enum class NcnnModelArtifactRole(val extension: String) {
    PARAM(".param"),
    BIN(".bin"),
}

/** Immutable metadata for one independently verified NCNN model file. */
data class NcnnModelArtifact(
    val role: NcnnModelArtifactRole,
    val fileName: String,
    val downloadUrl: String,
    val sha256: String,
    val expectedBytes: Long,
) {
    init {
        require(fileName.matches(SAFE_FILE_NAME) && !fileName.contains("..")) {
            "NCNN model artifact must use a safe base filename."
        }
        require(fileName.endsWith(role.extension, ignoreCase = true)) {
            "NCNN ${role.name} artifact must end in ${role.extension}."
        }
        val uri = URI(downloadUrl)
        require(uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank() && uri.userInfo == null) {
            "NCNN model artifacts must use an HTTPS URL without embedded credentials."
        }
        require(sha256.matches(SHA256_PATTERN)) {
            "NCNN model artifact SHA-256 must contain exactly 64 hexadecimal characters."
        }
        require(expectedBytes in 1L..MAX_ARTIFACT_BYTES) {
            "NCNN model artifact size must be between 1 byte and 2 GB."
        }
    }

    companion object {
        private val SAFE_FILE_NAME = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")
        private val SHA256_PATTERN = Regex("[0-9a-fA-F]{64}")
        const val MAX_ARTIFACT_BYTES = 2L * 1024L * 1024L * 1024L
    }
}

/**
 * A model package records source and weight licensing separately. The explicit
 * [redistributionApproved] gate must be reviewed before any model can be installed.
 */
data class NcnnModelSpec(
    val id: String,
    val version: String,
    val displayName: String,
    val sourceRepositoryUrl: String,
    val sourceRevision: String,
    val sourceCodeLicenseSpdx: String?,
    val weightsLicenseSpdx: String?,
    val redistributionApproved: Boolean,
    val requirements: NcnnModelRequirements,
    val inputContract: String,
    val outputContract: String,
    val artifacts: List<NcnnModelArtifact>,
) {
    init {
        require(id.matches(SAFE_ID) && !id.contains("..")) { "NCNN model ID is not safe." }
        require(version.matches(SAFE_VERSION) && !version.contains("..")) { "NCNN model version is not safe." }
        require(displayName.isNotBlank()) { "NCNN model display name must not be blank." }
        val repository = URI(sourceRepositoryUrl)
        require(
            repository.scheme.equals("https", ignoreCase = true) &&
                !repository.host.isNullOrBlank() &&
                repository.userInfo == null &&
                repository.query == null &&
                repository.fragment == null,
        ) {
            "NCNN source repository must use a credential-free HTTPS repository URL."
        }
        require(sourceRevision.matches(COMMIT_SHA)) {
            "NCNN source revision must be pinned to a full 40-character commit SHA."
        }
        require(requirements.modelId == id) { "NCNN execution requirements must reference this model ID." }
        require(inputContract.isNotBlank() && outputContract.isNotBlank()) {
            "NCNN input and output tensor contracts must be documented."
        }
        require(artifacts.map(NcnnModelArtifact::role).toSet() == NcnnModelArtifactRole.entries.toSet()) {
            "NCNN model package must contain exactly one .param and one .bin artifact."
        }
        require(artifacts.map(NcnnModelArtifact::fileName).distinct().size == artifacts.size) {
            "NCNN model artifact filenames must be unique."
        }
    }

    companion object {
        private val SAFE_ID = Regex("[a-z0-9][a-z0-9._-]{0,63}")
        private val SAFE_VERSION = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")
        private val COMMIT_SHA = Regex("[0-9a-fA-F]{40}")
    }
}

/**
 * Intentionally empty until a particular model's source license, weight license,
 * provenance, redistribution rights and quality gate have been reviewed.
 */
object NcnnModelCatalog {
    private val registeredModels: List<NcnnModelSpec> = emptyList()

    val all: List<NcnnModelSpec>
        get() = registeredModels

    fun find(modelId: String): NcnnModelSpec? =
        registeredModels.firstOrNull { it.id == modelId }

    fun installableModels(device: NcnnDeviceProfile): List<NcnnModelSpec> =
        registeredModels.filter { NcnnModelInstallPolicy.evaluate(it, device) is NcnnModelInstallDecision.Allowed }
}

internal sealed interface NcnnModelInstallDecision {
    data class Allowed(val executionPlan: NcnnExecutionPlan) : NcnnModelInstallDecision

    data class Rejected(
        val reason: NcnnModelInstallRejection,
        val deviceFailure: NcnnEligibilityFailure? = null,
    ) : NcnnModelInstallDecision
}

internal enum class NcnnModelInstallRejection {
    SOURCE_LICENSE_MISSING,
    WEIGHTS_LICENSE_MISSING,
    REDISTRIBUTION_NOT_APPROVED,
    DEVICE_INELIGIBLE,
}

internal object NcnnModelInstallPolicy {
    fun evaluate(
        spec: NcnnModelSpec,
        device: NcnnDeviceProfile,
    ): NcnnModelInstallDecision {
        if (spec.sourceCodeLicenseSpdx.isNullOrBlank()) {
            return NcnnModelInstallDecision.Rejected(NcnnModelInstallRejection.SOURCE_LICENSE_MISSING)
        }
        if (spec.weightsLicenseSpdx.isNullOrBlank()) {
            return NcnnModelInstallDecision.Rejected(NcnnModelInstallRejection.WEIGHTS_LICENSE_MISSING)
        }
        if (!spec.redistributionApproved) {
            return NcnnModelInstallDecision.Rejected(NcnnModelInstallRejection.REDISTRIBUTION_NOT_APPROVED)
        }

        val plan = NcnnExecutionPolicy.plan(spec.requirements, device)
        if (!plan.isSupported) {
            return NcnnModelInstallDecision.Rejected(
                reason = NcnnModelInstallRejection.DEVICE_INELIGIBLE,
                deviceFailure = plan.failure,
            )
        }
        return NcnnModelInstallDecision.Allowed(plan)
    }
}
