package ai.sakana.aura.gallery.presentation

/**
 * Pure layout decisions for the gallery's primary navigation.
 *
 * Widths are expressed in dp so the policy can be unit-tested without Compose UI.
 */
internal enum class GalleryNavigationLayout {
    BOTTOM_BAR,
    NAVIGATION_RAIL,
    EXPANDED_NAVIGATION_RAIL,
}

internal object GalleryNavigationLayoutPolicy {
    const val COMPACT_MAX_WIDTH_DP = 600f
    const val MEDIUM_MAX_WIDTH_DP = 840f

    fun forWidth(widthDp: Float): GalleryNavigationLayout {
        if (!widthDp.isFinite() || widthDp < 0f) {
            return GalleryNavigationLayout.BOTTOM_BAR
        }

        return when {
            widthDp < COMPACT_MAX_WIDTH_DP -> GalleryNavigationLayout.BOTTOM_BAR
            widthDp < MEDIUM_MAX_WIDTH_DP -> GalleryNavigationLayout.NAVIGATION_RAIL
            else -> GalleryNavigationLayout.EXPANDED_NAVIGATION_RAIL
        }
    }

    fun isExploreGroup(destination: Destination): Boolean = destination in EXPLORE_DESTINATIONS

    private val EXPLORE_DESTINATIONS = setOf(
        Destination.EXPLORE,
        Destination.AGENT,
        Destination.PEOPLE,
        Destination.AI_SETS,
        Destination.GENERATION,
        Destination.IMAGE_STUDIO,
        Destination.OPTIMIZE,
        Destination.SETTINGS,
    )
}
