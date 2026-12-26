package dev.instrument.embracestudy;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;

/** Side-band additions only; the recovered theme and central navigation stay intact. */
final class FuelConsumptionPainter {
    /**
     * The stock cluster prints its own instant-fuel label and odometer along the bottom edge of the
     * display, and those texts fall inside our window. The cards are therefore lifted 85 px so the
     * two readouts no longer sit on that factory row; the playback bar (centred, x 760..1160) stays
     * clear of both cards.
     */
    static final int LEFT = 400, RIGHT = 1310, WIDTH = 210, TOP = 500, BOTTOM = 623;
    private static final float LABEL_Y = 530, VALUE_Y = 572, STATUS_Y = 602;
    /** Open segmented scale below the status line; never encloses the card (0.6.53 no-plate rule). */
    private static final float SCALE_TOP = 612f, SCALE_H = 8f, SCALE_INSET = 20f;
    private static final int SCALE_CELLS = 10, SCALE_SLOT = 0xff2c3540, SCALE_LIT = 0xff3ddc97;
    /**
     * 0.6.53: the dark rounded plate behind each readout is gone. On the car that plate was the
     * only thing masking the factory cluster underneath, and the driver asked for a transparent
     * readout, so nothing but text is painted now. A soft shadow (not a box) keeps the digits
     * legible when a bright album cover sits behind them.
     */
    private static final float SHADOW_RADIUS = 7f, SHADOW_DY = 2f;
    private static final int SHADOW_COLOR = 0xb3000000;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    void draw(Canvas canvas, FuelConsumption fuel, long now, float reveal) {
        if (reveal <= 0) return;
        float fade = Math.min(1, reveal);
        drawCard(canvas, fuel, false, LEFT, now, fade);
        drawCard(canvas, fuel, true, RIGHT, now, fade);
    }

    private void drawCard(Canvas canvas, FuelConsumption fuel, boolean average,
            int left, long now, float fade) {
        int saved = canvas.save();
        try {
            // Clip only so an unexpectedly long status string cannot spill into the music band;
            // no background is drawn inside it any more.
            canvas.clipRect(left, TOP, left + WIDTH, BOTTOM);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.DEFAULT);
            paint.setTextSize(24);
            color(0xffc4cbd2, fade);
            float center = left + WIDTH / 2f;
            canvas.drawText(average ? "平均油耗" : "瞬时油耗", center, LABEL_Y, paint);
            FuelConsumption.Reading reading = fuel.current(average, now);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(38);
            color(0xfff5f7f9, fade);
            String number = reading == null ? "--" : reading.number();
            // Keep unexpectedly large source values inside the fixed card, not the music band.
            float measured = paint.measureText(number);
            if (measured > WIDTH - 24) paint.setTextSize(38 * (WIDTH - 24) / measured);
            canvas.drawText(number, center, VALUE_Y, paint);
            paint.setTypeface(Typeface.DEFAULT);
            paint.setTextSize(22);
            color(0xffaeb8c1, fade);
            canvas.drawText(fuel.status(average, now), center, STATUS_Y, paint);
            // v0.6.183: EasyDash-inspired open segmented scale. Only a verified, calibrated
            // L/100km reading lights cells (12 L/100km full scale); raw or missing data leaves
            // every slot dark, and all four card corners stay transparent.
            paint.clearShadowLayer();
            paint.setStyle(Paint.Style.FILL);
            float scaleLeft = left + SCALE_INSET;
            float pitch = (WIDTH - SCALE_INSET * 2f) / SCALE_CELLS;
            int lit = reading != null && reading.unit == FuelConsumption.Unit.LITERS_PER_100_KM
                    ? Math.max(0, Math.min(SCALE_CELLS, Math.round(reading.value / 12f * SCALE_CELLS)))
                    : 0;
            for (int i = 0; i < SCALE_CELLS; i++) {
                float x = scaleLeft + i * pitch;
                int base = i < lit ? SCALE_LIT : SCALE_SLOT;
                paint.setColor(base);
                paint.setAlpha(Math.round((base >>> 24) * fade));
                canvas.drawRect(x, SCALE_TOP, x + pitch - 3f, SCALE_TOP + SCALE_H, paint);
            }
        } finally {
            paint.clearShadowLayer();
            canvas.restoreToCount(saved);
        }
    }

    private void color(int color, float fade) {
        paint.setColor(color);
        paint.setAlpha(Math.round((color >>> 24) * fade));
        // Text shadow instead of the removed plate: it masks nothing and survives a bright cover.
        paint.setShadowLayer(SHADOW_RADIUS, 0, SHADOW_DY, SHADOW_COLOR);
    }
}
