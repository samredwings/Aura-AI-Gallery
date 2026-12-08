package ai.sakana.aura.gallery.domain.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ContinuationShotAccessPolicyTest {
    @Test
    fun filtersEverySequenceToCurrentlyPermittedUrisAndDropsSmallGroups() {
        val input = listOf(
            ShotSequence(listOf("content://allowed/1", "content://revoked/2", "content://allowed/3"), 10L, 30L),
            ShotSequence(listOf("content://allowed/4", "content://revoked/5"), 40L, 50L),
        )

        val filtered = ContinuationShotAccessPolicy.filter(input, setOf("content://allowed/1", "content://allowed/3", "content://allowed/4"))

        assertEquals(listOf(ShotSequence(listOf("content://allowed/1", "content://allowed/3"), 10L, 30L)), filtered)
    }

    @Test
    fun saveMembershipRejectsAnyUriOutsideCurrentPermissionSnapshot() {
        assertThrows(IllegalArgumentException::class.java) {
            ContinuationShotAccessPolicy.requirePermitted(
                listOf("content://allowed/1", "content://revoked/2"),
                setOf("content://allowed/1", "content://allowed/3"),
            )
        }
    }

    @Test
    fun saveMembershipDeduplicatesAndRequiresAtLeastTwoPermittedUris() {
        assertEquals(
            listOf("content://allowed/1", "content://allowed/2"),
            ContinuationShotAccessPolicy.requirePermitted(
                listOf("content://allowed/1", "content://allowed/2", "content://allowed/1"),
                setOf("content://allowed/1", "content://allowed/2"),
            ),
        )
    }
}
