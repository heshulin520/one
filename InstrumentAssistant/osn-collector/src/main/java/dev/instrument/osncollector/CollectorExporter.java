package dev.instrument.osncollector;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.Locale;

public final class CollectorExporter {
    public enum Result {
        VERIFIED,
        WRITTEN_NOT_VERIFIED
    }

    private CollectorExporter() {}

    public static File copyToDirectory(File source, File directory) throws IOException {
        requireZip(source);
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("Cannot create destination directory");
        }
        File destination = uniqueFile(directory, source.getName());
        try (InputStream input = new FileInputStream(source);
                OutputStream output = new FileOutputStream(destination)) {
            copy(input, output);
            if (output instanceof FileOutputStream) {
                ((FileOutputStream) output).getFD().sync();
            }
        }
        if (destination.length() != source.length()
                || !sha256(source).equals(sha256(destination))) {
            destination.delete();
            throw new IOException("Destination verification failed");
        }
        return destination;
    }

    public static Result writeToUri(Context context, Uri uri, File source) throws IOException {
        requireZip(source);
        if (uri == null || !ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
            throw new IOException("Expected a content URI from the system picker");
        }
        ContentResolver resolver = context.getContentResolver();
        String sourceHash = sha256(source);
        OutputStream output;
        try {
            output = resolver.openOutputStream(uri, "wt");
        } catch (RuntimeException unsupported) {
            output = resolver.openOutputStream(uri, "w");
        }
        if (output == null) throw new IOException("Picker did not open the destination");
        try (InputStream input = new FileInputStream(source)) {
            copy(input, output);
        } finally {
            output.close();
        }
        try (InputStream readback = resolver.openInputStream(uri)) {
            if (readback == null) return Result.WRITTEN_NOT_VERIFIED;
            MessageDigest digest = newDigest();
            byte[] buffer = new byte[128 * 1024];
            int count;
            long total = 0L;
            while ((count = readback.read(buffer)) != -1) {
                digest.update(buffer, 0, count);
                total += count;
            }
            if (total != source.length() || !sourceHash.equals(hex(digest.digest()))) {
                throw new IOException("Picker destination readback differs");
            }
            return Result.VERIFIED;
        } catch (SecurityException | UnsupportedOperationException noReadback) {
            return Result.WRITTEN_NOT_VERIFIED;
        }
    }

    static String sha256(File file) throws IOException {
        MessageDigest digest = newDigest();
        try (InputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[128 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) digest.update(buffer, 0, count);
        }
        return hex(digest.digest());
    }

    private static void requireZip(File source) throws IOException {
        if (source == null || !source.isFile() || source.length() == 0) {
            throw new IOException("ZIP is missing or empty");
        }
    }

    private static void copy(InputStream input, OutputStream output) throws IOException {
        byte[] buffer = new byte[128 * 1024];
        int count;
        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        output.flush();
    }

    private static File uniqueFile(File directory, String name) {
        File candidate = new File(directory, name);
        int suffix = 2;
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String extension = dot > 0 ? name.substring(dot) : "";
        while (candidate.exists()) {
            candidate = new File(directory, stem + "_" + suffix++ + extension);
        }
        return candidate;
    }

    private static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (Exception impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) result.append(String.format(Locale.US, "%02x", value & 0xff));
        return result.toString();
    }
}
