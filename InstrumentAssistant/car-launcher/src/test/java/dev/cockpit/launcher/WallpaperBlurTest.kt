package dev.cockpit.launcher

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WallpaperBlurTest {
    @Test fun opaqueFlatColorIsPreservedWithoutMutatingInput() {
        val pixels = IntArray(35) { Color.rgb(37, 82, 141) }
        val before = pixels.copyOf()
        val blurred = WallpaperBlur.blurArgb(pixels, 7, 5, 4, 3)
        assertArrayEquals(before, blurred)
        assertArrayEquals(before, pixels)
        assertNotSame(pixels, blurred)
    }

    @Test fun slidingWindowMatchesNaiveOracleAtClampedEdges() {
        val random = Random(82026)
        for ((width, height) in listOf(1 to 1, 1 to 9, 9 to 1, 3 to 5, 11 to 7)) {
            val pixels = IntArray(width * height) { random.nextInt() }
            for (radius in listOf(1, 4, 32)) for (passes in listOf(1, 3, 4)) {
                assertArrayEquals("$width x $height / $radius / $passes",
                    naiveBlur(pixels, width, height, radius, passes),
                    WallpaperBlur.blurArgb(pixels, width, height, radius, passes))
            }
        }
    }

    @Test fun hiddenRgbDoesNotCreateColoredHalos() {
        val pixels = intArrayOf(Color.TRANSPARENT, 0x00ff0000, Color.BLUE, 0x0000ff00, 0x00ffffff)
        val result = WallpaperBlur.blurArgb(pixels, 5, 1, 1, 1)
        result.forEach {
            assertEquals(0, Color.red(it))
            assertEquals(0, Color.green(it))
            if (Color.alpha(it) > 0) assertEquals(255, Color.blue(it))
        }
    }

    @Test fun fullyTransparentImageHasNoResidualColor() {
        assertArrayEquals(IntArray(4),
            WallpaperBlur.blurArgb(intArrayOf(0x00ffffff, 0x00ff0000, 0x0000ff00, 0x000000ff),
                2, 2, 4, 3))
    }

    @Test fun bitmapSizeIsBoundedAndSourceRemainsUsable() {
        val source = Bitmap.createBitmap(2560, 960, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.CYAN)
        val output = WallpaperBlur.create(source)
        assertEquals(384, output.width)
        assertEquals(144, output.height)
        assertFalse(source.isRecycled)
        assertEquals(Color.CYAN, source.getPixel(1, 1))
        assertEquals(Color.CYAN, output.getPixel(100, 50))
        output.recycle()
        source.recycle()
    }

    @Test fun smallBitmapIsNotUpscaledOrRecycled() {
        val source = Bitmap.createBitmap(7, 3, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.MAGENTA)
        val output = WallpaperBlur.create(source)
        assertEquals(7, output.width)
        assertEquals(3, output.height)
        assertNotSame(source, output)
        assertFalse(source.isRecycled)
        assertEquals(Color.MAGENTA, output.getPixel(2, 1))
    }

    @Test fun tallBitmapAndOnePixelAxisAreSupported() {
        val source = Bitmap.createBitmap(1, 1000, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.GREEN)
        val output = WallpaperBlur.create(source)
        assertEquals(1, output.width)
        assertEquals(384, output.height)
        assertEquals(Color.GREEN, output.getPixel(0, 200))
    }

    @Test fun recycledBitmapIsRejected() {
        val source = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        source.recycle()
        assertThrows(IllegalArgumentException::class.java) { WallpaperBlur.create(source) }
    }

    @Test fun invalidDimensionsAndFilterParametersAreRejected() {
        for (dimensions in listOf(0 to 1, 1 to 0, -1 to -1, Int.MAX_VALUE to 2, 2 to 2)) {
            assertThrows(IllegalArgumentException::class.java) {
                WallpaperBlur.blurArgb(intArrayOf(0), dimensions.first, dimensions.second, 1, 1)
            }
        }
        for (radius in listOf(0, 33)) assertThrows(IllegalArgumentException::class.java) {
            WallpaperBlur.blurArgb(intArrayOf(0), 1, 1, radius, 1)
        }
        for (passes in listOf(0, 5)) assertThrows(IllegalArgumentException::class.java) {
            WallpaperBlur.blurArgb(intArrayOf(0), 1, 1, 1, passes)
        }
    }

    // Deliberately quadratic oracle, independent of the production sliding window.
    private fun naiveBlur(pixels: IntArray, width: Int, height: Int, radius: Int, passes: Int): IntArray {
        var colors = pixels.map { color ->
            val alpha = Color.alpha(color)
            intArrayOf(alpha, Color.red(color) * alpha / 255,
                Color.green(color) * alpha / 255, Color.blue(color) * alpha / 255)
        }
        repeat(passes) {
            for (horizontal in listOf(true, false)) {
                colors = List(pixels.size) { index ->
                    val x = index % width
                    val y = index / width
                    IntArray(4) { channel ->
                        (-radius..radius).sumOf { delta ->
                            val sampleX = if (horizontal) (x + delta).coerceIn(0, width - 1) else x
                            val sampleY = if (horizontal) y else (y + delta).coerceIn(0, height - 1)
                            colors[sampleY * width + sampleX][channel]
                        } / (2 * radius + 1)
                    }
                }
            }
        }
        return colors.map { color ->
            val alpha = color[0]
            if (alpha == 0) 0 else Color.argb(alpha,
                (color[1] * 255 / alpha).coerceAtMost(255),
                (color[2] * 255 / alpha).coerceAtMost(255),
                (color[3] * 255 / alpha).coerceAtMost(255))
        }.toIntArray()
    }
}
