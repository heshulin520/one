package dev.instrument.embracestudy;

import android.content.Context;

/**
 * Process-wide projection session.
 *
 * <p>The projection window belongs to the session, not to the control Activity. Backgrounding the
 * Activity (Home / recent apps / another app on top) must not dismiss the dashboard window, so the
 * {@link ParkedProjectionOutput} instance is held here with an application context and survives
 * Activity pause/destroy. A foreground service ({@link ProjectionKeepAliveService}) keeps the
 * process alive while a session is showing.</p>
 */
final class ProjectionSession {
    private static ProjectionSession instance;

    private final Context application;
    final ParkedProjectionOutput output;
    private Runnable changed = () -> { };
    private boolean keepAlive;

    private ProjectionSession(Context application) {
        this.application = application;
        output = new ParkedProjectionOutput(application, this::onOutputChanged);
    }

    static synchronized ProjectionSession get(Context context) {
        if (instance == null) instance = new ProjectionSession(context.getApplicationContext());
        return instance;
    }

    /** Rebinds the status callback to the currently resumed control Activity. */
    void setChanged(Runnable listener) { changed = listener == null ? () -> { } : listener; }

    /**
     * Raises the foreground keep-alive.
     *
     * <p>Deliberately not gated on the window already being up. Creating a fresh presentation on a
     * slow or virtual display can hold the main thread for longer than the platform's 5 s deadline,
     * and a service whose {@code onCreate} never gets dispatched takes the whole process down with
     * {@code RemoteServiceException}. Starting it first means the notification is already in place
     * before the display work begins.</p>
     */
    void keepAlive() {
        if (keepAlive) return;
        keepAlive = true;
        ProjectionKeepAliveService.start(application);
    }

    /** Releases the keep-alive after a refused start, so no orphan notification is left behind. */
    void dropKeepAlive() {
        if (!keepAlive) return;
        keepAlive = false;
        ProjectionKeepAliveService.stop(application);
    }

    private void onOutputChanged() {
        // Only a torn-down session ends the keep-alive. "Not active yet" is transient while the
        // window is being raised and must not cancel the service that was just started.
        if (keepAlive && output.isClosed()) {
            keepAlive = false;
            ProjectionKeepAliveService.stop(application);
        }
        changed.run();
    }

    boolean isShowing() { return output.isShowing(); }
    boolean isKeepAlive() { return keepAlive; }

    /** Test hook: drops the process-wide instance so display fixtures stay isolated. */
    static synchronized void resetForTest() {
        if (instance != null) {
            instance.keepAlive = false;
            instance.output.close();
            ProjectionKeepAliveService.stop(instance.application);
            instance = null;
        }
    }
}
