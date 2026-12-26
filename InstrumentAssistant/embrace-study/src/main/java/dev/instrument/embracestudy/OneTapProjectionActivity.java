package dev.instrument.embracestudy;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.io.IOException;

/**
 * One-tap parked projection. The home entry opens this page, which asks for the parking
 * confirmation immediately, starts the chosen channel with the already verified full-width
 * geometry, and hosts the live cover/lyric switch plus the navigation-card position controls
 * (steering cue + traffic light) and DIM diagnosis on the same page. No channel radios,
 * experiment matrix, fixture injection or second-window simulation: those were debug-only and
 * never matched what the head unit actually accepts.
 *
 * <p>The whole page lives inside a ScrollView. The controls are appended after the live status
 * block; on a 720-high head-unit display the status block alone can push them below the fold,
 * which made the driver report them as "gone" again. Scrolling guarantees every control stays
 * reachable regardless of status length or screen height.</p>
 *
 * <p>The window and guard live in {@link ProjectionSession}, not in this Activity, so leaving the
 * page does not tear down a running projection.</p>
 */
public final class OneTapProjectionActivity extends Activity {
    static final int TARGET_DISPLAY = 2;
    /** Mode extra values; both channels share this page, confirmation and geometry. */
    static final String EXTRA_PROJECTION_MODE =
            "dev.instrument.embracestudy.extra.PROJECTION_MODE";
    static final String MODE_XIAOBA_DIM = "xiaoba_dim";
    static final String MODE_DIRECT = "direct";
    static final String MODE_LIGHT = "light";
    /** Delay after launching 领航 before bringing the projection page back to the front. */
    private static final long PILOT_RETURN_DELAY_MS = 900;
    private final Handler main = new Handler(Looper.getMainLooper());
    private ParkedProjectionOutput output;
    private TextView status;
    private Button stop;
    private Button lyricsToggle;
    private TextView navigationPosition;
    private SeekBar navigationX, navigationY;
    private LinearLayout simulationPanel;
    private StudyView simulation;
    private MediaHub simulationMusic;
    private MediaFrame simulationHubFrame;
    private AlertDialog confirmation;
    /** Keeps the simulator preview's corner weather fresh while this page is resumed. */
    private static final long WEATHER_TICK_MS = 10 * 60 * 1000L;
    private final Runnable weatherTick = new Runnable() {
        @Override public void run() {
            refreshWeather();
            main.postDelayed(this, WEATHER_TICK_MS);
        }
    };
    private boolean resumed;
    private String mode = MODE_XIAOBA_DIM;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        // Default to the Xiaoba DIM full chain; the home page passes an explicit mode extra.
        String requested = getIntent() == null ? null
                : getIntent().getStringExtra(EXTRA_PROJECTION_MODE);
        if (MODE_DIRECT.equals(requested) || MODE_LIGHT.equals(requested)
                || MODE_XIAOBA_DIM.equals(requested)) {
            mode = requested;
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xff000000);
        int pad = Math.round(16f * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText(getString(R.string.one_tap_title, modeLabel()));
        title.setTextSize(22);
        title.setTextColor(0xffe0e0e0);
        root.addView(title);

        TextView notice = new TextView(this);
        notice.setText(getString(R.string.one_tap_notice, modeNotice()));
        notice.setTextSize(13);
        notice.setTextColor(0xffb0b0b0);
        root.addView(notice);

        status = new TextView(this);
        status.setId(R.id.one_tap_status);
        status.setText(R.string.projection_idle);
        status.setTextSize(15);
        status.setTextColor(Color.LTGRAY);
        status.setPadding(0, Math.round(12f * getResources().getDisplayMetrics().density), 0, 0);
        root.addView(status);

        // Simulator-only preview of the projection instrument. It renders the exact projection
        // recipe (opaque backdrop, 1920x720 canvas at y=40, GAUGE_OUTSIDE bold M ticks) so the
        // driver can inspect the projection style on a device without Display 2 (BlueStacks/AVD).
        // It never starts, stops or redirects a projection and never claims screen 2 succeeded.
        simulationPanel = new LinearLayout(this);
        simulationPanel.setOrientation(LinearLayout.VERTICAL);
        simulationPanel.addView(heading(R.string.one_tap_simulation_heading));
        TextView simulationNotice = new TextView(this);
        simulationNotice.setText(R.string.one_tap_simulation_notice);
        simulationNotice.setTextSize(12);
        simulationNotice.setTextColor(0xff9a9a9a);
        simulationPanel.addView(simulationNotice);
        simulation = createSimulationView(pad);
        if (simulation != null) {
            android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
            int previewWidth = Math.max(1, metrics.widthPixels - pad * 2);
            int previewHeight = Math.max(1, Math.round(previewWidth * 3f / 8f));
            simulationPanel.addView(simulation, new LinearLayout.LayoutParams(-1, previewHeight));
        }
        root.addView(simulationPanel);
        // The simulator preview mirrors the live projection's read-only media path: QQ Music,
        // NetEase Cloud Music, Salt Player / 椒盐音乐 and Luna Music / 汽水音乐 only. The local
        // test player is never bound here — every song test must use a real player app.
        simulationMusic = new MediaHub(this, (frame, message) -> {
            simulationHubFrame = frame;
            publishSimulationMedia();
        });

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        Button diagnostic = new Button(this);
        diagnostic.setId(R.id.one_tap_dim_diagnostic);
        diagnostic.setText(R.string.one_tap_dim_diagnostic);
        diagnostic.setOnClickListener(v -> startActivity(
                new Intent(this, DataConnectionActivity.class)
                        .putExtra(DataConnectionActivity.EXTRA_DIM_DIAGNOSTIC, true)));
        controls.addView(diagnostic, new LinearLayout.LayoutParams(0, -2, 1));
        stop = new Button(this);
        stop.setId(R.id.one_tap_stop);
        stop.setText(R.string.projection_stop);
        stop.setOnClickListener(v -> {
            if (output != null) output.stop();
            update();
        });
        controls.addView(stop, new LinearLayout.LayoutParams(0, -2, 1));
        Button back = new Button(this);
        back.setText(R.string.car_info_back);
        back.setOnClickListener(v -> finish());
        controls.addView(back, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(controls);

        // v0.6.144: the driver asked the cover/lyric switch, the traffic-light position and the
        // instrument (navigation-card) position controls back on the projection page itself —
        // without reintroducing the config submenu. All three act on the live theme window through
        // the existing ParkedProjectionOutput API, so a change is one redraw: no re-projection, no
        // re-claim of the DIM input. They are safe to touch before projecting, too: the position is
        // persisted and the chosen cover/lyric mode is remembered for the next start().
        root.addView(heading(R.string.one_tap_display_heading));
        lyricsToggle = new Button(this);
        lyricsToggle.setId(R.id.one_tap_lyrics_toggle);
        lyricsToggle.setOnClickListener(v -> toggleCoverAndLyrics());
        root.addView(lyricsToggle, new LinearLayout.LayoutParams(-1, -2));

        root.addView(heading(R.string.projection_navigation_position_heading));
        navigationPosition = new TextView(this);
        navigationPosition.setId(R.id.one_tap_navigation_position);
        navigationPosition.setTextSize(13);
        navigationPosition.setTextColor(0xff9a9a9a);
        root.addView(navigationPosition);

        navigationX = navigationSlider(NavigationCardPlacement.MAX_X,
                R.id.navigation_position_x, true);
        navigationY = navigationSlider(NavigationCardPlacement.MAX_Y,
                R.id.navigation_position_y, false);
        root.addView(navigationX);
        root.addView(navigationY);

        LinearLayout moves = new LinearLayout(this);
        navigationButton(moves, R.string.projection_navigation_left, R.id.navigation_position_left,
                () -> moveNavigation(-20, 0));
        navigationButton(moves, R.string.projection_navigation_up, R.id.navigation_position_up,
                () -> moveNavigation(0, -20));
        navigationButton(moves, R.string.projection_navigation_down, R.id.navigation_position_down,
                () -> moveNavigation(0, 20));
        navigationButton(moves, R.string.projection_navigation_right, R.id.navigation_position_right,
                () -> moveNavigation(20, 0));
        root.addView(moves, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout reset = new LinearLayout(this);
        navigationButton(reset, R.string.projection_navigation_reset, R.id.navigation_position_reset,
                () -> {
                    if (output != null) output.setNavigationCardPlacement(NavigationCardPlacement.DEFAULT);
                    refreshNavigationControls();
                });
        root.addView(reset, new LinearLayout.LayoutParams(-1, -2));

        TextView trafficNotice = new TextView(this);
        trafficNotice.setText(R.string.one_tap_traffic_notice);
        trafficNotice.setTextSize(12);
        trafficNotice.setTextColor(0xff9a9a9a);
        trafficNotice.setPadding(0, Math.round(8f * getResources().getDisplayMetrics().density), 0, 0);
        root.addView(trafficNotice);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(0xff000000);
        scroll.addView(root, new ScrollView.LayoutParams(-1, -2));
        setContentView(scroll);
        output = ProjectionSession.get(this).output;
        ProjectionSession.get(this).setChanged(this::update);
        try {
            // Idempotent; a cold start should not race the first DIM connect.
            DimActivationBridge.prewarm(this);
        } catch (RuntimeException | LinkageError ignored) {
            // Prewarm is an optimisation. The real activation reports its own failure.
        }
        update();
        refreshNavigationControls();
        updateLyricsToggle();
    }

    private TextView heading(int resource) {
        TextView view = new TextView(this);
        view.setText(resource);
        view.setTextSize(15);
        view.setTextColor(0xffd6d6d6);
        view.setPadding(0, Math.round(14f * getResources().getDisplayMetrics().density), 0, 0);
        return view;
    }

    /**
     * Builds the simulator preview with the same StudyView call sequence as the real parked
     * projection (opaque fill, 1920x720 design anchor at y=40, parked fit off, inset 1, the
     * calibrated GAUGE_OUTSIDE geometry). Only the pixel scale differs: the page is narrower
     * than Display 2, so the fixed anchor is scaled with the canvas.
     */
    private StudyView createSimulationView(int pad) {
        try {
            StudyView view = new StudyView(this);
            view.setId(R.id.one_tap_simulation_preview);
            view.setParkedPreview();
            view.setOpaqueFill(true);
            view.setParkedFit(false);
            view.setParkedContentInset(1f);
            view.setParkedGaugeMode(StudyScene.GAUGE_OUTSIDE);
            int width = Math.max(1, getResources().getDisplayMetrics().widthPixels - pad * 2);
            int height = Math.max(1, Math.round(width * 3f / 8f));
            float scale = width / 1920f;
            view.setContentBox(0, Math.round(40f * scale), width, height);
            return view;
        } catch (IOException | RuntimeException failure) {
            return null;
        }
    }

    /** Keeps the simulator preview on the same cover/lyrics and navigation-card state as output. */
    private void syncSimulation() {
        if (simulation == null) return;
        boolean show = output == null || !output.isActive();
        if (simulationPanel != null)
            simulationPanel.setVisibility(show ? View.VISIBLE : View.GONE);
        simulation.setActive(show && resumed);
        boolean lyrics = output != null && output.isLyricsTarget();
        if (simulation.isLyrics() != lyrics) simulation.setLyrics(lyrics);
        simulation.setNavigationCardPlacement(output != null
                ? output.navigationCardPlacement() : NavigationCardPlacement.load(this));
        publishSimulationMedia();
    }

    /** Only the read-only real-player media path feeds the simulator preview. */
    private void publishSimulationMedia() {
        if (simulation == null || simulationPanel == null
                || simulationPanel.getVisibility() != View.VISIBLE) return;
        simulation.setParkedMedia(simulationHubFrame);
    }

    /** Cover / lyrics switch on the live window; remembered for the next start when idle. */
    private void toggleCoverAndLyrics() {
        if (output == null) return;
        // Flip the remembered target, not the live window state: with no projection (or during a
        // window rebuild) isLyricsLive() is always false, which made the button one-way to lyrics.
        boolean lyrics = !output.isLyricsTarget();
        boolean live = output.setLyricsLive(lyrics);
        updateLyricsToggle();
        if (status != null) {
            status.setText(live
                    ? getString(lyrics ? R.string.projection_lyrics_live_lyrics
                            : R.string.projection_lyrics_live_cover)
                    : getString(R.string.projection_lyrics_selection_only));
        } else {
            update();
        }
    }

    private void updateLyricsToggle() {
        if (lyricsToggle == null) return;
        boolean lyrics = output != null && output.isLyricsTarget();
        lyricsToggle.setText(lyrics ? R.string.projection_lyrics_to_cover
                : R.string.projection_lyrics_to_lyrics);
        // Keep the switch usable without a live window so the simulator preview and the next
        // start both reflect the chosen target (v0.6.156 made the selection persistent).
        lyricsToggle.setEnabled(output != null);
        syncSimulation();
    }

    private void moveNavigation(int dx, int dy) {
        if (output == null) return;
        NavigationCardPlacement current = output.navigationCardPlacement();
        output.setNavigationCardPlacement(current.move(dx, dy));
        refreshNavigationControls();
    }

    private SeekBar navigationSlider(int max, int id, boolean horizontal) {
        SeekBar slider = new SeekBar(this);
        slider.setId(id);
        slider.setMax(max);
        slider.setContentDescription(getString(horizontal ? R.string.projection_navigation_x
                : R.string.projection_navigation_y));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                if (!fromUser || output == null) return;
                NavigationCardPlacement current = output.navigationCardPlacement();
                output.setNavigationCardPlacement(new NavigationCardPlacement(
                        horizontal ? value : current.x, horizontal ? current.y : value), false);
                refreshNavigationLabel();
                syncSimulation();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                if (output != null) output.setNavigationCardPlacement(output.navigationCardPlacement());
                refreshNavigationControls();
            }
        });
        return slider;
    }

    private void navigationButton(LinearLayout row, int resource, int id, Runnable action) {
        Button button = new Button(this);
        button.setId(id);
        button.setText(resource);
        button.setOnClickListener(v -> action.run());
        row.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void refreshNavigationControls() {
        if (output == null) return;
        NavigationCardPlacement placement = output.navigationCardPlacement();
        if (navigationX != null && !navigationX.isPressed()) navigationX.setProgress(placement.x);
        if (navigationY != null && !navigationY.isPressed()) navigationY.setProgress(placement.y);
        refreshNavigationLabel();
    }

    private void refreshNavigationLabel() {
        if (navigationPosition == null || output == null) return;
        NavigationCardPlacement placement = output.navigationCardPlacement();
        navigationPosition.setText(getString(R.string.one_tap_navigation_position,
                placement.x, placement.y));
        syncSimulation();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        ProjectionSession.get(this).setChanged(this::update);
        if (simulationMusic != null) simulationMusic.connect();
        syncSimulation();
        refreshWeather();
        main.removeCallbacks(weatherTick);
        main.postDelayed(weatherTick, WEATHER_TICK_MS);
        if (output.isActive()) {
            update();
            return;
        }
        // Driver decision 2026-12-25 (v0.6.177): no parked-confirmation dialog; the chosen channel starts
        // immediately on entry, still bounded by the Display 2 check and the physical guard.
        startProjection();
    }

    /** Pushes the cached weather into the simulator preview and refreshes it in the background. */
    private void refreshWeather() {
        if (simulation == null) return;
        simulation.setWeather(WeatherBridge.cached(this));
        WeatherBridge.refreshIfStale(this, () -> {
            if (simulation != null) simulation.setWeather(WeatherBridge.cached(this));
        });
    }

    private String modeLabel() {
        if (MODE_DIRECT.equals(mode)) return getString(R.string.one_tap_title_direct);
        if (MODE_LIGHT.equals(mode)) return getString(R.string.one_tap_title_light);
        return getString(R.string.one_tap_title_xiaoba_dim);
    }

    private String modeNotice() {
        if (MODE_DIRECT.equals(mode)) return getString(R.string.one_tap_notice_direct);
        if (MODE_LIGHT.equals(mode)) return getString(R.string.one_tap_notice_light);
        return getString(R.string.one_tap_notice_xiaoba_dim);
    }

    private String modeConfirm() {
        if (MODE_DIRECT.equals(mode)) return getString(R.string.one_tap_confirm_direct);
        if (MODE_LIGHT.equals(mode)) return getString(R.string.one_tap_confirm_light);
        return getString(R.string.one_tap_confirm_xiaoba_dim);
    }

    /** Map the page mode to the activation chain used by the output. */
    int activationMode() {
        if (MODE_DIRECT.equals(mode)) return ParkedProjectionOutput.MODE_CLASSIC_DIRECT;
        if (MODE_LIGHT.equals(mode)) return ParkedProjectionOutput.MODE_DIM_LIGHT;
        return ParkedProjectionOutput.MODE_OFFICIAL_DIM;
    }

    /** Fixed, vehicle-verified recipe: display 2, full-width cover + lyrics, reference data on.
     *  Only the activation chain differs: classic Presentation direct vs Xiaoba DIM full. */
    void startProjection() {
        if (!resumed || isFinishing()) return;
        boolean screenTwo = false;
        for (Display display : output.candidates())
            if (display.isValid() && display.getDisplayId() == TARGET_DISPLAY) screenTwo = true;
        if (!screenTwo) {
            status.setText(R.string.projection_screen2_unavailable);
            return;
        }
        output.stop();
        output.setActivationMode(activationMode());
        output.setGuardLive(true);
        output.setOpaqueBackdrop(true);
        output.setContentInset(1f);
        // Driver decision 2026-12-24: keep the calibrated GAUGE_OUTSIDE gauge placement
        // untouched (the bold v0.6.153 M ticks are painted on that exact geometry). Do not
        // switch to GAUGE_CLASSIC here: it maps shellGeometry to INSET and shifts the dials.
        output.setParkedGaugeMode(StudyScene.GAUGE_OUTSIDE);
        // Raise the keep-alive first, then yield one main-thread turn so startForeground() is in
        // place before presentation creation can block the main thread.
        ProjectionSession.get(this).keepAlive();
        main.post(() -> {
            if (!resumed || isFinishing()) {
                ProjectionSession.get(this).dropKeepAlive();
                return;
            }
            boolean started;
            try {
                // Carry the driver's remembered cover/lyric choice into the new window; a hard-coded
                // true here used to override a "cover" pick made before projecting.
                started = output.start(TARGET_DISPLAY, true, true, true,
                        output.isLyricsTarget(), false, true, true, false);
            } catch (RuntimeException | LinkageError failure) {
                started = false;
                status.setText(getString(R.string.projection_failed, TARGET_DISPLAY,
                        failure.getClass().getSimpleName(),
                        String.valueOf(failure.getMessage())));
            }
            if (!started) {
                ProjectionSession.get(this).dropKeepAlive();
            } else {
                linkPilot();
            }
            update();
        });
    }

    /**
     * One-entry linkage with the installed 红绿灯领航 app: the driver only starts the projection
     * here, and 领航 is brought up alongside it when installed and its automatic linkage switch is
     * on. 领航 stays a separate app (closed native SDK, no exported data interface); nothing of its
     * traffic-light data is read, changed or bypassed.
     */
    private void linkPilot() {
        if (!PilotLink.autoStartEnabled(this) || !PilotLink.open(this)) return;
        // 领航's launcher page is the only public entry that also starts its floating window.
        // Return to the projection page shortly after, so the driver lands back on the projection
        // controls while 领航 keeps running behind with its floating window.
        main.postDelayed(() -> {
            if (isFinishing() || isDestroyed() || !output.isActive()) return;
            Intent back = new Intent(this, OneTapProjectionActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP
                            | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            try {
                startActivity(back);
            } catch (RuntimeException ignored) {
                // Background-start restriction (newer Android): 领航 stays in front; projection
                // and its guard keep running regardless of which page is visible.
            }
        }, PILOT_RETURN_DELAY_MS);
    }

    private void update() {
        if (status == null || output == null) return;
        status.setText(output.message()
                + (output.dataStatus().isEmpty() ? "" : "\n" + output.dataStatus())
                + (output.mediaStatus().isEmpty() ? "" : "\n" + output.mediaStatus()));
        stop.setEnabled(output.isActive());
        updateLyricsToggle();
        syncSimulation();
    }

    ParkedProjectionOutput output() { return output; }
    AlertDialog confirmation() { return confirmation; }
    String statusText() { return status.getText().toString(); }

    @Override protected void onPause() {
        resumed = false;
        main.removeCallbacks(weatherTick);
        if (simulationMusic != null) simulationMusic.disconnect();
        if (simulation != null) simulation.setActive(false);
        if (confirmation != null) {
            confirmation.dismiss();
            confirmation = null;
        }
        ProjectionSession.get(this).setChanged(null);
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (simulation != null) simulation.dispose();
        ProjectionSession.get(this).setChanged(null);
        super.onDestroy();
    }
}
