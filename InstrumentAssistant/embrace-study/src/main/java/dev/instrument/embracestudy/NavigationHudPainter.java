package dev.instrument.embracestudy;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

/**
 * One movable panel; turn and light freshness remain independent. The card is drawn smaller than
 * the legacy 820x90 grid and uses a frosted-glass surface: the same blurred artwork that sits
 * behind it is sampled through a {@link BitmapShader}, then tinted, so the panel reads as glass
 * instead of an opaque black block over the stock cluster.
 */
final class NavigationHudPainter {
    /** Legacy content grid; everything below is drawn in this space and scaled down together. */
    private static final float CONTENT_WIDTH = 820f, CONTENT_HEIGHT = 90f;
    private static final float SCALE = NavigationCardPlacement.WIDTH / CONTENT_WIDTH;
    private static final float RADIUS = 26f * SCALE;
    /** Content width that ends just before the divider at 382; used when the light lives elsewhere. */
    private static final int GUIDANCE_WIDTH = Math.round(382 * SCALE);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF card = new RectF();
    private final RectF rimBounds = new RectF();
    private final Matrix glassMatrix = new Matrix();
    private BitmapShader glassShader;
    private Bitmap glassSource;
    private final NavigationGuidancePainter guidance = new NavigationGuidancePainter();
    private final TrafficLightBadge light = new TrafficLightBadge();

    /** Draws without a backdrop, e.g. inside a test harness that has no artwork. */
    void draw(Canvas canvas, NavigationGuidance guide, TrafficLightCountdown countdown,
            NavigationCardPlacement position, long now, float reveal) {
        draw(canvas, guide, countdown, position, null, now, reveal);
    }

    /**
     * Guidance-only variant used on the physical cluster: the traffic-light badge is painted
     * separately in the empty left column, so the card shrinks to its guidance half and no longer
     * reserves the right side. The countdown is still accepted so turn/light expiry stays
     * independent of what is drawn here.
     */
    void drawGuidance(Canvas canvas, NavigationGuidance guide, TrafficLightCountdown countdown,
            NavigationCardPlacement position, Bitmap backdrop, long now, float reveal) {
        draw(canvas, guide, countdown, position, backdrop, now, reveal, GUIDANCE_WIDTH, false);
    }

    void draw(Canvas canvas, NavigationGuidance guide, TrafficLightCountdown countdown,
            NavigationCardPlacement position, Bitmap backdrop, long now, float reveal) {
        draw(canvas, guide, countdown, position, backdrop, now, reveal,
                NavigationCardPlacement.WIDTH, true);
    }

    private void draw(Canvas canvas, NavigationGuidance guide, TrafficLightCountdown countdown,
            NavigationCardPlacement position, Bitmap backdrop, long now, float reveal,
            int width, boolean includeLight) {
        boolean hasGuide = guide != null && guide.visible(now);
        if (reveal <= 0 || (!hasGuide && countdown.mode == TrafficLightCountdown.Mode.HIDDEN)) return;
        float alpha = Math.max(0, Math.min(1, reveal));
        int saved = canvas.save();
        try {
            canvas.translate(position.x, position.y);
            card.set(0, 0, width, NavigationCardPlacement.HEIGHT);
            // Blurred artwork first, clipped by the rounded rect itself so no clipPath is needed
            // (Path clipping inside a hardware layer is the one thing that still differs per OEM).
            if (backdrop != null && !backdrop.isRecycled()) {
                glass.setShader(shaderFor(backdrop, width));
                glass.setAlpha(Math.round(242 * alpha));
                canvas.drawRoundRect(card, RADIUS, RADIUS, glass);
            }
            // Tint on top: enough body for white text, still letting the artwork hue through.
            paint.setShader(null);
            paint.setColor(0x8a101418);
            paint.setAlpha(Math.round((backdrop == null ? 232 : 138) * alpha));
            canvas.drawRoundRect(card, RADIUS, RADIUS, paint);
            // Frosted haze + a 1px lit rim are what make it read as glass rather than a flat fill.
            paint.setColor(0x14ffffff);
            paint.setAlpha(Math.round(20 * alpha));
            canvas.drawRoundRect(card, RADIUS, RADIUS, paint);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(1.5f);
            rim.setColor(0x3dffffff);
            rim.setAlpha(Math.round(61 * alpha));
            // Inset by half the stroke so the rim cannot bleed a row outside the panel bounds.
            rimBounds.set(card);
            rimBounds.inset(0.75f, 0.75f);
            canvas.drawRoundRect(rimBounds, RADIUS - 0.75f, RADIUS - 0.75f, rim);
            int content = canvas.save();
            // Clip in device space before scaling: the legacy grid is 0..820 x 0..90 and does not
            // divide evenly into 640x70, so the last fraction of a row would otherwise spill.
            canvas.clipRect(0, 0, width, NavigationCardPlacement.HEIGHT);
            canvas.scale(SCALE, SCALE);
            if (hasGuide) {
                int section = canvas.save();
                canvas.translate(-NavigationGuidancePainter.LEFT, -NavigationGuidancePainter.TOP);
                guidance.drawContent(canvas, guide, now, reveal);
                canvas.restoreToCount(section);
            } else {
                paint.setShader(null);
                paint.setColor(0xffbfc7cf);
                paint.setAlpha(Math.round(255 * Math.min(1, reveal)));
                paint.setTypeface(Typeface.DEFAULT_BOLD);
                paint.setTextSize(26);
                canvas.drawText("等待导航引导", 24, 38, paint);
                paint.setTypeface(Typeface.DEFAULT);
                paint.setTextSize(19);
                canvas.drawText("无新转向数据 · 不推算距离", 24, 70, paint);
            }
            if (includeLight) {
                paint.setColor(0xff3c444b);
                paint.setAlpha(Math.round(180 * Math.min(1, reveal)));
                paint.setStrokeWidth(1);
                canvas.drawLine(382, 18, 382, 72, paint);
                if (countdown.mode != TrafficLightCountdown.Mode.HIDDEN) {
                    int section = canvas.save();
                    canvas.translate(390 - TrafficLightBadge.LEFT, -TrafficLightBadge.TOP);
                    light.drawContent(canvas, countdown, now, reveal);
                    canvas.restoreToCount(section);
                }
            }
            canvas.restoreToCount(content);
        } finally { canvas.restoreToCount(saved); }
    }

    private BitmapShader shaderFor(Bitmap backdrop, int width) {
        if (glassShader == null || glassSource != backdrop) {
            glassShader = new BitmapShader(backdrop, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            glassSource = backdrop;
        }
        glassMatrix.setScale(width / (float) backdrop.getWidth(),
                NavigationCardPlacement.HEIGHT / (float) backdrop.getHeight());
        glassShader.setLocalMatrix(glassMatrix);
        return glassShader;
    }
}
