package dev.instrument.diagnostics;

import android.content.Context;
import android.os.Environment;
import android.util.AtomicFile;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.UUID;
import org.json.JSONException;
import org.json.JSONObject;

/** Bounded, app-owned backups. Bundle and document-picker transactions carry only file keys. */
public final class DiagnosticFiles {
    public static final int MAX_BYTES = 2 * 1024 * 1024;
    public static final int CLIPBOARD_MAX_BYTES = 128 * 1024;
    private final Context context;
    private final File directory;
    private final String outputName;

    public DiagnosticFiles(Context context) { this(context, "vehicle-diagnostic.json"); }

    public DiagnosticFiles(Context context, String outputName) {
        if (outputName == null || !outputName.matches("[a-z-]+\\.json"))
            throw new IllegalArgumentException("Invalid report filename");
        this.context = context.getApplicationContext();
        directory = new File(this.context.getFilesDir(), "diagnostic-reports");
        this.outputName = outputName;
    }

    public void saveLatest(String report) throws IOException { write(file("latest.json"), bytes(report)); }
    public String loadLatest() throws IOException { return read(file("latest.json")); }

    public String prepareExport(String report) throws IOException {
        String key = "pending-" + UUID.randomUUID().toString().replace("-", "") + ".json";
        write(file(key), bytes(report));
        return key;
    }
    public String loadPending(String key) throws IOException {
        checkPending(key);
        return read(file(key));
    }
    public void discardPending(String key) throws IOException {
        checkPending(key);
        new AtomicFile(file(key)).delete();
    }

    public File saveToAppDirectory(String report) throws IOException {
        File downloads = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (downloads == null) throw new IOException("App downloads unavailable");
        File output = new File(downloads, outputName);
        byte[] encoded = bytes(report);
        write(output, encoded);
        // Keep bounded per-session copies as well as the familiar latest filename.
        // An archive failure must not invalidate the verified main output.
        try {
            JSONObject identity = new JSONObject(report).optJSONObject("report_identity");
            String id = identity == null ? "" : identity.optString("report_id");
            if (id.matches("[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}")) {
                File history = new File(downloads, "history");
                if (history.isDirectory() || history.mkdir()) {
                    write(new File(history, id + ".json"), encoded);
                    File[] old = history.listFiles(file -> file.getName().matches(
                            "[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}\\.json"));
                    if (old != null) {
                        Arrays.sort(old, java.util.Comparator.comparingLong(File::lastModified).reversed());
                        for (int i = 8; i < old.length; i++) new AtomicFile(old[i]).delete();
                    }
                }
            }
        } catch (JSONException | IOException | RuntimeException ignored) { /* Verified latest still usable. */ }
        return output;
    }

    private File file(String key) throws IOException {
        if (!"latest.json".equals(key)) checkPending(key);
        if (!directory.isDirectory() && !directory.mkdirs())
            throw new IOException("Report directory unavailable");
        return new File(directory, key);
    }
    private static void checkPending(String key) throws IOException {
        if (key == null || !key.matches("pending-[a-f0-9]{32}\\.json"))
            throw new IOException("Invalid report key");
    }

    public static byte[] bytes(String report) throws IOException {
        if (report == null || report.trim().isEmpty()) throw new IOException("Empty report");
        byte[] bytes = report.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) throw new IOException("Report exceeds backup limit");
        try {
            if (new JSONObject(report).getInt("schema_version") != 2)
                throw new IOException("Unknown report schema");
        } catch (JSONException failure) { throw new IOException("Invalid report JSON", failure); }
        return bytes;
    }

    static byte[] readBytes(InputStream input) throws IOException {
        if (input == null) throw new IOException("No readable report");
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (count == 0) throw new IOException("Report stream did not advance");
            if (count > MAX_BYTES - result.size()) throw new IOException("Report exceeds read limit");
            result.write(buffer, 0, count);
        }
        return result.toByteArray();
    }

    private static String read(File file) throws IOException {
        try (InputStream input = new AtomicFile(file).openRead()) {
            String report = new String(readBytes(input), StandardCharsets.UTF_8);
            bytes(report);
            return report;
        }
    }

    private static void write(File file, byte[] bytes) throws IOException {
        AtomicFile atomic = new AtomicFile(file);
        FileOutputStream output = atomic.startWrite();
        try {
            output.write(bytes);
            atomic.finishWrite(output);
        } catch (IOException | RuntimeException failure) {
            atomic.failWrite(output);
            throw failure;
        }
        try (InputStream input = atomic.openRead()) {
            if (!Arrays.equals(bytes, readBytes(input))) throw new IOException("Backup verification failed");
        }
    }
}
