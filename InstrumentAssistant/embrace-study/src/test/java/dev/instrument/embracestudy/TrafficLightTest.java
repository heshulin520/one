package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import dev.instrument.recovered.EmbraceGeometry;
import java.io.File;
import java.io.FileOutputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TrafficLightTest {
    @Test public void noSourceAndInvalidSavedStateNeverInventAReading() {
        TrafficLightCountdown waiting = TrafficLightCountdown.waiting();
        assertUnknown(waiting.read(0));
        assertUnknown(waiting.read(Long.MAX_VALUE));
        assertUnknown(waiting.next(100).next(100).read(500));
        assertEquals(TrafficLightCountdown.Mode.WAITING, TrafficLightCountdown.restore(99, 0).mode);
        assertEquals(TrafficLightCountdown.Mode.WAITING, TrafficLightCountdown.restore(1, -1).mode);
        assertUnknown(waiting.next(100).read(99));
    }

    @Test public void labelledDemoUsesCeilingSecondsAndExactPhaseBoundaries() {
        TrafficLightCountdown demo = TrafficLightCountdown.waiting().next(2000);
        assertReading(demo, 2000, TrafficLightCountdown.Phase.RED, 30);
        assertReading(demo, 2999, TrafficLightCountdown.Phase.RED, 30);
        assertReading(demo, 3000, TrafficLightCountdown.Phase.RED, 29);
        assertReading(demo, 31999, TrafficLightCountdown.Phase.RED, 1);
        assertReading(demo, 32000, TrafficLightCountdown.Phase.GREEN, 25);
        assertReading(demo, 56999, TrafficLightCountdown.Phase.GREEN, 1);
        assertReading(demo, 57000, TrafficLightCountdown.Phase.YELLOW, 5);
        assertReading(demo, 61999, TrafficLightCountdown.Phase.YELLOW, 1);
        assertReading(demo, 62000, TrafficLightCountdown.Phase.RED, 30);
    }

    @Test public void sharedCountdownIsIndependentOfMusicPauseSeekAndReplay() throws Exception {
        StudyView main = new StudyView(RuntimeEnvironment.getApplication());
        StudyView cluster = new StudyView(RuntimeEnvironment.getApplication());
        try {
            main.cycleTrafficCountdown();
            cluster.copyStateFrom(main, true);
            assertSame(main.trafficCountdown(), cluster.trafficCountdown());
            main.setPlaying(false);
            main.setMedia(new MediaFrame(new android.media.MediaMetadata.Builder()
                    .putString(android.media.MediaMetadata.METADATA_KEY_MEDIA_ID, "different-track").build(), null));
            main.replay();
            SystemClock.sleep(1200);
            long now = SystemClock.uptimeMillis();
            assertEquals(29, main.trafficCountdown().read(now).seconds);
            assertEquals(29, cluster.trafficCountdown().read(now).seconds);
            main.cycleTrafficCountdown();
            cluster.copyStateFrom(main, false);
            assertEquals(TrafficLightCountdown.Mode.HIDDEN, cluster.trafficCountdown().mode);
        } finally { main.dispose(); cluster.dispose(); }
    }

    @Test public void badgeHasSignalColorsAndNoInkOutsideItsReservedBand() throws Exception {
        Bitmap frame = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            TrafficLightBadge badge = new TrafficLightBadge();
            TrafficLightCountdown demo = TrafficLightCountdown.waiting().next(1000);
            Canvas canvas = new Canvas(frame);
            int saves = canvas.getSaveCount();
            for (long time : new long[] {1000, 31000, 56000}) {
                frame.eraseColor(0);
                badge.draw(canvas, demo, time, 1);
                assertEquals(TrafficLightBadge.colorFor(demo.read(time).phase),
                        frame.getPixel(TrafficLightBadge.LEFT + 40, TrafficLightBadge.TOP + 35));
                assertEquals(0, frame.getPixel(960, TrafficLightBadge.BOTTOM + 1));
                assertEquals(0, frame.getPixel(TrafficLightBadge.LEFT - 1, 70));
                assertEquals(saves, canvas.getSaveCount());
            }
            frame.eraseColor(0);
            badge.draw(canvas, TrafficLightCountdown.waiting(), 1, 1);
            assertEquals(TrafficLightBadge.colorFor(TrafficLightCountdown.Phase.UNKNOWN),
                    frame.getPixel(TrafficLightBadge.LEFT + 40, TrafficLightBadge.TOP + 35));
            frame.eraseColor(0);
            badge.draw(canvas, demo, 1000, 0);
            assertEquals(0, ink(frame));
            badge.draw(canvas, demo.next(1000), 1000, 1);
            assertEquals(0, ink(frame));
        } finally { frame.recycle(); }
    }

    @Test public void badgeDoesNotChangeRecoveredArcsCoverLyricsOrProgressPixels() throws Exception {
        for (boolean lyrics : new boolean[] {false, true}) {
            StudyScene hidden = scene(), visible = scene();
            Bitmap before = null, after = null;
            try {
                hidden.setLyrics(lyrics, 0);
                visible.setLyrics(lyrics, 0);
                hidden.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
                visible.setTrafficCountdown(TrafficLightCountdown.waiting().next(SystemClock.uptimeMillis()));
                before = draw(hidden, 1920, 720);
                after = draw(visible, 1920, 720);
                int changed = 0;
                for (int y = 0; y < 720; y++)
                    for (int x = 0; x < 1920; x++) {
                        if (x >= TrafficLightBadge.LEFT && x < TrafficLightBadge.RIGHT
                                && y >= TrafficLightBadge.TOP && y < TrafficLightBadge.BOTTOM) {
                            if (before.getPixel(x, y) != after.getPixel(x, y)) changed++;
                        } else assertEquals("Traffic badge changed recovered pixels at " + x + "," + y,
                                before.getPixel(x, y), after.getPixel(x, y));
                    }
                assertTrue(changed > 1000);
                EmbraceGeometry geometry = EmbraceGeometry.INSET;
                StudyCanvasTest.assertWhiteMarker(after, geometry, false, 96f / 260);
                StudyCanvasTest.assertWhiteMarker(after, geometry, true, 3400f / 8000);
                save(after, lyrics ? "traffic-inset-lyrics.png" : "traffic-inset-cover.png");
            } finally {
                if (before != null) before.recycle();
                if (after != null) after.recycle();
                hidden.dispose();
                visible.dispose();
            }
        }
    }

    @Test public void controlsPreserveViewportAndSaveModeAndSharedClockAnchor() {
        Bundle saved = new Bundle();
        try (ActivityController<StudyActivity> controller = Robolectric.buildActivity(StudyActivity.class).setup()) {
            StudyActivity activity = controller.get();
            View root = activity.findViewById(android.R.id.content);
            measure(root);
            int top = activity.preview().getTop(), height = activity.preview().getHeight();
            findButton(root, activity.getString(R.string.traffic_demo)).performClick();
            assertEquals(TrafficLightCountdown.Mode.DEMO, activity.preview().trafficCountdown().mode);
            assertNotNull(findButton(root, activity.getString(R.string.traffic_hide)));
            measure(root);
            assertEquals(top, activity.preview().getTop());
            assertEquals(height, activity.preview().getHeight());
            controller.saveInstanceState(saved);
            assertEquals(1, saved.getInt("traffic_mode"));
            assertEquals(activity.preview().trafficCountdown().startedAt, saved.getLong("traffic_start"));
        }
        try (ActivityController<StudyActivity> controller = Robolectric.buildActivity(StudyActivity.class)
                .create(saved).start().resume().visible()) {
            assertEquals(TrafficLightCountdown.Mode.DEMO, controller.get().preview().trafficCountdown().mode);
            assertEquals(saved.getLong("traffic_start"), controller.get().preview().trafficCountdown().startedAt);
            controller.get().preview().cycleTrafficCountdown();
            assertEquals(TrafficLightCountdown.Mode.HIDDEN, controller.get().preview().trafficCountdown().mode);
            controller.get().preview().cycleTrafficCountdown();
            assertEquals(TrafficLightCountdown.Mode.WAITING, controller.get().preview().trafficCountdown().mode);
        }
    }

    @Test public void portraitPreviewFitsWholeBadgeWithoutCropping() throws Exception {
        StudyScene scene = scene();
        Bitmap portrait = null;
        try {
            portrait = draw(scene, 720, 1280);
            float scale = 720f / 1920;
            int y = Math.round((1280 - 720 * scale) / 2
                    + (TrafficLightBadge.TOP + 35) * scale);
            int x = Math.round((TrafficLightBadge.LEFT + 40) * scale);
            assertEquals(TrafficLightBadge.colorFor(TrafficLightCountdown.Phase.UNKNOWN), portrait.getPixel(x, y));
            assertEquals(0xff000000, portrait.getPixel(360, 100));
        } finally { if (portrait != null) portrait.recycle(); scene.dispose(); }
    }

    @Test public void liveReadingHoldsTwelveSecondsAndTicksDownLikeXiaoba() {
        TrafficLightCountdown live = TrafficLightCountdown.live(
                TrafficLightCountdown.Phase.RED, 30, 1, 1000);
        assertReading(live, 1000, TrafficLightCountdown.Phase.RED, 30);
        assertReading(live, 5999, TrafficLightCountdown.Phase.RED, 26);
        assertReading(live, 12000, TrafficLightCountdown.Phase.RED, 19);
        assertReading(live, 12999, TrafficLightCountdown.Phase.RED, 19);
        assertUnknown(live.read(13000)); // held exactly 12s, then expires
        assertEquals(TrafficLightCountdown.LIVE_MAX_AGE_MS, 12000);
    }

    @Test public void sparseDirectionUpdateReusesOnlySourceReportedLaneDirections() {
        java.util.List<TrafficLightCountdown.Slot> first = new java.util.ArrayList<>();
        first.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.RED, 30, 1));
        first.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.GREEN, 24, 2));
        int[] remembered = new int[TrafficLightCountdown.MAX_SLOTS];
        java.util.Arrays.fill(remembered, -1);
        TrafficLightCountdown rememberedGroup = TrafficLightCountdown.liveSlots(first, 1000);
        TrafficLightCountdown.rememberDirections(rememberedGroup, remembered);
        assertEquals(1, remembered[0]);
        assertEquals(2, remembered[1]);

        java.util.List<TrafficLightCountdown.Slot> sparse = new java.util.ArrayList<>();
        sparse.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.RED, 12, 1));
        sparse.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.GREEN, 8, -1));
        TrafficLightCountdown next = TrafficLightCountdown.withRememberedDirections(
                TrafficLightCountdown.liveSlots(sparse, 2000), remembered);
        assertEquals("a reported lane direction survives a sparse update", 2,
                next.slots.get(1).direction);
        assertEquals(TrafficLightCountdown.Phase.GREEN, next.slots.get(1).phase);
        assertEquals(8, next.readSlots(2000).get(1).seconds);

        java.util.Arrays.fill(remembered, -1);
        TrafficLightCountdown neverReported = TrafficLightCountdown.withRememberedDirections(
                TrafficLightCountdown.liveSlots(sparse, 2000), remembered);
        assertEquals("a lane that was never reported never gets an invented arrow", -1,
                neverReported.slots.get(1).direction);
    }

    @Test public void liveCountdownNeverGoesNegativeAndKeepsTheReportedPhase() {
        TrafficLightCountdown shortLight = TrafficLightCountdown.live(
                TrafficLightCountdown.Phase.GREEN, 2, 0, 1000);
        assertReading(shortLight, 5000, TrafficLightCountdown.Phase.GREEN, 0);
        assertUnknown(shortLight.read(13000));
    }

    private static void assertUnknown(TrafficLightCountdown.Reading reading) {
        assertEquals(TrafficLightCountdown.Phase.UNKNOWN, reading.phase);
        assertEquals(-1, reading.seconds);
    }
    private static void assertReading(TrafficLightCountdown countdown, long time,
            TrafficLightCountdown.Phase phase, int seconds) {
        assertEquals(phase, countdown.read(time).phase);
        assertEquals(seconds, countdown.read(time).seconds);
    }
    private static StudyScene scene() throws Exception {
        return new StudyScene(RuntimeEnvironment.getApplication().getAssets());
    }
    private static Bitmap draw(StudyScene scene, int width, int height) {
        Bitmap frame = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        scene.draw(new Canvas(frame), width, height, 12000);
        return frame;
    }
    private static int ink(Bitmap image) {
        int count = 0;
        for (int y = 0; y < image.getHeight(); y++)
            for (int x = 0; x < image.getWidth(); x++) if (image.getPixel(x, y) >>> 24 != 0) count++;
        return count;
    }
    private static void measure(View view) {
        view.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 1920, 720);
    }
    private static Button findButton(View view, String text) {
        if (view instanceof Button && text.contentEquals(((Button) view).getText())) return (Button) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                Button found = findButton(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }
    private static void save(Bitmap bitmap, String name) throws Exception {
        File folder = new File(System.getProperty("study.screenshots"));
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IllegalStateException("No screenshot folder");
        try (FileOutputStream stream = new FileOutputStream(new File(folder, name))) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream));
        }
    }
}
