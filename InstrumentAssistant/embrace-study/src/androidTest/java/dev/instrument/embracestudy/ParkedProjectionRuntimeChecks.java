package dev.instrument.embracestudy;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;

/** Checks actual compositor output, only on a private display owned by this emulator test. */
final class ParkedProjectionRuntimeChecks {
    private Instrumentation runner;
    private final Object frameLock = new Object();
    private Bitmap latest;
    private volatile String frameError;

    void run(Instrumentation instrumentation) {
        runner = instrumentation;
        ParkedProjectionActivity page = null;
        CarCompatibilityActivity info = null;
        VirtualDisplay display = null;
        ImageReader reader = null;
        HandlerThread frames = null;
        try {
            if (Build.VERSION.SDK_INT != 28 || !SimulatorGate.allowed())
                throw new AssertionError("Android 9 emulator only");
            frames = new HandlerThread("projection-test-frames");
            frames.start();
            reader = ImageReader.newInstance(1920, 1080, PixelFormat.RGBA_8888, 3);
            reader.setOnImageAvailableListener(this::readFrame, new Handler(frames.getLooper()));
            DisplayManager manager = runner.getTargetContext().getSystemService(DisplayManager.class);
            display = manager.createVirtualDisplay("Owned parked projection test", 1920, 1080, 320,
                    reader.getSurface(), DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
                            | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY);
            if (display == null) throw new AssertionError("Private virtual display unavailable");
            int id = display.getDisplay().getDisplayId();
            int displayFlags = display.getDisplay().getFlags();
            if ((displayFlags & Display.FLAG_PRIVATE) == 0)
                throw new AssertionError("Test display is not private");
            info = (CarCompatibilityActivity) runner.startActivitySync(new Intent(
                    runner.getTargetContext(), CarCompatibilityActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            CarCompatibilityActivity entry = info;
            Instrumentation.ActivityMonitor monitor = runner.addMonitor(
                    ParkedProjectionActivity.class.getName(), null, false);
            try {
                main(() -> button(entry, "停车投屏测试").performClick());
                page = (ParkedProjectionActivity) monitor.waitForActivityWithTimeout(15000);
                if (page == null) throw new AssertionError("Projection entry did not launch");
            } finally { runner.removeMonitor(monitor); }
            ParkedProjectionActivity screen = page;
            await(() -> screen.hasWindowFocus());
            main(() -> {
                if (screen.output().isShowing() || screen.output().displayId() != -1)
                    throw new AssertionError("Automatic projection");
                if (screen.output().start(Display.DEFAULT_DISPLAY, true)
                        || screen.output().start(id, false))
                    throw new AssertionError("Unsafe target/confirmation accepted");
            });
            clickTarget(screen, id);
            await(() -> screen.output().isShowing());
            captureUi("projection-selection.png");
            start(screen, id);
            final int[] windowType = new int[1];
            main(() -> {
                WindowManager.LayoutParams attrs = screen.output().presentation().getWindow().getAttributes();
                windowType[0] = attrs.type;
                // Framework presentation types are hidden SDK constants; never set them in production.
                if ((attrs.type != 2030 && attrs.type != 2037)
                        || attrs.width <= 0 || attrs.width > 600 || attrs.height <= 0 || attrs.height > 140
                        || attrs.x != 660 || attrs.y != 40 || attrs.gravity != (Gravity.TOP | Gravity.LEFT)
                        || (attrs.flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND) != 0)
                    throw new AssertionError("Unbounded/nonstandard owned presentation window: type="
                            + attrs.type + " size=" + attrs.width + "x" + attrs.height + " flags=" + attrs.flags);
                ViewGroup content = screen.output().presentation().findViewById(android.R.id.content);
                String text = ((TextView) content.getChildAt(0)).getText().toString();
                if (!text.contains("无车辆数据") || text.contains("3400") || text.contains("96"))
                    throw new AssertionError("Test card contains vehicle/demo readings");
            });
            Bitmap composed = awaitCard(660, 40);
            int[] bounds;
            try {
                bounds = cardBounds(composed);
                save(composed, "projection-compositor.png");
            } finally { composed.recycle(); }
            captureUi("projection-submitted.png");
            main(() -> {
                if (!screen.output().preset(1) || screen.output().placement().y != 290)
                    throw new AssertionError("720 viewport center incorrect");
            });
            Bitmap upper = awaitCard(660, 290);
            try { save(upper, "projection-upper720.png"); } finally { upper.recycle(); }
            main(() -> {
                if (!screen.output().move(0, -40) || screen.output().placement().y != 250)
                    throw new AssertionError("Pixel move failed");
            });
            Bitmap adjusted = awaitCard(660, 250);
            try { save(adjusted, "projection-adjusted.png"); } finally { adjusted.recycle(); }
            SystemClock.sleep(16_000);
            main(() -> {
                if (!screen.output().isShowing())
                    throw new AssertionError("Projection stopped before manual action");
                screen.output().stop();
            });
            start(screen, id);
            main(() -> screen.output().visualResult(true));
            await(() -> !screen.output().isShowing());
            main(() -> {
                org.json.JSONArray records = AssistantEvidence.projections(screen);
                if (!records.optJSONObject(records.length() - 1).optString("outcome")
                        .equals("user_reports_card_visible_only")) throw new AssertionError("Missing visual evidence");
            });
            start(screen, id);
            main(() -> button(screen, "立即停止测试").performClick());
            await(() -> !screen.output().isShowing());
            start(screen, id);
            main(screen::onBackPressed);
            await(() -> screen.isFinishing() && !screen.output().isShowing());
            page = (ParkedProjectionActivity) runner.startActivitySync(new Intent(
                    runner.getTargetContext(), ParkedProjectionActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            ParkedProjectionActivity removalScreen = page;
            await(removalScreen::hasWindowFocus);
            start(removalScreen, id);
            display.release();
            display = null;
            await(() -> !removalScreen.output().isShowing());
            JSONObject facts = new JSONObject();
            facts.put("android_api", Build.VERSION.SDK_INT);
            facts.put("runtime_checks_passed", 10);
            facts.put("scope_package", runner.getTargetContext().getPackageName());
            facts.put("owned_private_virtual_display_only", true);
            facts.put("actual_compositor_frame_verified", true);
            facts.put("card_bounds", new org.json.JSONArray(bounds));
            facts.put("tested_display_density_dpi", 320);
            facts.put("pixel_position_and_720_viewport_verified", true);
            facts.put("window_type", windowType[0]);
            facts.put("display_flags", displayFlags);
            facts.put("automatic_output", false);
            facts.put("vehicle_data_projected", false);
            facts.put("physical_instrument_verified", false);
            facts.put("vehicle_connected", false);
            try (FileOutputStream out = new FileOutputStream(new File(folder(), "projection.json"))) {
                out.write(facts.toString(2).getBytes(StandardCharsets.UTF_8));
            }
            Bundle result = new Bundle();
            result.putString("stream", "\n10 projection runtime checks passed: entry/guards, cancel, bounded compositor "
                    + "card, 320dpi pixel geometry, 720 viewport/move, visual evidence, persistent session, manual stop, page exit, display removal. "
                    + "Android 9 private virtual display only.\n");
            runner.finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            Bundle result = new Bundle();
            java.io.StringWriter trace = new java.io.StringWriter();
            failure.printStackTrace(new java.io.PrintWriter(trace));
            result.putString("stream", "\nFAIL projection: " + trace + "\n");
            runner.finish(Activity.RESULT_CANCELED, result);
        } finally {
            if (page != null) { ParkedProjectionActivity screen = page; runner.runOnMainSync(screen::finish); }
            if (info != null) { CarCompatibilityActivity screen = info; runner.runOnMainSync(screen::finish); }
            if (display != null) display.release();
            if (frames != null) {
                frames.quitSafely();
                try { frames.join(5000); } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            }
            if (reader != null) reader.close();
            synchronized (frameLock) { if (latest != null) { latest.recycle(); latest = null; } }
        }
    }

    private void readFrame(ImageReader reader) {
        try (Image image = reader.acquireLatestImage()) {
            if (image == null) return;
            Image.Plane plane = image.getPlanes()[0];
            if (plane.getPixelStride() != 4) throw new IllegalStateException("Unexpected RGBA stride");
            int paddedWidth = plane.getRowStride() / 4;
            Bitmap padded = Bitmap.createBitmap(paddedWidth, image.getHeight(), Bitmap.Config.ARGB_8888);
            Bitmap cropped;
            try {
                padded.copyPixelsFromBuffer(plane.getBuffer());
                cropped = Bitmap.createBitmap(padded, 0, 0, image.getWidth(), image.getHeight());
                if (cropped == padded) cropped = padded.copy(Bitmap.Config.ARGB_8888, false);
            } finally { padded.recycle(); }
            synchronized (frameLock) {
                if (latest != null) latest.recycle();
                latest = cropped;
            }
        } catch (RuntimeException failure) { frameError = failure.toString(); }
    }

    private Bitmap awaitCard(int x, int y) {
        long deadline = SystemClock.uptimeMillis() + 5000;
        do {
            if (frameError != null) throw new AssertionError(frameError);
            synchronized (frameLock) {
                if (latest != null) {
                    try {
                        int[] bounds = cardBounds(latest);
                        if (bounds[0] == x && bounds[1] == y && bounds[2] == x + 599 && bounds[3] == y + 139)
                            return latest.copy(Bitmap.Config.ARGB_8888, false);
                    }
                    catch (AssertionError notReady) { /* Wait for SurfaceFlinger to submit the test card. */ }
                }
            }
            SystemClock.sleep(50);
        } while (SystemClock.uptimeMillis() < deadline);
        throw new AssertionError("No bounded test card in compositor frame");
    }

    private static int[] cardBounds(Bitmap image) {
        int left = image.getWidth(), top = image.getHeight(), right = -1, bottom = -1, pixels = 0;
        int[] row = new int[image.getWidth()];
        for (int y = 0; y < image.getHeight(); y++) {
            image.getPixels(row, 0, row.length, 0, y, row.length, 1);
            for (int x = 0; x < row.length; x++) {
                if ((row[x] & 0x00ffffff) == 0x193946) {
                    left = Math.min(left, x); right = Math.max(right, x);
                    top = Math.min(top, y); bottom = Math.max(bottom, y); pixels++;
                }
            }
        }
        if (pixels < 1000 || right - left + 1 > 600 || bottom - top + 1 > 140
                || left < 0 || top < 0 || right >= image.getWidth() || bottom >= image.getHeight())
            throw new AssertionError("Missing/full-screen/oversized test card: " + left + "," + top + "," + right + "," + bottom);
        return new int[] { left, top, right, bottom };
    }

    private void start(ParkedProjectionActivity screen, int id) {
        main(() -> {
            if (!selectPositionCard(screen.findViewById(android.R.id.content),
                    screen.getResources().getStringArray(R.array.projection_content_modes)[0]))
                throw new AssertionError("Position-card mode selector not found");
        });
        clickTarget(screen, id);
        await(() -> screen.output().isShowing());
    }

    private static boolean selectPositionCard(View view, String firstItem) {
        if (view instanceof android.widget.Spinner) {
            android.widget.Spinner spinner = (android.widget.Spinner) view;
            if (spinner.getAdapter() != null && firstItem.equals(String.valueOf(spinner.getAdapter().getItem(0)))) {
                spinner.setSelection(0);
                return true;
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++)
                if (selectPositionCard(group.getChildAt(i), firstItem)) return true;
        }
        return false;
    }

    private void clickTarget(ParkedProjectionActivity screen, int id) {
        main(() -> {
            screen.refreshDisplays();
            button(screen, screen.getString(R.string.projection_target, id, 1920, 1080)).performClick();
        });
    }

    private static Button button(Activity screen, String text) {
        Button found = findButton(screen.findViewById(android.R.id.content), text);
        if (found == null) throw new AssertionError("No button: " + text);
        return found;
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

    private void await(BooleanSupplier condition) { await(condition, 15000); }
    private void await(BooleanSupplier condition, long timeout) {
        long deadline = SystemClock.uptimeMillis() + timeout;
        AtomicBoolean ready = new AtomicBoolean();
        do {
            main(() -> ready.set(condition.getAsBoolean()));
            if (ready.get()) return;
            SystemClock.sleep(50);
        } while (SystemClock.uptimeMillis() < deadline);
        throw new AssertionError("State did not become ready");
    }

    private void main(Runnable work) {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        runner.runOnMainSync(() -> {
            try { work.run(); } catch (Throwable problem) { failure.set(problem); }
        });
        if (failure.get() != null) throw new AssertionError("Main-thread check failed", failure.get());
    }

    private File folder() {
        File folder = new File(runner.getTargetContext().getFilesDir(), "projection-checks");
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IllegalStateException("No result directory");
        return folder;
    }

    private void captureUi(String name) throws Exception {
        runner.waitForIdleSync();
        SystemClock.sleep(300);
        Bitmap image = runner.getUiAutomation().takeScreenshot();
        if (image == null) throw new AssertionError("No UI capture");
        try { save(image, name); } finally { image.recycle(); }
    }

    private void save(Bitmap image, String name) throws Exception {
        try (FileOutputStream out = new FileOutputStream(new File(folder(), name))) {
            if (!image.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new AssertionError("PNG failed");
        }
    }
}
