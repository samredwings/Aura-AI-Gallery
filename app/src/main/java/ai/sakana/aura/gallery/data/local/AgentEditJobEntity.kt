package ai.sakana.aura.gallery.data.local

import androidx.room.*
import ai.sakana.aura.gallery.domain.agent.AgentAttachmentPolicy
import ai.sakana.aura.gallery.domain.agent.AgentEditJobStage
import ai.sakana.aura.gallery.domain.agent.AgentEditJobLifecyclePolicy

@Entity(tableName = "agent_edit_jobs", indices = [Index(value = ["stage", "updatedAtEpochMillis"]), Index(value = ["requestMessageId"])])
data class AgentEditJobEntity(
    @PrimaryKey val id: String,
    val requestMessageId: Long?,
    val requestText: String,
    val attachmentUrisJson: String,
    val stage: String,
    val planJson: String?,
    val previewContentUri: String?,
    val committedVersionContentUri: String?,
    val providerId: String?,
    val requiresCloudApproval: Boolean,
    val cloudApprovedAtEpochMillis: Long?,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
    val errorMessage: String?,
)

@Dao
interface AgentEditJobDao {
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insert(job: AgentEditJobEntity)
    @Query("SELECT * FROM agent_edit_jobs WHERE id = :id LIMIT 1") suspend fun findById(id: String): AgentEditJobEntity?
    @Query("SELECT * FROM agent_edit_jobs ORDER BY updatedAtEpochMillis DESC LIMIT :limit") suspend fun getRecent(limit: Int): List<AgentEditJobEntity>
    @Query("UPDATE agent_edit_jobs SET stage = :nextStage, updatedAtEpochMillis = :updatedAtEpochMillis, errorMessage = :errorMessage WHERE id = :id AND stage = :expectedStage")
    suspend fun advance(id: String, expectedStage: String, nextStage: String, updatedAtEpochMillis: Long, errorMessage: String?): Int
    @Query("UPDATE agent_edit_jobs SET stage = 'PLAN', planJson = :planJson, updatedAtEpochMillis = :updatedAtEpochMillis WHERE id = :id AND stage = 'REQUEST'")
    suspend fun approveRequest(id: String, planJson: String, updatedAtEpochMillis: Long): Int
    @Query("UPDATE agent_edit_jobs SET planJson = :planJson, updatedAtEpochMillis = :updatedAtEpochMillis WHERE id = :id AND stage = 'PLAN'")
    suspend fun savePlan(id: String, planJson: String, updatedAtEpochMillis: Long): Int
    @Query("UPDATE agent_edit_jobs SET previewContentUri = :previewContentUri, updatedAtEpochMillis = :updatedAtEpochMillis WHERE id = :id AND stage = 'PREVIEW'")
    suspend fun savePreview(id: String, previewContentUri: String, updatedAtEpochMillis: Long): Int
    @Query("UPDATE agent_edit_jobs SET providerId = :providerId, requiresCloudApproval = :requiresApproval, cloudApprovedAtEpochMillis = NULL, updatedAtEpochMillis = :updatedAtEpochMillis WHERE id = :id AND stage IN ('REQUEST', 'PLAN')")
    suspend fun setProvider(id: String, providerId: String?, requiresApproval: Boolean, updatedAtEpochMillis: Long): Int
    @Query("UPDATE agent_edit_jobs SET cloudApprovedAtEpochMillis = :approvedAtEpochMillis, updatedAtEpochMillis = :approvedAtEpochMillis WHERE id = :id AND stage = 'REVIEW' AND requiresCloudApproval = 1 AND cloudApprovedAtEpochMillis IS NULL")
    suspend fun approveCloudProcessing(id: String, approvedAtEpochMillis: Long): Int
    @Query("UPDATE agent_edit_jobs SET committedVersionContentUri = :versionUri, stage = 'COMPLETE', updatedAtEpochMillis = :updatedAtEpochMillis, errorMessage = NULL WHERE id = :id AND stage = 'COMMIT'")
    suspend fun completeCommit(id: String, versionUri: String, updatedAtEpochMillis: Long): Int
}

class AgentEditJobRepository @javax.inject.Inject constructor(private val dao: AgentEditJobDao) {
    suspend fun createRequest(id: String, requestMessageId: Long?, requestText: String, attachmentUris: List<String>, nowEpochMillis: Long): AgentEditJobEntity {
        require(id.isNotBlank() && requestText.isNotBlank())
        val job = AgentEditJobEntity(
            id=id, requestMessageId=requestMessageId, requestText=requestText.take(2_000),
            attachmentUrisJson=AgentAttachmentUriCodec.encode(AgentAttachmentPolicy.normalize(attachmentUris)),
            stage=AgentEditJobStage.REQUEST, planJson=null, previewContentUri=null, committedVersionContentUri=null,
            providerId=null, requiresCloudApproval=false, cloudApprovedAtEpochMillis=null,
            createdAtEpochMillis=nowEpochMillis, updatedAtEpochMillis=nowEpochMillis, errorMessage=null,
        )
        dao.insert(job)
        return job
    }
    suspend fun transition(id: String, expectedStage: String, nextStage: String, nowEpochMillis: Long, errorMessage: String?=null): Boolean {
        val current=dao.findById(id) ?: return false
        if(current.stage!=expectedStage || !AgentEditJobLifecyclePolicy.canTransition(expectedStage,nextStage)) return false
        if(nextStage==AgentEditJobStage.PREVIEW && current.planJson.isNullOrBlank()) return false
        if(nextStage==AgentEditJobStage.REVIEW && current.previewContentUri.isNullOrBlank()) return false
        if(nextStage==AgentEditJobStage.COMMIT && !AgentEditJobLifecyclePolicy.canCommit(current.stage,current.requiresCloudApproval,current.cloudApprovedAtEpochMillis,!current.planJson.isNullOrBlank(),!current.previewContentUri.isNullOrBlank())) return false
        return dao.advance(id,expectedStage,nextStage,nowEpochMillis,errorMessage?.take(1_000))==1
    }
    suspend fun approveRequest(id: String, planJson: String, nowEpochMillis: Long): Boolean = dao.approveRequest(id,planJson.take(12_000),nowEpochMillis)==1
    suspend fun setProvider(id: String, providerId: String?, requiresCloudApproval: Boolean, nowEpochMillis: Long): Boolean =
        dao.setProvider(id,providerId?.trim()?.take(120),AgentEditJobLifecyclePolicy.requiresCloudApproval(providerId,requiresCloudApproval),nowEpochMillis)==1
    suspend fun savePlan(id: String, planJson: String, nowEpochMillis: Long): Boolean = dao.savePlan(id,planJson.take(12_000),nowEpochMillis)==1
    suspend fun savePreview(id: String, uri: String, nowEpochMillis: Long): Boolean = uri.startsWith("content://") && dao.savePreview(id,uri,nowEpochMillis)==1
    suspend fun approveCloudProcessing(id: String, at: Long): Boolean = dao.approveCloudProcessing(id,at)==1
    suspend fun completeCommit(id: String, uri: String, nowEpochMillis: Long): Boolean {
        if(!uri.startsWith("content://")) return false
        val current=dao.findById(id) ?: return false
        if(uri==current.previewContentUri || uri in AgentAttachmentUriCodec.decode(current.attachmentUrisJson)) return false
        return dao.completeCommit(id,uri,nowEpochMillis)==1
    }
    suspend fun findById(id: String): AgentEditJobEntity? = dao.findById(id)
}
