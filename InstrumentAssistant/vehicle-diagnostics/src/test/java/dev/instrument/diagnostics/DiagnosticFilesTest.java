package dev.instrument.diagnostics;

import static org.junit.Assert.*;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class DiagnosticFilesTest {
    private static final String FIRST = "{\"schema_version\":2,\"说明\":\"第一次采集\"}";
    private static final String SECOND = "{\"schema_version\":2,\"说明\":\"第二次采集\"}";

    @Test public void latestBackupMatchesValidatedUtf8Report() throws Exception {
        DiagnosticFiles files = new DiagnosticFiles(RuntimeEnvironment.getApplication());
        files.saveLatest(FIRST);
        assertEquals(FIRST, files.loadLatest());
        files.saveLatest(SECOND);
        assertEquals(SECOND, files.loadLatest());
    }
    @Test public void pendingSnapshotsAreIndependentOfRefreshAndCancellation() throws Exception {
        DiagnosticFiles files = new DiagnosticFiles(RuntimeEnvironment.getApplication());
        files.saveLatest(FIRST);
        String first = files.prepareExport(FIRST), second = files.prepareExport(SECOND);
        assertNotEquals(first, second);
        files.saveLatest(SECOND);
        assertEquals(FIRST, files.loadPending(first));
        assertEquals(SECOND, files.loadPending(second));
        files.discardPending(first);
        assertThrows(IOException.class, () -> files.loadPending(first));
        assertEquals(SECOND, files.loadLatest());
    }
    @Test public void malformedReportDoesNotErasePreviousBackup() throws Exception {
        DiagnosticFiles files = new DiagnosticFiles(RuntimeEnvironment.getApplication());
        files.saveLatest(FIRST);
        for (String invalid : new String[] {null, "", "[]", "broken-json", "{\"schema_version\":-1}"}) {
            assertThrows(IOException.class, () -> files.saveLatest(invalid));
            assertEquals(FIRST, files.loadLatest());
        }
    }
    @Test public void pendingKeysCannotEscapeAppReportDirectory() throws Exception {
        DiagnosticFiles files = new DiagnosticFiles(RuntimeEnvironment.getApplication());
        files.saveLatest(FIRST);
        for (String key : new String[] {null, "", "../latest.json", "latest.json", "/sdcard/report.json",
                "pending-123.json", "pending-../../private.json"}) {
            assertThrows(IOException.class, () -> files.loadPending(key));
            assertThrows(IOException.class, () -> files.discardPending(key));
        }
        assertEquals(FIRST, files.loadLatest());
    }
    @Test public void localSaveBypassesPickerAndMatchesBackup() throws Exception {
        DiagnosticFiles files = new DiagnosticFiles(RuntimeEnvironment.getApplication());
        files.saveLatest(FIRST);
        File output = files.saveToAppDirectory(FIRST);
        assertEquals("vehicle-diagnostic.json", output.getName());
        assertEquals(FIRST, new String(Files.readAllBytes(output.toPath()), StandardCharsets.UTF_8));
        files.saveToAppDirectory(SECOND);
        assertEquals(SECOND, new String(Files.readAllBytes(output.toPath()), StandardCharsets.UTF_8));
        assertEquals(FIRST, files.loadLatest());
    }
    @Test public void oversizedAndNonAdvancingStreamsAreBounded() {
        assertThrows(IOException.class, () -> DiagnosticFiles.bytes(
                "{\"schema_version\":2,\"padding\":\"" + "x".repeat(DiagnosticFiles.MAX_BYTES) + "\"}"));
        assertThrows(IOException.class, () -> DiagnosticFiles.readBytes(
                new ByteArrayInputStream(new byte[DiagnosticFiles.MAX_BYTES + 1])));
        assertThrows(IOException.class, () -> DiagnosticFiles.readBytes(new java.io.InputStream() {
            @Override public int read() { return 0; }
            @Override public int read(byte[] bytes) { return 0; }
        }));
    }
}
