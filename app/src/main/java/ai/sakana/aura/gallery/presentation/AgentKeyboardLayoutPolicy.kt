package ai.sakana.aura.gallery.presentation

/** Keeps conversation space usable on compact screens while the software keyboard is open. */
internal object AgentKeyboardLayoutPolicy {
    fun shouldShowSuggestedActions(messageCount: Int, imeVisible: Boolean): Boolean =
        messageCount <= 1 && !imeVisible

    fun shouldShowModelStatusCards(imeVisible: Boolean): Boolean = !imeVisible
}
