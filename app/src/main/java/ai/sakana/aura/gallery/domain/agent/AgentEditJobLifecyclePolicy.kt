package ai.sakana.aura.gallery.domain.agent

object AgentEditJobStage {
    const val REQUEST = "REQUEST"
    const val PLAN = "PLAN"
    const val PREVIEW = "PREVIEW"
    const val REVIEW = "REVIEW"
    const val COMMIT = "COMMIT"
    const val COMPLETE = "COMPLETE"
    const val CANCELLED = "CANCELLED"
    const val FAILED = "FAILED"
}

internal object AgentEditJobLifecyclePolicy {
    private val transitions = mapOf(
        AgentEditJobStage.REQUEST to setOf(AgentEditJobStage.PLAN, AgentEditJobStage.CANCELLED, AgentEditJobStage.FAILED),
        AgentEditJobStage.PLAN to setOf(AgentEditJobStage.PREVIEW, AgentEditJobStage.CANCELLED, AgentEditJobStage.FAILED),
        AgentEditJobStage.PREVIEW to setOf(AgentEditJobStage.REVIEW, AgentEditJobStage.CANCELLED, AgentEditJobStage.FAILED),
        AgentEditJobStage.REVIEW to setOf(AgentEditJobStage.COMMIT, AgentEditJobStage.CANCELLED, AgentEditJobStage.FAILED),
        AgentEditJobStage.COMMIT to setOf(AgentEditJobStage.COMPLETE, AgentEditJobStage.FAILED),
        AgentEditJobStage.COMPLETE to emptySet(),
        AgentEditJobStage.CANCELLED to emptySet(),
        AgentEditJobStage.FAILED to emptySet(),
    )
    fun canTransition(from: String, to: String): Boolean = to in transitions[from].orEmpty()
    fun requiresCloudApproval(providerId: String?, requestedByCaller: Boolean): Boolean {
        if (requestedByCaller) return true
        val provider = providerId?.trim()?.lowercase().orEmpty()
        return provider.isNotEmpty() && provider !in setOf("local", "localdream", "on_device", "device")
    }
    fun canCommit(stage: String, requiresCloudApproval: Boolean, cloudApprovedAtEpochMillis: Long?, hasPlan: Boolean = true, hasPreview: Boolean = true): Boolean =
        stage == AgentEditJobStage.REVIEW && hasPlan && hasPreview && (!requiresCloudApproval || cloudApprovedAtEpochMillis != null)
}
