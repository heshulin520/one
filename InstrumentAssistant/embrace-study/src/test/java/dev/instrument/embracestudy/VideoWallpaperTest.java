package dev.instrument.embracestudy;

import static org.junit.Assert.*;

import android.content.Context;
import android.net.Uri;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class VideoWallpaperTest {
    private static final Uri FAKE = Uri.parse("content://test/clip.mp4");

    private static final class FakePlayer implements VideoWallpaper.Player {
        boolean prepared, prepareOk = true, started, paused, stopped, released;
        @Override public boolean prepare(File clip, Object surface) {
            prepared = true; return prepareOk;
        }
        @Override public void start() { started = true; }
        @Override public void pause() { paused = true; }
        @Override public void stop() { stopped = true; }
        @Override public void release() { released = true; }
        @Override public boolean isPlaying() { return started && !paused && !stopped; }
    }

    private static VideoWallpaper newWallpaper(VideoWallpaper.Player player, byte[] bytes) {
        Context context = RuntimeEnvironment.getApplication();
        VideoWallpaper.Content content = uri -> bytes == null ? null : new ByteArrayInputStream(bytes);
        return new VideoWallpaper(context, player, content);
    }

    private static void clearClip() {
        Context context = RuntimeEnvironment.getApplication();
        File clip = new File(context.getFilesDir(), VideoWallpaper.PRIVATE_FILE);
        if (clip.exists()) assertTrue(clip.delete());
    }

    @Test public void importCopiesBytesToPrivateFile() throws Exception {
        clearClip();
        FakePlayer player = new FakePlayer();
        VideoWallpaper wallpaper = newWallpaper(player, new byte[] {1, 2, 3, 4, 5});
        File clip = wallpaper.importClip(FAKE);
        assertTrue(clip.exists());
        assertEquals(5, clip.length());
        assertTrue(wallpaper.hasClip());
    }

    @Test public void importRejectsNullSourceAndEmptyClip() throws Exception {
        clearClip();
        VideoWallpaper nullSource = newWallpaper(new FakePlayer(), null);
        assertThrows(IOException.class, () -> nullSource.importClip(FAKE));
        VideoWallpaper empty = newWallpaper(new FakePlayer(), new byte[0]);
        assertThrows(IOException.class, () -> empty.importClip(FAKE));
        assertFalse(empty.hasClip());
    }

    @Test public void importRejectsNullUri() {
        clearClip();
        VideoWallpaper wallpaper = newWallpaper(new FakePlayer(), new byte[] {1});
        assertThrows(IOException.class, () -> wallpaper.importClip(null));
    }

    @Test public void startWithoutClipFallsBack() {
        clearClip();
        FakePlayer player = new FakePlayer();
        VideoWallpaper wallpaper = newWallpaper(player, new byte[] {1});
        assertFalse(wallpaper.start(new Object()));
        assertEquals("no_clip", wallpaper.failure());
        assertFalse(player.prepared);
        assertTrue(wallpaper.evidence().contains("video_wallpaper:"));
    }

    @Test public void startLoopsWhenPreparedAndTracksLifecycle() throws Exception {
        clearClip();
        FakePlayer player = new FakePlayer();
        VideoWallpaper wallpaper = newWallpaper(player, new byte[] {1, 2, 3});
        wallpaper.importClip(FAKE);
        assertTrue(wallpaper.start(new Object()));
        assertTrue(player.prepared);
        assertTrue(player.started);
        assertTrue(wallpaper.isActive());
        wallpaper.pause();
        assertTrue(player.paused);
        wallpaper.resume();
        assertTrue(player.started);
        wallpaper.stop();
        assertTrue(player.stopped);
        assertFalse(wallpaper.isActive());
    }

    @Test public void decodeFailureKeepsStillWallpaper() throws Exception {
        clearClip();
        FakePlayer player = new FakePlayer();
        player.prepareOk = false;
        VideoWallpaper wallpaper = newWallpaper(player, new byte[] {1, 2, 3});
        wallpaper.importClip(FAKE);
        assertFalse(wallpaper.start(new Object()));
        assertEquals("decode_unsupported", wallpaper.failure());
        assertFalse(wallpaper.isActive());
        assertTrue(wallpaper.evidence().contains("decode_unsupported"));
    }

    @Test public void removeClipReleasesAndDeletes() throws Exception {
        clearClip();
        FakePlayer player = new FakePlayer();
        VideoWallpaper wallpaper = newWallpaper(player, new byte[] {1, 2, 3});
        wallpaper.importClip(FAKE);
        assertTrue(wallpaper.start(new Object()));
        assertTrue(wallpaper.removeClip());
        assertFalse(wallpaper.hasClip());
        assertTrue(player.released);
        assertFalse(wallpaper.isActive());
    }
}
