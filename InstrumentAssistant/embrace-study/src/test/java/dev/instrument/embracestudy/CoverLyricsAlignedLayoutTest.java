package dev.instrument.embracestudy;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.MediaMetadata;
import android.media.session.PlaybackState;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Guards the "same occupied space" contract for the cover / lyrics toggle. The theme draws a fixed
 * header (thumbnail + title + artist) and one shared centre stage; only the stage content swaps.
 * These tests render the real scene and measure pixel bounding boxes, so the claim rests on
 * geometry, not on a boolean flag. Test canvas is 1440x540 = 0.75x the 1920x720 design canvas.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CoverLyricsAlignedLayoutTest {
    private static final int COVER_INK = 0xffff00ff; // signature magenta, unused by the theme
    private static final String LRC = "[00:00.00]第一行歌词在这里\n"
            + "[00:04.00]第二行歌词也在唱歌\n"
            + "[00:08.00]第三行歌词继续唱\n"
            + "[00:12.00]最后一行歌词收尾\n";

    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void headerThumbnailKeepsSameBoxAcrossModes() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        Bitmap coverArt = null;
        try {
            coverArt = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888);
            coverArt.eraseColor(COVER_INK);
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            // Isolate the cover/lyrics layout: hide the left-column traffic-light badge so its text
            // cannot leak into the header or lyric ink scan bands.
            scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
            scene.setMedia(fixture(coverArt), 3000);

            scene.setLyrics(false, 3000);
            Bitmap cover = settle(scene, 3000, 5000);
            scene.setLyrics(true, 5000);
            Bitmap lyrics = settle(scene, 5000, 7200);

            // Header band: design y 66..154 (lifted 68px in 0.6.79) -> canvas y ~50..116. Only
            // the thumbnail carries the signature colour there; titles are white. Its bbox
            // proves the header did not move between modes.
            // Stop above the lifted stage top (canvas 129) so the cover plate cannot leak in.
            int[] coverThumb = inkBounds(cover, 40, 124);
            int[] lyricsThumb = inkBounds(lyrics, 40, 124);
            System.out.println("[align] cover header=" + fmt(coverThumb)
                    + " lyrics header=" + fmt(lyricsThumb));
            assertTrue("Cover mode must draw the header thumbnail", coverThumb[4] > 150);
            assertTrue("Lyrics mode must draw the header thumbnail", lyricsThumb[4] > 150);
            for (int i = 0; i < 4; i++) {
                assertEquals("Header box must not move (edge " + i + ")",
                        coverThumb[i], lyricsThumb[i], 3);
            }
            int coverWidth = coverThumb[2] - coverThumb[0];
            int lyricsWidth = lyricsThumb[2] - lyricsThumb[0];
            assertTrue("Header thumbnail width plausible: " + coverWidth,
                    coverWidth > 45 && coverWidth < 80);
            assertEquals("Same thumbnail width in both modes", coverWidth, lyricsWidth, 3);

            cover.recycle();
            lyrics.recycle();
        } finally {
            if (coverArt != null) coverArt.recycle();
            scene.dispose();
        }
    }

    @Test public void coverArtAndLyricsOccupyTheSameCentreStage() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        Bitmap coverArt = null;
        try {
            coverArt = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888);
            coverArt.eraseColor(COVER_INK);
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            // Isolate the cover/lyrics layout: hide the left-column traffic-light badge so its text
            // cannot leak into the header or lyric ink scan bands.
            scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
            scene.setMedia(fixture(coverArt), 3000);

            scene.setLyrics(false, 3000);
            Bitmap cover = settle(scene, 3000, 5000);
            scene.setLyrics(true, 5000);
            Bitmap lyrics = settle(scene, 5000, 7200);

            // Shared stage in canvas space: x 593..847, y 129..384 (design 790..1130 / 172..512).
            // 0.6.88 enlarged the plate 320 -> 340 design px downward only; the top edge stays at
            // the 0.6.79 boundary so the factory P/R/N/D gear row remains clear.
            int[] coverStage = inkBounds(cover, 120, 400);
            int[] lyricText = whiteTextBounds(lyrics, 120, 400);
            int[] lyricStageInk = inkBounds(lyrics, 120, 400);
            System.out.println("[align] cover stage=" + fmt(coverStage)
                    + " lyric text=" + fmt(lyricText)
                    + " lyric-stage-signature=" + fmt(lyricStageInk)
                    + " lyricBrightest=" + brightest(lyrics, 120, 380));
            save(cover, "aligned-cover.png");
            save(lyrics, "aligned-lyrics.png");

            assertTrue("Cover art must fill the centre stage", coverStage[4] > 3000);
            assertTrue("Lyrics must be drawn in the centre stage: " + fmt(lyricText),
                    lyricText[4] > 150);

            int coverCx = (coverStage[0] + coverStage[2]) / 2;
            int lyricCx = (lyricText[0] + lyricText[2]) / 2;
            assertEquals("Cover stage must be horizontally centred", 720, coverCx, 12);
            assertEquals("Both modes share the same horizontal centre", coverCx, lyricCx, 24);
            assertTrue("Cover art top must stay at the lifted stage boundary: " + fmt(coverStage),
                    coverStage[1] >= 124 && coverStage[1] <= 146);
            assertTrue("Enlarged cover must extend below the old stage bottom: " + fmt(coverStage),
                    coverStage[3] > 375 && coverStage[3] <= 390);
            assertTrue("Lyric block inside enlarged stage band: " + fmt(lyricText),
                    lyricText[1] >= 124 && lyricText[3] <= 390);

            cover.recycle();
            lyrics.recycle();
        } finally {
            if (coverArt != null) coverArt.recycle();
            scene.dispose();
        }
    }

    /**
     * Driver request 2026-12-16: cover/lyrics may grow a little, but the enlarged content must not
     * cover the factory P/R/N/D gear row at the top of the cluster. Geometry contract plus a real
     * render: header top (design 66) stays below the gear row (55), the stage top stays at 172 and
     * only its bottom edge moves (492 -> 512).
     */
    @Test public void enlargedStageKeepsFactoryGearRowClear() throws Exception {
        assertEquals("Factory gear row safety line", 55f,
                dev.instrument.recovered.EmbraceCenter.gearRowSafeY(), 0.01f);
        assertTrue("Header must begin below the gear row",
                dev.instrument.recovered.EmbraceCenter.headerTop()
                        > dev.instrument.recovered.EmbraceCenter.gearRowSafeY());
        assertEquals("Stage top must not move up", 172f,
                dev.instrument.recovered.EmbraceCenter.stageTop(), 0.01f);
        assertEquals("Only the bottom edge grows", 512f,
                dev.instrument.recovered.EmbraceCenter.stageBottom(), 0.01f);

        StudyScene scene = new StudyScene(context.getAssets());
        Bitmap coverArt = null;
        try {
            coverArt = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888);
            coverArt.eraseColor(COVER_INK);
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
            scene.setMedia(fixture(coverArt), 3000);
            scene.setLyrics(false, 3000);
            Bitmap frame = settle(scene, 3000, 5000);

            int[] thumb = inkBounds(frame, 0, 124);
            int[] stage = inkBounds(frame, 120, 400);
            System.out.println("[gear-clear] header=" + fmt(thumb) + " stage=" + fmt(stage));
            // Design 55 -> canvas 41; leave 5px of measurement tolerance.
            assertTrue("Header thumbnail must not rise into the gear row: " + fmt(thumb),
                    thumb[4] > 150 && thumb[1] >= 46);
            assertTrue("Stage top must stay below the header: " + fmt(stage),
                    stage[4] > 3000 && stage[1] >= 124);
            assertTrue("Cover must be enlarged (340 design px = 255 canvas px): " + fmt(stage),
                    stage[3] - stage[1] >= 245);
            save(frame, "cover-enlarged-gear-clear.png");
            frame.recycle();
        } finally {
            if (coverArt != null) coverArt.recycle();
            scene.dispose();
        }
    }

    /** Last settled frame of an animated transition, same technique as the swap test. */
    private static Bitmap settle(StudyScene scene, long from, long to) {
        Bitmap last = null;
        for (long at = from; at <= to; at += 200) {
            Bitmap frame = Bitmap.createBitmap(1440, 540, Bitmap.Config.ARGB_8888);
            frame.eraseColor(0);
            scene.draw(new Canvas(frame), 1440, 540, at);
            if (last != null) last.recycle();
            last = frame;
        }
        return last;
    }

    private static MediaFrame fixture(Bitmap cover) {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "local-test-align")
                .putString(MediaMetadata.METADATA_KEY_TITLE, "夜行")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "测试歌手")
                .putString("android.media.metadata.LYRIC", LRC)
                .build();
        PlaybackState state = new PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, 0, 1f)
                .build();
        return new MediaFrame(metadata, state, cover, "dev.instrument.testplayer", "测试播放器");
    }

    /** Bounding box of signature-coloured pixels inside a horizontal band. */
    private static int[] inkBounds(Bitmap frame, int y0, int y1) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE;
        int maxX = -1, maxY = -1, count = 0;
        int want = COVER_INK & 0xffffff;
        for (int y = y0; y < y1; y++) {
            for (int x = 0; x < frame.getWidth(); x++) {
                int rgb = frame.getPixel(x, y) & 0xffffff;
                if (Math.abs(((rgb >> 16) & 255) - ((want >> 16) & 255)) < 20
                        && Math.abs(((rgb >> 8) & 255) - ((want >> 8) & 255)) < 20
                        && Math.abs((rgb & 255) - (want & 255)) < 20) {
                    count++;
                    minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                }
            }
        }
        return new int[] {minX, minY, maxX, maxY, count};
    }

    /**
     * Bounding box of lyric text inside the stage band. Lyrics are semi-transparent white drawn
     * over a magenta-derived purple backdrop: the green channel lifts well above the backdrop's
     * near-zero green, which cleanly separates glyph pixels from the coloured background.
     */
    private static int[] whiteTextBounds(Bitmap frame, int y0, int y1) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE;
        int maxX = -1, maxY = -1, count = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = 520; x < 920; x++) {
                int rgb = frame.getPixel(x, y);
                int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
                if (r > 120 && b > 120 && g > 70 && g > r - 70 && g > b - 70) {
                    count++;
                    minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                }
            }
        }
        return new int[] {minX, minY, maxX, maxY, count};
    }

    /** Diagnostic: brightest neutral pixel inside the stage band. */
    private static int brightest(Bitmap frame, int y0, int y1) {
        int max = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = 520; x < 920; x++) {
                int rgb = frame.getPixel(x, y);
                int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
                if (Math.abs(r - g) < 30 && Math.abs(g - b) < 30) max = Math.max(max, Math.min(r, Math.min(g, b)));
            }
        }
        return max;
    }

    private static void save(Bitmap bitmap, String name) throws Exception {
        java.io.File folder = new java.io.File(System.getProperty("study.screenshots"));
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IllegalStateException("No screenshot folder");
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(new java.io.File(folder, name))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private static String fmt(int[] b) {
        return "[" + b[0] + "," + b[1] + ".." + b[2] + "," + b[3] + "] n=" + b[4];
    }
}
