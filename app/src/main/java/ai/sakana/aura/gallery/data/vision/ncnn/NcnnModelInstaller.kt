package ai.sakana.aura.gallery.data.vision.ncnn

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale
import java.util.Properties
import java.util.UUID

internal enum class NcnnModelInstalledState {
    NOT_INSTALLED,
    INSTALLED,
    CORRUPT,
}

internal sealed interface NcnnModelInstallResult {
    data class Installed(val directory: File) : NcnnModelInstallResult
    data class AlreadyInstalled(val directory: File) : NcnnModelInstallResult
    data class Rejected(val reason: NcnnModelInstallRejection) : NcnnModelInstallResult
    data class IntegrityFailure(val role: NcnnModelArtifactRole) : NcnnModelInstallResult
    data object MissingArtifacts : NcnnModelInstallResult
    data object ExistingVersionCorrupt : NcnnModelInstallResult
    data object AtomicMoveUnsupported : NcnnModelInstallResult
    data object StorageFailure : NcnnModelInstallResult
}

/**
 * Verifies local model files and installs a version directory with a same-filesystem atomic move.
 * Downloading is intentionally a separate WorkManager concern; no network call happens here.
 */
internal class NcnnModelInstaller(
    private val modelRoot: File,
) {
    fun inspectInstalled(spec: NcnnModelSpec): NcnnModelInstalledState {
        val directory = File(File(modelRoot.canonicalFile, spec.id), spec.version)
        return when {
            !directory.exists() -> NcnnModelInstalledState.NOT_INSTALLED
            isVerifiedInstall(directory, spec) -> NcnnModelInstalledState.INSTALLED
            else -> NcnnModelInstalledState.CORRUPT
        }
    }

    @Synchronized
    fun install(
        spec: NcnnModelSpec,
        device: NcnnDeviceProfile,
        sourceFiles: Map<NcnnModelArtifactRole, File>,
    ): NcnnModelInstallResult {
        when (val decision = NcnnModelInstallPolicy.evaluate(spec, device)) {
            is NcnnModelInstallDecision.Rejected ->
                return NcnnModelInstallResult.Rejected(decision.reason)
            is NcnnModelInstallDecision.Allowed -> Unit
        }

        val expectedRoles = spec.artifacts.mapTo(mutableSetOf(), NcnnModelArtifact::role)
        if (sourceFiles.keys != expectedRoles) return NcnnModelInstallResult.MissingArtifacts

        return try {
            if (!modelRoot.exists() && !modelRoot.mkdirs()) {
                return NcnnModelInstallResult.StorageFailure
            }
            val modelDirectory = File(modelRoot.canonicalFile, spec.id)
            if (!modelDirectory.exists() && !modelDirectory.mkdirs()) {
                return NcnnModelInstallResult.StorageFailure
            }

            val destination = File(modelDirectory, spec.version)
            if (destination.exists()) {
                return if (isVerifiedInstall(destination, spec)) {
                    NcnnModelInstallResult.AlreadyInstalled(destination)
                } else {
                    NcnnModelInstallResult.ExistingVersionCorrupt
                }
            }

            val staging = File(modelDirectory, ".${spec.version}.${UUID.randomUUID()}.staging")
            if (!staging.mkdir()) return NcnnModelInstallResult.StorageFailure

            try {
                for (artifact in spec.artifacts) {
                    val source = sourceFiles[artifact.role]
                        ?: return NcnnModelInstallResult.MissingArtifacts
                    if (!isRegularNonSymlinkFile(source) || !NcnnModelArtifactIntegrity.matches(source, artifact)) {
                        return NcnnModelInstallResult.IntegrityFailure(artifact.role)
                    }

                    val installedFile = File(staging, artifact.fileName)
                    Files.copy(source.toPath(), installedFile.toPath())
                    if (!NcnnModelArtifactIntegrity.matches(installedFile, artifact)) {
                        return NcnnModelInstallResult.IntegrityFailure(artifact.role)
                    }
                }

                writeManifest(File(staging, MANIFEST_FILE), spec)
                try {
                    Files.move(staging.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE)
                } catch (_: AtomicMoveNotSupportedException) {
                    return NcnnModelInstallResult.AtomicMoveUnsupported
                } catch (_: java.nio.file.FileAlreadyExistsException) {
                    return if (isVerifiedInstall(destination, spec)) {
                        NcnnModelInstallResult.AlreadyInstalled(destination)
                    } else {
                        NcnnModelInstallResult.ExistingVersionCorrupt
                    }
                }

                NcnnModelInstallResult.Installed(destination)
            } finally {
                if (staging.exists()) staging.deleteRecursively()
            }
        } catch (_: IOException) {
            NcnnModelInstallResult.StorageFailure
        } catch (_: SecurityException) {
            NcnnModelInstallResult.StorageFailure
        }
    }

    private fun isVerifiedInstall(directory: File, spec: NcnnModelSpec): Boolean {
        if (!directory.isDirectory) return false
        val manifest = File(directory, MANIFEST_FILE)
        if (!manifest.isFile) return false
        val properties = Properties()
        runCatching { FileInputStream(manifest).use { properties.load(it) } }.getOrElse { return false }

        if (properties.getProperty("modelId") != spec.id ||
            properties.getProperty("version") != spec.version ||
            properties.getProperty("sourceRepositoryUrl") != spec.sourceRepositoryUrl ||
            properties.getProperty("redistributionApproved") != "true" ||
            properties.getProperty("sourceRevision") != spec.sourceRevision ||
            properties.getProperty("sourceCodeLicenseSpdx") != spec.sourceCodeLicenseSpdx ||
            properties.getProperty("weightsLicenseSpdx") != spec.weightsLicenseSpdx
        ) return false

        return spec.artifacts.all { artifact ->
            properties.getProperty("artifact.${artifact.role.name}.sha256") == artifact.sha256.lowercase(Locale.ROOT) &&
                NcnnModelArtifactIntegrity.matches(File(directory, artifact.fileName), artifact)
        }
    }

    private fun writeManifest(file: File, spec: NcnnModelSpec) {
        val properties = Properties().apply {
            setProperty("modelId", spec.id)
            setProperty("version", spec.version)
            setProperty("sourceRepositoryUrl", spec.sourceRepositoryUrl)
            setProperty("sourceRevision", spec.sourceRevision)
            setProperty("redistributionApproved", spec.redistributionApproved.toString())
            setProperty("sourceCodeLicenseSpdx", spec.sourceCodeLicenseSpdx.orEmpty())
            setProperty("weightsLicenseSpdx", spec.weightsLicenseSpdx.orEmpty())
            spec.artifacts.forEach { artifact ->
                setProperty(
                    "artifact.${artifact.role.name}.sha256",
                    artifact.sha256.lowercase(Locale.ROOT),
                )
            }
        }
        FileOutputStream(file).use { properties.store(it, "Aura NCNN model installation metadata") }
    }

    private fun isRegularNonSymlinkFile(file: File): Boolean =
        Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)

    private companion object {
        const val MANIFEST_FILE = "aura-model.properties"
    }
}

internal object NcnnModelArtifactIntegrity {
    fun matches(file: File, artifact: NcnnModelArtifact): Boolean {
        if (!Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)) return false
        if (file.length() != artifact.expectedBytes) return false
        if (!artifact.sha256.matches(Regex("[0-9a-fA-F]{64}"))) return false

        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val actual = digest.digest().joinToString("") { byte -> "%02x".format(Locale.ROOT, byte) }
        return actual.equals(artifact.sha256, ignoreCase = true)
    }
}
