package dev.instrument.embracestudy;

import static org.junit.Assert.assertNotNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowService;

/**
 * Guards the foreground-service deadline.
 *
 * <p>Android 8+ raises {@code RemoteServiceException: Context.startForegroundService() did not then
 * call Service.startForeground()} and kills the process. This was observed on the BlueStacks Pie64
 * instance: creating the presentation on the overlay display held the main thread long enough that
 * {@code onStartCommand} never ran in time. The notification therefore has to be raised from
 * {@code onCreate}, before any command is dispatched.</p>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ProjectionKeepAliveServiceTest {

    @Test public void foregroundIsRaisedWhileServiceIsCreated() {
        ServiceController<ProjectionKeepAliveService> controller =
                Robolectric.buildService(ProjectionKeepAliveService.class).create();
        ShadowService shadow = Shadows.shadowOf(controller.get());
        assertNotNull("startForeground must run during onCreate; waiting for onStartCommand misses "
                + "the 5 s deadline when a fresh presentation blocks the main thread",
                shadow.getLastForegroundNotification());
    }
}
