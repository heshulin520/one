package dev.instrument.embracestudy;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/**
 * Center-crop wallpaper background for the assistant main UI. The photo is blurred before it is
 * painted (see {@link AssistantWallpaper#blur}), then a dark scrim is laid over it so the existing
 * light-grey text stays readable. Purely a view-layer decoration: it is never applied to the
 * instrument Presentation and never writes to the vehicle.
 *
 * <p>The blurred copy is cached per source bitmap, so swiping back and forth or re-applying the
 * same wallpaper does not pay the blur cost twice. If blurring fails (bad bitmap, OOM on a huge
 * custom photo) the drawable degrades to the sharp original rather than losing the background.</p>
 */
final class WallpaperDrawable extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final int scrim;
    private Bitmap bitmap;
    private Bitmap blurred;
    private Bitmap blurredFrom;
    private boolean blurEnabled = true;

    WallpaperDrawable(int scrimColor) { this.scrim = scrimColor; }

    /** The scrim colour painted over the wallpaper; package-visible for backdrop regression tests. */
    int scrim() { return scrim; }

    void set(Bitmap value) {
        Bitmap next = value != null && !value.isRecycled() ? value : null;
        if (next != null && next == bitmap && blurredFrom == next) {
            return; // same source already blurred — nothing to recompute
        }
        bitmap = next;
        blurred = null;
        blurredFrom = null;
        if (bitmap != null && blurEnabled) {
            try {
                Bitmap result = AssistantWallpaper.blur(bitmap);
                if (result != null && !result.isRecycled()) {
                    blurred = result;
                    blurredFrom = bitmap;
                }
            } catch (RuntimeException | OutOfMemoryError unavailable) {
                // Keep the sharp photo: a background must never crash or vanish over a blur failure.
                blurred = null;
                blurredFrom = null;
            }
        }
        invalidateSelf();
    }

    /** Toggles the blur pass; disabled reverts to painting the original bitmap. */
    void setBlurEnabled(boolean enabled) {
        if (blurEnabled == enabled) return;
        blurEnabled = enabled;
        if (!enabled) {
            blurred = null;
            blurredFrom = null;
            invalidateSelf();
        } else if (bitmap != null) {
            set(bitmap); // recompute the blurred copy for the current source
        }
    }

    boolean isBlurEnabled() { return blurEnabled; }

    /** The bitmap actually painted: the blurred copy when available, otherwise the original. */
    Bitmap displayed() { return blurred != null ? blurred : bitmap; }

    Bitmap get() { return bitmap; }

    @Override public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        int w = bounds.width(), h = bounds.height();
        if (w <= 0 || h <= 0) return;
        canvas.save();
        canvas.clipRect(bounds);
        Bitmap target = displayed();
        if (target != null) {
            float scale = Math.max((float) w / target.getWidth(), (float) h / target.getHeight());
            int dw = Math.max(1, Math.round(target.getWidth() * scale));
            int dh = Math.max(1, Math.round(target.getHeight() * scale));
            int left = bounds.left + (w - dw) / 2;
            int top = bounds.top + (h - dh) / 2;
            canvas.drawBitmap(target, null,
                    new Rect(left, top, left + dw, top + dh), paint);
        } else {
            canvas.drawColor(0xff080a0c);
        }
        canvas.drawColor(scrim);
        canvas.restore();
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
