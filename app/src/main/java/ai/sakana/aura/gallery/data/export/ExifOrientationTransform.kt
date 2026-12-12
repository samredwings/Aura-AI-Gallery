package ai.sakana.aura.gallery.data.export

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface

/** Converts the eight standard EXIF orientation states into a source-pixel transform. */
internal object ExifOrientationTransform {
    fun matrixValues(orientation: Int, width: Int, height: Int): FloatArray? {
        require(width > 0 && height > 0) { "Bitmap dimensions must be positive." }
        val w = width.toFloat()
        val h = height.toFloat()
        return when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL ->
                floatArrayOf(-1f, 0f, w, 0f, 1f, 0f, 0f, 0f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 ->
                floatArrayOf(-1f, 0f, w, 0f, -1f, h, 0f, 0f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL ->
                floatArrayOf(1f, 0f, 0f, 0f, -1f, h, 0f, 0f, 1f)
            ExifInterface.ORIENTATION_TRANSPOSE ->
                floatArrayOf(0f, 1f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
            ExifInterface.ORIENTATION_ROTATE_90 ->
                floatArrayOf(0f, -1f, h, 1f, 0f, 0f, 0f, 0f, 1f)
            ExifInterface.ORIENTATION_TRANSVERSE ->
                floatArrayOf(0f, -1f, h, -1f, 0f, w, 0f, 0f, 1f)
            ExifInterface.ORIENTATION_ROTATE_270 ->
                floatArrayOf(0f, 1f, 0f, -1f, 0f, w, 0f, 0f, 1f)
            else -> null
        }
    }

    /**
     * Applies orientation while taking ownership of [source]. The original is recycled after a
     * transformed copy is created, and also when transformation throws; a no-op orientation
     * returns the original unchanged so ownership remains with the caller.
     */
    fun applyAndRecycleSource(source: Bitmap, orientation: Int): Bitmap {
        if (matrixValues(orientation, source.width, source.height) == null) return source
        return try {
            apply(source, orientation)
        } finally {
            if (!source.isRecycled) source.recycle()
        }
    }

    /** Returns [source] unchanged for normal/undefined orientation, otherwise a transformed copy. */
    fun apply(source: Bitmap, orientation: Int): Bitmap {
        val values = matrixValues(orientation, source.width, source.height) ?: return source
        val matrix = Matrix().apply { setValues(values) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }
}
