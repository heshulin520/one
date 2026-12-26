package dev.instrument.embracestudy;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import dev.instrument.recovered.EmbraceGeometry;

/**
 * Cluster music visualiser rendered from the player's 16 log-spaced FFT bands.
 *
 * <p>The reference is the "line" equaliser seen in the QQ Music / Baidu how-to player: bottom-
 * aligned vertical bars whose heights follow the live audio. v0.6.115 shapes each of the 36
 * spaced stripes as a tapered sliver: full width at the base, a gentle waist, then a soft round
 * cap at the crest, so each bar reads as a rounded needle instead of a flat rectangle or a
 * razor-sharp point. The 16-band data path,
 * sine easing and 91-sample interpolation seam from the QQ Music shader are preserved exactly; a
 * steady FFT frame holds a steady shape and motion comes only from changing audio, never a clock.
 * With no capture the bars lie low; in lyrics mode the whole band is hidden.
 *
 * <p>Geometry constants (LEFT/RIGHT/TOP/BOTTOM, 16 source bands, 91 interpolated samples,
 * GAP_SCALE) are preserved so every caller and the data-path test seam stay unchanged.
 */
final class MusicSpectrum {
    static final float CENTER_X = 960f;
    static final float LEFT = 760f;
    static final float RIGHT = 1160f;
    /**
     * The two-row 34 px BOLD lyric strip sits between the cover stage (ends 512) and this row:
     * v0.6.187's strip occupies y 514..584 (70 px for current + upcoming line at 35 px pitch),
     * leaving a 4 px gap above the trimmed spectrum band (588..610, height 22). Playback bar
     * follows 8 px below at y618 and still clears the bottom navigation capsule (631).
     */
    static final float TOP = 588f;
    static final float BOTTOM = 610f;

    static final int SOURCE_BANDS = AudioSpectrumSource.BAND_COUNT;
    static final int INSERT_COUNT = 5;
    static final int BAR_COUNT = SOURCE_BANDS + (SOURCE_BANDS - 1) * INSERT_COUNT;
    static final float GAP_SCALE = 1.0f;
    private static final float IDLE = 0.06f;

    /**
     * Spaced bars, not a dense hairline array: 36 slivers across the 400 px design band leave a
     * visible gap between neighbours so each bar reads as an independent pulsing element. They are
     * still resampled across all 91 interpolated shader samples, so the whole FFT range is covered.
     */
    static final int LINE_COUNT = 36;
    // v0.6.187: a slightly broader base (7.2 vs 6.4) keeps the tapered crest distinguishable
    // from the base in the trimmed 22 px band while the round-crest ratio stays untouched.
    private static final float BASE_WIDTH = 7.2f;    // full width at the bottom of a sliver
    private static final float WAIST_FACTOR = 0.86f; // width at the waist, just before the taper
    private static final float WAIST_FRACTION = 0.46f; // portion of bar height below the waist
    private static final float TIP_FACTOR = 0.44f;   // round crest half-width / bar half-width
    private static final float LINE_HEIGHT = 0.94f;  // of the band height at full energy
    private static final float IDLE_HEIGHT = 0.10f;  // floor so the row never disappears
    private static final float GLOW_ALPHA = 0.13f;
    private static final float GLOW_EXPAND = 2.0f;   // extra half-width for the soft bloom pass
    private static final float LINE_ALPHA = 0.97f;

    private static final int[] GRADIENT_COLORS = {
            0xffc9b3ff, 0xff9aa8ff, 0xff7ab8ff
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float[] lastBands;

    MusicSpectrum() {
        paint.setStyle(Paint.Style.FILL);
    }

    /** Production path: reads the live output-mix FFT when music is playing. */
    void draw(Canvas canvas, long now, boolean playing, float reveal) {
        if (!playing) {
            drawBands(canvas, null, reveal);
            return;
        }
        float[] live = AudioSpectrumSource.get().bands(true);
        drawBands(canvas, live, reveal);
    }

    /** Test seam: render a supplied 16-band FFT frame without needing an audio device. */
    void draw(Canvas canvas, long now, boolean playing, float reveal, float[] liveBands) {
        if (!playing) drawBands(canvas, null, reveal);
        else if (liveBands == null) draw(canvas, now, true, reveal);
        else drawBands(canvas, liveBands, reveal);
    }

    private void drawBands(Canvas canvas, float[] source, float reveal) {
        float fade = EmbraceGeometry.clamp(reveal, 1);
        if (fade <= 0.004f) return;
        float[] bands = idleBands();
        if (source != null && source.length >= SOURCE_BANDS) {
            bands = new float[SOURCE_BANDS];
            System.arraycopy(source, 0, bands, 0, SOURCE_BANDS);
        }
        lastBands = bands;
        float[] visual = interpolate(bands);

        float width = RIGHT - LEFT;
        float height = BOTTOM - TOP;
        float baseline = BOTTOM - 2f;
        float step = width / LINE_COUNT;

        LinearGradient gradient = new LinearGradient(LEFT, 0, RIGHT, 0,
                GRADIENT_COLORS, new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        paint.setShader(gradient);

        // A faint wide pass gives each sliver a soft bloom; the narrow pass keeps a crisp core.
        paint.setAlpha(Math.round(255 * Math.min(1f, fade * GLOW_ALPHA)));
        drawTaperedBars(canvas, visual, baseline, height, step, BASE_WIDTH / 2f + GLOW_EXPAND);

        paint.setAlpha(Math.round(255 * Math.min(1f, fade * LINE_ALPHA)));
        drawTaperedBars(canvas, visual, baseline, height, step, BASE_WIDTH / 2f);

        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
    }

    /**
     * Bottom-aligned tapered slivers: height carries FFT energy, width eases from full at the base
     * through a round shoulder to a small round cap at the crest, so the tip is softened rather
     * than razor sharp. Each bar is resampled from the 91-slot interpolation so a sparse array
     * still covers the entire frequency range; using the raw bar index would only read the left
     * 36 samples. The small energy floor keeps the row visible at rest, but the visible motion is
     * driven by live audio, not by a clock.
     */
    private void drawTaperedBars(Canvas canvas, float[] visual, float baseline, float height,
            float step, float halfWidth) {
        for (int i = 0; i < LINE_COUNT; i++) {
            float x = LEFT + (i + 0.5f) * step;
            float samplePos = LINE_COUNT > 1 ? i * (BAR_COUNT - 1f) / (LINE_COUNT - 1) : 0f;
            int lo = Math.min(BAR_COUNT - 1, (int) samplePos);
            int hi = Math.min(BAR_COUNT - 1, lo + 1);
            float frac = samplePos - lo;
            float level = visualValue(visual, lo) * (1f - frac) + visualValue(visual, hi) * frac;
            float energy = (0.08f + 0.92f * level) * envelope(x);
            float top = baseline - height * (IDLE_HEIGHT + energy * (LINE_HEIGHT - IDLE_HEIGHT));

            float barHeight = baseline - top;
            float waistY = baseline - barHeight * WAIST_FRACTION;
            // Round cap: the crest keeps a small curved head instead of a mathematical point.
            // The radius follows the stroke half-width so core and bloom end in the same soft
            // silhouette; short idle bars clamp it to a fraction of their own height.
            float tipRadius = Math.min(halfWidth * TIP_FACTOR, barHeight * 0.2f);
            float tipY = top + tipRadius;
            float shoulderX = halfWidth * WAIST_FACTOR;
            float shoulderY = tipY + tipRadius * 1.2f;
            Path bar = new Path();
            bar.moveTo(x - halfWidth, baseline);
            bar.lineTo(x + halfWidth, baseline);
            bar.lineTo(x + shoulderX, waistY);
            bar.quadTo(x + tipRadius, shoulderY, x + tipRadius, tipY);
            bar.cubicTo(x + tipRadius, top, x - tipRadius, top, x - tipRadius, tipY);
            bar.quadTo(x - tipRadius, shoulderY, x - shoulderX, waistY);
            bar.close();
            canvas.drawPath(bar, paint);
        }
    }

    /** Last frame rendered, exposed for tests that need to assert live data was consumed. */
    float[] lastBands() { return lastBands; }

    private static float[] idleBands() {
        float[] value = new float[SOURCE_BANDS];
        java.util.Arrays.fill(value, IDLE);
        return value;
    }

    /** Exact sine-eased interpolation between the 16 source bands. */
    static float[] interpolate(float[] source) {
        float[] out = new float[BAR_COUNT];
        if (source == null || source.length < SOURCE_BANDS) return out;
        for (int i = 0; i < BAR_COUNT; i++) {
            int index = i / (INSERT_COUNT + 1);
            int insert = i % (INSERT_COUNT + 1);
            float left = sourceBand(source, index);
            float right = sourceBand(source, Math.min(SOURCE_BANDS - 1, index + 1));
            float percent = left > right
                    ? 1f - insert / (float) (INSERT_COUNT + 1)
                    : insert / (float) (INSERT_COUNT + 1);
            float eased = (float) ((Math.sin(-Math.PI / 2 + Math.PI * percent) + 1) / 2);
            out[i] = Math.min(1f, Math.max(0f, left + (right - left) * eased));
        }
        return out;
    }

    /** {@code dataSourceSpectrumValue} from the shader. */
    private static float sourceBand(float[] source, int index) {
        float half = (SOURCE_BANDS - 1) / 2f;
        float weight = 1f - Math.abs(half - index) / half;
        return source[index] * Math.max(0f, Math.min(1f, weight));
    }

    /** A visual sample is already centre-weighted through its two source bands. */
    static float visualValue(float[] visual, int index) {
        if (visual == null || index < 0 || index >= visual.length) return 0f;
        return Math.max(0f, Math.min(1f, visual[index]));
    }

    /** Shader envelope, kept for the geometry test seam. */
    static float horizontalAlpha(float centre) {
        float x = (centre - LEFT) / (RIGHT - LEFT);
        return Math.max(0f, Math.min(1f, (0.5f - Math.abs(x - 0.5f)) * 2f));
    }

    /**
     * Render alpha: the reference envelope fades to zero at both ends, which made the equaliser
     * look like it had missing bars. A floor keeps both ends of the line row visible while the
     * centre still dominates, so the row reads as one continuous instrument.
     */
    static float envelope(float centre) {
        return 0.34f + 0.66f * horizontalAlpha(centre);
    }
}
