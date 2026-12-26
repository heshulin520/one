package dev.instrument.embracestudy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.MediaMetadata;
import android.media.session.PlaybackState;
import dev.instrument.recovered.EmbraceGeometry;
import java.io.File;
import java.io.FileOutputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Renders the exact StudyView configuration used by the physical parked projection
 * (OneTapProjectionActivity -> ParkedProjectionOutput.start: opaque backdrop, 1920x720
 * anchor at y=40, content inset 1f, calibrated GAUGE_OUTSIDE placement with the bold
 * v0.6.153 M ticks). This is a canvas rendering of the projection style, not a Display 2 capture.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ProjectionStyleRenderTest {
    @Test public void projectionStyleLocksOutsideGaugePlacementWithBoldMTicksAndCoverLyrics()
            throws Exception {
        assertEquals("Projection output default must lock the calibrated OUTSIDE gauge placement",
                StudyScene.GAUGE_OUTSIDE,
                new ParkedProjectionOutput(RuntimeEnvironment.getApplication(), () -> {})
                        .parkedGaugeMode());
        StudyView view = new StudyView(RuntimeEnvironment.getApplication());
        try {
            view.setParkedPreview();
            view.setOpaqueFill(true);
            view.setParkedFit(false);
            view.setParkedContentInset(1f);
            view.setParkedGaugeMode(StudyScene.GAUGE_OUTSIDE);
            view.setContentBox(0, 40, 1920, 720);
            view.setNavigationCardPlacement(NavigationCardPlacement.DEFAULT);
            view.setLyrics(false);
            assertTrue("Physical projection must draw the calibrated outside dial",
                    view.scene().parkedGaugeArcVisible());
            assertFalse("Outside placement must not re-add duplicate speed/rpm numbers",
                    view.scene().parkedNumbersVisible());
            assertEquals("Artwork band must stay clear of the factory readout columns", 440f,
                    view.scene().artworkBandLeft(), 0f);
            assertEquals(1480f, view.scene().artworkBandRight(), 0f);

            Bitmap cover = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
            cover.eraseColor(0xff4a6a88);
            view.setMedia(new MediaFrame(new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "projection-style")
                    .putString(MediaMetadata.METADATA_KEY_TITLE, "投屏样式核对")
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, "API28 fixture")
                    .putString("android.media.metadata.LYRIC", MClusterAndCoverLyricTest.LRC)
                    .build(), new PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 1f).build(),
                    cover, "dev.instrument.testplayer", "测试播放器"));
            view.layout(0, 0, 1920, 720);
            Bitmap classic = render(view, 0, 4000);
            assertEquals("Projection window must stay opaque at its edges", 0xff000000,
                    classic.getPixel(4, 4));
            assertEquals("Fixed 1920x720 design anchor must stay fully opaque", 0xff000000,
                    classic.getPixel(40, 40) & 0xff000000);
            int coverInk = 0;
            for (int y = 160; y < 620; y += 8) {
                for (int x = 760; x < 1160; x += 8) {
                    int c = classic.getPixel(x, y);
                    if (((c >> 16) & 255) > 40 || ((c >> 8) & 255) > 40 || (c & 255) > 40) coverInk++;
                }
            }
            assertTrue("Cover art must be visible in the projection style, got " + coverInk,
                    coverInk > 200);
            int ink = tickInk(classic, EmbraceGeometry.OUTSIDE);
            assertTrue("GAUGE_OUTSIDE projection must paint the v0.6.153 bold M ticks, got " + ink,
                    ink >= 380);
            int shiftedInk = tickInk(classic, EmbraceGeometry.INSET);
            assertTrue("Gauge placement must not shift to the INSET classic geometry, got "
                    + shiftedInk, shiftedInk < ink);
            save(classic, "projection-style-outside-1920x720.png");

            // Optional comparison only: what GAUGE_CLASSIC would move the dials to.
            view.setParkedGaugeMode(StudyScene.GAUGE_CLASSIC);
            Bitmap moved = render(view, 0, 4000);
            save(moved, "projection-style-classic-1920x720.png");
            moved.recycle();
            classic.recycle();
            cover.recycle();
        } finally { view.dispose(); }
    }

    /** Mirrors StudyView.onDraw for opaqueFill + contentBox(0,40,1920,720) with a stepped clock. */
    private static Bitmap render(StudyView view, long from, long until) {
        Bitmap frame = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        for (long time = from; time <= until; time += 40) {
            frame.eraseColor(0);
            Canvas canvas = new Canvas(frame);
            canvas.drawColor(ParkedProjectionOutput.BACKDROP);
            canvas.save();
            canvas.translate(0, 40);
            view.scene().draw(canvas, 1920, 720, time);
            canvas.restore();
        }
        return frame;
    }

    private static int tickInk(Bitmap frame, EmbraceGeometry geometry) {
        int ink = 0;
        for (int tick = 6; tick <= 120; tick++) {
            float fraction = tick / 130f;
            for (int offset = -30; offset <= -6; offset += 3) {
                int x = Math.round(geometry.x(fraction, offset, false));
                int y = Math.round(geometry.y(fraction, offset, false)) + 40;
                if (x < 0 || x >= 1920 || y < 0 || y >= 720) continue;
                int c = frame.getPixel(x, y);
                if (((c >> 16) & 255) > 52 && ((c >> 8) & 255) > 52 && (c & 255) > 52) ink++;
            }
        }
        return ink;
    }

    private static void save(Bitmap image, String name) throws Exception {
        try (FileOutputStream out = new FileOutputStream(new File(
                System.getProperty("study.screenshots"), name))) {
            assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, out));
        }
    }
}
