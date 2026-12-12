package ai.sakana.aura.gallery.data.recognition

import android.graphics.Bitmap

/** MediaPipe's Android image packet requires ARGB_8888 even when decoders return RGB_565/HARDWARE. */
internal fun Bitmap.toMediaPipeCompatibleBitmap(): Bitmap {
    check(!isRecycled) { "Cannot prepare a recycled bitmap for MediaPipe." }
    if (config == Bitmap.Config.ARGB_8888) return this
    return copy(Bitmap.Config.ARGB_8888, false)
        ?: throw IllegalStateException("The decoded frame could not be converted to ARGB_8888 for MediaPipe.")
}

/** Releases temporary conversion allocations while leaving caller-owned input untouched. */
internal inline fun <T> Bitmap.withMediaPipeCompatibleBitmap(block: (Bitmap) -> T): T {
    val compatible = toMediaPipeCompatibleBitmap()
    return try {
        block(compatible)
    } finally {
        if (compatible !== this && !compatible.isRecycled) compatible.recycle()
    }
}
