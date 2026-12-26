package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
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
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NavigationCapsuleTest {
    @Test public void noSourceOrMalformedSegmentsNeverDisplayAnInventedRoute() {
        assertEquals(NavigationRoute.Mode.NO_DATA, NavigationRoute.noData().mode);
        for (NavigationRoute route : new NavigationRoute[] {
                NavigationRoute.preview(0, 0, new int[] {1}, new int[] {1}),
                NavigationRoute.preview(1, 2, new int[] {1}, new int[] {1}),
                NavigationRoute.preview(1, -1, new int[] {1}, new int[] {1}),
                NavigationRoute.preview(1, 1, null, new int[] {1}),
                NavigationRoute.preview(1, 1, new int[] {1}, null),
                NavigationRoute.preview(1, 1, new int[] {1}, new int[] {}),
                NavigationRoute.preview(1, 1, new int[] {1}, new int[] {-1}),
                NavigationRoute.preview(1, 1, new int[] {1}, new int[] {0}),
                NavigationRoute.preview(1, 1, new int[257], new int[257]),
                NavigationRoute.restore(99), NavigationRoute.restore(-1)}) {
            assertEquals(NavigationRoute.Mode.NO_DATA, route.mode);
            assertEquals(0, route.count());
        }
    }

    @Test public void segmentCopiesAndLongTotalsProtectSharedScreenState() {
        int[] statuses = {1, 3}, lengths = {Integer.MAX_VALUE, Integer.MAX_VALUE};
        NavigationRoute route = NavigationRoute.preview(100, 50, statuses, lengths);
        statuses[0] = 2;
        lengths[0] = 0;
        assertEquals(1, route.status(0));
        assertEquals(Integer.MAX_VALUE, route.length(0));
        assertEquals(4294967294L, route.segmentMeters);
        assertEquals(.5f, route.progress(), 0);
        NavigationRoute zeroSegment = NavigationRoute.preview(100, 50, new int[] {1, 2}, new int[] {0, 20});
        assertEquals(NavigationRoute.Mode.DEMO, zeroSegment.mode);
        assertEquals(20, zeroSegment.segmentMeters);
    }

    @Test public void originalPreviewFixtureAndProgressEndpointsArePreserved() {
        NavigationRoute route = NavigationRoute.noData().next();
        assertEquals(21000, route.totalMeters);
        assertEquals(14700, route.remainingMeters);
        assertEquals(14700, route.segmentMeters);
        assertEquals(7, route.count());
        assertEquals(.3f, route.progress(), .00001f);
        assertEquals(3, route.status(4));
        assertEquals(600, route.length(4));
        assertEquals(0, NavigationRoute.preview(100, 100, new int[] {1}, new int[] {100}).progress(), 0);
        assertEquals(1, NavigationRoute.preview(100, 0, new int[] {1}, new int[] {100}).progress(), 0);
        assertEquals(NavigationRoute.Mode.HIDDEN, route.next().mode);
        assertEquals(NavigationRoute.Mode.NO_DATA, route.next().next().mode);
    }

    @Test public void originalCapsuleColorsRatiosGapsAndPlainArrowReachNativeCanvas() throws Exception {
        Bitmap image = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(image);
            int saves = canvas.getSaveCount();
            new NavigationCapsulePainter().draw(canvas, NavigationRoute.noData().next(), 1);
            assertEquals(saves, canvas.getSaveCount());
            assertEquals(-12723068, image.getPixel(862, 683)); // First 900 m segment.
            assertEquals(-14040, image.getPixel(873, 683)); // Second 400 m segment.
            assertEquals(-45745, image.getPixel(1076, 683)); // Fifth 600 m segment.
            assertEquals(-10453621, image.getPixel(730, 683)); // Completed 30%.
            assertEquals(-525829, image.getPixel(850, 683)); // Recovered plain arrow fill.
            assertNotEquals(-12723068, image.getPixel(867, 683)); // Original .08 * height gap.
            assertEquals(-4776901, NavigationCapsulePainter.colorFor(4));
            assertEquals(-16734101, NavigationCapsulePainter.colorFor(5));
            assertEquals(-8875876, NavigationCapsulePainter.colorFor(999));
            assertEquals(0, image.getPixel(960, NavigationCapsulePainter.TOP - 1));
            assertEquals(0, image.getPixel(960, NavigationCapsulePainter.BOTTOM));
            save(image, "navigation-capsule.png");
        } finally { image.recycle(); }
    }

    @Test public void hiddenNoSourceAndEntranceHaveNoCapsuleInk() {
        Bitmap image = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(image);
            NavigationCapsulePainter painter = new NavigationCapsulePainter();
            painter.draw(canvas, NavigationRoute.noData(), 1);
            painter.draw(canvas, NavigationRoute.restore(2), 1);
            painter.draw(canvas, NavigationRoute.noData().next(), 0);
            int[] pixels = new int[1920 * 720];
            image.getPixels(pixels, 0, 1920, 0, 0, 1920, 720);
            for (int pixel : pixels) assertEquals(0, pixel);
        } finally { image.recycle(); }
    }

    @Test public void capsuleNeverMovesOrOverpaintsRecoveredMusicInFixedInsetLayout() throws Exception {
            for (boolean lyrics : new boolean[] {false, true}) {
                StudyScene plain = scene(), capsule = scene();
                Bitmap before = null, after = null;
                try {
                    plain.setLyrics(lyrics, 0);
                    capsule.setLyrics(lyrics, 0);
                    capsule.setNavigationRoute(NavigationRoute.noData().next());
                    before = draw(plain, 1920, 720);
                    after = draw(capsule, 1920, 720);
                    int[] a = new int[1920 * 720], b = new int[a.length];
                    before.getPixels(a, 0, 1920, 0, 0, 1920, 720);
                    after.getPixels(b, 0, 1920, 0, 0, 1920, 720);
                    int changed = 0;
                    for (int i = 0; i < a.length; i++) {
                        int x = i % 1920, y = i / 1920;
                        boolean band = x >= NavigationCapsulePainter.LEFT && x < NavigationCapsulePainter.RIGHT
                                && y >= NavigationCapsulePainter.TOP && y < NavigationCapsulePainter.BOTTOM;
                        if (a[i] != b[i]) {
                            if (!band) fail("Capsule altered recovered pixels at " + x + "," + y);
                            changed++;
                        }
                    }
                    assertTrue(changed > 3000);
                    EmbraceGeometry geometry = EmbraceGeometry.INSET;
                    StudyCanvasTest.assertWhiteMarker(after, geometry, false, 96f / 260);
                    StudyCanvasTest.assertWhiteMarker(after, geometry, true, 3400f / 8000);
                    save(after, lyrics ? "navigation-inset-lyrics.png" : "navigation-inset-cover.png");
                } finally {
                    if (before != null) before.recycle();
                    if (after != null) after.recycle();
                    plain.dispose();
                    capsule.dispose();
                }
            }
    }

    @Test public void controlsSaveRouteAndShareItWithoutChangingTrafficOrMedia() throws Exception {
        Bundle saved = new Bundle();
        try (ActivityController<StudyActivity> controller = Robolectric.buildActivity(StudyActivity.class).setup()) {
            StudyActivity activity = controller.get();
            View root = activity.findViewById(android.R.id.content);
            measure(root);
            int top = activity.preview().getTop(), height = activity.preview().getHeight();
            activity.preview().cycleTrafficCountdown();
            TrafficLightCountdown traffic = activity.preview().trafficCountdown();
            find(root, activity.getString(R.string.navigation_demo)).performClick();
            assertNotNull(find(root, activity.getString(R.string.navigation_hide)));
            measure(root);
            assertEquals(top, activity.preview().getTop());
            assertEquals(height, activity.preview().getHeight());
            StudyView cluster = new StudyView(activity);
            try {
                cluster.copyStateFrom(activity.preview(), true);
                assertSame(activity.preview().navigationRoute(), cluster.navigationRoute());
                activity.preview().setPlaying(false);
                activity.preview().replay();
                assertSame(traffic, activity.preview().trafficCountdown());
                assertEquals(14700, activity.preview().navigationRoute().remainingMeters);
            } finally { cluster.dispose(); }
            find(root, activity.getString(R.string.dual_screens)).performClick();
            Intent intent = Shadows.shadowOf(activity).getNextStartedActivity();
            assertEquals(1, intent.getIntExtra("navigation_mode", -1));
            controller.saveInstanceState(saved);
            assertEquals(1, saved.getInt("navigation_mode", -1));
        }
        try (ActivityController<StudyActivity> controller = Robolectric.buildActivity(StudyActivity.class)
                .create(saved).start().resume().visible()) {
            StudyView view = controller.get().preview();
            assertEquals(NavigationRoute.Mode.DEMO, view.navigationRoute().mode);
            assertTrue(view.getContentDescription().toString().contains("非真实导航"));
            view.cycleNavigationCapsule();
            assertEquals(NavigationRoute.Mode.HIDDEN, view.navigationRoute().mode);
            view.cycleNavigationCapsule();
            assertEquals(NavigationRoute.Mode.NO_DATA, view.navigationRoute().mode);
        }
    }

    @Test public void portraitFitsWholeCapsuleBand() throws Exception {
        StudyScene scene = scene();
        Bitmap image = null;
        try {
            scene.setNavigationRoute(NavigationRoute.noData().next());
            image = draw(scene, 720, 1280);
            float scale = 720f / 1920;
            int x = Math.round(730 * scale), y = Math.round((1280 - 720 * scale) / 2 + 683 * scale);
            assertEquals(NavigationCapsulePainter.colorFor(10), image.getPixel(x, y));
            assertEquals(0xff000000, image.getPixel(360, 1100));
        } finally { if (image != null) image.recycle(); scene.dispose(); }
    }

    private static StudyScene scene() throws Exception {
        return new StudyScene(RuntimeEnvironment.getApplication().getAssets());
    }
    private static Bitmap draw(StudyScene scene, int width, int height) {
        Bitmap image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        scene.draw(new Canvas(image), width, height, 12000);
        return image;
    }
    private static void measure(View view) {
        view.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 1920, 720);
    }
    private static Button find(View view, String text) {
        if (view instanceof Button && text.contentEquals(((Button) view).getText())) return (Button) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                Button found = find(group.getChildAt(i), text);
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
