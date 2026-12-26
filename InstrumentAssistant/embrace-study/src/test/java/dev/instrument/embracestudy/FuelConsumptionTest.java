package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.SystemClock;
import dev.instrument.recovered.EmbraceGeometry;
import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class FuelConsumptionTest {
    @Test public void noSourceNeverInventsFuelOrUnits() {
        FuelConsumption fuel = FuelConsumption.noData();
        assertNull(fuel.current(false, 5000));
        assertNull(fuel.current(true, 5000));
        assertEquals("暂无数据", fuel.status(false, 5000));
        assertEquals("瞬时油耗：暂无数据；平均油耗：暂无数据。", fuel.description(5000));
        assertFalse(fuel.hasReadings());
    }

    @Test public void malformedAndUnknownUnitReadingsAreRejected() {
        for (float value : new float[] {-1, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY}) {
            assertNull(reading(value, FuelConsumption.Unit.LITERS_PER_100_KM, 0));
        }
        assertNull(reading(8, null, 0));
        assertNull(reading(8, FuelConsumption.Unit.LITERS_PER_100_KM, -1));
        assertNull(FuelConsumption.Reading.fromVerifiedSource(8,
                FuelConsumption.Unit.LITERS_PER_100_KM, null, 0));
        assertNull(FuelConsumption.Reading.fromVerifiedSource(8,
                FuelConsumption.Unit.LITERS_PER_100_KM, "  ", 0));
    }

    @Test public void unitsAndLegitimateZeroStayExplicitWithoutConversion() {
        FuelConsumption fuel = FuelConsumption.readings(
                reading(0, FuelConsumption.Unit.LITERS_PER_HOUR, 0),
                reading(8.4f, FuelConsumption.Unit.LITERS_PER_100_KM, 0));
        assertEquals("0.0", fuel.current(false, 0).number());
        assertEquals("L/h", fuel.status(false, 0));
        assertEquals("8.4", fuel.current(true, 0).number());
        assertEquals("L/100km", fuel.status(true, 0));
        assertNull(FuelConsumption.readings(null,
                reading(1.2f, FuelConsumption.Unit.LITERS_PER_HOUR, 0)).average);
        assertEquals("0.0", reading(-0.0f, FuelConsumption.Unit.LITERS_PER_HOUR, 0).number());
    }

    @Test public void independentExpiryAndFutureTimestampsFailClosed() {
        FuelConsumption fuel = FuelConsumption.readings(
                reading(5, FuelConsumption.Unit.LITERS_PER_100_KM, 100),
                reading(8, FuelConsumption.Unit.LITERS_PER_100_KM, 100));
        assertNull(fuel.current(false, 99));
        assertNull(fuel.current(true, 99));
        assertNotNull(fuel.current(false, 100 + FuelConsumption.INSTANT_MAX_AGE_MILLIS - 1));
        assertNull(fuel.current(false, 100 + FuelConsumption.INSTANT_MAX_AGE_MILLIS));
        assertEquals("数据已过期", fuel.status(false, 10100));
        assertNotNull(fuel.current(true, 10100));
        assertNull(fuel.current(true, 100 + FuelConsumption.AVERAGE_MAX_AGE_MILLIS));
        assertNull(fuel.current(false, Long.MAX_VALUE));
    }

    @Test public void painterIsBoundedRestoresCanvasAndRespectsBlackEntrance() {
        Bitmap image = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(image);
            int saves = canvas.getSaveCount();
            FuelConsumptionPainter painter = new FuelConsumptionPainter();
            painter.draw(canvas, FuelConsumption.noData(), 0, 0);
            assertEquals(0, ink(image, 0, 0, 1920, 720));
            painter.draw(canvas, FuelConsumption.readings(
                    reading(Float.MAX_VALUE, FuelConsumption.Unit.LITERS_PER_100_KM, 0), null), 0, 1);
            assertEquals(saves, canvas.getSaveCount());
            assertTrue(ink(image, 400, FuelConsumptionPainter.TOP, 610, FuelConsumptionPainter.BOTTOM) > 1000);
            assertTrue(ink(image, 1310, FuelConsumptionPainter.TOP, 1520, FuelConsumptionPainter.BOTTOM) > 1000);
            int[] pixels = new int[1920 * 720];
            image.getPixels(pixels, 0, 1920, 0, 0, 1920, 720);
            for (int i = 0; i < pixels.length; i++) {
                if (!band(i % 1920, i / 1920)) assertEquals(0, pixels[i]);
            }
        } finally { image.recycle(); }
    }

    @Test public void readoutsAreTransparentSoTheFactoryClusterShowsThrough() {
        // 0.6.53 removed the dark rounded plate behind "瞬时油耗 / 平均油耗": on the car that plate
        // was the only thing masking the factory readouts underneath. Only text may be painted now,
        // so the inner corners of both rectangles have to stay empty.
        Bitmap image = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            FuelConsumptionPainter painter = new FuelConsumptionPainter();
            painter.draw(new Canvas(image), FuelConsumption.readings(
                    reading(6.2f, FuelConsumption.Unit.LITERS_PER_100_KM, 0),
                    reading(8.4f, FuelConsumption.Unit.LITERS_PER_100_KM, 0)), 0, 1);
            for (int left : new int[] {FuelConsumptionPainter.LEFT, FuelConsumptionPainter.RIGHT}) {
                int corner = image.getPixel(left + 3, FuelConsumptionPainter.TOP + 3);
                assertEquals("no plate is allowed in the card corner: " + Integer.toHexString(corner),
                        0, corner >>> 24);
                int bottom = image.getPixel(left + 3, FuelConsumptionPainter.BOTTOM - 3);
                assertEquals("no plate is allowed in the card corner: " + Integer.toHexString(bottom),
                        0, bottom >>> 24);
            }
            // The readings themselves are still painted.
            assertTrue(ink(image, FuelConsumptionPainter.LEFT, FuelConsumptionPainter.TOP,
                    FuelConsumptionPainter.LEFT + FuelConsumptionPainter.WIDTH,
                    FuelConsumptionPainter.BOTTOM) > 300);
        } finally { image.recycle(); }
    }

    @Test public void coverAndLyricsKeepArcsMusicAndCapsuleOutsideFuelBands() throws Exception {
        for (boolean lyrics : new boolean[] {false, true}) {
            StudyScene missing = scene(), fixture = scene();
            Bitmap before = null, after = null;
            try {
                missing.setLyrics(lyrics, 0);
                fixture.setLyrics(lyrics, 0);
                missing.setNavigationRoute(NavigationRoute.noData().next());
                fixture.setNavigationRoute(missing.navigationRoute());
                long now = SystemClock.elapsedRealtime();
                fixture.setFuelConsumption(FuelConsumption.readings(
                        reading(6.2f, FuelConsumption.Unit.LITERS_PER_100_KM, now),
                        reading(8.4f, FuelConsumption.Unit.LITERS_PER_100_KM, now)));
                before = draw(missing, 1920, 720);
                after = draw(fixture, 1920, 720);
                int[] a = new int[1920 * 720], b = new int[a.length];
                before.getPixels(a, 0, 1920, 0, 0, 1920, 720);
                after.getPixels(b, 0, 1920, 0, 0, 1920, 720);
                int changed = 0;
                for (int i = 0; i < a.length; i++) if (a[i] != b[i]) {
                    assertTrue("Fuel moved existing theme pixel", band(i % 1920, i / 1920));
                    changed++;
                }
                assertTrue(changed > 300);
                StudyCanvasTest.assertWhiteMarker(after, EmbraceGeometry.INSET, false, 96f / 260);
                StudyCanvasTest.assertWhiteMarker(after, EmbraceGeometry.INSET, true, 3400f / 8000);
                save(before, lyrics ? "fuel-no-data-lyrics.png" : "fuel-no-data-cover.png");
                save(after, lyrics ? "fuel-fixture-lyrics.png" : "fuel-fixture-cover.png");
            } finally {
                if (before != null) before.recycle();
                if (after != null) after.recycle();
                missing.dispose();
                fixture.dispose();
            }
        }
    }

    @Test public void privateScreenSharesSnapshotAndMediaReplayCannotRewriteIt() throws Exception {
        StudyView main = new StudyView(RuntimeEnvironment.getApplication());
        StudyView cluster = new StudyView(RuntimeEnvironment.getApplication());
        try {
            FuelConsumption fuel = FuelConsumption.readings(
                    reading(2, FuelConsumption.Unit.LITERS_PER_HOUR, SystemClock.elapsedRealtime()), null);
            main.setFuelConsumption(fuel);
            main.cycleNavigationCapsule();
            main.cycleTrafficCountdown();
            cluster.copyStateFrom(main, true);
            assertSame(fuel, cluster.fuelConsumption());
            main.setLyrics(true);
            main.replay();
            main.setMedia(null);
            assertSame(fuel, main.fuelConsumption());
            cluster.copyStateFrom(main, false);
            assertSame(fuel, cluster.fuelConsumption());
            assertSame(main.trafficCountdown(), cluster.trafficCountdown());
            assertSame(main.navigationRoute(), cluster.navigationRoute());
            main.setFuelConsumption(null);
            cluster.copyStateFrom(main, false);
            assertFalse(cluster.fuelConsumption().hasReadings());
        } finally { main.dispose(); cluster.dispose(); }
    }

    @Test public void pausedAnimationStillExpiresFuelAndAccessibility() throws Exception {
        StudyView view = new StudyView(RuntimeEnvironment.getApplication());
        Bitmap image = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            view.layout(0, 0, 1920, 720);
            view.setActive(true);
            view.setPlaying(false);
            view.setFuelConsumption(FuelConsumption.readings(
                    reading(2, FuelConsumption.Unit.LITERS_PER_HOUR, SystemClock.elapsedRealtime()), null));
            assertTrue(view.getContentDescription().toString().contains("2.0 L/h"));
            Shadows.shadowOf(android.os.Looper.getMainLooper())
                    .idleFor(Duration.ofMillis(FuelConsumption.INSTANT_MAX_AGE_MILLIS));
            view.draw(new Canvas(image));
            assertEquals(0, view.elapsed());
            assertTrue(view.getContentDescription().toString().contains("瞬时油耗：数据已过期"));
            assertFalse(view.getContentDescription().toString().contains("2.0 L/h"));
        } finally { image.recycle(); view.dispose(); }
    }

    @Test public void activityRecreationDoesNotPersistVehicleSamples() {
        Bundle saved = new Bundle();
        try (ActivityController<StudyActivity> controller = Robolectric.buildActivity(StudyActivity.class).setup()) {
            controller.get().preview().setFuelConsumption(FuelConsumption.readings(
                    reading(3, FuelConsumption.Unit.LITERS_PER_HOUR, SystemClock.elapsedRealtime()), null));
            controller.saveInstanceState(saved);
        }
        try (ActivityController<StudyActivity> controller = Robolectric.buildActivity(StudyActivity.class)
                .create(saved).start().resume().visible()) {
            assertFalse(controller.get().preview().fuelConsumption().hasReadings());
            assertTrue(controller.get().preview().getContentDescription().toString().contains("油耗：暂无数据"));
        }
    }

    @Test public void portraitLetterboxesBothFuelCards() throws Exception {
        StudyScene scene = scene();
        Bitmap image = null;
        try {
            image = draw(scene, 720, 1280);
            float scale = 720f / 1920;
            int origin = Math.round((1280 - 720 * scale) / 2);
            // The plate is gone, so there is no solid block to sample any more: count the ink of
            // the two readout bands instead, which is what "both cards are drawn" actually means.
            assertTrue("left readout must be drawn in the letterbox",
                    ink(image, Math.round(FuelConsumptionPainter.LEFT * scale),
                            origin + Math.round(FuelConsumptionPainter.TOP * scale),
                            Math.round((FuelConsumptionPainter.LEFT + FuelConsumptionPainter.WIDTH) * scale),
                            origin + Math.round(FuelConsumptionPainter.BOTTOM * scale)) > 50);
            assertTrue("right readout must be drawn in the letterbox",
                    ink(image, Math.round(FuelConsumptionPainter.RIGHT * scale),
                            origin + Math.round(FuelConsumptionPainter.TOP * scale),
                            Math.round((FuelConsumptionPainter.RIGHT + FuelConsumptionPainter.WIDTH) * scale),
                            origin + Math.round(FuelConsumptionPainter.BOTTOM * scale)) > 50);
            assertEquals(0xff000000, image.getPixel(360, 1100));
        } finally { if (image != null) image.recycle(); scene.dispose(); }
    }

    private static FuelConsumption.Reading reading(float value, FuelConsumption.Unit unit, long time) {
        return FuelConsumption.Reading.fromVerifiedSource(value, unit, "host-test-fixture-only", time);
    }
    private static boolean band(int x, int y) {
        return y >= FuelConsumptionPainter.TOP && y < FuelConsumptionPainter.BOTTOM
                && ((x >= FuelConsumptionPainter.LEFT && x < FuelConsumptionPainter.LEFT + FuelConsumptionPainter.WIDTH)
                || (x >= FuelConsumptionPainter.RIGHT && x < FuelConsumptionPainter.RIGHT + FuelConsumptionPainter.WIDTH));
    }
    private static int ink(Bitmap image, int left, int top, int right, int bottom) {
        int count = 0;
        for (int y = top; y < bottom; y++) for (int x = left; x < right; x++)
            if (image.getPixel(x, y) >>> 24 != 0) count++;
        return count;
    }
    private static StudyScene scene() throws Exception {
        return new StudyScene(RuntimeEnvironment.getApplication().getAssets());
    }
    private static Bitmap draw(StudyScene scene, int width, int height) {
        Bitmap image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        scene.draw(new Canvas(image), width, height, 12000);
        return image;
    }
    private static void save(Bitmap image, String name) throws Exception {
        File folder = new File(System.getProperty("study.screenshots"));
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IllegalStateException("No screenshot folder");
        try (FileOutputStream stream = new FileOutputStream(new File(folder, name))) {
            assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, stream));
        }
    }
}
