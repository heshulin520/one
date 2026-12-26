package dev.instrument.embracestudy;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;
import dev.instrument.diagnostics.DiagnosticFiles;
import dev.instrument.diagnostics.ReportExport;
import dev.instrument.diagnostics.NavigationServiceInventory;
import dev.instrument.diagnostics.ReportIdentity;

/** Foreground-only parked diagnostics. No data is passed to the instrument renderer. */
public final class DataConnectionActivity extends Activity {
    static final long LIMIT_MS = 30_000;
    public static final String EXTRA_DIM_DIAGNOSTIC =
            "dev.instrument.embracestudy.extra.DIM_DIAGNOSTIC";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService fileWorker = Executors.newSingleThreadExecutor();
    private TextView details, status;
    private Button vehicle, navigation, copy;
    private Button joint, dim, save, export, reload;
    private AlertDialog confirmation;
    private BroadcastReceiver receiver;
    private volatile int generation;
    private volatile boolean active, destroyed, inFlight;
    private volatile boolean dimBusy;
    private boolean resumed;
    private volatile long deadline;
    private int messages;
    private String latestReport = "";
    private final Runnable timeout = () -> stop("time_limit");
    private VehicleSensorProbe currentProbe;
    private CarSignalProbe carSignalProbe;
    private DimActivationBridge dimProbe;
    private NavigationSourceRouter currentNavigation;
    private JSONObject session;
    private DiagnosticFiles files;
    private boolean jointMode, persisting;
    private boolean dimRequested;
    private java.util.concurrent.atomic.AtomicReference<JSONObject> metadata;
    private JSONObject broadcastCounts = new JSONObject();
    private String pendingKey;
    private static final int EXPORT = 64;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        files = new DiagnosticFiles(this, "assistant-session.json");
        pendingKey = state == null ? null : state.getString("pending_export_key");
        dimRequested = getIntent().getBooleanExtra(EXTRA_DIM_DIAGNOSTIC, false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xff080a0c);
        int pad = Math.round(12 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);
        root.addView(text(R.string.data_heading, 20));
        root.addView(text(R.string.data_notice, 13));
        status = text(R.string.data_idle, 14);
        root.addView(status);
        details = text(R.string.data_empty, 14);
        details.setSaveEnabled(false);
        details.setTextIsSelectable(true);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(details);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout tests = new LinearLayout(this);
        vehicle = button(tests, R.string.data_vehicle);
        vehicle.setOnClickListener(v -> confirm(false));
        navigation = button(tests, R.string.data_navigation);
        navigation.setOnClickListener(v -> confirm(true));
        root.addView(tests);
        LinearLayout checks = new LinearLayout(this);
        joint = button(checks, R.string.data_joint);
        joint.setOnClickListener(v -> confirm(2));
        dim = button(checks, R.string.data_dim);
        dim.setOnClickListener(v -> confirmDim());
        root.addView(checks);
        LinearLayout controls = new LinearLayout(this);
        button(controls, R.string.data_stop).setOnClickListener(v -> stop());
        copy = button(controls, R.string.data_copy);
        copy.setEnabled(false);
        copy.setOnClickListener(v -> copyReport());
        button(controls, R.string.data_back).setOnClickListener(v -> finish());
        root.addView(controls);
        LinearLayout reports = new LinearLayout(this);
        save = button(reports, R.string.data_save);
        save.setOnClickListener(v -> saveLocal());
        export = button(reports, R.string.data_export);
        export.setOnClickListener(v -> exportReport());
        reload = button(reports, R.string.data_reload);
        reload.setOnClickListener(v -> loadPrevious());
        root.addView(reports);
        setContentView(root);
    }

    private TextView text(int id, int size) {
        TextView view = new TextView(this);
        view.setText(id);
        view.setTextColor(Color.LTGRAY);
        view.setTextSize(size);
        return view;
    }

    private Button button(LinearLayout row, int id) {
        Button view = new Button(this);
        view.setText(id);
        row.addView(view, new LinearLayout.LayoutParams(0, -2, 1));
        return view;
    }

    private void confirm(boolean nav) { confirm(nav ? 1 : 0); }

    // Driver decision 2026-12-25 (v0.6.177): diagnostics start directly, no parked-confirmation dialog.
    private void confirm(int mode) {
        if (!resumed || active || inFlight || dimBusy || persisting || pendingKey != null
                || destroyed) return;
        begin(mode);
    }

    private void confirmDim() {
        if (!resumed || active || inFlight || dimBusy || persisting || pendingKey != null
                || destroyed) return;
        beginDimDiagnostic();
    }

    private void begin(int mode) {
        if (!resumed || active || inFlight || dimBusy || persisting || pendingKey != null
                || destroyed) return;
        active = true;
        jointMode = mode == 2;
        generation++;
        deadline = SystemClock.elapsedRealtime() + LIMIT_MS;
        latestReport = "";
        messages = 0;
        broadcastCounts = new JSONObject();
        metadata = new java.util.concurrent.atomic.AtomicReference<>();
        copy.setEnabled(false);
        details.setText(R.string.data_empty);
        vehicle.setEnabled(false);
        navigation.setEnabled(false);
        joint.setEnabled(false);
        try {
            session = new JSONObject().put("schema_version", 2)
                    .put("report_identity", ReportIdentity.create(this))
                    .put("connection_evidence_version", 1).put("scope_package", getPackageName())
                    .put("version_name", getPackageManager().getPackageInfo(getPackageName(), 0).versionName)
                    .put("android_api", Build.VERSION.SDK_INT).put("started_wall_ms", System.currentTimeMillis())
                    .put("started_elapsed_ms", SystemClock.elapsedRealtime()).put("test_mode", mode)
                    .put("vehicle_observations", new JSONArray()).put("navigation_observations", new JSONArray())
                    .put("navigation_json_observations", new JSONArray())
                    .put("metadata_status", "pending")
                    .put("bounded_connection_recovery", true).put("automatic_projection_restore", false)
                    .put("vehicle_connection_verified", false).put("used_for_instrument", false);
        } catch (Exception failure) { stop(); return; }
        status.setText(mode == 0 ? R.string.data_vehicle_waiting : R.string.data_nav_waiting);
        main.postDelayed(timeout, LIMIT_MS);
        if (mode != 0) {
            listen();
            if (!active) return;
            int navToken = generation;
            currentNavigation = new NavigationSourceRouter(this, (light, route, report) -> {
                if (!allowed(navToken)) return;
                try {
                    session.put("navigation_json_subscription", report).put("navigation_json_implemented", true);
                    JSONArray observations = session.optJSONArray("navigation_json_observations");
                    if (observations != null) {
                        if (observations.length() >= 16) observations.remove(0);
                        observations.put(report);
                    }
                    showReport(report, getString(R.string.data_nav_aidl_result) + "\n"
                            + recoveryText(report) + "\n" + report.toString(2));
                } catch (org.json.JSONException ignored) {}
            }, deadline, () -> allowed(navToken));
            currentNavigation.connect();
        }
        int token = generation;
        java.util.concurrent.atomic.AtomicReference<JSONObject> collectedMetadata = metadata;
        fileWorker.execute(() -> {
            try {
                JSONObject inventory = NavigationServiceInventory.collect(getApplicationContext());
                JSONObject compatibility = CarCompatibility.collect(getApplicationContext());
                collectedMetadata.set(new JSONObject().put("navigation_services", inventory)
                        .put("assistant_compatibility", compatibility).put("metadata_status", "collected"));
                main.post(() -> {
                    if (!allowed(token)) return;
                    try { addMetadata(session, collectedMetadata.get()); }
                    catch (org.json.JSONException ignored) {}
                });
            } catch (org.json.JSONException | RuntimeException | LinkageError failure) {
                try { collectedMetadata.set(new JSONObject().put("metadata_status", "failed")
                        .put("metadata_error_type", failure.getClass().getSimpleName())); }
                catch (org.json.JSONException ignored) {}
            }
        });
        if (mode != 1 && allowed(token)) {
            currentProbe = new VehicleSensorProbe(this);
            poll(currentProbe, token, true);
            // Read-only CarSignal fallback probe through the public ECarXCar entry only.
            // Never used for instrument output; evidence is captured at stop().
            int carToken = generation;
            carSignalProbe = new CarSignalProbe(this);
            carSignalProbe.open(() -> allowed(carToken));
        }
        updateControls();
    }

    private void beginDimDiagnostic() {
        if (!resumed || active || inFlight || dimBusy || persisting || pendingKey != null
                || destroyed) return;
        dimBusy = true;
        generation++;
        latestReport = "";
        try {
            long nowElapsed = SystemClock.elapsedRealtime(), nowWall = System.currentTimeMillis();
            session = new JSONObject().put("schema_version", 2)
                    .put("report_identity", ReportIdentity.create(this))
                    .put("connection_evidence_version", 1).put("scope_package", getPackageName())
                    .put("version_name", getPackageManager().getPackageInfo(getPackageName(), 0).versionName)
                    .put("android_api", Build.VERSION.SDK_INT)
                    .put("started_wall_ms", nowWall).put("started_elapsed_ms", nowElapsed)
                    .put("test_mode", 3).put("vehicle_observations", new JSONArray())
                    .put("navigation_observations", new JSONArray())
                    .put("navigation_json_observations", new JSONArray())
                    .put("metadata_status", "not_required_dim_diagnostic")
                    .put("bounded_connection_recovery", true)
                    .put("automatic_projection_restore", false)
                    .put("used_for_instrument", false)
                    .put("dim_diagnostic_status", "running");
        } catch (Exception failure) {
            dimBusy = false;
            status.setText(R.string.data_save_failed);
            updateControls();
            return;
        }
        copy.setEnabled(false);
        details.setText(R.string.data_empty);
        status.setText(R.string.data_dim_waiting);
        updateControls();
        int token = generation;
        DimActivationBridge probe = new DimActivationBridge(this, false);
        dimProbe = probe;
        probe.setObserver(() -> main.post(() -> {
            if (destroyed || token != generation || !dimBusy || dimProbe != probe) return;
            status.setText(getString(R.string.data_dim_waiting) + "\n"
                    + probe.evidence().optString("stage"));
        }));
        probe.startConnectionOnly(result -> finishDimDiagnostic(probe, result, token));
    }

    private void finishDimDiagnostic(DimActivationBridge probe,
            DimActivationBridge.Result result, int token) {
        if (destroyed || token != generation || !dimBusy || dimProbe != probe) return;
        JSONObject evidence = probe.evidence();
        try {
            evidence.put("result_success", result.success)
                    .put("result_simulated", result.simulated)
                    .put("result_detail", result.detail)
                    .put("observed_wall_ms", System.currentTimeMillis())
                    .put("physical_dim_verified", false);
            AssistantEvidence.dimDiagnostic(this, evidence);
            session.put("dim_diagnostic", evidence)
                    .put("dim_diagnostic_status", result.success ? "connected_callback_observed" : "failed")
                    .put("dim_connection_verified", result.success)
                    .put("stopped_elapsed_ms", SystemClock.elapsedRealtime())
                    .put("stopped_wall_ms", System.currentTimeMillis())
                    .put("stop_reason", "dim_diagnostic_complete");
        } catch (org.json.JSONException ignored) {}
        dimBusy = false;
        dimProbe = null;
        probe.close();
        String resultText = result.success ? "成功" : "失败";
        showReport(evidence, getString(R.string.data_dim_result, resultText,
                evidence.optString("stage"), result.detail, evidence.toString()));
        status.setText(R.string.data_dim_saved);
        String report = snapshot();
        persisting = true;
        updateControls();
        fileWorker.execute(() -> {
            String path = null;
            String merged = report;
            try {
                merged = reportForWrite(report);
                files.saveLatest(merged);
                path = files.saveToAppDirectory(merged).getAbsolutePath();
            } catch (Exception ignored) {}
            String saved = path;
            main.post(() -> {
                if (destroyed) return;
                persisting = false;
                status.setText(saved == null ? R.string.data_save_failed : R.string.data_dim_saved);
                updateControls();
            });
        });
    }

    private boolean allowed(int token) {
        return active && !destroyed && generation == token && SystemClock.elapsedRealtime() < deadline;
    }

    private void poll(VehicleSensorProbe probe, int token, boolean first) {
        if (!allowed(token)) return;
        inFlight = true;
        worker.execute(() -> {
            JSONObject report = null;
            try {
                report = probe.poll(() -> allowed(token));
            } catch (Exception | LinkageError failure) {
                // Results of cancelled or expired calls are discarded on the UI thread.
            } finally {
                if (!allowed(token)) probe.close();
            }
            inFlight = false;
            JSONObject result = report;
            main.post(() -> {
                if (destroyed) return;
                if (!allowed(token)) { updateControls(); return; }
                if (result == null) { status.setText(R.string.data_read_error); stop(); return; }
                showVehicle(result);
                if (!result.optBoolean("sensor_manager_created")) {
                    JSONObject connection = result.optJSONObject("connection");
                    JSONObject recovery = connection == null ? null : connection.optJSONObject("recovery");
                    if (recovery == null || !"retry_pending".equals(recovery.optString("state"))) {
                        if (!jointMode) stop();
                        return;
                    }
                }
                main.postDelayed(() -> poll(probe, token, false), 1000);
            });
        });
    }

    private void showVehicle(JSONObject report) {
        StringBuilder text = new StringBuilder(getString(R.string.data_vehicle_result,
                report.optString("stage"), report.optString("failure")));
        text.append("\n").append(recoveryText(report.optJSONObject("connection")));
        JSONArray signals = report.optJSONArray("signals");
        if (signals != null) for (int i = 0; i < signals.length(); i++) {
            JSONObject sample = signals.optJSONObject(i);
            if (sample == null) continue;
            text.append("\n\n").append(sample.optString("field"))
                    .append("\nID: ").append(sample.has("sensor_id") ? sample.optInt("sensor_id") : "--")
                    .append(" / ").append(sample.optString("status"))
                    .append("\n").append(getString(R.string.data_raw,
                            sample.isNull("raw_value") || !sample.has("raw_value") ? "--"
                                    : sample.optString("raw_value"), sample.optString("support", "--")));
            text.append("\n").append(getString(R.string.data_callback, sample.optString("subscription_status"),
                    sample.has("callback") ? sample.optJSONObject("callback").toString() : "--"));
        }
        text.append("\n\n").append(getString(R.string.data_vehicle_unverified));
        showReport(report, text.toString());
        if (session != null) {
            try { session.put("vehicle_subscription", report); } catch (org.json.JSONException ignored) {}
            JSONArray observations = session.optJSONArray("vehicle_observations");
            if (observations != null) {
                if (observations.length() >= 31) observations.remove(0);
                observations.put(report);
            }
        }
    }

    private String recoveryText(JSONObject report) {
        if (report == null) return "";
        JSONObject recovery = report.optJSONObject("recovery");
        if (recovery == null) return "";
        return getString(R.string.data_recovery_summary, recovery.optInt("attempts"),
                recovery.optInt("max_attempts"), recovery.optInt("retries"),
                recovery.optLong("retry_in_ms", 0), report.optInt("messages", report.optInt("callbacks_received")));
    }

    @SuppressWarnings("UnspecifiedRegisterReceiverFlag")
    private void listen() {
        messages = 0;
        int token = generation;
        receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (!allowed(token)) return;
                try {
                    JSONObject report = NavigationMessageProbe.observe(intent);
                    if (report == null) return;
                    if (messages < Integer.MAX_VALUE) messages++;
                    report.put("messages_observed", messages);
                    String action = intent.getAction();
                    broadcastCounts.put(action, Math.min(1_000_000, broadcastCounts.optInt(action) + 1));
                    session.put("navigation_messages_observed", messages)
                            .put("broadcast_action_counts", new JSONObject(broadcastCounts.toString()))
                            .put("broadcast_history_truncated", messages > 16);
                    showReport(report, getString(R.string.data_nav_result, messages) + "\n\n" + report.toString(2));
                    JSONArray observations = session == null ? null : session.optJSONArray("navigation_observations");
                    if (observations != null) {
                        if (observations.length() >= 16) observations.remove(0);
                        observations.put(report);
                    }
                } catch (Exception failure) { status.setText(R.string.data_read_error); }
            }
        };
        IntentFilter filter = new IntentFilter();
        for (String action : NavigationMessageProbe.ACTIONS) filter.addAction(action);
        try {
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            else registerReceiver(receiver, filter);
            session.put("navigation_listener_status", "registered_untrusted_broadcasts");
            JSONObject waiting = new JSONObject().put("probe", "navigation_broadcast_observation")
                    .put("status", "waiting_no_messages").put("messages_observed", 0)
                    .put("sender_authenticated", false).put("live_traffic_connected", false)
                    .put("used_for_instrument", false);
            showReport(waiting, getString(R.string.data_nav_waiting));
        } catch (org.json.JSONException invalid) {
            stop();
        } catch (RuntimeException denied) {
            receiver = null;
            try { session.put("navigation_listener_status", "registration_failed"); }
            catch (org.json.JSONException ignored) {}
            details.setText(R.string.data_nav_failed);
            stop();
        }
    }

    private void showReport(JSONObject report, String text) {
        latestReport = report.toString();
        details.setText(text);
        copy.setEnabled(true);
    }

    private void copyReport() {
        if (session == null) { status.setText(R.string.data_no_session_or_save_failed); return; }
        String snapshot = snapshot();
        if (snapshot.isEmpty() || snapshot.getBytes(java.nio.charset.StandardCharsets.UTF_8).length
                > DiagnosticFiles.CLIPBOARD_MAX_BYTES) { status.setText(R.string.data_copy_failed); return; }
        try {
            ClipboardManager clipboard = getSystemService(ClipboardManager.class);
            if (clipboard == null) throw new IllegalStateException("No clipboard");
            clipboard.setPrimaryClip(ClipData.newPlainText("assistant-session", snapshot));
            status.setText(R.string.data_copied);
        } catch (RuntimeException denied) { status.setText(R.string.data_copy_failed); }
    }

    void stop() { stop("manual_or_failure"); }

    private void stop(String reason) {
        boolean wasActive = active;
        active = false;
        DimActivationBridge oldDimProbe = dimProbe;
        dimProbe = null;
        dimBusy = false;
        if (oldDimProbe != null) oldDimProbe.close();
        if (wasActive) generation++;
        // Generation guards discard sampling callbacks; do not cancel report-I/O completions.
        main.removeCallbacks(timeout);
        if (receiver != null) {
            try { unregisterReceiver(receiver); } catch (RuntimeException ignored) {}
            receiver = null;
        }
        if (confirmation != null) confirmation.dismiss();
        if (wasActive) status.setText(R.string.data_stopped);
        if (wasActive) {
            NavigationSourceRouter oldNavigation = currentNavigation;
            currentNavigation = null;
            if (oldNavigation != null) {
                oldNavigation.close();
                try { session.put("navigation_json_subscription", oldNavigation.evidence()); }
                catch (org.json.JSONException ignored) {}
            }
            VehicleSensorProbe old = currentProbe;
            currentProbe = null;
            if (old != null) old.stopAccepting();
            if (old != null) try { session.put("vehicle_connection_summary", old.connectionEvidence()); }
            catch (org.json.JSONException ignored) {}
            if (old != null) worker.execute(old::close);
            CarSignalProbe carSignal = carSignalProbe;
            carSignalProbe = null;
            if (carSignal != null) {
                try { session.put("car_signal_probe", carSignal.evidence()); }
                catch (org.json.JSONException ignored) {}
                worker.execute(carSignal::close);
            }
            try {
                if (session != null) session.put("stopped_elapsed_ms", SystemClock.elapsedRealtime())
                            .put("stopped_wall_ms", System.currentTimeMillis()).put("stop_reason", reason)
                            .put("navigation_messages_observed", messages)
                            .put("vehicle_call_in_flight_at_stop", inFlight)
                            .put("observations_are_historic", true);
            } catch (org.json.JSONException ignored) {}
            String snapshot = snapshot();
            java.util.concurrent.atomic.AtomicReference<JSONObject> collectedMetadata = metadata;
            int token = generation;
            persisting = true;
            fileWorker.execute(() -> {
                String saved = null;
                String finalReport = snapshot;
                try {
                    JSONObject report = new JSONObject(snapshot).put("listener_cleanup",
                            old == null ? "not_used" : "not_requested".equals(old.cleanupStatus())
                                    ? "cleanup_pending_on_vehicle_worker" : old.cleanupStatus());
                    // Metadata runs on this same executor before the save. A short/failed
                    // sensor session must not discard its completed metadata UI callback.
                    addMetadata(report, collectedMetadata == null ? null : collectedMetadata.get());
                    report.put("analysis_checklist", SessionAssessment.collect(report));
                    finalReport = report.toString();
                    files.saveLatest(finalReport);
                    saved = files.saveToAppDirectory(finalReport).getAbsolutePath();
                } catch (Exception failure) {
                    // The validated private backup survives an external-directory failure.
                }
                String path = saved, savedReport = finalReport;
                main.post(() -> {
                    if (destroyed) return;
                    persisting = false;
                    if (generation == token) {
                        try { session = new JSONObject(savedReport); } catch (org.json.JSONException ignored) {}
                        status.setText(path == null ? getString(R.string.data_save_failed) : savedText(session, path));
                    }
                    updateControls();
                });
            });
        }
        updateControls();
    }

    private String snapshot() {
        try {
            JSONObject report = session == null ? new JSONObject().put("schema_version", 2)
                    .put("connection_evidence_version", 1)
                    .put("scope_package", getPackageName()).put("vehicle_connection_verified", false)
                    : new JSONObject(session.toString());
            report.put("projection_observations", AssistantEvidence.projections(this));
            report.put("dim_diagnostics", AssistantEvidence.dimDiagnostics(this));
            addMetadata(report, metadata == null ? null : metadata.get());
            report.put("normal_instrument_output_verified", false);
            report.put("analysis_checklist", SessionAssessment.collect(report));
            return report.toString();
        } catch (org.json.JSONException invalid) { return ""; }
    }

    private static void addMetadata(JSONObject report, JSONObject collected) throws org.json.JSONException {
        if (collected == null) return;
        java.util.Iterator<String> keys = collected.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            report.put(key, collected.get(key));
        }
    }

    String reportForWrite(String snapshot) throws Exception {
        JSONObject report = new JSONObject(snapshot);
        if (!report.has("started_wall_ms")) {
            // Opening a fresh page after the positioning test must not replace the
            // previous joint session with an empty skeleton.
            JSONObject previous = new JSONObject(files.loadLatest());
            if (!getPackageName().equals(previous.optString("scope_package")) || !previous.has("started_wall_ms"))
                throw new java.io.IOException("No saved assistant session");
            previous.put("projection_observations", report.getJSONArray("projection_observations"))
                    .put("normal_instrument_output_verified", false);
            report = previous;
        }
        report.put("analysis_checklist", SessionAssessment.collect(report));
        return report.toString();
    }

    private void showSavedReport(String report, String path) {
        try {
            session = new JSONObject(report);
            latestReport = report;
            details.setText(session.getJSONObject("analysis_checklist").toString(2));
            status.setText(savedText(session, path));
        } catch (org.json.JSONException invalid) { status.setText(R.string.data_save_failed); }
    }

    private String savedText(JSONObject report, String path) {
        JSONObject checklist = report.optJSONObject("analysis_checklist");
        JSONArray missing = checklist == null ? null : checklist.optJSONArray("missing_or_limited");
        JSONObject identity = report.optJSONObject("report_identity");
        return getString(R.string.data_saved_summary, path, missing == null ? -1 : missing.length(),
                identity == null ? "--" : identity.optString("report_id", "--"));
    }

    private void saveLocal() {
        if (active || dimBusy || persisting || destroyed) return;
        String report = snapshot();
        persisting = true;
        updateControls();
        fileWorker.execute(() -> {
            String path = null;
            String merged = report;
            try { merged = reportForWrite(report); files.saveLatest(merged); path = files.saveToAppDirectory(merged).getAbsolutePath(); }
            catch (Exception ignored) {}
            String saved = path, savedReport = merged;
            main.post(() -> {
                if (destroyed) return;
                persisting = false;
                if (saved == null) status.setText(R.string.data_no_session_or_save_failed);
                else showSavedReport(savedReport, saved);
                updateControls();
            });
        });
    }

    private void loadPrevious() {
        if (active || dimBusy || persisting || destroyed) return;
        persisting = true;
        updateControls();
        fileWorker.execute(() -> {
            String report = null;
            try { report = files.loadLatest(); } catch (Exception ignored) {}
            String saved = report;
            main.post(() -> {
                if (destroyed) return;
                persisting = false;
                try {
                    if (saved != null) {
                        session = new JSONObject(saved);
                        latestReport = saved;
                        details.setText(session.toString(2));
                        status.setText(R.string.data_history);
                    } else status.setText(R.string.data_save_failed);
                } catch (org.json.JSONException invalid) { status.setText(R.string.data_save_failed); }
                updateControls();
            });
        });
    }

    @SuppressWarnings("deprecation")
    private void exportReport() {
        if (active || dimBusy || persisting || pendingKey != null || destroyed) return;
        String report = snapshot();
        persisting = true;
        updateControls();
        fileWorker.execute(() -> {
            String key = null;
            try { key = files.prepareExport(reportForWrite(report)); } catch (Exception ignored) {}
            String prepared = key;
            main.post(() -> {
                if (destroyed) return;
                persisting = false;
                pendingKey = prepared;
                try {
                    if (prepared == null) throw new IllegalStateException("No snapshot");
                    startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
                            .putExtra(Intent.EXTRA_TITLE, "assistant-session.json"), EXPORT);
                } catch (RuntimeException unavailable) {
                    pendingKey = null;
                    discard(prepared);
                    status.setText(R.string.data_no_session_or_save_failed);
                }
                updateControls();
            });
        });
    }

    private void discard(String key) {
        if (key != null) fileWorker.execute(() -> {
            try { files.discardPending(key); } catch (Exception ignored) {}
        });
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != EXPORT) return;
        String key = pendingKey;
        pendingKey = null;
        if (result != RESULT_OK || key == null || data == null || data.getData() == null) {
            discard(key);
            updateControls();
            return;
        }
        persisting = true;
        updateControls();
        android.net.Uri uri = data.getData();
        fileWorker.execute(() -> {
            int statusId = R.string.data_save_failed;
            try {
                ReportExport.Result written = ReportExport.write(getContentResolver(), uri, files.loadPending(key));
                statusId = written == ReportExport.Result.VERIFIED ? R.string.data_exported : R.string.data_export_unverified;
            } catch (Exception ignored) {}
            finally { try { files.discardPending(key); } catch (Exception ignored) {} }
            int message = statusId;
            main.post(() -> {
                if (destroyed) return;
                persisting = false;
                status.setText(message);
                updateControls();
            });
        });
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("pending_export_key", pendingKey);
        super.onSaveInstanceState(state);
    }

    private void updateControls() {
        boolean idle = resumed && !active && !persisting && !destroyed;
        boolean controlsIdle = idle && !inFlight && !dimBusy && pendingKey == null;
        vehicle.setEnabled(controlsIdle);
        navigation.setEnabled(controlsIdle);
        joint.setEnabled(controlsIdle);
        dim.setEnabled(controlsIdle);
        save.setEnabled(idle);
        export.setEnabled(idle && pendingKey == null);
        reload.setEnabled(idle && pendingKey == null);
        copy.setEnabled(!latestReport.isEmpty() || session != null);
    }

    boolean isActive() { return active; }
    boolean isBusy() { return inFlight || dimBusy; }
    AlertDialog confirmation() { return confirmation; }
    String resultText() { return details.getText().toString(); }
    String reportJson() { return latestReport; }
    String sessionJson() { return snapshot(); }
    boolean isPersisting() { return persisting; }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        updateControls();
        if (dimRequested) {
            dimRequested = false;
            main.post(this::confirmDim);
        }
    }
    @Override protected void onPause() { resumed = false; stop("background_or_page_exit"); super.onPause(); }
    @Override protected void onDestroy() {
        destroyed = true;
        stop();
        worker.shutdown();
        fileWorker.shutdown();
        super.onDestroy();
    }
}
