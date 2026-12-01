package ai.sakana.aura.gallery.presentation

/** Scroll state for an agent thread. Unseen items are counted only while the reader is away. */
internal data class AgentThreadScrollState(
    val isPinned: Boolean = true,
    val unseenCount: Int = 0,
)

internal object AgentThreadScrollPolicy {
    const val PIN_THRESHOLD = 2

    fun onScroll(
        lastVisibleIndex: Int,
        totalItems: Int,
        current: AgentThreadScrollState,
    ): AgentThreadScrollState {
        if (totalItems <= 0) return AgentThreadScrollState()
        val isPinned = lastVisibleIndex >= totalItems - 1 - PIN_THRESHOLD
        return if (isPinned) {
            AgentThreadScrollState()
        } else {
            current.copy(isPinned = false)
        }
    }

    fun onAppend(previous: AgentThreadScrollState): AgentThreadScrollState =
        if (previous.isPinned) previous.copy(unseenCount = 0)
        else previous.copy(unseenCount = previous.unseenCount + 1)

    fun onJumpToLatest(): AgentThreadScrollState = AgentThreadScrollState()
}
