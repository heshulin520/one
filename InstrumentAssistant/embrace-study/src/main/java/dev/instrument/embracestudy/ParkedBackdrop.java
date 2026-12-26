package dev.instrument.embracestudy;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/** Software-cached API28 backdrop. Blur inputs come from the recovered cover pipeline. */
final class ParkedBackdrop {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF bounds = new RectF(420, 90, 1500, 600);
    private Bitmap current, previous;
    private long changedAt;

    void update(Bitmap blurred, int accent, long now) {
        if (previous != null) previous.recycle();
        previous = current;
        current = blurred == null ? null : create(blurred, accent);
        changedAt = now;
        // Missing artwork must not leave the previous song's background on the cluster.
        if (current == null && previous != null) { previous.recycle(); previous = null; }
    }

    private static final int CACHE_W = 512, CACHE_H = 256;

    private static Bitmap create(Bitmap blurred, int accent) {
        Bitmap bitmap = Bitmap.createBitmap(CACHE_W, CACHE_H, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint layer = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        canvas.drawBitmap(blurred, null, new RectF(0, 0, CACHE_W, CACHE_H), layer);
        layer.setColor(accent);
        layer.setAlpha(75);
        canvas.drawRect(0, 0, CACHE_W, CACHE_H, layer);
        canvas.drawColor(0x65000000);
        layer.setAlpha(255);
        layer.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        RadialGradient mask = new RadialGradient(CACHE_W / 2f, CACHE_H / 2f, CACHE_W / 2f,
                new int[] {0xcfffffff, 0xcfffffff, 0x00ffffff},
                new float[] {0, .22f, 1}, Shader.TileMode.CLAMP);
        Matrix ellipse = new Matrix();
        ellipse.setScale(1, .5f, CACHE_W / 2f, CACHE_H / 2f);
        mask.setLocalMatrix(ellipse);
        layer.setShader(mask);
        canvas.drawRect(0, 0, CACHE_W, CACHE_H, layer);
        return bitmap;
    }

    void draw(Canvas canvas, long now, float reveal) {
        float mix = Math.max(0, Math.min(1, (now - changedAt) / 900f));
        if (previous != null && mix >= 1) { previous.recycle(); previous = null; }
        drawLayer(canvas, previous, reveal * (1 - mix));
        drawLayer(canvas, current, reveal * (previous == null ? 1 : mix));
    }

    private void drawLayer(Canvas canvas, Bitmap bitmap, float opacity) {
        if (bitmap == null || opacity <= 0) return;
        paint.setAlpha(Math.round(255 * Math.min(1, opacity)));
        canvas.drawBitmap(bitmap, null, bounds, paint);
    }

    void dispose() {
        if (current != null) current.recycle();
        if (previous != null) previous.recycle();
        current = previous = null;
    }
}
