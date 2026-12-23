package ai.sakana.aura.gallery.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCompatibilityTest {
    private val live = setOf("media_items", "agent_edit_jobs", "custom_albums", "custom_album_memberships", "operation_jobs")

    private fun expected(version: Int, identity: String) =
        BackupCompatibility.expectedTables(version, identity, 21, "live", live)

    @Test
    fun olderVersionsExpectOnlyTheirOwnTables() {
        assertEquals(setOf("media_items"), expected(18, "2f5ae5ee6c9f92fafcb9942f4a60f390"))
        assertEquals(setOf("media_items", "agent_edit_jobs"), expected(19, "a8d5c52325c5720c8a96efbb307bed7c"))
        assertEquals(live - "operation_jobs", expected(20, "46abbbc80523ce83687ff72a9c822bca"))
        assertEquals(live - "operation_jobs", expected(21, "live"))
    }

    @Test
    fun rejectsUnknownVersionsAndIdentities() {
        assertThrows(IllegalArgumentException::class.java) { expected(17, "live") }
        assertThrows(IllegalArgumentException::class.java) { expected(22, "live") }
        assertThrows(IllegalArgumentException::class.java) { expected(20, "wrong") }
    }

    @Test
    fun columnsMatchByNameOnly() {
        assertTrue(BackupCompatibility.columnsMatch(listOf("b", "a"), listOf("a", "b")))
        assertFalse(BackupCompatibility.columnsMatch(listOf("a", "a"), listOf("a", "b")))
        assertFalse(BackupCompatibility.columnsMatch(listOf("a"), listOf("a", "b")))
    }
}
