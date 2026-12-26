package dev.instrument.embracestudy;

import android.graphics.Canvas;
import android.graphics.CornerPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import java.util.Locale;

/**
 * Isolated static port of hstd36gao2ezv6d's capsule branch, xm0 colors and plain arrow
 * geometry from jb3/pn2. No original class initialization, resources or services.
 * Placement and the persistent simulation/distance labels belong to this host.
 */
final class NavigationCapsulePainter {
    static final int LEFT = 630, TOP = 631, RIGHT = 1290, BOTTOM = 710;
    static final int BAR_LEFT = 660, BAR_TOP = 663, BAR_WIDTH = 600, BAR_HEIGHT = 40;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path arrow = new Path();
    private final CornerPathEffect arrowCorners = new CornerPathEffect(.2f * BAR_HEIGHT / 3.1f);

    void draw(Canvas canvas, NavigationRoute route, float reveal) {
        if (!route.visible(android.os.SystemClock.uptimeMillis()) || reveal <= 0) return;
        float fade = Math.max(0, Math.min(1, reveal));
        int save = canvas.save();
        try {
            canvas.clipRect(LEFT, TOP, RIGHT, BOTTOM);
            text.setTypeface(Typeface.DEFAULT);
            text.setTextSize(22);
            color(text, 0xffd6dde4, fade);
            text.setTextAlign(Paint.Align.LEFT);
            canvas.drawText(route.mode == NavigationRoute.Mode.LIVE
                    ? "导航上报路况 · 未实车验收" : "演示路况 · 非真实导航", BAR_LEFT, TOP + 24, text);
            text.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText(String.format(Locale.US, "剩余 %.1f km", route.remainingMeters / 1000f),
                    BAR_LEFT + BAR_WIDTH, TOP + 24, text);
            canvas.translate(BAR_LEFT, BAR_TOP);
            drawBar(canvas, route, fade);
        } finally { canvas.restoreToCount(save); }
    }

    private void drawBar(Canvas canvas, NavigationRoute route, float fade) {
        float width = BAR_WIDTH, height = BAR_HEIGHT;
        float stroke = Math.max(1, .06f * height);
        float halfStroke = stroke / 2;
        rect.set(halfStroke, halfStroke, width - halfStroke, height - halfStroke);
        fill.setStyle(Paint.Style.FILL);
        color(fill, 0x40000000, fade);
        canvas.drawRoundRect(rect, rect.height() / 2, rect.height() / 2, fill);
        outline.setStyle(Paint.Style.STROKE);
        outline.setStrokeWidth(stroke);
        color(outline, 0x66ffffff, fade);
        canvas.drawRoundRect(rect, rect.height() / 2, rect.height() / 2, outline);
        float padding = Math.max(1, .12f * height) + stroke;
        float right = width - padding, bottom = height - padding;
        float innerWidth = right - padding, innerHeight = bottom - padding;
        float radius = innerHeight / 2, gap = Math.max(1, height * .08f);
        float current = padding + route.progress() * innerWidth;
        if (current > padding) {
            color(fill, colorFor(10), fade);
            rect.set(padding, padding, current, bottom);
            canvas.drawRoundRect(rect, radius, radius, fill);
        }
        float available = right - current, cursor = current;
        for (int i = 0; i < route.count(); i++) {
            float end = i == route.count() - 1 ? right
                    : cursor + (float) (route.length(i) / (double) route.segmentMeters) * available;
            float roundedEnd = i == route.count() - 1 ? end : end - gap;
            if (roundedEnd > cursor) {
                color(fill, colorFor(route.status(i)), fade);
                rect.set(cursor, padding, roundedEnd, bottom);
                canvas.drawRoundRect(rect, radius, radius, fill);
            }
            cursor = end;
        }
        drawMarker(canvas, current, width, height, fade);
    }

    private void drawMarker(Canvas canvas, float current, float width, float height, float fade) {
        int save = canvas.save();
        try {
            canvas.translate(Math.max(.6f * height, Math.min(width - .6f * height, current)), height / 2);
            canvas.rotate(90);
            float size = height / 3.1f;
            arrow.rewind();
            arrow.moveTo(0, -1.3f * size);
            arrow.lineTo(-.92f * size, .82f * size);
            arrow.lineTo(0, .38f * size);
            arrow.lineTo(.92f * size, .82f * size);
            arrow.close();
            outline.setStrokeJoin(Paint.Join.ROUND);
            outline.setPathEffect(arrowCorners);
            outline.setStrokeWidth(.16f * size);
            color(outline, -668454854, fade);
            canvas.drawPath(arrow, outline);
            fill.setPathEffect(arrowCorners);
            color(fill, -525829, fade);
            canvas.drawPath(arrow, fill);
        } finally {
            outline.setPathEffect(null);
            fill.setPathEffect(null);
            canvas.restoreToCount(save);
        }
    }

    static int colorFor(int status) {
        switch (status) {
            case 1: return -12723068;
            case 2: return -14040;
            case 3: return -45745;
            case 4: return -4776901;
            case 5: return -16734101;
            case 10: return -10453621;
            default: return -8875876;
        }
    }
    private static void color(Paint paint, int color, float fade) {
        paint.setColor(color);
        paint.setAlpha(Math.round((color >>> 24) * fade));
    }
}
