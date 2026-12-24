package ai.sakana.aura.gallery.data.mediastore

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import ai.sakana.aura.gallery.data.local.MediaItemEntity
import ai.sakana.aura.gallery.data.recognition.VideoSourceSignaturePolicy
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import timber.log.Timber

/**
 * Reads device-owned media without treating a failed collection query as an empty library.
 *
 * A collection is eligible for reconciliation only after its cursor was opened and fully read.
 * This distinction is important for partial permissions and MediaStore/provider failures.
 */
class MediaStoreDataSource @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    internal fun readMedia(): MediaStoreScanResult {
        val startedAt = SystemClock.elapsedRealtime()
        val images = readCollection(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "IMAGE")
        val videos = readCollection(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "VIDEO")
        val completedTypes = buildSet {
            if (images.completed) add("IMAGE")
            if (videos.completed) add("VIDEO")
        }
        val result = MediaStoreScanResult(
            items = images.items + videos.items,
            completedMediaTypes = completedTypes,
        )
        Timber.i(
            "MEDIA_STORE_SCAN duration_ms=%d image_count=%d image_complete=%s video_count=%d video_complete=%s total_count=%d",
            (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0L),
            images.items.size,
            images.completed,
            videos.items.size,
            videos.completed,
            result.items.size,
        )
        return result
    }

    private fun readCollection(collection: android.net.Uri, mediaType: String): CollectionScan {
        val bucketColumn = "bucket_display_name"
        val folderColumn = if (Build.VERSION.SDK_INT >= 29) {
            MediaStore.MediaColumns.RELATIVE_PATH
        } else {
            MediaStore.MediaColumns.DATA
        }
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.MIME_TYPE)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_TAKEN)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            add(MediaStore.MediaColumns.WIDTH)
            add(MediaStore.MediaColumns.HEIGHT)
            add(bucketColumn)
            add(folderColumn)
            if (Build.VERSION.SDK_INT >= 30) add(MediaStore.MediaColumns.IS_TRASHED)
            if (mediaType == "VIDEO") add(MediaStore.Video.Media.DURATION)
        }.toTypedArray()
        val result = mutableListOf<MediaItemEntity>()
        var rejectedSourceCount = 0
        val startedAt = SystemClock.elapsedRealtime()

        return try {
            val queryArgs = MediaStoreQueryPolicy.buildQueryArgs(Build.VERSION.SDK_INT)
            val cursor = if (queryArgs != null) {
                context.contentResolver.query(collection, projection, queryArgs, null)
            } else {
                context.contentResolver.query(
                    collection,
                    projection,
                    null,
                    null,
                    MediaStore.MediaColumns.DATE_ADDED + " DESC",
                )
            } ?: run {
                Timber.w("MEDIA_STORE_SCAN media_type=%s complete=false reason=null_cursor", mediaType)
                return CollectionScan(emptyList(), completed = false)
            }

            cursor.use {
                val idIndex = it.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameIndex = it.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeIndex = it.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val sizeIndex = it.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val takenIndex = it.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN)
                val addedIndex = it.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                val modifiedIndex = it.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val widthIndex = it.getColumnIndex(MediaStore.MediaColumns.WIDTH)
                val heightIndex = it.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
                val bucketIndex = it.getColumnIndex(bucketColumn)
                val folderIndex = it.getColumnIndex(folderColumn)
                val systemTrashedIndex = if (Build.VERSION.SDK_INT >= 30) {
                    it.getColumnIndex(MediaStore.MediaColumns.IS_TRASHED)
                } else {
                    -1
                }
                val durationIndex = if (mediaType == "VIDEO") {
                    it.getColumnIndex(MediaStore.Video.Media.DURATION)
                } else {
                    -1
                }

                while (it.moveToNext()) {
                    val mediaStoreId = it.getLong(idIndex)
                    val dateTaken = if (takenIndex >= 0 && !it.isNull(takenIndex)) it.getLong(takenIndex) else 0L
                    val dateAddedSeconds = if (addedIndex >= 0 && !it.isNull(addedIndex)) it.getLong(addedIndex) else 0L
                    val dateMillis = dateTaken.takeIf { value -> value > 0L } ?: dateAddedSeconds * 1_000L
                    val rawFolder = if (folderIndex >= 0 && !it.isNull(folderIndex)) it.getString(folderIndex).orEmpty() else ""
                    val relativePath = if (Build.VERSION.SDK_INT >= 29) {
                        rawFolder.trimStart('/')
                    } else {
                        File(rawFolder).parentFile?.path.orEmpty()
                            .substringAfter("/storage/emulated/0/", File(rawFolder).parent.orEmpty())
                            .trim('/')
                    }
                    val bucket = if (bucketIndex >= 0 && !it.isNull(bucketIndex)) it.getString(bucketIndex) else null
                    val folderName = bucket?.takeIf(String::isNotBlank)
                        ?: relativePath.trimEnd('/').substringAfterLast('/').ifBlank { "Other" }
                    val contentUri = ContentUris.withAppendedId(collection, mediaStoreId)
                    val displayName = nameIndex.takeIf { index -> index >= 0 }?.let(it::getString)
                    val mimeType = mimeIndex.takeIf { index -> index >= 0 }?.let(it::getString)
                    val needsTransportStreamCheck = mediaType == "VIDEO" &&
                        VideoSourceSignaturePolicy.requiresMpegTransportStreamValidation(mimeType, displayName)
                    val sourceIsValid = !needsTransportStreamCheck ||
                        VideoSourceSignaturePolicy.hasValidMpegTransportStream(context, contentUri)
                    val modifiedSeconds = if (modifiedIndex >= 0 && !it.isNull(modifiedIndex)) it.getLong(modifiedIndex) else 0L
                    val systemTrashed = systemTrashedIndex.takeIf { index -> index >= 0 && !it.isNull(index) }
                        ?.let { index -> it.getInt(index) != 0 }

                    if (sourceIsValid) result += MediaItemEntity(
                        volumeName = "external",
                        mediaStoreId = mediaStoreId,
                        contentUri = contentUri.toString(),
                        displayName = displayName,
                        mimeType = mimeType,
                        sizeBytes = sizeIndex.takeIf { index -> index >= 0 && !it.isNull(index) }
                            ?.let(it::getLong)?.coerceAtLeast(0L) ?: 0L,
                        dateTakenEpochMillis = dateMillis,
                        width = widthIndex.takeIf { index -> index >= 0 && !it.isNull(index) }
                            ?.let(it::getInt)?.coerceAtLeast(0) ?: 0,
                        height = heightIndex.takeIf { index -> index >= 0 && !it.isNull(index) }
                            ?.let(it::getInt)?.coerceAtLeast(0) ?: 0,
                        sourceType = "MEDIA_STORE",
                        mediaType = mediaType,
                        bucketName = folderName,
                        relativePath = relativePath,
                        durationMillis = durationIndex.takeIf { index -> index >= 0 && !it.isNull(index) }
                            ?.let(it::getLong)?.coerceAtLeast(0L) ?: 0L,
                        isSystemTrashed = systemTrashed,
                        dateModifiedEpochMillis = modifiedSeconds.coerceAtLeast(0L) * 1_000L,
                    ) else {
                        rejectedSourceCount++
                    }
                }
            }
            Timber.i(
                "MEDIA_STORE_SCAN media_type=%s complete=true item_count=%d rejected_source_count=%d duration_ms=%d",
                mediaType,
                result.size,
                rejectedSourceCount,
                (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0L),
            )
            CollectionScan(result, completed = true)
        } catch (error: Exception) {
            // Keep the previous rows for this collection when access or the provider fails.
            // A successful empty cursor is different: it is a valid empty collection.
            Timber.w(
                "MEDIA_STORE_SCAN media_type=%s complete=false reason=%s; previous rows are preserved",
                mediaType,
                error.javaClass.simpleName,
            )
            CollectionScan(emptyList(), completed = false)
        }
    }

    private data class CollectionScan(
        val items: List<MediaItemEntity>,
        val completed: Boolean,
    )
}

/** Result of an image/video scan; only completed types may be reconciled in Room. */
internal data class MediaStoreScanResult(
    val items: List<MediaItemEntity>,
    val completedMediaTypes: Set<String>,
)
