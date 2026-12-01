package ai.sakana.aura.gallery.presentation

import org.junit.Assert.assertEquals
import org.junit.Test

class AgentThreadScrollPolicyTest {
    @Test
    fun keepsThreadPinnedWhenLastVisibleItemIsWithinTailThreshold() {
        val state = AgentThreadScrollPolicy.onScroll(
            lastVisibleIndex = 7,
            totalItems = 10,
            current = AgentThreadScrollState(isPinned = false, unseenCount = 3),
        )

        assertEquals(AgentThreadScrollState(isPinned = true, unseenCount = 0), state)
    }

    @Test
    fun preservesUnseenCountWhileReaderRemainsAwayFromTail() {
        val state = AgentThreadScrollPolicy.onScroll(
            lastVisibleIndex = 2,
            totalItems = 10,
            current = AgentThreadScrollState(isPinned = false, unseenCount = 3),
        )

        assertEquals(AgentThreadScrollState(isPinned = false, unseenCount = 3), state)
    }

    @Test
    fun countsAppendedItemsOnlyWhenReaderHasScrolledAway() {
        assertEquals(
            AgentThreadScrollState(isPinned = true, unseenCount = 0),
            AgentThreadScrollPolicy.onAppend(AgentThreadScrollState()),
        )
        assertEquals(
            AgentThreadScrollState(isPinned = false, unseenCount = 4),
            AgentThreadScrollPolicy.onAppend(AgentThreadScrollState(isPinned = false, unseenCount = 3)),
        )
    }

    @Test
    fun jumpToLatestClearsUnseenCountAndRePinsThread() {
        assertEquals(
            AgentThreadScrollState(isPinned = true, unseenCount = 0),
            AgentThreadScrollPolicy.onJumpToLatest(),
        )
    }
}
