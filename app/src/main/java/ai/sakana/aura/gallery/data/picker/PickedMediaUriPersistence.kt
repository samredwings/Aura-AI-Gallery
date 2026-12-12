package ai.sakana.aura.gallery.data.picker

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

internal data class PickedMediaUriResult(
    val uri: Uri,
    val sizeBytes: Long,
    val copiedToPrivateStorage: Boolean,
)

/**
 * Photo-picker providers do not all expose persistable URI grants. Never save a temporary URI
 * as a long-lived gallery row: keep a persisted read grant, or copy the selected bytes into
 * Aura's private files directory before returning the media item to Room.
 */
@Singleton
class PickedMediaUriPersistence @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    internal fun ensureReadable(uri: Uri, metadata: PickedMediaMetadata): PickedMediaUriResult {
        val resolver = context.contentResolver
        val alreadyPersisted = resolver.persistedUriPermissions.any {
            it.uri == uri && it.isReadPermission
        }
        if (alreadyPersisted) {
            return PickedMediaUriResult(uri, metadata.sizeBytes, copiedToPrivateStorage = false)
        }

        try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // The provider did not offer a persistable grant; retain a private copy instead.
        } catch (_: UnsupportedOperationException) {
            // Some document providers do not implement persistable grants.
        }
        val persistedAfterRequest = resolver.persistedUriPermissions.any {
            it.uri == uri && it.isReadPermission
        }
        if (persistedAfterRequest) {
            return PickedMediaUriResult(uri, metadata.sizeBytes, copiedToPrivateStorage = false)
        }

        val copy = copyToPrivateStorage(uri, metadata)
        return PickedMediaUriResult(Uri.fromFile(copy), copy.length(), copiedToPrivateStorage = true)
    }

    private fun copyToPrivateStorage(uri: Uri, metadata: PickedMediaMetadata): File {
        val directory = File(context.filesDir, PICKED_MEDIA_DIRECTORY)
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Aura could not prepare private storage for the selected media.")
        }

        val cacheIdentity = listOf(
            uri.toString(),
            metadata.sizeBytes.toString(),
            metadata.dateModifiedEpochMillis.toString(),
        ).joinToString("|")
        val uriDigest = MessageDigest.getInstance("SHA-256")
            .digest(cacheIdentity.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
        val extension = fileExtension(metadata)
        val destination = File(directory, "$uriDigest.$extension")
        val expectedSize = metadata.sizeBytes.coerceAtLeast(0L)
        if (destination.isFile && destination.length() > 0L &&
            (expectedSize == 0L || destination.length() == expectedSize)
        ) {
            return destination
        }

        val temporary = File(directory, ".$uriDigest.tmp")
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IOException("The selected media provider no longer allows Aura to read this item.")
            input.use { source -> temporary.outputStream().buffered().use { sink -> source.copyTo(sink) } }
            if (!temporary.isFile || temporary.length() <= 0L) {
                throw IOException("The selected media provider returned an empty file.")
            }
            if (expectedSize > 0L && temporary.length() != expectedSize) {
                throw IOException("The selected media copy was incomplete (${temporary.length()} of $expectedSize bytes).")
            }
            Files.move(temporary.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
            return destination
        } catch (error: Exception) {
            temporary.delete()
            if (error is IOException) throw error
            throw IOException("Aura could not keep a readable copy of the selected media.", error)
        }
    }

    private fun fileExtension(metadata: PickedMediaMetadata): String {
        val fromMime = metadata.mimeType?.let(MimeTypeMap.getSingleton()::getExtensionFromMimeType)
        val fromName = metadata.displayName?.substringAfterLast('.', missingDelimiterValue = "")
        return (fromMime ?: fromName)
            ?.lowercase()
            ?.takeIf { it.matches(EXTENSION_PATTERN) }
            ?: "bin"
    }

    private companion object {
        const val PICKED_MEDIA_DIRECTORY = "picked-media"
        val EXTENSION_PATTERN = Regex("[a-z0-9]{1,10}")
    }
}
