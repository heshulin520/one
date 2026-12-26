package dev.instrument.diagnostics;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.json.JSONObject;

public final class DiagnosticSmokeRunner extends Instrumentation {
    private boolean saf;
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        saf = arguments != null && "saf".equals(arguments.getString("mode"));
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        DiagnosticActivity activity = null;
        try {
            require("ranchu".equals(Build.HARDWARE) || "goldfish".equals(Build.HARDWARE), "Emulator-only test");
            activity = (DiagnosticActivity) startActivitySync(new Intent(getTargetContext(),
                    DiagnosticActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            DiagnosticActivity target = activity;
            awaitReady(target);
            if (saf) {
                runSaf(target);
                result.putString("stream", "1 diagnostic SAF export check passed; real system picker and verified UTF-8 JSON\n");
                finish(Activity.RESULT_OK, result);
                return;
            }
            JSONObject report = new JSONObject(read(target::report));
            require(report.getJSONArray("visible_displays").length() > 0, "No visible display");
            require(!report.getBoolean("physical_output_attempted"), "Unexpected output attempt");
            require(report.getJSONObject("own_application").getJSONArray("requested_permissions").length() == 0,
                    "Unexpected permission");
            JSONObject inventory = report.getJSONObject("vehicle_interfaces");
            require(inventory.getJSONArray("api_reference_probes").length() == 16, "Missing reference probes");
            require(inventory.getJSONArray("targeted_api_probes").length() == 9, "Missing focused probes");
            require(inventory.has("phone_interconnection"), "Missing Flyme Link collection");
            require(!inventory.getBoolean("all_vehicle_interfaces_enumerated"), "Incomplete coverage must be explicit");
            require(!inventory.getJSONObject("phone_interconnection").getBoolean("connection_attempted"),
                    "Do not connect to phone interconnection");
            require(inventory.getJSONObject("limits").getInt("packages") == 128, "Old package truncation limit");
            require(!inventory.getBoolean("signal_references_are_observations"), "References are not observations");
            require(!inventory.getBoolean("live_signals_read") && !inventory.getBoolean("integration_ready"),
                    "Inventory must not claim a live connection");
            require(inventory.getJSONObject("connection_gap_inventory").getJSONArray("probes").length() == 12,
                    "Missing bounded CarSignal/DIM probes");
            require(report.has("report_identity") && report.has("collection_checklist"), "Missing pairing/checklist");
            require(report.getJSONObject("own_application").getInt("target_sdk") == 28, "Wrong compatibility target");
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            DiagnosticReport.write(output, read(target::report));
            String exported = new String(output.toByteArray(), StandardCharsets.UTF_8);
            require(read(target::report).equals(exported), "Export bytes differ");
            runOnMainSync(() -> target.onActivityResult(DiagnosticActivity.EXPORT_REPORT, Activity.RESULT_CANCELED, null));
            require(read(target::report).equals(exported), "Cancellation lost snapshot");
            deliverTestDocument(target, "compatible");
            require(read(target::status).equals(target.getString(R.string.exported)), "OEM mode fallback not verified");
            saveScreen("diagnostic-export-verified.png");
            deliverTestDocument(target, "unsupported");
            require(read(target::status).contains("UnsupportedOperationException"), "Provider failure did not reach status");
            require(read(target::report).equals(exported), "Provider failure lost report");
            require(new DiagnosticFiles(getTargetContext()).loadLatest().equals(exported), "Provider failure lost backup");
            saveScreen("diagnostic-export-failure.png");
            deliverTestDocument(target, "zero-read");
            require(read(target::status).contains("IOException"), "Zero-byte readback was announced as success");
            runOnMainSync(target::saveToAppDirectory);
            awaitReady(target);
            require(read(target::status).contains("已保存并校验"), "Picker-free fallback failed");
            File local = new File(getTargetContext().getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS),
                    "vehicle-diagnostic.json");
            try (InputStream input = new java.io.FileInputStream(local)) {
                require(exported.equals(new String(DiagnosticFiles.readBytes(input), StandardCharsets.UTF_8)),
                        "Local fallback does not match snapshot");
            }
            saveScreen("diagnostic-local-saved.png");
            result.putString("stream", "8 diagnostic runtime checks passed; provider fallback/failure, "
                    + "zero-byte detection and picker-free local save included\n");
            finish(Activity.RESULT_OK, result);
        } catch (Exception | AssertionError failure) {
            result.putString("stream", "Diagnostic check failed: " + failure + "\n");
            finish(Activity.RESULT_CANCELED, result);
        } finally {
            if (activity != null) {
                DiagnosticActivity target = activity;
                runOnMainSync(target::finish);
            }
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private void deliverTestDocument(DiagnosticActivity target, String path) throws Exception {
        String key = new DiagnosticFiles(getTargetContext()).prepareExport(read(target::report));
        java.lang.reflect.Field pending = DiagnosticActivity.class.getDeclaredField("pendingExportKey");
        pending.setAccessible(true);
        // Inject only this app's pending-file token. Real system SAF is checked separately.
        runOnMainSync(() -> {
            try { pending.set(target, key); }
            catch (IllegalAccessException failure) { throw new IllegalStateException(failure); }
            target.onActivityResult(DiagnosticActivity.EXPORT_REPORT, Activity.RESULT_OK,
                    new Intent().setData(Uri.parse("content://dev.instrument.diagnostics.test.documents/" + path)));
        });
        awaitReady(target);
    }
    private void awaitReady(DiagnosticActivity activity) throws Exception {
        activity.awaitWorker();
        long deadline = SystemClock.uptimeMillis() + 15000;
        while (read(activity::busy)) {
            require(SystemClock.uptimeMillis() < deadline, "UI result timed out");
            SystemClock.sleep(50);
        }
        require(read(activity::report) != null, "No backed-up report");
    }
    private <T> T read(Supplier<T> value) {
        AtomicReference<T> result = new AtomicReference<>();
        runOnMainSync(() -> result.set(value.get()));
        return result.get();
    }
    private void runSaf(DiagnosticActivity activity) throws Exception {
        runOnMainSync(activity::exportReport);
        awaitReady(activity);
        long deadline = SystemClock.uptimeMillis() + 15000;
        boolean clicked = false;
        do {
            AccessibilityNodeInfo root = getUiAutomation().getRootInActiveWindow();
            if (root != null && ("com.android.documentsui".contentEquals(root.getPackageName())
                    || "com.google.android.documentsui".contentEquals(root.getPackageName()))) {
                List<AccessibilityNodeInfo> titles = root.findAccessibilityNodeInfosByViewId("android:id/title");
                for (AccessibilityNodeInfo title : titles) if ("android.widget.EditText".contentEquals(title.getClassName())) {
                    Bundle text = new Bundle();
                    text.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                            "vehicle-diagnostic-runtime-" + SystemClock.uptimeMillis() + ".json");
                    require(title.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, text), "Cannot set test filename");
                }
                for (AccessibilityNodeInfo save : root.findAccessibilityNodeInfosByViewId("android:id/button1")) {
                    if (save.isEnabled()) clicked = save.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                }
            }
            if (clicked) break;
            SystemClock.sleep(100);
        } while (SystemClock.uptimeMillis() < deadline);
        require(clicked, "System document Save button unavailable");
        deadline = SystemClock.uptimeMillis() + 15000;
        while (!read(activity::status).equals(activity.getString(R.string.exported))) {
            require(SystemClock.uptimeMillis() < deadline, "Real SAF export did not verify: " + read(activity::status));
            SystemClock.sleep(100);
        }
        saveScreen("diagnostic-real-saf-export.png");
    }
    private void saveScreen(String name) throws Exception {
        waitForIdleSync();
        getUiAutomation().waitForIdle(250, 5000);
        File folder = new File(getTargetContext().getFilesDir(), "diagnostic-screenshots");
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IllegalStateException("No screenshot folder");
        Bitmap image = getUiAutomation().takeScreenshot();
        if (image == null) throw new IllegalStateException("Screenshot unavailable");
        try (FileOutputStream output = new FileOutputStream(new File(folder, name))) {
            require(image.compress(Bitmap.CompressFormat.PNG, 100, output), "Screenshot failed");
        } finally { image.recycle(); }
    }
}
