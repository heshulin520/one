package dev.cockpit.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup

internal class WallpaperGlassDrawable(
    private val owner: View,
    private val root: ViewGroup,
    internal val backdrop: Bitmap?,
    private val baseColor: Int,
    private val dimColor: Int,
    private val tintColor: Int,
    private val radius: Float,
    lineColor: Int,
    private val lineWidth: Float,
) : Drawable() {
    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = lineColor; strokeWidth = lineWidth; style = Paint.Style.STROKE
    }
    private val lineAlpha = android.graphics.Color.alpha(lineColor)
    private val outline = Path()
    private val area = RectF()
    private val destination = RectF()
    private val location = Rect()
    private var opacity = 255
    internal val hasBackdrop get() = backdrop != null && !backdrop.isRecycled

    override fun onBoundsChange(bounds: Rect) {
        area.set(bounds)
        outline.reset()
        outline.addRoundRect(area, radius, radius, Path.Direction.CW)
    }

    override fun draw(canvas: Canvas) {
        val saved = if (opacity == 255) canvas.save() else canvas.saveLayerAlpha(area, opacity)
        canvas.clipPath(outline)
        val image = backdrop
        if (image != null && !image.isRecycled && root.width > 0 && root.height > 0) {
            location.set(0, 0, owner.width, owner.height)
            root.offsetDescendantRectToMyCoords(owner, location)
            val scale = maxOf(root.width.toFloat() / image.width, root.height.toFloat() / image.height)
            val left = (root.width - image.width * scale) / 2f - location.left
            val top = (root.height - image.height * scale) / 2f - location.top
            destination.set(left, top, left + image.width * scale, top + image.height * scale)
            fill.color = baseColor
            canvas.drawRect(area, fill)
            canvas.drawBitmap(image, null, destination, imagePaint)
            fill.color = dimColor
            canvas.drawRect(area, fill)
        }
        fill.color = tintColor
        canvas.drawRect(area, fill)
        canvas.restoreToCount(saved)
        if (lineWidth > 0) {
            val inset = lineWidth / 2f
            destination.set(area)
            destination.inset(inset, inset)
            line.alpha = lineAlpha * opacity / 255
            canvas.drawRoundRect(destination, (radius - inset).coerceAtLeast(0f),
                (radius - inset).coerceAtLeast(0f), line)
        }
    }

    override fun setAlpha(alpha: Int) { opacity = alpha.coerceIn(0, 255); invalidateSelf() }
    override fun getAlpha() = opacity
    override fun setColorFilter(colorFilter: ColorFilter?) {
        imagePaint.colorFilter = colorFilter; fill.colorFilter = colorFilter
        line.colorFilter = colorFilter; invalidateSelf()
    }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
