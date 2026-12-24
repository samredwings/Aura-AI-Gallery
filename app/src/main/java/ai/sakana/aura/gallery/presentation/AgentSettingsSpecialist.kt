package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.domain.agent.AgentToolRequest

/** Deterministic Kotlin specialist; it can execute only its validated allowlisted request. */
internal class AgentSettingsSpecialist {
    fun execute(request: AgentToolRequest, context: AgentActionDispatchContext): String {
        val callbacks = context.callbacks
        return when (request) {
        AgentToolRequest.OpenSettings -> {
        callbacks.openSettings()
        "Opened Aura Settings."
        }
            else -> error("The Settings specialist received an unsupported request.")
        }
    }
}
