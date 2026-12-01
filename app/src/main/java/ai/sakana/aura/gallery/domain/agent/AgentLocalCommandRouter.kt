package ai.sakana.aura.gallery.domain.agent

import java.util.Locale

/**
 * Handles a tiny allowlisted set of explicit navigation commands deterministically.
 *
 * A small on-device model can otherwise answer "Settings are open" without emitting the
 * required action JSON. These exact imperative forms must never be treated as completed
 * unless the app actually executes the corresponding action.
 */
internal object AgentLocalCommandRouter {
    private val settingsCommand = Regex(
        "^(?:please\\s+)?(?:open|show|go to|navigate to|take me to)(?: the)? settings(?: screen)?(?: now| please)?$",
    )

    fun resolve(userPrompt: String): AgentAction? {
        val normalized = userPrompt.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (normalized == "settings" || settingsCommand.matches(normalized)) {
            return AgentAction(tool = "open_settings", arguments = emptyMap())
        }
        return null
    }
}
