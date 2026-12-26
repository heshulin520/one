package dev.instrument.diagnostics;

import static org.junit.Assert.*;
import android.net.Uri;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ReportExportTest {
    private static final String SNAPSHOT = "{\"schema_version\":2,\"说明\":\"测试报告\"}";
    private static class Document implements ReportExport.Document {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        final List<String> modes = new ArrayList<>();
        boolean closed, read;
        @Override public OutputStream openWrite(String mode) {
            modes.add(mode);
            return new OutputStream() {
                @Override public void write(int value) { bytes.write(value); }
                @Override public void close() { closed = true; }
            };
        }
        @Override public InputStream openRead() {
            assertTrue("Readback must follow successful close", closed);
            read = true;
            return new ByteArrayInputStream(bytes.toByteArray());
        }
    }

    @Test public void utf8ExportIsVerifiedOnlyAfterClose() throws Exception {
        Document document = new Document();
        assertEquals(ReportExport.Result.VERIFIED, ReportExport.write(document, SNAPSHOT));
        assertEquals(SNAPSHOT, document.bytes.toString(StandardCharsets.UTF_8));
        assertTrue(document.closed && document.read);
    }
    @Test public void unsupportedTruncateModeFallsBackBeforeAnyWrite() throws Exception {
        Document document = new Document() {
            @Override public OutputStream openWrite(String mode) {
                if ("wt".equals(mode)) {
                    modes.add(mode);
                    throw new UnsupportedOperationException("OEM mode");
                }
                return super.openWrite(mode);
            }
        };
        assertEquals(ReportExport.Result.VERIFIED, ReportExport.write(document, SNAPSHOT));
        assertEquals(List.of("wt", "w"), document.modes);
    }
    @Test public void nullOutputFailsWithoutReadback() {
        Document document = new Document() {
            @Override public OutputStream openWrite(String mode) { modes.add(mode); return null; }
        };
        assertThrows(IOException.class, () -> ReportExport.write(document, SNAPSHOT));
        assertFalse(document.read);
    }
    @Test public void invalidSnapshotCannotCreateOrTruncateDocument() {
        for (String report : new String[] {null, "", " ", "not-json", "{}", "{\"schema_version\":9}"}) {
            Document document = new Document();
            assertThrows(IOException.class, () -> ReportExport.write(document, report));
            assertTrue(document.modes.isEmpty());
        }
    }
    @Test public void partialWriteFailureIsNeverRetriedOrCalledSuccess() {
        Document document = new Document() {
            @Override public OutputStream openWrite(String mode) {
                modes.add(mode);
                return new OutputStream() {
                    @Override public void write(int value) throws IOException {
                        bytes.write(value);
                        throw new IOException("Test storage failure");
                    }
                };
            }
        };
        assertThrows(IOException.class, () -> ReportExport.write(document, SNAPSHOT));
        assertEquals(1, document.modes.size());
        assertFalse(document.read);
    }
    @Test public void closeRuntimeFailureIsNeverRetriedOrVerified() {
        Document document = new Document() {
            @Override public OutputStream openWrite(String mode) {
                modes.add(mode);
                return new ByteArrayOutputStream() {
                    @Override public void close() { throw new IllegalStateException("Test close"); }
                };
            }
        };
        assertThrows(IllegalStateException.class, () -> ReportExport.write(document, SNAPSHOT));
        assertEquals(1, document.modes.size());
        assertFalse(document.read);
    }
    @Test public void writeOnlyProviderIsNotClaimedVerified() throws Exception {
        for (Document document : new Document[] {
                new Document() { @Override public InputStream openRead() { throw new SecurityException("Read denied"); } },
                new Document() { @Override public InputStream openRead() { return null; } }}) {
            assertEquals(ReportExport.Result.WRITTEN_NOT_VERIFIED, ReportExport.write(document, SNAPSHOT));
            assertTrue(document.closed);
        }
    }
    @Test public void zeroTruncatedAndTrailingReadbacksAreFailures() {
        for (String readback : new String[] {"", SNAPSHOT.substring(0, 5), SNAPSHOT + "old-data"}) {
            Document document = new Document() {
                @Override public InputStream openRead() {
                    return new ByteArrayInputStream(readback.getBytes(StandardCharsets.UTF_8));
                }
            };
            assertThrows(IOException.class, () -> ReportExport.write(document, SNAPSHOT));
        }
    }
    @Test public void documentUriMustBeExplicitAndContentBased() {
        assertThrows(IOException.class, () -> ReportExport.write(
                RuntimeEnvironment.getApplication().getContentResolver(), null, SNAPSHOT));
        assertThrows(IOException.class, () -> ReportExport.write(
                RuntimeEnvironment.getApplication().getContentResolver(), Uri.parse("file:///unexpected"), SNAPSHOT));
    }
    @Test public void unsupportedProviderStillFailsAfterOneOpenFallback() {
        Document document = new Document() {
            @Override public OutputStream openWrite(String mode) {
                modes.add(mode);
                throw new UnsupportedOperationException("Test unsupported provider");
            }
        };
        assertThrows(UnsupportedOperationException.class, () -> ReportExport.write(document, SNAPSHOT));
        assertEquals(List.of("wt", "w"), document.modes);
        assertEquals(0, document.bytes.size());
    }
}
