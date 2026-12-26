package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.media.MediaMetadata;
import android.os.Bundle;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Lyric carriers used by Salt Player / 椒盐音乐 and other Chinese players.
 *
 * <p>The instrument cannot control the player: it can only read what the player publishes.
 * These checks pin the read path for plain vendor keys, unlisted keys, modern JSON envelopes,
 * file pointers and legacy encodings without inventing lyrics of our own.</p>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SaltLyricCompatibilityTest {
    private static final String LRC =
            "[00:01.20]第一句\n[00:03.40]第二句\n[00:05.60]第三句\n";

    @Test public void saltVendorKeyStillReadsPlainLrc() {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString("com.salt.music.LYRIC", LRC).build();
        MediaFrame.LyricResult result = MediaFrame.resolveLyric(metadata);
        assertEquals(LRC, result.text);
        assertEquals("com.salt.music.LYRIC", result.field);
        assertEquals("", result.uri);
        MediaFrame frame = new MediaFrame(metadata, null);
        assertTrue(new TimedLyrics(frame.lrc).index(2000) >= 0);
    }

    @Test public void unknownVendorKeyIsFoundByLrcTimeTag() {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString("com.salt.music.player.customLyricPayload", LRC).build();
        MediaFrame.LyricResult result = MediaFrame.resolveLyric(metadata);
        assertEquals(LRC, result.text);
        assertEquals("com.salt.music.player.customLyricPayload", result.field);
    }

    @Test public void ordinaryTitleFieldIsNeverMistakenForLyrics() {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "青花瓷")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "周杰伦").build();
        MediaFrame.LyricResult result = MediaFrame.resolveLyric(metadata);
        assertEquals("", result.text);
        assertEquals("", result.uri);
    }

    @Test public void lyricInfoJsonEnvelopeYieldsLrcLane() throws Exception {
        String json = new JSONObject()
                .put("songName", "示例歌曲")
                .put("lyric", LRC)
                .put("noLyric", false).toString();
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString("lyricInfo", json).build();
        MediaFrame.LyricResult result = MediaFrame.resolveLyric(metadata);
        assertEquals(LRC, result.text);
        assertTrue(result.field.contains("lyricInfo"));
    }

    @Test public void saltLyricFilePointerIsReturnedForAsyncResolution() {
        String uri = "content://com.salt.music.lyrics/123.lrc";
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString("com.salt.music.LYRIC", uri).build();
        MediaFrame.LyricResult result = MediaFrame.resolveLyric(metadata);
        assertEquals("", result.text);
        assertEquals(uri, result.uri);
        assertEquals("com.salt.music.LYRIC", result.field);
    }

    @Test public void legacyFilePathIsNormalisedToUri() {
        String path = "/storage/emulated/0/Music/青花瓷.lrc";
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString("com.salt.music.LYRIC_FILE", path).build();
        MediaFrame.LyricResult result = MediaFrame.resolveLyric(metadata);
        assertEquals("file://" + path, result.uri);
    }

    @Test public void extrasCarryCurrentLineAsLastResort() {
        Bundle extras = new Bundle();
        extras.putString("com.salt.music.LYRIC", "就让我留在这一句");
        assertEquals("就让我留在这一句", MediaFrame.lyricFromExtras(extras));
        Bundle unrelated = new Bundle();
        unrelated.putString("title", "青花瓷");
        assertEquals("", MediaFrame.lyricFromExtras(unrelated));
    }

    @Test public void utf8AndGbkLrcFilesBothDecode() {
        assertEquals(LRC, MediaSessionBridge.decodeLyric(LRC.getBytes(StandardCharsets.UTF_8)));
        try {
            String decoded = MediaSessionBridge.decodeLyric("青花瓷\n".getBytes("GBK"));
            assertTrue(decoded.contains("青花瓷"));
        } catch (java.io.UnsupportedEncodingException impossible) {
            fail("GBK must exist on Android");
        }
    }
}
