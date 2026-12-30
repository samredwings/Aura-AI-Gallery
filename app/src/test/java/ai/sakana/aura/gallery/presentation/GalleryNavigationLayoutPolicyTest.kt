package ai.sakana.aura.gallery.presentation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryNavigationLayoutPolicyTest {
    @Test
    fun widthsBelowCompactBreakpointUseBottomBar() {
        assertEquals(
            GalleryNavigationLayout.BOTTOM_BAR,
            GalleryNavigationLayoutPolicy.forWidth(599.9f),
        )
    }

    @Test
    fun compactBreakpointStartsNavigationRail() {
        assertEquals(
            GalleryNavigationLayout.NAVIGATION_RAIL,
            GalleryNavigationLayoutPolicy.forWidth(600f),
        )
    }

    @Test
    fun widthsBelowExpandedBreakpointUseNavigationRail() {
        assertEquals(
            GalleryNavigationLayout.NAVIGATION_RAIL,
            GalleryNavigationLayoutPolicy.forWidth(839.9f),
        )
    }

    @Test
    fun expandedBreakpointStartsExpandedNavigationRail() {
        assertEquals(
            GalleryNavigationLayout.EXPANDED_NAVIGATION_RAIL,
            GalleryNavigationLayoutPolicy.forWidth(840f),
        )
    }

    @Test
    fun invalidWidthsFailSafeToBottomBar() {
        assertEquals(
            GalleryNavigationLayout.BOTTOM_BAR,
            GalleryNavigationLayoutPolicy.forWidth(-1f),
        )
        assertEquals(
            GalleryNavigationLayout.BOTTOM_BAR,
            GalleryNavigationLayoutPolicy.forWidth(Float.NaN),
        )
        assertEquals(
            GalleryNavigationLayout.BOTTOM_BAR,
            GalleryNavigationLayoutPolicy.forWidth(Float.POSITIVE_INFINITY),
        )
    }

    @Test
    fun exploreAndNestedDestinationsKeepExploreSelected() {
        listOf(
            Destination.EXPLORE,
            Destination.AGENT,
            Destination.PEOPLE,
            Destination.AI_SETS,
            Destination.GENERATION,
            Destination.IMAGE_STUDIO,
            Destination.OPTIMIZE,
            Destination.SETTINGS,
        ).forEach { destination ->
            assertTrue(
                "${destination.name} should highlight Explore",
                GalleryNavigationLayoutPolicy.isExploreGroup(destination),
            )
        }
    }

    @Test
    fun photosAndAlbumsDoNotHighlightExplore() {
        assertFalse(GalleryNavigationLayoutPolicy.isExploreGroup(Destination.PHOTOS))
        assertFalse(GalleryNavigationLayoutPolicy.isExploreGroup(Destination.ALBUMS))
    }
}
