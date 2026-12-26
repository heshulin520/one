package dev.instrument.embracestudy;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import java.util.Locale;

/** A bounded top-left card, separate from music, TMC progress and traffic-light direction. */
final class NavigationGuidancePainter {
    static final int LEFT = 340, TOP = 34, RIGHT = 715, BOTTOM = 124;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();
    private Typeface referenceTypeface;

    void setReferenceTypeface(Typeface typeface) { referenceTypeface = typeface; }

    void draw(Canvas canvas, NavigationGuidance guidance, long now, float reveal) {
        draw(canvas, guidance, now, reveal, true);
    }

    void drawContent(Canvas canvas, NavigationGuidance guidance, long now, float reveal) {
        draw(canvas, guidance, now, reveal, false);
    }

    /**
     * Text-only junction snapshot printed above the compact traffic-light capsule on the parked
     * cluster. No frosted card, rim or arrow: the turn arrow already lives inside the signal disc.
     * Two lines - distance + turn, then an explicit "路口信息" line with the road name - anchored
     * at the capsule's left edge. {@code held} means the 30407 message itself has expired but a
     * source-reported light is still live, so the last decoded junction stays readable for the
     * whole approach instead of disappearing after five seconds.
     */
    void drawTextOnly(Canvas canvas, NavigationGuidance guidance, long now, float reveal,
            int left, int firstBaseline, boolean held) {
        drawTextOnly(canvas, guidance, now, reveal, left, firstBaseline, held, null);
    }

    /**
     * @param directions source-reported lane directions from the current 80194 light group; null
     *                   keeps the single 30407 turn label. Multiple directions are deduplicated in
     *                   wire order, so "left / straight / right" reads exactly as reported.
     */
    void drawTextOnly(Canvas canvas, NavigationGuidance guidance, long now, float reveal,
            int left, int firstBaseline, boolean held, int[] directions) {
        if (guidance == null || reveal <= 0 || (!held && !guidance.visible(now))) return;
        String[] lines = junctionDisplayLines(guidance, directions);
        int saved = canvas.save();
        try {
            paint.setTextAlign(Paint.Align.LEFT);
            Typeface base = referenceTypeface != null ? referenceTypeface : Typeface.DEFAULT_BOLD;
            paint.setTypeface(base);
            // A three-direction line is longer than the single reference turn; shrink just enough
            // to fit the same capsule-width column instead of truncating the extra directions.
            float size = 38f;
            paint.setTextSize(size);
            float maxWidth = 284f;
            while (paint.measureText(lines[0]) > maxWidth && size > 26f) {
                size -= 2f;
                paint.setTextSize(size);
            }
            color(0xfff2f5f8, reveal);
            text(canvas, lines[0], left, firstBaseline, maxWidth);
            paint.setTypeface(referenceTypeface != null ? referenceTypeface : Typeface.DEFAULT);
            paint.setTextSize(27);
            color(0xffc9d1d8, reveal);
            text(canvas, lines[1], left, firstBaseline + 34, maxWidth);
        } finally {
            paint.setTypeface(Typeface.DEFAULT);
            canvas.restoreToCount(saved);
        }
    }

    /** Exact reference wording: "260m 右转" then the bare road name, no card and no prefix. */
    static String[] junctionLines(NavigationGuidance guidance) {
        return junctionLines(guidance, null);
    }

    /**
     * v0.6.184: when the real light group reports multiple directions, keep every reported turn
     * ahead of the road name by moving the extra directions to the second line. A single direction
     * keeps the exact original two-line layout and pixel baseline.
     */
    static String[] junctionDisplayLines(NavigationGuidance guidance, int[] directions) {
        String[] lines = junctionLines(guidance, directions);
        if (directions == null || directions.length <= 1) return lines;
        // junctionLines() puts the first direction on the first line after a single space and
        // separates additional directions with " · "; keep that distance + first-turn line intact.
        String[] parts = lines[0].split(" · ");
        if (parts.length <= 1) return lines;
        StringBuilder rest = new StringBuilder();
        for (int i = 1; i < parts.length; i++) {
            if (rest.length() > 0) rest.append(" · ");
            rest.append(parts[i]);
        }
        return new String[]{parts[0], rest + " · " + lines[1]};
    }

    /** Adds every source-reported direction to the first line; never invents an unreported one. */
    static String[] junctionLines(NavigationGuidance guidance, int[] directions) {
        String distance = guidance.distanceMeters < 1000 ? guidance.distanceMeters + "m"
                : String.format(Locale.US, "%.1fkm", guidance.distanceMeters / 1000f);
        java.util.LinkedHashSet<String> turns = new java.util.LinkedHashSet<>();
        if (directions != null) {
            for (int direction : directions) {
                String label = TrafficLightBadge.labelForDirection(direction);
                if (label != null) turns.add(label);
            }
        }
        if (turns.isEmpty() && guidance != null) turns.add(guidance.label());
        StringBuilder first = new StringBuilder(distance);
        boolean firstTurn = true;
        for (String turn : turns) {
            first.append(firstTurn ? " " : " · ").append(turn);
            firstTurn = false;
        }
        String road = guidance == null || guidance.nextRoad.isEmpty() ? "路名未上报" : guidance.nextRoad;
        return new String[]{first.toString(), road};
    }

    /** Source-reported lane directions in wire order, deduplicated and safe to print. */
    static int[] junctionDirections(TrafficLightCountdown countdown) {
        if (countdown == null || countdown.mode != TrafficLightCountdown.Mode.LIVE) return null;
        java.util.LinkedHashSet<Integer> values = new java.util.LinkedHashSet<>();
        if (countdown.direction >= 0 && TrafficLightBadge.labelForDirection(countdown.direction) != null)
            values.add(countdown.direction);
        for (TrafficLightCountdown.Slot slot : countdown.slots) {
            if (slot != null && TrafficLightBadge.labelForDirection(slot.direction) != null)
                values.add(slot.direction);
        }
        if (values.isEmpty()) return null;
        int[] out = new int[values.size()];
        int i = 0;
        for (int value : values) out[i++] = value;
        return out;
    }

    private void draw(Canvas canvas, NavigationGuidance guidance, long now, float reveal, boolean background) {
        if (guidance == null || !guidance.visible(now) || reveal <= 0) return;
        int saved = canvas.save();
        try {
            canvas.clipRect(LEFT, TOP, RIGHT, BOTTOM);
            if (background) {
                color(0xee101418, reveal);
                canvas.drawRoundRect(LEFT, TOP, RIGHT, BOTTOM, 24, 24, paint);
            }
            drawArrow(canvas, guidance.turn, reveal);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(28);
            color(0xffeff2f5, reveal);
            String distance = guidance.distanceMeters < 1000 ? guidance.distanceMeters + " m"
                    : String.format(Locale.US, "%.1f km", guidance.distanceMeters / 1000f);
            text(canvas, distance + "  " + guidance.label(), LEFT + 92, TOP + 38, RIGHT - LEFT - 108);
            paint.setTypeface(Typeface.DEFAULT);
            paint.setTextSize(19);
            color(0xffbfc7cf, reveal);
            text(canvas, "导航上报 · " + (guidance.nextRoad.isEmpty() ? "未提供路名" : guidance.nextRoad),
                    LEFT + 92, TOP + 70, RIGHT - LEFT - 108);
        } finally { canvas.restoreToCount(saved); }
    }

    private void text(Canvas canvas, String value, float x, float y, float width) {
        if (paint.measureText(value) > width) {
            int count = paint.breakText(value, true, width - paint.measureText("..."), null);
            value = value.substring(0, count) + "...";
        }
        canvas.drawText(value, x, y, paint);
    }

    private void drawArrow(Canvas canvas, NavigationGuidance.Turn turn, float fade) {
        if (turn == NavigationGuidance.Turn.UNKNOWN || turn == NavigationGuidance.Turn.ROUNDABOUT
                || turn == NavigationGuidance.Turn.EXIT_ROUNDABOUT || turn == NavigationGuidance.Turn.ARRIVE)
            return; // Do not invent unsupported roundabout geometry or exit directions.
        int saved = canvas.save();
        try {
            canvas.translate(LEFT + 47, TOP + 45);
            boolean right = turn == NavigationGuidance.Turn.RIGHT || turn == NavigationGuidance.Turn.SLIGHT_RIGHT
                    || turn == NavigationGuidance.Turn.SHARP_RIGHT || turn == NavigationGuidance.Turn.KEEP_RIGHT;
            if (right) canvas.scale(-1, 1);
            color(0xff8ad7f8, fade);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(8);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            arrow.rewind();
            arrow.moveTo(0, 25);
            if (turn == NavigationGuidance.Turn.STRAIGHT) {
                arrow.lineTo(0, -25);
                arrow.moveTo(-12, -12); arrow.lineTo(0, -25); arrow.lineTo(12, -12);
            } else if (turn == NavigationGuidance.Turn.UTURN) {
                arrow.lineTo(0, -9); arrow.cubicTo(0, -30, -25, -30, -25, -9);
                arrow.lineTo(-25, 10);
                arrow.moveTo(-36, 0); arrow.lineTo(-25, 10); arrow.lineTo(-14, 0);
            } else {
                // Diagonal turns retain their distinct text; only verified left/right orientation is drawn.
                arrow.lineTo(0, -10); arrow.lineTo(-25, -10);
                arrow.moveTo(-13, -22); arrow.lineTo(-25, -10); arrow.lineTo(-13, 2);
            }
            canvas.drawPath(arrow, paint);
        } finally {
            paint.setStyle(Paint.Style.FILL);
            canvas.restoreToCount(saved);
        }
    }

    private void color(int color, float fade) {
        paint.setColor(color);
        paint.setAlpha(Math.round((color >>> 24) * Math.max(0, Math.min(1, fade))));
    }
}
