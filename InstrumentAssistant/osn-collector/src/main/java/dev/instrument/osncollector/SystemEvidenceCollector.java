package dev.instrument.osncollector;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Captures bounded, read-only Android service dumps without executing vehicle APIs. */
final class SystemEvidenceCollector {
    private static final long DEFAULT_LIMIT = 12L * 1024L * 1024L;
    private static final long COMMAND_TIMEOUT_SECONDS = 20L;

    static Facts collect(File collectionDirectory, ProgressListener progress)
            throws IOException, JSONException {
        File output = new File(collectionDirectory, "system-dumps");
        if (!output.exists() && !output.mkdirs()) throw new IOException("Cannot create dump directory");
        List<Command> commands = new ArrayList<>();
        commands.add(new Command("service-list", "service list", DEFAULT_LIMIT));
        commands.add(new Command("service-dumpsys-list", "dumpsys -l", DEFAULT_LIMIT));
        commands.add(new Command("package-dump", "dumpsys package", DEFAULT_LIMIT));
        commands.add(new Command("display-dump", "dumpsys display", DEFAULT_LIMIT));
        commands.add(new Command("window-display-dump", "dumpsys window displays", DEFAULT_LIMIT));
        commands.add(new Command("surfaceflinger-display", "dumpsys SurfaceFlinger --display-id",
                DEFAULT_LIMIT));
        commands.add(new Command("surfaceflinger-layers", "dumpsys SurfaceFlinger --list",
                DEFAULT_LIMIT));
        commands.add(new Command("activity-services", "dumpsys activity services", DEFAULT_LIMIT));
        commands.add(new Command("activity-providers", "dumpsys activity providers", DEFAULT_LIMIT));
        commands.add(new Command("sensor-service", "dumpsys sensorservice", DEFAULT_LIMIT));
        commands.add(new Command("input-dump", "dumpsys input", DEFAULT_LIMIT));
        commands.add(new Command("car-service", "dumpsys car_service", DEFAULT_LIMIT));
        commands.add(new Command("vendor-hals", "lshal", DEFAULT_LIMIT));
        commands.add(new Command("shared-libraries", "pm list libraries -f", DEFAULT_LIMIT));
        commands.add(new Command("features", "pm list features", DEFAULT_LIMIT));
        commands.add(new Command("mounts", "cat /proc/mounts", DEFAULT_LIMIT));
        commands.add(new Command("filesystems", "cat /proc/filesystems", DEFAULT_LIMIT));
        commands.add(new Command("disk-space", "df -k", DEFAULT_LIMIT));
        commands.add(new Command("process-list", "ps -A -o USER,PID,PPID,VSZ,RSS,NAME",
                DEFAULT_LIMIT));
        commands.add(new Command("selinux", "getenforce", 64L * 1024L));

        JSONArray index = new JSONArray();
        int captured = 0;
        long totalBytes = 0L;
        long maxBytes = 0L;
        for (int position = 0; position < commands.size(); position++) {
            Command command = commands.get(position);
            progress.onProgress("抓取系统服务快照 " + command.name, position, commands.size());
            CommandResult result = run(command, output);
            index.put(result.json);
            if (result.outputBytes > 0) captured++;
            totalBytes += result.outputBytes;
            maxBytes = Math.max(maxBytes, result.outputBytes);
        }
        JSONObject root = new JSONObject()
                .put("schema", "osn-collector/system-dumps-v1")
                .put("generatedAt", now())
                .put("description",
                        "Bounded read-only Android command snapshots. Output is not proof that "
                                + "a component can be invoked or that an OEM interface is authorized.")
                .put("commandCount", commands.size())
                .put("capturedCount", captured)
                .put("totalOutputBytes", totalBytes)
                .put("commands", index);
        write(new File(output, "commands.json"), root.toString(2));
        if (totalBytes > 12L * 1024L * 1024L) {
            // The normal dump set is much smaller; keep a visible hint if OEM chatter is abnormal.
            write(new File(output, "SIZE-NOTICE.txt"),
                    "System dump output exceeded 12 MiB. Review commands.json for truncation.\n");
        }
        return new Facts(commands.size(), captured, totalBytes, maxBytes);
    }

    private static CommandResult run(Command command, File output)
            throws IOException, JSONException {
        long started = System.nanoTime();
        Process process = new ProcessBuilder("/system/bin/sh", "-c", command.line)
                .redirectErrorStream(true).start();
        LimitBuffer buffer = new LimitBuffer(command.limitBytes);
        Thread reader = new Thread(() -> {
            try (InputStream input = process.getInputStream()) {
                byte[] bytes = new byte[32 * 1024];
                int count;
                while ((count = input.read(bytes)) != -1) buffer.write(bytes, count);
            } catch (IOException ignored) {
                buffer.failure = "read_failed";
            }
        }, "osn-collector-command-reader");
        reader.setDaemon(true);
        reader.start();
        boolean timedOut = false;
        try {
            timedOut = !process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            timedOut = true;
        } finally {
            if (timedOut) process.destroyForcibly();
        }
        try {
            reader.join(3000L);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        int exit = -1;
        try {
            exit = process.exitValue();
        } catch (IllegalThreadStateException stillRunning) {
            process.destroyForcibly();
        }
        String text = buffer.text();
        text = sanitize(text);
        if (timedOut) text += "\n[collector: command timed out]\n";
        if (buffer.truncated) text += "\n[collector: output truncated]\n";
        File file = new File(output, command.name + ".txt");
        write(file, text);
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        long bytes = file.length();
        JSONObject json = new JSONObject()
                .put("name", command.name)
                .put("command", command.line)
                .put("file", "system-dumps/" + file.getName())
                .put("exitCode", exit)
                .put("timedOut", timedOut)
                .put("truncated", buffer.truncated)
                .put("outputBytes", bytes)
                .put("elapsedMs", elapsedMs);
        if (buffer.failure != null) json.put("readFailure", buffer.failure);
        return new CommandResult(json, bytes);
    }

    private static String sanitize(String value) {
        // 只替换敏感值，保留字段与元数据（存在性标记、来源分类、失败码）。
        // 旧版整行删除会把 wirelessSsidPresent 之类安全元数据一起删掉。
        return DiagnosticRedactor.redact(value);
    }

    private static String now() {
        return new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(new Date());
    }

    private static void write(File file, String value) throws IOException {
        try (FileOutputStream output = new FileOutputStream(file)) {
            output.write(value.getBytes(StandardCharsets.UTF_8));
            output.getFD().sync();
        }
    }

    static final class Facts {
        final int commandCount;
        final int capturedCount;
        final long outputBytes;
        final long largestOutputBytes;

        Facts(int commandCount, int capturedCount, long outputBytes, long largestOutputBytes) {
            this.commandCount = commandCount;
            this.capturedCount = capturedCount;
            this.outputBytes = outputBytes;
            this.largestOutputBytes = largestOutputBytes;
        }
    }

    private static final class Command {
        final String name;
        final String line;
        final long limitBytes;

        Command(String name, String line, long limitBytes) {
            this.name = name;
            this.line = line;
            this.limitBytes = limitBytes;
        }
    }

    private static final class CommandResult {
        final JSONObject json;
        final long outputBytes;

        CommandResult(JSONObject json, long outputBytes) {
            this.json = json;
            this.outputBytes = outputBytes;
        }
    }

    private static final class LimitBuffer {
        final long limit;
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        boolean truncated;
        String failure;

        LimitBuffer(long limit) {
            this.limit = limit;
        }

        synchronized void write(byte[] bytes, int count) {
            int writable = count;
            long remaining = limit - output.size();
            if (remaining <= 0) {
                truncated = true;
                return;
            }
            if (writable > remaining) {
                writable = (int) remaining;
                truncated = true;
            }
            output.write(bytes, 0, writable);
        }

        synchronized String text() {
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
