package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.platform.MediaAccessLevel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryResumeRefreshPolicyTest {
    @Test
    fun `synthetic resume delivered when observer is attached to resumed activity does not scan again`() {
        assertFalse(
            GalleryResumeRefreshPolicy.shouldRefreshAfterResume(
                skipInitialResume = true,
                previousAccess = MediaAccessLevel.FULL,
                resumedAccess = MediaAccessLevel.FULL,
            ),
        )
    }

    @Test
    fun `real full access resume refreshes after initial observer synchronization`() {
        assertTrue(
            GalleryResumeRefreshPolicy.shouldRefreshAfterResume(
                skipInitialResume = false,
                previousAccess = MediaAccessLevel.FULL,
                resumedAccess = MediaAccessLevel.FULL,
            ),
        )
    }

    @Test
    fun `real partial access resume refreshes selected media allow list`() {
        assertTrue(
            GalleryResumeRefreshPolicy.shouldRefreshAfterResume(
                skipInitialResume = false,
                previousAccess = MediaAccessLevel.PARTIAL,
                resumedAccess = MediaAccessLevel.PARTIAL,
            ),
        )
    }

    @Test
    fun `permission transition is handled by access effect rather than resume refresh`() {
        assertFalse(
            GalleryResumeRefreshPolicy.shouldRefreshAfterResume(
                skipInitialResume = false,
                previousAccess = MediaAccessLevel.DENIED,
                resumedAccess = MediaAccessLevel.FULL,
            ),
        )
    }

    @Test
    fun `denied access never starts a gallery scan on resume`() {
        assertFalse(
            GalleryResumeRefreshPolicy.shouldRefreshAfterResume(
                skipInitialResume = false,
                previousAccess = MediaAccessLevel.DENIED,
                resumedAccess = MediaAccessLevel.DENIED,
            ),
        )
    }
}
