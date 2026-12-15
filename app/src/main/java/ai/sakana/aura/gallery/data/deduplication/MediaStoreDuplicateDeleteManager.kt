package ai.sakana.aura.gallery.data.deduplication

import android.Manifest
import android.app.RecoverableSecurityException
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class DuplicateDeleteResult(
    val deletedCount: Int = 0,
    val cancelled: Boolean = false,
    val requiresLegacyWritePermission: Boolean = false,
    val failedCount: Int = 0,
) {
    val isComplete: Boolean get() = !cancelled && !requiresLegacyWritePermission && failedCount == 0
}

internal object DuplicateDeletePlatformPolicy {
    const val MAX_DELETE_URIS_PER_REQUEST = 2_000

    fun usesBulkSystemApproval(sdkInt: Int): Boolean = sdkInt >= Build.VERSION_CODES.R
    fun requiresLegacyWritePermission(sdkInt: Int): Boolean = sdkInt < Build.VERSION_CODES.Q

    fun chunkDeleteUriStrings(contentUris: List<String>): List<List<String>> =
        contentUris.distinct().chunked(MAX_DELETE_URIS_PER_REQUEST)

    /** Only a successful query confirming absence counts as a deletion. */
    fun wasDeleted(stillExists: Boolean?): Boolean = stillExists == false
}

/** Deletes only MediaStore-backed duplicate candidates and always goes through platform consent. */
internal class MediaStoreDuplicateDeleteManager(private val context: Context) {
    suspend fun delete(
        contentUris: List<String>,
        requestSystemApproval: suspend (IntentSender) -> Boolean,
    ): DuplicateDeleteResult = withContext(Dispatchers.IO) {
        val uris = contentUris.distinct().map(Uri::parse)
        if (uris.isEmpty()) return@withContext DuplicateDeleteResult()
        require(uris.all { it.scheme == "content" && it.authority == MediaStore.AUTHORITY }) {
            "Optimize can permanently delete only media files managed by Android MediaStore."
        }

        if (DuplicateDeletePlatformPolicy.requiresLegacyWritePermission(Build.VERSION.SDK_INT) &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            return@withContext DuplicateDeleteResult(requiresLegacyWritePermission = true)
        }

        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> deleteWithBulkSystemApproval(uris, requestSystemApproval)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                var deleted = 0
                var failed = 0
                for (uri in uris) {
                    when (deleteOneWithRecoverableApproval(uri, requestSystemApproval)) {
                        DeleteOneResult.DELETED -> deleted++
                        DeleteOneResult.CANCELLED -> return@withContext DuplicateDeleteResult(deletedCount = deleted, cancelled = true, failedCount = failed)
                        DeleteOneResult.NOT_FOUND -> Unit
                        DeleteOneResult.FAILED -> failed++
                    }
                }
                DuplicateDeleteResult(deletedCount = deleted, failedCount = failed)
            }
            else -> {
                var deleted = 0
                var failed = 0
                for (uri in uris) {
                    try {
                        val count = context.contentResolver.delete(uri, null, null)
                        if (count > 0) deleted += count else failed++
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        failed++
                    }
                }
                DuplicateDeleteResult(deletedCount = deleted, failedCount = failed)
            }
        }
    }

    /**
     * Android 11+ deletion counts are estimates: provider updates may not be visible immediately
     * after system approval. Callers should refresh MediaStore for the authoritative state.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun deleteWithBulkSystemApproval(
        uris: List<Uri>,
        requestSystemApproval: suspend (IntentSender) -> Boolean,
    ): DuplicateDeleteResult {
        var deleted = 0
        for (batchStrings in DuplicateDeletePlatformPolicy.chunkDeleteUriStrings(uris.map(Uri::toString))) {
            val batch = batchStrings.map(Uri::parse)
            val request = MediaStore.createDeleteRequest(context.contentResolver, batch)
            if (!requestSystemApproval(request.intentSender)) {
                return DuplicateDeleteResult(deletedCount = deleted, cancelled = true)
            }
            deleted += batch.count { DuplicateDeletePlatformPolicy.wasDeleted(stillExists(it)) }
        }
        return DuplicateDeleteResult(deletedCount = deleted)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun deleteOneWithRecoverableApproval(
        uri: Uri,
        requestSystemApproval: suspend (IntentSender) -> Boolean,
    ): DeleteOneResult {
        return try {
            deleteOnce(uri)
        } catch (recoverable: RecoverableSecurityException) {
            if (!requestSystemApproval(recoverable.userAction.actionIntent.intentSender)) {
                return DeleteOneResult.CANCELLED
            }
            try {
                deleteOnce(uri)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                DeleteOneResult.FAILED
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            DeleteOneResult.FAILED
        }
    }

    private fun deleteOnce(uri: Uri): DeleteOneResult =
        if (context.contentResolver.delete(uri, null, null) > 0) {
            DeleteOneResult.DELETED
        } else {
            DeleteOneResult.NOT_FOUND
        }
    }

    private fun stillExists(uri: Uri): Boolean? = runCatching {
        context.contentResolver.query(uri, arrayOf("_id"), null, null, null)?.use { it.moveToFirst() }
    }.getOrNull()

    private enum class DeleteOneResult { DELETED, NOT_FOUND, CANCELLED, FAILED }
}
