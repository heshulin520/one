package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.MediaMetadata;
import android.media.session.PlaybackState;
import java.lang.reflect.Field;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NetEaseStudyTest {
    @Test public void publicLyricsAndArtworkFallbackAreRead() {
        Bitmap art = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888);
        try {
            MediaFrame frame = new MediaFrame(new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, "Public title")
                    .putString("android.media.metadata.LYRIC", "[00:01.00]Public lyric")
                    .putBitmap(MediaMetadata.METADATA_KEY_ART, art).build(), null);
            assertEquals("Public title", frame.title);
            assertEquals("[00:01.00]Public lyric", frame.lrc);
            assertSame(art, frame.cover);
            assertFalse(new TimedLyrics(frame.lrc).isEmpty());
        } finally { art.recycle(); }
    }

    @Test public void commercialTrackClockClampsInsteadOfLooping() {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "commercial-track")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, 30000).build();
        MediaFrame frame = new MediaFrame(metadata, new PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, 29000, 1, 5000).build());
        assertEquals(30000, frame.positionAt(7000));
        assertEquals(29000, frame.positionAt(4000));
    }

    @Test public void currentLineUpdateDoesNotRestartArtworkTransition() throws Exception {
        StudyScene scene = new StudyScene(RuntimeEnvironment.getApplication().getAssets());
        Bitmap first = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        first.eraseColor(0xff0066ee);
        Bitmap same = first.copy(Bitmap.Config.ARGB_8888, false);
        Bitmap output = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            scene.setLyrics(true);
            scene.setMedia(line(first, "First line"), 4000);
            scene.draw(new Canvas(output), 1920, 720, 4000);
            int firstLine = scene.lyricIndex();
            scene.setMedia(line(same, "Second line"), 4500);
            scene.draw(new Canvas(output), 1920, 720, 4500);
            assertNotEquals(firstLine, scene.lyricIndex());
            Field changed = StudyScene.class.getDeclaredField("artworkChanged");
            changed.setAccessible(true);
            assertEquals(4000L, changed.getLong(scene));
            assertFalse(first.isRecycled());
            assertFalse(same.isRecycled());
        } finally { scene.dispose(); first.recycle(); same.recycle(); output.recycle(); }
    }

    @Test public void emptyConnectedSessionClearsDemoAndPreviousLyrics() throws Exception {
        StudyScene scene = new StudyScene(RuntimeEnvironment.getApplication().getAssets());
        Bitmap output = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            scene.setLyrics(true);
            scene.setMedia(line(null, "Live lyric"), 4000);
            scene.draw(new Canvas(output), 1920, 720, 4000);
            assertTrue(scene.lyricIndex() >= 0);
            scene.setMedia(new MediaFrame(null, null), 4500);
            scene.draw(new Canvas(output), 1920, 720, 6000);
            assertEquals(-1, scene.lyricIndex());
            assertEquals(0xff000000, output.getPixel(960, 250));
        } finally { scene.dispose(); output.recycle(); }
    }

    private static MediaFrame line(Bitmap cover, String lyric) {
        MediaMetadata.Builder metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "public-song")
                .putString(MediaMetadata.METADATA_KEY_TITLE, "Public title")
                .putString("android.media.metadata.LYRIC", lyric);
        if (cover != null) metadata.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cover);
        return new MediaFrame(metadata.build(), null);
    }
}
