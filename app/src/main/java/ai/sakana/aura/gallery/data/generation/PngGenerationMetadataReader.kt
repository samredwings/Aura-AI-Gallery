package ai.sakana.aura.gallery.data.generation

import ai.sakana.aura.gallery.domain.generation.GenerationMetadataParser
import ai.sakana.aura.gallery.domain.generation.ParsedGenerationMetadata
import java.io.DataInputStream
import java.io.InputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

/** Reads only bounded PNG tEXt/iTXt chunks that precede image data. */
class PngGenerationMetadataReader {
    fun read(input: InputStream): ParsedGenerationMetadata? = runCatching {
        val data = DataInputStream(input)
        val signature = ByteArray(PNG_SIGNATURE.size)
        data.readFully(signature)
        if (!signature.contentEquals(PNG_SIGNATURE)) return null

        var scannedBytes = PNG_SIGNATURE.size
        var metadataBytes = 0
        var parameters: String? = null
        var comfyPrompt: String? = null

        repeat(MAX_CHUNKS) {
            val length = data.readInt().toLong() and 0xffff_ffffL
            val typeBytes = ByteArray(4)
            data.readFully(typeBytes)
            scannedBytes += 8
            val type = typeBytes.toString(StandardCharsets.US_ASCII)

            if (type == "IDAT" || type == "IEND") {
                return GenerationMetadataParser.parseComfyUiPrompt(comfyPrompt.orEmpty())
                    ?: GenerationMetadataParser.parseAutomatic1111(parameters.orEmpty())
            }

            if (type == "tEXt" || type == "iTXt") {
                if (length > MAX_TEXT_CHUNK_BYTES || metadataBytes + length > MAX_METADATA_BYTES) return null
                val payload = ByteArray(length.toInt())
                data.readFully(payload)
                metadataBytes += payload.size
                scannedBytes += payload.size + CRC_BYTES
                val entry = if (type == "tEXt") parseText(payload, LATIN1) else parseInternationalText(payload)
                when (entry?.first?.lowercase()) {
                    "parameters" -> parameters = entry.second.take(GenerationMetadataParser.MAX_METADATA_CHARS)
                    "prompt" -> comfyPrompt = entry.second.take(GenerationMetadataParser.MAX_METADATA_CHARS)
                }
                data.skipFully(CRC_BYTES.toLong())
            } else {
                if (length > MAX_SCANNED_BYTES || scannedBytes + length + CRC_BYTES > MAX_SCANNED_BYTES) return null
                data.skipFully(length)
                data.skipFully(CRC_BYTES.toLong())
                scannedBytes += length.toInt() + CRC_BYTES
            }
        }
        GenerationMetadataParser.parseComfyUiPrompt(comfyPrompt.orEmpty())
            ?: GenerationMetadataParser.parseAutomatic1111(parameters.orEmpty())
    }.getOrNull()

    private fun parseText(payload: ByteArray, charset: Charset): Pair<String, String>? {
        val separator = indexOfNull(payload, 0)
        if (separator <= 0 || separator == payload.lastIndex) return null
        return payload.copyOfRange(0, separator).toString(charset) to
            payload.copyOfRange(separator + 1, payload.size).toString(charset)
    }

    private fun parseInternationalText(payload: ByteArray): Pair<String, String>? {
        val keywordEnd = indexOfNull(payload, 0)
        if (keywordEnd <= 0 || keywordEnd + 2 >= payload.size) return null
        val compressionFlag = payload[keywordEnd + 1].toInt()
        val compressionMethod = payload[keywordEnd + 2].toInt()
        if (compressionFlag != 0 || compressionMethod != 0) return null
        var cursor = keywordEnd + 3
        repeat(2) {
            val end = indexOfNull(payload, cursor)
            if (end < 0) return null
            cursor = end + 1
        }
        if (cursor > payload.size) return null
        return payload.copyOfRange(0, keywordEnd).toString(StandardCharsets.ISO_8859_1) to
            payload.copyOfRange(cursor, payload.size).toString(StandardCharsets.UTF_8)
    }

    private fun indexOfNull(bytes: ByteArray, start: Int): Int {
        for (index in start.coerceAtLeast(0) until bytes.size) if (bytes[index].toInt() == 0) return index
        return -1
    }

    private fun DataInputStream.skipFully(count: Long) {
        var remaining = count
        while (remaining > 0) {
            val skipped = skip(remaining)
            if (skipped <= 0L) {
                if (read() == -1) throw java.io.EOFException()
                remaining--
            } else remaining -= skipped
        }
    }

    private companion object {
        val PNG_SIGNATURE = byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10)
        val LATIN1 = Charset.forName("ISO-8859-1")
        const val MAX_CHUNKS = 256
        const val MAX_TEXT_CHUNK_BYTES = 1_048_576L
        const val MAX_METADATA_BYTES = 1_048_576L
        const val MAX_SCANNED_BYTES = 4 * 1_048_576L
        const val CRC_BYTES = 4
    }
}
