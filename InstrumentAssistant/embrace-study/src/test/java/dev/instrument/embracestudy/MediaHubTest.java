package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.session.PlaybackState;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * Arbitration and metadata rules for the multi-player read path.
 *
 * <p>These are pure checks: no session is connected, no player is controlled, and the platform
 * media services are never called. They pin the rule that decides which player feeds the
 * instrument when QQ Music, Salt Player / 椒盐音乐 and NetEase are all published at once.</p>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class MediaHubTest {
    private static MediaFrame frame(String title, String artist, boolean playing, long updated) {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "id-" + title + updated)
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .build();
        PlaybackState state = new PlaybackState.Builder()
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        1000, playing ? 1 : 0, updated)
                .build();
        return new MediaFrame(metadata, state, null, "com.tencent.qqmusic", "QQ音乐");
    }

    @Test public void playingPlayerWinsOverPausedPlayerWithLongerTitle() {
        MediaFrame paused = frame("Paused but named", "A", false, 9000);
        MediaFrame playing = frame("Playing", "B", true, 1000);
        assertSame(playing, MediaHub.pick(playing, paused));
        assertSame(playing, MediaHub.pick(paused, playing));
    }

    @Test public void titledFrameWinsWhenNeitherPlayerIsRunning() {
        MediaFrame empty = frame("", "", false, 5000);
        MediaFrame titled = frame("Song", "Artist", false, 1000);
        assertSame(titled, MediaHub.pick(titled, empty));
        assertSame(titled, MediaHub.pick(empty, titled));
    }

    @Test public void newestUpdateWinsBetweenEquivalentFrames() {
        MediaFrame older = frame("Song", "Artist", false, 1000);
        MediaFrame newer = frame("Song", "Artist", false, 7000);
        assertSame(newer, MediaHub.pick(newer, older));
        assertSame(newer, MediaHub.pick(older, newer));
    }

    @Test public void missingPathNeverWinsOverARealFrame() {
        MediaFrame session = frame("Song", "Artist", true, 1000);
        assertSame(session, MediaHub.pick(session, null));
        assertSame(session, MediaHub.pick(null, session));
        assertNull(MediaHub.pick(null, null));
    }

    @Test public void sessionRankingPrefersPlayingThenRecency() {
        assertTrue(MediaSessionBridge.compare(true, 0, false, 9000) > 0);
        assertTrue(MediaSessionBridge.compare(false, 9000, true, 0) < 0);
        assertTrue(MediaSessionBridge.compare(true, 9000, true, 1000) > 0);
        assertEquals(0, MediaSessionBridge.compare(false, 42, false, 42));
    }

    @Test public void unreadablePlaybackStateStillLosesToAKnownPlayerNotToAnUnknownOne() {
        // A car build that refuses playback-state reads reports updated=0, which used to lose to
        // any unrelated session with a stale timestamp. A package we can name now wins that tie
        // only when both are equally recent, so "QQ Music was never picked" becomes diagnosable
        // instead of silently falling back to another player.
        assertTrue(MediaSessionBridge.compare(false, 0, 1, false, 0, 0) > 0);
        assertTrue(MediaSessionBridge.compare(false, 5000, 0, false, 0, 1) > 0);
        assertFalse(MediaSessionBridge.compare(true, 9000, 1, false, 0, 0) < 0);
    }

    @Test public void diagnosticsReportWhatTheOsGaveUs() throws Exception {
        MediaSessionBridge bridge = new MediaSessionBridge(
                RuntimeEnvironment.getApplication(), (frame, status) -> { });
        try {
            org.json.JSONObject report = bridge.diagnostics();
            assertEquals(0, report.optJSONArray("sessions_seen").length());
            assertNotNull("browser fallback must be visible in diagnostics",
                    report.optJSONArray("browser_services"));
            assertEquals(0, report.optJSONArray("browser_services").length());
            assertEquals(0, report.optJSONArray("browser_controllers").length());
            assertEquals("", report.optString("selected_package"));
            assertFalse("access must be reported, not assumed",
                    report.getBoolean("notification_access"));
        } finally { bridge.disconnect(); }
    }

    @Test public void qqMusicVendorLyricKeyAndArtistFallbackAreRead() {
        MediaFrame vendor = new MediaFrame(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "晴天")
                .putString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST, "周杰伦")
                .putString("com.tencent.qqmusic.LYRIC", "[00:01.00]故事的小黄花")
                .build(), null);
        assertEquals("周杰伦", vendor.artist);
        assertEquals("[00:01.00]故事的小黄花", vendor.lrc);
        assertFalse(new TimedLyrics(vendor.lrc).isEmpty());
    }

    @Test public void sourceNameFallsBackToPackageWhenLabelIsUnknown() {
        MediaFrame unlabeled = new MediaFrame(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "Track").build(), null,
                null, "com.salt.music", "");
        assertEquals("com.salt.music", unlabeled.sourceName());
        assertEquals("QQ音乐", frame("T", "A", true, 1).sourceName());
    }

    /**
     * Car players can keep one "current cover" content URI while the song changes. A URI-only
     * cache then paints the previous song's bitmap under the new title; the cache key must carry
     * the song identity as well.
     */
    @Test public void coverCacheSeparatesSongsThatReuseOneArtUri() {
        String uri = "content://media/external/audio/albumart/current";
        MediaMetadata first = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "song-1")
                .putString(MediaMetadata.METADATA_KEY_TITLE, "第一首")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "歌手甲")
                .build();
        MediaMetadata second = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "song-2")
                .putString(MediaMetadata.METADATA_KEY_TITLE, "第二首")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "歌手乙")
                .build();
        String one = MediaSessionBridge.artCacheKey(
                MediaSessionBridge.trackKey(first, "com.tencent.qqmusiccar", null), uri);
        String two = MediaSessionBridge.artCacheKey(
                MediaSessionBridge.trackKey(second, "com.tencent.qqmusiccar", null), uri);
        assertFalse("the same URI must not share a bitmap between two songs", one.equals(two));
        assertEquals(one, MediaSessionBridge.artCacheKey(
                MediaSessionBridge.trackKey(first, "com.tencent.qqmusiccar", null), uri));
        assertNotEquals(one, MediaSessionBridge.artCacheKey(
                MediaSessionBridge.trackKey(first, "com.netease.cloudmusic.iot", null), uri));
        MediaDescription queue = new MediaDescription.Builder().setMediaId("song-1").build();
        assertNotEquals(one, MediaSessionBridge.queueArtKey(queue, uri));
    }

    /** Salt replaces TITLE with a lyric line, so only the stable caption may key its artwork. */
    @Test public void coverIdentitySurvivesPerLineLyricTitleChanges() {
        String caption = "周杰伦 - 晴天";
        MediaMetadata lineOne = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "故事的小黄花")
                .putString("android.media.metadata.DISPLAY_SUBTITLE", caption).build();
        MediaMetadata lineTwo = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "窗外的麻雀")
                .putString("android.media.metadata.DISPLAY_SUBTITLE", caption).build();
        assertEquals(
                MediaSessionBridge.trackKey(lineOne, "com.salt.music", LocalLyrics.identity(lineOne)),
                MediaSessionBridge.trackKey(lineTwo, "com.salt.music", LocalLyrics.identity(lineTwo)));
    }

    /** Labels are display hints only; an installed package list is never assumed from them. */
    @Test public void nonTextVendorFieldsNeverBecomeLyrics() {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "晴天")
                .putLong("vendor.LYRIC_COUNT", 3L)
                .putLong("vendor.RATING_OBJECT", 4L)
                .build();
        assertEquals("", MediaFrame.resolveLyric(metadata).text);
    }

    @Test public void commonPlayerPackagesGetFriendlyNamesWithoutGuessingTheirPresence() {
        assertEquals("QQ音乐", MediaSessionBridge.knownPlayer("com.tencent.qqmusic"));
        assertEquals("网易云音乐（手机版）", MediaSessionBridge.knownPlayer("com.netease.cloudmusic"));
        assertEquals("酷狗音乐", MediaSessionBridge.knownPlayer("com.kugou.android"));
        assertEquals("酷我音乐", MediaSessionBridge.knownPlayer("cn.kuwo.player"));
        assertEquals("爱趣听", MediaSessionBridge.knownPlayer("com.tencent.wecarflow"));
        assertEquals("汽水音乐（车机版）", MediaSessionBridge.knownPlayer("com.luna.music.car"));
        assertEquals("", MediaSessionBridge.knownPlayer("com.example.unknown.player"));
        assertEquals("", MediaSessionBridge.knownPlayer(null));
    }

    @Test public void mediaAccessStaysClosedUntilTheUserGrantsIt() {
        assertFalse(MediaAccess.enabled(RuntimeEnvironment.getApplication()));
        assertFalse(MediaAccess.enabled(null));
    }
}
