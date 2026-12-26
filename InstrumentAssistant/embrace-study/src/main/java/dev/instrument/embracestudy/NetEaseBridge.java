package dev.instrument.embracestudy;

import android.content.ComponentName;
import android.content.Context;
import android.media.MediaMetadata;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;

/** Read-only, explicit public MediaBrowser connection; no notification access or private API. */
final class NetEaseBridge {
    private static final String PACKAGE = "com.netease.cloudmusic.iot";
    private final Context context;
    private final MediaHub.Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaBrowser browser;
    private MediaController controller;
    private MediaController.Callback callback;
    private MediaMetadata metadata;
    private int generation;
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (controller == null) return;
            publish();
            handler.postDelayed(this, 1000);
        }
    };
    private final Runnable timeout = this::timedOut;

    private void timedOut() {
        disconnect();
        listener.changed(null, context.getString(R.string.netease_failed));
    }

    NetEaseBridge(Context context, MediaHub.Listener listener) {
        this.context = context;
        this.listener = listener;
    }

    void connect() {
        if (browser != null) return;
        ComponentName service = new ComponentName(PACKAGE,
                "com.netease.cloudmusic.service.AutomotiveService");
        try {
            android.content.pm.ResolveInfo resolved = context.getPackageManager().resolveService(
                    new android.content.Intent().setComponent(service), 0);
            if (resolved == null || resolved.serviceInfo == null || !resolved.serviceInfo.exported) {
                listener.changed(null, context.getString(R.string.netease_failed));
                return;
            }
        } catch (RuntimeException unavailable) {
            listener.changed(null, context.getString(R.string.netease_failed));
            return;
        }
        int request = ++generation;
        listener.changed(null, context.getString(R.string.netease_connecting));
        browser = new MediaBrowser(context, service,
                new MediaBrowser.ConnectionCallback() {
                    @Override public void onConnected() {
                        if (request != generation || browser == null || !browser.isConnected()) return;
                        handler.removeCallbacks(timeout);
                        try {
                            controller = new MediaController(context, browser.getSessionToken());
                            if (!PACKAGE.equals(controller.getPackageName())) {
                                fail(request);
                                return;
                            }
                            metadata = controller.getMetadata();
                            callback = new MediaController.Callback() {
                                @Override public void onMetadataChanged(MediaMetadata value) {
                                    if (request != generation) return;
                                    metadata = value;
                                    publish();
                                }
                                @Override public void onPlaybackStateChanged(PlaybackState state) {
                                    if (request == generation) publish();
                                }
                                @Override public void onSessionDestroyed() { fail(request); }
                            };
                            controller.registerCallback(callback, handler);
                            poll.run();
                        } catch (RuntimeException failure) { fail(request); }
                    }
                    @Override public void onConnectionFailed() { fail(request); }
                    @Override public void onConnectionSuspended() { fail(request); }
                }, null);
        handler.postDelayed(timeout, 15000);
        try { browser.connect(); }
        catch (RuntimeException failure) { fail(request); }
    }

    private void fail(int request) {
        if (request != generation) return;
        disconnect();
        listener.changed(null, context.getString(R.string.netease_failed));
    }

    private void publish() {
        if (controller == null) return;
        try {
            // Tag the publishing package so shared rendering can recognise the source (e.g. the
            // previous/next cover strip only trusts queue artwork for NetEase, never history).
            MediaFrame frame = new MediaFrame(metadata, controller.getPlaybackState(), null,
                    PACKAGE, MediaSessionBridge.knownPlayer(PACKAGE));
            // An empty service token is not a song, and must not impersonate the demo.
            listener.changed(frame, context.getString(frame.title.isEmpty()
                    ? R.string.netease_waiting : R.string.netease_connected));
        } catch (RuntimeException failure) { fail(generation); }
    }

    void disconnect() {
        generation++;
        handler.removeCallbacks(poll);
        handler.removeCallbacks(timeout);
        if (controller != null && callback != null) controller.unregisterCallback(callback);
        controller = null;
        callback = null;
        metadata = null;
        if (browser != null) browser.disconnect();
        browser = null;
        listener.changed(null, context.getString(R.string.offline));
    }
}
