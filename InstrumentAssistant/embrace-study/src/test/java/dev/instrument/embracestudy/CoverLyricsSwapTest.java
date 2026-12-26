package dev.instrument.embracestudy;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.MediaMetadata;
import android.media.session.PlaybackState;
import java.io.File;
import java.io.FileOutputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Local proof for the front-page "cover / lyrics" quick toggle. The point of the toggle is that it
 * swaps only what the centre of the cluster shows: the same window keeps running, the frame stays
 * fully opaque, and switching back restores the previous picture. These tests render the real scene
 * off-device and inspect pixels, so the claim does not rest on a boolean flag or on a screenshot
 * someone has to eyeball.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CoverLyricsSwapTest {
    /** Signature colour of the fixture artwork; nothing in the cluster theme uses it. */
    private static final int COVER_INK = 0xffff00ff;
    private static final String LRC = "[00:00.00]夜色渐深车里静\n"
            + "[00:04.00]第二句歌词正在唱\n"
            + "[00:08.00]第三句歌词慢慢来\n"
            + "[00:12.00]最后一句收个尾\n";

    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void togglingCoverAndLyricsRepaintsTheCentreOnly() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        Bitmap coverArt = null;
        try {
            coverArt = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888);
            coverArt.eraseColor(COVER_INK);
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setMedia(fixture(coverArt), 3000);

            // 1) Cover state, settled.
            scene.setLyrics(false, 3000);
            Bitmap coverFrame = settle(scene, 3000, 5000);
            int coverInk = countInk(coverFrame, COVER_INK);
            int coverHoles = transparent(coverFrame);
            System.out.println("[swap] cover ink=" + coverInk + " holes=" + coverHoles);
            assertEquals("Cover frame must stay opaque", 0, coverHoles);
            assertTrue("Fixture artwork must be visible in cover mode: ink=" + coverInk, coverInk > 500);

            // 2) Lyrics state, settled. Same scene, no restart, no re-projection.
            scene.setLyrics(true, 5000);
            Bitmap lyricsFrame = settle(scene, 5000, 7200);
            int lyricsInk = countInk(lyricsFrame, COVER_INK);
            int lyricsHoles = transparent(lyricsFrame);
            int diff = diff(coverFrame, lyricsFrame);
            System.out.println("[swap] lyrics ink=" + lyricsInk + " holes=" + lyricsHoles
                    + " diff=" + diff);
            assertEquals("Lyrics frame must stay opaque", 0, lyricsHoles);
            assertTrue("Cover must be gone in lyrics mode: ink=" + lyricsInk, lyricsInk < coverInk / 10);
            assertTrue("The centre must actually change when switching: diff=" + diff, diff > 12000);

            // 3) Back to cover: the picture has to come back, not a leftover transition state.
            scene.setLyrics(false, 7200);
            Bitmap backFrame = settle(scene, 7200, 9400);
            int backInk = countInk(backFrame, COVER_INK);
            int backDiff = diff(coverFrame, backFrame);
            System.out.println("[swap] back ink=" + backInk + " diffVsFirstCover=" + backDiff
                    + " holes=" + transparent(backFrame));
            assertTrue("Cover must return after toggling back: ink=" + backInk, backInk > 500);
            assertTrue("Toggling back must restore the first cover frame: diff=" + backDiff,
                    backDiff < diff(coverFrame, lyricsFrame) / 4);
            assertEquals("Lyrics must not linger anywhere", 0, transparent(backFrame));

            save(coverFrame, "cluster-cover.png");
            save(lyricsFrame, "cluster-lyrics.png");
            coverFrame.recycle();
            lyricsFrame.recycle();
            backFrame.recycle();
        } finally {
            if (coverArt != null) coverArt.recycle();
            scene.dispose();
        }
    }

    /**
     * The scene animates the swap, so a single frame is not evidence: advance the clock through the
     * transition and return the last frame, which is the steady state.
     */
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
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "local-test-swap")
                .putString(MediaMetadata.METADATA_KEY_TITLE, "测试曲目")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "测试歌手")
                .putString("android.media.metadata.LYRIC", LRC)
                .build();
        PlaybackState state = new PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, 0, 1f)
                .build();
        return new MediaFrame(metadata, state, cover, "dev.instrument.testplayer", "测试播放器");
    }

    /** Pixels carrying the fixture artwork colour, sampled every other pixel. */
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

    /** Pixels the compositor would let the stock map through. */
    private static int transparent(Bitmap frame) {
        int count = 0;
        for (int y = 0; y < frame.getHeight(); y += 2) {
            for (int x = 0; x < frame.getWidth(); x += 2) {
                if ((frame.getPixel(x, y) >>> 24) < 250) count++;
            }
        }
        return count;
    }

    /** Pixels whose colour moved by more than the noise floor. */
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

    private static void save(Bitmap bitmap, String name) throws Exception {
        File folder = new File(System.getProperty("study.screenshots"));
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IllegalStateException("No screenshot folder");
        try (FileOutputStream output = new FileOutputStream(new File(folder, name))) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output));
        }
    }
}
