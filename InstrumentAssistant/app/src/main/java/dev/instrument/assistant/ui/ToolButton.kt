package dev.instrument.assistant.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.Button
import kotlin.math.max

/**
 * Control-panel button for the instrument preview, drawn entirely with [Canvas].
 *
 * Extends [android.widget.Button] (not [android.view.View]) so its text stays reachable by the
 * accessibility tree and by the runtime smoke runner, which locates controls with
 * `filterIsInstance<Button>()` and matches `getText()`. Only the visual shape is replaced: a
 * uniform rounded capsule with a subtle top-down sheen, a hairline rim and distinct normal,
 * accent, pressed, focused and disabled states. No layout or click behaviour is overridden.
 */
class ToolButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : Button(context, attrs) {

    /** Accent buttons use the theme mint fill with dark text; normal buttons use a slate capsule. */
    var accent: Boolean = false
        set(value) { field = value; applyColors(); invalidate() }

    private val bounds = RectF()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }
    private var pressed = false

    init {
        // The platform Button draws its own material background; we own the whole shape.
        background = null
        isAllCaps = false
        includeFontPadding = false
        applyColors()
    }

    private fun applyColors() {
        if (accent) {
            setTextColor(if (isEnabled) 0xFF0A1017.toInt() else 0xFF7F8A93.toInt())
        } else {
            setTextColor(if (isEnabled) 0xFFDCE9F2.toInt() else 0xFF7F8A93.toInt())
        }
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        applyColors()
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent?): Boolean {
        when (event?.actionMasked) {
            MotionEvent.ACTION_DOWN -> { pressed = isEnabled; invalidate() }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { pressed = false; invalidate() }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) {
            super.onDraw(canvas)
            return
        }
        val radius = h / 2f
        bounds.set(dp(1f), dp(1f), w - dp(1f), h - dp(1f))

        if (!isEnabled) {
            fill.shader = null
            fill.color = 0xFF1B242E.toInt()
            rim.color = 0xFF2A343F.toInt()
        } else if (accent) {
            fill.shader = LinearGradient(
                0f, bounds.top, 0f, bounds.bottom,
                if (pressed) 0xFF8BF6E0.toInt() else 0xFF7FECD8.toInt(),
                if (pressed) 0xFF54C9B2.toInt() else 0xFF5CD4BB.toInt(),
                Shader.TileMode.CLAMP,
            )
            rim.color = 0xFF7FECD8.toInt()
        } else {
            val lifted = pressed || isFocused
            fill.shader = LinearGradient(
                0f, bounds.top, 0f, bounds.bottom,
                if (lifted) 0xFF294154.toInt() else 0xFF1E3042.toInt(),
                if (lifted) 0xFF1C3042.toInt() else 0xFF152431.toInt(),
                Shader.TileMode.CLAMP,
            )
            rim.color = if (lifted) 0xFF4E7C92.toInt() else 0xFF2E4658.toInt()
        }
        canvas.drawRoundRect(bounds, radius, radius, fill)
        canvas.drawRoundRect(bounds, radius, radius, rim)

        // Label: vertically centred on the true cap height, not the font's line box.
        val text = text?.toString().orEmpty()
        if (text.isNotEmpty()) {
            val fm = paint.fontMetrics
            val baseline = h / 2f + (fm.descent - fm.ascent) / 2f - fm.descent
            val x = (w - paint.measureText(text)) / 2f
            canvas.drawText(text, x, baseline, paint)
        }
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        // Guarantee a comfortable, uniform touch target regardless of system theme padding.
        val minH = (dp(46f) + paddingTop + paddingBottom).toInt()
        if (measuredHeight < minH) {
            setMeasuredDimension(measuredWidth, resolveSize(max(measuredHeight, minH), heightMeasureSpec))
        }
    }
}
