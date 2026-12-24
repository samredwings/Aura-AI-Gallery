package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.domain.agent.AgentToolRequest
import ai.sakana.aura.gallery.domain.model.MediaItem

/** Deterministic Kotlin specialist; it can execute only its validated allowlisted request. */
internal class AgentLibraryIntelligenceSpecialist {
    suspend fun execute(request: AgentToolRequest, context: AgentActionDispatchContext): String {
        val callbacks = context.callbacks
        return when (request) {
        is AgentToolRequest.AnalyzeLibrary -> {
        callbacks.selectAnalysisDestination(request.destination)
        if (context.visibleItems.isEmpty()) error("No accessible media is indexed yet. Add media or grant access before analysis.")
        if (context.recognitionInProgress) "On-device face and scene analysis is already running for the accessible library."
        else {
        callbacks.analyzeLibrary(context.visibleItems)
        "Started on-device face and scene analysis for ${context.visibleItems.size} accessible media items."
        }
        }
        is AgentToolRequest.ScanDuplicates -> {
        if (context.visibleItems.isEmpty()) error("No accessible media is indexed yet. Add media or grant access before scanning.")
        if (context.duplicateScanInProgress) "A duplicate scan is already running."
        else {
        callbacks.openOptimize()
        val mode = request.mode.wireValue
        callbacks.scanDuplicates(mode, context.latestVisibleItems.mapTo(linkedSetOf(), MediaItem::contentUri))
        "Opened Optimize and started a read-only $mode duplicate scan."
        }
        }
            else -> error("The Library Intelligence specialist received an unsupported request.")
        }
    }
}
