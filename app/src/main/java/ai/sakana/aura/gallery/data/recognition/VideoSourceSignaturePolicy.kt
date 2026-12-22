package ai.sakana.aura.gallery.data.recognition

import android.content.Context
import android.net.Uri

/**
 * MediaStore can classify TypeScript source files as video/mp2t. Require the MPEG-TS sync-byte
 * cadence before accepting transport-stream MIME types or .ts/.m2ts names as actual videos.
 */
internal object VideoSourceSignaturePolicy {
    private const val HEADER_BYTES = 473

    fun requiresMpegTransportStreamValidation(mimeType: String?, displayName: String?): Boolean {
        val normalizedMimeType = mimeType.orEmpty().substringBefore(';').trim().lowercase()
        val normalizedName = displayName.orEmpty().trim().lowercase()
        return normalizedMimeType == "video/mp2t" ||
            normalizedName.endsWith(".ts") ||
            normalizedName.endsWith(".m2ts")
    }

    fun hasValidMpegTransportStream(context: Context, uri: Uri): Boolean {
        return try {
            val prefix = ByteArray(HEADER_BYTES)
            val bytesRead = context.contentResolver.openInputStream(uri)?.use { input ->
                var total = 0
                while (total < prefix.size) {
                    val count = input.read(prefix, total, prefix.size - total)
                    if (count <= 0) break
                    total += count
                }
                total
            } ?: 0
            hasMpegTransportStreamSync(prefix.copyOf(bytesRead))
        } catch (_: Exception) {
            false
        }
    }

    internal fun hasMpegTransportStreamSync(prefix: ByteArray): Boolean {
        // MPEG-TS uses 188-byte packets; M2TS adds a 4-byte prefix (192-byte stride), and
        // some broadcast streams use 204-byte packets. Three consecutive sync bytes avoid
        // mistaking arbitrary text/binary data for a transport stream.
        for (packetSize in intArrayOf(188, 192, 204)) {
            val maxOffset = minOf(64, prefix.size - (packetSize * 2) - 1)
            if (maxOffset < 0) continue
            for (offset in 0..maxOffset) {
                if (prefix[offset] == SYNC_BYTE &&
                    prefix[offset + packetSize] == SYNC_BYTE &&
                    prefix[offset + packetSize * 2] == SYNC_BYTE
                ) return true
            }
        }
        return false
    }

    private const val SYNC_BYTE: Byte = 0x47
}
