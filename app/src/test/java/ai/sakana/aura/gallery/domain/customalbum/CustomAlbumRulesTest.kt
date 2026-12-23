package ai.sakana.aura.gallery.domain.customalbum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CustomAlbumRulesTest {
    @Test
    fun normalizeName_trimsWhitespaceAndPreservesUserText() {
        assertEquals("Summer 2026", CustomAlbumRules.normalizeName("  Summer 2026  "))
    }

    @Test
    fun normalizeName_rejectsBlankAndOverlongNames() {
        assertThrows(IllegalArgumentException::class.java) { CustomAlbumRules.normalizeName("  \n  ") }
        assertThrows(IllegalArgumentException::class.java) {
            CustomAlbumRules.normalizeName("x".repeat(CustomAlbumRules.MAX_NAME_LENGTH + 1))
        }
    }

    @Test
    fun normalizeMembership_trimsAndDeduplicatesContentUris() {
        assertEquals(
            listOf("content://media/external/images/media/1", "content://media/external/video/media/2"),
            CustomAlbumRules.normalizeMembership(
                listOf(
                    " content://media/external/images/media/1 ",
                    "content://media/external/images/media/1",
                    "content://media/external/video/media/2",
                ),
            ),
        )
    }

    @Test
    fun normalizeMembership_rejectsNonContentAndMalformedUris() {
        assertThrows(IllegalArgumentException::class.java) {
            CustomAlbumRules.normalizeMembership(listOf("file:///private/photo.jpg"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            CustomAlbumRules.normalizeMembership(listOf("content://"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            CustomAlbumRules.normalizeMembership(listOf("relative/media/1"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            CustomAlbumRules.normalizeMembership(listOf("content://media/a", "not a uri"))
        }
    }
}
