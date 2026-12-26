package dev.instrument.embracestudy;

import android.app.Activity;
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
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;

final class CarCompatibilityRuntimeChecks {
    private Instrumentation runner;

    void run(Instrumentation instrumentation) {
        runner = instrumentation;
        StudyActivity main = null;
        CarCompatibilityActivity info = null;
        try {
            if (Build.VERSION.SDK_INT != 28 || !SimulatorGate.allowed())
                throw new AssertionError("Android 9 emulator only");
            main = (StudyActivity) runner.startActivitySync(new Intent(runner.getTargetContext(), StudyActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            StudyActivity screen = main;
            runner.runOnMainSync(() -> {
                screen.preview().setLyrics(true);
                screen.preview().setPlaying(false);
            });
            JSONObject report = CarCompatibility.collect(runner.getTargetContext());
            if (report.getInt("android_api") != 28
                    || !report.getString("scope_package").equals("dev.instrument.embracestudy")
                    || report.getBoolean("physical_output_attempted")
                    || report.getBoolean("vehicle_methods_invoked")
                    || report.getBoolean("live_vehicle_data_connected")
                    || report.getJSONArray("permissions").length() != 7
                    || report.getJSONArray("displays").length() == 0)
                throw new AssertionError("Runtime metadata mismatch");
            Instrumentation.ActivityMonitor monitor = runner.addMonitor(
                    CarCompatibilityActivity.class.getName(), null, false);
            try {
                runner.runOnMainSync(() -> findButton(screen.findViewById(android.R.id.content), "车机信息").performClick());
                info = (CarCompatibilityActivity) monitor.waitForActivityWithTimeout(15000);
                if (info == null) throw new AssertionError("Information entry did not launch page");
            } finally { runner.removeMonitor(monitor); }
            CarCompatibilityActivity page = info;
            await(page::isLoaded);
            runner.runOnMainSync(() -> {
                if (!page.reportText().contains("当前设备")
                        || !page.reportText().contains("dev.instrument.embracestudy")
                        || !page.reportText().contains("正式行车输出未启用"))
                    throw new AssertionError("Incorrect information page");
            });
            capture("car-info.png");
            runner.runOnMainSync(() -> findButton(page.findViewById(android.R.id.content), "刷新信息").performClick());
            await(page::isLoaded);
            runner.runOnMainSync(() -> findButton(page.findViewById(android.R.id.content), "返回仪表").performClick());
            await(() -> !screen.isFinishing() && screen.hasWindowFocus());
            runner.runOnMainSync(() -> {
                if (!screen.preview().isLyrics() || screen.preview().isPlaying()
                        || !screen.preview().isInset() || screen.preview().fuelConsumption().hasReadings())
                    throw new AssertionError("Information page altered scene or injected data");
            });
            capture("car-info-return.png");
            File folder = folder();
            try (FileOutputStream out = new FileOutputStream(new File(folder, "compatibility.json"))) {
                out.write(report.toString(2).getBytes(StandardCharsets.UTF_8));
            }
            Bundle result = new Bundle();
            result.putString("stream", "\n4 compatibility runtime checks passed: own metadata, information entry, "
                    + "refresh, return without theme/data changes. Android 9 emulator only; no vehicle output.\n");
            runner.finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            Bundle result = new Bundle();
            result.putString("stream", "\nFAIL compatibility: " + failure + "\n");
            runner.finish(Activity.RESULT_CANCELED, result);
        } finally {
            if (info != null) {
                CarCompatibilityActivity page = info;
                runner.runOnMainSync(page::finish);
            }
            if (main != null) {
                StudyActivity screen = main;
                runner.runOnMainSync(screen::finish);
            }
        }
    }

    private File folder() {
        File folder = new File(runner.getTargetContext().getFilesDir(), "compatibility-checks");
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IllegalStateException("No result directory");
        return folder;
    }

    private void capture(String name) throws Exception {
        runner.waitForIdleSync();
        SystemClock.sleep(300);
        Bitmap image = runner.getUiAutomation().takeScreenshot();
        if (image == null) throw new AssertionError("No UI capture");
        try (FileOutputStream out = new FileOutputStream(new File(folder(), name))) {
            if (!image.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new AssertionError("PNG failed");
        } finally { image.recycle(); }
    }

    private void await(BooleanSupplier condition) {
        long deadline = SystemClock.uptimeMillis() + 15000;
        AtomicBoolean ready = new AtomicBoolean();
        do {
            runner.runOnMainSync(() -> ready.set(condition.getAsBoolean()));
            if (ready.get()) return;
            SystemClock.sleep(50);
        } while (SystemClock.uptimeMillis() < deadline);
        throw new AssertionError("Page did not become ready");
    }

    private static Button findButton(View view, String text) {
        if (view instanceof Button && text.contentEquals(((Button) view).getText())) return (Button) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                Button found = findButton(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }
}
