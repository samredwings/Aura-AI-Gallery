package ai.sakana.aura.gallery.domain.agent

import ai.sakana.aura.gallery.domain.model.MediaItem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentMediaReferenceStoreTest {
    @After
    fun clearReferences() {
        AgentMediaReferenceStore.clear()
    }

    @Test
    fun referencesAreOpaqueAndResolveOnlyInsideTheCurrentAccessibleSnapshot() {
        val visible = media(1L)
        val anotherItem = media(2L)
        val token = AgentMediaReferenceStore.issue(visible.contentUri, nowEpochMillis = 1_000L)

        assertTrue(token.matches(Regex("mref_[a-f0-9]{32}")))
        assertFalse(token.contains("content://"))
        assertEquals(visible, AgentMediaReferenceStore.resolve(token, listOf(visible), 1_001L))
        assertNull(AgentMediaReferenceStore.resolve(token, listOf(anotherItem), 1_001L))
        assertNull(AgentMediaReferenceStore.resolve(token, emptyList(), 1_001L))
    }

    @Test
    fun expiredAndFabricatedReferencesFailClosed() {
        val visible = media(3L)
        val token = AgentMediaReferenceStore.issue(visible.contentUri, nowEpochMillis = 2_000L)

        assertNull(AgentMediaReferenceStore.resolve(token, listOf(visible), 2_000L + 15 * 60 * 1_000L))
        assertNull(AgentMediaReferenceStore.resolve("mref_00000000000000000000000000000000", listOf(visible), 2_001L))
        assertNull(AgentMediaReferenceStore.resolve(visible.contentUri, listOf(visible), 2_001L))
    }

    @Test
    fun refusesUnboundedOrNonContentUriInputs() {
        assertTrue(runCatching { AgentMediaReferenceStore.issue("file:///private/photo.jpg") }.isFailure)
        assertTrue(runCatching { AgentMediaReferenceStore.issue("content://" + "x".repeat(600)) }.isFailure)
    }

    private fun media(id: Long) = MediaItem(
        id = id,
        contentUri = "content://media/external/images/media/$id",
        displayName = "photo-$id.jpg",
        mimeType = "image/jpeg",
        sizeBytes = 10,
        dateTakenEpochMillis = id,
        width = 100,
        height = 100,
        isFavorite = false,
        mediaType = "IMAGE",
        bucketName = "Camera",
    )
}
