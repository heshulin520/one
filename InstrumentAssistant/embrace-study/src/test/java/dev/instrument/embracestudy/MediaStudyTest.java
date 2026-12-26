package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.MediaMetadata;
import android.media.session.PlaybackState;
import dev.instrument.recovered.CoverPalette;
import dev.instrument.recovered.EmbraceGeometry;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MediaStudyTest {
    @Test public void playbackClockAdvancesPausesAndLoops() {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "local-test-0")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, 30000).build();
        MediaFrame playing = new MediaFrame(metadata, new PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, 1000, 1, 5000).build());
        assertEquals(2000, playing.positionAt(6000));
        assertEquals(1000, playing.positionAt(4000));
        assertEquals(500, playing.positionAt(34500));
        MediaFrame paused = new MediaFrame(metadata, new PlaybackState.Builder()
                .setState(PlaybackState.STATE_PAUSED, 12000, 0, 5000).build());
        assertEquals(12000, paused.positionAt(20000));
    }

    @Test public void timedLyricsUsesAudioTimeAndRejectsMalformedSeconds() {
        TimedLyrics lyrics = new TimedLyrics("[00:05.5]Second\n[00:00.00]First\n[00:75.00]Invalid\n[00:10.00]Third");
        assertEquals(-1, lyrics.index(-1));
        assertEquals("First", lyrics.window(lyrics.index(1000))[2]);
        assertEquals("Second", lyrics.window(lyrics.index(6000))[2]);
        assertEquals(.5f, lyrics.progress(1, 7750, 15000), .001f);
        assertEquals("Third", lyrics.window(lyrics.index(12000))[2]);
    }

    @Test public void pureBlueAndAmberProduceDistinctSmoothedAccents() {
        CoverPalette palette = new CoverPalette();
        float[] blue = CoverPalette.fromPixels(new int[] {0xff0066ee});
        palette.setTarget(blue[0], blue[1]);
        for (int time = 0; time <= 2000; time += 16) palette.advance(time);
        int blueAccent = palette.accent();
        float[] amber = CoverPalette.fromPixels(new int[] {0xffff8800});
        palette.setTarget(amber[0], amber[1]);
        int before = palette.accent();
        palette.advance(2016);
        assertNotEquals(before, palette.accent());
        for (int time = 2032; time <= 4000; time += 16) palette.advance(time);
        int amberAccent = palette.accent();
        assertNotEquals(blueAccent, amberAccent);
        assertTrue((blueAccent & 255) > ((blueAccent >> 16) & 255));
        assertTrue(((amberAccent >> 16) & 255) > (amberAccent & 255));
    }

    @Test public void repeatedTrackChangesAndMissingCoverDoNotReuseDemoArt() throws Exception {
        StudyScene scene = new StudyScene(RuntimeEnvironment.getApplication().getAssets());
        Bitmap blue = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        blue.eraseColor(0xff0066ee);
        Bitmap amber = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        amber.eraseColor(0xffff8800);
        Bitmap output = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            for (int i = 0; i < 12; i++) {
                MediaMetadata metadata = new MediaMetadata.Builder()
                        .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "fixture-" + i)
                        .putString(MediaMetadata.METADATA_KEY_TITLE, "Fixture " + i)
                        .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, i % 2 == 0 ? blue : amber).build();
                scene.setMedia(new MediaFrame(metadata, null), 4000 + i * 100);
                scene.draw(new Canvas(output), 1920, 720, 4000 + i * 100);
                scene.setLyrics(i % 2 == 0, 4000 + i * 100);
            }
            scene.setMedia(new MediaFrame(new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "no-cover").build(), null), 6000);
            for (int time = 6000; time < 9000; time += 16) scene.draw(new Canvas(output), 1920, 720, time);
            assertEquals(0xff000000, output.getPixel(960, 250));
            scene.setMedia(null, 9000);
            scene.draw(new Canvas(output), 1920, 720, 10500);
            assertFalse(blue.isRecycled());
            assertFalse(amber.isRecycled());
        } finally { scene.dispose(); blue.recycle(); amber.recycle(); output.recycle(); }
    }

    @Test public void coverAndLyricsChangesKeepBothIndicatorPositions() throws Exception {
        StudyScene scene = new StudyScene(RuntimeEnvironment.getApplication().getAssets());
        Bitmap blue = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        blue.eraseColor(0xff0066ee);
        Bitmap amber = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        amber.eraseColor(0xffff8800);
        Bitmap output = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            long now = 4000;
            {
                EmbraceGeometry geometry = EmbraceGeometry.INSET;
                for (int track = 0; track < 3; track++) {
                    MediaMetadata.Builder metadata = new MediaMetadata.Builder()
                            .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "fixed-" + track)
                            .putString(MediaMetadata.METADATA_KEY_TITLE, "Long track title ".repeat(track + 1));
                    if (track < 2) metadata.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART,
                            track == 0 ? blue : amber);
                    scene.setMedia(new MediaFrame(metadata.build(), null), now);
                    for (boolean lyrics : new boolean[] {false, true}) {
                        scene.setLyrics(lyrics, now);
                        scene.draw(new Canvas(output), 1920, 720, now += 1200);
                        StudyCanvasTest.assertWhiteMarker(output, geometry, false, 96f / 260);
                        StudyCanvasTest.assertWhiteMarker(output, geometry, true, 3400f / 8000);
                    }
                }
            }
        } finally { scene.dispose(); blue.recycle(); amber.recycle(); output.recycle(); }
    }
}
