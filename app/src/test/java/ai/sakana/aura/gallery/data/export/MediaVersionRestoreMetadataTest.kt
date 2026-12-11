package ai.sakana.aura.gallery.data.export

import ai.sakana.aura.gallery.data.local.MediaVersionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MediaVersionRestoreMetadataTest {
    private val priorVersion = MediaVersionEntity(
        id = 7L,
        sourceContentUri = "content://media/original/1",
        versionContentUri = "content://media/derivative/2",
        operation = "AI_ERASE",
        prompt = "remove the sign",
        modelId = "lama-v1",
        createdAtEpochMillis = 1_700_000_000_000L,
    )

    @Test
    fun restoreMetadataRecordsASeparateDerivativeAndItsSourceVersion() {
        val restored = MediaVersionRestoreMetadata.create(
            sourceContentUri = priorVersion.sourceContentUri,
            restoredContentUri = "content://media/derivative/3",
            restoredFrom = priorVersion,
            createdAtEpochMillis = 1_700_000_100_000L,
        )

        assertEquals(priorVersion.sourceContentUri, restored.sourceContentUri)
        assertEquals("content://media/derivative/3", restored.versionContentUri)
        assertEquals("RESTORE_VERSION", restored.operation)
        assertEquals("aura-version-restore-v1", restored.modelId)
        assertEquals("7", restored.prompt)
        assertEquals(1_700_000_100_000L, restored.createdAtEpochMillis)
    }

    @Test
    fun restoreMetadataCanBranchFromTheCurrentLatestVersionToRestoreAnAncestor() {
        val currentLatest = "content://media/derivative/latest"
        val restored = MediaVersionRestoreMetadata.create(
            sourceContentUri = currentLatest,
            restoredContentUri = "content://media/derivative/restored",
            restoredFrom = priorVersion,
            createdAtEpochMillis = 1_700_000_200_000L,
            allowAncestorVersion = true,
        )

        assertEquals(currentLatest, restored.sourceContentUri)
        assertEquals("content://media/derivative/restored", restored.versionContentUri)
        assertEquals("7", restored.prompt)
    }

    @Test
    fun restoreMetadataRejectsAUriThatWouldOverwriteTheOriginal() {
        assertThrows(IllegalArgumentException::class.java) {
            MediaVersionRestoreMetadata.create(
                sourceContentUri = priorVersion.sourceContentUri,
                restoredContentUri = priorVersion.sourceContentUri,
                restoredFrom = priorVersion,
                createdAtEpochMillis = 10L,
            )
        }
    }

    @Test
    fun restoreMetadataRejectsTheExistingVersionUri() {
        assertThrows(IllegalArgumentException::class.java) {
            MediaVersionRestoreMetadata.create(
                sourceContentUri = priorVersion.sourceContentUri,
                restoredContentUri = priorVersion.versionContentUri,
                restoredFrom = priorVersion,
                createdAtEpochMillis = 10L,
            )
        }
    }

    @Test
    fun restoreMetadataRejectsVersionsBelongingToAnotherOriginal() {
        assertThrows(IllegalArgumentException::class.java) {
            MediaVersionRestoreMetadata.create(
                sourceContentUri = "content://media/original/other",
                restoredContentUri = "content://media/derivative/3",
                restoredFrom = priorVersion,
                createdAtEpochMillis = 10L,
            )
        }
    }

    @Test
    fun restoreMetadataRejectsNegativeTimestamps() {
        assertThrows(IllegalArgumentException::class.java) {
            MediaVersionRestoreMetadata.create(
                sourceContentUri = priorVersion.sourceContentUri,
                restoredContentUri = "content://media/derivative/3",
                restoredFrom = priorVersion,
                createdAtEpochMillis = -1L,
            )
        }
    }
}
