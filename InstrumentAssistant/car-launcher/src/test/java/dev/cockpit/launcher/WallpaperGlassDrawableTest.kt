package dev.cockpit.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WallpaperGlassDrawableTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Test fun cardsSampleTheirOwnPositionInsteadOfRepeatingWholeWallpaper() {
        val root = FrameLayout(context).apply { layout(0, 0, 100, 100) }
        val image = stripes()
        val left = owner(root, 10, 20, 20, 20)
        val right = owner(root, 70, 20, 20, 20)
        assertEquals(Color.RED, raster(glass(left, root, image)).getPixel(10, 10))
        assertEquals(Color.BLUE, raster(glass(right, root, image)).getPixel(10, 10))
    }

    @Test fun nestedParentScrollChangesSampledWallpaperPosition() {
        val root = FrameLayout(context).apply { layout(0, 0, 100, 100) }
        val parent = FrameLayout(context)
        root.addView(parent)
        parent.layout(20, 0, 100, 100)
        val child = owner(parent, 40, 10, 20, 20)
        val drawable = glass(child, root, stripes())
        assertEquals(Color.BLUE, raster(drawable).getPixel(10, 10))
        parent.scrollTo(40, 0)
        assertEquals(Color.RED, raster(drawable).getPixel(10, 10))
    }

    @Test fun centerCropMatchesRootAspectRatio() {
        val root = FrameLayout(context).apply { layout(0, 0, 100, 50) }
        val image = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        for (y in 0 until 100) for (x in 0 until 100) {
            image.setPixel(x, y, if (y in 25..74) Color.GREEN else Color.RED)
        }
        val child = owner(root, 10, 0, 20, 20)
        assertEquals(Color.GREEN, raster(glass(child, root, image)).getPixel(10, 10))
    }

    @Test fun roundedCornersAreClippedAndBoundsCanChange() {
        val root = FrameLayout(context).apply { layout(0, 0, 100, 100) }
        val child = owner(root, 0, 0, 20, 20)
        val drawable = glass(child, root, stripes(), radius = 8f)
        val result = raster(drawable)
        assertEquals(0, Color.alpha(result.getPixel(0, 0)))
        assertEquals(Color.RED, result.getPixel(10, 10))
        drawable.setBounds(0, 0, 10, 10)
        val resized = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)
        drawable.draw(Canvas(resized))
        assertEquals(0, Color.alpha(resized.getPixel(15, 15)))
        assertEquals(Color.RED, resized.getPixel(5, 5))
    }

    @Test fun nullAndRecycledBackdropUseTintWithoutCrashing() {
        val root = FrameLayout(context).apply { layout(0, 0, 100, 100) }
        val child = owner(root, 0, 0, 20, 20)
        val image = stripes().apply { recycle() }
        for (backdrop in listOf(null, image)) {
            val drawable = glass(child, root, backdrop, tint = Color.GREEN)
            assertFalse(drawable.hasBackdrop)
            assertEquals(Color.GREEN, raster(drawable).getPixel(10, 10))
        }
    }

    @Test fun zeroSizeRootFallsBackToTint() {
        val root = FrameLayout(context)
        val child = owner(root, 0, 0, 20, 20)
        assertEquals(Color.GREEN, raster(glass(child, root, stripes(), tint = Color.GREEN)).getPixel(10, 10))
    }

    @Test fun alphaIsAppliedOnceAndBorderDoesNotFadeWithRepeatedDrawing() {
        val root = FrameLayout(context).apply { layout(0, 0, 100, 100) }
        val child = owner(root, 0, 0, 20, 20)
        val drawable = WallpaperGlassDrawable(child, root, null,
            Color.BLACK, Color.TRANSPARENT, Color.RED, 0f, Color.WHITE, 4f)
        drawable.alpha = 128
        assertEquals(128, drawable.alpha)
        val first = raster(drawable)
        val second = raster(drawable)
        assertEquals(128, Color.alpha(first.getPixel(10, 10)))
        assertEquals(first.getPixel(1, 10), second.getPixel(1, 10))
        drawable.alpha = 0
        assertEquals(0, Color.alpha(raster(drawable).getPixel(10, 10)))
        drawable.alpha = 255
        assertEquals(255, Color.alpha(raster(drawable).getPixel(1, 10)))
    }

    private fun owner(root: FrameLayout, x: Int, y: Int, width: Int, height: Int) =
        View(context).also { root.addView(it); it.layout(x, y, x + width, y + height) }

    private fun glass(owner: View, root: FrameLayout, image: Bitmap?, radius: Float = 0f,
        tint: Int = Color.TRANSPARENT) = WallpaperGlassDrawable(owner, root, image,
        Color.BLACK, Color.TRANSPARENT, tint, radius, Color.TRANSPARENT, 0f)

    private fun raster(drawable: WallpaperGlassDrawable): Bitmap {
        drawable.setBounds(0, 0, 20, 20)
        return Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888).also { drawable.draw(Canvas(it)) }
    }

    private fun stripes() = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply {
        for (y in 0 until 100) for (x in 0 until 100) {
            setPixel(x, y, if (x < 50) Color.RED else Color.BLUE)
        }
    }
}
