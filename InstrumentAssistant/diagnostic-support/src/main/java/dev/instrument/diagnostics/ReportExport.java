package dev.instrument.diagnostics;

import android.content.ContentResolver;
import android.net.Uri;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;

/** All callers run this off the UI thread. Success is reported only after stream close. */
public final class ReportExport {
    interface Document {
        OutputStream openWrite(String mode) throws IOException;
        InputStream openRead() throws IOException;
    }
    public enum Result { VERIFIED, WRITTEN_NOT_VERIFIED }

    public static Result write(ContentResolver resolver, Uri uri, String snapshot) throws IOException {
        if (uri == null || !"content".equals(uri.getScheme())) throw new IOException("Not a document URI");
        return write(new Document() {
            @Override public OutputStream openWrite(String mode) throws IOException {
                return resolver.openOutputStream(uri, mode);
            }
            @Override public InputStream openRead() throws IOException {
                return resolver.openInputStream(uri);
            }
        }, snapshot);
    }

    static Result write(Document document, String snapshot) throws IOException {
        // Validate before asking a provider to create or truncate its destination.
        byte[] bytes = DiagnosticFiles.bytes(snapshot);
        OutputStream stream;
        try {
            stream = document.openWrite("wt");
        } catch (IllegalArgumentException | UnsupportedOperationException unsupportedMode) {
            // Some OEM providers accept the standard "w" but not explicit truncation.
            // Retry only an OPEN failure, never a partial write or failed close.
            stream = document.openWrite("w");
        }
        if (stream == null) throw new IOException("No writable document");
        try (OutputStream output = stream) {
            output.write(bytes);
            output.flush();
        }
        byte[] readback;
        try (InputStream input = document.openRead()) {
            readback = DiagnosticFiles.readBytes(input);
        } catch (IOException | RuntimeException cannotReadBack) {
            return Result.WRITTEN_NOT_VERIFIED;
        }
        if (!Arrays.equals(bytes, readback)) throw new IOException("Document verification failed");
        return Result.VERIFIED;
    }
}
