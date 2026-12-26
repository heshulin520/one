package dev.instrument.embracestudy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import android.media.MediaMetadata;
import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Local-tag lyrics used by Salt Player / 椒盐音乐: the player replaces its media title with the
 * current lyric line, so the instrument has to identify the real song from the paired subtitle
 * and read the embedded tag or sidecar .lrc itself.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LocalLyricsTest {
    private static final String LRC = "[00:01.20]第一句\n[00:03.40]第二句\n[00:05.60]第三句\n";

    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void flacVorbisCommentLyricsAreExtracted() {
        byte[] flac = flacWithComment("LYRICS", LRC);
        assertEquals(LRC.trim(), LocalLyrics.extractLyrics(flac));
        assertEquals(LRC.trim(), LocalLyrics.extractLyrics(flacWithComment("UNSYNCEDLYRICS", LRC)));
    }

    @Test public void flacNonLyricCommentsAreIgnored() {
        byte[] flac = flacWithComment("COMMENT", "not lyrics");
        assertEquals("", LocalLyrics.extractLyrics(flac));
    }

    @Test public void mp3Id3UsltUtf16LyricsAreExtracted() {
        byte[] uslt = id3FrameUslt(LRC);
        byte[] mp3 = id3v23(uslt);
        assertEquals(LRC.trim(), LocalLyrics.extractLyrics(mp3));
    }

    @Test public void mp3Id3UsltGbkLyricsAreExtracted() {
        String lrc = "[00:01.20]你好世界\n[00:04.00]椒盐音乐\n";
        byte[] payload = new byte[1 + 3 + 1 + 64];
        int p = 0;
        payload[p++] = 0; // ISO-8859-1/GBK lane
        payload[p++] = 'c'; payload[p++] = 'h'; payload[p++] = 'i';
        payload[p++] = 0; // empty descriptor
        byte[] gbk = lrc.getBytes(Charset.forName("GBK"));
        System.arraycopy(gbk, 0, payload, p, gbk.length);
        byte[] trimmed = java.util.Arrays.copyOf(payload, p + gbk.length);
        assertEquals(lrc.trim(), LocalLyrics.extractLyrics(id3v23(id3Frame("USLT", trimmed))));
    }

    @Test public void mp3TxxxLyricsFrameIsReadOnlyWhenDescribedAsLyrics() {
        byte[] lyrics = id3Frame("TXXX", txxxPayload("LYRICS", LRC));
        assertEquals(LRC.trim(), LocalLyrics.extractLyrics(id3v23(lyrics)));
        byte[] unrelated = id3Frame("TXXX", txxxPayload("COMMENT", "hello"));
        assertEquals("", LocalLyrics.extractLyrics(id3v23(unrelated)));
    }

    @Test public void mp4LyricAtomIsExtracted() {
        assertEquals(LRC.trim(), LocalLyrics.extractLyrics(mp4WithLyrics(LRC)));
    }

    @Test public void sidecarLrcIsPreferredWithUtf8AndGbkFallback() throws Exception {
        java.io.File audio = folder.newFile("track.flac");
        java.io.File lrc = folder.newFile("track.lrc");
        Files.write(lrc.toPath(), LRC.getBytes(StandardCharsets.UTF_8));
        assertEquals(LRC.trim(), LocalLyrics.readSidecar(audio.getAbsolutePath()));
        Files.write(lrc.toPath(), "[00:01.20]中文歌词\n".getBytes(Charset.forName("GBK")));
        assertEquals("[00:01.20]中文歌词", LocalLyrics.readSidecar(audio.getAbsolutePath()));
    }

    @Test public void saltMetadataRecoversSongFromDisplaySubtitle() {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "爱到最后要分离")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "赖仔Morris")
                .putString("android.media.metadata.DISPLAY_SUBTITLE", "赖仔Morris - 天若有情")
                .putString(MediaMetadata.METADATA_KEY_ALBUM, "天若有情").build();
        LocalLyrics.Identity identity = LocalLyrics.identity(metadata);
        assertTrue(identity.key.startsWith("sub|"));
        assertTrue(identity.paired);
        assertEquals("天若有情", identity.title);
        assertEquals("赖仔Morris", identity.artist);
        assertTrue(LocalLyrics.score("天若有情", "赖仔Morris", identity.candidates) >= 120);
        assertEquals(0, LocalLyrics.score("爱到最后要分离", "赖仔Morris", identity.candidates));
    }

    @Test public void frameIdentityOverrideRestoresRealSongName() {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "爱到最后要分离")
                .putString("android.media.metadata.DISPLAY_SUBTITLE", "赖仔Morris - 天若有情").build();
        MediaFrame frame = new MediaFrame(metadata, null);
        assertEquals("爱到最后要分离", frame.title);
        frame.overrideIdentity("天若有情", "赖仔Morris");
        assertEquals("天若有情", frame.title);
        assertEquals("赖仔Morris", frame.artist);
        frame.overrideIdentity("", "");
        assertEquals("天若有情", frame.title);
    }

    @Test public void saltSecondTrackMatchesRealTitleNotCurrentLyricLine() {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "一生要走多远的路程")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "BEYOND")
                .putString("android.media.metadata.DISPLAY_SUBTITLE", "BEYOND - 光辉岁月 (国语版)")
                .putString(MediaMetadata.METADATA_KEY_ALBUM, "黄贯中X黄家强X BEYOND-ROCK & ROLL COLLECTON")
                .build();
        LocalLyrics.Identity identity = LocalLyrics.identity(metadata);
        assertEquals("光辉岁月 (国语版)", identity.title);
        assertEquals("BEYOND", identity.artist);
        assertTrue(LocalLyrics.score("光辉岁月 (国语版)", "BEYOND", identity.candidates) >= 120);
        assertTrue(LocalLyrics.score("光辉岁月", "BEYOND", identity.candidates) >= 80);
        assertEquals(0, LocalLyrics.score("一生要走多远的路程", "BEYOND", identity.candidates));
    }

    @Test public void wrongArtistVetoesSameTitle() {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "天若有情")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "赖仔Morris").build();
        LocalLyrics.Identity identity = LocalLyrics.identity(metadata);
        assertTrue(LocalLyrics.score("天若有情", "赖仔Morris", identity.candidates) >= 120);
        assertTrue(LocalLyrics.score("天若有情", "其他歌手", identity.candidates) < 70);
    }

    @Test public void artistSongSplitHandlesBothDashes() {
        String[] a = LocalLyrics.splitPair("BEYOND - 光辉岁月 (国语版)");
        assertTrue(a != null && "BEYOND".equals(a[0]) && "光辉岁月 (国语版)".equals(a[1]));
        String[] b = LocalLyrics.splitPair("歌手－歌曲");
        assertTrue(b != null && "歌手".equals(b[0]) && "歌曲".equals(b[1]));
        assertFalse(LocalLyrics.splitPair("只有歌名") != null);
    }

    @Test public void metadataWithoutDisplaySubtitleStillWorks() {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "青花瓷")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "周杰伦").build();
        LocalLyrics.Identity identity = LocalLyrics.identity(metadata);
        assertFalse(identity.paired);
        assertTrue(identity.key.startsWith("meta|"));
        assertTrue(LocalLyrics.score("青花瓷", "周杰伦", identity.candidates) >= 120);
    }

    @Test public void libraryLookaheadWrapsAndExcludesTheCurrentTrack() {
        int[] two = LocalLibrary.nextIndices(4, 3, 2);
        assertEquals(2, two.length);
        assertEquals(0, two[0]);
        assertEquals(1, two[1]);
        int[] single = LocalLibrary.nextIndices(2, 0, 2);
        assertEquals(1, single.length);
        assertEquals(1, single[0]);
        assertEquals(0, LocalLibrary.nextIndices(1, 0, 2).length);
        assertEquals(0, LocalLibrary.nextIndices(4, 1, 0).length);
        assertEquals(0, LocalLibrary.nextIndices(4, -1, 2).length);
    }

    @Test public void libraryLookaheadMatchesRealTrackAndOrdersNextCovers() {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "爱到最后要分离")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "赖仔Morris")
                .putString("android.media.metadata.DISPLAY_SUBTITLE", "赖仔Morris - 天若有情")
                .build();
        LocalLyrics.Identity identity = LocalLyrics.identity(metadata);
        java.util.List<String[]> library = java.util.Arrays.asList(
                new String[] {"天若有情", "其他歌手"},
                new String[] {"天若有情", "赖仔Morris"},
                new String[] {"光辉岁月 (国语版)", "BEYOND"});
        int index = LocalLibrary.matchIndex(library, identity);
        assertEquals(1, index);
        int[] next = LocalLibrary.nextIndices(library.size(), index, 2);
        assertEquals(2, next[0]);
        assertEquals(0, next[1]);
    }

    @Test public void libraryLookaheadRejectsUnknownSongs() {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "库里没有的歌")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "无名").build();
        java.util.List<String[]> library = java.util.Arrays.asList(
                new String[] {"天若有情", "赖仔Morris"},
                new String[] {"光辉岁月 (国语版)", "BEYOND"});
        assertEquals(-1, LocalLibrary.matchIndex(library, LocalLyrics.identity(metadata)));
        assertEquals(0, LocalLibrary.lookahead(null, metadata, 2).size());
    }

    // --- synthetic tag builders -------------------------------------------------------------

    private static byte[] flacWithComment(String key, String value) {
        byte[] vendor = "test".getBytes(StandardCharsets.UTF_8);
        byte[] entry = (key + "=" + value).getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream vc = new ByteArrayOutputStream();
        le32(vc, vendor.length);
        vc.write(vendor, 0, vendor.length);
        le32(vc, 1);
        le32(vc, entry.length);
        vc.write(entry, 0, entry.length);
        byte[] comment = vc.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write('f'); out.write('L'); out.write('a'); out.write('C');
        out.write(0x84); // last metadata block, type 4 (VORBIS_COMMENT)
        out.write((comment.length >> 16) & 0xff);
        out.write((comment.length >> 8) & 0xff);
        out.write(comment.length & 0xff);
        out.write(comment, 0, comment.length);
        return out.toByteArray();
    }

    private static byte[] id3v23(byte[] frame) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int tagSize = frame.length;
        out.write('I'); out.write('D'); out.write('3');
        out.write(3); out.write(0); out.write(0);
        out.write((tagSize >> 21) & 0x7f);
        out.write((tagSize >> 14) & 0x7f);
        out.write((tagSize >> 7) & 0x7f);
        out.write(tagSize & 0x7f);
        out.write(frame, 0, frame.length);
        return out.toByteArray();
    }

    private static byte[] id3Frame(String id, byte[] payload) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] name = id.getBytes(StandardCharsets.ISO_8859_1);
        out.write(name, 0, name.length);
        int size = payload.length;
        out.write((size >> 24) & 0xff);
        out.write((size >> 16) & 0xff);
        out.write((size >> 8) & 0xff);
        out.write(size & 0xff);
        out.write(0); out.write(0);
        out.write(payload, 0, payload.length);
        return out.toByteArray();
    }

    private static byte[] id3FrameUslt(String lrc) {
        ByteArrayOutputStream payload = new ByteArrayOutputStream();
        payload.write(1); // UTF-16 with BOM
        payload.write('c'); payload.write('h'); payload.write('i');
        payload.write(0); payload.write(0); // empty descriptor terminator
        payload.write(0xFF); payload.write(0xFE); // LE BOM
        byte[] text = lrc.getBytes(StandardCharsets.UTF_16LE);
        payload.write(text, 0, text.length);
        return id3Frame("USLT", payload.toByteArray());
    }

    private static byte[] txxxPayload(String description, String value) {
        ByteArrayOutputStream payload = new ByteArrayOutputStream();
        payload.write(3); // UTF-8
        byte[] desc = description.getBytes(StandardCharsets.UTF_8);
        payload.write(desc, 0, desc.length);
        payload.write(0);
        byte[] text = value.getBytes(StandardCharsets.UTF_8);
        payload.write(text, 0, text.length);
        return payload.toByteArray();
    }

    private static byte[] mp4WithLyrics(String lrc) {
        byte[] text = lrc.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        int dataSize = 8 + 8 + text.length; // atom header + type/locale + text
        be32(data, dataSize);
        data.write('d'); data.write('a'); data.write('t'); data.write('a');
        be32(data, 1); // UTF-8
        be32(data, 0); // locale
        data.write(text, 0, text.length);
        byte[] dataBytes = data.toByteArray();
        ByteArrayOutputStream lyr = new ByteArrayOutputStream();
        be32(lyr, 8 + dataBytes.length);
        lyr.write(0xA9); lyr.write('l'); lyr.write('y'); lyr.write('r');
        lyr.write(dataBytes, 0, dataBytes.length);
        byte[] lyrBytes = lyr.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        be32(out, 8 + lyrBytes.length);
        out.write('m'); out.write('o'); out.write('o'); out.write('v');
        out.write(lyrBytes, 0, lyrBytes.length);
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        be32(file, 24);
        file.write('f'); file.write('t'); file.write('y'); file.write('p');
        file.write(0); file.write(0); file.write(0); file.write(0);
        file.write('M'); file.write('4'); file.write('A'); file.write(' ');
        file.write(0); file.write(0); file.write(0); file.write(0);
        byte[] head = file.toByteArray();
        byte[] moov = out.toByteArray();
        byte[] all = new byte[head.length + moov.length];
        System.arraycopy(head, 0, all, 0, head.length);
        System.arraycopy(moov, 0, all, head.length, moov.length);
        return all;
    }

    private static void le32(ByteArrayOutputStream out, int v) {
        out.write(v & 0xff); out.write((v >> 8) & 0xff);
        out.write((v >> 16) & 0xff); out.write((v >> 24) & 0xff);
    }

    private static void be32(ByteArrayOutputStream out, int v) {
        out.write((v >> 24) & 0xff); out.write((v >> 16) & 0xff);
        out.write((v >> 8) & 0xff); out.write(v & 0xff);
    }
}
