package ai.sakana.aura.gallery.presentation

/**
 * Centralized Back policy for top-level Gallery destinations.
 *
 * Main tabs return to Photos, feature surfaces return to Explore, and contextual
 * destinations can supply the screen that launched them (Agent and Settings).
 */
internal object GalleryDestinationNavigation {
    fun backTarget(
        destination: Destination,
        agentReturnDestination: Destination = Destination.PHOTOS,
        settingsReturnDestination: Destination = Destination.EXPLORE,
    ): Destination? = when (destination) {
        Destination.PHOTOS -> null
        Destination.ALBUMS, Destination.EXPLORE -> Destination.PHOTOS
        Destination.AGENT -> agentReturnDestination.takeUnless { it == Destination.AGENT }
            ?: Destination.PHOTOS
        Destination.SETTINGS -> settingsReturnDestination.takeUnless { it == Destination.SETTINGS }
            ?: Destination.EXPLORE
        Destination.PEOPLE,
        Destination.AI_SETS,
        Destination.GENERATION,
        Destination.IMAGE_STUDIO,
        Destination.OPTIMIZE -> Destination.EXPLORE
    }
}
