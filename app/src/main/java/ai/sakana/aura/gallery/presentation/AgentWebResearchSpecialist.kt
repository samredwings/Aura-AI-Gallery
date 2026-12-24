package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.domain.agent.AgentToolRequest
import ai.sakana.aura.gallery.domain.agent.WebSearchPolicy

/** Deterministic Kotlin specialist; it can execute only its validated allowlisted request. */
internal class AgentWebResearchSpecialist {
    fun execute(request: AgentToolRequest, context: AgentActionDispatchContext): String {
        val callbacks = context.callbacks
        return when (request) {
        is AgentToolRequest.SearchWeb -> {
        val query = request.query
        val policyError = WebSearchPolicy.validationError(query, context.webSearchPrivateValues)
        if (policyError != null) error(policyError)
        if (context.pendingWebSearchQuery != null) error("A web search is already waiting for your confirmation.")
        callbacks.queueWebSearch(query.trim())
        "Waiting for your confirmation. No browser was opened and no search query was sent."
        }
            else -> error("The Web Research specialist received an unsupported request.")
        }
    }
}
