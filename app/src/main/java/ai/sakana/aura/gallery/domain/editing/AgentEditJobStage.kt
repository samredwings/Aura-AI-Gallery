package ai.sakana.aura.gallery.domain.editing

enum class AgentEditJobStage {
    REQUESTED, PLANNED, APPROVED, EDITOR_OPEN, PROCESSING, PREVIEW_READY,
    COMMITTED, DISCARDED, CANCELLED, FAILED, INTERRUPTED,
}

/** Explicit allowlist for durable edit-job state transitions. */
object AgentEditJobLifecyclePolicy {
    private val transitions = mapOf(
        AgentEditJobStage.REQUESTED to setOf(AgentEditJobStage.PLANNED, AgentEditJobStage.CANCELLED, AgentEditJobStage.FAILED),
        AgentEditJobStage.PLANNED to setOf(AgentEditJobStage.APPROVED, AgentEditJobStage.DISCARDED, AgentEditJobStage.CANCELLED, AgentEditJobStage.FAILED),
        AgentEditJobStage.APPROVED to setOf(AgentEditJobStage.EDITOR_OPEN, AgentEditJobStage.CANCELLED, AgentEditJobStage.FAILED),
        AgentEditJobStage.EDITOR_OPEN to setOf(AgentEditJobStage.PROCESSING, AgentEditJobStage.PREVIEW_READY, AgentEditJobStage.COMMITTED, AgentEditJobStage.DISCARDED, AgentEditJobStage.CANCELLED, AgentEditJobStage.FAILED),
        AgentEditJobStage.PROCESSING to setOf(AgentEditJobStage.PREVIEW_READY, AgentEditJobStage.COMMITTED, AgentEditJobStage.CANCELLED, AgentEditJobStage.FAILED, AgentEditJobStage.INTERRUPTED),
        AgentEditJobStage.PREVIEW_READY to setOf(AgentEditJobStage.PROCESSING, AgentEditJobStage.COMMITTED, AgentEditJobStage.DISCARDED, AgentEditJobStage.CANCELLED, AgentEditJobStage.FAILED, AgentEditJobStage.INTERRUPTED),
        AgentEditJobStage.FAILED to setOf(AgentEditJobStage.PROCESSING, AgentEditJobStage.DISCARDED, AgentEditJobStage.CANCELLED),
        AgentEditJobStage.INTERRUPTED to setOf(AgentEditJobStage.PROCESSING, AgentEditJobStage.DISCARDED, AgentEditJobStage.CANCELLED),
    )

    fun canTransition(from: AgentEditJobStage, to: AgentEditJobStage): Boolean = to in transitions[from].orEmpty()
}
