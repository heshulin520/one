package dev.instrument.embracestudy;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import android.widget.Button;

/**
 * Command chips are now flat cartoon-style colour blocks: one solid fill, a generous radius,
 * no brushed metal, no frosted glass, no sheen, no grain, no shadow. These tests pin the real
 * rendered pixels: the fill must be opaque and uniform (no diagonal/vertical sweep, no top
 * sheen), the primary chip must carry a brighter blue accent, pressed/focused/disabled must be
 * visibly distinct from resting, and replay must be pixel-identical. No animation or clock.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MetalGlassDrawableTest {
    private static final int W = 320, H = 64;

    private static int[] render(MetalGlassDrawable drawable, int backdrop) {
        Bitmap frame = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        frame.eraseColor(backdrop);
        drawable.setBounds(0, 0, W, H);
        drawable.draw(new Canvas(frame));
        int[] pixels = new int[W * H];
        frame.getPixels(pixels, 0, W, 0, 0, W, H);
        frame.recycle();
        return pixels;
    }

    private static int[] render(MetalGlassDrawable drawable) {
        return render(drawable, 0xff000000);
    }

    private static int luminance(int argb) {
        int r = (argb >> 16) & 255, g = (argb >> 8) & 255, b = argb & 255;
        return (r * 299 + g * 587 + b * 114) / 1000;
    }

    private static int bandLum(int[] px, int x0, int x1, int y0, int y1) {
        long sum = 0; int n = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) { sum += luminance(px[y * W + x]); n++; }
        }
        return (int) (sum / n);
    }

    @Test public void flatFillIsOpaqueAndUniformWithoutSweepOrSheen() {
        int[] neutral = render(new MetalGlassDrawable(false, 1f));

        // Solid fill: drawn on a transparent backdrop, the centre is fully opaque — no glass.
        int[] onClear = render(new MetalGlassDrawable(false, 1f), 0x00000000);
        int center = onClear[(H / 2) * W + W / 2];
        int alpha = (center >>> 24) & 255;
        assertEquals("flat chip must be a solid opaque colour, alpha=" + alpha, 255, alpha);

        // No diagonal metal sweep: opposite ends of the same horizontal band read alike.
        int left = bandLum(neutral, 40, 90, H / 2 - 4, H / 2 + 4);
        int right = bandLum(neutral, W - 90, W - 40, H / 2 - 4, H / 2 + 4);
        assertTrue("flat fill must have no horizontal sweep (left " + left + " vs right "
                + right + ")", Math.abs(left - right) <= 3);

        // No polished-glass reflection: upper and lower bands read alike.
        int upper = bandLum(neutral, 120, W - 120, 8, 18);
        int lower = bandLum(neutral, 120, W - 120, H - 18, H - 8);
        assertTrue("flat fill must have no top sheen (upper " + upper + " vs lower "
                + lower + ")", Math.abs(upper - lower) <= 3);
    }

    @Test public void primaryIsBrighterAccentAndFourStatesAreDistinctAndReplayStable() {
        int[] primary = render(new MetalGlassDrawable(true, 1f));
        int[] neutral = render(new MetalGlassDrawable(false, 1f));
        // Flat palette: primary is a brighter blue accent, neutral is dark grey.
        int pCenter = primary[(H / 2) * W + W / 2];
        int nCenter = neutral[(H / 2) * W + W / 2];
        int pBlue = pCenter & 255, nBlue = nCenter & 255;
        int pLum = luminance(pCenter), nLum = luminance(nCenter);
        assertTrue("primary chip must read as a blue accent", pBlue > nBlue + 80);
        assertTrue("primary accent must be brighter than neutral", pLum > nLum + 12);

        MetalGlassDrawable pressed = new MetalGlassDrawable(false, 1f);
        pressed.setState(new int[] {android.R.attr.state_pressed});
        MetalGlassDrawable focused = new MetalGlassDrawable(false, 1f);
        focused.setState(new int[] {android.R.attr.state_focused});
        MetalGlassDrawable disabled = new MetalGlassDrawable(false, 1f);
        disabled.setState(new int[] {-android.R.attr.state_enabled});
        int[] pressedPx = render(pressed), focusedPx = render(focused), disabledPx = render(disabled);
        int rest = bandLum(neutral, 40, W - 40, H / 2 - 4, H / 2 + 4);
        int pressLum = bandLum(pressedPx, 40, W - 40, H / 2 - 4, H / 2 + 4);
        int focusLum = bandLum(focusedPx, 40, W - 40, H / 2 - 4, H / 2 + 4);
        int disLum = bandLum(disabledPx, 40, W - 40, H / 2 - 4, H / 2 + 4);
        assertTrue("pressed chip must brighten", pressLum > rest + 8);
        assertTrue("focused chip must read as active", focusLum > rest + 3);
        assertTrue("disabled chip must dim", disLum < rest - 4);

        // Replay: identical bounds + state => identical pixels (no self animation).
        assertArrayEquals("flat chip must not self-animate", neutral,
                render(new MetalGlassDrawable(false, 1f)));
    }

    @Test public void activityAppliesFlatSurfaceToItsChips() {
        try (ActivityController<SceneAssistantActivity> page =
                Robolectric.buildActivity(SceneAssistantActivity.class).setup()) {
            Button parked = page.get().findViewById(R.id.scene_home_projection);
            assertTrue("home chips must use the flat chip surface",
                    parked.getBackground() instanceof MetalGlassDrawable);
            Button tab = page.get().findViewById(R.id.scene_tab_theme);
            assertTrue("tabs must share the flat chip treatment",
                    tab.getBackground() instanceof MetalGlassDrawable);
        }
    }
}
