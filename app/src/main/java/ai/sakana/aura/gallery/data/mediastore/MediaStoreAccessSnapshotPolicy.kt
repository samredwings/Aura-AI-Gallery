package ai.sakana.aura.gallery.data.mediastore

/**
 * Builds the URI allow-list that is safe for background work and cached secondary screens.
 *
 * MediaStore entries are trusted only when the corresponding collection query completed under
 * the current Android grant snapshot. Explicit Photo Picker URI grants are independent of broad
 * image/video collection permissions and remain eligible even when those queries are denied.
 */
internal object MediaStoreAccessSnapshotPolicy {
    fun allowedUris(
        scan: MediaStoreScanResult,
        persistedPickerUris: Collection<String>,
    ): Set<String> = buildSet {
        scan.items.asSequence()
            .filter { it.sourceType == "MEDIA_STORE" && it.mediaType in scan.completedMediaTypes }
            .map { it.contentUri }
            .filter(String::isNotBlank)
            .forEach(::add)
        persistedPickerUris.asSequence()
            .filter(String::isNotBlank)
            .forEach(::add)
    }
}
