package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.hardware.display.DisplayManager;
import android.media.MediaMetadata;
import android.os.Looper;
import android.view.Display;
import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDisplayManager;
import org.robolectric.shadows.ShadowSettings;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ParkedThemeTest {
    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void realThemeIsWiredToStandardPresentationAndDoesNotCopyDemoData() {
        int id = candidate();
        ParkedProjectionOutput output = new ParkedProjectionOutput(context, () -> {});
        try {
            assertTrue(output.message(), output.start(id, true, true, true, false, false));
            assertNotNull(output.themeView());
            assertEquals(1440, output.attributes().width);
            assertEquals(540, output.attributes().height);
            assertEquals(2037, output.attributes().type);
            assertEquals(0, output.attributes().flags & android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            assertTrue(output.themeView().isParkedPreview());
            assertEquals("parked-no-song", output.themeView().mediaFrame().id);
            assertTrue(output.themeView().getContentDescription().toString().contains("未连接"));
            assertFalse(output.themeView().getContentDescription().toString().contains("3400"));
            assertEquals(TrafficLightCountdown.Mode.WAITING, output.themeView().trafficCountdown().mode);
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void deniedOverlayNeverFallsBackToAnotherWindowOrAutostarts() {
        ShadowSettings.setCanDrawOverlays(false);
        int id = candidate();
        ParkedProjectionOutput output = new ParkedProjectionOutput(context, () -> {});
        try {
            assertFalse(output.start(id, true, true, true, true, true));
            assertNull(output.presentation());
            assertNull(output.themeView());
            assertFalse(output.isShowing());
            assertTrue(output.message().contains("授权"));
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void themeRequiresParkingAndRejectsDefaultAndMissingDisplays() {
        ParkedProjectionOutput output = new ParkedProjectionOutput(context, () -> {});
        try {
            assertFalse(output.start(0, false, true, true, false, false));
            assertFalse(output.start(0, true, true, true, false, false));
            assertFalse(output.start(9999, true, true, true, false, false));
            assertNull(output.themeView());
        } finally { output.close(); }
    }

    @Test public void themeMovesPreservePixelSizeAndRemainUntilManualStop() {
        int id = candidate();
        ParkedProjectionOutput output = new ParkedProjectionOutput(context, () -> {});
        try {
            assertTrue(output.start(id, true, true, true, false, false));
            output.preset(0);
            output.move(-40, 40);
            output.preset(1);
            assertEquals(1440, output.placement().width);
            assertEquals(540, output.placement().height);
            assertEquals(90, output.placement().y);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(15));
            assertTrue(output.isShowing());
            assertNotNull(output.themeView());
            assertEquals(90, output.placement().y);
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void stopAndDisplayRemovalDisposeThemeAndDoNotRestoreIt() {
        int id = candidate();
        ParkedProjectionOutput output = new ParkedProjectionOutput(context, () -> {});
        try {
            assertTrue(output.start(id, true, true, false, true, false));
            assertEquals(960, output.placement().width);
            ShadowDisplayManager.removeDisplay(id);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertFalse(output.isShowing());
            assertNull(output.themeView());
            output.stop();
        } finally { output.close(); }
    }

    @Test public void parkedCanvasKeepsPerimeterTransparentAndSongChangesDoNotMoveScales() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        Bitmap artwork = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
        artwork.eraseColor(0xfff25a26);
        Bitmap frame = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            scene.setParkedPreview(true);
            scene.setMedia(new MediaFrame(new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, "Fixture / not a live car song")
                    .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork).build(), null), 0);
            scene.draw(new Canvas(frame), 1920, 720, 4000);
            assertNotEquals("never an opaque black fill across the frame", 0xff000000, frame.getPixel(0, 0));
            assertTrue("atmosphere stays translucent so the stock cluster reads through",
                    (frame.getPixel(0, 0) >>> 24) < 255);
            // 0.6.35: the atmosphere stops at the centre band, so the stock scale ring, its tick
            // labels and the speed/rpm digits stay pixel-identical to the factory cluster.
            assertEquals("side must stay clear of the artwork", 0, frame.getPixel(100, 360));
            assertEquals("readout column must stay clear", 0, frame.getPixel(1600, 360));
            assertTrue((frame.getPixel(960, 360) >>> 24) > 0);
            assertEquals(0, scene.durationMillis());
            File path = new File(System.getProperty("study.screenshots"), "parked-theme.png");
            try (FileOutputStream out = new FileOutputStream(path)) {
                assertTrue(frame.compress(Bitmap.CompressFormat.PNG, 100, out));
            }
        } finally { scene.dispose(); frame.recycle(); artwork.recycle(); }
    }

    @Test public void emptyPlayerAndLyricsModeNeverRevertToOfflineSong() throws Exception {
        StudyView view = new StudyView(context);
        try {
            view.setParkedPreview();
            view.setLyrics(true);
            view.setParkedMedia(null);
            assertEquals("parked-no-song", view.mediaFrame().id);
            assertTrue(view.isLyrics());
            assertNull(view.mediaFrame().cover);
            assertEquals("", view.mediaFrame().lrc);
            assertEquals(0, view.mediaFrame().duration);
            assertEquals("等待网易云歌曲", view.mediaFrame().title);
        } finally { view.dispose(); }
    }

    @Test public void chineseThemeSelectionStartsDirectlyAndBackgroundKeepsIt() {
        int id = candidate();
        try (org.robolectric.android.controller.ActivityController<ParkedProjectionActivity> controller =
                org.robolectric.Robolectric.buildActivity(ParkedProjectionActivity.class).setup()) {
            ParkedProjectionActivity page = controller.get();
            android.view.ViewGroup content = page.findViewById(android.R.id.content);
            android.widget.Spinner selector = firstSpinner(content);
            assertNotNull(selector);
            selector.setSelection(2);
            android.widget.Button target = findButton(content, page.getString(R.string.projection_target, id, 1920, 1080));
            assertNotNull(target);
            assertNull("no parked confirmation dialog", page.confirmation());
            target.performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertNotNull(page.output().themeView());
            assertEquals(1440, page.output().placement().width);
            // Backgrounding the control page keeps the dashboard projection alive.
            controller.pause();
            assertTrue(page.output().isShowing());
            controller.resume();
            assertTrue(page.output().isShowing());
            page.output().stop();
            assertFalse(page.output().isShowing());
        } finally { ProjectionSession.resetForTest(); ShadowDisplayManager.removeDisplay(id); }
    }

    private android.widget.Spinner firstSpinner(android.view.View view) {
        if (view instanceof android.widget.Spinner) return (android.widget.Spinner) view;
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                android.widget.Spinner found = firstSpinner(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private android.widget.Button findButton(android.view.View view, String text) {
        if (view instanceof android.widget.Button && text.contentEquals(((android.widget.Button) view).getText()))
            return (android.widget.Button) view;
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                android.widget.Button found = findButton(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }

    private int candidate() {
        int id = ShadowDisplayManager.addDisplay("w1920dp-h1080dp-mdpi", 2);
        Display display = context.getSystemService(DisplayManager.class).getDisplay(id);
        Shadows.shadowOf(display).setFlags(Display.FLAG_PRESENTATION);
        return id;
    }
}
