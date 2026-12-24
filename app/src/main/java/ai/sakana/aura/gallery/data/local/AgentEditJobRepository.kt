package ai.sakana.aura.gallery.data.local

import ai.sakana.aura.gallery.domain.agent.AgentRemoteUploadApproval
import ai.sakana.aura.gallery.domain.agent.AgentRemoteUploadApprovalPolicy
import ai.sakana.aura.gallery.domain.editing.AgentEditJobLifecyclePolicy
import ai.sakana.aura.gallery.domain.editing.AgentEditJobStage
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import org.json.JSONObject

@Singleton
class AgentEditJobRepository @Inject constructor(private val dao: AgentEditJobDao) {
    fun observeRecent(): Flow<List<AgentEditJobEntity>> = dao.observeRecent()

    suspend fun getById(id: String): AgentEditJobEntity? = dao.getById(id)

    suspend fun recoverInterruptedJobs() {
        dao.getRecoverable().forEach { job -> markInterrupted(job.id) }
    }

    suspend fun createRequested(id: String, requestMessageId: Long?, requestText: String, attachmentUrisJson: String): Boolean {
        if (dao.getById(id) != null) return false
        val now = System.currentTimeMillis()
        dao.insert(
            AgentEditJobEntity(
                id = id, requestMessageId = requestMessageId, requestText = requestText.take(1_000),
                attachmentUrisJson = attachmentUrisJson, stage = AgentEditJobStage.REQUESTED.name,
                planJson = null, previewContentUri = null, committedVersionContentUri = null,
                providerId = null, requiresCloudApproval = false, cloudApprovedAtEpochMillis = null,
                createdAtEpochMillis = now, updatedAtEpochMillis = now, errorMessage = null,
            ),
        )
        return true
    }

    suspend fun markPlanned(id: String, planJson: String, providerId: String? = null, requiresCloudApproval: Boolean = false): Boolean =
        transition(id, AgentEditJobStage.PLANNED) {
            it.copy(planJson = planJson.take(8_000), providerId = providerId?.take(128),
                requiresCloudApproval = requiresCloudApproval, cloudApprovedAtEpochMillis = null, errorMessage = null)
        }

    /** Approval is idempotent so a retry after partial batch preparation does not strand the proposal. */
    suspend fun approve(id: String): Boolean {
        val current = dao.getById(id) ?: return false
        if (current.stage == AgentEditJobStage.APPROVED.name) return true
        if (transition(id, AgentEditJobStage.APPROVED)) return true
        // Another serialized lifecycle update may have completed the same approval.
        return dao.getById(id)?.stage == AgentEditJobStage.APPROVED.name
    }

    suspend fun markEditorOpened(id: String, sourceContentUri: String): Boolean =
        transition(id, AgentEditJobStage.EDITOR_OPEN) { current ->
            val plan = runCatching { JSONObject(current.planJson ?: "{}") }.getOrElse { JSONObject() }
                .put("sourceContentUri", sourceContentUri.take(512)).toString()
            current.copy(planJson = plan, errorMessage = null)
        }

    /** Stores a short-lived approval bound to this exact source/effect/provider/byte ceiling. */
    suspend fun recordCloudApproval(id: String, approval: AgentRemoteUploadApproval): Boolean {
        if (approval.operationId != id) return false
        val current = dao.getById(id) ?: return false
        if (current.stage !in setOf(
                AgentEditJobStage.EDITOR_OPEN.name,
                AgentEditJobStage.PREVIEW_READY.name,
                AgentEditJobStage.FAILED.name,
            )
        ) return false
        // A newly selected Cloud action is an explicit provider choice. It must be able to
        // replace a previous local provider (or retry a failed edit) with a fresh exact grant.
        val plan = runCatching { JSONObject(current.planJson ?: "{}") }.getOrElse { JSONObject() }
        plan.put("remoteUploadApproval", approval.toJson())
        val now = System.currentTimeMillis()
        return dao.updateIfStage(
            id,
            current.stage,
            current.copy(
                providerId = approval.providerId,
                requiresCloudApproval = true,
                cloudApprovedAtEpochMillis = null,
                planJson = plan.toString().take(8_000),
                updatedAtEpochMillis = now,
            ),
        )
    }

    /**
     * Remote processing consumes the exact persisted grant atomically with the EDITOR_OPEN ->
     * PROCESSING transition. Timestamp-only approval is never sufficient.
     */
    suspend fun markProcessing(
        id: String,
        providerId: String? = null,
        remoteApproval: AgentRemoteUploadApproval? = null,
        actualUploadBytes: Long? = null,
    ): Boolean {
        val current = dao.getById(id) ?: return false
        val explicitProvider = providerId?.take(128)
        val effectiveProvider = explicitProvider ?: current.providerId
        // An explicit local provider choice overrides a stale Cloud-required flag from a
        // previous attempt. If no provider is supplied, preserve the legacy fail-closed rule.
        val requiresRemoteGrant = explicitProvider?.startsWith("colab-", ignoreCase = true)
            ?: (current.requiresCloudApproval || effectiveProvider?.startsWith("colab-", ignoreCase = true) == true)
        var consumedAt: Long? = null
        var updatedPlan = current.planJson
        if (requiresRemoteGrant) {
            val approval = remoteApproval ?: return false
            val plan = runCatching { JSONObject(current.planJson ?: "{}") }.getOrNull() ?: return false
            val stored = plan.optJSONObject("remoteUploadApproval")?.toRemoteUploadApproval() ?: return false
            if (stored != approval) return false
            if (!AgentRemoteUploadApprovalPolicy.matches(
                    approval = approval,
                    operationId = id,
                    providerId = effectiveProvider.orEmpty(),
                    actualUploadBytes = actualUploadBytes ?: -1L,
                )
            ) return false
            plan.remove("remoteUploadApproval")
            plan.put("consumedRemoteApprovalSha256", approval.approvalSha256)
            updatedPlan = plan.toString().take(8_000)
            consumedAt = System.currentTimeMillis()
        } else if (remoteApproval != null || actualUploadBytes != null) {
            return false
        }
        return transition(id, AgentEditJobStage.PROCESSING) {
            it.copy(
                providerId = effectiveProvider,
                requiresCloudApproval = requiresRemoteGrant,
                planJson = updatedPlan,
                cloudApprovedAtEpochMillis = consumedAt,
                errorMessage = null,
            )
        }
    }

    private fun AgentRemoteUploadApproval.toJson(): JSONObject = JSONObject().apply {
        put("operationId", operationId)
        put("providerId", providerId)
        put("sourceSha256", sourceSha256)
        put("effectSha256", effectSha256)
        put("maxUploadBytes", maxUploadBytes)
        put("approvedAtEpochMillis", approvedAtEpochMillis)
        put("expiresAtEpochMillis", expiresAtEpochMillis)
        put("approvalSha256", approvalSha256)
    }

    private fun JSONObject.toRemoteUploadApproval(): AgentRemoteUploadApproval? = runCatching {
        AgentRemoteUploadApproval(
            operationId = getString("operationId"),
            providerId = getString("providerId"),
            sourceSha256 = getString("sourceSha256"),
            effectSha256 = getString("effectSha256"),
            maxUploadBytes = getLong("maxUploadBytes"),
            approvedAtEpochMillis = getLong("approvedAtEpochMillis"),
            expiresAtEpochMillis = getLong("expiresAtEpochMillis"),
            approvalSha256 = getString("approvalSha256"),
        )
    }.getOrNull()

    suspend fun markPreviewReady(id: String, previewContentUri: String?): Boolean =
        transition(id, AgentEditJobStage.PREVIEW_READY) { it.copy(previewContentUri = previewContentUri?.take(512), errorMessage = null) }

    suspend fun commit(id: String, committedVersionContentUri: String): Boolean {
        val safeUri = committedVersionContentUri.trim()
        if (!safeUri.startsWith("content://") || safeUri.length > 512) return false
        val current = dao.getById(id) ?: return false
        val sourceUri = runCatching { JSONObject(current.planJson ?: "{}").optString("sourceContentUri") }.getOrNull()
        if (!sourceUri.isNullOrBlank() && sourceUri == safeUri) return false
        return transition(id, AgentEditJobStage.COMMITTED) {
            it.copy(committedVersionContentUri = safeUri, previewContentUri = null, errorMessage = null)
        }
    }

    suspend fun discard(id: String): Boolean = transition(id, AgentEditJobStage.DISCARDED)
    suspend fun cancel(id: String): Boolean = transition(id, AgentEditJobStage.CANCELLED)
    suspend fun fail(id: String, message: String): Boolean = transition(id, AgentEditJobStage.FAILED) { it.copy(errorMessage = message.take(500)) }
    suspend fun markInterrupted(id: String): Boolean = transition(id, AgentEditJobStage.INTERRUPTED) {
        it.copy(errorMessage = "The edit was interrupted before Aura confirmed a saved version.")
    }

    private suspend fun transition(
        id: String,
        target: AgentEditJobStage,
        transform: (AgentEditJobEntity) -> AgentEditJobEntity = { it },
    ): Boolean {
        val current = dao.getById(id) ?: return false
        val from = runCatching { AgentEditJobStage.valueOf(current.stage) }.getOrNull() ?: return false
        if (!AgentEditJobLifecyclePolicy.canTransition(from, target)) return false
        val replacement = transform(current).copy(stage = target.name, updatedAtEpochMillis = System.currentTimeMillis())
        return dao.updateIfStage(id, from.name, replacement)
    }
}
