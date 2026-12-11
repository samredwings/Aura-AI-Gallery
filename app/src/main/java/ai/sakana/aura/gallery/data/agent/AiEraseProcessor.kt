package ai.sakana.aura.gallery.data.agent

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Runs LaMa locally over a context crop around the user's mask, then composites only masked pixels. */
object AiEraseProcessor {
    private const val INPUT_SIZE = 512

    fun erase(original: Bitmap, mask: Bitmap, modelFile: File): Bitmap {
        validateMaskDimensions(original.width, original.height, mask.width, mask.height)
        val bounds = maskBounds(mask)
            ?: error("Paint over an object or use Detect Text to choose an erase region.")
        require(modelFile.isFile && modelFile.length() >= 80_000_000L) {
            "Download the local LaMa inpainting model first."
        }

        val contextPadding = max(96, max(bounds.width(), bounds.height()) / 2)
        val left = (bounds.left - contextPadding).coerceAtLeast(0)
        val top = (bounds.top - contextPadding).coerceAtLeast(0)
        val right = (bounds.right + contextPadding).coerceAtMost(original.width)
        val bottom = (bounds.bottom + contextPadding).coerceAtMost(original.height)
        val width = right - left
        val height = bottom - top
        require(width > 0 && height > 0) { "The erase mask is empty." }

        val bitmaps = OwnedResourceScope<Bitmap> { bitmap ->
            if (!bitmap.isRecycled) bitmap.recycle()
        }
        try {
            // Bitmap.createBitmap/createScaledBitmap may return their input unchanged.
            // The original preview and caller-owned mask must never enter this cleanup scope.
            fun ownIntermediate(bitmap: Bitmap): Bitmap {
                if (bitmap !== original && bitmap !== mask) bitmaps.own(bitmap)
                return bitmap
            }

            val imageCrop = ownIntermediate(Bitmap.createBitmap(original, left, top, width, height))
            val maskCrop = ownIntermediate(Bitmap.createBitmap(mask, left, top, width, height))
            val scaledImage = ownIntermediate(Bitmap.createScaledBitmap(imageCrop, INPUT_SIZE, INPUT_SIZE, true))
            val scaledMask = ownIntermediate(Bitmap.createScaledBitmap(maskCrop, INPUT_SIZE, INPUT_SIZE, true))

            val pixelCount = INPUT_SIZE * INPUT_SIZE
            val pixels = IntArray(pixelCount)
            scaledImage.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
            val imageValues = FloatArray(pixelCount * 3)
            val maskValues = FloatArray(pixelCount)
            pixels.forEachIndexed { index, pixel ->
                imageValues[index] = Color.red(pixel) / 255f
                imageValues[pixelCount + index] = Color.green(pixel) / 255f
                imageValues[(pixelCount * 2) + index] = Color.blue(pixel) / 255f
            }
            scaledMask.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
            pixels.forEachIndexed { index, pixel ->
                maskValues[index] = if (Color.alpha(pixel) > 12) 1f else 0f
            }

            val environment = OrtEnvironment.getEnvironment()
            val sessionOptions = OrtSession.SessionOptions().apply { setIntraOpNumThreads(2) }
            val session = try {
                environment.createSession(modelFile.absolutePath, sessionOptions)
            } finally {
                sessionOptions.close()
            }
            val outputPixels = try {
                OnnxTensor.createTensor(
                    environment,
                    FloatBuffer.wrap(imageValues),
                    longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong()),
                ).use { imageInput ->
                    OnnxTensor.createTensor(
                        environment,
                        FloatBuffer.wrap(maskValues),
                        longArrayOf(1, 1, INPUT_SIZE.toLong(), INPUT_SIZE.toLong()),
                    ).use { maskInput ->
                        session.run(mapOf("image" to imageInput, "mask" to maskInput)).use { result ->
                            val output = result.get(0) as? OnnxTensor
                                ?: error("LaMa returned no image tensor.")
                            val values = flatten(output.value)
                            require(values.size == pixelCount * 3) {
                                "The inpainting model returned an unexpected image shape."
                            }
                            require(values.all { it.isFinite() }) {
                                "The inpainting model returned non-finite pixel values."
                            }
                            IntArray(pixelCount) { index ->
                                val red = values[index].roundToInt().coerceIn(0, 255)
                                val green = values[pixelCount + index].roundToInt().coerceIn(0, 255)
                                val blue = values[(pixelCount * 2) + index].roundToInt().coerceIn(0, 255)
                                Color.rgb(red, green, blue)
                            }
                        }
                    }
                }
            } finally {
                session.close()
            }

            val generatedCrop = ownIntermediate(
                Bitmap.createBitmap(outputPixels, INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888),
            )
            val fillAtSourceSize = ownIntermediate(
                Bitmap.createScaledBitmap(generatedCrop, width, height, true),
            )
            val compositeCrop = ownIntermediate(
                Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888),
            )

            // Composite one row at a time; full-crop IntArrays add roughly 12 bytes per pixel.
            val originalRow = IntArray(width)
            val generatedRow = IntArray(width)
            val maskRow = IntArray(width)
            for (row in 0 until height) {
                imageCrop.getPixels(originalRow, 0, width, 0, row, width, 1)
                fillAtSourceSize.getPixels(generatedRow, 0, width, 0, row, width, 1)
                maskCrop.getPixels(maskRow, 0, width, 0, row, width, 1)
                val composedRow = compositeMaskedPixels(originalRow, generatedRow, maskRow)
                compositeCrop.setPixels(composedRow, 0, width, 0, row, width, 1)
            }

            val output = bitmaps.own(
                original.copy(Bitmap.Config.ARGB_8888, true)
                    ?: error("Aura couldn't allocate a new image for the edited copy."),
            )
            Canvas(output).drawBitmap(
                compositeCrop,
                left.toFloat(),
                top.toFloat(),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
            )
            return bitmaps.transfer(output)
        } finally {
            bitmaps.close()
        }
    }

    internal fun validateMaskDimensions(
        originalWidth: Int,
        originalHeight: Int,
        maskWidth: Int,
        maskHeight: Int,
    ) {
        require(originalWidth == maskWidth && originalHeight == maskHeight) {
            "The erase mask must match the source image dimensions."
        }
    }

    internal fun validateMaskPixels(maskPixels: IntArray) {
        require(maskPixels.any { ((it ushr 24) and 0xFF) > 12 }) {
            "Paint over an object or use Detect Text to choose an erase region."
        }
    }

    /**
     * Blends generated pixels into the original only where the mask has visible alpha.
     * The array-based core keeps mask behavior testable without the ONNX runtime or Android UI.
     */
    internal fun compositeMaskedPixels(
        originalPixels: IntArray,
        generatedPixels: IntArray,
        maskPixels: IntArray,
    ): IntArray {
        require(originalPixels.size == generatedPixels.size && originalPixels.size == maskPixels.size) {
            "Original, generated and mask pixel buffers must have matching sizes."
        }
        return IntArray(originalPixels.size) { index ->
            val original = originalPixels[index]
            val generated = generatedPixels[index]
            val rawAlpha = (maskPixels[index] ushr 24) and 0xFF
            val alpha = if (rawAlpha > 12) rawAlpha / 255f else 0f
            if (alpha == 0f) {
                original
            } else {
                fun blend(source: Int, target: Int): Int =
                    (source * (1f - alpha) + target * alpha).roundToInt().coerceIn(0, 255)
                val outAlpha = blend((original ushr 24) and 0xFF, (generated ushr 24) and 0xFF)
                val outRed = blend((original ushr 16) and 0xFF, (generated ushr 16) and 0xFF)
                val outGreen = blend((original ushr 8) and 0xFF, (generated ushr 8) and 0xFF)
                val outBlue = blend(original and 0xFF, generated and 0xFF)
                (outAlpha shl 24) or (outRed shl 16) or (outGreen shl 8) or outBlue
            }
        }
    }

    private fun maskBounds(mask: Bitmap): android.graphics.Rect? {
        // A full-frame ARGB IntArray adds about 64 MiB for a 4096 x 4096 preview.
        // Scan one row at a time to avoid that extra allocation.
        val rowPixels = IntArray(mask.width)
        var left = mask.width
        var top = mask.height
        var right = -1
        var bottom = -1

        for (y in 0 until mask.height) {
            mask.getPixels(rowPixels, 0, mask.width, 0, y, mask.width, 1)
            for (x in rowPixels.indices) {
                if (Color.alpha(rowPixels[x]) > 12) {
                    left = min(left, x)
                    top = min(top, y)
                    right = max(right, x)
                    bottom = max(bottom, y)
                }
            }
        }
        if (right < left || bottom < top) return null
        return android.graphics.Rect(
            (left - 1).coerceAtLeast(0),
            (top - 1).coerceAtLeast(0),
            (right + 2).coerceAtMost(mask.width),
            (bottom + 2).coerceAtMost(mask.height),
        )
    }

    private fun flatten(value: Any?): FloatArray = when (value) {
        is FloatArray -> value
        is Array<*> -> value.flatMap { flatten(it).asList() }.toFloatArray()
        else -> error("Unsupported LaMa output: ${value?.javaClass?.name ?: "null"}")
    }
}
