package dev.instrument.embracestudy;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/**
 * Flat vector weather glyphs for the parked corner weather stamp.
 *
 * <p>Driven strictly by the condition string already parsed from the read-only wttr.in response
 * ({@link WeatherBridge}); no condition is inferred from temperature, date or location. Unknown or
 * missing conditions draw no icon, so an offline stamp never pretends to know the weather. Shapes
 * are plain Canvas fills/strokes in the same flat style as the rest of the cluster (no emoji font,
 * no gradient, no glow) and stay inside the top safe strip (y <= 88) beside the summary text.
 */
final class WeatherIconPainter {
    static final int NONE = 0;
    static final int SUN = 1;
    static final int PARTLY_CLOUDY = 2;
    static final int CLOUD = 3;
    static final int RAIN = 4;
    static final int SNOW = 5;
    static final int SLEET = 6;
    static final int THUNDER = 7;
    static final int FOG = 8;
    static final int WIND = 9;

    static final int COLOR_SUN = 0xffffc04d;
    static final int COLOR_CLOUD = 0xffd7e0e8;
    static final int COLOR_RAIN = 0xff6db3ff;
    static final int COLOR_SNOW = 0xfff2f5f8;
    static final int COLOR_BOLT = 0xffffd54f;
    static final int COLOR_FOG = 0xffb8c2cb;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path bolt = new Path();

    /** Maps a real Chinese wttr.in condition label to one flat icon; unknown gives {@link #NONE}. */
    static int kind(String condition) {
        if (condition == null || condition.isEmpty()) return NONE;
        if (condition.contains("雷")) return THUNDER;
        if (condition.contains("雨夹雪") || condition.contains("冰粒")) return SLEET;
        if (condition.contains("雪") || condition.contains("吹雪")) return SNOW;
        if (condition.contains("雨")) return RAIN;
        if (condition.contains("雾")) return FOG;
        if (condition.contains("风")) return WIND;
        if (condition.contains("晴")) return SUN;
        if (condition.contains("多云")) return PARTLY_CLOUDY;
        if (condition.contains("阴")) return CLOUD;
        return NONE;
    }

    /** @param alpha 0..255 entrance alpha, same curve as the stamp text. */
    void draw(Canvas canvas, String condition, float cx, float cy, float size, int alpha) {
        int kind = kind(condition);
        if (kind == NONE || alpha <= 0) return;
        int saved = canvas.save();
        try {
            float u = size / 26f;
            switch (kind) {
                case SUN:
                    sun(canvas, cx, cy, 6.5f * u, 2.1f * u, alpha);
                    break;
                case PARTLY_CLOUDY:
                    sun(canvas, cx - 4f * u, cy - 4f * u, 5f * u, 1.6f * u, alpha);
                    cloud(canvas, cx + 2.5f * u, cy + 3f * u, 15f * u, 8f * u, alpha);
                    break;
                case CLOUD:
                    cloud(canvas, cx, cy + 1f * u, 18f * u, 9f * u, alpha);
                    break;
                case RAIN:
                    cloud(canvas, cx, cy - 3.5f * u, 17f * u, 8f * u, alpha);
                    drops(canvas, cx, cy + 7.5f * u, u, alpha, COLOR_RAIN, false);
                    break;
                case SNOW:
                    cloud(canvas, cx, cy - 3.5f * u, 17f * u, 8f * u, alpha);
                    drops(canvas, cx, cy + 7.5f * u, u, alpha, COLOR_SNOW, true);
                    break;
                case SLEET:
                    cloud(canvas, cx, cy - 3.5f * u, 17f * u, 8f * u, alpha);
                    drops(canvas, cx, cy + 7.5f * u, u, alpha, COLOR_RAIN, true);
                    break;
                case THUNDER:
                    cloud(canvas, cx, cy - 4f * u, 17f * u, 8f * u, alpha);
                    lightning(canvas, cx, cy + 4f * u, u, alpha);
                    break;
                case FOG:
                    fog(canvas, cx, cy, u, alpha);
                    break;
                case WIND:
                    wind(canvas, cx, cy, u, alpha);
                    break;
                default:
                    break;
            }
        } finally {
            canvas.restoreToCount(saved);
        }
    }

    private void sun(Canvas canvas, float cx, float cy, float radius, float ray, int alpha) {
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(withAlpha(COLOR_SUN, alpha));
        canvas.drawCircle(cx, cy, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1.4f, radius * .36f));
        for (int i = 0; i < 8; i++) {
            double angle = i * Math.PI / 4;
            float cos = (float) Math.cos(angle), sin = (float) Math.sin(angle);
            canvas.drawLine(cx + cos * (radius + ray * .55f), cy + sin * (radius + ray * .55f),
                    cx + cos * (radius + ray), cy + sin * (radius + ray), paint);
        }
    }

    private void cloud(Canvas canvas, float cx, float cy, float width, float height, int alpha) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlpha(COLOR_CLOUD, alpha));
        float r = height * .58f;
        canvas.drawCircle(cx - width * .24f, cy + height * .08f, r * .84f, paint);
        canvas.drawCircle(cx + width * .22f, cy + height * .1f, r * .78f, paint);
        canvas.drawCircle(cx, cy - height * .24f, r, paint);
        canvas.drawRoundRect(cx - width * .45f, cy - height * .02f,
                cx + width * .45f, cy + height * .48f, height * .24f, height * .24f, paint);
    }

    private void drops(Canvas canvas, float cx, float cy, float u, int alpha,
                       int color, boolean snow) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(2.4f * u);
        paint.setColor(withAlpha(color, alpha));
        float[] xs = {cx - 5f * u, cx, cx + 5f * u};
        for (int i = 0; i < xs.length; i++) {
            if (snow && i == 1) {
                // One crystal between two raindrops for sleet; three crystals for snow.
                paint.setStrokeWidth(1.8f * u);
                snowflake(canvas, xs[i], cy + 1f * u, 3.2f * u, alpha, color);
                paint.setStrokeWidth(2.4f * u);
                continue;
            }
            if (snow) {
                paint.setStrokeWidth(1.8f * u);
                snowflake(canvas, xs[i], cy + 1f * u, 3.2f * u, alpha, color);
                paint.setStrokeWidth(2.4f * u);
            } else {
                canvas.drawLine(xs[i] + 1f * u, cy - 2f * u,
                        xs[i] - 1.4f * u, cy + 3f * u, paint);
            }
        }
    }

    private void snowflake(Canvas canvas, float cx, float cy, float r, int alpha, int color) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(1.7f * (r / 3.2f));
        paint.setColor(withAlpha(color, alpha));
        for (int i = 0; i < 3; i++) {
            double angle = i * Math.PI / 3;
            float dx = (float) Math.cos(angle) * r, dy = (float) Math.sin(angle) * r;
            canvas.drawLine(cx - dx, cy - dy, cx + dx, cy + dy, paint);
        }
    }

    private void lightning(Canvas canvas, float cx, float cy, float u, int alpha) {
        bolt.rewind();
        bolt.moveTo(cx + 1f * u, cy - 3.5f * u);
        bolt.lineTo(cx - 4.5f * u, cy + 1f * u);
        bolt.lineTo(cx - 1f * u, cy + 1f * u);
        bolt.lineTo(cx - 2.5f * u, cy + 6f * u);
        bolt.lineTo(cx + 4.5f * u, cy - .5f * u);
        bolt.lineTo(cx + 1f * u, cy - .5f * u);
        bolt.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlpha(COLOR_BOLT, alpha));
        canvas.drawPath(bolt, paint);
    }

    private void fog(Canvas canvas, float cx, float cy, float u, int alpha) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(2.6f * u);
        paint.setColor(withAlpha(COLOR_FOG, alpha));
        float[] half = {8f * u, 10f * u, 7f * u};
        for (int i = 0; i < 3; i++) {
            float y = cy + (i - 1) * 5.5f * u;
            canvas.drawLine(cx - half[i], y, cx + half[i], y, paint);
        }
    }

    private void wind(Canvas canvas, float cx, float cy, float u, int alpha) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(2.4f * u);
        paint.setColor(withAlpha(COLOR_FOG, alpha));
        canvas.drawLine(cx - 9f * u, cy - 3.5f * u, cx + 6f * u, cy - 3.5f * u, paint);
        canvas.drawLine(cx - 6f * u, cy + 1f * u, cx + 9f * u, cy + 1f * u, paint);
        canvas.drawLine(cx - 9f * u, cy + 5.5f * u, cx + 4f * u, cy + 5.5f * u, paint);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00ffffff) | (Math.max(0, Math.min(255, alpha)) << 24);
    }
}
