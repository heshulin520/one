package dev.instrument.embracestudy;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import dev.instrument.recovered.EmbraceGeometry;
import java.util.List;

/**
 * Queue carousel beside the main cover plate.
 *
 * <p>The cards are never invented: they appear only when the player publishes queue neighbours
 * (or, for the previous slots, when the cluster has already seen that artwork). QQ Music car
 * publishes its queue through MediaSession; {@link MediaSessionBridge} resolves both
 * {@code MediaDescription.getIconBitmap()} and icon URIs. A player without a queue simply shows
 * no side cards, rather than three copies of the same album.</p>
 *
 * <p>Each side holds up to {@link #DEPTH} cards in depth order (index 0 nearest the main plate).
 * Farther cards shrink, tilt away in perspective, dim and slide outward/down, so the strip reads
 * as a receding queue like the QQ Music cover carousel. The nearest card is drawn last and covers
 * the inner edge of the farther ones, producing the layered fan from the reference. Geometry stays
 * inside the centre stage: the factory gear row (y <= 55) and the header (y >= 66) are untouched,
 * and lyrics mode hides the whole strip.</p>
 *
 * <p>Driver request 2026-12-19: enlarge the queue covers and make the perspective falloff from the
 * big centre plate obvious. The main plate stays 340px across; the nearest side card grows from
 * 132px to 172px (about half the plate) and each deeper card shrinks more steeply, so the eye reads
 * centre > near > mid > far. The trapezoid on each card is narrowed harder with depth and the far
 * cards dim more, reinforcing the recession instead of looking like three flat squares.</p>
 */
final class AdjacentCovers {
    static final float CENTER_X = 960f;
    static final float MAIN_HALF = 170f;
    /** Nearest side card: enlarged to ~half the main plate so the perspective step is visible. */
    static final float CARD_SIZE = 172f;
    static final float SIDE_GAP = 22f;
    static final float TOP = 276f;
    static final float LEFT_X = CENTER_X - MAIN_HALF - SIDE_GAP - CARD_SIZE / 2f;
    static final float RIGHT_X = CENTER_X + MAIN_HALF + SIDE_GAP + CARD_SIZE / 2f;
    private static final int DEPTH = 3;
    /** Per-layer geometry, index 0 = nearest the main plate. Steeper falloff than the old 1/.84/.70. */
    private static final float[] SIZE_SCALE = {1f, .80f, .62f};
    private static final float[] DEPTH_OUT = {0f, 88f, 164f};
    private static final float[] DEPTH_DOWN = {0f, 10f, 24f};
    private static final float[] ALPHA = {.96f, .58f, .36f};
    private static final float[] DIM = {48f, 110f, 160f};
    /** Fraction by which the far (outer) edge is narrowed, faking a Y-axis perspective tilt. */
    private static final float[] PERSPECTIVE = {.22f, .32f, .42f};
    /**
     * The reference layout is asymmetric: one previous card on the left of the main plate and two
     * next cards on the right (the QQ Music cover carousel). Queue data for all three depths is
     * still kept; only the visible count differs per side.
     */
    private static final int PREV_VISIBLE = 1;
    private static final int NEXT_VISIBLE = 2;
    private static final long FADE_MS = 280L;

    private static final class Card {
        Bitmap bitmap;
        Bitmap outgoing;
        long changedAt;
        String label;
    }

    private static final class Side {
        final Card[] cards = new Card[DEPTH];
        Side() {
            for (int i = 0; i < DEPTH; i++) cards[i] = new Card();
        }
    }

    private final Side previous = new Side();
    private final Side next = new Side();
    private final Paint image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint discShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint discBody = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint discRim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint discHole = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint discGlint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Path discClip = new Path();
    private final RectF rect = new RectF();
    private final Matrix matrix = new Matrix();
    private boolean configured;

    /**
     * Driver request (2026-12-25): NetEase Cloud Music and QQ Music must not show previous/next
     * cards merely because the cluster still remembers earlier artwork. For these players the
     * side strip is driven only by covers the player itself publishes as queue neighbours; if the
     * player reports none, the strip stays empty. Players that publish queue artwork (and the
     * local library look-ahead) keep their cards unchanged.
     */
    static boolean queueOnlySideCovers(String sourcePackage) {
        if (sourcePackage == null) return false;
        return sourcePackage.startsWith("com.netease.cloudmusic")
                || sourcePackage.startsWith("com.tencent.qqmusic")
                || "com.flyme.auto.music".equals(sourcePackage);
    }

    AdjacentCovers() {
        shadow.setColor(0xff000000);
        dim.setColor(0xff000000);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(2f);
        border.setColor(0x30ffffff);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(18f);
        text.setColor(0xffdfe6ef);
    }

    void setCovers(List<Bitmap> previousArt, List<String> previousTitles,
            List<Bitmap> nextArt, List<String> nextTitles, long now) {
        for (int d = 0; d < DEPTH; d++) {
            apply(previous.cards[d], at(previousArt, d), at(previousTitles, d), now);
            apply(next.cards[d], at(nextArt, d), at(nextTitles, d), now);
        }
        configured = true;
    }

    private static <T> T at(List<T> list, int index) {
        return list != null && index < list.size() ? list.get(index) : null;
    }

    private static void apply(Card card, Bitmap art, String title, long now) {
        if (card.bitmap == art) return;
        card.outgoing = card.bitmap;
        card.bitmap = art != null && !art.isRecycled() ? art : null;
        card.label = title == null || title.trim().isEmpty() ? null : title;
        card.changedAt = now;
    }

    void clear() {
        for (int d = 0; d < DEPTH; d++) {
            previous.cards[d].bitmap = previous.cards[d].outgoing = null;
            next.cards[d].bitmap = next.cards[d].outgoing = null;
        }
        configured = false;
    }

    void draw(Canvas canvas, long now, float reveal, boolean visible) {
        float fade = EmbraceGeometry.clamp(reveal, 1);
        if (!configured || !visible || fade <= 0.004f) return;
        // Far to near, so the nearest card overlaps the inner edge of the ones behind it.
        // Left shows only the nearest previous card; right shows the two nearest next cards,
        // matching the asymmetric QQ Music reference (one cover left, two right of the plate).
        for (int d = PREV_VISIBLE - 1; d >= 0; d--) {
            float size = CARD_SIZE * SIZE_SCALE[d];
            float cy = TOP + CARD_SIZE / 2f + DEPTH_DOWN[d];
            float prevCx = LEFT_X - DEPTH_OUT[d];
            drawSide(canvas, previous.cards[d], prevCx, cy, size, -1, PERSPECTIVE[d],
                    ALPHA[d], DIM[d], now, fade, d == 0, false);
        }
        for (int d = NEXT_VISIBLE - 1; d >= 0; d--) {
            float size = CARD_SIZE * SIZE_SCALE[d];
            float cy = TOP + CARD_SIZE / 2f + DEPTH_DOWN[d];
            float nextCx = RIGHT_X + DEPTH_OUT[d];
            // The far right card carries the printed silver CD motif from the reference album.
            drawSide(canvas, next.cards[d], nextCx, cy, size, 1, PERSPECTIVE[d],
                    ALPHA[d], DIM[d], now, fade, d == 0, d == 1);
        }
    }

    private void drawSide(Canvas canvas, Card card, float cx, float cy, float size, int side,
            float perspective, float baseAlpha, float dimAlpha, long now, float reveal,
            boolean showLabel, boolean showDisc) {
        if (card.bitmap == null && card.outgoing == null) return;
        float progress = EmbraceGeometry.reveal((now - card.changedAt) / (float) FADE_MS, 0, 1);
        if (card.outgoing != null && card.bitmap != null) {
            float outgoing = 1f - progress;
            if (outgoing > 0.01f) {
                drawPerspective(canvas, card.outgoing, cx - side * 14f * outgoing, cy, size,
                        side, perspective, baseAlpha * outgoing * .55f, dimAlpha, false);
            }
        }
        if (card.bitmap != null) {
            float dx = side * 14f * (1f - progress);
            float alpha = reveal * baseAlpha * (.7f + .3f * progress);
            drawPerspective(canvas, card.bitmap, cx + dx, cy, size, side, perspective,
                    alpha, dimAlpha, showDisc);
            if (showLabel && card.label != null && !card.label.isEmpty()) {
                text.setAlpha(Math.round(180 * alpha));
                canvas.drawText(card.label, cx + dx, cy + size / 2f + 26f, text);
            }
        }
        card.outgoing = null;
        text.setAlpha(255);
    }

    /**
     * Draw one artwork card with the outer edge narrowed into a trapezoid. The source square is
     * mapped to four corners: on the right side the far edge is the right one, on the left side it
     * is the left one. A drop shadow, tinted artwork, dimming wash and hairline border complete the
     * card; the whole transform is confined to a save/restore.
     */
    private void drawPerspective(Canvas canvas, Bitmap art, float cx, float cy, float size,
            int side, float perspective, float alpha, float dimAlpha, boolean showDisc) {
        if (alpha <= 0.004f || art == null || art.isRecycled()) return;
        float near = size / 2f;
        float far = size / 2f * (1f - perspective);
        float[] src = { 0f, 0f, size, 0f, size, size, 0f, size };
        float[] dst = side > 0
                ? new float[] { cx - near, cy - near, cx + near, cy - far,
                        cx + near, cy + far, cx - near, cy + near }
                : new float[] { cx - near, cy - far, cx + near, cy - near,
                        cx + near, cy + near, cx - near, cy + far };
        matrix.reset();
        matrix.setPolyToPoly(src, 0, dst, 0, 4);
        canvas.save();
        try {
            canvas.concat(matrix);
            rect.set(0f, 0f, size, size);
            shadow.setAlpha(Math.round(46 * alpha));
            canvas.drawRoundRect(-3f, -3f, size + 3f, size + 3f, 16f, 16f, shadow);
            canvas.save();
            try {
                path.rewind();
                path.addRoundRect(rect, 14f, 14f, Path.Direction.CW);
                canvas.clipPath(path);
                image.setAlpha(Math.round(255 * alpha));
                canvas.drawBitmap(art, null, rect, image);
                dim.setAlpha(Math.round(dimAlpha * alpha));
                canvas.drawRect(rect, dim);
                if (showDisc) drawVinylDisc(canvas, size, alpha);
            } finally {
                canvas.restore();
            }
            border.setAlpha(Math.round(70 * alpha));
            canvas.drawRoundRect(rect, 14f, 14f, border);
        } finally {
            canvas.restore();
        }
    }

    /**
     * Prints a small silver CD on the artwork, like the disc shown on the reference album cover.
     * Everything is drawn in the card's local (already perspective-transformed) coordinates so the
     * disc tilts with the card. It is a radial metal gradient, concentric data tracks, a centre
     * hole and a soft sheen sweeping across the surface.
     */
    private void drawVinylDisc(Canvas canvas, float size, float alpha) {
        float cx = size * .70f;
        float cy = size * .66f;
        float r = size * .24f;
        if (r < 6f) return;

        // Contact shadow, offset down-right to lift the disc off the artwork.
        discShadow.setColor(0xff000000);
        discShadow.setAlpha(Math.round(70 * alpha));
        canvas.drawCircle(cx + r * .10f, cy + r * .12f, r * 1.02f, discShadow);

        // Metal body: dark rim -> bright silver -> light centre, a classic CD sheen.
        int[] colors = { 0xff8d949c, 0xffe8ecef, 0xffaeb6bf, 0xfff3f5f7, 0xffc3cad1 };
        float[] stops = { 0f, .28f, .55f, .78f, 1f };
        discBody.setShader(new RadialGradient(cx, cy, r, colors, stops, Shader.TileMode.CLAMP));
        discBody.setAlpha(Math.round(255 * alpha));
        canvas.drawCircle(cx, cy, r, discBody);

        // Concentric data tracks: faint dark rings between the label and the outer rim.
        discRim.setStyle(Paint.Style.STROKE);
        discRim.setColor(0xff707880);
        discRim.setStrokeWidth(Math.max(.6f, size * .006f));
        for (int i = 1; i <= 4; i++) {
            discRim.setAlpha(Math.round(46 * alpha));
            canvas.drawCircle(cx, cy, r * (.42f + i * .12f), discRim);
        }
        // Outer rim highlight.
        discRim.setColor(0xfff8fafc);
        discRim.setAlpha(Math.round(120 * alpha));
        canvas.drawCircle(cx, cy, r * .96f, discRim);

        // Centre hole with a small bright hub ring.
        discHole.setStyle(Paint.Style.FILL);
        discHole.setColor(0xff2a3038);
        discHole.setAlpha(Math.round(230 * alpha));
        canvas.drawCircle(cx, cy, r * .15f, discHole);
        discRim.setColor(0xfff2f5f8);
        discRim.setAlpha(Math.round(150 * alpha));
        discRim.setStrokeWidth(Math.max(.5f, size * .005f));
        canvas.drawCircle(cx, cy, r * .19f, discRim);

        // Sweep highlight across the disc, clipped to its circle. Uses a dedicated path so the
        // reusable card clipping path is not disturbed inside the active clip stack.
        int[] sweepColors = { 0x00000000, 0x66ffffff, 0x00000000, 0x4dffffff, 0x00000000 };
        discGlint.setShader(new SweepGradient(cx, cy, sweepColors, null));
        discGlint.setAlpha(Math.round(190 * alpha));
        canvas.save();
        try {
            discClip.rewind();
            discClip.addCircle(cx, cy, r * .98f, Path.Direction.CW);
            canvas.clipPath(discClip);
            canvas.drawCircle(cx, cy, r, discGlint);
        } finally {
            canvas.restore();
        }
        discBody.setShader(null);
        discGlint.setShader(null);
    }
}
