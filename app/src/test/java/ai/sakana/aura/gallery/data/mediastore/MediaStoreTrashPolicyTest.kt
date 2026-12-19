package ai.sakana.aura.gallery.data.mediastore

import ai.sakana.aura.gallery.domain.model.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaStoreTrashPolicyTest {
    @Test
    fun `uses system trash for MediaStore item on Android 11 and newer`() {
        val selection = MediaStoreTrashPolicy.classify(
            items = listOf(mediaItem("content://media/external/images/media/12")),
            apiLevel = 30,
        )

        assertEquals(listOf("content://media/external/images/media/12"), selection.systemManagedContentUris)
        assertEquals(emptyList<String>(), selection.auraOnlyContentUris)
    }

    @Test
    fun `keeps picker and non MediaStore content in Aura-only trash`() {
        val selection = MediaStoreTrashPolicy.classify(
            items = listOf(
                mediaItem("content://media/picker/selected", sourceType = "PICKER"),
                mediaItem("content://com.example.provider/item/12"),
            ),
            apiLevel = 36,
        )

        assertEquals(emptyList<String>(), selection.systemManagedContentUris)
        assertEquals(
            listOf("content://media/picker/selected", "content://com.example.provider/item/12"),
            selection.auraOnlyContentUris,
        )
    }

    @Test
    fun `uses Aura-only trash before Android 11`() {
        val selection = MediaStoreTrashPolicy.classify(
            items = listOf(mediaItem("content://media/external/images/media/12")),
            apiLevel = 29,
        )

        assertEquals(emptyList<String>(), selection.systemManagedContentUris)
        assertEquals(listOf("content://media/external/images/media/12"), selection.auraOnlyContentUris)
    }

    @Test
    fun `deduplicates selected content uris`() {
        val uri = "content://media/external/images/media/12"
        val selection = MediaStoreTrashPolicy.classify(
            items = listOf(mediaItem(uri), mediaItem(uri)),
            apiLevel = 30,
        )

        assertEquals(listOf(uri), selection.systemManagedContentUris)
    }

    private fun mediaItem(uri: String, sourceType: String = "MEDIA_STORE") = MediaItem(
        id = 1L,
        contentUri = uri,
        displayName = null,
        mimeType = "image/jpeg",
        sizeBytes = 1L,
        dateTakenEpochMillis = 1L,
        width = 1,
        height = 1,
        isFavorite = false,
        sourceType = sourceType,
    )
}
