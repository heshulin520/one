package dev.instrument.embracestudy;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ComponentName;
import android.media.MediaMetadata;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Public MediaBrowser probe only; never scans sessions or fabricates a song. */
final class NetEaseRuntimeProbe {
    private MediaBrowser browser;
    private MediaController controller;
    private String connection = "pending";
    private final CountDownLatch connected = new CountDownLatch(1);

    void run(Instrumentation instrumentation) {
        JSONObject report = new JSONObject();
        Bundle result = new Bundle();
        try {
            instrumentation.runOnMainSync(() -> {
                browser = new MediaBrowser(instrumentation.getTargetContext(),
                        new ComponentName("com.netease.cloudmusic.iot",
                                "com.netease.cloudmusic.service.AutomotiveService"),
                        new MediaBrowser.ConnectionCallback() {
                            @Override public void onConnected() {
                                try {
                                    controller = new MediaController(instrumentation.getTargetContext(),
                                            browser.getSessionToken());
                                    connection = "com.netease.cloudmusic.iot".equals(controller.getPackageName())
                                            ? "connected" : "unexpected_package";
                                } catch (RuntimeException failure) {
                                    connection = failure.getClass().getSimpleName();
                                } finally { connected.countDown(); }
                            }
                            @Override public void onConnectionFailed() {
                                connection = "failed";
                                connected.countDown();
                            }
                            @Override public void onConnectionSuspended() {
                                connection = "suspended";
                                connected.countDown();
                            }
                        }, null);
                try { browser.connect(); }
                catch (RuntimeException failure) {
                    connection = failure.getClass().getSimpleName();
                    connected.countDown();
                }
            });
            connected.await(30, TimeUnit.SECONDS);
            report.put("connection", connection);
            report.put("production_netease_bridge_implemented", true);
            report.put("probe_verifies_assistant_rendering", false);
            report.put("vehicle_connected", false);
            report.put("controls_sent", false);
            JSONArray samples = new JSONArray();
            for (int index = 0; index < 3; index++) {
                JSONObject[] snapshot = new JSONObject[1];
                instrumentation.runOnMainSync(() -> snapshot[0] = sample());
                samples.put(snapshot[0]);
                if (index < 2) SystemClock.sleep(5000);
            }
            report.put("samples", samples);
            // Connecting a dummy session is not evidence of song linkage.
            boolean song = false;
            for (int index = 0; index < samples.length(); index++) {
                JSONObject sample = samples.getJSONObject(index);
                song |= sample.optBoolean("has_song_metadata") && sample.optBoolean("playing");
            }
            report.put("playing_song_observed", song);
            File file = new File(instrumentation.getTargetContext().getFilesDir(),
                    "netease-media-probe.json");
            try (FileOutputStream output = new FileOutputStream(file)) {
                output.write(report.toString(2).getBytes(StandardCharsets.UTF_8));
            }
            result.putString("stream", "\nNetEase public browser observation recorded; connection="
                    + connection + ", playing_song_observed=" + song
                    + "; not a production assistant linkage pass\n");
            instrumentation.finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            result.putString("stream", "\nFAIL: NetEase probe: " + failure + "\n");
            instrumentation.finish(Activity.RESULT_CANCELED, result);
        } finally {
            instrumentation.runOnMainSync(() -> { if (browser != null) browser.disconnect(); });
        }
    }

    private JSONObject sample() {
        JSONObject sample = new JSONObject();
        try {
            sample.put("elapsed_realtime_ms", SystemClock.elapsedRealtime());
            sample.put("browser_connected", browser != null && browser.isConnected());
            if (browser != null && browser.isConnected()) sample.put("root", browser.getRoot());
            if (controller == null || !"connected".equals(connection)) return sample;
            MediaMetadata metadata = controller.getMetadata();
            PlaybackState state = controller.getPlaybackState();
            String title = metadata == null ? null : metadata.getString(MediaMetadata.METADATA_KEY_TITLE);
            String id = metadata == null ? null : metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
            long duration = metadata == null ? 0 : metadata.getLong(MediaMetadata.METADATA_KEY_DURATION);
            sample.put("title", title == null ? "" : title);
            sample.put("id", id == null ? "" : id);
            sample.put("duration_ms", duration);
            sample.put("has_song_metadata", title != null && !title.isEmpty() && duration > 0);
            sample.put("state", state == null ? -1 : state.getState());
            sample.put("playing", state != null && state.getState() == PlaybackState.STATE_PLAYING);
            sample.put("position_ms", state == null ? -1 : state.getPosition());
            sample.put("position_update_ms", state == null ? 0 : state.getLastPositionUpdateTime());
            sample.put("album_art_bitmap", metadata != null
                    && metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) != null);
            String artUri = metadata == null ? null : metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI);
            sample.put("album_art_uri_present", artUri != null && !artUri.isEmpty());
            String lyric = metadata == null ? null : metadata.getString("android.media.metadata.LYRIC");
            sample.put("lyrics_present", lyric != null && !lyric.isEmpty());
        } catch (Exception failure) {
            try { sample.put("error", failure.getClass().getSimpleName()); }
            catch (org.json.JSONException ignored) { /* Preserve the other observations. */ }
        }
        return sample;
    }
}
