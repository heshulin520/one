package dev.instrument.embracestudy;

import static org.junit.Assert.*;

import android.media.MediaMetadata;
import android.media.session.PlaybackState;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Package-level facts for the three players used on the OS N head unit: QQ Music 3.15.0.3
 * ({@code com.tencent.qqmusiccar}), Tencent 爱趣听 ({@code com.tencent.wecarflow}) and Salt Player
 * ({@code com.salt.music}).
 *
 * <p>The generic media-session path does not need a per-player adapter, but it does need package
 * visibility for the published content-URI artwork and a truthful label when a system app applies
 * a generic one. These checks keep those two facts from drifting apart again.</p>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class MediaPlayerCatalogTest {

    private static final String QQ_CAR = "com.tencent.qqmusiccar";
    private static final String AIQU = "com.tencent.wecarflow";
    private static final String SALT = "com.salt.music";

    @Test public void fourRequestedRealPlayersResolveToFixedLabels() {
        assertEquals("QQ音乐车机版", MediaSessionBridge.knownPlayer(QQ_CAR));
        assertEquals("网易云音乐", MediaSessionBridge.knownPlayer("com.netease.cloudmusic.iot"));
        assertEquals("椒盐音乐", MediaSessionBridge.knownPlayer(SALT));
        assertEquals("汽水音乐（车机版）", MediaSessionBridge.knownPlayer("com.luna.music.car"));
        assertEquals("爱趣听", MediaSessionBridge.knownPlayer(AIQU));
    }

    @Test public void preinstalledAndNetEasePlayersAlsoHaveLabels() {
        assertEquals("QQ音乐（车机预装）", MediaSessionBridge.knownPlayer("com.flyme.auto.music"));
        assertEquals("网易云音乐", MediaSessionBridge.knownPlayer("com.netease.cloudmusic.iot"));
    }

    @Test public void unknownPlayerIsNeverGivenAnInventedLabel() {
        assertEquals("", MediaSessionBridge.knownPlayer("com.example.unknown"));
        assertEquals("", MediaSessionBridge.knownPlayer(null));
    }

    @Test public void eachPlayerSpecificLyricKeyIsAccepted() {
        for (String key : new String[] { "com.tencent.qqmusiccar.LYRIC", "com.tencent.wecarflow.LYRIC",
                "com.salt.music.LYRIC", "com.salt.music.lyrics", "com.luna.music.car.LYRIC" }) {
            MediaMetadata metadata = new MediaMetadata.Builder().putString(key, "词-" + key).build();
            MediaFrame frame = new MediaFrame(metadata, new PlaybackState.Builder().build(),
                    null, "", "");
            assertEquals(key, "词-" + key, frame.lrc);
        }
        for (String key : MediaFrame.LYRIC_KEYS) {
            assertFalse("local test-player lyric key must stay removed: " + key,
                    key.contains("dev.instrument.testplayer"));
        }
    }

    @Test public void fixedLabelIsUsedForTheStatusLine() {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "曲目").build();
        MediaFrame frame = new MediaFrame(metadata, new PlaybackState.Builder().build(),
                null, AIQU, MediaSessionBridge.knownPlayer(AIQU));
        assertEquals("爱趣听", frame.sourceName());
    }

    @Test public void manifestDeclaresEveryRecognisedPlayerPackage() throws Exception {
        File manifest = null;
        for (String candidate : new String[] { "src/main/AndroidManifest.xml",
                "embrace-study/src/main/AndroidManifest.xml" }) {
            File file = new File(candidate);
            if (file.isFile()) { manifest = file; break; }
        }
        assertNotNull("AndroidManifest.xml not found from " + System.getProperty("user.dir"), manifest);
        String xml = new String(Files.readAllBytes(manifest.toPath()), StandardCharsets.UTF_8);
        for (String pkg : new String[] { QQ_CAR, AIQU, SALT,
                "com.flyme.auto.music", "com.netease.cloudmusic.iot", "com.luna.music.car" }) {
            assertTrue("queries must declare " + pkg, xml.contains("android:name=\"" + pkg + "\""));
        }
        assertFalse("the obsolete package name must not be declared",
                xml.contains("com.tencent.qqmusic.car"));
        assertFalse("the local test player must not be declared in queries",
                xml.contains("dev.instrument.testplayer"));
        assertFalse("the local test-player permission must not be requested",
                xml.contains("dev.instrument.testplayer.ACCESS_SESSION"));
    }
}
