package ai.sakana.aura.gallery.data.vision.ncnn

import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NcnnModelInstallerTest {
    @Rule
    @JvmField
    val temporaryFolder = TemporaryFolder()

    private val eligibleDevice = NcnnDeviceProfile(
        totalRamMb = 8_192,
        appHeapMb = 384,
        supportedAbis = setOf("arm64-v8a"),
        runtimeLoaded = true,
        vulkanBackendReady = false,
    )

    @Test
    fun builtInCatalogRemainsEmptyUntilModelWeightsAreApproved() {
        assertTrue(NcnnModelCatalog.all.isEmpty())
        assertNull(NcnnModelCatalog.find("unreviewed-model"))
        assertTrue(NcnnModelCatalog.installableModels(eligibleDevice).isEmpty())
    }

    @Test
    fun unapprovedWeightRedistributionIsRejectedEvenWhenSourceCodeIsLicensed() {
        val fixture = fixture(redistributionApproved = false)
        val installer = NcnnModelInstaller(temporaryFolder.newFolder("models"))

        val result = installer.install(fixture.spec, eligibleDevice, fixture.files)

        assertEquals(
            NcnnModelInstallResult.Rejected(NcnnModelInstallRejection.REDISTRIBUTION_NOT_APPROVED),
            result,
        )
    }

    @Test
    fun missingWeightLicenseIsRejected() {
        val fixture = fixture(weightsLicense = null)
        val decision = NcnnModelInstallPolicy.evaluate(fixture.spec, eligibleDevice)

        assertEquals(
            NcnnModelInstallDecision.Rejected(NcnnModelInstallRejection.WEIGHTS_LICENSE_MISSING),
            decision,
        )
    }

    @Test
    fun deviceEligibilityUsesExistingFailClosedExecutionPolicy() {
        val fixture = fixture()
        val unsupported = eligibleDevice.copy(supportedAbis = setOf("armeabi-v7a"))

        val decision = NcnnModelInstallPolicy.evaluate(fixture.spec, unsupported)

        assertEquals(
            NcnnModelInstallDecision.Rejected(
                NcnnModelInstallRejection.DEVICE_INELIGIBLE,
                NcnnEligibilityFailure.UNSUPPORTED_ABI,
            ),
            decision,
        )
    }

    @Test
    fun installsOnlyVerifiedFilesAndReturnsAlreadyInstalledForSameVersion() {
        val fixture = fixture()
        val installer = NcnnModelInstaller(temporaryFolder.newFolder("models"))

        val first = installer.install(fixture.spec, eligibleDevice, fixture.files)
        assertTrue(first is NcnnModelInstallResult.Installed)
        val installedDirectory = (first as NcnnModelInstallResult.Installed).directory
        assertTrue(File(installedDirectory, "portrait.param").isFile)
        assertTrue(File(installedDirectory, "portrait.bin").isFile)
        assertTrue(File(installedDirectory, "aura-model.properties").isFile)

        val second = installer.install(fixture.spec, eligibleDevice, fixture.files)
        assertEquals(NcnnModelInstallResult.AlreadyInstalled(installedDirectory), second)
    }

    @Test
    fun corruptedFileIsRejectedAndNoVersionDirectoryIsPublished() {
        val fixture = fixture()
        fixture.files.getValue(NcnnModelArtifactRole.BIN).writeText("tampered weights")
        val root = temporaryFolder.newFolder("models")
        val installer = NcnnModelInstaller(root)

        val result = installer.install(fixture.spec, eligibleDevice, fixture.files)

        assertEquals(NcnnModelInstallResult.IntegrityFailure(NcnnModelArtifactRole.BIN), result)
        assertFalse(File(File(root, fixture.spec.id), fixture.spec.version).exists())
    }

    @Test
    fun missingArtifactIsRejectedWithoutCreatingInstallDirectory() {
        val fixture = fixture()
        val root = temporaryFolder.newFolder("models")
        val installer = NcnnModelInstaller(root)

        val result = installer.install(
            fixture.spec,
            eligibleDevice,
            mapOf(NcnnModelArtifactRole.PARAM to fixture.files.getValue(NcnnModelArtifactRole.PARAM)),
        )

        assertEquals(NcnnModelInstallResult.MissingArtifacts, result)
        assertFalse(File(root, fixture.spec.id).exists())
    }

    @Test
    fun repositoryUrlRejectsEmbeddedCredentials() {
        val fixture = fixture()
        val result = runCatching {
            fixture.spec.copy(sourceRepositoryUrl = "https://user:secret@example.invalid/aura/model")
        }
        assertTrue(result.isFailure)
    }

    @Test
    fun modifiedInstallationManifestIsNotTrustedOnRepeatInstall() {
        val fixture = fixture()
        val installer = NcnnModelInstaller(temporaryFolder.newFolder("manifest-models"))
        val first = installer.install(fixture.spec, eligibleDevice, fixture.files)
            as NcnnModelInstallResult.Installed
        val manifest = File(first.directory, "aura-model.properties")
        manifest.appendText("\nsourceRepositoryUrl=https://attacker.invalid/replaced\n")

        val result = installer.install(fixture.spec, eligibleDevice, fixture.files)

        assertEquals(NcnnModelInstallResult.ExistingVersionCorrupt, result)
    }

    @Test
    fun artifactMetadataRejectsUnsafeNamesAndNonHttpsUrls() {
        val result = runCatching {
            NcnnModelArtifact(
                role = NcnnModelArtifactRole.PARAM,
                fileName = "../portrait.param",
                downloadUrl = "http://example.invalid/portrait.param",
                sha256 = "a".repeat(64),
                expectedBytes = 5,
            )
        }

        assertTrue(result.isFailure)
    }

    private data class Fixture(
        val spec: NcnnModelSpec,
        val files: Map<NcnnModelArtifactRole, File>,
    )

    private fun fixture(
        redistributionApproved: Boolean = true,
        sourceLicense: String? = "Apache-2.0",
        weightsLicense: String? = "Apache-2.0",
    ): Fixture {
        val directory = temporaryFolder.newFolder("fixture-${System.nanoTime()}")
        val param = File(directory, "source.param").apply { writeText("param") }
        val bin = File(directory, "source.bin").apply { writeText("weights") }
        val paramArtifact = artifact(NcnnModelArtifactRole.PARAM, "portrait.param", param)
        val binArtifact = artifact(NcnnModelArtifactRole.BIN, "portrait.bin", bin)
        val spec = NcnnModelSpec(
            id = "portrait-segmentation",
            version = "1.0.0",
            displayName = "Portrait Segmentation",
            sourceRepositoryUrl = "https://example.invalid/aura/portrait-model",
            sourceRevision = "a".repeat(40),
            sourceCodeLicenseSpdx = sourceLicense,
            weightsLicenseSpdx = weightsLicense,
            redistributionApproved = redistributionApproved,
            requirements = NcnnModelRequirements(
                modelId = "portrait-segmentation",
                minimumRamMb = 2_048,
                minimumAppHeapMb = 128,
            ),
            inputContract = "RGB uint8, 256x256, normalized to [0,1].",
            outputContract = "Single-channel alpha mask, 256x256, float32.",
            artifacts = listOf(paramArtifact, binArtifact),
        )
        return Fixture(
            spec = spec,
            files = mapOf(
                NcnnModelArtifactRole.PARAM to param,
                NcnnModelArtifactRole.BIN to bin,
            ),
        )
    }

    private fun artifact(role: NcnnModelArtifactRole, name: String, file: File): NcnnModelArtifact =
        NcnnModelArtifact(
            role = role,
            fileName = name,
            downloadUrl = "https://example.invalid/model/${name}",
            sha256 = sha256(file),
            expectedBytes = file.length(),
        )

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(4 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { byte -> "%02x".format(byte) }
    }
}
