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
 * Real-car report: the cover/lyric button changed its label but the cluster kept showing the
 * cover whenever the player did not publish a lyric line for that moment (QQ Music in the
 * background while the stock map is navigating). The toggle must always change the centre stage:
 * real lyrics when text exists, and an explicit "暂无歌词" placeholder when it does not.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LyricsToggleResilienceTest {
    private static final int COVER_INK = 0xffff00ff;
    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void togglingToLyricsWithNoLyricPayloadStillLeavesTheCover() throws Exception {
        Bitmap coverArt = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888);
        coverArt.eraseColor(COVER_INK);
        StudyScene scene = new StudyScene(context.getAssets());
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setMedia(fixture(coverArt, ""), 3000);

            scene.setLyrics(false, 3000);
            Bitmap cover = settle(scene, 3000, 5000);
            int coverInk = countInk(cover, COVER_INK);
            assertTrue("Fixture artwork must be visible in cover mode", coverInk > 500);
            assertFalse(scene.isLyricsVisible());

            scene.setLyrics(true, 5000);
            Bitmap lyrics = settle(scene, 5000, 7200);
            int lyricsInk = countInk(lyrics, COVER_INK);
            int diff = diff(cover, lyrics);
            int placeholder = brightPixels(lyrics, 560, 180, 880, 340);
            System.out.println("[resilience] no-lyric coverInk=" + coverInk + " lyricsInk="
                    + lyricsInk + " diff=" + diff + " placeholder=" + placeholder);
            assertTrue("Requested lyrics must drive the lyric stage even with no payload",
                    scene.isLyricsVisible());
            assertTrue("Cover plate must be gone when switching to lyrics: ink=" + lyricsInk,
                    lyricsInk < coverInk / 2);
            assertTrue("The switch must visibly repaint the centre stage: diff=" + diff,
                    diff > 8000);
            assertTrue("An empty lyric payload must show the placeholder text: " + placeholder,
                    placeholder > 80);

            scene.setLyrics(false, 7200);
            Bitmap back = settle(scene, 7200, 9400);
            assertTrue("Cover must come back on toggle: ink=" + countInk(back, COVER_INK),
                    countInk(back, COVER_INK) > 500);
            assertFalse(scene.isLyricsVisible());
            cover.recycle();
            lyrics.recycle();
            back.recycle();
        } finally {
            coverArt.recycle();
            scene.dispose();
        }
    }

    @Test public void timestampOnlyLyricIsTreatedAsNoLyricInsteadOfRawTags() throws Exception {
        assertTrue(new TimedLyrics("[00:00.00]\n[00:04.00]\n").isEmpty());
        assertEquals("", StudyScene.plainLyricLine("[00:00.00]"));
        assertEquals("", StudyScene.plainLyricLine("[00:00.00]\n[00:04.00]"));
        assertEquals("你好", StudyScene.plainLyricLine("[00:12.34]你好"));
        assertEquals("就让我留在这一句", StudyScene.plainLyricLine("就让我留在这一句"));
    }

    @Test public void timedLyricsSkipsTimestampOnlyLinesSoWindowNeverLandsOnBlanks() {
        TimedLyrics timed = new TimedLyrics("[00:00.00]\n[00:05.00]第一句\n[00:09.00]\n[00:12.00]第二句\n");
        assertFalse(timed.isEmpty());
        String[] window = timed.window(0);
        assertEquals("第一句", window[2]);
        assertEquals("第二句", window[3]);
    }

    @Test public void singleLinePlayerLyricStillRendersInTheLyricStage() throws Exception {
        Bitmap coverArt = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888);
        coverArt.eraseColor(COVER_INK);
        StudyScene scene = new StudyScene(context.getAssets());
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setMedia(fixture(coverArt, "就让我留在这一句"), 3000);
            scene.setLyrics(false, 3000);
            Bitmap cover = settle(scene, 3000, 5000);
            scene.setLyrics(true, 5000);
            Bitmap lyrics = settle(scene, 5000, 7200);
            int diff = diff(cover, lyrics);
            int text = brightPixels(lyrics, 480, 180, 960, 340);
            System.out.println("[resilience] single-line diff=" + diff + " text=" + text);
            assertTrue(scene.isLyricsVisible());
            assertTrue("Single current-line payload must repaint the stage: diff=" + diff,
                    diff > 8000);
            assertTrue("Single current-line payload must be drawn as lyric text: " + text,
                    text > 80);
            cover.recycle();
            lyrics.recycle();
        } finally {
            coverArt.recycle();
            scene.dispose();
        }
    }

    private static MediaFrame fixture(Bitmap cover, String lrc) {
        MediaMetadata.Builder builder = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "local-test-resilience")
                .putString(MediaMetadata.METADATA_KEY_TITLE, "测试曲目")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "测试歌手");
        if (!lrc.isEmpty()) builder.putString("android.media.metadata.LYRIC", lrc);
        PlaybackState state = new PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, 0, 1f)
                .build();
        return new MediaFrame(builder.build(), state, cover, "dev.instrument.testplayer", "测试播放器");
    }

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

    private static int countInk(Bitmap frame, int ink) {
        int want = ink & 0xffffff;
        int count = 0;
        for (int y = 0; y < frame.getHeight(); y += 2) {
            for (int x = 0; x < frame.getWidth(); x += 2) {
                int rgb = frame.getPixel(x, y) & 0xffffff;
                int dr = Math.abs(((rgb >> 16) & 255) - ((want >> 16) & 255));
                int dg = Math.abs(((rgb >> 8) & 255) - ((want >> 8) & 255));
                int db = Math.abs((rgb & 255) - (want & 255));
                if (dr < 40 && dg < 40 && db < 40) count++;
            }
        }
        return count;
    }

    /** Bright, low-saturation pixels: white lyric/placeholder glyphs rather than artwork tint. */
    private static int brightPixels(Bitmap frame, int left, int top, int right, int bottom) {
        int count = 0;
        for (int y = Math.max(0, top); y < Math.min(frame.getHeight(), bottom); y++) {
            for (int x = Math.max(0, left); x < Math.min(frame.getWidth(), right); x++) {
                int rgb = frame.getPixel(x, y);
                int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
                if (r > 120 && g > 120 && b > 120
                        && Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) < 60) count++;
            }
        }
        return count;
    }

    private static int diff(Bitmap left, Bitmap right) {
        int count = 0;
        for (int y = 0; y < left.getHeight(); y += 2) {
            for (int x = 0; x < left.getWidth(); x += 2) {
                int a = left.getPixel(x, y);
                int b = right.getPixel(x, y);
                int dr = Math.abs(((a >> 16) & 255) - ((b >> 16) & 255));
                int dg = Math.abs(((a >> 8) & 255) - ((b >> 8) & 255));
                int db = Math.abs((a & 255) - (b & 255));
                if (dr + dg + db > 24) count++;
            }
        }
        return count;
    }
}
