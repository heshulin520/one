package dev.instrument.embracestudy;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.PixelCopy;
import dev.instrument.recovered.EmbraceGeometry;
import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/**
 * Real private-display/Presentation/compositor checks; never targets an OEM display.
 *
 * <p>Song tests use QQ Music, NetEase Cloud Music, Salt Player / 椒盐音乐 or Luna Music /
 * 汽水音乐 only (v0.6.178). The local test player is never started here; the waiting state
 * must not invent a media frame.</p>
 */
final class DualRuntimeChecks {
    private Instrumentation runner;
    private String stage = "private display";
    private File folder;

    void run(Instrumentation instrument) {
        runner = instrument;
        DualScreenActivity screen = null;
        Bitmap first = null, second = null, lyrics = null;
        try {
            if (!SimulatorGate.allowed()) throw new AssertionError("Emulator-only test");
            folder = runner.getTargetContext().getExternalFilesDir("dual-screenshots");
            if (folder == null || (!folder.isDirectory() && !folder.mkdirs()))
                throw new IllegalStateException("No dual screenshot folder");
            // startActivitySync waits for global UI idle, which two continuously drawn displays
            // need not reach. Monitor the launched Activity with a bounded wait instead.
            Instrumentation.ActivityMonitor monitor = runner.addMonitor(
                    DualScreenActivity.class.getName(), null, false);
            try {
                runner.getTargetContext().startActivity(new Intent(
                        runner.getTargetContext(), DualScreenActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                screen = (DualScreenActivity) monitor.waitForActivityWithTimeout(12000);
                if (screen == null) throw new AssertionError("Dual Activity launch timed out");
            } finally { runner.removeMonitor(monitor); }
            DualScreenActivity activity = screen;
            DisplayManager manager = runner.getTargetContext().getSystemService(DisplayManager.class);
            await(() -> activity.output() != null && activity.output().isShowing()
                    && activity.output().instrument() != null);
            int firstId = read(() -> activity.output().displayId());
            Display display = manager.getDisplay(firstId);
            DisplayMetrics metrics = new DisplayMetrics();
            display.getRealMetrics(metrics);
            if (firstId == Display.DEFAULT_DISPLAY || metrics.widthPixels != 1920 || metrics.heightPixels != 720
                    || !SimulatedClusterOutput.DISPLAY_NAME.equals(display.getName())
                    || (display.getFlags() & Display.FLAG_PRIVATE) == 0
                    || (display.getFlags() & Display.FLAG_PRESENTATION) == 0)
                throw new AssertionError("Not the expected private app-owned secondary display");

            stage = "real-player read-only waiting state";
            await(() -> bothWaitingForRealPlayers(activity));
            SystemClock.sleep(3500);
            first = capture(activity);
            checkInstrumentPixels(first);
            save(first, "cluster-first-cover.png");
            saveMain("dual-first-main-screen.png");

            stage = "cross-display cover/lyric sync";
            onMain(() -> activity.setLyrics(true));
            await(() -> activity.primary().isLyrics() && activity.output().instrument().isLyrics()
                    && bothWaitingForRealPlayers(activity));
            SystemClock.sleep(700);
            lyrics = capture(activity);
            checkInstrumentPixels(lyrics);
            if (lyrics.sameAs(first)) throw new AssertionError("Lyric mode did not reach the compositor");
            save(lyrics, "cluster-lyrics.png");
            saveMain("dual-lyrics-main-screen.png");
            onMain(() -> activity.setLyrics(false));
            await(() -> !activity.output().instrument().isLyrics()
                    && activity.primary().isInset() && activity.output().instrument().isInset());
            SystemClock.sleep(600);
            second = capture(activity);
            checkInstrumentPixels(second);
            save(second, "cluster-cover-progress.png");
            saveMain("dual-cover-progress.png");

            stage = "cross-display traffic countdown";
            onMain(activity::cycleTrafficCountdown);
            await(() -> activity.primary().trafficCountdown().mode == TrafficLightCountdown.Mode.DEMO
                    && activity.output().instrument().trafficCountdown() == activity.primary().trafficCountdown());
            long trafficStart = read(() -> activity.primary().trafficCountdown().startedAt);
            SystemClock.sleep(400);
            checkTrafficBuffer(activity, TrafficLightCountdown.Phase.RED, "cluster-traffic-red.png");
            saveMain("dual-traffic-red.png");
            SystemClock.sleep(1200);
            onMain(() -> {
                long now = SystemClock.uptimeMillis();
                TrafficLightCountdown main = activity.primary().trafficCountdown();
                TrafficLightCountdown cluster = activity.output().instrument().trafficCountdown();
                if (main.startedAt != trafficStart || main.read(now).seconds >= 30
                        || main.read(now).seconds != cluster.read(now).seconds)
                    throw new AssertionError("Traffic countdown clock is not shared/ticking");
            });

            stage = "traffic hidden/no source";
            onMain(activity::cycleTrafficCountdown);
            await(() -> activity.output().instrument().trafficCountdown().mode == TrafficLightCountdown.Mode.HIDDEN);
            Bitmap hiddenTraffic = capture(activity);
            try {
                if (hiddenTraffic.getPixel(TrafficLightBadge.LEFT + 40, TrafficLightBadge.TOP + 35)
                        == TrafficLightBadge.colorFor(TrafficLightCountdown.Phase.RED))
                    throw new AssertionError("Hidden traffic lamp remains on the actual cluster");
            } finally { hiddenTraffic.recycle(); }
            onMain(activity::cycleTrafficCountdown);
            await(() -> activity.output().instrument().trafficCountdown().mode == TrafficLightCountdown.Mode.WAITING);
            checkTrafficBuffer(activity, TrafficLightCountdown.Phase.UNKNOWN, "cluster-traffic-waiting.png");
            saveMain("dual-traffic-waiting.png");

            stage = "navigation capsule compositor/shared state";
            onMain(() -> {
                activity.cycleTrafficCountdown();
                activity.cycleNavigationCapsule();
            });
            await(() -> activity.primary().navigationRoute().mode == NavigationRoute.Mode.DEMO
                    && activity.output().instrument().navigationRoute() == activity.primary().navigationRoute());
            checkNavigationBuffer(activity, true, "cluster-navigation-capsule.png");
            saveMain("dual-navigation-capsule.png");
            onMain(() -> {
                if (activity.primary().navigationRoute().remainingMeters != 14700
                        || activity.primary().trafficCountdown().mode != TrafficLightCountdown.Mode.DEMO)
                    throw new AssertionError("Capsule interfered with traffic preview");
            });
            stage = "navigation capsule hidden/no source";
            onMain(activity::cycleNavigationCapsule);
            await(() -> activity.output().instrument().navigationRoute().mode == NavigationRoute.Mode.HIDDEN);
            checkNavigationBuffer(activity, false, "cluster-navigation-hidden.png");
            onMain(activity::cycleNavigationCapsule);
            await(() -> activity.output().instrument().navigationRoute().mode == NavigationRoute.Mode.NO_DATA);
            checkNavigationBuffer(activity, false, "cluster-navigation-no-data.png");
            saveMain("dual-navigation-no-data.png");

            stage = "stop/restart";
            onMain(activity::stopSimulation);
            await(() -> !activity.output().isShowing() && manager.getDisplay(firstId) == null);
            onMain(activity::startSimulation);
            await(() -> activity.output().isShowing() && bothWaitingForRealPlayers(activity));
            int secondId = read(() -> activity.output().displayId());
            if (secondId == firstId || secondId == Display.DEFAULT_DISPLAY)
                throw new AssertionError("Virtual display was not released/recreated");

            stage = "background cleanup";
            onMain(activity::finish);
            await(() -> !activity.output().isShowing() && manager.getDisplay(secondId) == null);
            for (Display candidate : manager.getDisplays())
                if (SimulatedClusterOutput.DISPLAY_NAME.equals(candidate.getName()))
                    throw new AssertionError("Private cluster leaked after Activity finish");
            Bundle result = new Bundle();
            result.putString("stream", "\n10 real-player-only dual runtime checks passed: private display, "
                    + "read-only waiting state, cover/lyric compositor sync, traffic clock, traffic hidden/no source, "
                    + "navigation capsule compositor/shared state, capsule hidden/no source, stop/restart, "
                    + "background cleanup. Main=0, private cluster=" + firstId + " then " + secondId
                    + "; actual PixelCopy surface buffers and primary screen captures. No local test player, "
                    + "no vehicle output.\n");
            runner.finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            Bundle result = new Bundle();
            result.putString("stream", "\nFAIL at " + stage + ": " + failure + "\n");
            runner.finish(Activity.RESULT_CANCELED, result);
        } finally {
            if (first != null) first.recycle();
            if (second != null) second.recycle();
            if (lyrics != null) lyrics.recycle();
            if (screen != null) { DualScreenActivity activity = screen; onMain(activity::finish); }
        }
    }

    private boolean bothWaitingForRealPlayers(DualScreenActivity activity) {
        StudyView cluster = activity.output().instrument();
        return cluster != null && cluster.mediaFrame() == null && activity.primary().mediaFrame() == null;
    }
    private Bitmap capture(DualScreenActivity activity) throws Exception {
        Bitmap buffer = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        CountDownLatch copied = new CountDownLatch(1);
        AtomicInteger status = new AtomicInteger(-1);
        onMain(() -> PixelCopy.request(activity.clusterSurface(), buffer, result -> {
            status.set(result);
            copied.countDown();
        }, new Handler(Looper.getMainLooper())));
        if (!copied.await(10, TimeUnit.SECONDS) || status.get() != PixelCopy.SUCCESS) {
            buffer.recycle();
            throw new AssertionError("Compositor copy failed: " + status.get());
        }
        return buffer;
    }
    private void saveMain(String name) throws Exception {
        Bitmap frame = runner.getUiAutomation().takeScreenshot();
        if (frame == null) throw new AssertionError("No actual primary screen screenshot");
        try { save(frame, name); } finally { frame.recycle(); }
    }
    private void save(Bitmap frame, String name) throws Exception {
        try (FileOutputStream output = new FileOutputStream(new File(folder, name))) {
            if (!frame.compress(Bitmap.CompressFormat.PNG, 100, output))
                throw new AssertionError("PNG encoding failed");
        }
    }
    private void checkInstrumentPixels(Bitmap frame) {
        EmbraceGeometry geometry = EmbraceGeometry.INSET;
        for (boolean right : new boolean[] {false, true}) {
            float value = right ? 3400f / 8000 : 96f / 260;
            int x = Math.round(geometry.x(value, 0, right)), y = Math.round(geometry.y(value, 0, right));
            int pixel = frame.getPixel(x, y);
            if (((pixel >> 16) & 255) < 240 || ((pixel >> 8) & 255) < 240 || (pixel & 255) < 240)
                throw new AssertionError("Fixed indicator missing from actual secondary buffer");
        }
        for (float fraction = .66f; fraction < .8f; fraction += .01f) {
            int pixel = frame.getPixel(Math.round(geometry.x(fraction, 0, true)),
                    Math.round(geometry.y(fraction, 0, true)));
            if ((pixel & 255) < 25) throw new AssertionError("Right arc has a gap in secondary buffer");
        }
    }
    private void checkTrafficBuffer(DualScreenActivity activity, TrafficLightCountdown.Phase phase,
            String name) throws Exception {
        Bitmap frame = capture(activity);
        try {
            checkInstrumentPixels(frame);
            if (frame.getPixel(TrafficLightBadge.LEFT + 40, TrafficLightBadge.TOP + 35)
                    != TrafficLightBadge.colorFor(phase))
                throw new AssertionError("Traffic lamp missing/wrong in compositor buffer: " + phase);
            save(frame, name);
        } finally { frame.recycle(); }
    }
    private void checkNavigationBuffer(DualScreenActivity activity, boolean visible, String name) throws Exception {
        // State notifications can precede a frame reaching SurfaceFlinger; verify real buffers,
        // with a bounded retry rather than assuming that main-thread invalidation is synchronous.
        long deadline = SystemClock.uptimeMillis() + 12000;
        do {
            Bitmap frame = capture(activity);
            try {
                boolean red = frame.getPixel(1076, 683) == NavigationCapsulePainter.colorFor(3);
                boolean completed = frame.getPixel(730, 683) == NavigationCapsulePainter.colorFor(10);
                if (visible ? red && completed : !red && !completed) {
                    checkInstrumentPixels(frame);
                    save(frame, name);
                    return;
                }
            } finally { frame.recycle(); }
            SystemClock.sleep(100);
        } while (SystemClock.uptimeMillis() < deadline);
        throw new AssertionError("Navigation capsule did not reach expected compositor visibility: " + visible);
    }
    private void await(BooleanSupplier condition) {
        long deadline = SystemClock.uptimeMillis() + 12000;
        AtomicBoolean done = new AtomicBoolean();
        do {
            onMain(() -> done.set(condition.getAsBoolean()));
            if (done.get()) return;
            SystemClock.sleep(100);
        } while (SystemClock.uptimeMillis() < deadline);
        throw new AssertionError("Timed out waiting for dual-display state");
    }
    private <T> T read(java.util.function.Supplier<T> supplier) {
        AtomicReference<T> value = new AtomicReference<>();
        onMain(() -> value.set(supplier.get()));
        return value.get();
    }
    private void onMain(Runnable action) {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        runner.runOnMainSync(() -> {
            try { action.run(); }
            catch (Throwable problem) { failure.set(problem); }
        });
        if (failure.get() != null) throw new AssertionError("Main-thread check failed", failure.get());
    }
}
