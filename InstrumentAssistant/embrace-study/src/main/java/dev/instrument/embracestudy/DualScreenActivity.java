package dev.instrument.embracestudy;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;

/** Two independent Android displays in the emulator, not two copies in one Canvas. */
public final class DualScreenActivity extends Activity implements SurfaceHolder.Callback {
    private StudyView primary;
    private ClusterSurface surface;
    private TextView track;
    private TextView outputStatus;
    private Button mode, playback, source, outputButton, traffic, navigation, netease;
    private MediaHub media;
    private NetEaseBridge neteaseBridge;
    private SimulatedClusterOutput output;
    private boolean resumed, enabled = true;
    private boolean useNetEase;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = column();
        root.addView(label(R.string.dual_header, 16));
        LinearLayout screens = new LinearLayout(this);
        LinearLayout main = column();
        main.addView(label(R.string.main_screen, 13));
        track = label(R.string.study_status, 12);
        track.setSingleLine(true);
        track.setEllipsize(TextUtils.TruncateAt.END);
        main.addView(track);
        try { primary = new StudyView(this); }
        catch (IOException failure) { root.addView(label(R.string.study_footer, 14)); setContentView(root); return; }
        if (state != null) {
            primary.setLyrics(state.getBoolean("lyrics"));
            primary.setPlaying(state.getBoolean("playing", true));
            enabled = state.getBoolean("output", true);
        }
        primary.setTrafficCountdown(TrafficLightCountdown.restore(
                state != null ? state.getInt("traffic_mode", 0) : getIntent().getIntExtra("traffic_mode", 0),
                state != null ? state.getLong("traffic_start", 0) : getIntent().getLongExtra("traffic_start", 0)));
        primary.setNavigationRoute(NavigationRoute.restore(
                state != null ? state.getInt("navigation_mode", 0) : getIntent().getIntExtra("navigation_mode", 0)));
        main.addView(primary, new LinearLayout.LayoutParams(-1, 0, 1));
        screens.addView(main, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout cluster = column();
        cluster.addView(label(R.string.secondary_screen, 13));
        outputStatus = label(R.string.cluster_waiting, 12);
        outputStatus.setSingleLine(true);
        outputStatus.setEllipsize(TextUtils.TruncateAt.END);
        cluster.addView(outputStatus);
        FrameLayout surfaceFrame = new FrameLayout(this);
        surfaceFrame.setBackgroundColor(Color.BLACK);
        surface = new ClusterSurface();
        surface.getHolder().setFixedSize(1920, 720);
        surface.getHolder().addCallback(this);
        surfaceFrame.addView(surface, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        cluster.addView(surfaceFrame, new LinearLayout.LayoutParams(-1, 0, 1));
        screens.addView(cluster, new LinearLayout.LayoutParams(0, -1, 1));
        root.addView(screens, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout controls = new LinearLayout(this);
        mode = button(controls, R.string.lyrics, () -> { primary.setLyrics(!primary.isLyrics()); sync(); });
        playback = button(controls, R.string.pause, () -> { primary.setPlaying(!primary.isPlaying()); sync(); });
        button(controls, R.string.replay, () -> {
            if (primary.mediaFrame() == null) { primary.replay(); output.replay(); }
        });
        outputButton = button(controls, R.string.stop_simulation, () -> {
            enabled = !enabled;
            if (enabled) startOutput(); else output.stop();
            update();
        });
        traffic = button(controls, R.string.traffic_demo, this::cycleTrafficCountdown);
        root.addView(controls);
        LinearLayout mediaControls = new LinearLayout(this);
        source = button(mediaControls, R.string.media_reconnect, () -> {
            useNetEase = false;
            neteaseBridge.disconnect();
            media.reconnect();
            update();
        });
        netease = button(mediaControls, R.string.netease_connect, () -> {
            if (useNetEase) {
                useNetEase = false;
                neteaseBridge.disconnect();
            } else connectNetEase();
            update();
        });
        button(mediaControls, R.string.return_preview, this::finish);
        navigation = button(mediaControls, R.string.navigation_demo, this::cycleNavigationCapsule);
        root.addView(mediaControls);
        root.addView(label(R.string.dual_footer, 11));
        output = new SimulatedClusterOutput(this, this::update);
        MediaHub.Listener mediaListener = (frame, message) -> {
            if (frame != null) primary.setPlaying(true);
            primary.setMedia(frame);
            track.setText(frame == null ? message + " | " + getString(R.string.study_status)
                    : getString(R.string.media_status, frame.title.isEmpty() ? message : frame.title));
            sync();
        };
        media = new MediaHub(this, mediaListener);
        neteaseBridge = new NetEaseBridge(this, mediaListener);
        useNetEase = state != null ? state.getBoolean("netEase")
                : getIntent().getBooleanExtra("connect_netease", false);
        update();
        setContentView(root);
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setBackgroundColor(0xff080a0c);
        return view;
    }
    private TextView label(int resource, int size) {
        TextView view = new TextView(this);
        view.setText(resource);
        view.setTextSize(size);
        view.setTextColor(0xffc4c9cf);
        view.setPadding(10, 5, 10, 5);
        return view;
    }
    private Button button(LinearLayout row, int resource, Runnable action) {
        Button button = new Button(this);
        button.setText(resource);
        button.setOnClickListener(view -> action.run());
        row.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
        return button;
    }
    private void sync() {
        output.sync(primary);
        update();
    }
    private void update() {
        if (primary == null || output == null) return;
        mode.setText(primary.isLyrics() ? R.string.cover : R.string.lyrics);
        boolean connected = primary.mediaFrame() != null;
        playback.setEnabled(!connected);
        playback.setText(primary.isPlaying() ? R.string.pause : R.string.play);
        source.setText(R.string.media_reconnect);
        netease.setText(useNetEase ? R.string.netease_disconnect : R.string.netease_connect);
        outputButton.setText(enabled ? R.string.stop_simulation : R.string.start_simulation);
        traffic.setText(primary.trafficButtonText());
        navigation.setText(primary.navigationButtonText());
        outputStatus.setText(output.message());
    }
    private void startOutput() {
        if (resumed && enabled && output != null) output.start(surface.getHolder().getSurface(), primary);
    }
    @Override public void surfaceCreated(SurfaceHolder holder) { startOutput(); }
    @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) { startOutput(); }
    @Override public void surfaceDestroyed(SurfaceHolder holder) { if (output != null) output.stop(); }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (primary != null) primary.setActive(true);
        startOutput();
        if (media != null && !useNetEase) media.connect();
        if (useNetEase && neteaseBridge != null) neteaseBridge.connect();
    }
    @Override protected void onPause() {
        resumed = false;
        if (output != null) output.stop();
        if (media != null) media.disconnect();
        if (neteaseBridge != null) neteaseBridge.disconnect();
        if (primary != null) primary.setActive(false);
        super.onPause();
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        if (primary != null) {
            state.putBoolean("lyrics", primary.isLyrics());
            state.putBoolean("playing", primary.isPlaying());
            state.putBoolean("netEase", useNetEase);
            state.putBoolean("output", enabled);
            state.putInt("traffic_mode", primary.trafficCountdown().mode.ordinal());
            state.putLong("traffic_start", primary.trafficCountdown().startedAt);
            state.putInt("navigation_mode", primary.navigationRoute().mode.ordinal());
        }
        super.onSaveInstanceState(state);
    }
    @Override protected void onDestroy() {
        if (output != null) output.close();
        if (primary != null) primary.dispose();
        super.onDestroy();
    }

    StudyView primary() { return primary; }
    SimulatedClusterOutput output() { return output; }
    Surface clusterSurface() { return surface.getHolder().getSurface(); }
    void connectNetEase() {
        if (media != null) media.disconnect();
        useNetEase = true;
        if (resumed) neteaseBridge.connect();
        update();
    }
    void setLyrics(boolean lyrics) { primary.setLyrics(lyrics); sync(); }
    void cycleTrafficCountdown() { primary.cycleTrafficCountdown(); sync(); }
    void cycleNavigationCapsule() { primary.cycleNavigationCapsule(); sync(); }
    void stopSimulation() { enabled = false; output.stop(); update(); }
    void startSimulation() { enabled = true; startOutput(); update(); }

    private final class ClusterSurface extends SurfaceView {
        ClusterSurface() { super(DualScreenActivity.this); }
        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            int height = MeasureSpec.getSize(heightSpec);
            float scale = Math.min(width / 1920f, height / 720f);
            setMeasuredDimension(Math.round(1920 * scale), Math.round(720 * scale));
        }
    }
}
