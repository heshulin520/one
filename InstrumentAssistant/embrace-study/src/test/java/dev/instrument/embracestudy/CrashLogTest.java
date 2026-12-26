package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class CrashLogTest {
    @Test public void reportCarriesIdentityThreadExceptionAndStack() {
        Context app = RuntimeEnvironment.getApplication();
        IllegalStateException boom = new IllegalStateException("head-unit-drm-failed");
        Thread named = new Thread(() -> { }, "audit-thread");
        String report = CrashLog.buildReport(app, named, boom);
        assertTrue(report.contains("INSTRUMENT ASSISTANT CRASH"));
        assertTrue(report.contains("app: 0.6.195"));
        assertTrue(report.contains("thread: audit-thread"));
        assertTrue(report.contains("exception: java.lang.IllegalStateException"));
        assertTrue(report.contains("head-unit-drm-failed"));
        assertTrue(report.contains("--- stacktrace ---"));
        assertTrue(report.contains("CrashLogTest"));
    }

    @Test public void reportSurvivesNulls() {
        Context app = RuntimeEnvironment.getApplication();
        String report = CrashLog.buildReport(app, null, null);
        assertTrue(report.contains("thread: ?"));
        assertTrue(report.contains("exception: ?"));
        assertFalse(report.contains("null\n\tat"));
    }

    @Test public void directoryIsAppOwnedAndWritable() {
        Context app = RuntimeEnvironment.getApplication();
        java.io.File dir = CrashLog.directory(app);
        assertTrue(dir.exists());
        assertTrue(dir.isDirectory());
        assertTrue(dir.getPath().endsWith("crash"));
    }

    @Test public void installIsIdempotentAndKeepsPreviousHandler() throws Exception {
        Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
        final boolean[] delegated = {false};
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> delegated[0] = true);
        try {
            CrashLog.install(RuntimeEnvironment.getApplication());
            Thread.UncaughtExceptionHandler installed = Thread.getDefaultUncaughtExceptionHandler();
            assertTrue(installed instanceof CrashLog);
            CrashLog.install(RuntimeEnvironment.getApplication());
            assertSame(installed, Thread.getDefaultUncaughtExceptionHandler());
            installed.uncaughtException(Thread.currentThread(), new RuntimeException("audit"));
            assertTrue("previous platform handler must still run", delegated[0]);
            java.io.File latest = new java.io.File(CrashLog.directory(RuntimeEnvironment.getApplication()), "last-crash.txt");
            assertTrue("crash report written", latest.exists());
            String text = new String(java.nio.file.Files.readAllBytes(latest.toPath()), java.nio.charset.StandardCharsets.UTF_8);
            assertTrue(text.contains("audit"));
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before);
        }
    }
}
