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
        val fullMaskPixels = IntArray(mask.width * mask.height)
        mask.getPixels(fullMaskPixels, 0, mask.width, 0, 0, mask.width, mask.height)
        validateMaskPixels(fullMaskPixels)
        val bounds = maskBounds(mask, fullMaskPixels)
            ?: error("Paint over an object or use Detect Text to choose an erase region.")
        require(modelFile.isFile && modelFile.length() >= 80_000_000L) { "Download the local LaMa inpainting model first." }
        val contextPadding = max(96, max(bounds.width(), bounds.height()) / 2)
        val left = (bounds.left - contextPadding).coerceAtLeast(0)
        val top = (bounds.top - contextPadding).coerceAtLeast(0)
        val right = (bounds.right + contextPadding).coerceAtMost(original.width)
        val bottom = (bounds.bottom + contextPadding).coerceAtMost(original.height)
        val width = right - left
        val height = bottom - top
        require(width > 0 && height > 0) { "The erase mask is empty." }

        val imageCrop = Bitmap.createBitmap(original, left, top, width, height)
        val maskCrop = Bitmap.createBitmap(mask, left, top, width, height)
        val scaledImage = Bitmap.createScaledBitmap(imageCrop, INPUT_SIZE, INPUT_SIZE, true)
        val scaledMask = Bitmap.createScaledBitmap(maskCrop, INPUT_SIZE, INPUT_SIZE, true)
        try {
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
            val options = OrtSession.SessionOptions().apply { setIntraOpNumThreads(2) }
            val session = environment.createSession(modelFile.absolutePath, options)
            options.close()
            val outputPixels = try {
                val imageTensor = OnnxTensor.createTensor(environment, FloatBuffer.wrap(imageValues), longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong()))
                val maskTensor = OnnxTensor.createTensor(environment, FloatBuffer.wrap(maskValues), longArrayOf(1, 1, INPUT_SIZE.toLong(), INPUT_SIZE.toLong()))
                imageTensor.use { imageInput ->
                    maskTensor.use { maskInput ->
                        session.run(mapOf("image" to imageInput, "mask" to maskInput)).use { result ->
                            val output = result.get(0) as? OnnxTensor ?: error("LaMa returned no image tensor.")
                            val values = flatten(output.value)
                            require(values.size == pixelCount * 3) { "The inpainting model returned an unexpected image shape." }
                            val filled = IntArray(pixelCount)
                            for (i in 0 until pixelCount) {
                                val red = values[i].toInt().coerceIn(0, 255)
                                val green = values[pixelCount + i].toInt().coerceIn(0, 255)
                                val blue = values[(pixelCount * 2) + i].toInt().coerceIn(0, 255)
                                filled[i] = Color.rgb(red, green, blue)
                            }
                            filled
                        }
                    }
                }
            } finally {
                session.close()
            }

            val generatedCrop = Bitmap.createBitmap(outputPixels, INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888)
            val fillAtSourceSize = Bitmap.createScaledBitmap(generatedCrop, width, height, true)
            val originalPixels = IntArray(width * height)
            val generatedPixels = IntArray(width * height)
            val cropMaskPixels = IntArray(width * height)
            imageCrop.getPixels(originalPixels, 0, width, 0, 0, width, height)
            fillAtSourceSize.getPixels(generatedPixels, 0, width, 0, 0, width, height)
            maskCrop.getPixels(cropMaskPixels, 0, width, 0, 0, width, height)
            val compositePixels = compositeMaskedPixels(originalPixels, generatedPixels, cropMaskPixels)
            val compositeCrop = Bitmap.createBitmap(compositePixels, width, height, Bitmap.Config.ARGB_8888)

            val output = original.copy(Bitmap.Config.ARGB_8888, true)
                ?: error("Aura couldn't allocate a new image for the edited copy.")
            Canvas(output).drawBitmap(compositeCrop, left.toFloat(), top.toFloat(), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

            generatedCrop.recycle()
            fillAtSourceSize.recycle()
            compositeCrop.recycle()
            return output
        } finally {
            if (!scaledImage.isRecycled) scaledImage.recycle()
            if (!scaledMask.isRecycled) scaledMask.recycle()
            if (!imageCrop.isRecycled) imageCrop.recycle()
            if (!maskCrop.isRecycled) maskCrop.recycle()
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

    private fun maskBounds(mask: Bitmap, pixels: IntArray): android.graphics.Rect? {
        var left = mask.width
        var top = mask.height
        var right = -1
        var bottom = -1
        var y = 0
        while (y < mask.height) {
            var x = 0
            while (x < mask.width) {
                if (Color.alpha(pixels[y * mask.width + x]) > 12) {
                    left = min(left, x)
                    top = min(top, y)
                    right = max(right, x)
                    bottom = max(bottom, y)
                }
                x++
            }
            y++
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
