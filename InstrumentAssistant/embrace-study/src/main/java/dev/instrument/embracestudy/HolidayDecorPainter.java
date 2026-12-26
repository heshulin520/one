package dev.instrument.embracestudy;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/**
 * Holiday-matched flat decoration in the parked cluster's empty top band.
 *
 * <p>Driven only by {@link Almanac#festival} (derived from the device wall clock via platform ICU),
 * never by a guessed holiday schedule. v0.6.192 removes the top horizontal Christmas ribbon
 * (v0.6.185's mirrored hairline rule, fir pairs, baubles and central medallion) and expresses
 * 圣诞节 / 平安夜 with a deterministic drifting particle scatter instead: snow specks, small
 * six-arm crystals, gold glints, red confetti and evergreen shards. The compact fir emblem beside
 * the lunar-festival line remains as the date's Christmas anchor.
 *
 * <p>All ink stays above y=84, outside the date/weather corner blocks and outside the
 * x 540..790 clear column, so the gauge ticks, header, cover stage and traffic capsule are never
 * touched. Flat solid fills only; no gradients, glow or emoji.
 */
final class HolidayDecorPainter {
    /** Tree / emblem zone beside the lunar-festival line; clears the clock above (y<=42). */
    private static final float EMBLEM_X = 504f, EMBLEM_BASE_Y = 82f;
    /** Right-side winter / festival accents, well clear of the weather summary and the centre gap. */
    private static final float ACCENT_X = 1300f;
    /** Symmetric horizontal band for non-Christmas festivals: centre 1182, clears x<=790, y>=66. */
    private static final float BAND_LEFT = 812f, BAND_RIGHT = 1552f;
    private static final float BAND_CX = (BAND_LEFT + BAND_RIGHT) * .5f;
    private static final float BAND_Y = 32f;
    /** v0.6.192: Christmas particle field, clipped well above the header (y=66) and weather zone. */
    private static final float PARTICLE_LEFT = 812f, PARTICLE_RIGHT = 1552f;
    private static final float PARTICLE_TOP = 8f, PARTICLE_BOTTOM = 60f;
    private static final int PARTICLE_COUNT = 54;

    private static final int TREE_GREEN = 0xff287a4e;
    private static final int TREE_DARK = 0xff1b5c3b;
    private static final int PINE_LIGHT = 0xff3d9c66;
    private static final int CHRISTMAS_RED = 0xffcf3b45;
    private static final int RED_DEEP = 0xffb32734;
    private static final int GOLD = 0xffd7a24a;
    private static final int GOLD_WARM = 0xffe6bd7a;
    private static final int SNOW = 0xfff2f5f8;
    private static final int TRUNK = 0xff8a5a34;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    void draw(Canvas canvas, Almanac almanac, float reveal) {
        draw(canvas, almanac, reveal, 0L);
    }

    void draw(Canvas canvas, Almanac almanac, float reveal, long epochMillis) {
        if (almanac == null || almanac.festival.isEmpty() || reveal <= 0f) return;
        int alpha = Math.max(0, Math.min(255, Math.round(255f * reveal)));
        String festival = almanac.festival;
        int tint = almanac.statutory ? StatusStampPainter.COLOR_STATUTORY
                : StatusStampPainter.COLOR_FESTIVAL;
        int saved = canvas.save();
        try {
            if ("圣诞节".equals(festival) || "平安夜".equals(festival)) {
                boolean eve = "平安夜".equals(festival);
                christmasTree(canvas, alpha, eve);
                christmasParticles(canvas, alpha, eve, epochMillis);
            } else if ("元旦".equals(festival)) {
                snowflake(canvas, EMBLEM_X, 60f, 14f, alpha, SNOW);
                star(canvas, EMBLEM_X, 48f, 6f, alpha, GOLD);
                festivalGarland(canvas, alpha, false);
            } else if ("春节".equals(festival) || "除夕".equals(festival)
                    || "元宵节".equals(festival) || "中秋节".equals(festival)
                    || "小年".equals(festival)) {
                lantern(canvas, EMBLEM_X, 60f, alpha);
                festivalGarland(canvas, alpha, true);
            } else if ("国庆节".equals(festival) || "建党节".equals(festival)
                    || "建军节".equals(festival)) {
                star(canvas, EMBLEM_X, 62f, 14f, alpha, CHRISTMAS_RED);
                star(canvas, ACCENT_X + 28f, 32f, 7f, alpha, GOLD);
                dot(canvas, ACCENT_X + 96f, 50f, 3f, alpha, tint);
            } else if ("情人节".equals(festival) || "七夕".equals(festival)) {
                heart(canvas, EMBLEM_X, 62f, 13f, alpha, tint);
                sparkle(canvas, ACCENT_X + 30f, 30f, 7f, alpha, tint);
            } else if ("清明节".equals(festival) || "植树节".equals(festival)) {
                sprout(canvas, EMBLEM_X, 72f, alpha, TREE_GREEN);
                sparkle(canvas, ACCENT_X + 30f, 30f, 6f, alpha, tint);
            } else {
                sparkle(canvas, EMBLEM_X, 62f, 10f, alpha, tint);
                sparkle(canvas, ACCENT_X + 30f, 30f, 6f, alpha, tint);
            }
        } finally {
            canvas.restoreToCount(saved);
        }
    }

    /**
     * Clean geometric fir emblem: three crisp triangular tiers with a 1px snow ridge, a faceted
     * gold star, three symmetric baubles and a snow baseline. Kept inside x 482..526, y 28..83.
     */
    private void christmasTree(Canvas canvas, int alpha, boolean eve) {
        float cx = EMBLEM_X, baseY = EMBLEM_BASE_Y;
        canvas.save();
        canvas.translate(EMBLEM_X, EMBLEM_BASE_Y);
        canvas.scale(1.15f, 1.15f);
        canvas.translate(-EMBLEM_X, -EMBLEM_BASE_Y);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlpha(TRUNK, alpha));
        canvas.drawRect(cx - 2.4f, baseY - 10f, cx + 2.4f, baseY - 2f, paint);
        paint.setColor(withAlpha(SNOW, alpha));
        canvas.drawRect(cx - 18f, baseY - 2f, cx + 18f, baseY - .8f, paint);

        float[][] tiers = {
                {17f, 17f, baseY - 7f},
                {13f, 15f, baseY - 19f},
                {9f, 13f, baseY - 31f}
        };
        for (int i = 0; i < tiers.length; i++) {
            float half = tiers[i][0], height = tiers[i][1], baseline = tiers[i][2];
            triangle(canvas, cx, baseline - height, cx - half, baseline, cx + half, baseline,
                    withAlpha(i == 1 ? TREE_DARK : TREE_GREEN, alpha));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.2f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(withAlpha(SNOW, alpha));
            path.rewind();
            path.moveTo(cx - half * .42f, baseline - height * .58f);
            path.lineTo(cx, baseline - height);
            path.lineTo(cx + half * .42f, baseline - height * .58f);
            canvas.drawPath(path, paint);
        }
        eightPointStar(canvas, cx, baseY - 47f, 6.4f, alpha, eve ? GOLD_WARM : GOLD);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1f);
        paint.setColor(withAlpha(GOLD_WARM, alpha));
        path.rewind();
        path.moveTo(cx - 12f, baseY - 16f);
        path.quadTo(cx, baseY - 11f, cx + 12f, baseY - 16f);
        canvas.drawPath(path, paint);
        bauble(canvas, cx - 6f, baseY - 12f, 2.6f, alpha, eve ? GOLD : CHRISTMAS_RED);
        bauble(canvas, cx + 6f, baseY - 12f, 2.6f, alpha, eve ? GOLD : CHRISTMAS_RED);
        bauble(canvas, cx, baseY - 26f, 2.6f, alpha, GOLD_WARM);
        canvas.restore();
    }

    /**
     * v0.6.192: Christmas is now a drifting particle scatter instead of a horizontal ribbon.
     * Snow specks, six-arm crystals, gold glints, red confetti and evergreen shards are placed by
     * a deterministic low-discrepancy sequence (no grid, no symmetry, no connecting rules) and
     * fall gently with the real wall clock inside x 812..1552 / y 8..60, clipped above the header
     * and away from the weather block. Christmas Eve uses a distinct seed and warm gold palette.
     */
    private void christmasParticles(Canvas canvas, int alpha, boolean eve, long epochMillis) {
        float seconds = (float) Math.floorMod(epochMillis / 1000L, 3600L);
        int salt = eve ? 0x0e5c : 0x0c25;
        float offsetX = eve ? .31f : 0f;
        float offsetY = eve ? .47f : 0f;
        float span = PARTICLE_BOTTOM - PARTICLE_TOP;
        int saved = canvas.save();
        try {
            canvas.clipRect(PARTICLE_LEFT, 4f, PARTICLE_RIGHT + 4f, 62f);
            for (int i = 0; i < PARTICLE_COUNT; i++) {
                float baseX = PARTICLE_LEFT + 10f + (PARTICLE_RIGHT - PARTICLE_LEFT - 20f)
                        * fract(i * .754877666f + offsetX + hash(i * 11 + salt) * .12f);
                float baseY = PARTICLE_TOP + 4f + (span - 8f)
                        * fract(i * .569840291f + offsetY + hash(i * 13 + salt) * .15f);
                float speed = 1.1f + 2.4f * hash(i * 17 + salt);
                float phase = 6.283185f * hash(i * 19 + salt);
                float y = PARTICLE_TOP + ((baseY - PARTICLE_TOP + seconds * speed) % span);
                float x = baseX + 3.4f * (float) Math.sin(seconds * .42f + phase);
                x = Math.max(PARTICLE_LEFT + 6f, Math.min(PARTICLE_RIGHT - 6f, x));
                int kind = i % 9;
                if (kind == 4) {
                    snowCrystal(canvas, x, y, 3.5f + 1.5f * hash(i * 29 + salt), alpha, SNOW);
                } else if (kind == 5) {
                    diamond(canvas, x, y, 2.2f + .9f * hash(i * 31 + salt),
                            1.6f + .7f * hash(i * 37 + salt),
                            withAlpha(eve ? GOLD_WARM : GOLD, alpha));
                } else if (kind == 6) {
                    diamond(canvas, x, y, 2.5f + 1f * hash(i * 41 + salt),
                            1.8f + .6f * hash(i * 43 + salt),
                            withAlpha(eve ? GOLD_WARM : CHRISTMAS_RED, alpha));
                } else if (kind == 7) {
                    diamond(canvas, x, y, 2.2f + .9f * hash(i * 47 + salt),
                            1.6f + .6f * hash(i * 53 + salt),
                            withAlpha(eve ? GOLD : PINE_LIGHT, alpha));
                } else {
                    dot(canvas, x, y, 1.3f + 1.2f * hash(i * 59 + salt), alpha, SNOW);
                }
            }
        } finally {
            canvas.restoreToCount(saved);
        }
    }

    private static float fract(float value) {
        return value - (float) Math.floor(value);
    }

    private static float hash(int n) {
        int x = n ^ 0x9e3779b9;
        x = (x ^ (x >>> 16)) * 0x85ebca6b;
        x = (x ^ (x >>> 13)) * 0xc2b2ae35;
        x ^= x >>> 16;
        return (x >>> 0) / 4294967296f;
    }

    /**
     * v0.6.185: New Year and Spring Festival ribbons share the same strictly horizontal,
     * mirror-symmetric grammar without borrowing Christmas pine green.
     */
    private void festivalGarland(Canvas canvas, int alpha, boolean spring) {
        int rope = spring ? RED_DEEP : SNOW;
        int accent = spring ? GOLD : GOLD_WARM;
        int secondary = spring ? CHRISTMAS_RED : SNOW;

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setStrokeJoin(Paint.Join.MITER);
        paint.setStrokeWidth(1.8f);
        paint.setColor(withAlpha(rope, alpha));
        path.rewind();
        path.moveTo(BAND_LEFT + 6f, BAND_Y - 6f);
        path.lineTo(BAND_LEFT, BAND_Y);
        path.lineTo(BAND_RIGHT, BAND_Y);
        path.lineTo(BAND_RIGHT - 6f, BAND_Y - 6f);
        canvas.drawPath(path, paint);
        paint.setStrokeWidth(1f);
        paint.setColor(withAlpha(accent, alpha));
        canvas.drawLine(BAND_LEFT + 22f, BAND_Y + 12f, BAND_CX - 34f, BAND_Y + 12f, paint);
        canvas.drawLine(BAND_CX + 34f, BAND_Y + 12f, BAND_RIGHT - 22f, BAND_Y + 12f, paint);

        for (int i = 0; i < 4; i++) {
            float lx = BAND_LEFT + 34f + i * 64f;
            float rx = 2f * BAND_CX - lx;
            int motif = withAlpha(i % 2 == 0 ? accent : secondary, alpha);
            if (spring) {
                miniatureLantern(canvas, lx, BAND_Y + 6f, alpha);
                miniatureLantern(canvas, rx, BAND_Y + 6f, alpha);
            } else {
                snowCrystal(canvas, lx, BAND_Y - 1f, 6.4f, alpha, motif);
                snowCrystal(canvas, rx, BAND_Y - 1f, 6.4f, alpha, motif);
            }
            dot(canvas, lx, BAND_Y - 14f, 1.5f, alpha, accent);
            dot(canvas, rx, BAND_Y - 14f, 1.5f, alpha, accent);
        }
        snowCrystal(canvas, BAND_CX, BAND_Y - 2f, 10.5f, alpha, spring ? GOLD : SNOW);
        dot(canvas, BAND_CX, BAND_Y - 2f, 2.4f, alpha, spring ? CHRISTMAS_RED : GOLD_WARM);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.4f);
        paint.setColor(withAlpha(spring ? CHRISTMAS_RED : GOLD_WARM, alpha));
        canvas.drawLine(BAND_CX - 22f, BAND_Y + 12f, BAND_CX + 22f, BAND_Y + 12f, paint);
    }

    /** Six-arm snow crystal with a pair of side branches on every arm. */
    private void snowCrystal(Canvas canvas, float cx, float cy, float r, int alpha, int color) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(Math.max(1.2f, r * .16f));
        paint.setColor(withAlpha(color, alpha));
        for (int i = 0; i < 3; i++) {
            double angle = i * Math.PI / 3;
            float dx = (float) Math.cos(angle) * r, dy = (float) Math.sin(angle) * r;
            canvas.drawLine(cx - dx, cy - dy, cx + dx, cy + dy, paint);
            for (int sign = -1; sign <= 1; sign += 2) {
                float bx = cx + dx * sign * .62f, by = cy + dy * sign * .62f;
                for (int side = -1; side <= 1; side += 2) {
                    double branch = angle + side * 0.68;
                    float bl = r * .28f;
                    canvas.drawLine(bx, by,
                            bx + (float) Math.cos(branch) * bl * sign,
                            by + (float) Math.sin(branch) * bl * sign, paint);
                }
            }
        }
    }

    /** Faceted eight-point star with alternating long / short rays. */
    private void eightPointStar(Canvas canvas, float cx, float cy, float outer, int alpha,
                                int color) {
        path.rewind();
        float inner = outer * .34f, minor = outer * .72f;
        for (int i = 0; i < 16; i++) {
            double angle = -Math.PI / 2 + i * Math.PI / 8;
            float r = i % 4 == 0 ? outer : (i % 2 == 0 ? minor : inner);
            float x = cx + (float) Math.cos(angle) * r;
            float y = cy + (float) Math.sin(angle) * r;
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlpha(color, alpha));
        canvas.drawPath(path, paint);
    }

    private void miniatureLantern(Canvas canvas, float cx, float cy, int alpha) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlpha(GOLD, alpha));
        canvas.drawRect(cx - 4f, cy - 8f, cx + 4f, cy - 6f, paint);
        canvas.drawRect(cx - 4f, cy + 6f, cx + 4f, cy + 8f, paint);
        paint.setColor(withAlpha(CHRISTMAS_RED, alpha));
        canvas.drawRoundRect(cx - 6.5f, cy - 6f, cx + 6.5f, cy + 6f, 3f, 3f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1f);
        paint.setColor(withAlpha(GOLD, alpha));
        canvas.drawLine(cx, cy - 8f, cx, cy - 12f, paint);
    }

    private void lantern(Canvas canvas, float cx, float cy, int alpha) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlpha(GOLD, alpha));
        canvas.drawRect(cx - 7f, cy - 13f, cx + 7f, cy - 10f, paint);
        canvas.drawRect(cx - 7f, cy + 10f, cx + 7f, cy + 13f, paint);
        paint.setColor(withAlpha(CHRISTMAS_RED, alpha));
        canvas.drawRoundRect(cx - 11f, cy - 10f, cx + 11f, cy + 10f, 6f, 6f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.6f);
        paint.setColor(withAlpha(GOLD, alpha));
        canvas.drawLine(cx, cy - 13f, cx, cy - 19f, paint);
        canvas.drawLine(cx, cy + 13f, cx, cy + 19f, paint);
    }

    private void star(Canvas canvas, float cx, float cy, float outer, int alpha, int color) {
        path.rewind();
        float inner = outer * .46f;
        for (int i = 0; i < 10; i++) {
            double angle = -Math.PI / 2 + i * Math.PI / 5;
            float r = i % 2 == 0 ? outer : inner;
            float x = cx + (float) Math.cos(angle) * r;
            float y = cy + (float) Math.sin(angle) * r;
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlpha(color, alpha));
        canvas.drawPath(path, paint);
    }

    private void heart(Canvas canvas, float cx, float cy, float size, int alpha, int color) {
        path.rewind();
        path.moveTo(cx, cy + size * .8f);
        path.cubicTo(cx - size * 1.4f, cy - size * .1f,
                cx - size * .7f, cy - size * 1.1f, cx, cy - size * .35f);
        path.cubicTo(cx + size * .7f, cy - size * 1.1f,
                cx + size * 1.4f, cy - size * .1f, cx, cy + size * .8f);
        path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlpha(color, alpha));
        canvas.drawPath(path, paint);
    }

    private void sprout(Canvas canvas, float cx, float baseY, int alpha, int color) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(2.4f);
        paint.setColor(withAlpha(color, alpha));
        canvas.drawLine(cx, baseY, cx, baseY - 18f, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlpha(color, alpha));
        canvas.drawOval(cx - 13f, baseY - 20f, cx - 1f, baseY - 12f, paint);
        canvas.drawOval(cx + 1f, baseY - 24f, cx + 13f, baseY - 16f, paint);
    }

    private void snowflake(Canvas canvas, float cx, float cy, float r, int alpha, int color) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(Math.max(1.4f, r * .2f));
        paint.setColor(withAlpha(color, alpha));
        for (int i = 0; i < 3; i++) {
            double angle = i * Math.PI / 3;
            float dx = (float) Math.cos(angle) * r, dy = (float) Math.sin(angle) * r;
            canvas.drawLine(cx - dx, cy - dy, cx + dx, cy + dy, paint);
        }
    }

    private void sparkle(Canvas canvas, float cx, float cy, float r, int alpha, int color) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(Math.max(1.4f, r * .22f));
        paint.setColor(withAlpha(color, alpha));
        canvas.drawLine(cx - r, cy, cx + r, cy, paint);
        canvas.drawLine(cx, cy - r, cx, cy + r, paint);
    }

    private void diamond(Canvas canvas, float cx, float cy, float ry, float rx, int color) {
        path.rewind();
        path.moveTo(cx, cy - ry);
        path.lineTo(cx + rx, cy);
        path.lineTo(cx, cy + ry);
        path.lineTo(cx - rx, cy);
        path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawPath(path, paint);
    }

    private void bauble(Canvas canvas, float cx, float cy, float r, int alpha, int color) {
        dot(canvas, cx, cy, r, alpha, color);
        dot(canvas, cx - r * .3f, cy - r * .3f, Math.max(1f, r * .24f), alpha, SNOW);
    }

    private void dot(Canvas canvas, float cx, float cy, float r, int alpha, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlpha(color, alpha));
        canvas.drawCircle(cx, cy, r, paint);
    }

    private void triangle(Canvas canvas, float x1, float y1, float x2, float y2,
                          float x3, float y3, int color) {
        path.rewind();
        path.moveTo(x1, y1);
        path.lineTo(x2, y2);
        path.lineTo(x3, y3);
        path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawPath(path, paint);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00ffffff) | (alpha << 24);
    }
}
