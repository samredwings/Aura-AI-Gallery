package ai.sakana.aura.gallery.data.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import ai.sakana.aura.gallery.domain.editing.EditParams
import ai.sakana.aura.gallery.domain.editing.EditorCropRules
import ai.sakana.aura.gallery.domain.editing.NormalizedCropRect
import ai.sakana.aura.gallery.domain.model.MediaItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Selects a power-of-two BitmapFactory sample that keeps the decoded longest edge bounded. */
internal data class ExportImageFormat(
    val mimeType: String,
    val fileExtension: String,
    val lossless: Boolean,
)

internal object ExportImageFormatPolicy {
    fun forAlpha(hasAlpha: Boolean): ExportImageFormat = if (hasAlpha) {
        ExportImageFormat(mimeType = "image/png", fileExtension = "png", lossless = true)
    } else {
        ExportImageFormat(mimeType = "image/jpeg", fileExtension = "jpg", lossless = false)
    }
}

internal object ImageDecodeSamplePolicy {
    const val MAX_DECODE_DIMENSION = 4_096

    fun inSampleSize(imageWidth: Int, imageHeight: Int): Int {
        require(imageWidth > 0 && imageHeight > 0) {
            "The original photo dimensions could not be read."
        }
        val longestEdge = maxOf(imageWidth, imageHeight).toLong()
        var sampleSize = 1
        while ((longestEdge + sampleSize - 1L) / sampleSize > MAX_DECODE_DIMENSION) {
            sampleSize *= 2
        }
        return sampleSize
    }
}

/** Per-export choices. Defaults reproduce the original behaviour (JPEG 94, Pictures/Aura Edits). */
data class ExportOptions(
    val quality: Int = ExportSettings.DEFAULT_QUALITY,
    val relativePath: String = ExportLocation.DEFAULT,
    val includeEditHistory: Boolean = false,
    val presetName: String? = null,
    val params: EditParams = EditParams(),
    val rotationDegrees: Int = 0,
    val cropAspectRatio: Float? = null,
    val cropNormalizedRect: NormalizedCropRect? = null,
    val stripLocationMetadata: Boolean = true,
) {
    companion object {
        fun from(settings: ExportSettings, presetName: String?, params: EditParams): ExportOptions {
            val s = settings.normalized()
            return ExportOptions(
                quality = s.quality,
                relativePath = s.relativePath,
                includeEditHistory = s.includeEditHistory,
                presetName = presetName,
                params = params,
                stripLocationMetadata = s.stripLocationMetadata,
            )
        }
    }
}

object MediaEditorExporter {
    /** Original entry point, unchanged signature: writes Pictures/Aura Edits at JPEG quality 94. */
    fun saveToneEdit(context: Context, item: MediaItem, matrixValues: FloatArray): Uri =
        saveToneEdit(context, item, matrixValues, ExportOptions(), {}, {})

    /**
     * Writes an edited derivative, preserving transparency with PNG when the decoded source has alpha.
     * The source is never modified. Atomic: the file is hidden
     * (IS_PENDING=1) until fully written, and deleted if anything fails.
     * [onProgress] receives 0..100; [onComplete] receives the final content URI.
     */
    fun saveToneEdit(
        context: Context,
        item: MediaItem,
        matrixValues: FloatArray,
        options: ExportOptions,
        onProgress: (Int) -> Unit,
        onComplete: (Uri) -> Unit,
    ): Uri {
        require(!item.isVideo) { "Video editing is not available in the photo tone editor." }
        val resolver = context.contentResolver
        val source = Uri.parse(item.contentUri)
        onProgress(0)
        val boundsStream = resolver.openInputStream(source) ?: error("The original photo could not be opened.")
        val bounds = boundsStream.use {
            BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { o -> BitmapFactory.decodeStream(it, null, o) }
        }
        val sample = ImageDecodeSamplePolicy.inSampleSize(bounds.outWidth, bounds.outHeight)
        val decodeStream = resolver.openInputStream(source) ?: error("The original photo could not be reopened.")
        val decoded = decodeStream.use { stream ->
            BitmapFactory.decodeStream(stream, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("The original photo format could not be decoded.")
        onProgress(20)

        val intermediates = ArrayList<Bitmap>(3)
        var edited: Bitmap? = null
        try {
            val rotation = EditorCropRules.normalizeRotation(options.rotationDegrees)
            val pixelsWereTransformed = rotation != 0 || options.cropAspectRatio != null || options.cropNormalizedRect != null
            val sourceOrientation = if (pixelsWereTransformed) {
                resolver.openInputStream(source)?.use { exif ->
                    ExifInterface(exif).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL
            } else {
                ExifInterface.ORIENTATION_NORMAL
            }
            val exifCorrected = if (pixelsWereTransformed) {
                ExifOrientationTransform.apply(decoded, sourceOrientation)
            } else {
                decoded
            }
            if (exifCorrected !== decoded) intermediates.add(exifCorrected)
            var working = exifCorrected
            if (rotation != 0) {
                working = Bitmap.createBitmap(
                    working,
                    0,
                    0,
                    working.width,
                    working.height,
                    Matrix().apply { postRotate(rotation.toFloat()) },
                    true,
                ).also(intermediates::add)
            }
            options.cropNormalizedRect?.let { selection ->
                val crop = EditorCropRules.freeformCrop(working.width, working.height, selection)
                    ?: error("The freeform crop selection is invalid or too small.")
                working = Bitmap.createBitmap(working, crop.left, crop.top, crop.width, crop.height)
                    .also(intermediates::add)
            } ?: options.cropAspectRatio?.let { ratio ->
                val crop = EditorCropRules.centerCrop(working.width, working.height, ratio)
                    ?: error("The selected crop ratio is invalid.")
                working = Bitmap.createBitmap(working, crop.left, crop.top, crop.width, crop.height)
                    .also(intermediates::add)
            }

            edited = ToneBitmapRenderer.renderCopy(working, matrixValues)
            onProgress(45)
            val quality = options.quality.coerceIn(ExportSettings.MIN_QUALITY, ExportSettings.MAX_QUALITY)
            val format = ExportImageFormatPolicy.forAlpha(decoded.hasAlpha())
            val path = ExportLocation.sanitize(options.relativePath)
            val fileName = "Aura_Edit_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + "_" + java.util.UUID.randomUUID().toString().take(8) + ".${format.fileExtension}"
            val handle = AtomicMediaWriter.write(
                sink = ResolverPendingSink(resolver),
                displayName = fileName,
                mimeType = format.mimeType,
                relativePath = path,
                writer = { stream ->
                    val compressFormat = if (format.lossless) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                    check(edited.compress(compressFormat, quality, stream)) { "The edited copy could not be encoded." }
                },
                postProcess = { destination -> writeExif(context, source, Uri.parse(destination), options) },
                onProgress = onProgress,
                sourceHandle = source.toString(),
            )
            val result = Uri.parse(handle)
            onComplete(result)
            return result
        } finally {
            decoded.recycle()
            intermediates.distinct().forEach { bitmap -> if (!bitmap.isRecycled) bitmap.recycle() }
            edited?.recycle()
        }
    }

    /** Best-effort: a failure to copy metadata must never lose the exported image itself. */
    private fun writeExif(context: Context, source: Uri, destination: Uri, options: ExportOptions) {
        try {
            val resolver = context.contentResolver
            val original = resolver.openInputStream(source)?.use { ExifInterface(it) }
            resolver.openFileDescriptor(destination, "rw")?.use { pfd ->
                val target = ExifInterface(pfd.fileDescriptor)
                if (original != null) {
                    val pixelsWereTransformed = EditorCropRules.normalizeRotation(options.rotationDegrees) != 0 || options.cropAspectRatio != null || options.cropNormalizedRect != null
                    ExifTagPolicy.copy(
                        read = { tag -> if (pixelsWereTransformed && tag == ExifInterface.TAG_ORIENTATION) null else original.getAttribute(tag) },
                        write = { tag, value -> target.setAttribute(tag, value) },
                        includeLocation = !options.stripLocationMetadata,
                    )
                    if (pixelsWereTransformed) {
                        target.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
                    }
                }
                if (options.includeEditHistory) {
                    target.setAttribute(ExifTagPolicy.USER_COMMENT, EditMetadataJson.build(options.presetName, options.params))
                }
                target.saveAttributes()
            }
        } catch (_: Exception) {
            // Metadata is optional; the pixels are already written.
        }
    }
}
