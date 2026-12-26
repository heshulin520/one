package dev.instrument.embracestudy;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.Presentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.drawable.ColorDrawable;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.MediaMetadata;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.Display;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

/** Compositor fixtures on an owned API28 display, not live vehicle or music verification. */
final class ParkedThemeRuntimeChecks {
    private static final int UNDERLAY = 0xff153326;
    private final Object lock = new Object();
    private Bitmap latest;
    private volatile String frameError;
    private Instrumentation runner;

    void run(Instrumentation instrumentation) {
        runner = instrumentation;
        ParkedProjectionActivity page = null;
        VirtualDisplay display = null;
        Presentation underlay = null;
        ImageReader reader = null;
        HandlerThread thread = null;
        Bitmap artwork = null;
        try {
            if (Build.VERSION.SDK_INT != 28 || !SimulatorGate.allowed())
                throw new AssertionError("Only an Android 9 simulator");
            thread = new HandlerThread("parked-theme-fixtures");
            thread.start();
            reader = ImageReader.newInstance(1920, 1080, PixelFormat.RGBA_8888, 3);
            reader.setOnImageAvailableListener(this::readFrame, new Handler(thread.getLooper()));
            display = runner.getTargetContext().getSystemService(DisplayManager.class)
                    .createVirtualDisplay("Owned parked theme fixture", 1920, 1080, 320, reader.getSurface(),
                            DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
                                    | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY);
            if (display == null || (display.getDisplay().getFlags() & Display.FLAG_PRIVATE) == 0)
                throw new AssertionError("No owned private display");
            int id = display.getDisplay().getDisplayId();
            page = (ParkedProjectionActivity) runner.startActivitySync(new Intent(
                    runner.getTargetContext(), ParkedProjectionActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            ParkedProjectionActivity screen = page;
            AtomicReference<Presentation> background = new AtomicReference<>();
            VirtualDisplay target = display;
            main(() -> {
                Presentation base = new Presentation(screen, target.getDisplay(), R.style.StudyTheme);
                base.show();
                base.getWindow().setBackgroundDrawable(new ColorDrawable(UNDERLAY));
                base.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                base.getWindow().setLayout(1920, 1080);
                TextView label = new TextView(base.getContext());
                label.setText("SIMULATOR UNDERLAY / NOT OEM WARNINGS");
                label.setTextColor(0xffffffff);
                label.setGravity(Gravity.BOTTOM);
                base.setContentView(label);
                background.set(base);
                if (screen.output().isShowing()) throw new AssertionError("Automatic output");
                if (screen.output().start(id, false, true, true, false, false))
                    throw new AssertionError("Unconfirmed parking accepted");
            });
            underlay = background.get();
            main(() -> {
                if (!screen.output().start(id, true, true, true, false, false))
                    throw new AssertionError(screen.output().message());
                WindowManager.LayoutParams attrs = screen.output().attributes();
                if (attrs.width != 1440 || attrs.height != 540 || attrs.x != 240 || attrs.y != 90
                        || (attrs.flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND) != 0)
                    throw new AssertionError("Incorrect physical-pixel geometry");
                if (!"parked-no-song".equals(screen.output().themeView().mediaFrame().id))
                    throw new AssertionError("Offline/demo song on output");
            });
            Bitmap empty = awaitTheme(false);
            try { save(empty, "theme-empty.png"); } finally { empty.recycle(); }
            artwork = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
            artwork.eraseColor(0xffff6626);
            MediaFrame fixture = new MediaFrame(new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "simulator-fixture")
                    .putString(MediaMetadata.METADATA_KEY_TITLE, "模拟器封面测试 / 非实车音乐")
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, "隔离测试素材")
                    .putString("android.media.metadata.LYRIC", "[00:00.00]模拟歌词，仅用于验证绘制\n[00:05.00]非真实车机连接")
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, 60000)
                    .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork).build(), null);
            main(() -> screen.output().themeView().setParkedMedia(fixture));
            Bitmap composed = awaitTheme(true);
            try { save(composed, "theme-cover.png"); } finally { composed.recycle(); }
            main(() -> {
                if (screen.output().themeView().getWidth() != 1440 || screen.output().themeView().getHeight() != 540)
                    throw new AssertionError("Requested window size differs from measured theme");
                screen.output().themeView().setLyrics(true);
                if (screen.output().themeView().mediaFrame().lrc.isEmpty())
                    throw new AssertionError("Fixture lyrics missing");
                if (!screen.output().preset(1) || screen.output().placement().width != 1440)
                    throw new AssertionError("Theme size lost during calibration");
            });
            SystemClock.sleep(1200);
            synchronized (lock) { if (latest != null) latest.recycle(); latest = null; }
            Bitmap lyrics = awaitTheme(true);
            try { save(lyrics, "theme-lyrics.png"); } finally { lyrics.recycle(); }
            SystemClock.sleep(16_000);
            if (!showing(screen)) throw new AssertionError("Theme stopped before manual action");
            main(screen.output()::stop);
            main(() -> {
                if (screen.output().themeView() != null) throw new AssertionError("Theme retained after manual stop");
                if (!screen.output().start(id, true, true, true, true, true))
                    throw new AssertionError("Authorized overlay failed: " + screen.output().message());
                if (screen.output().attributes().type != WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
                    throw new AssertionError("Unexpected overlay type");
                screen.output().themeView().setParkedMedia(fixture);
            });
            Bitmap overlay = awaitTheme(true);
            try { save(overlay, "theme-overlay.png"); } finally { overlay.recycle(); }
            main(screen.output()::stop);
            if (showing(screen)) throw new AssertionError("Manual stop failed");
            main(() -> {
                if (!screen.output().start(id, true, true, true, false, false, false, true))
                    throw new AssertionError(screen.output().message());
                WindowManager.LayoutParams attrs = screen.output().attributes();
                if (attrs.width != 1920 || attrs.height != 720 || attrs.x != 0 || attrs.y != 0)
                    throw new AssertionError("Full theme not at physical origin");
                screen.output().themeView().setParkedMedia(fixture);
            });
            Bitmap full = awaitTheme(true, true);
            try { save(full, "theme-full.png"); } finally { full.recycle(); }
            main(() -> {
                if (screen.output().themeView().getWidth() != 1920 || screen.output().themeView().getHeight() != 720)
                    throw new AssertionError("Full theme measured size differs from requested pixels");
                screen.output().stop();
            });
            main(() -> {
                if (!screen.output().start(id, true, true, true, false, false, false, true, true))
                    throw new AssertionError(screen.output().message());
                if (!screen.output().themeView().isParkedFit() || screen.output().attributes().type != 2037
                        || screen.output().attributes().width != 1920 || screen.output().attributes().height != 720)
                    throw new AssertionError("Fit changed window size or priority");
                screen.output().themeView().setParkedMedia(fixture);
            });
            Bitmap fitted = awaitFitted(1);
            try { save(fitted, "theme-fit-orange.png"); } finally { fitted.recycle(); }
            Bitmap blueCover = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
            try {
                blueCover.eraseColor(0xff267eff);
                MediaFrame blueFixture = new MediaFrame(new MediaMetadata.Builder()
                        .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "blue-fixture")
                        .putString(MediaMetadata.METADATA_KEY_TITLE, "模拟器蓝色封面 / 非实车音乐")
                        .putString("android.media.metadata.LYRIC", "[00:00.00]换色与歌词测试")
                        .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, blueCover).build(), null);
                main(() -> screen.output().themeView().setParkedMedia(blueFixture));
                Bitmap blue = awaitFitted(2);
                try { save(blue, "theme-fit-blue.png"); } finally { blue.recycle(); }
                main(() -> screen.output().themeView().setLyrics(true));
                Bitmap fittedLyrics = awaitFitted(2);
                try { save(fittedLyrics, "theme-fit-lyrics.png"); } finally { fittedLyrics.recycle(); }
                main(() -> screen.output().themeView().setParkedMedia(null));
                Bitmap missingCover = awaitFitted(0);
                try { save(missingCover, "theme-fit-missing.png"); } finally { missingCover.recycle(); }
            } finally { blueCover.recycle(); }
            main(screen.output()::stop);
            main(() -> {
                if (!screen.output().start(id, true, true, false, false, false))
                    throw new AssertionError(screen.output().message());
            });
            display.release();
            display = null;
            SystemClock.sleep(300);
            if (showing(screen)) throw new AssertionError("Display removal did not stop theme");
            JSONObject facts = new JSONObject().put("android_api", 28).put("runtime_checks_passed", 15)
                    .put("owned_private_virtual_display_only", true).put("tested_density_dpi", 320)
                    .put("standard_theme_compositor_verified", true).put("overlay_2038_compositor_verified", true)
                    .put("transparent_perimeter_underlay_visible", true).put("theme_width_px", 1440)
                    .put("theme_height_px", 540).put("fixture_artwork_and_lyrics_only", true)
                    .put("full_width_origin_compositor_verified", true)
                    .put("full_width_measured_px", 1920).put("full_height_measured_px", 720)
                    .put("fitted_content_scale", .78).put("fitted_header_footer_clear", true)
                    .put("blue_orange_backdrop_switch_verified", true)
                    .put("missing_artwork_backdrop_clear_verified", true)
                    .put("live_netease_connection_verified", false).put("vehicle_connected", false)
                    .put("physical_instrument_verified", false).put("oem_warning_coexistence_verified", false);
            try (FileOutputStream out = new FileOutputStream(new File(folder(), "theme.json"))) {
                out.write(facts.toString(2).getBytes(StandardCharsets.UTF_8));
            }
            Bundle result = new Bundle();
            result.putString("stream", "\n15 parked theme runtime checks passed: guards, geometry, empty player, "
                    + "composited cover, transparent underlay, lyrics fixture, persistent session, authorized overlay/stop, full origin, removal. "
                    + "fitted geometry, fitted orange, blue switch, fitted lyrics, missing artwork. "
                    + "API28 isolated simulator only.\n");
            runner.finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            java.io.StringWriter trace = new java.io.StringWriter();
            failure.printStackTrace(new java.io.PrintWriter(trace));
            Bundle result = new Bundle();
            result.putString("stream", "\nFAIL parked theme: " + trace + "\n");
            runner.finish(Activity.RESULT_CANCELED, result);
        } finally {
            if (page != null) { ParkedProjectionActivity screen = page; runner.runOnMainSync(screen::finish); }
            if (underlay != null) { Presentation base = underlay; runner.runOnMainSync(base::dismiss); }
            if (display != null) display.release();
            if (thread != null) {
                thread.quitSafely();
                try { thread.join(5000); } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            }
            if (reader != null) reader.close();
            synchronized (lock) { if (latest != null) latest.recycle(); latest = null; }
            if (artwork != null) artwork.recycle();
        }
    }

    private boolean showing(ParkedProjectionActivity page) {
        AtomicReference<Boolean> result = new AtomicReference<>();
        main(() -> result.set(page.output().isShowing()));
        return result.get();
    }

    private void main(Runnable action) {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        runner.runOnMainSync(() -> { try { action.run(); } catch (Throwable e) { failure.set(e); } });
        if (failure.get() != null) throw new AssertionError("Main check", failure.get());
    }

    private void readFrame(ImageReader reader) {
        try (Image image = reader.acquireLatestImage()) {
            if (image == null) return;
            Image.Plane plane = image.getPlanes()[0];
            if (plane.getPixelStride() != 4) throw new IllegalStateException("Unexpected pixel stride");
            Bitmap padded = Bitmap.createBitmap(plane.getRowStride() / 4, image.getHeight(), Bitmap.Config.ARGB_8888);
            Bitmap copy;
            try {
                padded.copyPixelsFromBuffer(plane.getBuffer());
                Bitmap cropped = Bitmap.createBitmap(padded, 0, 0, image.getWidth(), image.getHeight());
                copy = cropped.copy(Bitmap.Config.ARGB_8888, false);
                if (cropped != padded) cropped.recycle();
            } finally { padded.recycle(); }
            synchronized (lock) { if (latest != null) latest.recycle(); latest = copy; }
        } catch (RuntimeException failure) { frameError = failure.toString(); }
    }

    private Bitmap awaitTheme(boolean cover) {
        return awaitTheme(cover, false);
    }

    private Bitmap awaitFitted(int color) {
        synchronized (lock) { if (latest != null) latest.recycle(); latest = null; }
        long readyAt = SystemClock.uptimeMillis() + 2800;
        long until = readyAt + 3000;
        do {
            if (frameError != null) throw new AssertionError(frameError);
            synchronized (lock) {
                if (SystemClock.uptimeMillis() >= readyAt && latest != null) {
                    boolean reserves = true;
                    for (int y : new int[] {20, 80, 100, 680, 710})
                        for (int x = 220; x < 1700; x += 37)
                            reserves &= latest.getPixel(x, y) == UNDERLAY;
                    int sample = latest.getPixel(700, 380);
                    int red = (sample >> 16) & 255, blue = sample & 255;
                    boolean tint = color == 0 ? sample == UNDERLAY
                            : color == 1 ? red > blue + 25 : blue > red + 25;
                    if (reserves && tint) return latest.copy(Bitmap.Config.ARGB_8888, false);
                }
            }
            SystemClock.sleep(50);
        } while (SystemClock.uptimeMillis() < until);
        throw new AssertionError("Fitted color/header/footer compositor mismatch: " + color);
    }

    private Bitmap awaitTheme(boolean cover, boolean full) {
        long readyAt = SystemClock.uptimeMillis() + (full ? StudyScene.ENTRANCE_MILLIS + 200 : 0);
        long until = SystemClock.uptimeMillis() + 5000;
        do {
            if (frameError != null) throw new AssertionError(frameError);
            synchronized (lock) {
                if (SystemClock.uptimeMillis() >= readyAt && latest != null && latest.getPixel(100, 360) == UNDERLAY
                        && latest.getPixel(full ? 1800 : 300, full ? 700 : 360) == UNDERLAY
                        && latest.getPixel(full ? 960 : 1600, full ? 900 : 700) == UNDERLAY) {
                    int changed = 0;
                    for (int y = 180; y < 600; y += 5)
                        for (int x = 450; x < 1470; x += 5)
                            if (latest.getPixel(x, y) != UNDERLAY) changed++;
                    int center = latest.getPixel(960, 360);
                    boolean artworkPresent = ((center >> 16) & 255) > ((center >> 8) & 255) + 25;
                    if (changed > 40 && (!cover || artworkPresent))
                        return latest.copy(Bitmap.Config.ARGB_8888, false);
                }
            }
            SystemClock.sleep(50);
        } while (SystemClock.uptimeMillis() < until);
        throw new AssertionError("No theme/clear perimeter in actual compositor");
    }

    private File folder() {
        File path = new File(runner.getTargetContext().getFilesDir(), "parked-theme-checks");
        if (!path.isDirectory() && !path.mkdirs()) throw new IllegalStateException("No evidence directory");
        return path;
    }

    private void save(Bitmap bitmap, String name) throws Exception {
        try (FileOutputStream out = new FileOutputStream(new File(folder(), name))) {
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new AssertionError("PNG failed");
        }
    }
}
