package dev.instrument.recovered;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

/**
 * Reconstructed EMBRACE branch only. Original OIlI and onDraw instruction
 * records remain in method-instructions/. No native initializer is used.
 */
public final class EmbracePainter {
    /** v0.6.163: deepened from the pinkish #FF4D5E to a saturated, vivid big red. */
    private static final int REDLINE = 0xffff1a1a;
    /** Opacity of the blurred cover when the frame keeps the stock cluster visible behind it. */
    public static final float ATMOSPHERIC_BACKGROUND = .72f;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(129);
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF bounds = new RectF();
    private final Matrix matrix = new Matrix();
    private final LinearGradient leftMask;
    private final LinearGradient rightMask;
    private final LinearGradient bottomMask;
    /** Cleared when the host cluster already draws its own scales, so nothing is duplicated. */
    private boolean gaugesVisible = true;
    /** Ultra gallery sport look: blue speed sweep / red rpm sweep; off for legacy callers. */
    private boolean dualSportAccent;
    /** M-cluster fine radial tick comb; off for legacy callers. */
    private boolean mClusterTicks;
    public static final int SPORT_BLUE = 0xff3d8cff;
    public static final int SPORT_BLUE_LIGHT = 0xffc2e0ff;
    public static final int SPORT_RED = 0xffff1a1a;
    public static final int SPORT_RED_LIGHT = 0xffffb3ab;

    public void setDualSportAccent(boolean enabled) { dualSportAccent = enabled; }
    public boolean isDualSportAccent() { return dualSportAccent; }
    public void setMClusterTicks(boolean enabled) { mClusterTicks = enabled; }
    public boolean isMClusterTicks() { return mClusterTicks; }
    /**
     * Horizontal extent of the blurred cover in 1920-space. The stock cluster keeps drawing its
     * rings, tick labels and the big speed/rpm digits on both sides; anything we paint there only
     * tints them, which is why the vehicle photos showed a washed-out factory scale. A band that
     * stops short of both readouts reproduces what the reference layout shows on the car.
     */
    private float bandLeft = 0f, bandRight = 1920f;

    /**
     * The parked window sits above the factory cluster, so a hard-edged cover reads as a sticker.
     * Both layers are baked into small textures whose alpha fades to zero at the rectangle edge;
     * drawBitmap then only has to modulate alpha, which is deterministic on API 28 and in
     * Robolectric. No offscreen DST_OUT/DST_IN layer is involved.
     */
    private static final int BAND_TEXTURE_WIDTH = 260, BAND_TEXTURE_HEIGHT = 180;
    private static final float BAND_FEATHER = .16f;
    private Bitmap bandArtworkTexture, bandArtworkSource;
    private Bitmap bandPreviousTexture, bandPreviousSource;
    private Bitmap bandScrimTexture;

    public EmbracePainter() {
        stroke.setStyle(Paint.Style.STROKE);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setTextAlign(Paint.Align.CENTER);
        text.setLinearText(true);
        int[] colors = {-16777216, -16777216, -436207616, -1644167168,
                1291845632, 335544320, 0};
        float[] stops = {0, .5f, .62f, .74f, .86f, .95f, 1};
        leftMask = new LinearGradient(0, 0, 700, 0, colors, stops, Shader.TileMode.CLAMP);
        rightMask = new LinearGradient(1920, 0, 1220, 0, colors, stops, Shader.TileMode.CLAMP);
        bottomMask = new LinearGradient(0, 590, 0, 720,
                new int[] {0, -352321536, -352321536}, new float[] {0, .7f, 1},
                Shader.TileMode.CLAMP);
    }

    /**
     * Restricts the atmospheric cover to {@code [left, right]} in 1920-space. Passing the full
     * width restores the whole-frame behaviour used by the classic full-theme projection.
     */
    public void setBackgroundBand(float left, float right) {
        float l = Math.max(0f, Math.min(1920f, left));
        float r = Math.max(l, Math.min(1920f, right));
        if (r - l < 1f) { l = 0f; r = 1920f; }
        bandLeft = l;
        bandRight = r;
    }

    public float backgroundBandLeft() { return bandLeft; }
    public float backgroundBandRight() { return bandRight; }
    public boolean hasNarrowBackgroundBand() { return bandRight - bandLeft < 1919f; }

    /**
     * Hides the reconstructed scales. The parked projection draws on top of a cluster that still
     * shows its own speed/rpm rings, so painting a second copy is what produced the double numbers.
     */
    public void setGaugesVisible(boolean visible) { gaugesVisible = visible; }
    public boolean isGaugesVisible() { return gaugesVisible; }

    public interface CenterLayer {        boolean isLyrics();
        void draw(Canvas canvas, long uptimeMillis, float entranceProgress);
        /** Cover-derived accent hue; v0.6.180 lets the cover lyric sweep share the artwork hue. */
        default void setAccent(int accent) { }
        default float backgroundAlpha(long uptimeMillis) {
            return isLyrics() ? 122 : 87;
        }
    }

    /**
     * Caller supplies demo-only normalized inputs and the original 64x64 blur.
     * This method has no display access, vehicle signal source, or scheduler.
     * Compact full-frame rendering is excluded until its vd0 overlay is recovered.
     */
    public void drawStudyFrame(Canvas canvas, int width, long uptimeMillis, float entranceProgress,
            EmbraceGeometry geometry, float speed, float rpm, int accent, boolean showSpeed,
            Bitmap background, Bitmap previousBackground, float backgroundFade,
            CenterLayer center) {
        drawStudyFrame(canvas, width, uptimeMillis, entranceProgress, geometry, speed, rpm,
                accent, showSpeed, background, previousBackground, backgroundFade, center, true, false);
    }

    /** Host options leave the recovered sweep and gap available for reference comparisons. */
    public void drawStudyFrame(Canvas canvas, int width, long uptimeMillis, float entranceProgress,
            EmbraceGeometry geometry, float speed, float rpm, int accent, boolean showSpeed,
            Bitmap background, Bitmap previousBackground, float backgroundFade,
            CenterLayer center, boolean sweepIndicators, boolean continuousRightScale) {
        drawStudyFrame(canvas, width, uptimeMillis, entranceProgress, geometry, speed, rpm, accent,
                showSpeed, background, previousBackground, backgroundFade, center, sweepIndicators,
                continuousRightScale, true);
    }

    /** Missing vehicle data leaves both indicators and number layers absent, not at fake zero. */
    public void drawStudyFrame(Canvas canvas, int width, long uptimeMillis, float entranceProgress,
            EmbraceGeometry geometry, float speed, float rpm, int accent, boolean showSpeed,
            Bitmap background, Bitmap previousBackground, float backgroundFade,
            CenterLayer center, boolean sweepIndicators, boolean continuousRightScale,
            boolean vehicleNumbers) {
        drawStudyFrame(canvas, width, uptimeMillis, entranceProgress, geometry, speed, rpm, accent,
                showSpeed, background, previousBackground, backgroundFade, center, sweepIndicators,
                continuousRightScale, vehicleNumbers, false);
    }

    /** Parked previews leave the perimeter clear; this is not an OEM warning-layout guarantee. */
    public void drawStudyFrame(Canvas canvas, int width, long uptimeMillis, float entranceProgress,
            EmbraceGeometry geometry, float speed, float rpm, int accent, boolean showSpeed,
            Bitmap background, Bitmap previousBackground, float backgroundFade,
            CenterLayer center, boolean sweepIndicators, boolean continuousRightScale,
            boolean vehicleNumbers, boolean transparentPerimeter) {
        drawStudyFrame(canvas, width, uptimeMillis, entranceProgress, geometry, speed, rpm, accent,
                showSpeed, background, previousBackground, backgroundFade, center, sweepIndicators,
                continuousRightScale, vehicleNumbers, vehicleNumbers, transparentPerimeter);
    }

    /** Independent missing signals must not create an opposite-side zero reading. */
    public void drawStudyFrame(Canvas canvas, int width, long uptimeMillis, float entranceProgress,
            EmbraceGeometry geometry, float speed, float rpm, int accent, boolean showSpeed,
            Bitmap background, Bitmap previousBackground, float backgroundFade,
            CenterLayer center, boolean sweepIndicators, boolean continuousRightScale,
            boolean speedAvailable, boolean rpmAvailable, boolean transparentPerimeter) {
        if (canvas == null || geometry == null) throw new IllegalArgumentException("Missing frame input");
        if (geometry == EmbraceGeometry.COMPACT) {
            throw new IllegalArgumentException("Compact full-frame overlay not recovered");
        }
        if (!Float.isFinite(speed) || !Float.isFinite(rpm)
                || !Float.isFinite(entranceProgress) || !Float.isFinite(backgroundFade)) {
            throw new IllegalArgumentException("Only finite offline study values are accepted");
        }
        if (width <= 0) return;
        float progress = EmbraceGeometry.clamp(entranceProgress, 1);
        float backgroundReveal = EmbraceGeometry.reveal(progress, 0, .25f);
        float sweep = sweepIndicators ? EmbraceGeometry.startupSweep(progress) : -1;
        float speedRatio = speedAvailable ? EmbraceGeometry.clamp(sweep >= 0 ? sweep : speed / 260f, 1) : 0;
        float rpmRatio = rpmAvailable ? EmbraceGeometry.clamp(sweep >= 0 ? sweep : rpm / 8000f, 1) : 0;
        float arcReveal = EmbraceGeometry.reveal(progress, 0, .35f);
        float numberReveal = EmbraceGeometry.reveal(progress, .25f, .3f);
        int save = canvas.save();
        try {
            float scale = width / 1920f;
            canvas.scale(scale, scale);
            canvas.clipRect(0, 0, 1920, 720);
            if (!transparentPerimeter) canvas.drawColor(0xff000000);
            int backgroundSave = canvas.save();
            // The blurred cover is an atmosphere layer, not a patch behind the centre card: a
            // clipRect(710..1210) left the sides pitch black, which is why a parked projection
            // showed no artwork tint at all. It is still bounded to a band, because painting over
            // the stock scale ring tints the factory ticks and readouts on both sides.
            boolean banded = transparentPerimeter && hasNarrowBackgroundBand();
            float alphaFactor = transparentPerimeter ? ATMOSPHERIC_BACKGROUND : 1f;
            float fade = EmbraceGeometry.clamp(backgroundFade, 1);
            if (banded) {
                // Feathered, deterministic band: the cover and its dark scrim are combined in
                // small textures whose alpha eases to zero on all four edges. The factory scale
                // outside the band stays fully visible and there is no visible rectangular seam.
                drawFeatheredBand(canvas, backgroundReveal, background, previousBackground,
                        fade, alphaFactor,
                        (center != null ? center.backgroundAlpha(uptimeMillis) : 87f) / 255f);
            } else {
                drawBackground(canvas, uptimeMillis, backgroundReveal, background,
                        previousBackground, fade, alphaFactor);
                fill.setShader(null);
                fill.setColor(0xff000000);
                fill.setAlpha(Math.round((center != null ? center.backgroundAlpha(uptimeMillis) : 87f)
                        * backgroundReveal));
                canvas.drawRect(0, 0, 1920, 720, fill);
            }
            canvas.restoreToCount(backgroundSave);
            fill.setAlpha(255);
            if (!transparentPerimeter) drawSideMasks(canvas, geometry, backgroundReveal);
            if (gaugesVisible) {
                drawScale(canvas, geometry, false, speedRatio, arcReveal, accent, continuousRightScale);
                drawScale(canvas, geometry, true, rpmRatio, arcReveal, accent, continuousRightScale);
                if (speedAvailable || rpmAvailable)
                    drawNumbers(canvas, geometry, speedRatio, rpmRatio, numberReveal,
                            showSpeed && speedAvailable, rpmAvailable);
            }
            if (center != null) {
                center.setAccent(accent);
                center.draw(canvas, uptimeMillis, progress);
            }
        } finally {
            canvas.restoreToCount(save);
        }
    }

    /** Smoothstep edge weight: 0 at the edge, 1 once BAND_FEATHER into the texture. */
    private static float edgeWeight(float coordinate, float size) {
        float distance = Math.min(coordinate, size - coordinate) / (size * BAND_FEATHER);
        if (distance <= 0) return 0f;
        if (distance >= 1) return 1f;
        return distance * distance * (3f - 2f * distance);
    }

    private static void bakeBandTexture(Bitmap target, Bitmap artwork, boolean scrim) {
        int width = target.getWidth(), height = target.getHeight();
        if (artwork == null || artwork.isRecycled()
                || artwork.getWidth() <= 0 || artwork.getHeight() <= 0) return;
        int[] source = new int[artwork.getWidth() * artwork.getHeight()];
        artwork.getPixels(source, 0, artwork.getWidth(), 0, 0,
                artwork.getWidth(), artwork.getHeight());
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            float vertical = edgeWeight(y + .5f, height);
            int sourceY = Math.min(artwork.getHeight() - 1,
                    (int) ((y + .5f) * artwork.getHeight() / height));
            for (int x = 0; x < width; x++) {
                float horizontal = edgeWeight(x + .5f, width);
                int alpha = Math.round(255 * horizontal * vertical);
                if (alpha <= 0) continue;
                int color = source[sourceY * artwork.getWidth()
                        + Math.min(artwork.getWidth() - 1,
                                (int) ((x + .5f) * artwork.getWidth() / width))];
                if (scrim) color = 0xff000000;
                pixels[y * width + x] = (alpha << 24) | (color & 0xffffff);
            }
        }
        target.setPixels(pixels, 0, width, 0, 0, width, height);
    }

    private Bitmap bandArtwork(Bitmap artwork) {
        if (artwork == null || artwork.isRecycled()) return null;
        if (bandArtworkTexture == null) {
            bandArtworkTexture = Bitmap.createBitmap(BAND_TEXTURE_WIDTH, BAND_TEXTURE_HEIGHT,
                    Bitmap.Config.ARGB_8888);
        }
        if (bandArtworkSource != artwork) {
            bandArtworkTexture.eraseColor(0);
            bakeBandTexture(bandArtworkTexture, artwork, false);
            bandArtworkSource = artwork;
        }
        return bandArtworkTexture;
    }

    private Bitmap bandPrevious(Bitmap artwork) {
        if (artwork == null || artwork.isRecycled()) return null;
        if (bandPreviousTexture == null) {
            bandPreviousTexture = Bitmap.createBitmap(BAND_TEXTURE_WIDTH, BAND_TEXTURE_HEIGHT,
                    Bitmap.Config.ARGB_8888);
        }
        if (bandPreviousSource != artwork) {
            bandPreviousTexture.eraseColor(0);
            bakeBandTexture(bandPreviousTexture, artwork, false);
            bandPreviousSource = artwork;
        }
        return bandPreviousTexture;
    }

    private Bitmap bandScrim() {
        if (bandScrimTexture == null) {
            bandScrimTexture = Bitmap.createBitmap(BAND_TEXTURE_WIDTH, BAND_TEXTURE_HEIGHT,
                    Bitmap.Config.ARGB_8888);
            bandScrimTexture.eraseColor(0);
            // White source: bakeBandTexture keeps its RGB but we paint the scrim black below,
            // so only the identical feather alpha profile matters here.
            int[] white = new int[64 * 64];
            for (int i = 0; i < white.length; i++) white[i] = 0xffffffff;
            Bitmap source = Bitmap.createBitmap(white, 64, 64, Bitmap.Config.ARGB_8888);
            bakeBandTexture(bandScrimTexture, source, true);
            source.recycle();
        }
        return bandScrimTexture;
    }

    private void drawFeatheredBand(Canvas canvas, float reveal, Bitmap current, Bitmap previous,
            float fade, float alphaFactor, float scrimFraction) {
        if (reveal <= 0) return;
        bounds.set(bandLeft, 0, bandRight, 720);
        Bitmap previousTexture = bandPrevious(previous);
        Bitmap currentTexture = bandArtwork(current);
        // Keep the original crossfade order: the outgoing artwork stays at full opacity and the
        // incoming one fades in over it. Modulating both would dip total alpha mid-transition.
        if (previousTexture != null) {
            bitmapPaint.setAlpha(Math.round(255 * reveal * alphaFactor));
            canvas.drawBitmap(previousTexture, null, bounds, bitmapPaint);
        }
        if (currentTexture != null) {
            bitmapPaint.setAlpha(Math.round(255 * reveal * alphaFactor
                    * (previousTexture != null ? fade : 1)));
            canvas.drawBitmap(currentTexture, null, bounds, bitmapPaint);
        }
        if (scrimFraction > 0) {
            bitmapPaint.setAlpha(Math.round(255 * reveal * scrimFraction));
            canvas.drawBitmap(bandScrim(), null, bounds, bitmapPaint);
        }
        bitmapPaint.setAlpha(255);
    }

    private void drawBackground(Canvas canvas, long now, float reveal, Bitmap current,
            Bitmap previous, float fade) {
        drawBackground(canvas, now, reveal, current, previous, fade, 1f);
    }

    /** {@code alphaFactor} &lt;1 blends the artwork with the stock cluster instead of hiding it. */
    private void drawBackground(Canvas canvas, long now, float reveal, Bitmap current,
            Bitmap previous, float fade, float alphaFactor) {
        float weight = EmbraceGeometry.clamp(alphaFactor, 1);
        float[] rect = EmbraceGeometry.backgroundRect(now);
        bounds.set(rect[0], rect[1], rect[2], rect[3]);
        if (previous != null && !previous.isRecycled()) {
            bitmapPaint.setAlpha(Math.round(reveal * 255 * weight));
            canvas.drawBitmap(previous, null, bounds, bitmapPaint);
        }
        if (current != null && !current.isRecycled()) {
            bitmapPaint.setAlpha(Math.round(reveal * 255 * weight
                    * (previous != null && !previous.isRecycled() ? fade : 1)));
            canvas.drawBitmap(current, null, bounds, bitmapPaint);
        }
    }

    private void drawSideMasks(Canvas canvas, EmbraceGeometry geometry, float reveal) {
        // f8 and f9 layout centers are distinct from the t00 arc apexes.
        float leftCenter = geometry == EmbraceGeometry.INSET ? 432 : 322;
        float rightCenter = geometry == EmbraceGeometry.INSET ? 1488 : 1598;
        fill.setColor(0xff000000);
        fill.setAlpha(Math.round(255 * reveal));
        matrix.setScale(1, 1, 322, 0);
        matrix.postTranslate(leftCenter - 322, 0);
        leftMask.setLocalMatrix(matrix);
        fill.setShader(leftMask);
        canvas.drawRect(0, 0, leftCenter + 378, 720, fill);
        matrix.setScale(1, 1, 1598, 0);
        matrix.postTranslate(rightCenter - 1598, 0);
        rightMask.setLocalMatrix(matrix);
        fill.setShader(rightMask);
        canvas.drawRect(rightCenter - 378, 0, 1920, 720, fill);
        fill.setShader(bottomMask);
        canvas.drawRect(0, 590, 1920, 720, fill);
        fill.setShader(null);
        fill.setAlpha(255);
    }

    public void drawScale(Canvas canvas, EmbraceGeometry geometry, boolean right,
            float value, float reveal, int accent) {
        drawScale(canvas, geometry, right, value, reveal, accent, false);
    }

    public void drawScale(Canvas canvas, EmbraceGeometry geometry, boolean right,
            float value, float reveal, int accent, boolean continuousRightScale) {
        if (reveal <= 0) return;
        if (mClusterTicks) {
            drawMTickScale(canvas, geometry, right, value, reveal, accent,
                    right && continuousRightScale);
            return;
        }
        boolean continuous = right && continuousRightScale;
        stroke.setStrokeCap(Paint.Cap.BUTT);
        stroke.setColor(0x6b000000);
        stroke.setStrokeWidth(46);
        drawArc(canvas, geometry, right, 0, reveal, geometry.labelsInside ? -14 : 14, continuous);
        stroke.setColor(0x38ffffff);
        stroke.setStrokeWidth(3);
        drawArc(canvas, geometry, right, 0, reveal, 0, continuous);
        float maximum = right ? 8000 : 260;
        float step = right ? 250 : 5;
        int majorEvery = 4;
        int labelEvery = right ? 4 : 8;
        float threshold = right ? 6500f / 8000f : 2;
        if (reveal > threshold) {
            stroke.setColor(REDLINE);
            stroke.setStrokeWidth(6);
            drawArc(canvas, geometry, right, threshold, reveal, 0, continuous);
        }
        int tickCount = Math.round(maximum / step);
        text.setTextSize(20);
        text.setTextAlign(Paint.Align.CENTER);
        for (int tick = 0; tick <= tickCount; tick++) {
            float fraction = (float) tick / tickCount;
            if (fraction > reveal) break;
            if (!continuous && geometry.hidesPoint(fraction, right)) continue;
            float tickValue = tick * step;
            boolean major = tick % majorEvery == 0;
            boolean red = right && tickValue >= 6500;
            stroke.setColor(red ? REDLINE : major ? -218103809 : 0x73ffffff);
            stroke.setStrokeWidth(major ? 2.4f : 1.6f);
            float endOffset = major ? -26 : -16;
            canvas.drawLine(geometry.x(fraction, -6, right), geometry.y(fraction, -6, right),
                    geometry.x(fraction, endOffset, right), geometry.y(fraction, endOffset, right), stroke);
            if (tick % labelEvery == 0) {
                float offset = geometry.labelsInside ? 26 : -48;
                text.setColor(red ? REDLINE : -637534209);
                String label = String.valueOf(Math.round(tickValue / (right ? 1000f : 1)));
                float y = geometry.y(fraction, offset, right);
                canvas.drawText(label, geometry.x(fraction, offset, right),
                        y - (text.descent() + text.ascent()) / 2, text);
            }
        }
        if (value > .002f && reveal >= 1) {
            stroke.setStrokeCap(Paint.Cap.ROUND);
            // Cover-derived accent stays as the soft 24px glow so artwork colour still links the
            // dials; the solid core takes the blue/red split from the sport dashboard gallery.
            stroke.setColor(alpha(.3f, accent));
            stroke.setStrokeWidth(24);
            drawArc(canvas, geometry, right, 0, value, 0, continuous);
            int core = dualSportAccent ? (right ? SPORT_RED : SPORT_BLUE) : accent;
            int highlight = dualSportAccent
                    ? (right ? SPORT_RED_LIGHT : SPORT_BLUE_LIGHT)
                    : lighten(.55f, accent);
            stroke.setColor(core);
            stroke.setStrokeWidth(12);
            drawArc(canvas, geometry, right, 0, value, 0, continuous);
            stroke.setColor(highlight);
            stroke.setStrokeWidth(4);
            drawArc(canvas, geometry, right, Math.max(0, value - .35f), value, 0, continuous);
            if (continuous || !geometry.hidesPoint(value, right)) {
                float x = geometry.x(value, 0, right);
                float y = geometry.y(value, 0, right);
                fill.setColor(core);
                fill.setAlpha(90);
                canvas.drawCircle(x, y, 16, fill);
                fill.setColor(0xffffffff);
                fill.setAlpha(255);
                canvas.drawCircle(x, y, 7, fill);
            }
            stroke.setStrokeCap(Paint.Cap.BUTT);
        }
    }

    /**
     * M-cluster style fine radial tick comb: dense long/short graduations along a thin guide rail,
     * a crisp blue/red sweep and a radial witness mark at the current reading. This is purely a
     * styling branch - arc geometry, label positions, redline threshold and vehicle inputs are
     * identical to {@link #drawScale}.
     */
    private void drawMTickScale(Canvas canvas, EmbraceGeometry geometry, boolean right,
            float value, float reveal, int accent, boolean continuous) {
        stroke.setStrokeCap(Paint.Cap.BUTT);
        stroke.setColor(0x2c000000);
        stroke.setStrokeWidth(24);
        drawArc(canvas, geometry, right, 0, reveal, geometry.labelsInside ? -12 : 12, continuous);
        stroke.setColor(0x88ffffff);
        stroke.setStrokeWidth(3.4f);
        drawArc(canvas, geometry, right, 0, reveal, 2, continuous);
        float maximum = right ? 8000 : 260;
        float step = right ? 100 : 2;
        float threshold = right ? 6500f / 8000f : 2f;
        int total = Math.round(maximum / step);
        int majorEvery = 10;
        int mediumEvery = 5;
        int labelEvery = right ? 10 : 20;
        if (reveal > threshold && right) {
            // v0.6.163: solid big-red redline arc (was 90% alpha, 4px).
            stroke.setColor(REDLINE);
            stroke.setStrokeWidth(6.5f);
            drawArc(canvas, geometry, right, threshold, reveal, 2, continuous);
        }
        text.setTextSize(20);
        text.setTextAlign(Paint.Align.CENTER);
        for (int tick = 0; tick <= total; tick++) {
            float fraction = (float) tick / total;
            if (fraction > reveal) break;
            if (!continuous && geometry.hidesPoint(fraction, right)) continue;
            float tickValue = tick * step;
            boolean major = tick % majorEvery == 0;
            boolean medium = !major && tick % mediumEvery == 0;
            boolean red = right && tickValue >= 6500;
            float inner = major ? -38 : medium ? -26 : -17;
            stroke.setColor(red ? REDLINE
                    : major ? 0xffffffff : medium ? 0xe6ffffff : 0xaeffffff);
            stroke.setStrokeWidth(major ? 5.6f : medium ? 3.8f : 2.5f);
            canvas.drawLine(geometry.x(fraction, -4, right), geometry.y(fraction, -4, right),
                    geometry.x(fraction, inner, right), geometry.y(fraction, inner, right), stroke);
            if (tick % labelEvery == 0) {
                float offset = geometry.labelsInside ? 26 : -48;
                text.setColor(red ? REDLINE : -637534209);
                String label = String.valueOf(Math.round(tickValue / (right ? 1000f : 1)));
                float y = geometry.y(fraction, offset, right);
                canvas.drawText(label, geometry.x(fraction, offset, right),
                        y - (text.descent() + text.ascent()) / 2, text);
            }
        }
        if (value > .002f && reveal >= 1) {
            int core = dualSportAccent ? (right ? SPORT_RED : SPORT_BLUE) : accent;
            int highlight = dualSportAccent
                    ? (right ? SPORT_RED_LIGHT : SPORT_BLUE_LIGHT) : lighten(.55f, accent);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setColor(alpha(.36f, core));
            stroke.setStrokeWidth(18);
            drawArc(canvas, geometry, right, 0, value, 0, continuous);
            stroke.setColor(core);
            stroke.setStrokeWidth(9f);
            drawArc(canvas, geometry, right, 0, value, 0, continuous);
            stroke.setColor(highlight);
            stroke.setStrokeWidth(3.4f);
            drawArc(canvas, geometry, right, Math.max(0, value - .4f), value, 0, continuous);
            if (continuous || !geometry.hidesPoint(value, right)) {
                float x = geometry.x(value, 0, right);
                float y = geometry.y(value, 0, right);
                stroke.setColor(0xffffffff);
                stroke.setStrokeWidth(3.6f);
                canvas.drawLine(geometry.x(value, -40, right), geometry.y(value, -40, right),
                        geometry.x(value, 10, right), geometry.y(value, 10, right), stroke);
                fill.setColor(core);
                fill.setAlpha(130);
                canvas.drawCircle(x, y, 11, fill);
                fill.setColor(0xffffffff);
                fill.setAlpha(255);
                canvas.drawCircle(x, y, 5f, fill);
            }
            stroke.setStrokeCap(Paint.Cap.BUTT);
        }
    }

    private void drawArc(Canvas canvas, EmbraceGeometry geometry, boolean right,
            float from, float to, float radialOffset, boolean continuous) {
        float radius = geometry.radius + radialOffset;
        float cx = geometry.centerX(right);
        float cy = geometry.centerY;
        bounds.set(cx - radius, cy - radius, cx + radius, cy + radius);
        float[][] segments = continuous ? (to > from ? new float[][] {{from, to}} : new float[0][])
                : geometry.segments(from, to, right);
        for (float[] segment : segments) {
            float angle = geometry.angle(segment[0], right);
            canvas.drawArc(bounds, angle, geometry.angle(segment[1], right) - angle, false, stroke);
        }
    }

    private void drawNumbers(Canvas canvas, EmbraceGeometry geometry, float speed, float rpm,
            float reveal, boolean showSpeed, boolean showRpm) {
        if (reveal <= 0) return;
        text.setTextAlign(Paint.Align.CENTER);
        text.setColor(0xffffffff);
        text.setAlpha(Math.round(reveal * 255));
        float size = geometry.numberSize;
        float leftBaseline = .3f * size + geometry.leftNumberY;
        float rightBaseline = .26f * size + geometry.rightNumberY;
        text.setTextSize(size);
        if (showSpeed) canvas.drawText(String.valueOf(Math.round(speed * 260)),
                geometry.leftNumberX, leftBaseline, text);
        text.setTextSize(.8f * size);
        if (showRpm) canvas.drawText(String.valueOf(Math.round(rpm * 8000 / 10) * 10),
                geometry.rightNumberX, rightBaseline, text);
        text.setAlpha(Math.round(reveal * 184));
        text.setTextSize(Math.max(22, .25f * size));
        if (showSpeed) canvas.drawText("km/h", geometry.leftNumberX,
                Math.max(30, .42f * size) + leftBaseline, text);
        text.setTextSize(Math.max(22, .23f * size));
        if (showRpm) canvas.drawText("RPM", geometry.rightNumberX,
                Math.max(30, .4f * size) + rightBaseline, text);
        text.setAlpha(255);
    }

    private static int alpha(float fraction, int color) {
        return (Math.round(EmbraceGeometry.clamp(fraction, 1) * 255) << 24) | (color & 0xffffff);
    }

    private static int lighten(float fraction, int color) {
        int red = (color >> 16) & 255;
        int green = (color >> 8) & 255;
        int blue = color & 255;
        return 0xff000000 | (Math.round((255 - red) * fraction + red) << 16)
                | (Math.round((255 - green) * fraction + green) << 8)
                | Math.round((255 - blue) * fraction + blue);
    }
}
