package dev.instrument.embracestudy;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import dev.instrument.recovered.EmbraceGeometry;
import dev.instrument.recovered.EmbracePainter;
import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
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
public class StudyCanvasTest {
    @Test
    public void nativeCanvasCoverHasPhotographAndArcs() throws Exception {
        StudyScene scene = scene();
        try {
            Bitmap frame = draw(scene, 1920, 720, 4000);
            assertTrue("Cover must contain real raster pixels", colors(frame, 805, 180, 1110, 480) > 100);
            assertTrue("Left inset arc must be rendered", brightPixels(frame, 240, 80, 390, 560) > 50);
            assertTrue("Right inset arc must be rendered", brightPixels(frame, 1530, 80, 1690, 560) > 50);
            save(frame, "embrace-cover.png");
        } finally { scene.dispose(); }
    }

    @Test
    public void nativeCanvasLyricsDiffersFromCover() throws Exception {
        StudyScene scene = scene();
        try {
            Bitmap cover = draw(scene, 1920, 720, 12500);
            scene.setLyrics(true);
            draw(scene, 1920, 720, 12500);
            Bitmap lyrics = draw(scene, 1920, 720, 13300);
            assertFalse(cover.sameAs(lyrics));
            assertTrue("Current lyric must have visible glyphs", brightPixels(lyrics, 610, 297, 1310, 372) > 100);
            save(lyrics, "embrace-lyrics.png");
        } finally { scene.dispose(); }
    }

    @Test
    public void nativeCanvasInsetAndPortraitFitWithoutCropping() throws Exception {
        StudyScene scene = scene();
        try {
            Bitmap inset = draw(scene, 1920, 720, 4000);
            assertTrue(brightPixels(inset, 240, 80, 390, 560) > 50);
            save(inset, "embrace-inset.png");
            Bitmap portrait = draw(scene, 720, 1280, 4000);
            assertEquals(0xff000000, portrait.getPixel(360, 100));
            assertEquals(0xff000000, portrait.getPixel(360, 1180));
            assertTrue(colors(portrait, 300, 590, 420, 690) > 25);
            save(portrait, "embrace-portrait.png");
        } finally { scene.dispose(); }
    }

    @Test
    public void originalEntranceStartsBlackAndRestoresCanvas() throws Exception {
        StudyScene scene = scene();
        try {
            Bitmap frame = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(frame);
            int count = canvas.getSaveCount();
            scene.draw(canvas, 1920, 720, 0);
            assertEquals(count, canvas.getSaveCount());
            assertEquals(1, colors(frame, 0, 0, 1920, 720));
            scene.setLyrics(true);
            scene.draw(canvas, 1920, 720, 6000);
            assertEquals(count, canvas.getSaveCount());
        } finally { scene.dispose(); }
    }

    @Test
    public void entranceFadesInWithoutMovingDemoIndicators() throws Exception {
        StudyScene scene = scene();
        try {
            for (long now : new long[] {1000, 1600, 2200, 4000}) {
                Bitmap frame = draw(scene, 1920, 720, now);
                assertWhiteMarker(frame, EmbraceGeometry.INSET, false, 96f / 260);
                assertWhiteMarker(frame, EmbraceGeometry.INSET, true, 3400f / 8000);
                frame.recycle();
            }
        } finally { scene.dispose(); }
    }

    @Test
    public void continuousRightScaleRestoresArcTicksAndIndicatorInOriginalGap() {
        EmbraceGeometry geometry = EmbraceGeometry.STANDARD;
        assertEquals("Keep the recovered reference gap unchanged", 2, geometry.segments(0, 1, true).length);
        Bitmap frame = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(frame);
            canvas.drawColor(0xff000000);
            EmbracePainter painter = new EmbracePainter();
            painter.drawScale(canvas, geometry, true, 3400f / 8000, 1, 0xff3cadec, true);
            for (float fraction = .66f; fraction <= .8f; fraction += .01f) {
                int pixel = frame.getPixel(Math.round(geometry.x(fraction, 0, true)),
                        Math.round(geometry.y(fraction, 0, true)));
                assertTrue("Right base arc must be continuous at " + fraction, (pixel & 255) > 25);
            }
            assertTrue("Restore the 6000 RPM tick", (frame.getPixel(
                    Math.round(geometry.x(.75f, -16, true)),
                    Math.round(geometry.y(.75f, -16, true))) & 255) > 90);
            painter.drawScale(canvas, geometry, true, .75f, 1, 0xff3cadec, true);
            assertWhiteMarker(frame, geometry, true, .75f);
        } finally { frame.recycle(); }
    }

    @Test
    public void longTrackStatusDoesNotResizeOrRepositionPreview() {
        try (ActivityController<StudyActivity> controller = Robolectric.buildActivity(StudyActivity.class).setup()) {
            StudyActivity activity = controller.get();
            ViewGroup content = activity.findViewById(android.R.id.content);
            measure(content);
            StudyView preview = activity.preview();
            int[] before = {preview.getLeft(), preview.getTop(), preview.getWidth(), preview.getHeight()};
            ((TextView) activity.findViewById(R.id.study_status_text)).setText(activity.getString(R.string.media_status,
                    "A very long album and song title ".repeat(100)));
            measure(content);
            assertArrayEquals(before, new int[] {
                    preview.getLeft(), preview.getTop(), preview.getWidth(), preview.getHeight()});
        }
    }

    @Test
    public void activityControlsPauseReplayAndLifecycle() {
        try (ActivityController<StudyActivity> controller = Robolectric.buildActivity(StudyActivity.class).setup()) {
            StudyActivity activity = controller.get();
            StudyView view = activity.preview();
            assertNotNull(view);
            click(activity, R.string.lyrics);
            assertTrue(view.isLyrics());
            assertTrue(view.isInset());
            click(activity, R.string.pause);
            long paused = view.elapsed();
            SystemClock.sleep(500);
            assertEquals(paused, view.elapsed());
            click(activity, R.string.replay);
            assertEquals(0, view.elapsed());
            click(activity, R.string.play);
            SystemClock.sleep(300);
            assertTrue(view.elapsed() >= 300);
            controller.pause();
            long backgrounded = view.elapsed();
            SystemClock.sleep(500);
            assertEquals(backgrounded, view.elapsed());
            controller.resume();
            SystemClock.sleep(100);
            assertEquals(backgrounded + 100, view.elapsed());
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        }
    }

    @Test
    public void playbackBarDrawsTrackProgressKnobAndLabels() throws Exception {
        // Demo clock at 12.6 s of a 30 s loop: progress 0.42, inset knob at x 928.
        Bitmap image = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(image);
            new PlaybackBar().draw(canvas, 12_600, 30_000, 0xff3cadec, 1f);
            // 0.6.88 shifted the bar 20px down with the enlarged cover; keep label/track probes
            // relative to barY so a further layout move cannot silently invalidate them.
            int barY = Math.round(PlaybackBar.barY());
            int knob = image.getPixel(928, barY);
            assertTrue("Knob must be a solid white dot", (knob >>> 24) > 200
                    && ((knob >> 16) & 255) > 200 && ((knob >> 8) & 255) > 200 && (knob & 255) > 200);
            int played = image.getPixel(780, barY);
            assertTrue("Played segment must carry the cover accent", (played & 255) > ((played >> 16) & 255) + 30
                    && (played >>> 24) > 150);
            int rest = image.getPixel(1150, barY);
            assertTrue("Remaining track must stay faint", (rest >>> 24) >= 25 && (rest >>> 24) <= 110);
            assertTrue("Elapsed label must be drawn", ink(image, 665, barY - 16, 745, barY + 18) > 10);
            assertTrue("Duration label must be drawn", ink(image, 1176, barY - 16, 1280, barY + 18) > 10);
            // v0.6.191: the lowered bar (y618) keeps a real gap below the spectrum (610) and
            // neither the track nor the time labels may enter the bottom navigation capsule (631).
            assertTrue("Bar must be lowered 4 px from the old y614 to y618",
                    barY == 618);
            assertEquals("Lowered bar must not enter the bottom navigation capsule",
                    0, ink(image, 630, 631, 1290, 710));

            Bitmap hidden = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
            try {
                Canvas coverCanvas = new Canvas(hidden);
                PlaybackBar bar = new PlaybackBar();
                bar.draw(coverCanvas, 12_600, 30_000, 0xff3cadec, 0f);
                assertEquals("Entrance reveal must keep the bar out of the black first frame",
                        0, ink(hidden, 560, barY - 28, 1360, barY + 32));
            } finally { hidden.recycle(); }

            Bitmap inset = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
            try {
                new PlaybackBar().draw(new Canvas(inset), 12_600, 30_000, 0xff3cadec, 1f);
                assertEquals("Gap between inset elapsed label and track stays empty",
                        0, ink(inset, 748, 605, 752, 612));
                assertTrue(ink(inset, 760, barY - 3, 900, barY + 4) > 20);
            } finally { inset.recycle(); }
            save(image, "playback-bar.png");
        } finally { image.recycle(); }
    }

    @Test
    public void playbackBarFollowsSceneClockAndFormatsTime() throws Exception {
        assertEquals(30_000L, StudyScene.DEMO_DURATION_MILLIS);
        assertEquals("0:13", PlaybackBar.format(12_600));
        assertEquals("0:00", PlaybackBar.format(0));
        assertEquals("1:05", PlaybackBar.format(65_000));
        assertEquals("Negative positions clamp to zero", "0:00", PlaybackBar.format(-1));

        // Both center modes keep the same media progress and fixed inset track.
        StudyScene coverScene = scene();
        StudyScene lyricScene = scene();
        Bitmap cover = null, lyrics = null;
        try {
            cover = draw(coverScene, 1920, 720, 12_600);
            // 42 600 ms is one full 30 s demo loop after 12 600 ms, so both frames sit on the
            // same point of the lyric clock without rewinding the scene.
            draw(lyricScene, 1920, 720, 42_300);
            lyricScene.setLyrics(true, 42_300);
            lyrics = draw(lyricScene, 1920, 720, 42_600);
            assertEquals(12_600L, coverScene.positionMillis());
            assertEquals(30_000L, coverScene.durationMillis());
            assertEquals("The demo loop wraps the progress clock", 12_600L, lyricScene.positionMillis());
            int bar = Math.round(PlaybackBar.barY());
            int white = brightAlongRow(lyrics, 700, 1221, bar);
            assertTrue("Lyric frame must show the knob, found " + white, white >= 8);
            assertTrue("Cover frame must also show the knob", brightAlongRow(cover, 700, 1221, bar) >= 8);
            for (Bitmap frame : new Bitmap[] {cover, lyrics}) {
                int pixel = frame.getPixel(928, bar);
                assertTrue("White knob must occupy the same expected coordinate in both modes",
                        ((pixel >> 16) & 255) > 220 && ((pixel >> 8) & 255) > 220 && (pixel & 255) > 220);
            }
            save(cover, "embrace-cover-with-bar.png");
            save(lyrics, "embrace-lyrics-with-bar.png");
        } finally {
            if (cover != null) cover.recycle();
            if (lyrics != null) lyrics.recycle();
            coverScene.dispose();
            lyricScene.dispose();
        }
    }

    @Test public void fixedInsetIgnoresLegacySavedLayoutAndHasNoLayoutToggle() {
        Bundle legacy = new Bundle();
        legacy.putBoolean("inset", false);
        try (ActivityController<StudyActivity> controller = Robolectric.buildActivity(StudyActivity.class)
                .create(legacy).start().resume().visible()) {
            StudyActivity activity = controller.get();
            assertTrue(activity.preview().isInset());
            assertNull(findButton(activity.findViewById(android.R.id.content), "标准布局"));
            assertNull(findButton(activity.findViewById(android.R.id.content), "内收布局"));
            click(activity, R.string.lyrics);
            assertTrue(activity.preview().isInset());
        }
        try (ActivityController<DualScreenActivity> controller = Robolectric.buildActivity(DualScreenActivity.class)
                .create(legacy).start().resume().visible()) {
            DualScreenActivity activity = controller.get();
            assertTrue(activity.primary().isInset());
            assertNull(findButton(activity.findViewById(android.R.id.content), "标准布局"));
            assertNull(findButton(activity.findViewById(android.R.id.content), "内收布局"));
        }
    }

    @Test public void playbackBarKeepsUnknownAndClampedProgressInsideInsetTrack() {
        Bitmap image = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            assertEquals(400, PlaybackBar.trackWidth(), 0);
            PlaybackBar bar = new PlaybackBar();
            for (long[] clock : new long[][] {{-1, 30000, 760}, {12600, 0, 760}, {60000, 30000, 1160}}) {
                image.eraseColor(0);
                bar.draw(new Canvas(image), clock[0], clock[1], 0xff3cadec, 1);
                int barY = Math.round(PlaybackBar.barY());
                int knob = image.getPixel((int) clock[2], barY);
                assertTrue((knob >>> 24) > 200 && (knob & 255) > 200);
                assertEquals(0, image.getPixel(748, barY));
                assertEquals(0, image.getPixel(1170, barY));
                assertTrue(ink(image, 1176, barY - 16, 1280, barY + 18) > 10);
            }
        } finally { image.recycle(); }
    }

    private static StudyScene scene() throws Exception {
        return new StudyScene(RuntimeEnvironment.getApplication().getAssets());
    }

    private static void measure(View view) {
        view.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 1920, 720);
    }

    static void assertWhiteMarker(Bitmap frame, EmbraceGeometry geometry, boolean right, float fraction) {
        int pixel = frame.getPixel(Math.round(geometry.x(fraction, 0, right)),
                Math.round(geometry.y(fraction, 0, right)));
        assertTrue("Indicator must stay at the demo value", ((pixel >> 16) & 255) > 240
                && ((pixel >> 8) & 255) > 240 && (pixel & 255) > 240);
    }

    private static Bitmap draw(StudyScene scene, int width, int height, long now) {
        Bitmap image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        scene.draw(new Canvas(image), width, height, now);
        return image;
    }

    private static int colors(Bitmap bitmap, int left, int top, int right, int bottom) {
        Set<Integer> result = new HashSet<>();
        for (int y = top; y < bottom; y += 2)
            for (int x = left; x < right; x += 2) result.add(bitmap.getPixel(x, y));
        return result.size();
    }

    private static int brightPixels(Bitmap image, int left, int top, int right, int bottom) {
        int count = 0;
        for (int y = top; y < bottom; y++)
            for (int x = left; x < right; x++) {
                int pixel = image.getPixel(x, y);
                if (((pixel >> 16) & 255) > 170 && ((pixel >> 8) & 255) > 170
                        && (pixel & 255) > 170) count++;
            }
        return count;
    }

    /** Non-transparent pixels in a region, for checks on an otherwise empty bitmap. */
    private static int ink(Bitmap image, int left, int top, int right, int bottom) {
        int count = 0;
        for (int y = top; y < bottom; y++)
            for (int x = left; x < right; x++)
                if (image.getPixel(x, y) >>> 24 != 0) count++;
        return count;
    }

    /** Strongly white pixels along one row; the knob is the only such feature in the bar band. */
    private static int brightAlongRow(Bitmap image, int left, int right, int y) {
        int count = 0;
        for (int x = left; x < right; x++) {
            int pixel = image.getPixel(x, y);
            if (((pixel >> 16) & 255) > 200 && ((pixel >> 8) & 255) > 200 && (pixel & 255) > 200) count++;
        }
        return count;
    }

    private static void save(Bitmap bitmap, String name) throws Exception {
        File folder = new File(System.getProperty("study.screenshots"));
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IllegalStateException("Cannot create screenshot folder");
        try (FileOutputStream output = new FileOutputStream(new File(folder, name))) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output));
        }
    }

    private static void click(StudyActivity activity, int resource) {
        Button button = findButton(activity.findViewById(android.R.id.content), activity.getString(resource));
        assertNotNull("Missing button", button);
        button.performClick();
    }

    private static Button findButton(View view, String text) {
        if (view instanceof Button && text.contentEquals(((Button) view).getText())) return (Button) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                Button button = findButton(group.getChildAt(i), text);
                if (button != null) return button;
            }
        }
        return null;
    }
}
