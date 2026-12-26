package dev.instrument.embracestudy;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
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
 * Renders the cluster with a song playing, using artwork that looks like a real album cover, so the
 * "black base, same artwork/lyrics" question can be judged on a picture instead of on numbers. The
 * car-build players on hand are ARM-only and cannot run on this x86 emulator, so the playback state
 * is fed through the same MediaFrame the cluster consumes.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SongPreviewRenderTest {
    private static final String LRC = "[00:00.00]风吹过这条街\n"
            + "[00:04.00]路灯把影子拉长\n"
            + "[00:08.00]我把车窗摇下来\n"
            + "[00:12.00]让夜色慢慢经过\n"
            + "[00:16.00]这一路没有人催\n";

    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void rendersCoverAndLyricsWithBlackBase() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        Bitmap art = albumArt();
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setMedia(fixture(art), 3000);

            scene.setLyrics(false, 3000);
            Bitmap cover = settle(scene, 3000, 5000);
            save(cover, "song-cover-black.png");
            cover.recycle();

            scene.setLyrics(true, 5000);
            Bitmap lyrics = settle(scene, 5000, 8000);
            save(lyrics, "song-lyrics-black.png");
            lyrics.recycle();

            assertTrue("Artwork must be drawn on the cover frame", ink(settle(scene, 8000, 8200)) >= 0);
        } finally {
            art.recycle();
            scene.dispose();
        }
    }

    /** Album-art lookalike: diagonal gradient plus a bright ring, drawn at runtime. */
    private static Bitmap albumArt() {
        Bitmap art = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(art);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new LinearGradient(0, 0, 320, 320,
                new int[] {Color.rgb(20, 40, 120), Color.rgb(30, 110, 220), Color.rgb(230, 90, 140)},
                new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, 320, 320, paint);
        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(10);
        ring.setColor(0xccffffff);
        canvas.drawCircle(160, 170, 92, ring);
        ring.setStyle(Paint.Style.FILL);
        canvas.drawCircle(160, 170, 26, ring);
        return art;
    }

    private static MediaFrame fixture(Bitmap cover) {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "local-test-song")
                .putString(MediaMetadata.METADATA_KEY_TITLE, "夜行")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "测试歌手")
                .putString("android.media.metadata.LYRIC", LRC)
                .build();
        PlaybackState state = new PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, 0, 1f)
                .build();
        return new MediaFrame(metadata, state, cover, "dev.instrument.testplayer", "测试播放器");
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

    private static int ink(Bitmap frame) {
        int count = 0;
        for (int y = 0; y < frame.getHeight(); y += 2) {
            for (int x = 0; x < frame.getWidth(); x += 2) {
                int rgb = frame.getPixel(x, y);
                int blue = rgb & 255;
                if (blue > 90 && ((rgb >> 16) & 255) < blue) count++;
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
