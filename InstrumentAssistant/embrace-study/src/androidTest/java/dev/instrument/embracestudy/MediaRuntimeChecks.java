package dev.instrument.embracestudy;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.SystemClock;
import dev.instrument.recovered.EmbraceGeometry;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/**
 * Real-player read-only checks, invoked only on the guarded emulator.
 *
 * <p>Driver decision (v0.6.178): song tests must use QQ Music, NetEase Cloud Music,
 * Salt Player / 椒盐音乐 or Luna Music / 汽水音乐. The local test player is never
 * started here, and the application no longer requests its signature permission.</p>
 */
final class MediaRuntimeChecks {
    private Instrumentation runner;
    private String stage = "real player catalog";
    void run(Instrumentation instrument) {
        runner = instrument;
        StudyActivity screen = null;
        try {
            final String pkg = getTargetContext().getPackageName();
            if (getTargetContext().getPackageManager().checkPermission(
                    "dev.instrument.testplayer.ACCESS_SESSION", pkg)
                    == PackageManager.PERMISSION_GRANTED)
                throw new AssertionError("Local test-player permission must stay removed");
            for (String player : new String[] { "com.tencent.qqmusiccar",
                    "com.netease.cloudmusic.iot", "com.salt.music", "com.luna.music.car" }) {
                if (MediaSessionBridge.knownPlayer(player).isEmpty())
                    throw new AssertionError("Real player missing a fixed label: " + player);
            }
            for (String key : MediaFrame.LYRIC_KEYS) {
                if (key.contains("dev.instrument.testplayer"))
                    throw new AssertionError("Local test-player lyric key must stay removed");
            }
            stage = "read-only waiting state";
            screen = (StudyActivity) startActivitySync(new Intent(getTargetContext(), StudyActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            StudyActivity activity = screen;
            await(() -> activity.preview() != null);
            if (frame(activity) != null)
                throw new AssertionError("Waiting state must not invent a media frame");
            String waiting = activity.getString(R.string.media_session_waiting);
            if (!waiting.contains("QQ") || !waiting.contains("网易云")
                    || !waiting.contains("椒盐") || !waiting.contains("汽水"))
                throw new AssertionError("Waiting notice must name the four real players");
            int[] firstLayout = checkInstruments(activity);

            stage = "cover/lyric toggle with fixed instruments";
            runOnMainSync(() -> { activity.preview().setLyrics(true); activity.preview().setPlaying(!activity.preview().isPlaying()); });
            SystemClock.sleep(600);
            if (!Arrays.equals(firstLayout, checkInstruments(activity)))
                throw new AssertionError("Changing lyrics/playback moved the instruments");
            runOnMainSync(() -> { activity.preview().setLyrics(false); activity.preview().setPlaying(!activity.preview().isPlaying()); });
            SystemClock.sleep(600);
            if (!Arrays.equals(firstLayout, checkInstruments(activity)))
                throw new AssertionError("Cover mode moved the instruments");
            if (frame(activity) != null)
                throw new AssertionError("Local playback demo must not publish a media frame");

            Bundle result = new Bundle();
            result.putString("stream", "\n4 real-player read-only checks passed: fixed label catalog, "
                    + "no local test-player permission/key, four-player waiting notice, cover/lyric "
                    + "toggle with fixed instruments. viewport/markers=" + Arrays.toString(firstLayout)
                    + ". QQ Music / NetEase Cloud Music / Salt Player / Luna Music only, no vehicle output.\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            Bundle result = new Bundle();
            result.putString("stream", "\nFAIL at " + stage + ": " + failure + "\n");
            finish(Activity.RESULT_CANCELED, result);
        } finally {
            if (screen != null) { StudyActivity activity = screen; runOnMainSync(activity::finish); }
        }
    }

    private void await(BooleanSupplier condition) {
        long deadline = SystemClock.uptimeMillis() + 10000;
        AtomicBoolean done = new AtomicBoolean();
        do {
            runOnMainSync(() -> done.set(condition.getAsBoolean()));
            if (done.get()) return;
            SystemClock.sleep(100);
        } while (SystemClock.uptimeMillis() < deadline);
        throw new AssertionError("Timed out waiting for read-only media state");
    }
    private MediaFrame frame(StudyActivity activity) {
        AtomicReference<MediaFrame> value = new AtomicReference<>();
        runOnMainSync(() -> value.set(activity.preview().mediaFrame()));
        return value.get();
    }
    private int[] checkInstruments(StudyActivity activity) {
        AtomicReference<int[]> layout = new AtomicReference<>();
        runOnMainSync(() -> {
            StudyView view = activity.preview();
            int width = view.getWidth(), height = view.getHeight();
            Bitmap frame = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            try {
                view.draw(new Canvas(frame));
                if (!view.isInset()) throw new AssertionError("Preview left the fixed inset layout");
                EmbraceGeometry geometry = EmbraceGeometry.INSET;
                float scale = Math.min(width / 1920f, height / 720f);
                float dx = (width - 1920 * scale) / 2, dy = (height - 720 * scale) / 2;
                int lx = Math.round(dx + geometry.x(96f / 260, 0, false) * scale);
                int ly = Math.round(dy + geometry.y(96f / 260, 0, false) * scale);
                int rx = Math.round(dx + geometry.x(3400f / 8000, 0, true) * scale);
                int ry = Math.round(dy + geometry.y(3400f / 8000, 0, true) * scale);
                for (int[] point : new int[][] {{lx, ly}, {rx, ry}}) {
                    int pixel = frame.getPixel(point[0], point[1]);
                    if (((pixel >> 16) & 255) < 240 || ((pixel >> 8) & 255) < 240 || (pixel & 255) < 240)
                        throw new AssertionError("Demo indicator is not at its fixed position");
                }
                for (float fraction = .66f; fraction < .8f; fraction += .01f) {
                    int x = Math.round(dx + geometry.x(fraction, 0, true) * scale);
                    int y = Math.round(dy + geometry.y(fraction, 0, true) * scale);
                    int brightest = 0;
                    for (int oy = -1; oy <= 1; oy++)
                        for (int ox = -1; ox <= 1; ox++)
                            brightest = Math.max(brightest, frame.getPixel(x + ox, y + oy) & 255);
                    if (brightest < 25) throw new AssertionError("Right arc still has a gap at " + fraction);
                }
                int[] origin = new int[2];
                view.getLocationOnScreen(origin);
                layout.set(new int[] {origin[0], origin[1], width, height,
                        origin[0] + lx, origin[1] + ly, origin[0] + rx, origin[1] + ry});
            } finally { frame.recycle(); }
        });
        return layout.get();
    }
    private android.content.Context getTargetContext() { return runner.getTargetContext(); }
    private Activity startActivitySync(Intent intent) { return runner.startActivitySync(intent); }
    private void runOnMainSync(Runnable action) { runner.runOnMainSync(action); }
    private void finish(int code, Bundle result) { runner.finish(code, result); }
}
