package dev.instrument.embracestudy;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.Locale;

/**
 * Last-resort crash recorder for the head unit. A FATAL on the vehicle often happens with no adb
 * session attached, so the stack trace and a short logcat tail are written to app-owned storage
 * that can be pulled later with {@code adb pull /sdcard/Android/data/dev.instrument.embracestudy/files/crash/}.
 *
 * <p>Installed once from {@link InstrumentAssistantApplication}. Writing is fully defensive: a
 * failure here must never mask the original crash or prevent the platform's default handler from
 * running. The previous handler is always invoked so the process still dies and logcat still gets
 * its FATAL line.</p>
 */
final class CrashLog implements Thread.UncaughtExceptionHandler {
    private static final String TAG = "InstrumentCrash";
    private static final String DIR = "crash";
    private static final String LATEST = "last-crash.txt";
    private static final String LOGCAT = "last-logcat.txt";
    private static final int KEEP = 6;
    private static final int LOGCAT_LINES = 400;

    private final Context app;
    private final Thread.UncaughtExceptionHandler previous;

    private CrashLog(Context app, Thread.UncaughtExceptionHandler previous) {
        this.app = app;
        this.previous = previous;
    }

    /** Idempotent install; keeps the platform handler chain intact. */
    static void install(Context context) {
        if (context == null) return;
        Thread.UncaughtExceptionHandler current = Thread.getDefaultUncaughtExceptionHandler();
        if (current instanceof CrashLog) return;
        Thread.setDefaultUncaughtExceptionHandler(
                new CrashLog(context.getApplicationContext(), current));
    }

    @Override public void uncaughtException(Thread thread, Throwable error) {
        try { writeReport(thread, error); } catch (Throwable ignored) { /* never mask the crash */ }
        if (previous != null) {
            try { previous.uncaughtException(thread, error); } catch (Throwable ignored) { }
        }
    }

    /** App-owned external directory: pullable without root, no storage permission required. */
    static File directory(Context context) {
        File base = null;
        try { base = context.getExternalFilesDir(null); } catch (Throwable ignored) { }
        if (base == null) {
            try { base = context.getFilesDir(); } catch (Throwable ignored) { }
        }
        File dir = new File(base == null ? new File(".") : base, DIR);
        try { dir.mkdirs(); } catch (Throwable ignored) { }
        return dir;
    }

    private void writeReport(Thread thread, Throwable error) {
        File dir = directory(app);
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        String report = buildReport(app, thread, error);
        write(new File(dir, LATEST), report);
        write(new File(dir, "crash-" + stamp + ".txt"), report);
        write(new File(dir, LOGCAT), captureLogcat());
        prune(dir);
        Log.e(TAG, "FATAL written to " + new File(dir, LATEST).getAbsolutePath());
    }

    /** Visible for tests. Contains everything needed to identify a head-unit crash offline. */
    static String buildReport(Context app, Thread thread, Throwable error) {
        StringWriter sw = new StringWriter();
        PrintWriter out = new PrintWriter(sw);
        out.println("=== INSTRUMENT ASSISTANT CRASH ===");
        out.println("time: " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(new Date()));
        out.println("app: " + appName(app));
        out.println("device: " + Build.BRAND + " " + Build.MODEL
                + " / Android " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")");
        out.println("fingerprint: " + Build.FINGERPRINT);
        out.println("process: " + app.getPackageName());
        out.println("thread: " + (thread == null ? "?" : thread.getName())
                + (thread == null ? "" : " (id=" + thread.getId() + ")"));
        out.println("exception: " + (error == null ? "?" : error.getClass().getName()));
        out.println("message: " + (error == null ? "" : error.getMessage()));
        out.println("--- stacktrace ---");
        if (error != null) error.printStackTrace(out);
        out.flush();
        return sw.toString();
    }

    private static String appName(Context app) {
        try {
            PackageInfo info = app.getPackageManager().getPackageInfo(app.getPackageName(), 0);
            return info.versionName + " / " + info.versionCode;
        } catch (Throwable problem) {
            return "unknown";
        }
    }

    /** Best-effort logcat tail. Uses the platform binary; failure only omits the extra section. */
    private static String captureLogcat() {
        StringBuilder sb = new StringBuilder();
        sb.append("=== LOGCAT TAIL (").append(LOGCAT_LINES).append(" lines) ===\n");
        Process process = null;
        try {
            process = Runtime.getRuntime().exec(
                    new String[] {"logcat", "-d", "-v", "threadtime", "-t", String.valueOf(LOGCAT_LINES)});
            BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
            String line;
            while ((line = reader.readLine()) != null) sb.append(line).append('\n');
            reader.close();
        } catch (Throwable problem) {
            sb.append("(logcat unavailable: ").append(problem).append(")\n");
        } finally {
            if (process != null) {
                try { process.destroy(); } catch (Throwable ignored) { }
            }
        }
        return sb.toString();
    }

    private static void write(File file, String content) {
        FileWriter writer = null;
        try {
            writer = new FileWriter(file, false);
            writer.write(content == null ? "" : content);
            writer.flush();
        } catch (Throwable ignored) {
            // Diagnostics must never throw from the crash path.
        } finally {
            if (writer != null) {
                try { writer.close(); } catch (Throwable ignored) { }
            }
        }
    }

    /** Keep the newest timestamped reports so the directory cannot grow without bound. */
    private static void prune(File dir) {
        try {
            File[] files = dir.listFiles((d, name) -> name.startsWith("crash-") && name.endsWith(".txt"));
            if (files == null || files.length <= KEEP) return;
            Arrays.sort(files, Comparator.comparingLong(File::lastModified));
            for (int i = 0; i < files.length - KEEP; i++) {
                try { files[i].delete(); } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) { }
    }
}
