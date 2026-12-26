package dev.instrument.embracestudy;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.provider.Settings;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Display;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Spinner;
import android.widget.ArrayAdapter;
import android.widget.SeekBar;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import dev.instrument.diagnostics.DiagnosticFiles;
import dev.instrument.diagnostics.ReportIdentity;

public final class ParkedProjectionActivity extends Activity implements DisplayManager.DisplayListener {
    public static final String EXTRA_TARGET_DISPLAY =
            "dev.instrument.embracestudy.extra.TARGET_DISPLAY";
    public static final String EXTRA_QUICK_CONNECT_TEST =
            "dev.instrument.embracestudy.extra.QUICK_CONNECT_TEST";
    /**
     * Skips the parked confirmation dialog. Only meaningful together with
     * {@link #EXTRA_TARGET_DISPLAY}: whoever runs the command is the one asserting the car is
     * parked, so this does not remove the safety precondition, it just moves the confirmation
     * from a tap to the shell invocation.
     */
    public static final String EXTRA_AUTO_CONFIRM =
            "dev.instrument.embracestudy.extra.AUTO_CONFIRM";
    /**
     * Switches cover / lyrics once the page is resumed. The on-screen button is the normal way, but
     * the head unit's ScrollView makes a scripted tap unreliable (a tap that lands between two rows
     * is silently absorbed), so the same action is reachable from a shell for verification:
     * {@code am start ... --ez ...extra.LYRICS_TOGGLE true}.
     */
    public static final String EXTRA_LYRICS_TOGGLE =
            "dev.instrument.embracestudy.extra.LYRICS_TOGGLE";
    /**
     * Test-only opt-in for a scripted song test: connects the signature-protected test player
     * directly into the projected theme, bypassing the generic media-session path that deliberately
     * ignores that package. It never appears in the UI and has no effect unless explicitly passed
     * by a shell command, so vehicle behaviour is unchanged.
     */
    private final Handler main = new Handler(Looper.getMainLooper());
    private ParkedProjectionOutput output;
    private TextView status;
    private LinearLayout targets;
    private Button direct;
    private Button stop;
    private DisplayManager manager;
    private AlertDialog confirmation;
    private boolean resumed;
    private TextView coordinates;
    private Spinner contentMode, windowRoute, gaugeMode;
    private android.widget.RadioGroup displayMode;
    private android.widget.RadioButton lightRadio, classicRadio, officialRadio;
    private android.widget.CheckBox referenceData;
    private android.widget.CheckBox protocolControl;
    private android.widget.CheckBox hudModeControl;
    private OneOsHudModeBridge hudModeBridge;
    private TextView navigationPosition;
    private SeekBar navigationX, navigationY;
    private Button lyricsToggle;
    private Button lyricsQuickToggle;
    private int directTarget = -1;
    private boolean directPending;
    private boolean quickRequested;
    private Button quickShare;
    private DimActivationBridge quickProbe;
    private DimBinderProbe quickDimBinder;
    private OneOsBindProbe quickOneOs;
    private JSONObject quickDiagnostic;
    private int quickGeneration;
    private String quickSavedPath = "";
    private ProjectionExperiment experiment;
    private boolean experimentRequested;
    private int experimentStageMs = ProjectionExperiment.DEFAULT_STAGE_MS;
    private final ExecutorService quickFiles = Executors.newSingleThreadExecutor();
    private final java.util.List<Button> adjustments = new java.util.ArrayList<>();
    /** Screen toggle (instrument vs default state) + default-choice persistence. */
    private Button screenToggle;
    private TextView screenState;
    private android.widget.CheckBox guardToggle;
    private android.widget.CheckBox autoRestoreToggle;
    private android.widget.CheckBox opaqueToggle;
    private static final String SWITCH_PREFS = "projection_screen_switch_v1";
    private static final String SWITCH_KEY_MODE = "screen_mode_instrument";
    private static final String SWITCH_KEY_GUARD = "guard_enabled";
    private static final String SWITCH_KEY_RESTORE = "auto_restore_instrument";
    private static final String SWITCH_KEY_OPAQUE = "opaque_backdrop_v2";

    /** Remembers an explicit opt-out of the read-only vehicle signals toggle. */
    private static final String REFERENCE_PREFS = "projection_reference_toggle_v1";
    private static final String REFERENCE_KEY = "reference_enabled";
    /**
     * Remembers the content mode (cover / lyrics / fitted variants). A hardcoded lyric default on
     * every page entry made the selector useless: whatever the driver picked was forgotten as soon
     * as the page was reopened, so the panel always came back on lyrics.
     */
    private static final String CONTENT_PREFS = "projection_content_mode_v1";
    private static final String CONTENT_KEY = "content_mode";

    /**
     * Remembers the activation channel. The cluster only renders a presentation while its
     * navigation mode is active: the light path (only {@code setPresentationToDimSwitch}) depended
     * on the stock map navigating to keep the picture visible, and lost it when the map exited.
     * The default is now the full DIM chain, which claims the navigation source and switches the
     * cluster navigation mode itself; its guard restores that mode when a map exits. An explicit
     * choice is remembered; the v2 key is intentionally abandoned so an earlier "light" selection
     * cannot keep the projection tied to the map after this upgrade.
     */
    private static final String MODE_PREFS = "projection_activation_mode_v3";
    private static final String MODE_KEY = "activation_mode";

    /**
     * One-shot channel override: {@code classic}, {@code official} or {@code light}.
     *
     * <p>Exists for scripted verification and for hosts that do not ship the ECARX DIM classes (a
     * plain Android emulator), where every DIM attempt fails by construction and the standard
     * Presentation is the only channel that can put pixels on the second display.</p>
     */
    public static final String EXTRA_ACTIVATION_MODE =
            "dev.instrument.embracestudy.extra.ACTIVATION_MODE";

    private int forcedActivationMode() {
        Intent intent = getIntent();
        String raw = intent == null ? null : intent.getStringExtra(EXTRA_ACTIVATION_MODE);
        if (raw == null) return -1;
        switch (raw) {
            case "classic": return ParkedProjectionOutput.MODE_CLASSIC_DIRECT;
            case "official": return ParkedProjectionOutput.MODE_OFFICIAL_DIM;
            case "light": return ParkedProjectionOutput.MODE_DIM_LIGHT;
            default: return -1;
        }
    }

    private int rememberedActivationMode() {
        // An explicit channel given by the caller wins over the remembered one, so a host without
        // the ECARX DIM classes (emulator, bench rig) can ask for the standard Presentation instead
        // of failing every DIM attempt. The override is not persisted: the page's own radio stays
        // the long-lived choice on the vehicle.
        int forced = forcedActivationMode();
        if (forced >= 0) return forced;
        int stored = getSharedPreferences(MODE_PREFS, MODE_PRIVATE)
                .getInt(MODE_KEY, ParkedProjectionOutput.MODE_OFFICIAL_DIM);
        return stored == ParkedProjectionOutput.MODE_CLASSIC_DIRECT
                || stored == ParkedProjectionOutput.MODE_OFFICIAL_DIM
                || stored == ParkedProjectionOutput.MODE_DIM_LIGHT
                ? stored : ParkedProjectionOutput.MODE_OFFICIAL_DIM;
    }

    private void rememberActivationMode(int mode) {
        getSharedPreferences(MODE_PREFS, MODE_PRIVATE).edit()
                .putInt(MODE_KEY, mode)
                .apply();
    }

    /**
     * Read-only vehicle signals default to <b>on</b>: without them the tachometer stays at
     * "-- 转速未连接" and both fuel cards read 暂无数据, which is how every reinstall looked.
     * An explicit opt-out is still honoured, which is why the value is persisted rather than
     * forced on every launch.
     */
    private boolean referenceToggleRemembered() {
        return getSharedPreferences(REFERENCE_PREFS, MODE_PRIVATE).getBoolean(REFERENCE_KEY, true);
    }

    private void rememberReferenceToggle(boolean checked) {
        getSharedPreferences(REFERENCE_PREFS, MODE_PRIVATE).edit()
                .putBoolean(REFERENCE_KEY, checked).apply();
    }

    private int rememberedContentMode() {
        int stored = getSharedPreferences(CONTENT_PREFS, MODE_PRIVATE)
                .getInt(CONTENT_KEY, CONTENT_MODE_VERIFIED_LYRICS);
        int count = getResources().getStringArray(R.array.projection_content_modes).length;
        return stored >= 0 && stored < count ? stored : CONTENT_MODE_VERIFIED_LYRICS;
    }

    private void rememberContentMode(int mode) {
        getSharedPreferences(CONTENT_PREFS, MODE_PRIVATE).edit()
                .putInt(CONTENT_KEY, mode).apply();
    }

    // ── 仪表切屏持久化 ──────────────────────────────────────────────────
    /** True when the persisted screen mode is "instrument" (embrace owns the cluster). */
    private boolean screenModeInstrument() {
        return getSharedPreferences(SWITCH_PREFS, MODE_PRIVATE)
                .getBoolean(SWITCH_KEY_MODE, false);
    }

    private void rememberScreenMode(boolean instrument) {
        getSharedPreferences(SWITCH_PREFS, MODE_PRIVATE).edit()
                .putBoolean(SWITCH_KEY_MODE, instrument).apply();
    }

    /** Guard preference; "force keep the dashboard" defaults to on, per the map-conflict report. */
    private boolean guardRemembered() {
        return getSharedPreferences(SWITCH_PREFS, MODE_PRIVATE)
                .getBoolean(SWITCH_KEY_GUARD, true);
    }

    private void rememberGuard(boolean enabled) {
        getSharedPreferences(SWITCH_PREFS, MODE_PRIVATE).edit()
                .putBoolean(SWITCH_KEY_GUARD, enabled).apply();
    }

    private boolean autoRestoreRemembered() {
        return getSharedPreferences(SWITCH_PREFS, MODE_PRIVATE)
                .getBoolean(SWITCH_KEY_RESTORE, false);
    }

    private void rememberAutoRestore(boolean enabled) {
        getSharedPreferences(SWITCH_PREFS, MODE_PRIVATE).edit()
                .putBoolean(SWITCH_KEY_RESTORE, enabled).apply();
    }

    /**
     * Opaque backdrop preference; defaults to on because the vehicle showed a transparent window
     * letting the running AMap canvas through, i.e. "navigation and the dashboard share one screen".
     * The key carries a v2 suffix on purpose: builds before 0.6.60 stored "off" while the fill was
     * being wiped by the scene's canvas clear, so that stale value would silently disable the fix.
     */
    private boolean opaqueRemembered() {
        // Solid picture only (2026-12-15): the projection must never be translucent. Ignore any
        // persisted "off" value from the old toggle so an upgrade cannot restore a see-through
        // window that lets the navigation map shine through the cluster.
        return true;
    }

    private void rememberOpaque(boolean enabled) {
        getSharedPreferences(SWITCH_PREFS, MODE_PRIVATE).edit()
                .putBoolean(SWITCH_KEY_OPAQUE, enabled).apply();
    }

    /**
     * One tap: instrument state (project + guard) ⇄ default state (release the cluster).
     *
     * <p>Switching to the instrument state is an explicit user tap on a page whose whole purpose
     * is the parked projection, so it carries the same parked assertion as the confirmed dialog
     * path. Switching back stops the projection entirely, which is exactly "hand the dashboard
     * back when I do not need the instrument".</p>
     */
    private void toggleScreenMode() {
        if (output == null) return;
        if (screenModeInstrument()) {
            rememberScreenMode(false);
            output.stop();
            status.setText(R.string.projection_switch_state_default);
        } else {
            if (!hasDisplay(output.candidates(), 2)) {
                status.setText(R.string.projection_screen2_unavailable);
                return;
            }
            rememberScreenMode(true);
            startClassic(2);
        }
        updateScreenControls();
    }

    private void updateScreenControls() {
        if (screenToggle == null || output == null) return;
        boolean instrument = screenModeInstrument();
        screenToggle.setText(instrument
                ? R.string.projection_switch_to_default
                : R.string.projection_switch_to_instrument);
        screenState.setText(instrument
                ? R.string.projection_switch_state_instrument
                : R.string.projection_switch_state_default);
        guardToggle.setEnabled(output.isActive());
        guardToggle.setChecked(guardRemembered());
        if (opaqueToggle != null) {
            // Always checked and read-only: the projection window is a solid picture.
            opaqueToggle.setChecked(true);
            opaqueToggle.setEnabled(false);
        }
    }

    /**
     * v2: the car-tuned offsets (dx -70, dy -20) are now folded into {@code EmbraceGeometry.OUTSIDE}
     * itself, so the saved deltas must start from zero — reusing v1 would apply the same -70 / -20
     * a second time and push the scale past where the driver put it. This key only holds the
     * driver's *additional* tweaks from here on.
     */
    private static final String TUNE_PREFS = "gauge_tuning_v2";
    private float tuneDx, tuneDy, tuneSpan, tuneDepth, tuneSize;
    private TextView tuneSummary;

    private void tuneRow(LinearLayout body, int labelRes, int slot, float step) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView name = label(labelRes, 13);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        Button minus = new Button(this);
        minus.setText("-" + (int) step);
        minus.setOnClickListener(v -> nudgeTune(slot, -step));
        row.addView(minus);
        Button plus = new Button(this);
        plus.setText("+" + (int) step);
        plus.setOnClickListener(v -> nudgeTune(slot, step));
        row.addView(plus);
        body.addView(row);
    }

    private void nudgeTune(int slot, float delta) {
        if (slot == 0) tuneDx += delta;
        else if (slot == 1) tuneDy += delta;
        else if (slot == 2) tuneSpan += delta;
        else if (slot == 3) tuneDepth += delta;
        else tuneSize += delta;
        persistTune();
        applyTune();
    }

    private void applyTune() {
        if (output != null) output.setParkedGaugeTuning(tuneDx, tuneDy, tuneSpan, tuneDepth, tuneSize);
        if (tuneSummary != null) {
            tuneSummary.setText(getString(R.string.projection_tune_summary,
                    tuneDx, tuneDy, tuneSpan, tuneDepth, tuneSize));
        }
    }

    private void persistTune() {
        getSharedPreferences(TUNE_PREFS, MODE_PRIVATE).edit()
                .putFloat("tune_dx", tuneDx).putFloat("tune_dy", tuneDy)
                .putFloat("tune_span", tuneSpan).putFloat("tune_depth", tuneDepth)
                .putFloat("tune_size", tuneSize).apply();
    }

    private void loadTune() {
        android.content.SharedPreferences prefs = getSharedPreferences(TUNE_PREFS, MODE_PRIVATE);
        tuneDx = prefs.getFloat("tune_dx", 0f);
        tuneDy = prefs.getFloat("tune_dy", 0f);
        tuneSpan = prefs.getFloat("tune_span", 0f);
        tuneDepth = prefs.getFloat("tune_depth", 0f);
        tuneSize = prefs.getFloat("tune_size", 0f);
        applyTune();
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        // Idempotent: Application.onCreate already prewarms, but a cold start that goes straight to
        // this page (AUTO_DIRECT / home button) should not race the first DIM connect.
        DimActivationBridge.prewarm(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xff080a0c);
        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);
        root.addView(label(R.string.projection_heading, 20));
        directTarget = getIntent().getIntExtra(EXTRA_TARGET_DISPLAY, -1);
        quickRequested = getIntent().getBooleanExtra(EXTRA_QUICK_CONNECT_TEST, false);
        directPending = directTarget > 0;
        experimentRequested = getIntent().getBooleanExtra(ProjectionExperiment.EXTRA_EXPERIMENT, false);
        experimentStageMs = getIntent().getIntExtra(ProjectionExperiment.EXTRA_STAGE_MS,
                ProjectionExperiment.DEFAULT_STAGE_MS);
        direct = new Button(this);
        direct.setText(quickRequested
                ? R.string.projection_quick_screen2 : R.string.projection_direct_screen2);
        direct.setOnClickListener(v -> {
            if (quickRequested) confirmQuick(2);
            else confirm(2);
        });
        root.addView(direct);
        // Cover / lyric switch pinned above the scroll area. The identical button further down the
        // page was effectively unreachable on the head unit: the status block and the projection
        // options push it past the first screen, and the page scrolls poorly, so the feature read
        // as "cover and lyrics cannot be switched".
        LinearLayout contentRow = new LinearLayout(this);
        contentRow.setOrientation(LinearLayout.HORIZONTAL);
        contentRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        contentRow.addView(label(R.string.projection_content_quick_heading, 15),
                new LinearLayout.LayoutParams(0, -2, 3));
        lyricsQuickToggle = new Button(this);
        lyricsQuickToggle.setId(R.id.projection_lyrics_quick);
        lyricsQuickToggle.setOnClickListener(v -> toggleCoverAndLyrics());
        contentRow.addView(lyricsQuickToggle, new LinearLayout.LayoutParams(0, -2, 7));
        root.addView(contentRow);
        updateLyricsToggle();
        status = label(R.string.projection_idle, 16);
        root.addView(status);
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        // ── 仪表切屏：仪表态 ↔ 默认态，一键切换 ─────────────────────────────
        // 仪表态 = 投屏开启 + guard 强制保留（防止高德抢占）；默认态 = 投屏关闭，
        // 仪表恢复原厂/高德画面。状态与默认选择都持久化。
        body.addView(label(R.string.projection_switch_heading, 17));
        body.addView(label(R.string.projection_switch_notice, 13));
        screenToggle = new Button(this);
        screenToggle.setId(R.id.projection_screen_toggle);
        screenToggle.setOnClickListener(v -> toggleScreenMode());
        body.addView(screenToggle);
        screenState = new TextView(this);
        screenState.setTextSize(14);
        screenState.setTextColor(Color.LTGRAY);
        body.addView(screenState);
        guardToggle = new android.widget.CheckBox(this);
        guardToggle.setId(R.id.projection_guard_toggle);
        guardToggle.setText(R.string.projection_switch_guard_toggle);
        guardToggle.setTextColor(Color.LTGRAY);
        guardToggle.setChecked(guardRemembered());
        guardToggle.setOnCheckedChangeListener((button, checked) -> {
            rememberGuard(checked);
            output.setGuardLive(checked);
        });
        body.addView(guardToggle);
        opaqueToggle = new android.widget.CheckBox(this);
        opaqueToggle.setId(R.id.projection_opaque_toggle);
        opaqueToggle.setText(R.string.projection_switch_opaque_toggle);
        opaqueToggle.setTextColor(Color.LTGRAY);
        // Solid picture only (2026-12-15): the projection is always an opaque, full-screen
        // image. The checkbox is shown as a read-only confirmation and cannot be unchecked,
        // so there is no UI path that lets the map or the desktop shine through again.
        opaqueToggle.setChecked(true);
        opaqueToggle.setEnabled(false);
        if (output != null) output.setOpaqueBackdrop(true);
        body.addView(opaqueToggle);
        autoRestoreToggle = new android.widget.CheckBox(this);
        autoRestoreToggle.setId(R.id.projection_auto_restore_toggle);
        autoRestoreToggle.setText(R.string.projection_switch_default_restore);
        autoRestoreToggle.setTextColor(Color.LTGRAY);
        autoRestoreToggle.setChecked(autoRestoreRemembered());
        autoRestoreToggle.setOnCheckedChangeListener((button, checked) -> rememberAutoRestore(checked));
        body.addView(autoRestoreToggle);
        // ───────────────────────────────────────────────────────────────────
        body.addView(label(R.string.projection_notice, 14));
        body.addView(label(R.string.projection_mode_heading, 15));
        body.addView(label(R.string.projection_mode_notice, 13));
        displayMode = new android.widget.RadioGroup(this);
        displayMode.setOrientation(LinearLayout.VERTICAL);
        lightRadio = new android.widget.RadioButton(this);
        lightRadio.setId(R.id.projection_mode_dim_light);
        lightRadio.setText(R.string.projection_mode_dim_light);
        lightRadio.setTextColor(Color.LTGRAY);
        officialRadio = new android.widget.RadioButton(this);
        officialRadio.setId(R.id.projection_mode_official);
        officialRadio.setText(R.string.projection_mode_official);
        officialRadio.setTextColor(Color.LTGRAY);
        classicRadio = new android.widget.RadioButton(this);
        classicRadio.setId(R.id.projection_mode_classic);
        classicRadio.setText(R.string.projection_mode_classic);
        classicRadio.setTextColor(Color.LTGRAY);
        // Full DIM first and default: it claims the navigation source and switches the cluster
        // navigation mode itself, so projection no longer depends on the stock map navigating to
        // keep the dashboard visible. The light path remains selectable for coexistence with a
        // running map, but it alone cannot put the picture on the cluster without the map's own
        // navigation session. Both cold-start entries resolve their channel from this selection.
        displayMode.addView(officialRadio);
        displayMode.addView(lightRadio);
        displayMode.addView(classicRadio);
        int remembered = rememberedActivationMode();
        lightRadio.setChecked(remembered == ParkedProjectionOutput.MODE_DIM_LIGHT);
        officialRadio.setChecked(remembered == ParkedProjectionOutput.MODE_OFFICIAL_DIM);
        classicRadio.setChecked(remembered == ParkedProjectionOutput.MODE_CLASSIC_DIRECT);
        displayMode.setOnCheckedChangeListener((group, checkedId) -> rememberActivationMode(
                checkedId == R.id.projection_mode_classic
                        ? ParkedProjectionOutput.MODE_CLASSIC_DIRECT
                        : checkedId == R.id.projection_mode_official
                                ? ParkedProjectionOutput.MODE_OFFICIAL_DIM
                                : ParkedProjectionOutput.MODE_DIM_LIGHT));
        body.addView(displayMode);
        // Channel-matrix experiment and its button were removed (v0.6.136): the four-channel
        // rotation was a lab diagnostic that never matched what the head unit accepts and left a
        // submenu in front of the one-tap projection. The method remains internal for scripted
        // evidence only and is no longer reachable from any UI.
        body.addView(label(R.string.projection_content_heading, 15));
        contentMode = selector(body, R.array.projection_content_modes);
        contentMode.setId(R.id.projection_content_mode);
        // Index 5 is the same verified 1920x720 full-width recipe as index 4 plus the lyric band:
        // without it lyrics_requested stayed false in every vehicle report, so the player's lyric
        // line never reached the instrument and the block looked like "no lyrics at all".
        // The choice is now remembered, and the button right below switches cover <-> lyrics on the
        // running window, because a content mode that can only be picked before projecting reads as
        // "stuck on lyrics".
        contentMode.setSelection(rememberedContentMode());
        contentMode.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent,
                    android.view.View view, int position, long id) {
                rememberContentMode(position);
                updateLyricsToggle();
            }

            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });
        lyricsToggle = new Button(this);
        lyricsToggle.setId(R.id.projection_lyrics_toggle);
        body.addView(lyricsToggle);
        lyricsToggle.setOnClickListener(v -> toggleCoverAndLyrics());
        // The physical dashboard still paints its own rings and numbers under our window, so the
        // default shell hugs the bezel and skips the duplicate readouts.
        body.addView(label(R.string.projection_gauge_mode_heading, 15));
        gaugeMode = selector(body, R.array.projection_gauge_modes);
        gaugeMode.setId(R.id.projection_gauge_mode);
        // Default to the outside-scale layout: the centre-band mode hides every reconstructed
        // tick and number, which is why a fresh install looked like the whole tachometer vanished.
        gaugeMode.setSelection(1);
        // Scale tuning panel: the operator watches the real cluster and nudges the scale until it
        // sits right, then the collected values get baked into the defaults. This replaces the
        // rebuild-install-guess loop that made every adjustment cost a full deploy.
        body.addView(label(R.string.projection_tune_heading, 15));
        tuneSummary = new TextView(this);
        tuneSummary.setTextSize(13);
        tuneSummary.setTextColor(Color.LTGRAY);
        body.addView(tuneSummary);
        tuneRow(body, R.string.projection_tune_dx, 0, 10);
        tuneRow(body, R.string.projection_tune_dy, 1, 10);
        tuneRow(body, R.string.projection_tune_span, 2, 20);
        tuneRow(body, R.string.projection_tune_depth, 3, 2);
        tuneRow(body, R.string.projection_tune_size, 4, 4);
        Button resetTune = new Button(this);
        resetTune.setText(R.string.projection_tune_reset);
        resetTune.setOnClickListener(v -> {
            tuneDx = tuneDy = tuneSpan = tuneDepth = tuneSize = 0f;
            persistTune();
            applyTune();
        });
        body.addView(resetTune);
        loadTune();
        windowRoute = selector(body, R.array.projection_window_routes);
        referenceData = new android.widget.CheckBox(this);
        referenceData.setText(R.string.projection_reference_toggle);
        referenceData.setTextColor(Color.LTGRAY);
        // Vehicle signals are read-only here, and the tachometer cannot be reconstructed without
        // them: leaving this unchecked by default is exactly why every reinstall came up with a
        // dead RPM needle. Default to on, then remember an explicit opt-out.
        referenceData.setId(R.id.projection_reference_toggle);
        referenceData.setChecked(referenceToggleRemembered());
        referenceData.setOnCheckedChangeListener((button, checked) -> rememberReferenceToggle(checked));
        body.addView(referenceData);
        protocolControl = new android.widget.CheckBox(this);
        protocolControl.setText(R.string.projection_protocol_toggle);
        protocolControl.setTextColor(Color.LTGRAY);
        protocolControl.setChecked(false);
        body.addView(protocolControl);
        hudModeControl = new android.widget.CheckBox(this);
        hudModeControl.setId(R.id.projection_hud_mode_toggle);
        hudModeControl.setText(R.string.projection_hud_mode_toggle);
        hudModeControl.setTextColor(Color.LTGRAY);
        hudModeControl.setChecked(false);
        body.addView(hudModeControl);
        navigationControls(body);
        Button authorize = new Button(this);
        authorize.setText(R.string.projection_overlay_authorize);
        authorize.setOnClickListener(v -> {
            output.stop();
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (RuntimeException unavailable) {
                status.setText(R.string.projection_overlay_settings_unavailable);
            }
        });
        body.addView(authorize);
        Button upright = new Button(this);
        upright.setId(R.id.projection_upright_fix);
        upright.setText(R.string.projection_upright_fix);
        upright.setOnClickListener(v -> {
            if (!ScreenUprightGuard.canWrite(this)) {
                if (!ScreenUprightGuard.openSettings(this)) {
                    status.setText(R.string.projection_upright_unavailable);
                } else {
                    status.setText(R.string.projection_upright_grant);
                }
                return;
            }
            try {
                ScreenUprightGuard.enforce(this);
                status.setText(ScreenUprightGuard.isUpright(this)
                        ? R.string.projection_upright_done : R.string.projection_upright_grant);
            } catch (RuntimeException rejected) {
                status.setText(R.string.projection_upright_grant);
            }
        });
        body.addView(upright);
        Button mediaAccess = new Button(this);
        mediaAccess.setId(R.id.projection_media_access);
        mediaAccess.setText(R.string.media_access_button);
        mediaAccess.setOnClickListener(v -> {
            LocalLyrics.requestStorageAccess(this);
            if (MediaAccess.enabled(this)) {
                status.setText(R.string.media_access_granted);
            } else if (MediaAccess.openSettings(this)) {
                status.setText(R.string.media_access_opened);
            } else {
                status.setText(R.string.media_access_unavailable);
            }
        });
        body.addView(mediaAccess);
        Button spectrumAccess = new Button(this);
        spectrumAccess.setId(R.id.projection_spectrum_permission);
        spectrumAccess.setText(R.string.projection_spectrum_permission);
        spectrumAccess.setOnClickListener(v -> {
            if (AudioSpectrumSource.get().permissionGranted()) {
                AudioSpectrumSource.get().setActive(true);
                status.setText(AudioSpectrumSource.get().status());
            } else {
                AudioSpectrumSource.get().requestPermission(this);
                status.setText(R.string.projection_spectrum_requesting);
            }
        });
        body.addView(spectrumAccess);
        Button mediaDiagnose = new Button(this);
        mediaDiagnose.setId(R.id.projection_media_diagnostics);
        mediaDiagnose.setText(R.string.projection_media_diagnostics_button);
        mediaDiagnose.setOnClickListener(v -> showMediaDiagnostics());
        body.addView(mediaDiagnose);
        targets = new LinearLayout(this);
        targets.setOrientation(LinearLayout.VERTICAL);
        coordinates = label(R.string.projection_position_idle, 14);
        body.addView(coordinates);
        LinearLayout presets = new LinearLayout(this);
        adjustButton(presets, R.string.projection_top, () -> output.preset(0));
        adjustButton(presets, R.string.projection_upper720, () -> output.preset(1));
        adjustButton(presets, R.string.projection_full_center, () -> output.preset(2));
        body.addView(presets);
        LinearLayout moves = new LinearLayout(this);
        adjustButton(moves, R.string.projection_left, () -> output.move(-40, 0));
        adjustButton(moves, R.string.projection_up, () -> output.move(0, -40));
        adjustButton(moves, R.string.projection_down, () -> output.move(0, 40));
        adjustButton(moves, R.string.projection_right, () -> output.move(40, 0));
        body.addView(moves);
        LinearLayout results = new LinearLayout(this);
        adjustButton(results, R.string.projection_visible, () -> output.visualResult(true));
        adjustButton(results, R.string.projection_clipped, () -> output.visualResult(false));
        Button data = new Button(this);
        data.setText(R.string.projection_joint);
        data.setOnClickListener(v -> {
            output.stop();
            startActivity(new Intent(this, DataConnectionActivity.class));
        });
        results.addView(data, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(results);
        body.addView(targets);
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout controls = new LinearLayout(this);
        Button refresh = new Button(this);
        refresh.setText(R.string.projection_refresh);
        refresh.setOnClickListener(v -> refreshDisplays());
        controls.addView(refresh, new LinearLayout.LayoutParams(0, -2, 1));
        stop = new Button(this);
        stop.setText(R.string.projection_stop);
        stop.setOnClickListener(v -> output.stop());
        controls.addView(stop, new LinearLayout.LayoutParams(0, -2, 1));
        Button back = new Button(this);
        back.setText(R.string.car_info_back);
        back.setOnClickListener(v -> finish());
        controls.addView(back, new LinearLayout.LayoutParams(0, -2, 1));
        quickShare = new Button(this);
        quickShare.setId(R.id.projection_quick_share);
        quickShare.setText(R.string.projection_quick_share);
        quickShare.setEnabled(false);
        quickShare.setOnClickListener(v -> shareQuickDiagnostic());
        controls.addView(quickShare, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(controls);
        // The output lives in a process-wide session, not in this Activity, so backgrounding the
        // control page (Home / recents / another app) keeps the dashboard window on screen.
        ProjectionSession session = ProjectionSession.get(this);
        output = session.output;
        session.setChanged(this::update);
        manager = getSystemService(DisplayManager.class);
        if (manager != null) manager.registerDisplayListener(this, new Handler(Looper.getMainLooper()));
        setContentView(root);
        refreshDisplays();
        update();
    }

    private Spinner selector(LinearLayout root, int choices) {
        Spinner spinner = new Spinner(this);
        ArrayAdapter<CharSequence> adapter = ArrayAdapter.createFromResource(this, choices,
                android.R.layout.simple_spinner_item);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        root.addView(spinner);
        return spinner;
    }

    private TextView label(int resource, int size) {
        TextView view = new TextView(this);
        view.setText(resource);
        view.setTextSize(size);
        view.setTextColor(Color.LTGRAY);
        view.setPadding(0, 8, 0, 8);
        return view;
    }

    private void navigationControls(LinearLayout body) {
        body.addView(label(R.string.projection_navigation_position_heading, 17));
        body.addView(label(R.string.projection_navigation_position_notice, 13));
        navigationPosition = label(R.string.projection_navigation_position_heading, 14);
        body.addView(navigationPosition);
        body.addView(label(R.string.projection_navigation_x, 13));
        navigationX = navigationSlider(body, NavigationCardPlacement.MAX_X, R.id.navigation_position_x, true);
        body.addView(label(R.string.projection_navigation_y, 13));
        navigationY = navigationSlider(body, NavigationCardPlacement.MAX_Y, R.id.navigation_position_y, false);
        LinearLayout moves = new LinearLayout(this);
        navigationButton(moves, R.string.projection_navigation_left, R.id.navigation_position_left,
                () -> output.setNavigationCardPlacement(output.navigationCardPlacement().move(-20, 0)));
        navigationButton(moves, R.string.projection_navigation_up, R.id.navigation_position_up,
                () -> output.setNavigationCardPlacement(output.navigationCardPlacement().move(0, -20)));
        navigationButton(moves, R.string.projection_navigation_down, R.id.navigation_position_down,
                () -> output.setNavigationCardPlacement(output.navigationCardPlacement().move(0, 20)));
        navigationButton(moves, R.string.projection_navigation_right, R.id.navigation_position_right,
                () -> output.setNavigationCardPlacement(output.navigationCardPlacement().move(20, 0)));
        body.addView(moves);
        LinearLayout reset = new LinearLayout(this);
        navigationButton(reset, R.string.projection_navigation_reset, R.id.navigation_position_reset,
                () -> output.setNavigationCardPlacement(NavigationCardPlacement.DEFAULT));
        body.addView(reset);
    }

    private SeekBar navigationSlider(LinearLayout body, int max, int id, boolean horizontal) {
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
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                if (output != null) output.setNavigationCardPlacement(output.navigationCardPlacement());
            }
        });
        body.addView(slider);
        return slider;
    }

    private void navigationButton(LinearLayout row, int resource, int id, Runnable action) {
        Button button = new Button(this);
        button.setId(id);
        button.setText(resource);
        button.setOnClickListener(v -> action.run());
        row.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void adjustButton(LinearLayout row, int resource, Runnable action) {
        Button button = new Button(this);
        button.setText(resource);
        button.setOnClickListener(v -> action.run());
        adjustments.add(button);
        row.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
    }

    void refreshDisplays() {
        targets.removeAllViews();
        Display[] displays = output.candidates();
        direct.setEnabled(hasDisplay(displays, 2));
        if (displays.length == 0) targets.addView(label(R.string.projection_no_display, 16));
        for (Display display : displays) {
            DisplayMetrics metrics = new DisplayMetrics();
            display.getRealMetrics(metrics);
            Button target = new Button(this);
            target.setText(getString(R.string.projection_target, display.getDisplayId(),
                    metrics.widthPixels, metrics.heightPixels));
            int id = display.getDisplayId();
            target.setOnClickListener(v -> confirm(id));
            targets.addView(target, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    int selectedActivationMode() {
        // Full DIM is the default: it owns the cluster navigation mode so projection does not
        // depend on a running map, and its guard restores that mode if the map exits.
        if (classicRadio != null && classicRadio.isChecked())
            return ParkedProjectionOutput.MODE_CLASSIC_DIRECT;
        if (lightRadio != null && lightRadio.isChecked())
            return ParkedProjectionOutput.MODE_DIM_LIGHT;
        return ParkedProjectionOutput.MODE_OFFICIAL_DIM;
    }

    /** Index 4 is the full-width 1920x720 / y=40 / no-inset geometry the vehicle confirmed. */
    static final int CONTENT_MODE_VERIFIED = 4;
    /** Identical 1920x720 window and geometry, plus the lyric band. */
    static final int CONTENT_MODE_VERIFIED_LYRICS = 5;
    /** Index 8 keeps that exact window but narrows the drawn theme to 88% to free the side gauges. */
    static final int CONTENT_MODE_CENTRED_NARROW = 8;
    static final float CENTRED_NARROW_INSET = 0.88f;

    int selectedContentMode() {
        return contentMode == null ? rememberedContentMode() : contentMode.getSelectedItemPosition();
    }

    /** Modes that draw the lyric band: 3 (1440 lyrics), 5 (full lyrics), 7 (fitted lyrics). */
    static boolean isLyricsMode(int mode) {
        return mode == 3 || mode == CONTENT_MODE_VERIFIED_LYRICS || mode == 7;
    }

    /**
     * What the running window is showing right now. Falls back to the selector while nothing is
     * projected, so the toggle still reads correctly before the first projection.
     */
    boolean lyricsRequested() {
        if (output != null && output.themeView() != null) return output.isLyricsLive();
        return isLyricsMode(selectedContentMode());
    }

    /**
     * Cover / lyric switch. With a projection running this only asks the live theme view to
     * transition — the window, the DIM hand-over and the navigation source are untouched, so it
     * cannot disturb the map. Without a projection it just moves the selector, and the next start
     * picks the choice up.
     */
    void toggleCoverAndLyrics() {
        boolean lyrics = !lyricsRequested();
        int mode = lyrics ? CONTENT_MODE_VERIFIED_LYRICS : CONTENT_MODE_VERIFIED;
        if (contentMode != null) contentMode.setSelection(mode);
        rememberContentMode(mode);
        boolean live = output != null && output.setLyricsLive(lyrics);
        updateLyricsToggle();
        if (status != null) {
            status.setText(live
                    ? getString(lyrics ? R.string.projection_lyrics_live_lyrics
                            : R.string.projection_lyrics_live_cover)
                    : getString(R.string.projection_lyrics_selection_only));
        }
    }

    private void updateLyricsToggle() {
        int text = lyricsRequested()
                ? R.string.projection_lyrics_to_cover : R.string.projection_lyrics_to_lyrics;
        if (lyricsToggle != null) lyricsToggle.setText(text);
        if (lyricsQuickToggle != null) lyricsQuickToggle.setText(text);
    }

    /**
     * Prints what the OS actually handed the generic media path: every enumerated session with its
     * playback state, plus the one that was attached. "QQ Music is not recognised" is answered
     * either by a session that is missing here (the player never published one, or the head unit
     * hides it) or by a session that is present but lost the arbitration.
     */
    void showMediaDiagnostics() {
        if (output == null || status == null) return;
        JSONObject report = output.mediaDiagnostics();
        JSONObject path = report.optJSONObject("session_path");
        JSONArray seen = path == null ? null : path.optJSONArray("sessions_seen");
        StringBuilder text = new StringBuilder(getString(R.string.projection_media_diagnostics,
                String.valueOf(report.optBoolean("generic_access_granted")),
                path == null ? "" : path.optString("selected_package"),
                path == null ? "" : path.optString("last_failure")));
        if (seen == null || seen.length() == 0) {
            text.append("\n· ").append(getString(R.string.projection_media_diagnostics_empty));
        } else {
            for (int i = 0; i < seen.length(); i++) text.append("\n· ").append(seen.optString(i));
        }
        status.setText(text.toString());
    }

    /**
     * The narrowed mode reuses the verified full-width window (mode 4 parameters) and only changes
     * the content inset, so it must never be routed through the "fitted/avoid" (>=6) parameters.
     */
    private static int effectiveStartMode(int mode) {
        return mode == CONTENT_MODE_CENTRED_NARROW ? CONTENT_MODE_VERIFIED : mode;
    }

    /**
     * Spinner order is "centre band / outside scale / classic / off" while the scene constants keep
     * classic at 0 for backwards compatibility, so the mapping is explicit instead of relying on the
     * index.
     */
    int selectedGaugeMode() {
        if (gaugeMode == null) return StudyScene.GAUGE_OUTSIDE;
        switch (gaugeMode.getSelectedItemPosition()) {
            case 0: return StudyScene.GAUGE_EDGE;
            case 2: return StudyScene.GAUGE_CLASSIC;
            case 3: return StudyScene.GAUGE_OFF;
            default: return StudyScene.GAUGE_OUTSIDE;
        }
    }

    private void applyContentInset(int mode) {
        output.setContentInset(mode == CONTENT_MODE_CENTRED_NARROW ? CENTRED_NARROW_INSET : 1f);
    }

    /**
     * Explicitly breaks the previous read-only boundary. It binds the oneOS API service and asks the
     * head unit which service ids it exposes ({@code IServiceManager.getService(int)}), then writes
     * the display-mode integer to the endpoint whose descriptor names a HUD/display service. The
     * service map comes from the device at runtime, so no OEM SDK class has to be bundled and no
     * transaction code is guessed from a decompiled build. Only runs after the user ticked the
     * option and a parked projection was already submitted.
     */
    void writeHudDisplayMode() {
        if (hudModeBridge != null) hudModeBridge.close();
        OneOsHudModeBridge bridge = new OneOsHudModeBridge(this);
        hudModeBridge = bridge;
        bridge.setListener(evidence -> {
            try {
                evidence.put("outcome", "oneos_hud_mode_write");
            } catch (JSONException ignored) { }
            AssistantEvidence.projection(this, evidence);
            String accepted = evidence.optString("write_code_accepted", "");
            String failure = evidence.optString("failure", "");
            if (!accepted.isEmpty()) {
                status.setText(getString(R.string.projection_hud_mode_accepted, accepted,
                        evidence.optInt("mode_value", -1)));
            } else if (!failure.isEmpty()) {
                status.setText(getString(R.string.projection_hud_mode_failed, failure));
            } else {
                status.setText(R.string.projection_hud_mode_no_target);
            }
        });
        bridge.optIn(true);
        bridge.run(true);
        status.setText(R.string.projection_hud_mode_running);
    }

    private static boolean hasDisplay(Display[] displays, int id) {
        for (Display display : displays)
            if (display.isValid() && display.getDisplayId() == id) return true;
        return false;
    }

    private void startClassic(int id) {
        if (!resumed) return;
        output.setActivationMode(selectedActivationMode());
        // Honour the persisted guard preference for every fresh projection: the screen toggle's
        // "force keep" choice (default on) and its release must survive a restart of the window.
        output.setGuardLive(guardRemembered());
        // The cluster must show the projection only: the map underneath keeps running but is
        // covered, so "navigation" no longer paints over the dashboard.
        output.setOpaqueBackdrop(opaqueRemembered());
        int mode = selectedContentMode();
        applyContentInset(mode);
        output.setParkedGaugeMode(selectedGaugeMode());
        int effective = effectiveStartMode(mode);
        boolean overlay = windowRoute.getSelectedItemPosition() == 1;
        boolean reference = referenceData.isChecked();
        // Raise the keep-alive first, then yield one main-thread turn so the service's onCreate -
        // already queued by the platform - reaches startForeground() before any display work runs.
        // Creating a presentation on a slow or virtual display otherwise holds the thread past the
        // 5 s foreground deadline and the process is killed with RemoteServiceException.
        ProjectionSession.get(this).keepAlive();
        main.post(() -> {
            if (!resumed || isFinishing()) {
                ProjectionSession.get(this).dropKeepAlive();
                return;
            }
            boolean started = output.start(id, true, effective != 0, effective >= 2,
                    effective == 3 || effective == 5 || effective == 7, overlay, reference,
                    effective >= 4, effective >= 6);
            if (!started) {
                // Nothing is showing, so no orphan notification may be left behind.
                ProjectionSession.get(this).dropKeepAlive();
                // Surface the exact refusal so a headless run can report why instead of just "black".
                String reason = output.message();
                if (reason != null && !reason.isEmpty()) status.setText(reason);
            } else if (hudModeControl != null && hudModeControl.isChecked()) {
                writeHudDisplayMode();
            }
        });
    }

    /**
     * Runs the fixed channel matrix from this page: light DIM cold, light DIM warm, full DIM,
     * classic direct, each for one dwell of about five seconds, then writes the artifacts.
     *
     * <p>The button — or the {@code am start} extra that reaches this same method — is the parked
     * assertion. It is the same precondition as a confirmed projection, moved from a dialog to
     * whoever started the run, which is why one vehicle trip can now answer the channel, the cold
     * start and the map conflict at once instead of one hypothesis per version.</p>
     */
    void startExperiment() { startExperiment(ProjectionExperiment.TARGET_DISPLAY); }

    /** Same matrix against an explicit display id, so a fixture or another cluster id can run it. */
    void startExperiment(int displayId) {
        if (output == null) return;
        if (!hasDisplay(output.candidates(), displayId)) {
            status.setText(R.string.projection_experiment_no_display);
            return;
        }
        if (experiment != null) experiment.cancel();
        output.stop();
        int mode = selectedContentMode();
        applyContentInset(mode);
        output.setParkedGaugeMode(selectedGaugeMode());
        int effective = effectiveStartMode(mode);
        ProjectionExperiment.Request spec = new ProjectionExperiment.Request(
                effective != 0, effective >= 2, effective == 3 || effective == 5 || effective == 7,
                windowRoute.getSelectedItemPosition() == 1, referenceData.isChecked(),
                effective >= 4, effective >= 6);
        experiment = new ProjectionExperiment(this, output, spec,
                displayId, experimentStageMs,
                new ProjectionExperiment.Listener() {
                    @Override public void progress(int index, int count, String stageName) {
                        status.setText(getString(R.string.projection_experiment_running,
                                index + 1, count, stageName));
                    }

                    @Override public void finished(JSONObject report, java.io.File directory, String failure) {
                        experiment = null;
                        int stages = report == null || report.optJSONArray("stages") == null
                                ? 0 : report.optJSONArray("stages").length();
                        String path = directory == null ? "" : directory.getAbsolutePath();
                        if (failure == null || failure.isEmpty()) {
                            status.setText(getString(R.string.projection_experiment_done, stages, path));
                        } else {
                            status.setText(getString(R.string.projection_experiment_aborted,
                                    failure + " / " + path));
                        }
                    }
                });
        experiment.start();
    }

    ProjectionExperiment experimentForTest() { return experiment; }

    /** Short channel name for the confirmation dialog, so a photo of the prompt names the path. */
    String selectedChannelName() {
        int mode = selectedActivationMode();
        return getString(mode == ParkedProjectionOutput.MODE_CLASSIC_DIRECT
                ? R.string.projection_mode_classic_short
                : mode == ParkedProjectionOutput.MODE_OFFICIAL_DIM
                        ? R.string.projection_mode_official_short
                        : R.string.projection_mode_dim_light_short);
    }

    // Driver decision 2026-12-25 (v0.6.177): no confirmation dialog on any channel; start immediately.
    private void confirm(int id) {
        if (confirmation != null) confirmation.dismiss();
        output.stop();
        startClassic(id);
    }

    private void confirmQuick(int id) {
        if (!resumed || !hasDisplay(output.candidates(), id)) {
            status.setText(R.string.projection_screen2_unavailable);
            return;
        }
        if (confirmation != null) confirmation.dismiss();
        beginQuickDiagnostic(id, selectedContentMode(),
                windowRoute.getSelectedItemPosition() == 1, referenceData.isChecked());
    }

    private void beginQuickDiagnostic(int id, int mode, boolean overlay, boolean reference) {
        if (!resumed || isFinishing()) return;
        output.stop();
        if (quickProbe != null) quickProbe.close();
        if (quickDimBinder != null) quickDimBinder.close();
        if (quickOneOs != null) quickOneOs.close();
        int token = ++quickGeneration;
        quickDiagnostic = null;
        quickSavedPath = "";
        quickShare.setEnabled(false);
        status.setText(R.string.projection_quick_waiting);
        // Parked + explicitly confirmed by the user: enable the two read-only transport probes.
        // They only resolve a Binder / bind an exported service and never call a control method.
        quickDimBinder = new DimBinderProbe(this);
        quickDimBinder.optIn(true);
        try { quickDimBinder.probeOnce(); } catch (org.json.JSONException ignored) { }
        quickOneOs = new OneOsBindProbe(this);
        quickOneOs.optIn(true);
        quickOneOs.setListener(evidence -> main.post(() -> {
            if (!resumed || token != quickGeneration || quickDiagnostic == null) return;
            try {
                quickDiagnostic.put("oneos_bind_probe", evidence);
                saveQuickReport(buildQuickReport(this, quickDiagnostic,
                        AssistantEvidence.projections(this), false));
            } catch (org.json.JSONException ignored) { }
        }));
        try { quickOneOs.probeOnce(); } catch (org.json.JSONException ignored) { }
        DimActivationBridge probe = new DimActivationBridge(this, false);
        // Explicit user opt-in: the parked diagnostic may send real DIM display messages.
        // Default is off; the checkbox is the only way to reach the control path.
        boolean tryOfficial = protocolControl != null && protocolControl.isChecked();
        probe.optInProtocolControl(tryOfficial);
        quickProbe = probe;
        probe.setObserver(() -> main.post(() -> {
            if (!resumed || token != quickGeneration || quickProbe != probe) return;
            status.setText(getString(R.string.projection_quick_stage,
                    probe.evidence().optString("stage")));
        }));
        probe.startConnectionOnly(result -> main.post(() ->
                finishQuickDiagnostic(probe, result, token, id, mode, overlay, reference)));
    }

    private void finishQuickDiagnostic(DimActivationBridge probe, DimActivationBridge.Result result,
            int token, int id, int mode, boolean overlay, boolean reference) {
        if (!resumed || token != quickGeneration || quickProbe != probe) return;
        JSONObject evidence = probe.evidence();
        try {
            evidence.put("result_success", result.success)
                    .put("result_simulated", result.simulated)
                    .put("result_detail", result.detail)
                    .put("observed_wall_ms", System.currentTimeMillis())
                    .put("physical_dim_verified", false);
            if (quickDimBinder != null) {
                evidence.put("dim_binder_probe", quickDimBinder.evidence());
                quickDimBinder.close();
                quickDimBinder = null;
            }
            quickDiagnostic = evidence; // set before any async oneOS callback reads it
            AssistantEvidence.dimDiagnostic(this, evidence);
        } catch (org.json.JSONException ignored) { }
        quickDiagnostic = evidence;
        quickProbe = null;
        probe.close();
        quickShare.setEnabled(true);
        String stageCode = quickStageCode(evidence);
        JSONObject report = buildQuickReport(this, evidence, AssistantEvidence.projections(this),
                result.success);
        saveQuickReport(report);
        if (!result.success) {
            status.setText(getString(R.string.projection_quick_failed, stageCode,
                    evidence.optString("stage"), result.detail));
            return;
        }
        status.setText(getString(R.string.projection_quick_connected) + "\n" + stageCode);
        // Raise the keep-alive now, before the delayed display work: the service's onCreate is
        // queued by the platform immediately and runs during this 350 ms gap, so startForeground()
        // is in place before creating the presentation can block the main thread.
        ProjectionSession.get(this).keepAlive();
        main.postDelayed(() -> {
            if (!resumed || token != quickGeneration || quickProbe != null || isFinishing()) {
                ProjectionSession.get(this).dropKeepAlive();
                return;
            }
            output.setActivationMode(selectedActivationMode());
            applyContentInset(mode);
            output.setParkedGaugeMode(selectedGaugeMode());
            int effective = effectiveStartMode(mode);
            boolean started = output.start(id, true, effective != 0, effective >= 2,
                    effective == 3 || effective == 5 || effective == 7, overlay, reference,
                    effective >= 4, effective >= 6);
            if (!started) {
                ProjectionSession.get(this).dropKeepAlive();
                quickShare.setEnabled(quickDiagnostic != null);
            }
            else {
                if (hudModeControl != null && hudModeControl.isChecked()) writeHudDisplayMode();
                main.postDelayed(() -> {
                    if (!resumed || token != quickGeneration || quickDiagnostic == null
                            || isFinishing()) return;
                    saveQuickReport(buildQuickReport(this, quickDiagnostic,
                            AssistantEvidence.projections(this), true));
                }, 1200);
            }
        }, 350);
    }

    static String quickStageCode(JSONObject evidence) {
        if (evidence == null) return "E00_NO_EVIDENCE";
        if (evidence.optBoolean("protocol_control_opt_in")) {
            JSONObject protocol = evidence.optJSONObject("dim_protocol_activation");
            if (protocol != null && protocol.optBoolean("success")) return "OK_OFFICIAL_CONTROL";
            if (protocol != null && protocol.length() > 0) return "E11_OFFICIAL_CONTROL_FAILED";
        }
        if (evidence.optBoolean("result_success")) return "OK_CONNECTED";
        String shared = evidence.optJSONArray("shared_trace") == null ? ""
                : evidence.optJSONArray("shared_trace").toString();
        if (shared.contains("class_or_create_failed")) return "E01_OEM_CLASS_OR_CREATE";
        if (shared.contains("create_returned_null")) return "E05_CREATE_NULL";
        if (shared.contains("connect_watcher_failed")) return "E03_CONNECT_WATCHER";
        if (shared.contains("connect_failed")) return "E04_CONNECT_CALL";
        if (!evidence.optBoolean("dim_menu_loaded")) return "E06_MENU_NOT_READY";
        if (!evidence.optBoolean("navi_interaction_loaded")) return "E07_NAVI_NOT_READY";
        // A visible official transport is actionable even when the legacy callback timed out.
        JSONObject oneOs = evidence.optJSONObject("oneos_bind_probe");
        JSONObject dimBinder = evidence.optJSONObject("dim_binder_probe");
        if ((oneOs != null && oneOs.optBoolean("binder_connected"))
                || (dimBinder != null && dimBinder.optBoolean("service_resolved"))) {
            return "E10_ALT_CHANNEL_VISIBLE";
        }
        if (!evidence.optBoolean("connected_callback")) return "E08_CONNECT_TIMEOUT";
        if (!evidence.optBoolean("class_loaded")
                && !evidence.optBoolean("interaction_created")) return "E02_OEM_CLASS_LOAD";
        return "E09_DIM_CALL_FAILED";
    }

    static JSONObject buildQuickReport(android.content.Context context, JSONObject evidence,
            JSONArray projections, boolean autoProjectionRequested) {
        try {
            long now = System.currentTimeMillis();
            JSONObject report = new JSONObject()
                    .put("schema_version", 2)
                    .put("report_identity", ReportIdentity.create(context))
                    .put("connection_evidence_version", 1)
                    .put("scope_package", context.getPackageName())
                    .put("version_name", context.getPackageManager()
                            .getPackageInfo(context.getPackageName(), 0).versionName)
                    .put("android_api", android.os.Build.VERSION.SDK_INT)
                    .put("started_wall_ms", now)
                    .put("stopped_wall_ms", now)
                    .put("test_mode", 4)
                    .put("quick_flow", true)
                    .put("quick_stage_code", quickStageCode(evidence))
                    .put("auto_projection_requested", autoProjectionRequested)
                    .put("vehicle_observations", new JSONArray())
                    .put("navigation_observations", new JSONArray())
                    .put("navigation_json_observations", new JSONArray())
                    .put("vehicle_connection_verified", false)
                    .put("normal_instrument_output_verified", false)
                    .put("used_for_instrument", false)
                    .put("dim_diagnostic", evidence == null ? new JSONObject() : evidence)
                    .put("dim_binder_probe", evidence == null
                            || evidence.optJSONObject("dim_binder_probe") == null
                            ? JSONObject.NULL : evidence.optJSONObject("dim_binder_probe"))
                    .put("oneos_bind_probe", evidence == null
                            || evidence.optJSONObject("oneos_bind_probe") == null
                            ? JSONObject.NULL : evidence.optJSONObject("oneos_bind_probe"))
                    .put("relaxed_policy", RelaxedPolicy.relaxed().evidence())
                    .put("dim_diagnostics", AssistantEvidence.dimDiagnostics(context))
                    .put("projection_observations",
                            projections == null ? new JSONArray() : projections);
            report.put("analysis_checklist", SessionAssessment.collect(report));
            return report;
        } catch (Exception failure) {
            return new JSONObject();
        }
    }

    private void saveQuickReport(JSONObject report) {
        if (report == null || report.length() == 0) {
            status.setText(R.string.projection_quick_save_failed);
            return;
        }
        String serialized = report.toString();
        quickFiles.execute(() -> {
            String path = null;
            try {
                DiagnosticFiles files = new DiagnosticFiles(
                        getApplicationContext(), "quick-dim-session.json");
                files.saveLatest(serialized);
                path = files.saveToAppDirectory(serialized).getAbsolutePath();
            } catch (Exception ignored) { }
            String saved = path;
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (saved == null) {
                    if (quickDiagnostic != null) status.setText(R.string.projection_quick_save_failed);
                    return;
                }
                quickSavedPath = saved;
            });
        });
    }

    private void shareQuickDiagnostic() {
        if (quickDiagnostic == null) {
            status.setText(R.string.projection_quick_share_empty);
            return;
        }
        JSONObject report = buildQuickReport(this, quickDiagnostic,
                AssistantEvidence.projections(this), true);
        if (!quickSavedPath.isEmpty()) {
            try { report.put("quick_saved_path", quickSavedPath); }
            catch (org.json.JSONException ignored) { }
        }
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, getString(R.string.projection_quick_share_subject))
                .putExtra(Intent.EXTRA_TEXT, report.toString());
        try {
            startActivity(Intent.createChooser(send,
                    getString(R.string.projection_quick_share_chooser)));
        } catch (RuntimeException unavailable) {
            status.setText(R.string.projection_quick_share_unavailable);
        }
    }

    private void update() {
        if (status == null || output == null) return;
        // While the matrix runs, the progress line owns the status text; the output's own messages
        // still arrive on every stage transition and would otherwise overwrite the step counter.
        if (experiment == null || !experiment.isRunning()) {
            status.setText(output.message()
                    + (output.dataStatus().isEmpty() ? "" : "\n" + output.dataStatus())
                    + (output.mediaStatus().isEmpty() ? "" : "\n" + output.mediaStatus()));
        }
        stop.setEnabled(output.isActive());
        direct.setEnabled(hasDisplay(output.candidates(), 2));
        for (Button button : adjustments) button.setEnabled(output.isShowing());
        ProjectionPlacement p = output.placement();
        coordinates.setText(p == null ? getString(R.string.projection_position_idle)
                : getString(R.string.projection_position, p.x, p.y, p.width, p.height, p.viewportHeight));
        NavigationCardPlacement card = output.navigationCardPlacement();
        navigationPosition.setText(getString(R.string.projection_navigation_position, card.x, card.y));
        navigationX.setProgress(card.x);
        navigationY.setProgress(card.y);
        updateLyricsToggle();
        updateScreenControls();
        // Keep the process (and therefore the external-display Presentation window) alive whenever
        // a session is active. Idempotent; stops itself via ProjectionSession once output ends.
        if (output.isActive()) ProjectionSession.get(this).keepAlive();
    }

    ParkedProjectionOutput output() { return output; }
    String statusText() { return status.getText().toString(); }
    AlertDialog confirmation() { return confirmation; }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        // onPause detaches the UI callback; rebind so the resumed page reflects session state again.
        ProjectionSession.get(this).setChanged(this::update);
        // Default choice: restore the instrument state automatically when the user opted in,
        // the persisted mode is "instrument", and nothing is projecting right now. The 600ms
        // delay gives the display list one frame to settle after a cold start.
        if (autoRestoreRemembered() && screenModeInstrument() && !output.isActive()
                && !directPending && !experimentRequested
                && hasDisplay(output.candidates(), 2)) {
            main.postDelayed(() -> {
                if (resumed && !isFinishing() && !output.isActive()) {
                    startClassic(2);
                    status.setText(getString(R.string.projection_switch_auto_restore_on)
                            + "\n" + status.getText().toString());
                }
            }, 600);
        }
        if (directPending) {
            directPending = false;
            mainDirectStart();
        }
        if (experimentRequested) {
            experimentRequested = false;
            // Give the page one frame to lay out so the first stage's samples are not read against
            // a window that has not been created yet.
            main.postDelayed(() -> {
                if (resumed && !isFinishing()) startExperiment();
            }, 800);
        }
        if (getIntent().getBooleanExtra(EXTRA_LYRICS_TOGGLE, false)) {
            getIntent().removeExtra(EXTRA_LYRICS_TOGGLE);
            // After the projection window exists: switching earlier would be overwritten by the
            // lyrics flag startClassic() hands to the new theme view.
            main.postDelayed(() -> {
                if (resumed && !isFinishing()) toggleCoverAndLyrics();
            }, 900);
        }
    }

    private void mainDirectStart() {
        if (!hasDisplay(output.candidates(), directTarget)) {
            status.setText(R.string.projection_screen2_unavailable);
            return;
        }
        boolean autoConfirm = getIntent().getBooleanExtra(EXTRA_AUTO_CONFIRM, false);
        new Handler(Looper.getMainLooper()).post(() -> {
            if (resumed && !isFinishing()) {
                if (autoConfirm) startClassic(directTarget);
                else if (quickRequested) confirmQuick(directTarget);
                else confirm(directTarget);
            }
        });
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions,
            int[] grantResults) {
        super.onRequestPermissionsResult(request, permissions, grantResults);
        if (request == AudioSpectrumSource.REQUEST_RECORD_AUDIO) {
            AudioSpectrumSource.get().permissionChanged();
        }
    }

    @Override protected void onPause() {
        resumed = false;
        quickGeneration++;
        // The matrix is driven by this page, so leaving it must end the run instead of leaving a
        // background sequence toggling the cluster's presentation input unattended.
        if (experiment != null) {
            experiment.cancel();
            experiment = null;
        }
        if (quickProbe != null) {
            quickProbe.close();
            quickProbe = null;
        }
        if (quickDimBinder != null) {
            quickDimBinder.close();
            quickDimBinder = null;
        }
        if (quickOneOs != null) {
            quickOneOs.close();
            quickOneOs = null;
        }
        if (confirmation != null) confirmation.dismiss();
        if (hudModeBridge != null) {
            hudModeBridge.close();
            hudModeBridge = null;
        }
        // Backgrounding the control page must NOT stop the projection. The window lives in
        // ProjectionSession + the foreground keep-alive service; only an explicit stop button,
        // a parking contradiction, or display removal ends it.
        if (output != null) output.navigationCardPlacement().save(this);
        // Unbind the UI callback so a destroyed/backgrounded Activity never receives window updates.
        ProjectionSession.get(this).setChanged(null);
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (quickDimBinder != null) { quickDimBinder.close(); quickDimBinder = null; }
        if (quickOneOs != null) { quickOneOs.close(); quickOneOs = null; }
        if (hudModeBridge != null) { hudModeBridge.close(); hudModeBridge = null; }
        if (output != null) output.navigationCardPlacement().save(this);
        ProjectionSession.get(this).setChanged(null);
        // Do not close output here: the process-wide session owns the window across Activity
        // recreation. It is released only by an explicit stop or the keep-alive service ending.
        if (manager != null) manager.unregisterDisplayListener(this);
        quickFiles.shutdownNow();
        super.onDestroy();
    }

    @Override public void onDisplayAdded(int id) { refreshDisplays(); }
    @Override public void onDisplayRemoved(int id) { refreshDisplays(); }
    @Override public void onDisplayChanged(int id) { refreshDisplays(); }
}
