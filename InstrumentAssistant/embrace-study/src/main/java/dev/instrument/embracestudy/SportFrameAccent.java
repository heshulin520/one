package dev.instrument.embracestudy;

import android.graphics.Canvas;
import android.graphics.Paint;

/**
 * Flat angular sport framing around the centre cover stage, inspired by the Ultra dashboard
 * gallery's hexagonal/chamfered blue-red frames. Purely decorative: it never moves the stage,
 * the traffic capsule, the gauges or any source-reported value, and uses solid flat strokes
 * (no glass, gradient or shadow). Hidden in lyrics mode so the five-row lyric block stays clean.
 */
final class SportFrameAccent {
    static final float STAGE_CX = 960f;
    static final float CLEARANCE = 12f;
    static final int BLUE = 0xff3d8cff;
    static final int RED = 0xffff4d4f;
    private static final float ARM = 36f, CHAMFER = 18f, STROKE = 3f;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** Left edge of the accent frame in 1920-space, exposed for geometry regression checks. */
    static float leftEdge(float stageTop, float stageBottom) {
        return STAGE_CX - ((stageBottom - stageTop) / 2f + CLEARANCE);
    }

    void draw(Canvas canvas, float reveal, float stageTop, float stageBottom, boolean lyricsVisible) {
        if (canvas == null || reveal <= 0 || lyricsVisible) return;
        float half = (stageBottom - stageTop) / 2f + CLEARANCE;
        float left = STAGE_CX - half;
        float right = STAGE_CX + half;
        float top = stageTop - CLEARANCE;
        float bottom = stageBottom + CLEARANCE;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(STROKE);
        stroke.setAlpha(Math.round(220 * Math.min(1f, reveal)));
        stroke.setColor(BLUE);
        corner(canvas, left, top, +1, +1);
        corner(canvas, left, bottom, +1, -1);
        stroke.setColor(RED);
        corner(canvas, right, top, -1, +1);
        corner(canvas, right, bottom, -1, -1);
        // Split top bar lies on the same top edge as the corner arms so the outline reads as one
        // continuous line: blue from the top-left chamfer to the centre gap, red to the right.
        float barY = top;
        stroke.setColor(BLUE);
        canvas.drawLine(left + ARM, barY, STAGE_CX - 8f, barY, stroke);
        stroke.setColor(RED);
        canvas.drawLine(STAGE_CX + 8f, barY, right - ARM, barY, stroke);
    }

    private void corner(Canvas canvas, float x, float y, float dx, float dy) {
        canvas.drawLine(x + dx * ARM, y, x + dx * CHAMFER, y, stroke);
        canvas.drawLine(x + dx * CHAMFER, y, x, y + dy * CHAMFER, stroke);
        canvas.drawLine(x, y + dy * CHAMFER, x, y + dy * ARM, stroke);
    }
}
