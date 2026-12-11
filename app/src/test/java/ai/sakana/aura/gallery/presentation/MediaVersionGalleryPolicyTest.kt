package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.data.local.MediaVersionEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaVersionGalleryPolicyTest {
    @Test fun `gallery shows only latest available derivative for a version lineage`() {
        val versions = listOf(version("original", "edit-1", 1), version("edit-1", "edit-2", 2))

        assertEquals(
            setOf("unrelated", "edit-2"),
            MediaVersionGalleryPolicy.visibleContentUris(listOf("original", "edit-1", "edit-2", "unrelated"), versions),
        )
    }

    @Test fun `older source remains visible until newest derivative is indexed`() {
        val versions = listOf(version("original", "edit-1", 1), version("edit-1", "edit-2", 2))

        assertEquals(
            setOf("edit-1"),
            MediaVersionGalleryPolicy.visibleContentUris(listOf("original", "edit-1"), versions),
        )
    }

    @Test fun `branching edits still collapse to most recently created derivative`() {
        val versions = listOf(version("original", "edit-1", 1), version("original", "edit-2", 3), version("edit-1", "edit-3", 2))

        assertEquals(
            setOf("edit-2"),
            MediaVersionGalleryPolicy.visibleContentUris(listOf("original", "edit-1", "edit-2", "edit-3"), versions),
        )
    }

    @Test fun `history for latest derivative includes the complete source chain`() {
        val versions = listOf(version("original", "edit-1", 1), version("edit-1", "edit-2", 2))

        assertEquals(
            listOf("edit-2", "edit-1", "original"),
            MediaVersionGalleryPolicy.historyFor("edit-2", versions).map { it.versionContentUri },
        )
        assertEquals("ORIGINAL", MediaVersionGalleryPolicy.historyFor("edit-2", versions).last().operation)
    }

    @Test fun `cyclic metadata does not crash and valid lineages still collapse`() {
        val versions = listOf(version("a", "b", 1), version("b", "a", 2), version("other", "other-edit", 3))

        assertEquals(
            setOf("a", "b", "other-edit"),
            MediaVersionGalleryPolicy.visibleContentUris(listOf("a", "b", "other", "other-edit"), versions),
        )
    }

    private fun version(source: String, derivative: String, createdAt: Long) = MediaVersionEntity(
        sourceContentUri = source,
        versionContentUri = derivative,
        operation = "TEST",
        prompt = "",
        modelId = "test",
        createdAtEpochMillis = createdAt,
    )
}
