package ai.sakana.aura.gallery.data.export

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import ai.sakana.aura.gallery.data.local.MediaVersionEntity
import ai.sakana.aura.gallery.domain.model.MediaItem
import java.util.UUID

/** Copies a prior photo derivative to a fresh MediaStore row; neither input is ever modified. */
internal object MediaVersionRestorer {
    const val DESTINATION = "Pictures/Aura AI Edits"
    private const val COPY_BUFFER_BYTES = 64 * 1024

    fun restoreToNewCopy(
        context: Context,
        sourceItem: MediaItem,
        version: MediaVersionEntity,
        allowAncestorVersion: Boolean = false,
        onProgress: (Int) -> Unit = {},
    ): Uri {
        require(!sourceItem.isVideo) { "Version restore is available for photos only." }
        require(allowAncestorVersion || sourceItem.contentUri == version.sourceContentUri) {
            "The selected version belongs to a different original photo."
        }
        require(sourceItem.contentUri != version.versionContentUri) {
            "The selected version cannot replace the original photo."
        }

        val resolver = context.contentResolver
        val originalUri = Uri.parse(sourceItem.contentUri)
        val versionUri = Uri.parse(version.versionContentUri)
        val mimeType = resolver.getType(versionUri)
            ?: sourceItem.mimeType
            ?: error("The selected version's image format could not be determined.")
        require(mimeType.startsWith("image/")) {
            "The selected version is not a supported image."
        }
        val extension = MimeTypeMap.getSingleton()
            .getExtensionFromMimeType(mimeType)
            ?.takeIf { it.matches(Regex("[A-Za-z0-9]{1,10}")) }
            ?: "jpg"
        val displayName = "Aura_Restored_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.$extension"
        val sink = ProtectedPendingSink(
            delegate = ResolverPendingSink(resolver),
            protectedUris = setOf(originalUri.toString(), versionUri.toString()),
        )

        val restoredUri = AtomicMediaWriter.write(
            sink = sink,
            displayName = displayName,
            mimeType = mimeType,
            relativePath = DESTINATION,
            writer = { output ->
                val input = resolver.openInputStream(versionUri)
                    ?: error("The selected version could not be opened.")
                input.use { stream ->
                    val copiedBytes = stream.copyTo(output, COPY_BUFFER_BYTES)
                    check(copiedBytes > 0L) { "The selected version is empty and cannot be restored." }
                }
            },
            onProgress = onProgress,
            sourceHandle = originalUri.toString(),
        )
        check(restoredUri != originalUri.toString() && restoredUri != versionUri.toString()) {
            "The restored copy must be a separate media item."
        }
        return Uri.parse(restoredUri)
    }

    /** Refuses a broken/test sink that returns either protected input as its pending output handle. */
    private class ProtectedPendingSink(
        private val delegate: PendingMediaSink,
        private val protectedUris: Set<String>,
    ) : PendingMediaSink {
        override fun createPending(displayName: String, mimeType: String, relativePath: String): String? {
            val handle = delegate.createPending(displayName, mimeType, relativePath) ?: return null
            check(handle !in protectedUris) {
                "The restored copy must use a new storage item; existing media cannot be overwritten."
            }
            return handle
        }

        override fun openOutput(handle: String) = delegate.openOutput(handle)

        override fun finalize(handle: String) = delegate.finalize(handle)

        override fun discard(handle: String) = delegate.discard(handle)
    }
}
