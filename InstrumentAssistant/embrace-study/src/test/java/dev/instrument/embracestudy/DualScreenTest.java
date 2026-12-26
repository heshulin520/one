package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.content.Intent;
import android.os.SystemClock;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DualScreenTest {
    @Test public void knownAndroidEmulatorIsAllowedForPrivateSimulation() {
        assertTrue(SimulatorGate.allowed("ranchu", "Android SDK built for x86_64",
                "Android/sdk_phone_x86_64/generic_x86_64:9/test"));
        assertTrue(SimulatorGate.allowed("goldfish", "sdk_gphone64_x86_64",
                "google/sdk_gphone64_x86_64/emulator:14/test"));
    }

    @Test public void vehicleAndAmbiguousBuildsCannotEnableOutput() {
        assertFalse(SimulatorGate.allowed("lynk", "LYNK OS N", "lynk/osn/user"));
        assertFalse(SimulatorGate.allowed("ranchu", "LYNK OS N", "Android/sdk_phone/test"));
        assertFalse(SimulatorGate.allowed("ranchu", "Android SDK built for x86_64", "lynk/osn/user"));
        assertFalse(SimulatorGate.allowed(null, null, null));
    }

    @Test public void copiedStateUsesSameMediaLayoutModeAndClock() throws Exception {
        StudyView main = new StudyView(RuntimeEnvironment.getApplication());
        StudyView cluster = new StudyView(RuntimeEnvironment.getApplication());
        try {
            main.setActive(true);
            SystemClock.sleep(4000);
            main.setLyrics(true);
            MediaFrame frame = new MediaFrame(new android.media.MediaMetadata.Builder()
                    .putString(android.media.MediaMetadata.METADATA_KEY_MEDIA_ID, "dual-fixture").build(), null);
            main.setMedia(frame);
            main.setPlaying(false);
            cluster.copyStateFrom(main, true);
            cluster.setActive(true);
            assertEquals(main.elapsed(), cluster.elapsed());
            assertSame(frame, cluster.mediaFrame());
            assertTrue(cluster.isInset());
            assertTrue(cluster.isLyrics());
            assertFalse(cluster.isPlaying());
            main.setLyrics(false);
            main.setMedia(null);
            main.setPlaying(true);
            cluster.copyStateFrom(main, false);
            assertNull(cluster.mediaFrame());
            assertTrue(cluster.isInset());
            assertFalse(cluster.isLyrics());
            assertTrue(cluster.isPlaying());
        } finally { main.dispose(); cluster.dispose(); }
    }

    @Test public void dualActivityNeverCreatesAClusterOnUnknownHardware() {
        try (ActivityController<DualScreenActivity> controller = Robolectric.buildActivity(
                DualScreenActivity.class, new Intent()).setup()) {
            DualScreenActivity activity = controller.get();
            assertNotNull(activity.primary());
            assertFalse(activity.output().isShowing());
            assertEquals(-1, activity.output().displayId());
            activity.setLyrics(true);
            assertTrue(activity.primary().isLyrics());
            controller.pause();
            assertNull(activity.output().virtualDisplay());
        }
    }
}
