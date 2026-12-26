package dev.instrument.embracestudy;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.Display;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Fixed channel matrix, run once on the vehicle, written to disk as field-readable artifacts.
 *
 * <p>Every earlier version needed one vehicle trip per hypothesis: "does the light DIM chain reach
 * the cluster", "is the first cold start different from a warm one", "does the full chain collide
 * with a running map". All three are answerable from a single run if every channel is exercised
 * back to back and each stage leaves behind the same proxies: Display-2 state, our window's
 * surface/visibility, the DIM call trace, and a Display-2 framebuffer when the process is allowed
 * to read it.
 *
 * <p>Nothing here claims a physical result. Every stage is written with
 * {@code physical_cluster_verified=false}, and a shell probe records a permission denial as a
 * result instead of failing the run: on this head unit a third-party process usually cannot read
 * the compositor, and knowing that is exactly what makes the host script the reliable capture.
 */
final class ProjectionExperiment {
    /** {@code am start --ez <extra> true} runs the matrix; the command itself is the parked assertion. */
    static final String EXTRA_EXPERIMENT = "dev.instrument.embracestudy.extra.EXPERIMENT";
    /** Per-stage dwell in ms. Leave the default for a quick sweep; raise it to give DIM its full 8 s. */
    static final String EXTRA_STAGE_MS = "dev.instrument.embracestudy.extra.EXPERIMENT_STAGE_MS";

    static final int TARGET_DISPLAY = 2;
    static final int DEFAULT_STAGE_MS = 5_200;
    static final int DEFAULT_GAP_MS = 1_600;
    /** First sample: "did the window appear quickly" without waiting for slow channels. */
    static final long EARLY_SAMPLE_MS = 1_400;
    private static final int PROBE_CAP_BYTES = 48_000;
    private static final long PROBE_TIMEOUT_SECONDS = 6;

    /** The fixed window/content recipe, identical for every stage so only the channel varies. */
    static final class Request {
        final boolean theme, large, lyrics, overlay, reference, fullWidth, fitted;

        Request(boolean theme, boolean large, boolean lyrics, boolean overlay, boolean reference,
                boolean fullWidth, boolean fitted) {
            this.theme = theme;
            this.large = large;
            this.lyrics = lyrics;
            this.overlay = overlay;
            this.reference = reference;
            this.fullWidth = fullWidth;
            this.fitted = fitted;
        }
    }

    /** One reproducible channel under test. */
    static final class Stage {
        final String name;
        final int mode;

        Stage(String name, int mode) {
            this.name = name;
            this.mode = mode;
        }

        String channel() { return ParkedProjectionOutput.activationModeName(mode); }

        /** Full DIM is the only channel that claims the cluster navigation source. */
        boolean navigationDomain() { return mode == ParkedProjectionOutput.MODE_OFFICIAL_DIM; }
    }

    interface Listener {
        void progress(int index, int count, String stageName);
        void finished(JSONObject report, File directory, String failure);
    }

    /**
     * Light first so the DIM connection is as cold as an in-process run can be, then the same light
     * channel warm: only that pair can separate "the first connection is the problem" from "the
     * channel is the problem". Full DIM follows to re-check the map conflict, and classic direct
     * stays last because it is the known non-appearing path.
     */
    static List<Stage> plan() {
        List<Stage> stages = new ArrayList<>();
        stages.add(new Stage("dim_light_cold", ParkedProjectionOutput.MODE_DIM_LIGHT));
        stages.add(new Stage("dim_light_warm", ParkedProjectionOutput.MODE_DIM_LIGHT));
        stages.add(new Stage("dim_full", ParkedProjectionOutput.MODE_OFFICIAL_DIM));
        stages.add(new Stage("classic_direct", ParkedProjectionOutput.MODE_CLASSIC_DIRECT));
        return stages;
    }

    private final Context context;
    private final ParkedProjectionOutput output;
    private final Request request;
    private final int displayId;
    private final int stageMs;
    private final int gapMs;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Object token = new Object();
    private final List<Stage> stages = plan();
    private final JSONArray results = new JSONArray();
    private ExecutorService probes;
    private File directory;
    private long startedAt;
    private boolean running;

    ProjectionExperiment(Context context, ParkedProjectionOutput output, Request request,
            int displayId, int stageMs, Listener listener) {
        this.context = context.getApplicationContext();
        this.output = output;
        this.request = request == null ? new Request(true, true, true, false, true, true, false) : request;
        this.displayId = displayId;
        this.stageMs = Math.max(600, stageMs);
        // Short dwells still need a gap so the previous channel's DIM teardown lands before the
        // next one starts; derive it so a fast host run does not compress the stages together.
        this.gapMs = Math.max(150, Math.min(DEFAULT_GAP_MS, this.stageMs / 3));
        this.listener = listener;
    }

    void start() {
        if (running) return;
        running = true;
        startedAt = System.currentTimeMillis();
        File external = context.getExternalFilesDir(null);
        if (external == null) {
            finish("external files directory unavailable");
            return;
        }
        directory = new File(new File(external, "experiments"), stamp());
        if (!directory.isDirectory() && !directory.mkdirs()) {
            finish("artifacts directory unavailable");
            return;
        }
        probes = Executors.newSingleThreadExecutor();
        runStage(0);
    }

    /** Aborts a run in progress; finished stages stay on disk so a half run is still evidence. */
    void cancel() {
        if (!running) return;
        running = false;
        cancelPending();
        if (probes != null) probes.shutdownNow();
        output.stop();
        try {
            write(directory, "experiment-cancelled.json",
                    results.toString().getBytes(StandardCharsets.UTF_8));
        } catch (RuntimeException ignored) { /* Nothing left to persist. */ }
    }

    boolean isRunning() { return running; }

    private void runStage(int index) {
        if (!running) return;
        if (index >= stages.size()) {
            output.stop();
            finish("");
            return;
        }
        Stage stage = stages.get(index);
        listener.progress(index, stages.size(), stage.name);
        output.setActivationMode(stage.mode);
        boolean started = output.start(displayId, true, request.theme, request.large, request.lyrics,
                request.overlay, request.reference, request.fullWidth, request.fitted);
        JSONObject result = new JSONObject();
        try {
            result.put("index", index + 1)
                    .put("name", stage.name)
                    .put("channel", stage.channel())
                    .put("activation_mode", stage.mode)
                    .put("requested_navigation_domain", stage.navigationDomain())
                    .put("display_id", displayId)
                    .put("start_returned", started)
                    .put("start_message", output.message())
                    .put("stage_started_elapsed_ms", SystemClock.elapsedRealtime())
                    .put("physical_cluster_verified", false);
        } catch (JSONException ignored) { /* A stage keeps running even if its label cannot be built. */ }

        schedule(EARLY_SAMPLE_MS, () -> sample(result, "early", (int) EARLY_SAMPLE_MS));
        schedule(stageMs, () -> {
            sample(result, "late", stageMs);
            if (!running) return;
            // A simulator has no compositor to read, and going through the worker thread would make
            // the sequence asynchronous for no gain; keep the whole run synchronous there.
            if (simulated()) {
                try { result.put("probes", new JSONObject().put("skipped", "simulator")); }
                catch (JSONException ignored) { }
                advance(index, stage, result);
                return;
            }
            // The window must stay up while the probes read it, so probes run off the main thread
            // and the next stage only starts once they are done.
            ExecutorService worker = probes;
            if (worker == null) {
                advance(index, stage, result);
                return;
            }
            worker.execute(() -> {
                JSONObject evidence = runProbes(stage, index);
                main.post(() -> {
                    if (!running) return;
                    try { result.put("probes", evidence); } catch (JSONException ignored) { }
                    advance(index, stage, result);
                });
            });
        });
    }

    private void advance(int index, Stage stage, JSONObject result) {
        if (!running) return;
        writeStage(index, stage, result);
        output.stop();
        schedule(gapMs, () -> runStage(index + 1));
    }

    private void schedule(long delayMs, Runnable action) {
        main.postAtTime(action, token, SystemClock.uptimeMillis() + delayMs);
    }

    private void cancelPending() { main.removeCallbacksAndMessages(token); }

    /**
     * App-side proxies. These are measurable without adb, which is what makes the report useful
     * even when every shell probe is denied.
     */
    private void sample(JSONObject result, String key, int sampleAtMs) {
        try {
            JSONObject sample = new JSONObject()
                    .put("sample_at_ms", sampleAtMs)
                    .put("elapsed_ms", SystemClock.elapsedRealtime())
                    .put("output_is_showing", output.isShowing())
                    .put("output_active", output.isActive())
                    .put("output_display_id", output.displayId())
                    .put("output_message", output.message())
                    .put("window", output.windowSnapshot())
                    .put("display", displaySnapshot())
                    .put("reference", output.referenceSnapshot());
            JSONObject dim = output.activationEvidence();
            sample.put("dim", dim == null ? JSONObject.NULL : dim);
            result.put(key, sample);
        } catch (JSONException | RuntimeException ignored) { /* Sampling must never break a run. */ }
    }

    private JSONObject displaySnapshot() {
        JSONObject snapshot = new JSONObject();
        try {
            snapshot.put("target_display_id", displayId);
            DisplayManager manager = context.getSystemService(DisplayManager.class);
            Display display = manager == null ? null : manager.getDisplay(displayId);
            boolean exists = display != null && display.isValid();
            snapshot.put("exists", exists);
            if (!exists) return snapshot;
            DisplayMetrics metrics = new DisplayMetrics();
            display.getRealMetrics(metrics);
            snapshot.put("state", display.getState())
                    .put("rotation", display.getRotation())
                    .put("name", String.valueOf(display.getName()))
                    .put("real_width_px", metrics.widthPixels)
                    .put("real_height_px", metrics.heightPixels);
        } catch (JSONException | RuntimeException ignored) { /* Report what was readable. */ }
        return snapshot;
    }

    private JSONObject runProbes(Stage stage, int index) {
        JSONObject evidence = new JSONObject();
        try {
            if (simulated()) return new JSONObject().put("skipped", "simulator");
            String prefix = String.format(Locale.US, "probe-%02d-%s", index + 1, stage.name);
            evidence.put("display", probe(new String[]{"dumpsys", "display"}, prefix + "-display.txt",
                    "display", false));
            evidence.put("windows", probe(new String[]{"dumpsys", "window", "windows"},
                    prefix + "-windows.txt", "windows", true));
            evidence.put("layers", probe(new String[]{"/system/bin/dumpsys", "SurfaceFlinger", "--list"},
                    prefix + "-layers.txt", "layers", false));
            evidence.put("screencap", screencap(prefix));
        } catch (JSONException | RuntimeException ignored) { /* A denied probe is recorded, not fatal. */ }
        return evidence;
    }

    /** Display-2 framebuffer, best effort: READ_FRAME_BUFFER belongs to the shell, not to us. */
    private JSONObject screencap(String prefix) {
        JSONObject result = new JSONObject();
        File artifact = new File(directory, prefix + "-display2.png");
        long startedAt = SystemClock.elapsedRealtime();
        try {
            Process process = new ProcessBuilder("/system/bin/screencap", "-p", "-d",
                    Integer.toString(displayId), artifact.getAbsolutePath()).redirectErrorStream(true).start();
            Captured captured = read(process.getInputStream(), 4_096);
            boolean exited = process.waitFor(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!exited) process.destroy();
            int code = exited ? process.exitValue() : -1;
            String text = new String(captured.bytes, StandardCharsets.UTF_8).trim();
            boolean written = artifact.isFile() && artifact.length() > 1_024;
            result.put("command", "screencap -p -d " + displayId)
                    .put("exit_code", code)
                    .put("output_present", written)
                    .put("artifact", written ? artifact.getName() : "")
                    .put("artifact_bytes", written ? artifact.length() : 0)
                    .put("denied", !written && denied(code, text))
                    .put("message", bounded(text))
                    .put("elapsed_ms", SystemClock.elapsedRealtime() - startedAt);
        } catch (IOException | InterruptedException | JSONException | RuntimeException failure) {
            try {
                result.put("command", "screencap -p -d " + displayId)
                        .put("exit_code", -1)
                        .put("output_present", false)
                        .put("denied", false)
                        .put("message", bounded(failure.toString()))
                        .put("elapsed_ms", SystemClock.elapsedRealtime() - startedAt);
            } catch (JSONException ignored) { }
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
        }
        return result;
    }

    private JSONObject probe(String[] command, String artifactName, String kind, boolean ownWindowOnly) {
        JSONObject result = new JSONObject();
        long startedAt = SystemClock.elapsedRealtime();
        Process process = null;
        try {
            process = new ProcessBuilder(command).start();
            Captured stdout = read(process.getInputStream(), PROBE_CAP_BYTES);
            Captured stderr = read(process.getErrorStream(), PROBE_CAP_BYTES);
            boolean exited = process.waitFor(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!exited) process.destroy();
            int code = exited ? process.exitValue() : -1;
            String text = new String(stdout.bytes, StandardCharsets.UTF_8);
            String filtered = ownWindowOnly ? ownWindowBlocks(text) : text;
            String message = new String(stderr.bytes, StandardCharsets.UTF_8).trim();
            boolean written = write(directory, artifactName, filtered.getBytes(StandardCharsets.UTF_8));
            result.put("command", String.join(" ", command))
                    .put("exit_code", code)
                    .put("stdout_bytes", stdout.total)
                    .put("captured_bytes", filtered.length())
                    .put("stderr_bytes", stderr.total)
                    .put("timed_out", !exited)
                    .put("denied", denied(code, message.isEmpty() ? text : message))
                    .put("artifact", written ? artifactName : "")
                    .put("filtered_to_own_window_blocks", ownWindowOnly)
                    .put("message", bounded(message))
                    .put("elapsed_ms", SystemClock.elapsedRealtime() - startedAt);
        } catch (IOException | InterruptedException | JSONException | RuntimeException failure) {
            try {
                result.put("command", String.join(" ", command))
                        .put("exit_code", -1)
                        .put("stdout_bytes", 0)
                        .put("stderr_bytes", 0)
                        .put("timed_out", false)
                        .put("denied", false)
                        .put("artifact", "")
                        .put("message", bounded(failure.toString()))
                        .put("elapsed_ms", SystemClock.elapsedRealtime() - startedAt);
            } catch (JSONException ignored) { }
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
        } finally {
            if (process != null) process.destroy();
        }
        return result;
    }

    /** Keeps only the window blocks that mention this package: dumpsys window is otherwise huge. */
    private String ownWindowBlocks(String text) {
        String pkg = context.getPackageName();
        StringBuilder kept = new StringBuilder();
        for (String block : text.split("Window #")) {
            if (block.contains(pkg)) kept.append("Window #").append(block).append('\n');
        }
        return kept.length() == 0 ? "" : kept.toString();
    }

    private static boolean denied(int code, String text) {
        if (code == 0) return false;
        String lower = text == null ? "" : text.toLowerCase(Locale.US);
        return lower.contains("permission denial") || lower.contains("securityexception")
                || lower.contains("operation not permitted") || lower.contains("not allowed")
                || lower.contains("can't dump") || lower.contains("cannot dump");
    }

    private static final class Captured {
        final byte[] bytes;
        final long total;

        Captured(byte[] bytes, long total) {
            this.bytes = bytes;
            this.total = total;
        }
    }

    private static Captured read(InputStream input, int cap) throws IOException {
        ByteArrayOutputStream kept = new ByteArrayOutputStream();
        byte[] buffer = new byte[8_192];
        long total = 0;
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (total < cap) kept.write(buffer, 0, (int) Math.min(count, cap - total));
            total += count;
        }
        return new Captured(kept.toByteArray(), total);
    }

    private static String bounded(String text) {
        if (text == null) return "";
        String single = text.replace('\n', ' ').trim();
        return single.length() <= 240 ? single : single.substring(0, 240);
    }

    private void writeStage(int index, Stage stage, JSONObject result) {
        String name = String.format(Locale.US, "stage-%02d-%s.json", index + 1, stage.name);
        try {
            write(directory, name, result.toString().getBytes(StandardCharsets.UTF_8));
            results.put(result);
        } catch (RuntimeException ignored) { /* The next stage still runs. */ }
    }

    private static boolean write(File directory, String name, byte[] data) {
        if (directory == null || data == null) return false;
        File target = new File(directory, name);
        try (FileOutputStream out = new FileOutputStream(target)) {
            out.write(data);
            out.flush();
            out.getFD().sync();
        } catch (IOException | RuntimeException failure) {
            return false;
        }
        return target.isFile() && target.length() == data.length;
    }

    private void finish(String failure) {
        running = false;
        cancelPending();
        if (probes != null) {
            probes.shutdownNow();
            probes = null;
        }
        JSONObject report = new JSONObject();
        try {
            report.put("schema_version", 2)
                    .put("report_kind", "projection_channel_experiment")
                    .put("version_name", versionName())
                    .put("android_api", Build.VERSION.SDK_INT)
                    .put("device_fingerprint", String.valueOf(Build.FINGERPRINT))
                    .put("started_wall_ms", startedAt)
                    .put("finished_wall_ms", System.currentTimeMillis())
                    .put("target_display", displayId)
                    .put("stage_ms", stageMs)
                    .put("gap_ms", gapMs)
                    .put("stage_count", stages.size())
                    .put("stage_names", new JSONArray(stageNames()))
                    .put("failure", failure)
                    .put("stages", results)
                    .put("verdict", verdict(results))
                    .put("artifacts_directory", directory == null ? "" : directory.getAbsolutePath())
                    .put("physical_cluster_verified", false)
                    .put("host_capture_hint",
                            "在电脑侧执行 scripts/experiment.ps1 抓 screencap -d 2 与 dumpsys；本报告里的 probe 被拒绝即说明必须在宿主侧抓。");
        } catch (JSONException | RuntimeException ignored) { /* Still report the finished stages. */ }
        boolean written = write(directory, "experiment.json",
                report.toString().getBytes(StandardCharsets.UTF_8));
        if (listener != null) listener.finished(report, directory, written ? failure : "report not written");
    }

    private List<String> stageNames() {
        List<String> names = new ArrayList<>();
        for (Stage stage : stages) names.add(stage.name);
        return names;
    }

    private String versionName() {
        try {
            return String.valueOf(context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0).versionName);
        } catch (Exception unavailable) { return ""; }
    }

    private static boolean simulated() {
        return SimulatorGate.allowed()
                || Build.FINGERPRINT != null && Build.FINGERPRINT.toLowerCase(Locale.US).contains("robolectric");
    }

    private static String stamp() {
        return new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
    }

    // ---------------------------------------------------------------- verdict

    /**
     * Turns the stage artifacts into the three decisions the vehicle was needed for:
     * does the light chain produce a window, is a cold start different from a warm one, and which
     * channels claim the map's navigation source. Everything is a proxy until a photo confirms it.
     */
    static JSONObject verdict(JSONArray stages) {
        JSONObject verdict = new JSONObject();
        JSONObject perChannel = new JSONObject();
        JSONArray claiming = new JSONArray();
        boolean coldLight = false, warmLight = false, fullDim = false, classic = false;
        try {
            for (int i = 0; i < stages.length(); i++) {
                JSONObject stage = stages.optJSONObject(i);
                if (stage == null) continue;
                String name = stage.optString("name");
                JSONObject late = stage.optJSONObject("late");
                boolean showing = windowShowing(late);
                JSONObject dim = late == null ? null : late.optJSONObject("dim");
                String dimStage = dim == null ? "no_dim_call" : dim.optString("stage", "");
                boolean dimComplete = "dim_calls_complete".equals(dimStage)
                        || "simulated_complete".equals(dimStage);
                boolean navDomain = stage.optBoolean("requested_navigation_domain");
                JSONObject display = late == null ? null : late.optJSONObject("display");
                JSONObject reference = late == null ? null : late.optJSONObject("reference");
                if (navDomain) claiming.put(name);
                perChannel.put(name, new JSONObject()
                        .put("channel", stage.optString("channel"))
                        .put("window_showing_at_late_sample", showing)
                        .put("early_sample_showing", windowShowing(stage.optJSONObject("early")))
                        .put("dim_stage", dimStage)
                        .put("dim_chain_completed", dimComplete)
                        .put("dim_inconclusive_still_activating", dim != null
                                && !dimComplete && !"failed".equals(dimStage))
                        .put("navigation_domain_touched", navDomain)
                        .put("display2_exists", display != null && display.optBoolean("exists"))
                        .put("display2_state_on", display != null && display.optInt("state", -1) == Display.STATE_ON)
                        .put("reference_frames_during_stage",
                                reference == null ? 0 : reference.optInt("frames")));
                if ("dim_light_cold".equals(name)) coldLight = showing;
                else if ("dim_light_warm".equals(name)) warmLight = showing;
                else if ("dim_full".equals(name)) fullDim = showing;
                else if ("classic_direct".equals(name)) classic = showing;
            }
            verdict.put("per_channel", perChannel)
                    .put("dim_light_window_present_proxy", warmLight)
                    .put("dim_light_cold_start_regression", warmLight && !coldLight)
                    .put("dim_full_window_present_proxy", fullDim)
                    .put("classic_window_present_in_app_only", classic)
                    .put("stages_claiming_navigation_source", claiming)
                    .put("map_conflict_structural", claiming.length() > 0)
                    .put("physical_cluster_verified", false);
        } catch (JSONException impossible) { /* Return what was computed. */ }
        return verdict;
    }

    private static boolean windowShowing(JSONObject sample) {
        if (sample == null) return false;
        JSONObject window = sample.optJSONObject("window");
        return window != null && (window.optBoolean("presentation_showing")
                || window.optBoolean("decor_shown") || window.optBoolean("overlay_attached"));
    }
}
