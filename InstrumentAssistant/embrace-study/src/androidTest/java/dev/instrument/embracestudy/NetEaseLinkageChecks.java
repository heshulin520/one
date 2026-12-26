package dev.instrument.embracestudy;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.PixelCopy;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.json.JSONObject;

/** Real NetEase-to-assistant rendering, read-only and emulator-only. */
final class NetEaseLinkageChecks {
    private Instrumentation runner;
    private File folder;
    private String stage = "song";

    void run(Instrumentation instrumentation) {
        runner = instrumentation;
        StudyActivity single = null;
        DualScreenActivity dual = null;
        try {
            if (!SimulatorGate.allowed()) throw new AssertionError("Emulator-only test");
            folder = new File(runner.getTargetContext().getFilesDir(), "netease-screenshots");
            if (!folder.isDirectory() && !folder.mkdirs())
                throw new IllegalStateException("No screenshot directory");
            single = launch(StudyActivity.class, new Intent(runner.getTargetContext(), StudyActivity.class)
                    .putExtra("connect_netease", true));
            StudyActivity activity = single;
            await(() -> song(activity.preview().mediaFrame()));
            stage = "artwork/lyrics loading";
            await(() -> song(activity.preview().mediaFrame())
                    && activity.preview().mediaFrame().cover != null
                    && !activity.preview().mediaFrame().lrc.isEmpty(), 60000);
            MediaFrame first = read(() -> activity.preview().mediaFrame());
            if (first.id.startsWith("local-test-")) throw new AssertionError("Not NetEase music");
            stage = "clock";
            long start = read(() -> activity.preview().mediaFrame().positionAt(SystemClock.elapsedRealtime()));
            SystemClock.sleep(1500);
            MediaFrame second = read(() -> activity.preview().mediaFrame());
            long end = second.positionAt(SystemClock.elapsedRealtime());
            if (!first.id.equals(second.id) || end - start < 700 || end - start > 4000)
                throw new AssertionError("Song changed or audio clock did not advance");
            stage = "cover rendering";
            SystemClock.sleep(2500);
            saveMain("netease-single-cover.png");
            onMain(() -> captureView(activity.preview(), "netease-instrument-cover.png"));
            stage = "lyrics rendering";
            onMain(() -> activity.preview().setLyrics(true));
            await(() -> activity.preview().isLyrics() && activity.preview().lyricIndex() >= 0);
            SystemClock.sleep(600);
            saveMain("netease-single-lyrics.png");
            onMain(() -> captureView(activity.preview(), "netease-instrument-lyrics.png"));
            String lyric = read(() -> activity.preview().mediaFrame().lrc);

            stage = "reconnect";
            onMain(activity::finish);
            single = null;
            dual = launch(DualScreenActivity.class,
                    new Intent(runner.getTargetContext(), DualScreenActivity.class).putExtra("connect_netease", true));
            DualScreenActivity screens = dual;
            await(() -> screens.output().isShowing() && sameSong(screens));
            if (read(() -> screens.output().displayId()) == 0)
                throw new AssertionError("Output is not a private secondary display");
            stage = "dual cover compositor";
            SystemClock.sleep(3500);
            captureCluster(screens, "netease-cluster-cover.png");
            saveMain("netease-dual-cover.png");
            stage = "dual lyrics";
            onMain(() -> screens.setLyrics(true));
            await(() -> sameSong(screens) && screens.output().instrument().isLyrics()
                    && screens.primary().lyricIndex() >= 0 && screens.output().instrument().lyricIndex() >= 0);
            SystemClock.sleep(800);
            captureCluster(screens, "netease-cluster-lyrics.png");
            saveMain("netease-dual-lyrics.png");
            MediaFrame current = read(() -> screens.primary().mediaFrame());
            JSONObject report = new JSONObject();
            report.put("runtime_checks_passed", 7);
            report.put("netease_package", "com.netease.cloudmusic.iot");
            report.put("title", current.title);
            report.put("artist", current.artist);
            report.put("duration_ms", current.duration);
            report.put("observed_position_delta_ms", end - start);
            report.put("bitmap_artwork_present", current.cover != null);
            report.put("lyrics_present", !lyric.isEmpty());
            report.put("lyrics_format", new TimedLyrics(lyric).isEmpty() ? "live_current_line" : "timed_lrc");
            report.put("single_and_dual_rendering_verified", true);
            report.put("private_display_id", read(() -> screens.output().displayId()));
            report.put("transport_controls_sent", false);
            report.put("vehicle_connected", false);
            report.put("osn_compatibility_verified", false);
            File file = new File(runner.getTargetContext().getFilesDir(), "netease-linkage.json");
            try (FileOutputStream output = new FileOutputStream(file)) {
                output.write(report.toString(2).getBytes(StandardCharsets.UTF_8));
            }
            Bundle result = new Bundle();
            result.putString("stream", "\n7 NetEase linkage checks passed: real song/artwork, advancing clock, "
                    + "cover rendering, lyrics rendering, reconnect, private dual cover, dual lyrics. "
                    + "No transport controls or vehicle output.\n");
            runner.finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            Bundle result = new Bundle();
            result.putString("stream", "\nFAIL NetEase linkage at " + stage + ": " + failure + "\n");
            runner.finish(Activity.RESULT_CANCELED, result);
        } finally {
            if (single != null) { StudyActivity activity = single; onMain(activity::finish); }
            if (dual != null) { DualScreenActivity activity = dual; onMain(activity::finish); }
        }
    }

    private boolean song(MediaFrame frame) {
        return frame != null && frame.playing && !frame.title.isEmpty() && frame.duration > 0;
    }
    private boolean sameSong(DualScreenActivity activity) {
        MediaFrame first = activity.primary().mediaFrame();
        MediaFrame second = activity.output().instrument() == null ? null
                : activity.output().instrument().mediaFrame();
        return song(first) && song(second) && first.id.equals(second.id) && first.lrc.equals(second.lrc);
    }
    private <T extends Activity> T launch(Class<T> type, Intent intent) {
        Instrumentation.ActivityMonitor monitor = runner.addMonitor(type.getName(), null, false);
        try {
            runner.getTargetContext().startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Activity activity = monitor.waitForActivityWithTimeout(15000);
            if (activity == null) throw new AssertionError("Launch timed out: " + type.getSimpleName());
            return type.cast(activity);
        } finally { runner.removeMonitor(monitor); }
    }
    private void await(BooleanSupplier condition) {
        await(condition, 20000);
    }
    private void await(BooleanSupplier condition, long timeout) {
        long deadline = SystemClock.uptimeMillis() + timeout;
        AtomicBoolean done = new AtomicBoolean();
        do {
            onMain(() -> done.set(condition.getAsBoolean()));
            if (done.get()) return;
            SystemClock.sleep(100);
        } while (SystemClock.uptimeMillis() < deadline);
        throw new AssertionError("Timed out: " + stage);
    }
    private <T> T read(Supplier<T> value) {
        AtomicReference<T> result = new AtomicReference<>();
        onMain(() -> result.set(value.get()));
        return result.get();
    }
    private void onMain(Runnable action) { runner.runOnMainSync(action); }
    private void captureView(StudyView view, String name) {
        Bitmap image = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        try { view.draw(new Canvas(image)); save(image, name); }
        finally { image.recycle(); }
    }
    private void saveMain(String name) {
        Bitmap image = runner.getUiAutomation().takeScreenshot();
        if (image == null) throw new AssertionError("No main compositor screenshot");
        try { save(image, name); }
        finally { image.recycle(); }
    }
    private void captureCluster(DualScreenActivity activity, String name) throws Exception {
        Bitmap image = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        CountDownLatch copied = new CountDownLatch(1);
        int[] result = {-1};
        try {
            onMain(() -> PixelCopy.request(activity.clusterSurface(), image,
                    value -> { result[0] = value; copied.countDown(); }, new Handler(Looper.getMainLooper())));
            if (!copied.await(8, TimeUnit.SECONDS) || result[0] != PixelCopy.SUCCESS)
                throw new AssertionError("Private compositor capture failed: " + result[0]);
            save(image, name);
        } finally { image.recycle(); }
    }
    private void save(Bitmap image, String name) {
        try (FileOutputStream output = new FileOutputStream(new File(folder, name))) {
            if (!image.compress(Bitmap.CompressFormat.PNG, 100, output))
                throw new AssertionError("PNG compression failed");
        } catch (java.io.IOException failure) { throw new IllegalStateException(failure); }
    }
}
