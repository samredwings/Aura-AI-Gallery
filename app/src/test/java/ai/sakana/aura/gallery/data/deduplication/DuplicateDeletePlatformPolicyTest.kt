package ai.sakana.aura.gallery.data.deduplication

import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicateDeletePlatformPolicyTest {
    @Test
    fun onlyConfirmedMissingRowsCountAsDeleted() {
        assertTrue(DuplicateDeletePlatformPolicy.wasDeleted(false))
        assertFalse(DuplicateDeletePlatformPolicy.wasDeleted(true))
        assertFalse(DuplicateDeletePlatformPolicy.wasDeleted(null))
    }

    @Test
    fun androidElevenAndNewerUsesSingleBulkSystemConfirmation() {
        assertFalse(DuplicateDeletePlatformPolicy.usesBulkSystemApproval(Build.VERSION_CODES.Q))
        assertTrue(DuplicateDeletePlatformPolicy.usesBulkSystemApproval(Build.VERSION_CODES.R))
        assertTrue(DuplicateDeletePlatformPolicy.usesBulkSystemApproval(36))
    }

    @Test
    fun bulkDeleteRequestsAreSplitAtThePlatformUriLimit() {
        val uris = (0 until 4_501).map { "content://media/external/images/media/$it" }
        val chunks = DuplicateDeletePlatformPolicy.chunkDeleteUriStrings(uris)
        assertEquals(listOf(2_000, 2_000, 501), chunks.map { it.size })
        assertEquals(4_501, chunks.flatten().distinct().size)
        assertTrue(chunks.all { it.size <= DuplicateDeletePlatformPolicy.MAX_DELETE_URIS_PER_REQUEST })
    }

    @Test
    fun preAndroidTenRequiresLegacyWritePermission() {
        assertTrue(DuplicateDeletePlatformPolicy.requiresLegacyWritePermission(Build.VERSION_CODES.O))
        assertTrue(DuplicateDeletePlatformPolicy.requiresLegacyWritePermission(Build.VERSION_CODES.P))
        assertFalse(DuplicateDeletePlatformPolicy.requiresLegacyWritePermission(Build.VERSION_CODES.Q))
    }
}
