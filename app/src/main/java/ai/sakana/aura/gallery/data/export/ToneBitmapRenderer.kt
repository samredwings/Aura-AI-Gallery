package ai.sakana.aura.gallery.data.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint

/**
 * Applies the editor color matrix to a new bitmap.
 * The source is read-only and is never recycled or mutated by this operation.
 */
internal object ToneBitmapRenderer {
    fun renderCopy(source: Bitmap, matrixValues: FloatArray): Bitmap {
        require(matrixValues.size == 20) { "A color matrix must contain exactly 20 values." }
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        try {
            Canvas(output).drawBitmap(
                source,
                0f,
                0f,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = ColorMatrixColorFilter(ColorMatrix(matrixValues))
                },
            )
            return output
        } catch (error: Throwable) {
            if (!output.isRecycled) output.recycle()
            throw error
        }
    }
}
