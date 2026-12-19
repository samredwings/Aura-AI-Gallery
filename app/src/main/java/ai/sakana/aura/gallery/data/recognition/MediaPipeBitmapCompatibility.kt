package ai.sakana.aura.gallery.data.recognition

import android.graphics.Bitmap

/** MediaPipe takes ownership of its BitmapImageContainer and recycles it when MPImage.close() runs. */
internal fun Bitmap.toMediaPipeCompatibleBitmap(): Bitmap {
    check(!isRecycled) { "Cannot prepare a recycled bitmap for MediaPipe." }
    return copy(Bitmap.Config.ARGB_8888, false)
        ?: throw IllegalStateException("The decoded frame could not be copied to ARGB_8888 for MediaPipe.")
}

/** Releases the MediaPipe-owned copy while leaving the caller-owned input untouched. */
internal inline fun <T> Bitmap.withMediaPipeCompatibleBitmap(block: (Bitmap) -> T): T {
    val compatible = toMediaPipeCompatibleBitmap()
    return try {
        block(compatible)
    } finally {
        if (!compatible.isRecycled) compatible.recycle()
    }
}
