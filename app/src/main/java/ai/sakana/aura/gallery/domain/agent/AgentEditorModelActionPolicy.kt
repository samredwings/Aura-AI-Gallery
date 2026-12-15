package ai.sakana.aura.gallery.domain.agent

enum class AgentEditorModelAction { DOWNLOAD, LOAD, RETRY, NONE }

/** Mirrors the status-aware action already offered by the full Aura Agent model card. */
object AgentEditorModelActionPolicy {
    fun resolve(
        status: String,
        isReady: Boolean,
        isLoading: Boolean,
        isCustomModel: Boolean,
    ): AgentEditorModelAction {
        if (isReady || isLoading || status == "Unsupported" || status in setOf("Queued", "Downloading")) {
            return AgentEditorModelAction.NONE
        }
        if (isCustomModel || status in setOf("Downloaded", "Load failed", "Memory constrained")) {
            return AgentEditorModelAction.LOAD
        }
        if (status in setOf("Failed", "Cancelled")) return AgentEditorModelAction.RETRY
        return AgentEditorModelAction.DOWNLOAD
    }
}
