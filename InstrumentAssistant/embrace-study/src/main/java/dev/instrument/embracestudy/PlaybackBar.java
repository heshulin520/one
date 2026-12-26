package dev.instrument.embracestudy;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import dev.instrument.recovered.EmbraceGeometry;
import java.util.Locale;

/**
 * Playback progress bar shared by every cover/lyric state of the fixed inset view.
 *
 * <p>This is an original addition to the study host. It is not recovered from the reference
 * package and reuses none of its drawing routines. Only the geometry is mirrored: the recovered
 * lyric band was clipped between y 233 and y 571, and 0.6.79 lifts the whole centre block
 * (header, cover stage, spectrum and this bar) by 68 design px, so the band bottom is 503 and
 * the bar follows it at 503 + 37 = 540.
 *
 * <p>The bar is deliberately stateless. A time-based fade would freeze half-visible, because the
 * demo clock stops while paused and a paused view repaints only once per control change.
 */
final class PlaybackBar {
    private static final float CENTER_X = 960f;
    /** Recovered lyric band bottom (571) minus the 68px capsule-height lift applied to the block. */
    // 0.6.191: the two-row lyric strip sits under the cover and the spectrum is 588..610;
    // lower the bar 4 px to y618 (8 px below the spectrum bottom) so the track and time labels
    // no longer crowd the spectrum / rolling lyrics, while still clearing the bottom capsule (631).
    private static final float BAND_BOTTOM = MusicSpectrum.BOTTOM;
    private static final float BAR_Y = BAND_BOTTOM + 8f;
    private static final float TRACK_HEIGHT = 6f;
    private static final float TRACK_WIDTH = 400f;
    private static final float LABEL_GAP = 16f;
    private static final float LABEL_SIZE = 22f;
    private static final float KNOB_RADIUS = 5.5f;
    static final String UNKNOWN_TIME = "--:--";

    private final Paint shape = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);

    PlaybackBar() {
        label.setTypeface(Typeface.DEFAULT);
        label.setTextSize(LABEL_SIZE);
        label.setColor(0xffffffff);
    }

    /**
     * @param positionMs    local media position, or the demo clock inside the demo loop
     * @param durationMs    local media duration, or the demo loop length; zero means unknown
     * @param accent        cover-derived accent, already smoothed by the caller
     * @param reveal        entrance reveal, so the bar fades in with the first frame
     */
    void draw(Canvas canvas, long positionMs,
            long durationMs, int accent, float reveal) {
        float fade = EmbraceGeometry.clamp(reveal, 1);
        if (fade <= 0.004f) return;
        long position = Math.max(0, positionMs);
        float progress = durationMs > 0 ? EmbraceGeometry.clamp(position / (float) durationMs, 1) : 0f;
        float width = TRACK_WIDTH;
        float left = CENTER_X - width / 2;
        float right = CENTER_X + width / 2;
        float top = BAR_Y - TRACK_HEIGHT / 2;
        float bottom = BAR_Y + TRACK_HEIGHT / 2;
        float radius = TRACK_HEIGHT / 2;

        shape.setStyle(Paint.Style.FILL);
        shape.setColor(0xffffffff);
        shape.setAlpha(Math.round(46 * fade));
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, shape);
        if (progress > 0) {
            shape.setColor(accent);
            shape.setAlpha(Math.round(235 * fade));
            canvas.drawRoundRect(left, top, Math.max(left + TRACK_HEIGHT, left + width * progress),
                    bottom, radius, radius, shape);
        }
        float knobX = left + width * progress;
        shape.setColor(0xffffffff);
        shape.setAlpha(Math.round(235 * fade));
        canvas.drawCircle(knobX, BAR_Y, KNOB_RADIUS, shape);

        float baseline = BAR_Y - (label.descent() + label.ascent()) / 2;
        label.setAlpha(Math.round(150 * fade));
        label.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(format(position), left - LABEL_GAP, baseline, label);
        label.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(durationMs > 0 ? format(durationMs) : UNKNOWN_TIME, right + LABEL_GAP, baseline, label);
        label.setTextAlign(Paint.Align.CENTER);
    }

    /** Bar centre line in the 1920 x 720 design canvas; exposed for pixel checks only. */
    static float barY() { return BAR_Y; }

    static float trackWidth() { return TRACK_WIDTH; }

    static String format(long millis) {
        long seconds = Math.max(0, Math.round(millis / 1000f));
        return String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60);
    }
}
