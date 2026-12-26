package dev.instrument.embracestudy;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Flat cartoon-style command chip: one solid colour fill with a generous rounded corner.
 * No gradient, no brushed grain, no frosted glass, no top sheen, no drop shadow — just a clean
 * colour block. The primary chip carries a bright blue accent; neutral chips stay dark grey.
 * Four states (rest/pressed/focused/disabled) differ only in lightness. There is no clock,
 * animation or state accumulation: the same bounds and state always render identical pixels.
 */
public final class MetalGlassDrawable extends Drawable {
    private final boolean primary;
    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF body = new RectF();

    public MetalGlassDrawable(boolean primary, float density) {
        this.primary = primary;
        this.density = density;
    }

    private float dp(float value) { return value * density; }

    @Override public boolean isStateful() { return true; }

    @Override protected boolean onStateChange(int[] stateSet) {
        invalidateSelf();
        return true;
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }

    @Override public void setColorFilter(ColorFilter colorFilter) {
        paint.setColorFilter(colorFilter); invalidateSelf();
    }

    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

    /** One solid colour per visual state; no gradients of any kind. */
    private int fillColor() {
        boolean pressed = false, focused = false, enabled = true;
        for (int state : getState()) {
            if (state == android.R.attr.state_pressed) pressed = true;
            else if (state == android.R.attr.state_focused) focused = true;
            else if (state == -android.R.attr.state_enabled) enabled = false;
        }
        if (!enabled) return primary ? 0xff2f3d5c : 0xff22262b;
        if (primary) {
            if (pressed) return 0xff5b95ff;
            if (focused) return 0xff4d89ff;
            return 0xff3d7dff;
        }
        if (pressed) return 0xff4d545e;
        if (focused) return 0xff444b55;
        return 0xff383e46;
    }

    @Override public void draw(Canvas canvas) {
        android.graphics.Rect raw = getBounds();
        if (raw.width() <= 0 || raw.height() <= 0) return;
        body.set(raw.left, raw.top, raw.right, raw.bottom);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(fillColor());
        canvas.drawRoundRect(body, dp(14), dp(14), paint);
    }
}
