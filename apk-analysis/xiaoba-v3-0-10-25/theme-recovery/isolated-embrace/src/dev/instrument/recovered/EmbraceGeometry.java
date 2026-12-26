package dev.instrument.recovered;

/**
 * Geometry recovered from the original t00 fields and View projection helpers.
 * This is an offline study component, not a vehicle display adapter.
 */
public final class EmbraceGeometry {
    public static final EmbraceGeometry STANDARD = new EmbraceGeometry(
            190, 1730, 100, 540, 60, true, 350, 300, 1570, 300, 104, 185, 252);
    public static final EmbraceGeometry INSET = new EmbraceGeometry(
            300, 1620, 100, 540, 60, true, 460, 300, 1460, 300, 104, Float.NaN, Float.NaN);
    public static final EmbraceGeometry COMPACT = new EmbraceGeometry(
            622, 1298, 150, 560, 40, false, 740, 215, 1180, 215, 52, 312, 408);
    /**
     * Parked projection against a stock cluster that keeps drawing its own gauges: the arc is
     * flattened and pushed to the outer edges (apex roughly x=250 / 1670 instead of 385 / 1535),
     * so it hugs the bezel instead of sitting on the factory scale ring. The number anchors are
     * only used when the caller still asks for readouts.
     */
    public static final EmbraceGeometry EDGE_SAFE = new EmbraceGeometry(
            180, 1740, 90, 546, 70, true, 316, 452, 1604, 452, 92, Float.NaN, Float.NaN);
    /**
     * Outermost layout: the scale sits closer to the bezel than any readout, which is the order the
     * reference dashboard uses (ticks outside, speed/rpm digits inside). Labels therefore point
     * inward ({@code labelsInside=false}) and the arc is shallower, so the band between the two
     * scales stays free for the centre card.
     */
    /**
     * Outermost layout, pulled inward far enough to clear the factory scale. The cluster under the
     * transparent window already prints its own tick column near x 120..180 and its own numbers at
     * x≈220; an apex at 180 put our ticks at 186..206 and our labels at 228, i.e. straight on top of
     * both. 240 moves the tick band to 246..266 and the labels to 288, which is past the factory
     * label column and still left of the speed readout at 460..560.
     *
     * <p>Vertical span is kept at the original 440 px with the original depth of 36, so the radius
     * stays 690.2 and the arc is exactly as large as it was before: shrinking either one (depth 32
     * with a 400 px span gave radius 641) made the whole dial read as smaller on the car. Only the
     * band is shifted up by 35 px (140/580 -> 105/545) so the lower labels clear the factory
     * fuel/range bar. Left/right anchors must not move: 240 / 1680 is what clears the factory
     * tick and number columns.
     */
    public static final EmbraceGeometry OUTSIDE = new EmbraceGeometry(
            170, 1750, 85, 525, 36, false, 440, 280, 1480, 280, 104, Float.NaN, Float.NaN);

    /**
     * Same shape as {@code base} but shifted, re-spanned, re-depthed and re-sized, so the parked
     * page can be tuned against the real cluster without rebuilding: every parameter below is the
     * one that actually changes what the eye reads as "how big / how far in / how low".
     *
     * @param dx     positive moves both apexes outward (towards the bezel), negative inward
     * @param dy     positive moves the whole band down, negative up
     * @param span   vertical span in px; depth and span together determine the radius
     * @param depth  arc depth in px; smaller means a flatter arc with a larger radius
     * @param numberSize digit size in px
     */
    public static EmbraceGeometry tuned(EmbraceGeometry base, float dx, float dy, float span,
            float depth, float numberSize) {
        float top = (base.topY + base.bottomY) / 2f - span / 2f + dy;
        return new EmbraceGeometry(base.leftX + dx, base.rightX - dx, top, top + span, depth,
                base.labelsInside, base.leftNumberX + dx, base.leftNumberY + dy,
                base.rightNumberX - dx, base.rightNumberY + dy, numberSize,
                Float.NaN, Float.NaN);
    }

    public final float leftX, rightX, topY, bottomY, depth;
    public final boolean labelsInside;
    public final float leftNumberX, leftNumberY, rightNumberX, rightNumberY, numberSize;
    public final float gapStartY, gapEndY;
    public final float radius, centerY, halfAngle;

    private EmbraceGeometry(float leftX, float rightX, float topY, float bottomY,
            float depth, boolean labelsInside, float leftNumberX, float leftNumberY,
            float rightNumberX, float rightNumberY, float numberSize,
            float gapStartY, float gapEndY) {
        this.leftX = leftX;
        this.rightX = rightX;
        this.topY = topY;
        this.bottomY = bottomY;
        this.depth = depth;
        this.labelsInside = labelsInside;
        this.leftNumberX = leftNumberX;
        this.leftNumberY = leftNumberY;
        this.rightNumberX = rightNumberX;
        this.rightNumberY = rightNumberY;
        this.numberSize = numberSize;
        this.gapStartY = gapStartY;
        this.gapEndY = gapEndY;
        float halfHeight = (bottomY - topY) / 2f;
        radius = (depth * depth + halfHeight * halfHeight) / (depth * 2f);
        centerY = (topY + bottomY) / 2f;
        halfAngle = (float) Math.toDegrees(Math.asin(halfHeight / radius));
    }

    public float centerX(boolean right) {
        return right ? rightX - radius : leftX + radius;
    }

    // Original lOlI: the two scales traverse the arc in opposite directions.
    public float angle(float fraction, boolean right) {
        return right ? halfAngle - 2f * halfAngle * fraction
                : halfAngle * 2f * fraction + (180f - halfAngle);
    }

    public float x(float fraction, float radialOffset, boolean right) {
        return (radius + radialOffset) * (float) Math.cos(Math.toRadians(angle(fraction, right)))
                + centerX(right);
    }

    public float y(float fraction, float radialOffset, boolean right) {
        return (radius + radialOffset) * (float) Math.sin(Math.toRadians(angle(fraction, right)))
                + centerY;
    }

    public boolean hidesPoint(float fraction, boolean right) {
        float y = y(fraction, 0, right);
        return right && !Float.isNaN(gapStartY) && y > gapStartY && y < gapEndY;
    }

    public float[][] segments(float from, float to, boolean right) {
        if (!right || Float.isNaN(gapStartY)) {
            return to > from ? new float[][] {{from, to}} : new float[0][];
        }
        // Preserve llIO's original linear Y-to-fraction split, not asin inversion.
        float before = clamp(1f - (gapEndY - topY) / (bottomY - topY), 1);
        float after = clamp(1f - (gapStartY - topY) / (bottomY - topY), 1);
        float firstEnd = Math.min(to, before);
        float secondStart = Math.max(from, after);
        boolean first = firstEnd > from;
        boolean second = to > secondStart;
        if (first && second) return new float[][] {{from, firstEnd}, {secondStart, to}};
        if (first) return new float[][] {{from, firstEnd}};
        if (second) return new float[][] {{secondStart, to}};
        return new float[0][];
    }

    public static float clamp(float value, float maximum) {
        return Math.max(0, Math.min(maximum, value));
    }

    public static float reveal(float progress, float start, float duration) {
        float value = clamp((progress - start) / duration, 1);
        return (3f - value * 2f) * (value * value);
    }

    public static float startupSweep(float progress) {
        if (progress >= 1 || progress < .38f || progress > .84f) {
            return progress >= 1 ? -1 : 0;
        }
        float value = (progress - .38f) / .46f;
        float triangle = value < .5f ? value * 2f : (1f - value) * 2f;
        return (3f - triangle * 2f) * (triangle * triangle);
    }

    public static float[] backgroundRect(long uptimeMillis) {
        float phase = (uptimeMillis % 44000L) / 44000f;
        if (phase >= .5f) phase = 1f - phase;
        phase *= 2f;
        float smooth = (3f - phase * 2f) * (phase * phase);
        float scale = .12f * smooth + 1.02f;
        float cx = 150f * smooth + 890f;
        float cy = 50f * smooth + 340f;
        return new float[] {cx - 1200f * scale, cy - 850f * scale,
                cx + 1200f * scale, cy + 850f * scale};
    }
}
