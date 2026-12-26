package dev.instrument.embracestudy;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.TextUtils;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;

public final class StudyActivity extends Activity {
    private StudyView preview;
    private Button mode;
    private Button playback;
    private Button replay;
    private Button source;
    private Button music;
    private Button traffic;
    private Button navigation;
    private Button netease;
    private TextView status;
    private MediaHub media;
    private NetEaseBridge neteaseBridge;
    private boolean useNetEase;
    private boolean resumed;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xff080a0c);
        status = text(R.string.study_status, 13);
        status.setId(R.id.study_status_text);
        // A long track title must not take height away from the instrument canvas.
        status.setSingleLine(true);
        status.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout heading = new LinearLayout(this);
        heading.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
        Button info = new Button(this);
        info.setText(R.string.car_info);
        info.setTextSize(12);
        info.setTextColor(Color.LTGRAY);
        info.setBackgroundColor(0xff272c31);
        info.setMinHeight(0);
        info.setMinimumHeight(0);
        int infoPadding = Math.round(4 * getResources().getDisplayMetrics().density);
        info.setPadding(infoPadding * 3, infoPadding, infoPadding * 3, infoPadding);
        info.setOnClickListener(v -> startActivity(new Intent(this, CarCompatibilityActivity.class)));
        heading.addView(info, new LinearLayout.LayoutParams(-2, -2));
        root.addView(heading);
        try {
            preview = new StudyView(this);
        } catch (IOException failure) {
            root.addView(text(R.string.study_footer, 16));
            setContentView(root);
            return;
        }
        if (state != null) {
            preview.setLyrics(state.getBoolean("lyrics"));
            preview.setPlaying(state.getBoolean("playing", true));
        }
        preview.setTrafficCountdown(TrafficLightCountdown.restore(
                state != null ? state.getInt("traffic_mode", 0) : getIntent().getIntExtra("traffic_mode", 0),
                state != null ? state.getLong("traffic_start", 0) : getIntent().getLongExtra("traffic_start", 0)));
        preview.setNavigationRoute(NavigationRoute.restore(
                state != null ? state.getInt("navigation_mode", 0) : getIntent().getIntExtra("navigation_mode", 0)));
        root.addView(preview, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout controls = new LinearLayout(this);
        mode = button(controls, R.string.lyrics);
        mode.setOnClickListener(v -> { preview.setLyrics(!preview.isLyrics()); updateButtons(); });
        playback = button(controls, R.string.pause);
        playback.setOnClickListener(v -> { preview.setPlaying(!preview.isPlaying()); updateButtons(); });
        replay = button(controls, R.string.replay);
        replay.setOnClickListener(v -> preview.replay());
        Button dual = button(controls, R.string.dual_screens);
        dual.setOnClickListener(view -> startActivity(new Intent(this, DualScreenActivity.class)
                .putExtra("connect_netease", useNetEase)
                .putExtra("traffic_mode", preview.trafficCountdown().mode.ordinal())
                .putExtra("traffic_start", preview.trafficCountdown().startedAt)
                .putExtra("navigation_mode", preview.navigationRoute().mode.ordinal())));
        traffic = button(controls, R.string.traffic_demo);
        traffic.setOnClickListener(view -> { preview.cycleTrafficCountdown(); updateButtons(); });
        root.addView(controls);
        LinearLayout mediaControls = new LinearLayout(this);
        source = button(mediaControls, R.string.media_reconnect);
        source.setOnClickListener(v -> {
            useNetEase = false;
            neteaseBridge.disconnect();
            media.reconnect();
            updateButtons();
        });
        netease = button(mediaControls, R.string.netease_connect);
        netease.setOnClickListener(v -> {
            if (useNetEase) {
                useNetEase = false;
                neteaseBridge.disconnect();
            } else connectNetEase();
            updateButtons();
        });
        navigation = button(mediaControls, R.string.navigation_demo);
        navigation.setOnClickListener(view -> { preview.cycleNavigationCapsule(); updateButtons(); });
        root.addView(mediaControls);
        root.addView(text(R.string.study_footer, 11));
        MediaHub.Listener mediaListener = (frame, message) -> {
            if (frame != null) preview.setPlaying(true);
            preview.setMedia(frame);
            status.setText(frame == null ? message + " | " + getString(R.string.study_status)
                    : getString(R.string.media_status, frame.title.isEmpty() ? message : frame.title));
            updateButtons();
        };
        media = new MediaHub(this, mediaListener);
        neteaseBridge = new NetEaseBridge(this, mediaListener);
        useNetEase = state != null ? state.getBoolean("netEase")
                : getIntent().getBooleanExtra("connect_netease", false);
        updateButtons();
        setContentView(root);
        if (getIntent().getBooleanExtra("open_dual_preview", false)) dual.performClick();
    }

    private TextView text(int resource, int size) {
        TextView view = new TextView(this);
        view.setText(resource);
        view.setTextColor(Color.LTGRAY);
        view.setTextSize(size);
        int pad = Math.round(10 * getResources().getDisplayMetrics().density);
        view.setPadding(pad, pad / 2, pad, pad / 2);
        return view;
    }

    private Button button(LinearLayout row, int resource) {
        Button button = new Button(this);
        button.setText(resource);
        row.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
        return button;
    }

    private void updateButtons() {
        mode.setText(preview.isLyrics() ? R.string.cover : R.string.lyrics);
        playback.setText(preview.isPlaying() ? R.string.pause : R.string.play);
        boolean connected = preview.mediaFrame() != null;
        playback.setEnabled(!connected);
        replay.setEnabled(!connected);
        source.setText(R.string.media_reconnect);
        netease.setText(useNetEase ? R.string.netease_disconnect : R.string.netease_connect);
        traffic.setText(preview.trafficButtonText());
        navigation.setText(preview.navigationButtonText());
    }

    public StudyView preview() { return preview; }
    void connectNetEase() {
        if (media != null) media.disconnect();
        useNetEase = true;
        if (resumed) neteaseBridge.connect();
        updateButtons();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (preview != null) preview.setActive(true);
        if (media != null && !useNetEase) media.connect();
        if (useNetEase && neteaseBridge != null) neteaseBridge.connect();
    }

    @Override
    protected void onPause() {
        resumed = false;
        if (media != null) media.disconnect();
        if (neteaseBridge != null) neteaseBridge.disconnect();
        if (preview != null) preview.setActive(false);
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        if (preview != null) {
            state.putBoolean("lyrics", preview.isLyrics());
            state.putBoolean("playing", preview.isPlaying());
            state.putBoolean("netEase", useNetEase);
            state.putInt("traffic_mode", preview.trafficCountdown().mode.ordinal());
            state.putLong("traffic_start", preview.trafficCountdown().startedAt);
            state.putInt("navigation_mode", preview.navigationRoute().mode.ordinal());
        }
        super.onSaveInstanceState(state);
    }

    @Override
    protected void onDestroy() {
        if (preview != null) preview.dispose();
        super.onDestroy();
    }
}
