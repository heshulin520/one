package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Button;
import android.widget.SeekBar;
import java.time.Duration;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDisplayManager;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NavigationHudTest {
    private final Context context = RuntimeEnvironment.getApplication();
    @Before public void clearPosition() {
        context.getSharedPreferences(NavigationCardPlacement.PREFERENCES, 0).edit().clear().commit();
        // The projection output is now a process-wide session; reset it so in-memory navigation
        // card position from a previous test cannot leak into this one.
        ProjectionSession.resetForTest();
    }
    @Test public void defaultAndOverflowStayInsideThemeWithoutClaimingWarningSafety() {
        // x keeps the driver's tuned centre (978 -> 698 for the 560-wide panel). y was lowered from
        // 55 to 250 on 2026-12-14: at y=55 the frosted card sat on the factory gear row (P/R/N/D).
        assertEquals(698, NavigationCardPlacement.DEFAULT.x);
        assertEquals(250, NavigationCardPlacement.DEFAULT.y);
        // The panel is the shorter one the driver asked for; the height follows the same 820x90
        // content ratio so nothing inside is letterboxed or clipped.
        assertEquals(560, NavigationCardPlacement.WIDTH);
        assertEquals(62, NavigationCardPlacement.HEIGHT);
        assertEquals(978, NavigationCardPlacement.DEFAULT.x + NavigationCardPlacement.WIDTH / 2);
        NavigationCardPlacement maximum = NavigationCardPlacement.DEFAULT.move(Integer.MAX_VALUE, Integer.MAX_VALUE);
        assertEquals(1920, maximum.x + NavigationCardPlacement.WIDTH);
        assertEquals(720, maximum.y + NavigationCardPlacement.HEIGHT);
        NavigationCardPlacement minimum = maximum.move(Integer.MIN_VALUE, Integer.MIN_VALUE);
        assertEquals(0, minimum.x);
        assertEquals(0, minimum.y);
    }
    @Test public void preferencesSaveOnlyClampedPositionAndRecoverCorruptTypes() {
        new NavigationCardPlacement(-50, 9999).save(context);
        NavigationCardPlacement position = NavigationCardPlacement.load(context);
        assertEquals(0, position.x);
        assertEquals(NavigationCardPlacement.MAX_Y, position.y);
        context.getSharedPreferences(NavigationCardPlacement.PREFERENCES, 0).edit().putString("x", "bad").commit();
        assertSame(NavigationCardPlacement.DEFAULT, NavigationCardPlacement.load(context));
    }
    @Test public void idleControlsPersistWithoutSelectingScreenOrStartingOutput() {
        try (var page = Robolectric.buildActivity(ParkedProjectionActivity.class).setup()) {
            Button right = page.get().findViewById(R.id.navigation_position_right);
            assertTrue(right.isEnabled());
            right.performClick();
            ((Button) page.get().findViewById(R.id.navigation_position_down)).performClick();
            // Expressed relative to DEFAULT: the default itself is the driver-tuned position,
            // so a hardcoded 640+20 would silently break every time the default moves.
            assertEquals(NavigationCardPlacement.DEFAULT.x + 20, NavigationCardPlacement.load(context).x);
            assertEquals(NavigationCardPlacement.DEFAULT.y + 20, NavigationCardPlacement.load(context).y);
            SeekBar x = page.get().findViewById(R.id.navigation_position_x);
            SeekBar y = page.get().findViewById(R.id.navigation_position_y);
            assertEquals(NavigationCardPlacement.DEFAULT.x + 20, x.getProgress());
            assertEquals(NavigationCardPlacement.DEFAULT.y + 20, y.getProgress());
            assertEquals(1360, x.getMax());
            assertEquals(658, y.getMax());
            assertFalse(page.get().output().isShowing());
            assertNull(page.get().output().themeView());
            page.get().output().setNavigationCardPlacement(new NavigationCardPlacement(600, 80), false);
            assertEquals(NavigationCardPlacement.DEFAULT.x + 20, NavigationCardPlacement.load(context).x);
            page.pause();
            assertEquals(600, NavigationCardPlacement.load(context).x);
            assertEquals(80, NavigationCardPlacement.load(context).y);
        }
    }
    @Test public void reopeningRetainsPositionAndResetRestoresDefaultWithoutOutput() {
        try (var page = Robolectric.buildActivity(ParkedProjectionActivity.class).setup()) {
            ((Button) page.get().findViewById(R.id.navigation_position_left)).performClick();
        }
        try (var page = Robolectric.buildActivity(ParkedProjectionActivity.class).setup()) {
            assertEquals(NavigationCardPlacement.DEFAULT.x - 20, page.get().output().navigationCardPlacement().x);
            assertFalse(page.get().output().isShowing());
            ((Button) page.get().findViewById(R.id.navigation_position_reset)).performClick();
            assertEquals(NavigationCardPlacement.DEFAULT.x, NavigationCardPlacement.load(context).x);
            assertEquals(NavigationCardPlacement.DEFAULT.y, NavigationCardPlacement.load(context).y);
        }
    }
    @Test public void movingCardDuringOutputDoesNotMoveWindowOrInventDataAndOutputStays() {
        int id = ShadowDisplayManager.addDisplay("w1920dp-h1080dp-mdpi", 2);
        android.view.Display display = context.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(id);
        Shadows.shadowOf(display).setFlags(android.view.Display.FLAG_PRESENTATION);
        ParkedProjectionOutput output = new ParkedProjectionOutput(context, () -> {});
        try {
            assertTrue(output.start(id, true, true, true, false, false, false, true, true));
            ProjectionPlacement window = output.placement();
            NavigationGuidance guide = guide(2, SystemClock.uptimeMillis());
            output.themeView().setNavigationGuidance(guide);
            TrafficLightCountdown light = output.themeView().trafficCountdown();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(14));
            output.setNavigationCardPlacement(new NavigationCardPlacement(400, 250));
            assertSame(window, output.placement());
            assertSame(guide, output.themeView().navigationGuidance());
            assertSame(light, output.themeView().trafficCountdown());
            assertEquals(250, output.themeView().navigationCardPlacement().y);
            assertFalse(output.themeView().vehicleReference().hasSpeed(SystemClock.elapsedRealtime()));
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
            assertTrue(output.isShowing());
            output.setNavigationCardPlacement(new NavigationCardPlacement(400, 270));
            assertTrue(output.isShowing());
            assertNotNull(output.themeView());
            assertEquals(270, output.themeView().navigationCardPlacement().y);
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }
    @Test public void mergedPanelExpiresTurnAndLightIndependently() {
        Bitmap image = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        NavigationHudPainter painter = new NavigationHudPainter();
        NavigationCardPlacement p = NavigationCardPlacement.DEFAULT;
        try {
            NavigationGuidance guide = guide(2, 100);
            TrafficLightCountdown light = TrafficLightCountdown.live(TrafficLightCountdown.Phase.RED, 18, 4, 100);
            painter.draw(new Canvas(image), guide, light, p, 100, 1);
            // The panel draws the legacy 820x90 grid scaled into 560x62, so every sample point
            // has to be mapped through the same factor.
            assertEquals(0xffff5b62, image.getPixel(at(p.x, 430), at(p.y, 35)));
            assertEquals(0xff8ad7f8, image.getPixel(at(p.x, 22), at(p.y, 35)));
            image.eraseColor(0);
            // The turn snapshot (5s) expires first; the light is still held by its 12s cache.
            painter.draw(new Canvas(image), guide, light, p, 6100, 1);
            assertEquals(0xffff5b62, image.getPixel(at(p.x, 430), at(p.y, 35)));
            image.eraseColor(0);
            // ...and the light expires once its 12s window is over.
            painter.draw(new Canvas(image), guide, light, p, 12500, 1);
            assertEquals(0xff939da6, image.getPixel(at(p.x, 430), at(p.y, 35)));
            image.eraseColor(0);
            painter.draw(new Canvas(image), guide,
                    TrafficLightCountdown.live(TrafficLightCountdown.Phase.GREEN, 9, 7, 5100), p, 5100, 1);
            assertEquals(0xff53dc98, image.getPixel(at(p.x, 430), at(p.y, 35)));
            assertNotEquals(0xff8ad7f8, image.getPixel(at(p.x, 22), at(p.y, 35)));
            assertEquals(18, light.read(1000).seconds);
            assertEquals(500, guide.distanceMeters);
        } finally { image.recycle(); }
    }
    @Test public void wholePanelMovesTogetherAndHasNoInkOutsideBounds() {
        Bitmap first = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        Bitmap moved = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            NavigationHudPainter painter = new NavigationHudPainter();
            NavigationCardPlacement a = NavigationCardPlacement.DEFAULT, b = new NavigationCardPlacement(200, 350);
            NavigationGuidance guide = guide(3, 100);
            TrafficLightCountdown light = TrafficLightCountdown.live(TrafficLightCountdown.Phase.RED, 18, 4, 100);
            painter.draw(new Canvas(first), guide, light, a, 100, 1);
            painter.draw(new Canvas(moved), guide, light, b, 100, 1);
            for (int y = 0; y < NavigationCardPlacement.HEIGHT; y++)
                for (int x = 0; x < NavigationCardPlacement.WIDTH; x++) {
                    int expected = first.getPixel(a.x + x, a.y + y);
                    int actual = moved.getPixel(b.x + x, b.y + y);
                    // Same ink, same place relative to the panel. One 5-bit step of difference is
                    // antialiasing coverage on a rounded edge, not content that moved separately.
                    assertNear("panel must translate as one block", expected, actual);
                }
            assertEquals(0, moved.getPixel(b.x - 1, b.y + 40));
            assertEquals(0, moved.getPixel(b.x + 400, b.y + NavigationCardPlacement.HEIGHT));
        } finally { first.recycle(); moved.recycle(); }
    }
    @Test public void dualViewAndHomeReflectSavedPlacementAndFittedBlurMode() throws Exception {
        new NavigationCardPlacement(400, 70).save(context);
        StudyView first = new StudyView(context), second = new StudyView(context);
        try {
            assertEquals(400, first.navigationCardPlacement().x);
            first.setNavigationCardPlacement(new NavigationCardPlacement(450, 80));
            second.copyStateFrom(first, true);
            assertEquals(450, second.navigationCardPlacement().x);
            assertEquals(80, second.navigationCardPlacement().y);
        } finally { first.dispose(); second.dispose(); }
        try (var home = Robolectric.buildActivity(SceneAssistantActivity.class).setup()) {
            assertTrue(home.get().preview().isParkedFit());
            assertEquals(400, home.get().preview().navigationCardPlacement().x);
        }
    }
    private NavigationGuidance guide(int icon, long now) {
        try {
            return NavigationGuidance.decode(new JSONObject().put("icon", icon).put("segRemainDis", 500), now);
        } catch (org.json.JSONException impossible) { throw new AssertionError(impossible); }
    }

    /** Legacy 820x90 content coordinate mapped into the current panel width. */
    private static int at(int position, float contentCoordinate) {
        return position + Math.round(contentCoordinate * NavigationCardPlacement.WIDTH / 820f);
    }

    /** Antialiasing on a rounded edge can shift a channel by one or two source levels. */
    private static void assertNear(String message, int expected, int actual) {
        for (int shift = 0; shift < 32; shift += 8)
            assertTrue(message + ": " + Integer.toHexString(expected) + " vs "
                            + Integer.toHexString(actual),
                    Math.abs(((expected >>> shift) & 0xff) - ((actual >>> shift) & 0xff)) <= 3);
    }

    @Test public void frostedPanelLetsTheArtworkHueThroughAndStaysInsideItsBounds() {
        Bitmap glass = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        Bitmap plain = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        Bitmap backdrop = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        backdrop.eraseColor(0xff2f6dff);
        try {
            NavigationHudPainter painter = new NavigationHudPainter();
            NavigationCardPlacement p = NavigationCardPlacement.DEFAULT;
            NavigationGuidance guide = guide(2, 100);
            TrafficLightCountdown light = TrafficLightCountdown.live(TrafficLightCountdown.Phase.RED, 18, 4, 100);
            painter.draw(new Canvas(plain), guide, light, p, 100, 1);
            painter.draw(new Canvas(glass), guide, light, p, backdrop, 100, 1);
            // Empty area of the panel, clear of the turn block, the divider and the light badge.
            int x = at(p.x, 800), y = at(p.y, 55);
            int withArtwork = glass.getPixel(x, y), withoutArtwork = plain.getPixel(x, y);
            assertTrue("frosted panel must be translucent: " + Integer.toHexString(withArtwork),
                    (withArtwork >>> 24) > 0 && ((withArtwork >>> 24) < 255));
            assertTrue("blue artwork must show through the glass: " + Integer.toHexString(withArtwork),
                    (withArtwork & 255) > ((withArtwork >> 16) & 255) + 8);
            assertTrue("without artwork the panel stays neutral: " + Integer.toHexString(withoutArtwork),
                    Math.abs((withoutArtwork & 255) - ((withoutArtwork >> 16) & 255)) < 8);
            // Still nothing painted outside the 560x62 bounds.
            assertEquals(0, glass.getPixel(p.x - 1, p.y + 35));
            assertEquals(0, glass.getPixel(p.x + NavigationCardPlacement.WIDTH, p.y + 35));
            assertEquals(0, glass.getPixel(p.x + 300, p.y + NavigationCardPlacement.HEIGHT));
        } finally { glass.recycle(); plain.recycle(); backdrop.recycle(); }
    }
}
