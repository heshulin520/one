package dev.instrument.assistant.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.min

object CoverArtwork {
    fun square(source: Bitmap): Bitmap {
        val side = min(source.width, source.height)
        val x = (source.width - side) / 2
        val y = (source.height - side) / 2
        return Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawBitmap(source, Rect(x, y, x + side, y + side),
                RectF(0f, 0f, 512f, 512f), Paint(Paint.FILTER_BITMAP_FLAG))
        }
    }

    fun background(cover: Bitmap): Bitmap {
        val width = 96
        val height = 36
        val small = Bitmap.createScaledBitmap(cover, width, height, true)
        var pixels = IntArray(width * height)
        small.getPixels(pixels, 0, width, 0, 0, width, height)
        small.recycle()
        // Three separable passes on a tiny image; never blur on every draw.
        repeat(3) {
            pixels = blur(pixels, width, height, true)
            pixels = blur(pixels, width, height, false)
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    private fun blur(source: IntArray, width: Int, height: Int, horizontal: Boolean): IntArray {
        return IntArray(source.size) { index ->
            val x = index % width
            val y = index / width
            var r = 0; var g = 0; var b = 0
            for (offset in -4..4) {
                val nx = if (horizontal) (x + offset).coerceIn(0, width - 1) else x
                val ny = if (horizontal) y else (y + offset).coerceIn(0, height - 1)
                val pixel = source[ny * width + nx]
                r += (pixel ushr 16) and 255
                g += (pixel ushr 8) and 255
                b += pixel and 255
            }
            (255 shl 24) or ((r / 9) shl 16) or ((g / 9) shl 8) or (b / 9)
        }
    }
}
