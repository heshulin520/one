package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.content.Context;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * Automatic-recognition rules for the music path.
 *
 * <p>The instrument must never require a manual "connect" tap: the hub has to start reading as
 * soon as a screen exists, report a truthful status when access is still missing, and back off
 * instead of polling forever. These checks pin those three behaviours plus the retry curve that
 * replaces the old flat 5 s poll.</p>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class MediaAutoTest {

    @Test public void retryBackoffStretchesThenStops() {
        assertEquals(4000L, MediaSessionBridge.retryDelay(0));
        assertEquals(15000L, MediaSessionBridge.retryDelay(1));
        assertEquals(45000L, MediaSessionBridge.retryDelay(2));
        assertEquals(120000L, MediaSessionBridge.retryDelay(3));
        assertEquals(0L, MediaSessionBridge.retryDelay(4));
        assertEquals(0L, MediaSessionBridge.retryDelay(99));
        assertEquals(4000L, MediaSessionBridge.retryDelay(-3));
    }

    @Test public void hubStartsReadingWithoutAnyManualTap() {
        Context app = RuntimeEnvironment.getApplication();
        List<String> statuses = new ArrayList<>();
        MediaHub hub = new MediaHub(app, (frame, status) -> statuses.add(status == null ? "" : status));
        assertFalse(hub.isConnected());
        hub.connect();
        assertTrue(hub.isConnected());
        assertFalse("connecting must publish a status immediately", statuses.isEmpty());
        hub.disconnect();
        assertFalse(hub.isConnected());
    }

    @Test public void connectIsIdempotentAndReconnectRestoresReading() {
        Context app = RuntimeEnvironment.getApplication();
        MediaHub hub = new MediaHub(app, (frame, status) -> { });
        hub.connect();
        hub.connect();
        assertTrue(hub.isConnected());
        hub.reconnect();
        assertTrue(hub.isConnected());
        hub.disconnect();
        assertFalse(hub.isConnected());
    }

    @Test public void missingAccessIsReportedInsteadOfSilence() {
        Context app = RuntimeEnvironment.getApplication();
        final String[] last = new String[1];
        MediaHub hub = new MediaHub(app, (frame, status) -> last[0] = status);
        hub.connect();
        assertEquals(app.getString(R.string.media_access_required), last[0]);
        hub.disconnect();
    }

    @Test public void accessGateIsClosedOnACleanInstall() {
        Context app = RuntimeEnvironment.getApplication();
        assertFalse(MediaAccess.enabled(app));
        MediaHub hub = new MediaHub(app, (frame, status) -> { });
        assertFalse(hub.genericAccessGranted());
    }
}
