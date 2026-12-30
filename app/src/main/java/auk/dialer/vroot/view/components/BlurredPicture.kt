package auk.dialer.vroot.view.components

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.scale
import coil.request.ImageRequest
import coil.size.Size
import coil.transform.Transformation

/** Small enough to blur at once, and smooth once stretched over the screen: only its colours are left. */
private const val BLURRED_SIDE = 64
private const val BLUR_RADIUS = 2
private const val BLUR_PASSES = 3

/** The picture at [uri] blurred the same on every Android: Compose's own blur does nothing before Android 12. */
fun blurredPictureRequest(context: Context, uri: String): ImageRequest =
    ImageRequest.Builder(context)
        .data(uri)
        .size(BLURRED_SIDE)
        .transformations(Blur)
        .build()

private object Blur : Transformation {
    override val cacheKey = "Blur"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val ratio = BLURRED_SIDE.toFloat() / maxOf(input.width, input.height)
        val width = (input.width * ratio).toInt().coerceAtLeast(1)
        val height = (input.height * ratio).toInt().coerceAtLeast(1)
        val pixels = IntArray(width * height)
        input.scale(width, height).getPixels(pixels, 0, width, 0, 0, width, height)
        repeat(BLUR_PASSES) {
            for (row in 0 until height) pixels.averageLine(start = row * width, step = 1, count = width)
            for (column in 0 until width) pixels.averageLine(start = column, step = width, count = height)
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }
}

/** Gives each pixel of a line the average colour of those around it, the ends standing in for what is beyond. */
private fun IntArray.averageLine(start: Int, step: Int, count: Int) {
    val line = IntArray(count) { this[start + it * step] }
    val around = 2 * BLUR_RADIUS + 1
    for (index in 0 until count) {
        var alpha = 0
        var red = 0
        var green = 0
        var blue = 0
        for (offset in -BLUR_RADIUS..BLUR_RADIUS) {
            val color = line[(index + offset).coerceIn(0, count - 1)]
            alpha += color ushr 24
            red += color shr 16 and 0xFF
            green += color shr 8 and 0xFF
            blue += color and 0xFF
        }
        this[start + index * step] = (alpha / around shl 24) or (red / around shl 16) or (green / around shl 8) or (blue / around)
    }
}
