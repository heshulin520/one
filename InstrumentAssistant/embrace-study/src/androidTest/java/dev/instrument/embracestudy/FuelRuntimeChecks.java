package dev.instrument.embracestudy;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.PixelCopy;
import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/** Missing-data UI on real emulator surfaces. Never injects vehicle or sample fuel. */
final class FuelRuntimeChecks {
    private Instrumentation runner;
    private File folder;
    private String stage = "private display";

    void run(Instrumentation instrumentation) {
        runner = instrumentation;
        DualScreenActivity screen = null;
        try {
            if (!SimulatorGate.allowed()) throw new AssertionError("Emulator-only test");
            folder = new File(runner.getTargetContext().getFilesDir(), "fuel-screenshots");
            if (!folder.isDirectory() && !folder.mkdirs()) throw new IllegalStateException("No screenshot folder");
            Instrumentation.ActivityMonitor monitor = runner.addMonitor(
                    DualScreenActivity.class.getName(), null, false);
            try {
                runner.getTargetContext().startActivity(new Intent(
                        runner.getTargetContext(), DualScreenActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                screen = (DualScreenActivity) monitor.waitForActivityWithTimeout(15000);
                if (screen == null) throw new AssertionError("Dual screen did not launch");
            } finally { runner.removeMonitor(monitor); }
            DualScreenActivity activity = screen;
            await(() -> activity.output().isShowing() && activity.output().instrument() != null);
            runner.runOnMainSync(() -> {
                if (activity.output().displayId() == 0
                        || activity.primary().fuelConsumption().hasReadings()
                        || activity.output().instrument().fuelConsumption() != activity.primary().fuelConsumption()
                        || !activity.output().instrument().getContentDescription().toString().contains("油耗：暂无数据"))
                    throw new AssertionError("Missing fuel state not shared on private display");
            });
            stage = "cover fuel cards";
            SystemClock.sleep(3500);
            capture(activity, "fuel-cluster-cover.png");
            saveMain("fuel-dual-cover.png");
            stage = "lyrics fuel cards";
            runner.runOnMainSync(() -> activity.setLyrics(true));
            await(() -> activity.output().instrument().isLyrics());
            SystemClock.sleep(800);
            capture(activity, "fuel-cluster-lyrics.png");
            saveMain("fuel-dual-lyrics.png");
            stage = "restart without fake readings";
            runner.runOnMainSync(activity::stopSimulation);
            await(() -> !activity.output().isShowing());
            runner.runOnMainSync(activity::startSimulation);
            await(() -> activity.output().isShowing() && activity.output().instrument() != null
                    && !activity.output().instrument().fuelConsumption().hasReadings()
                    && activity.output().instrument().isLyrics());
            Bundle result = new Bundle();
            result.putString("stream", "\n4 fuel runtime checks passed: private display/no data, "
                    + "cover compositor, lyrics compositor, restart/no invented readings. No vehicle source.\n");
            runner.finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            Bundle result = new Bundle();
            result.putString("stream", "\nFAIL fuel at " + stage + ": " + failure + "\n");
            runner.finish(Activity.RESULT_CANCELED, result);
        } finally {
            if (screen != null) {
                DualScreenActivity activity = screen;
                runner.runOnMainSync(activity::finish);
            }
        }
    }

    private void capture(DualScreenActivity activity, String name) throws Exception {
        Bitmap image = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        CountDownLatch copied = new CountDownLatch(1);
        int[] result = {-1};
        try {
            runner.runOnMainSync(() -> PixelCopy.request(activity.clusterSurface(), image,
                    value -> { result[0] = value; copied.countDown(); }, new Handler(Looper.getMainLooper())));
            if (!copied.await(8, TimeUnit.SECONDS) || result[0] != PixelCopy.SUCCESS)
                throw new AssertionError("Compositor capture failed: " + result[0]);
            for (int left : new int[] {FuelConsumptionPainter.LEFT, FuelConsumptionPainter.RIGHT}) {
                if (bright(image, left, 593, left + FuelConsumptionPainter.WIDTH, 620) < 60
                        || bright(image, left, 630, left + FuelConsumptionPainter.WIDTH, 660) < 20
                        || bright(image, left, 666, left + FuelConsumptionPainter.WIDTH, 697) < 60)
                    throw new AssertionError("Fuel title/placeholder/status missing from compositor");
            }
            save(image, name);
        } finally { image.recycle(); }
    }
    private static int bright(Bitmap image, int left, int top, int right, int bottom) {
        int count = 0;
        for (int y = top; y < bottom; y++) for (int x = left; x < right; x++) {
            int color = image.getPixel(x, y);
            if (((color >> 16) & 255) > 140 && ((color >> 8) & 255) > 140 && (color & 255) > 140) count++;
        }
        return count;
    }
    private void saveMain(String name) throws Exception {
        Bitmap image = runner.getUiAutomation().takeScreenshot();
        if (image == null) throw new AssertionError("No main screen capture");
        try { save(image, name); } finally { image.recycle(); }
    }
    private void save(Bitmap image, String name) throws Exception {
        try (FileOutputStream stream = new FileOutputStream(new File(folder, name))) {
            if (!image.compress(Bitmap.CompressFormat.PNG, 100, stream))
                throw new AssertionError("PNG compression failed");
        }
    }
    private void await(BooleanSupplier condition) {
        long deadline = SystemClock.uptimeMillis() + 15000;
        AtomicBoolean ready = new AtomicBoolean();
        do {
            runner.runOnMainSync(() -> ready.set(condition.getAsBoolean()));
            if (ready.get()) return;
            SystemClock.sleep(100);
        } while (SystemClock.uptimeMillis() < deadline);
        throw new AssertionError("Timed out: " + stage);
    }
}
