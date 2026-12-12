package ai.sakana.aura.gallery.data.deduplication

import android.os.Build
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicateDeletePlatformPolicyTest {
    @Test
    fun androidElevenAndNewerUsesSingleBulkSystemConfirmation() {
        assertFalse(DuplicateDeletePlatformPolicy.usesBulkSystemApproval(Build.VERSION_CODES.Q))
        assertTrue(DuplicateDeletePlatformPolicy.usesBulkSystemApproval(Build.VERSION_CODES.R))
        assertTrue(DuplicateDeletePlatformPolicy.usesBulkSystemApproval(36))
    }

    @Test
    fun preAndroidTenRequiresLegacyWritePermission() {
        assertTrue(DuplicateDeletePlatformPolicy.requiresLegacyWritePermission(Build.VERSION_CODES.O))
        assertTrue(DuplicateDeletePlatformPolicy.requiresLegacyWritePermission(Build.VERSION_CODES.P))
        assertFalse(DuplicateDeletePlatformPolicy.requiresLegacyWritePermission(Build.VERSION_CODES.Q))
    }
}
