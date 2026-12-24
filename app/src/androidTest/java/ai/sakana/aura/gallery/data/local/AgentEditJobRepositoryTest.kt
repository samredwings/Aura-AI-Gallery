package ai.sakana.aura.gallery.data.local

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ai.sakana.aura.gallery.domain.agent.AgentRemoteUploadApprovalPolicy
import ai.sakana.aura.gallery.domain.editing.AgentEditJobStage
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AgentEditJobRepositoryTest {
    private lateinit var database: AuraGalleryDatabase
    private lateinit var repository: AgentEditJobRepository

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AuraGalleryDatabase::class.java,
        ).allowMainThreadQueries().build()
        repository = AgentEditJobRepository(database.agentEditJobDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun cloudEditRequiresApprovalAndCannotCommitOverTheSource() = runBlocking {
        val id = "cloud-edit-1"
        val sourceUri = "content://media/external/video/media/11"
        val editedUri = "content://media/external/video/media/22"

        assertTrue(repository.createRequested(id, 7L, "Remove the title card", """["$sourceUri"]"""))
        assertTrue(repository.markPlanned(id, """{"tool":"open_video_editor"}""", providerId = "colab-video", requiresCloudApproval = true))
        assertFalse("An unapproved plan must not start processing", repository.markProcessing(id, "colab-video"))

        assertTrue(repository.approve(id))
        assertTrue(repository.markEditorOpened(id, sourceUri))
        assertFalse("A Cloud upload must not start before exact consent", repository.markProcessing(id, "colab-video"))
        val sourceDigest = AgentRemoteUploadApprovalPolicy.sha256("source-video".toByteArray())
        val effectDigest = AgentRemoteUploadApprovalPolicy.effectDigest("TEXT_REMOVE", "mask-sha", "start=0", "end=5000")
        val approval = AgentRemoteUploadApprovalPolicy.issue(
            operationId = id,
            providerId = "colab-video",
            sourceSha256 = sourceDigest,
            effectSha256 = effectDigest,
            maxUploadBytes = 1_024L,
        )
        assertFalse("A grant cannot be consumed before it is persisted", repository.markProcessing(id, "colab-video", approval, 500L))
        assertTrue("The Apply action records exact Cloud upload consent", repository.recordCloudApproval(id, approval))
        assertFalse("A changed upload size is outside the approved exact effect", repository.markProcessing(id, "colab-video", approval, 1_025L))
        assertTrue(repository.markProcessing(id, "colab-video", approval, 1_024L))
        assertFalse("The exact consent is one-use", repository.markProcessing(id, "colab-video", approval, 1_024L))
        assertTrue(repository.markPreviewReady(id, null))

        assertFalse("A result cannot overwrite the original source URI", repository.commit(id, sourceUri))
        assertTrue(repository.commit(id, editedUri))
        assertEquals(AgentEditJobStage.COMMITTED.name, repository.getById(id)?.stage)
        assertEquals(editedUri, repository.getById(id)?.committedVersionContentUri)
    }

    @Test
    fun toneEditCannotCommitUntilItsPreviewHasBeenReviewed() = runBlocking {
        val id = "tone-review-edit"
        assertTrue(repository.createRequested(id, 13L, "Increase the exposure", "[]"))
        assertTrue(repository.markPlanned(id, """{"tool":"open_tone_editor"}"""))
        assertTrue(repository.approve(id))
        assertTrue(repository.markEditorOpened(id, "content://media/external/images/media/17"))

        assertFalse(repository.commit(id, "content://media/external/images/media/18"))
        assertTrue(repository.markPreviewReady(id, null))
        assertTrue(repository.commit(id, "content://media/external/images/media/18"))
    }

    @Test
    fun interruptedProcessingIsRecoveredWithoutAutoReplayingTheEdit() = runBlocking {
        val id = "interrupted-edit"
        assertTrue(repository.createRequested(id, null, "Adjust exposure", "[]"))
        assertTrue(repository.markPlanned(id, """{"tool":"open_tone_editor"}"""))
        assertTrue(repository.approve(id))
        assertTrue(repository.markEditorOpened(id, "content://media/external/images/media/5"))
        assertTrue(repository.markProcessing(id, "local-tone-editor"))
        assertTrue(repository.markPreviewReady(id, null))

        repository.recoverInterruptedJobs()

        val restored = repository.getById(id)
        assertEquals(AgentEditJobStage.INTERRUPTED.name, restored?.stage)
        assertFalse(repository.markProcessing(id, "local-tone-editor"))
        assertFalse(repository.commit(id, "content://media/external/images/media/6"))
    }


    @Test
    fun explicitProviderChoiceCanSwitchCloudAndRetryLocallyWithoutStaleConsent() = runBlocking {
        val id = "provider-switch-edit"
        assertTrue(repository.createRequested(id, null, "Remove an object", "[]"))
        assertTrue(repository.markPlanned(id, """{"tool":"open_ai_erase"}"""))
        assertTrue(repository.approve(id))
        assertTrue(repository.markEditorOpened(id, "content://media/external/images/media/31"))

        // The first Apply is explicitly on-device.
        assertTrue(repository.markProcessing(id, providerId = "local-lama"))
        assertTrue(repository.markPreviewReady(id, null))

        // A later, explicit Cloud Apply must be able to select a different provider and
        // record a new grant bound to this exact upload.
        val cloudApproval = AgentRemoteUploadApprovalPolicy.issue(
            operationId = id,
            providerId = "colab-ai-erase",
            sourceSha256 = AgentRemoteUploadApprovalPolicy.sha256("source".toByteArray()),
            effectSha256 = AgentRemoteUploadApprovalPolicy.effectDigest("inpaint", "mask-2", "prompt-2"),
            maxUploadBytes = 512L,
        )
        assertTrue(repository.recordCloudApproval(id, cloudApproval))
        assertTrue(repository.markProcessing(id, "colab-ai-erase", cloudApproval, 512L))

        // A failed Cloud attempt must not force a fresh, explicit on-device retry to
        // present a remote-upload grant or silently reuse the consumed approval.
        assertTrue(repository.fail(id, "Colab unavailable"))
        assertTrue(repository.markProcessing(id, providerId = "local-lama"))
    }

    @Test
    fun discardAndCancelAreTerminalForAnUnapprovedOrOpenedEdit() = runBlocking {
        val discardId = "discarded-edit"
        assertTrue(repository.createRequested(discardId, null, "Remove text", "[]"))
        assertTrue(repository.markPlanned(discardId, """{"tool":"open_ai_erase"}"""))
        assertTrue(repository.discard(discardId))
        assertFalse(repository.approve(discardId))

        val cancelId = "cancelled-edit"
        assertTrue(repository.createRequested(cancelId, null, "Trim this video", "[]"))
        assertTrue(repository.markPlanned(cancelId, """{"tool":"open_video_editor"}""", requiresCloudApproval = true))
        assertTrue(repository.approve(cancelId))
        assertTrue(repository.markEditorOpened(cancelId, "content://media/external/video/media/4"))
        assertTrue(repository.cancel(cancelId))
        val approval = AgentRemoteUploadApprovalPolicy.issue(
            operationId = cancelId,
            providerId = "colab-video",
            sourceSha256 = AgentRemoteUploadApprovalPolicy.sha256("source".toByteArray()),
            effectSha256 = AgentRemoteUploadApprovalPolicy.effectDigest("operation", "mask"),
            maxUploadBytes = 64L,
        )
        assertFalse(repository.recordCloudApproval(cancelId, approval))
    }
}
