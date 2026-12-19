package ai.sakana.aura.gallery.data.mediastore

import java.net.URI
import ai.sakana.aura.gallery.domain.model.MediaItem

/** Chooses Android-owned trash only for concrete MediaStore rows. */
internal object MediaStoreTrashPolicy {
    const val SYSTEM_TRASH_MIN_API = 30
    const val MAX_SYSTEM_TRASH_BATCH_SIZE = 2_000

    data class Selection(
        val systemManagedContentUris: List<String>,
        val auraOnlyContentUris: List<String>,
    )

    fun classify(items: List<MediaItem>, apiLevel: Int): Selection {
        val systemManaged = linkedSetOf<String>()
        val auraOnly = linkedSetOf<String>()
        items.forEach { item ->
            if (isSystemTrashEligible(item.sourceType, item.contentUri, apiLevel)) {
                systemManaged += item.contentUri
            } else {
                auraOnly += item.contentUri
            }
        }
        return Selection(systemManaged.toList(), auraOnly.toList())
    }

    fun isSystemTrashEligible(sourceType: String, contentUri: String, apiLevel: Int): Boolean {
        if (apiLevel < SYSTEM_TRASH_MIN_API || sourceType != "MEDIA_STORE") return false
        val uri = runCatching { URI(contentUri) }.getOrNull() ?: return false
        val mediaId = uri.path?.substringAfterLast('/')
        return uri.scheme == "content" &&
            uri.rawAuthority == "media" &&
            mediaId?.toLongOrNull() != null
    }
}
