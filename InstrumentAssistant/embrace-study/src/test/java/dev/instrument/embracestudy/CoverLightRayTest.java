package dev.instrument.embracestudy;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.MediaMetadata;
import android.media.session.PlaybackState;
import dev.instrument.recovered.EmbraceCenter;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Cold-white light ray above the cover. Test canvas is 1440x540 = 0.75x the 1920x720 design
 * space, so the core line (design y164, x755..1165) maps to canvas y123, x566..874.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CoverLightRayTest {
    private static final float SCALE = .75f;
    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void raySitsAboveTheCoverAndFadesToBothEnds() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        Bitmap cover = solid(0xff182638);
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
            scene.setMedia(frame("song-1", "第一首", cover), 3000);
            scene.setLyrics(false, 3000);
            Bitmap frame = settle(scene, 3000, 3200);
            save(frame, "music-cover-light-ray.png");

            int centre = brightness(frame, 960f, CoverLightRay.LINE_Y, 24f, 4f);
            int left = brightness(frame, 960f - CoverLightRay.HALF_WIDTH + 14f,
                    CoverLightRay.LINE_Y, 12f, 4f);
            int right = brightness(frame, 960f + CoverLightRay.HALF_WIDTH - 14f,
                    CoverLightRay.LINE_Y, 12f, 4f);
            System.out.println("[light-ray] centre=" + centre + " left=" + left
                    + " right=" + right);
            assertTrue("bright core must be visible above the cover, was " + centre,
                    centre > 30000);
            assertTrue("centre must be brighter than the left end", centre > left * 2);
            assertTrue("centre must be brighter than the right end", centre > right * 2);
        } finally {
            cover.recycle();
            scene.dispose();
        }
    }

    @Test public void rayLightsUpOnArtworkChange() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        Bitmap first = solid(0xfff05a5a), second = solid(0xff4aa8ff);
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
            scene.setMedia(frame("song-1", "第一首", first), 2000);
            scene.setLyrics(false, 2000);
            settle(scene, 2000, 3000);
            Bitmap settled = settle(scene, 3000, 3000);
            int settledBright = brightness(settled, 960f, CoverLightRay.LINE_Y, 24f, 4f);

            // A real artwork change re-triggers the one-shot light-up pulse.
            scene.setMedia(frame("song-2", "第二首", second), 3200);
            Bitmap fresh = settle(scene, 3200, 3200);
            int freshBright = brightness(fresh, 960f, CoverLightRay.LINE_Y, 24f, 4f);
            System.out.println("[light-ray] settled=" + settledBright
                    + " fresh=" + freshBright);
            assertTrue("ray must flash brighter right after an artwork change",
                    freshBright > settledBright);
        } finally {
            first.recycle(); second.recycle();
            scene.dispose();
        }
    }

    @Test public void lyricsModeHidesTheRay() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        Bitmap cover = solid(0xfff05a5a);
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
            scene.setMedia(frame("song-1", "第一首", cover), 3000);
            scene.setLyrics(false, 3000);
            Bitmap shown = settle(scene, 3000, 3200);
            int shownCentre = brightness(shown, 960f, CoverLightRay.LINE_Y, 24f, 4f);
            scene.setLyrics(true, 3300);
            Bitmap frame = settle(scene, 3300, 3900);
            int centre = brightness(frame, 960f, CoverLightRay.LINE_Y, 24f, 4f);
            System.out.println("[light-ray] shown=" + shownCentre + " lyrics=" + centre);
            assertTrue("lyrics mode must hide the light ray", centre < shownCentre * .72f);
        } finally {
            cover.recycle();
            scene.dispose();
        }
    }

    @Test public void rayNeverReachesTheGearRow() {
        // The halo is the topmost part of the ray: core y minus the squashed radial extent.
        float haloTop = CoverLightRay.LINE_Y - CoverLightRay.HALF_WIDTH * .11f;
        System.out.println("[light-ray] haloTop=" + haloTop
                + " gearRowSafe=" + EmbraceCenter.gearRowSafeY());
        assertTrue("ray halo must stay far below the factory gear row",
                haloTop > EmbraceCenter.gearRowSafeY() + 60f);
        assertTrue("ray core must sit above the cover plate top",
                CoverLightRay.LINE_Y < EmbraceCenter.stageTop());
    }

    private static MediaFrame frame(String id, String title, Bitmap cover) {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, id)
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "测试歌手")
                .build();
        PlaybackState state = new PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, 0, 1f).build();
        return new MediaFrame(metadata, state, cover, "dev.instrument.testplayer", "测试播放器",
                null, null, null, null);
    }

    /** Sum of max(r,g,b) over a design-space box; bright cold pixels add the most. */
    private static int brightness(Bitmap frame, float designCx, float designCy,
            float halfW, float halfH) {
        int cx = Math.round(designCx * SCALE), cy = Math.round(designCy * SCALE);
        int hw = Math.round(halfW * SCALE), hh = Math.round(halfH * SCALE);
        int sum = 0;
        for (int x = cx - hw; x <= cx + hw; x++) {
            for (int y = cy - hh; y <= cy + hh; y++) {
                if (x < 0 || y < 0 || x >= frame.getWidth() || y >= frame.getHeight()) continue;
                int rgb = frame.getPixel(x, y) & 0xffffff;
                int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
                sum += Math.max(r, Math.max(g, b));
            }
        }
        return sum;
    }

    private static Bitmap solid(int color) {
        Bitmap bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(color);
        return bitmap;
    }

    private static Bitmap settle(StudyScene scene, long from, long to) {
        Bitmap last = null;
        for (long at = from; at <= to; at += 100) {
            Bitmap frame = Bitmap.createBitmap(1440, 540, Bitmap.Config.ARGB_8888);
            frame.eraseColor(0);
            scene.draw(new Canvas(frame), 1440, 540, at);
            if (last != null) last.recycle();
            last = frame;
        }
        return last;
    }

    private static void save(Bitmap bitmap, String name) throws Exception {
        java.io.File dir = new java.io.File("build/study-screenshots");
        dir.mkdirs();
        java.io.FileOutputStream out = new java.io.FileOutputStream(new java.io.File(dir, name));
        try { bitmap.compress(Bitmap.CompressFormat.PNG, 100, out); }
        finally { out.close(); }
    }
}
