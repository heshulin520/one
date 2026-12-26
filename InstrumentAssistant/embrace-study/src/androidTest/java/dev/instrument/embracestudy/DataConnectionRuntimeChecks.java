package dev.instrument.embracestudy;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;

final class DataConnectionRuntimeChecks {
    private Instrumentation runner;

    void run(Instrumentation instrumentation) {
        runner = instrumentation;
        DataConnectionActivity page = null;
        CarCompatibilityActivity info = null;
        try {
            if (Build.VERSION.SDK_INT != 28 || !SimulatorGate.allowed())
                throw new AssertionError("Android 9 emulator only");
            info = (CarCompatibilityActivity) runner.startActivitySync(
                    new Intent(runner.getTargetContext(), CarCompatibilityActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            CarCompatibilityActivity metadata = info;
            Instrumentation.ActivityMonitor monitor = runner.addMonitor(DataConnectionActivity.class.getName(), null, false);
            try {
                main(() -> button(metadata.findViewById(android.R.id.content),
                        metadata.getString(R.string.data_entry)).performClick());
                page = (DataConnectionActivity) monitor.waitForActivityWithTimeout(15000);
                if (page == null) throw new AssertionError("Data test entry failed");
            } finally { runner.removeMonitor(monitor); }
            DataConnectionActivity screen = page;
            main(() -> {
                if (screen.isActive() || !screen.reportJson().isEmpty()) throw new AssertionError("Automatic connection");
            });
            capture("data-idle.png");
            begin(screen, R.string.data_vehicle);
            await(() -> !screen.isActive() && !screen.isBusy() && !screen.isPersisting() && !screen.reportJson().isEmpty(), 15000);
            JSONObject vehicle = new JSONObject(screen.reportJson());
            if (!"api_not_visible".equals(vehicle.getString("failure"))
                    || vehicle.getBoolean("vehicle_connection_verified")
                    || vehicle.getBoolean("physical_output_attempted")
                    || vehicle.getJSONArray("signals").length() != 0)
                throw new AssertionError("Emulator missing API must not create fake readings");
            JSONObject vehicleRecovery = vehicle.getJSONObject("connection").getJSONObject("recovery");
            if (vehicleRecovery.getInt("attempts") != 1 || !"terminal".equals(vehicleRecovery.getString("state")))
                throw new AssertionError("Missing public API must not cause retry");
            capture("data-vehicle-api-unavailable.png");
            begin(screen, R.string.data_navigation);
            main(() -> {
                if (!screen.isActive() || !screen.sessionJson().contains("\"stage\":\"service_missing\""))
                    throw new AssertionError("Incorrect waiting state");
                screen.sendBroadcast(new Intent(NavigationMessageProbe.ACTIONS[0])
                        .setPackage(screen.getPackageName()).putExtra("trafficLightStatus", 1)
                        .putExtra("redLightCountDownSeconds", 18)
                        .putExtra("destination", "TEST_PRIVATE_ADDRESS"));
            });
            await(() -> screen.reportJson().contains("message_received_unverified"), 5000);
            String observed = screen.reportJson();
            JSONObject fixture = new JSONObject(observed);
            if (fixture.getBoolean("sender_authenticated") || fixture.getBoolean("live_traffic_connected")
                    || fixture.getBoolean("used_for_instrument") || observed.contains("TEST_PRIVATE_ADDRESS")
                    || fixture.getJSONObject("numeric_fields").getInt("redLightCountDownSeconds") != 18)
                throw new AssertionError("Synthetic fixture must remain unverified and filtered");
            capture("data-navigation-synthetic-unverified.png");
            await(() -> !screen.isActive() && !screen.isPersisting(), 35000);
            JSONObject timedOut = new JSONObject(screen.sessionJson());
            JSONObject stoppedNavigation = timedOut.getJSONObject("navigation_json_subscription");
            if (!"stopped".equals(stoppedNavigation.getString("stage"))
                    || stoppedNavigation.getJSONObject("recovery").getInt("attempts") != 4
                    || !"stopped".equals(stoppedNavigation.getJSONObject("recovery").getString("state"))
                    || !"terminal".equals(stoppedNavigation.getJSONObject("recovery").getString("state_before_stop"))
                    || !stoppedNavigation.getJSONObject("recovery").isNull("retry_in_ms")
                    || stoppedNavigation.getJSONObject("trace").getJSONArray("events").length() == 0
                    || stoppedNavigation.getInt("requests_sent") != 0
                    || timedOut.getJSONArray("navigation_observations").length() != 1)
                throw new AssertionError("Missing service recovery must be bounded and preserve historic observations");
            String stoppedReport = screen.reportJson();
            main(() -> {
                screen.sendBroadcast(new Intent(NavigationMessageProbe.ACTIONS[0])
                        .setPackage(screen.getPackageName()).putExtra("trafficLightStatus", 2));
            });
            runner.waitForIdleSync();
            SystemClock.sleep(200);
            if (!stoppedReport.equals(screen.reportJson())) throw new AssertionError("Receiver leaked after timeout");
            begin(screen, R.string.data_navigation);
            main(() -> screen.startActivity(new Intent(screen, CarCompatibilityActivity.class)));
            await(() -> !screen.isActive(), 5000);
            await(() -> !screen.isPersisting(), 15000);
            main(() -> screen.finish());
            page = (DataConnectionActivity) runner.startActivitySync(new Intent(
                    runner.getTargetContext(), DataConnectionActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            DataConnectionActivity combined = page;
            begin(combined, R.string.data_joint);
            await(() -> !combined.isBusy() && combined.sessionJson().contains("api_not_visible")
                    && combined.sessionJson().contains("\"metadata_status\":\"collected\""), 15000);
            main(() -> {
                if (!combined.isActive()) throw new AssertionError("Missing API stopped joint navigation listener");
                combined.sendBroadcast(new Intent(NavigationMessageProbe.ACTIONS[0])
                        .setPackage(combined.getPackageName())
                        .putExtra("json", "{\"protocolId\":80194,\"data\":{\"data\":[{\"trafficLightStatus\":2,"
                                + "\"redLightCountDownSeconds\":21,\"destination\":\"PRIVATE\"}]}}"));
            });
            await(() -> {
                try { return new JSONObject(combined.sessionJson()).getJSONArray("navigation_observations").length() == 1; }
                catch (Exception invalid) { return false; }
            }, 5000);
            main(combined::stop);
            await(() -> !combined.isPersisting(), 15000);
            JSONObject saved = new JSONObject(new dev.instrument.diagnostics.DiagnosticFiles(
                    runner.getTargetContext(), "assistant-session.json").loadLatest());
            File exported = new File(runner.getTargetContext().getExternalFilesDir(
                    android.os.Environment.DIRECTORY_DOWNLOADS), "assistant-session.json");
            if (exported.length() == 0 || !saved.toString().equals(new JSONObject(new String(
                    java.nio.file.Files.readAllBytes(exported.toPath()), StandardCharsets.UTF_8)).toString()))
                throw new AssertionError("Picker-free external joint report does not match validated backup");
            if (saved.getJSONArray("vehicle_observations").length() != 1
                    || saved.getJSONArray("navigation_observations").length() != 1
                    || !saved.has("projection_observations") || !saved.has("navigation_services")
                    || saved.toString().contains("PRIVATE") || !saved.getBoolean("observations_are_historic"))
                throw new AssertionError("Joint historic backup incomplete");
            if (saved.getInt("schema_version") != 2 || saved.getInt("connection_evidence_version") != 1
                    || !saved.getBoolean("bounded_connection_recovery")
                    || saved.getBoolean("automatic_projection_restore")
                    || !saved.getJSONObject("vehicle_connection_summary").has("trace")
                    || !saved.getJSONObject("navigation_json_subscription").has("protocol_counts"))
                throw new AssertionError("Recovery evidence must survive validated joint backup");
            if (!"stopped".equals(saved.getJSONObject("navigation_json_subscription")
                    .getJSONObject("recovery").getString("state")))
                throw new AssertionError("Cancelled retry must be identified as stopped");
            if (!"collected".equals(saved.getString("metadata_status"))
                    || !saved.has("report_identity") || !saved.has("analysis_checklist")
                    || saved.getJSONObject("analysis_checklist").getJSONArray("signal_slots").length() != 10
                    || saved.getJSONObject("analysis_checklist").getBoolean("vehicle_integration_verified"))
                throw new AssertionError("New analysis metadata/checklist incomplete or falsely verified");
            String reportId = saved.getJSONObject("report_identity").getString("report_id");
            File archive = new File(new File(exported.getParentFile(), "history"), reportId + ".json");
            if (!archive.isFile() || archive.length() == 0)
                throw new AssertionError("Session archive missing");
            capture("data-joint-saved.png");
            main(combined::finish);
            page = (DataConnectionActivity) runner.startActivitySync(new Intent(
                    runner.getTargetContext(), DataConnectionActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            DataConnectionActivity reopened = page;
            main(() -> button(reopened.findViewById(android.R.id.content),
                    reopened.getString(R.string.data_save)).performClick());
            await(() -> !reopened.isPersisting(), 15000);
            JSONObject merged = new JSONObject(new dev.instrument.diagnostics.DiagnosticFiles(
                    runner.getTargetContext(), "assistant-session.json").loadLatest());
            if (!reportId.equals(merged.getJSONObject("report_identity").getString("report_id"))
                    || merged.getJSONArray("navigation_observations").length() != 1)
                throw new AssertionError("Reopened page lost prior joint report");
            try (FileOutputStream output = new FileOutputStream(new File(folder(), "assistant-session.json"))) {
                output.write(saved.toString(2).getBytes(StandardCharsets.UTF_8));
            }
            JSONObject verification = new JSONObject().put("android_api", 28).put("runtime_checks_passed", 16)
                    .put("analysis_checklist_verified", true).put("session_archive_verified", true)
                    .put("reopened_page_safe_merge_verified", true).put("report_identity_verified", true)
                    .put("vehicle_connected", false).put("physical_output_attempted", false)
                    .put("real_navigation_source_tested", false).put("navigation_input", "own_package_synthetic_fixture")
                    .put("source_authentication_claimed", false).put("receiver_cleanup_verified", true)
                    .put("thirty_second_timeout_verified", true).put("joint_session_backup_verified", true)
                    .put("missing_api_terminal_verified", true).put("bounded_missing_service_recovery_verified", true)
                    .put("connection_stage_backup_verified", true).put("automatic_projection_restore", false)
                    .put("public_ecarx_subscription_on_real_vehicle_verified", false);
            try (FileOutputStream output = new FileOutputStream(new File(folder(), "data-runtime.json"))) {
                output.write(verification.toString(2).getBytes(StandardCharsets.UTF_8));
            }
            Bundle result = new Bundle();
            result.putString("stream", "\n16 data connection runtime checks passed; Android 9 emulator, "
                    + "missing ECARX API and unverified synthetic navigation only; no vehicle connection.\n");
            runner.finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            StringWriter stack = new StringWriter();
            failure.printStackTrace(new PrintWriter(stack));
            Bundle result = new Bundle();
            result.putString("stream", "\nFAIL data connection: " + stack + "\n");
            runner.finish(Activity.RESULT_CANCELED, result);
        } finally {
            if (page != null) {
                DataConnectionActivity screen = page;
                runner.runOnMainSync(screen::finish);
            }
            if (info != null) {
                CarCompatibilityActivity metadata = info;
                runner.runOnMainSync(metadata::finish);
            }
        }
    }

    private void main(Runnable action) {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        runner.runOnMainSync(() -> {
            try { action.run(); } catch (Throwable problem) { failure.set(problem); }
        });
        if (failure.get() != null) throw new AssertionError("UI check failed", failure.get());
    }

    private void begin(DataConnectionActivity screen, int resource) {
        main(() -> {
            Button entry = button(screen.findViewById(android.R.id.content), screen.getString(resource));
            if (entry == null || !entry.isEnabled()) throw new AssertionError("Test entry unavailable");
            entry.performClick();
            if (screen.confirmation() != null) throw new AssertionError("Unexpected parked confirmation");
        });
        runner.waitForIdleSync();
    }

    private void await(BooleanSupplier condition, long timeout) {
        long until = SystemClock.uptimeMillis() + timeout;
        AtomicReference<Boolean> ready = new AtomicReference<>(false);
        do {
            main(() -> ready.set(condition.getAsBoolean()));
            if (ready.get()) return;
            SystemClock.sleep(50);
        } while (SystemClock.uptimeMillis() < until);
        throw new AssertionError("Test page did not become ready");
    }

    private File folder() {
        File folder = new File(runner.getTargetContext().getFilesDir(), "data-checks");
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IllegalStateException("No result folder");
        return folder;
    }

    private void capture(String name) throws Exception {
        runner.waitForIdleSync();
        SystemClock.sleep(300);
        Bitmap image = runner.getUiAutomation().takeScreenshot();
        if (image == null) throw new AssertionError("No screenshot");
        try (FileOutputStream output = new FileOutputStream(new File(folder(), name))) {
            if (!image.compress(Bitmap.CompressFormat.PNG, 100, output)) throw new AssertionError("PNG failed");
        } finally { image.recycle(); }
    }

    private static Button button(View view, String text) {
        if (view instanceof Button && text.contentEquals(((Button) view).getText())) return (Button) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                Button found = button(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }
}
