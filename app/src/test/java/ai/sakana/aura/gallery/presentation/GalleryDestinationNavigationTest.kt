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
            Destination.PEOPLE,
            Destination.AI_SETS,
            Destination.GENERATION,
            Destination.IMAGE_STUDIO,
            Destination.OPTIMIZE,
            Destination.SETTINGS,
        ).forEach { destination ->
            assertEquals(destination.name, Destination.EXPLORE, GalleryDestinationNavigation.backTarget(destination))
        }
    }    @Test fun agentReturnsToTheDestinationThatOpenedIt() {
        assertEquals(Destination.PHOTOS, GalleryDestinationNavigation.backTarget(Destination.AGENT, Destination.PHOTOS))
        assertEquals(Destination.ALBUMS, GalleryDestinationNavigation.backTarget(Destination.AGENT, Destination.ALBUMS))
        assertEquals(Destination.EXPLORE, GalleryDestinationNavigation.backTarget(Destination.AGENT, Destination.EXPLORE))
    }

    @Test fun agentNeverReturnsToItself() {
        assertEquals(Destination.PHOTOS, GalleryDestinationNavigation.backTarget(Destination.AGENT, Destination.AGENT))
    }

    @Test fun settingsReturnsToTheDestinationThatOpenedIt() {
        assertEquals(
            Destination.PHOTOS,
            GalleryDestinationNavigation.backTarget(
                Destination.SETTINGS,
                settingsReturnDestination = Destination.PHOTOS,
            ),
        )
        assertEquals(
            Destination.ALBUMS,
            GalleryDestinationNavigation.backTarget(
                Destination.SETTINGS,
                settingsReturnDestination = Destination.ALBUMS,
            ),
        )
        assertEquals(
            Destination.AGENT,
            GalleryDestinationNavigation.backTarget(
                Destination.SETTINGS,
                settingsReturnDestination = Destination.AGENT,
            ),
        )
    }

    @Test fun settingsNeverReturnsToItself() {
        assertEquals(
            Destination.EXPLORE,
            GalleryDestinationNavigation.backTarget(
                Destination.SETTINGS,
                settingsReturnDestination = Destination.SETTINGS,
            ),
        )
    }
}
