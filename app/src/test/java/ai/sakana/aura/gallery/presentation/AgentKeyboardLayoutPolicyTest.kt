package ai.sakana.aura.gallery.presentation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentKeyboardLayoutPolicyTest {
    @Test
    fun suggested_actions_are_hidden_while_keyboard_is_open() {
        assertFalse(AgentKeyboardLayoutPolicy.shouldShowSuggestedActions(messageCount = 1, imeVisible = true))
    }

    @Test
    fun suggested_actions_are_only_shown_for_the_initial_conversation() {
        assertTrue(AgentKeyboardLayoutPolicy.shouldShowSuggestedActions(messageCount = 1, imeVisible = false))
        assertFalse(AgentKeyboardLayoutPolicy.shouldShowSuggestedActions(messageCount = 2, imeVisible = false))
    }

    @Test
    fun model_status_cards_collapse_while_keyboard_is_open() {
        assertFalse(AgentKeyboardLayoutPolicy.shouldShowModelStatusCards(imeVisible = true))
        assertTrue(AgentKeyboardLayoutPolicy.shouldShowModelStatusCards(imeVisible = false))
    }
}
