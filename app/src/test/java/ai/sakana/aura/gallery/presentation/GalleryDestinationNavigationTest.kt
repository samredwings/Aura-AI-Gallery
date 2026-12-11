package ai.sakana.aura.gallery.presentation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GalleryDestinationNavigationTest {
    @Test fun `photos is the root and has no in-app back target`() {
        assertNull(GalleryDestinationNavigation.backTarget(Destination.PHOTOS))
    }

    @Test fun `main tabs return to photos`() {
        assertEquals(Destination.PHOTOS, GalleryDestinationNavigation.backTarget(Destination.ALBUMS))
        assertEquals(Destination.PHOTOS, GalleryDestinationNavigation.backTarget(Destination.EXPLORE))
    }

    @Test fun `feature pages return to explore`() {
        listOf(
            Destination.AGENT,
            Destination.PEOPLE,
            Destination.AI_SETS,
            Destination.GENERATION,
            Destination.IMAGE_STUDIO,
            Destination.OPTIMIZE,
            Destination.SETTINGS,
        ).forEach { destination ->
            assertEquals(destination.name, Destination.EXPLORE, GalleryDestinationNavigation.backTarget(destination))
        }
    }
}
