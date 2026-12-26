package dev.cockpit.launcher

import android.graphics.Bitmap
import kotlin.math.roundToInt

internal object WallpaperBlur {
    private const val MAX_EDGE = 384

    fun create(source: Bitmap): Bitmap {
        require(!source.isRecycled)
        val scale = minOf(1f, MAX_EDGE.toFloat() / maxOf(source.width, source.height))
        val width = (source.width * scale).roundToInt().coerceAtLeast(1)
        val height = (source.height * scale).roundToInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(source, width, height, true)
        try {
            val pixels = IntArray(width * height)
            small.getPixels(pixels, 0, width, 0, 0, width, height)
            return Bitmap.createBitmap(blurArgb(pixels, width, height, 4, 3),
                width, height, Bitmap.Config.ARGB_8888)
        } finally {
            if (small !== source) small.recycle()
        }
    }

    fun blurArgb(pixels: IntArray, width: Int, height: Int, radius: Int, passes: Int): IntArray {
        require(width > 0 && height > 0 && width.toLong() * height == pixels.size.toLong())
        require(radius in 1..32 && passes in 1..4)
        var input = pixels.map { color ->
            val alpha = color ushr 24
            (alpha shl 24) or
                ((((color ushr 16) and 255) * alpha / 255) shl 16) or
                ((((color ushr 8) and 255) * alpha / 255) shl 8) or
                ((color and 255) * alpha / 255)
        }.toIntArray()
        var output = IntArray(input.size)
        repeat(passes) {
            boxPass(input, output, width, height, radius, horizontal = true)
            val swap = input; input = output; output = swap
            boxPass(input, output, width, height, radius, horizontal = false)
            val secondSwap = input; input = output; output = secondSwap
        }
        // Filtering premultiplied colors prevents invisible RGB from creating colored halos.
        return IntArray(input.size) { index ->
            val color = input[index]
            val alpha = color ushr 24
            if (alpha == 0) 0 else (alpha shl 24) or
                (minOf(255, ((color ushr 16) and 255) * 255 / alpha) shl 16) or
                (minOf(255, ((color ushr 8) and 255) * 255 / alpha) shl 8) or
                minOf(255, (color and 255) * 255 / alpha)
        }
    }

    private fun boxPass(input: IntArray, output: IntArray, width: Int, height: Int,
        radius: Int, horizontal: Boolean) {
        val length = if (horizontal) width else height
        val lines = if (horizontal) height else width
        val stride = if (horizontal) 1 else width
        val window = radius * 2 + 1
        repeat(lines) { line ->
            val start = if (horizontal) line * width else line
            var alpha = 0; var red = 0; var green = 0; var blue = 0
            fun add(color: Int, direction: Int) {
                alpha += (color ushr 24) * direction
                red += ((color ushr 16) and 255) * direction
                green += ((color ushr 8) and 255) * direction
                blue += (color and 255) * direction
            }
            for (position in -radius..radius) {
                add(input[start + position.coerceIn(0, length - 1) * stride], 1)
            }
            repeat(length) { position ->
                output[start + position * stride] = ((alpha / window) shl 24) or
                    ((red / window) shl 16) or ((green / window) shl 8) or (blue / window)
                add(input[start + (position - radius).coerceIn(0, length - 1) * stride], -1)
                add(input[start + (position + radius + 1).coerceIn(0, length - 1) * stride], 1)
            }
        }
    }
}
