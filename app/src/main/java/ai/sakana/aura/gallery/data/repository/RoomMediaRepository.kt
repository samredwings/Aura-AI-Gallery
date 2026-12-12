package ai.sakana.aura.gallery.data.repository

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.database.sqlite.SQLiteException
import android.net.Uri
import java.io.IOException
import androidx.room.withTransaction
import ai.sakana.aura.gallery.data.local.AuraGalleryDatabase
import ai.sakana.aura.gallery.data.local.MediaItemDao
import ai.sakana.aura.gallery.data.local.MediaItemEntity
import ai.sakana.aura.gallery.data.local.MediaItemRefreshState
import ai.sakana.aura.gallery.data.mediastore.MediaStoreDataSource
import ai.sakana.aura.gallery.data.mediastore.MediaStoreReconciliationPolicy
import ai.sakana.aura.gallery.platform.MediaPermissionPolicy
import ai.sakana.aura.gallery.data.picker.PickerMediaMetadataReader
import ai.sakana.aura.gallery.diagnostics.GalleryErrorReporter
import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.domain.repository.MediaRepository
import ai.sakana.aura.gallery.worker.RecognitionWorker
import ai.sakana.aura.gallery.worker.DedupWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Singleton
class RoomMediaRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val database: AuraGalleryDatabase,
    private val dao: MediaItemDao,
    private val mediaStore: MediaStoreDataSource,
    private val pickerMetadataReader: PickerMediaMetadataReader,
    private val errorReporter: GalleryErrorReporter,
) : MediaRepository {
    override fun observeMedia(): Flow<List<MediaItem>> =
        dao.observeAvailable()
            .map { entities -> entities.map { it.toDomainMediaItem() } }
            .retryWhen { error, _ ->
                if (error is SQLiteException) {
                    errorReporter.report("observe available media", error)
                    delay(5_000L)
                    true
                } else {
                    false
                }
            }

    override suspend fun refreshMediaStore() = withRoomErrorReporting("refresh media store") {
        withContext(Dispatchers.IO) {
            val plan = MediaStoreReconciliationPolicy.createPlan(mediaStore.readMedia())
            val grantedPermissions = MediaPermissionPolicy.requiredPermissions(Build.VERSION.SDK_INT)
                .filter { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
                .toSet()
            val visibleTypes = MediaPermissionPolicy.visibleMediaTypes(Build.VERSION.SDK_INT, grantedPermissions)
            val fullyGrantedTypes = MediaPermissionPolicy.fullyGrantedMediaTypes(Build.VERSION.SDK_INT, grantedPermissions)
            val restrictedScanFailures = MediaPermissionPolicy.restrictedMediaTypesWithIncompleteScan(
                completedTypes = plan.mediaTypesToReconcile,
                visibleTypes = visibleTypes,
                fullyGrantedTypes = fullyGrantedTypes,
            )
            // A selected-media grant is a live allow-list, not blanket access to cached rows.
            // If that collection cannot be re-read, fail closed rather than exposing old URIs.
            val typesToInvalidate = MediaPermissionPolicy.mediaTypesToInvalidate(
                completedTypes = plan.mediaTypesToReconcile,
                visibleTypes = visibleTypes,
                fullyGrantedTypes = fullyGrantedTypes,
            )
            val newlyDiscovered = database.withTransaction {
                val existingMediaStoreByUri = dao.getMediaStoreRowsSnapshot()
                    .associateBy(MediaItemEntity::contentUri)
                val existingByUri = existingMediaStoreByUri.mapValues { (_, existing) ->
                    MediaItemRefreshState(
                        id = existing.id,
                        contentUri = existing.contentUri,
                        isFavorite = existing.isFavorite,
                        isTrashed = existing.isTrashed,
                        trashedAtEpochMillis = existing.trashedAtEpochMillis,
                        sizeBytes = existing.sizeBytes,
                        dateModifiedEpochMillis = existing.dateModifiedEpochMillis,
                        sha256Hash = existing.sha256Hash,
                        perceptualHash = existing.perceptualHash,
                    )
                }
                val freshUrisByType = plan.itemsToUpsert
                    .groupBy(MediaItemEntity::mediaType)
                    .mapValues { (_, items) -> items.mapTo(mutableSetOf(), MediaItemEntity::contentUri) }

                // A completed collection is a current allow-list. Only mark rows absent from that
                // collection unavailable; do not toggle every visible row off and back on.
                for (mediaType in plan.mediaTypesToReconcile) {
                    val freshUris = freshUrisByType[mediaType].orEmpty()
                    val staleUris = existingMediaStoreByUri.values
                        .asSequence()
                        .filter { it.mediaType == mediaType && it.isAvailable && it.contentUri !in freshUris }
                        .map(MediaItemEntity::contentUri)
                        .toList()
                    for (chunk in staleUris.chunked(500)) {
                        dao.markMediaStoreItemsUnavailable(chunk)
                    }
                }

                // Inaccessible or incomplete selected collections still fail closed, but already
                // hidden rows are skipped by the DAO predicate instead of being rewritten.
                for (mediaType in typesToInvalidate) {
                    dao.markMediaStoreUnavailable(mediaType)
                }

                val updated = MediaStoreRefreshMerger.merge(plan.itemsToUpsert, existingByUri)
                val changed = MediaStoreRefreshMerger.changedItems(updated, existingMediaStoreByUri)
                if (changed.isNotEmpty()) dao.upsertAll(changed)
                MediaStoreRefreshMerger.countNew(plan.itemsToUpsert, existingByUri)
            }
            RecognitionWorker.enqueueIfNeeded(context, newlyDiscovered)
            if (newlyDiscovered > 0) DedupWorker.schedule(context)
            if (restrictedScanFailures.isNotEmpty()) {
                throw IOException("Aura couldn't verify the current selected-media access. Refresh again before viewing those items.")
            }
        }
    }

    override suspend fun importPickedMedia(uris: List<Uri>) = withRoomErrorReporting("import selected media") {
        withContext(Dispatchers.IO) {
            val picked = uris
                .filter { it.scheme == ContentResolver.SCHEME_CONTENT }
                .distinctBy(Uri::toString)
                .map(::mapPickedUri)
            if (picked.isNotEmpty()) {
                val existing = dao.getExistingContentUris(picked.map(MediaItemEntity::contentUri)).toSet()
                dao.insertPicked(picked)
                RecognitionWorker.enqueueIfNeeded(
                    context,
                    picked.count { it.contentUri !in existing },
                )
            }
        }
    }

    override suspend fun toggleFavorite(contentUri: String) =
        withRoomErrorReporting("update favourite") {
            withContext(Dispatchers.IO) { dao.toggleFavorite(contentUri) }
        }

    override fun observeTrashedMedia(): Flow<List<MediaItem>> =
        dao.observeTrashed()
            .map { entities -> entities.map { it.toDomainMediaItem() } }
            .retryWhen { error, _ ->
                if (error is SQLiteException) {
                    errorReporter.report("observe recently deleted media", error)
                    delay(5_000L)
                    true
                } else {
                    false
                }
            }

    override suspend fun moveToTrash(contentUri: String) =
        withRoomErrorReporting("move media to recently deleted") {
            withContext(Dispatchers.IO) { dao.moveToTrash(contentUri, System.currentTimeMillis()) }
        }

    override suspend fun restoreFromTrash(contentUri: String) =
        withRoomErrorReporting("restore media from recently deleted") {
            withContext(Dispatchers.IO) { dao.restoreFromTrash(contentUri) }
        }

    private suspend fun <T> withRoomErrorReporting(
        operation: String,
        block: suspend () -> T,
    ): T = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: SQLiteException) {
        errorReporter.report(operation, error)
        throw error
    }

    private fun mapPickedUri(uri: Uri): MediaItemEntity {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        } catch (_: SecurityException) {
            // Some providers grant temporary read access only.
        } catch (_: UnsupportedOperationException) {
            // Not all picker providers support persistable grants.
        }
        val metadata = pickerMetadataReader.read(uri)
        val mediaType = if (metadata.mimeType.orEmpty().startsWith("video/")) "VIDEO" else "IMAGE"
        return MediaItemEntity(
            volumeName = "picker",
            mediaStoreId = null,
            contentUri = uri.toString(),
            displayName = metadata.displayName,
            mimeType = metadata.mimeType,
            sizeBytes = metadata.sizeBytes,
            dateTakenEpochMillis = metadata.dateTakenEpochMillis,
            width = metadata.width,
            height = metadata.height,
            sourceType = "PICKER",
            isAvailable = true,
            mediaType = mediaType,
            bucketName = metadata.bucketName,
            relativePath = metadata.relativePath,
            durationMillis = metadata.durationMillis,
            dateModifiedEpochMillis = metadata.dateModifiedEpochMillis,
        )
    }

}

