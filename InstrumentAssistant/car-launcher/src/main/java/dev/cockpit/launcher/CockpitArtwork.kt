package dev.cockpit.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View

data class CockpitPalette(
    val background: Int, val surface: Int, val ink: Int, val muted: Int,
    val accent: Int, val soft: Int, val line: Int,
) {
    companion object {
        fun forNight(night: Boolean) = if (night) CockpitPalette(
            Color.rgb(8, 13, 22), Color.rgb(12, 21, 35), Color.rgb(222, 235, 247),
            Color.rgb(174, 193, 213), Color.rgb(102, 204, 246), Color.argb(90, 95, 120, 147),
            Color.argb(50, 223, 240, 255),
        ) else CockpitPalette(
            Color.rgb(21, 31, 46), Color.rgb(39, 49, 65), Color.rgb(250, 253, 255),
            Color.rgb(207, 218, 230), Color.rgb(132, 221, 255), Color.argb(85, 146, 168, 187),
            Color.argb(65, 237, 248, 255),
        )
    }
}

class ContourBackground @JvmOverloads constructor(
    context: Context, private val palette: CockpitPalette = CockpitPalette.forNight(false),
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private var gradient: LinearGradient? = null
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        gradient = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(),
            palette.background, palette.soft, Shader.TileMode.CLAMP)
    }
    override fun onDraw(canvas: Canvas) {
        paint.shader = gradient
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.color = palette.line
        paint.alpha = 90
        paint.strokeWidth = resources.displayMetrics.density
        for (index in 0..16) {
            val y = height * 0.10f + index * height * 0.06f
            path.reset()
            path.moveTo(width * 0.35f, y)
            path.cubicTo(width * 0.70f, y - height * 0.45f,
                width * 0.60f, y + height * 0.50f, width * 1.10f, y - height * 0.18f)
            canvas.drawPath(path, paint)
        }
        paint.alpha = 255
        paint.style = Paint.Style.FILL
    }
}

// An original compass illustration, deliberately not a map or a live navigation route.
class CompassArtwork @JvmOverloads constructor(
    context: Context, private val palette: CockpitPalette = CockpitPalette.forNight(false),
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val cardinalTypeface = Typeface.create("serif", Typeface.NORMAL)
    override fun onDraw(canvas: Canvas) {
        val radius = minOf(width, height) * 0.36f
        val cx = width * 0.5f
        val cy = height * 0.52f
        paint.color = palette.soft
        canvas.drawCircle(cx, cy, radius * 1.12f, paint)
        paint.style = Paint.Style.STROKE
        paint.color = palette.line
        paint.strokeWidth = 2f * resources.displayMetrics.density
        canvas.drawCircle(cx, cy, radius, paint)
        canvas.drawCircle(cx, cy, radius * 0.68f, paint)
        for (i in 0..35) {
            canvas.save()
            canvas.rotate(i * 10f, cx, cy)
            canvas.drawLine(cx, cy - radius, cx, cy - radius * if (i % 9 == 0) 0.82f else 0.94f, paint)
            canvas.restore()
        }
        paint.style = Paint.Style.FILL
        paint.color = palette.accent
        path.reset()
        path.moveTo(cx + radius * 0.36f, cy - radius * 0.58f)
        path.lineTo(cx + radius * 0.15f, cy + radius * 0.42f)
        path.lineTo(cx - radius * 0.12f, cy + radius * 0.13f)
        path.lineTo(cx - radius * 0.50f, cy + radius * 0.08f)
        path.close()
        canvas.drawPath(path, paint)
        paint.color = palette.ink
        paint.textSize = radius * 0.17f
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = cardinalTypeface
        canvas.drawText("N", cx, cy - radius * 1.22f, paint)
    }
}
