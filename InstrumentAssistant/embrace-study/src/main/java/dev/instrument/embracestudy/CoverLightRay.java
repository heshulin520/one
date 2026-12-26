package dev.instrument.embracestudy;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/**
 * The horizontal band of light that blooms directly above the song cover (driver request
 * 2026-12-17, "封面上面增加一条光线亮起来的效果"). The reference cluster shows a cold
 * white/blue line, brightest in the middle and fading towards both ends, with a soft upward halo
 * and a small hot core. It lights up when the theme enters and each time the artwork changes.
 *
 * <p>Geometry is in the 1920x720 design space. The cover plate occupies y172..512 centred on
 * x960; the line sits at y164, entirely above the plate and below the artist baseline (142), so
 * neither the title header nor the factory gear row (y<=55) is covered. In lyrics mode the whole
 * strip is hidden together with the spectrum and the adjacent-cover cards.
 *
 * <p>No self-running animation is used for colour: the only motion is a one-shot light-up burst
 * on entrance/artwork change plus a barely visible steady breathing, so the ray never looks like
 * it is dancing on its own.
 */
final class CoverLightRay {
    /** Design-space centre x of the cover stage (matches EmbraceCenter.STAGE_CX). */
    static final float CENTER_X = 960f;
    /** Core line y, just above the cover plate top (EmbraceCenter.STAGE_TOP = 172). */
    static final float LINE_Y = 164f;
    /** Half width of the ray; slightly wider than the 170 px cover half-width. */
    static final float HALF_WIDTH = 205f;

    private static final float GLOW_SQUASH = .11f;
    private static final float HOTSPOT_SQUASH = .45f;
    private static final float HOTSPOT_RADIUS = 24f;
    private static final long BURST_MS = 520L;

    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hotspot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Shader glowShader;
    private final Shader coreShader;
    private final Shader hotspotShader;

    CoverLightRay() {
        glowShader = new RadialGradient(0f, 0f, HALF_WIDTH,
                new int[]{0x8f9cd8ff, 0x3a6fc0ff, 0x00000000},
                new float[]{0f, .42f, 1f}, Shader.TileMode.CLAMP);
        coreShader = new LinearGradient(CENTER_X - HALF_WIDTH, 0f,
                CENTER_X + HALF_WIDTH, 0f,
                new int[]{0x00000000, 0x3a68b8ff, 0xffeaf6ff, 0x3a68b8ff, 0x00000000},
                new float[]{0f, .24f, .5f, .76f, 1f}, Shader.TileMode.CLAMP);
        hotspotShader = new RadialGradient(0f, 0f, HOTSPOT_RADIUS,
                new int[]{0xffffffff, 0x99d8f0ff, 0x00000000},
                new float[]{0f, .4f, 1f}, Shader.TileMode.CLAMP);
    }

    /**
     * @param alpha    entrance reveal, already eased by the caller.
     * @param visible  false in lyrics mode.
     * @param litAt    timestamp of entrance / last artwork change; drives the one-shot burst.
     */
    void draw(Canvas canvas, long now, float alpha, boolean visible, long litAt) {
        if (!visible || alpha <= .004f) return;
        long age = Math.max(0L, now - litAt);
        float burst = (float) Math.exp(-age / (double) BURST_MS);
        float breathe = .94f + .06f * (float) Math.sin(now / 760.0);
        float intensity = Math.min(1f, (.78f + .22f * burst) * breathe) * alpha;
        if (intensity <= .004f) return;

        // Soft upward halo: the upper half of a wide, vertically squashed radial gradient.
        int save = canvas.save();
        try {
            canvas.translate(CENTER_X, LINE_Y);
            canvas.scale(1f, GLOW_SQUASH);
            glow.setShader(glowShader);
            glow.setAlpha(Math.round(220f * intensity));
            canvas.drawRect(-HALF_WIDTH, -HALF_WIDTH, HALF_WIDTH, 0f, glow);
        } finally {
            canvas.restoreToCount(save);
        }

        // The bright horizontal line: transparent -> blue -> white -> blue -> transparent.
        core.setShader(coreShader);
        core.setAlpha(Math.round(255f * intensity));
        canvas.drawRect(CENTER_X - HALF_WIDTH, LINE_Y - 1.7f,
                CENTER_X + HALF_WIDTH, LINE_Y + 1.7f, core);

        // Small hot core at the centre, briefly enlarged on the light-up burst.
        float radius = HOTSPOT_RADIUS * (1f + .28f * burst);
        save = canvas.save();
        try {
            canvas.translate(CENTER_X, LINE_Y);
            canvas.scale(1f, HOTSPOT_SQUASH);
            hotspot.setShader(hotspotShader);
            hotspot.setAlpha(Math.round((190f + 65f * burst) * intensity));
            canvas.drawRect(-radius, -radius, radius, radius, hotspot);
        } finally {
            canvas.restoreToCount(save);
        }
        core.setShader(null);
        glow.setShader(null);
        hotspot.setShader(null);
    }
}
