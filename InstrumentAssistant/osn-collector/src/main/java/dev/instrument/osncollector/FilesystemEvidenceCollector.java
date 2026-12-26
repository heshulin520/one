package dev.instrument.osncollector;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Inventories user-readable system framework, permissions and native library paths. */
final class FilesystemEvidenceCollector {
    private static final int MAX_ENTRIES = 50000;
    private static final long COPY_RESERVE = 512L * 1024L * 1024L;

    static Facts collect(File collectionDirectory, boolean copyAssets, ProgressListener progress)
            throws IOException, JSONException {
        List<Spec> specs = new ArrayList<>();
        addAppRoots(specs);
        addCopiedRoots(specs);
        addListingRoots(specs);

        File assets = new File(collectionDirectory, "system-assets");
        if (copyAssets && !assets.mkdirs() && !assets.isDirectory()) {
            throw new IOException("Cannot create system-assets directory");
        }
        StringBuilder csv = new StringBuilder("\uFEFF");
        csv.append("root,path,type,size,can_read,copy_status,copied_relative_path,sha256,error\n");
        JSONArray probes = new JSONArray();
        int files = 0;
        int readable = 0;
        int copied = 0;
        long readableBytes = 0L;
        WalkState state = new WalkState();

        for (int index = 0; index < specs.size(); index++) {
            Spec spec = specs.get(index);
            progress.onProgress("盘点系统路径 " + spec.path, index, specs.size());
            File root = new File(spec.path);
            boolean exists = root.exists();
            boolean directory = root.isDirectory();
            boolean canRead = exists && root.canRead();
            String[] entries = directory ? root.list() : null;
            probes.put(new JSONObject()
                    .put("path", spec.path)
                    .put("exists", exists)
                    .put("isDirectory", directory)
                    .put("canRead", canRead)
                    .put("listable", entries != null)
                    .put("entryCount", entries == null ? JSONObject.NULL : entries.length)
                    .put("copyConfigured", spec.copy));
            if (!exists || !canRead) continue;
            if (root.isFile()) {
                state.visited++;
                FileFacts file = visitFile(spec, root, collectionDirectory, assets, copyAssets,
                        state.paths, csv);
                files++;
                if (file.readable) {
                    readable++;
                    readableBytes += file.size;
                }
                if (file.copied) copied++;
                continue;
            }
            if (directory) {
                WalkTotals totals = walk(spec, root, 0, collectionDirectory, assets, copyAssets,
                        state, csv);
                files += totals.files;
                readable += totals.readable;
                copied += totals.copied;
                readableBytes += totals.readableBytes;
            }
            if (state.visited >= MAX_ENTRIES) break;
        }

        JSONObject root = new JSONObject()
                .put("schema", "osn-collector/system-files-v1")
                .put("generatedAt", now())
                .put("description",
                        "Read-only inventory of paths visible to this unprivileged app. "
                                + "Missing or unreadable files remain explicit.")
                .put("visitedEntries", state.visited)
                .put("fileCount", files)
                .put("readableFileCount", readable)
                .put("copiedAssetCount", copied)
                .put("readableFileBytes", readableBytes)
                .put("maxEntries", MAX_ENTRIES)
                .put("truncated", state.visited >= MAX_ENTRIES)
                .put("copyRequested", copyAssets)
                .put("probes", probes);
        write(new File(collectionDirectory, "system-files.json"), root.toString(2));
        write(new File(collectionDirectory, "system-files.csv"), csv.toString());
        return new Facts(state.visited, files, readable, copied, readableBytes,
                state.visited >= MAX_ENTRIES);
    }

    private static WalkTotals walk(Spec spec, File directory, int depth, File collection,
            File assets, boolean copyAssets, WalkState state, StringBuilder csv)
            throws IOException {
        WalkTotals totals = new WalkTotals();
        if (depth > spec.maxDepth || state.visited >= MAX_ENTRIES) return totals;
        File[] children = directory.listFiles();
        if (children == null) return totals;
        List<File> sorted = new ArrayList<>();
        for (File child : children) sorted.add(child);
        sorted.sort(Comparator.comparing(File::getName));
        for (File child : sorted) {
            if (state.visited >= MAX_ENTRIES) break;
            String canonical = canonical(child);
            if (canonical != null && !state.paths.add(canonical)) continue;
            state.visited++;
            totals.visited++;
            if (child.isDirectory()) {
                appendRow(csv, spec, child, "directory", -1L, child.canRead(),
                        "NOT_APPLICABLE", null, null, null);
                if (!child.canRead()) continue;
                WalkTotals nested = walk(spec, child, depth + 1, collection, assets, copyAssets,
                        state, csv);
                totals.add(nested);
            } else if (child.isFile()) {
                FileFacts facts = visitFile(spec, child, collection, assets, copyAssets,
                        state.paths, csv);
                totals.files++;
                if (facts.readable) {
                    totals.readable++;
                    totals.readableBytes += facts.size;
                }
                if (facts.copied) totals.copied++;
            }
        }
        return totals;
    }

    private static final class WalkState {
        int visited;
        final Set<String> paths = new HashSet<>();
    }

    private static FileFacts visitFile(Spec spec, File file, File collection, File assets,
            boolean copyAssets, Set<String> visitedPaths, StringBuilder csv) throws IOException {
        boolean canRead = file.isFile() && file.canRead();
        long size = file.length();
        String status = "NOT_REQUESTED";
        String relative = null;
        String sha = null;
        String error = null;
        boolean copied = false;
        if (copyAssets && spec.copy && canRead && shouldCopy(file)) {
            if (assets.getUsableSpace() > 0 && assets.getUsableSpace() < size + COPY_RESERVE) {
                status = "SKIPPED_NO_SPACE";
                error = "Less than 512 MiB would remain";
            } else {
                String safeRelative = safeSystemRelative(file);
                File destination = new File(assets, safeRelative);
                File parent = destination.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) {
                    status = "FAILED";
                    error = "Cannot create destination directory";
                } else {
                    try {
                        copy(file, destination);
                        if (destination.length() != size) {
                            destination.delete();
                            throw new IOException("Copied size differs");
                        }
                        copied = true;
                        status = "COPIED";
                        relative = destination.toPath().relativize(
                                collection.toPath()).toString().replace(File.separatorChar, '/');
                        sha = CollectorExporter.sha256(destination);
                    } catch (Exception failure) {
                        destination.delete();
                        status = "FAILED";
                        error = failure.getClass().getSimpleName();
                    }
                }
            }
        } else if (copyAssets && spec.copy && canRead) {
            status = "NOT_SELECTED";
        } else if (copyAssets && spec.copy) {
            status = "SKIPPED_NOT_READABLE";
        }
        appendRow(csv, spec, file, "file", size, canRead, status, relative, sha, error);
        return new FileFacts(size, canRead, copied);
    }

    private static boolean shouldCopy(File file) {
        String path = file.getAbsolutePath().replace('\\', '/').toLowerCase(Locale.US);
        String name = file.getName().toLowerCase(Locale.US);
        if (path.contains("/framework/") && (name.endsWith(".jar")
                || name.endsWith(".dex") || name.endsWith(".vdex")
                || name.endsWith(".odex") || name.endsWith(".art")
                || name.endsWith(".oat") || name.endsWith(".xml"))) {
            return true;
        }
        if ((path.contains("/etc/permissions/") || path.contains("/etc/sysconfig/"))
                && name.endsWith(".xml")) {
            return true;
        }
        return name.equals("build.prop") || name.equals("vendor.prop")
                || name.equals("odm.prop") || name.equals("product.prop");
    }

    private static void appendRow(StringBuilder csv, Spec spec, File file, String type,
            long size, boolean canRead, String status, String relative, String sha, String error) {
        csv.append(InventoryCollector.csv(spec.path)).append(',')
                .append(InventoryCollector.csv(file.getAbsolutePath())).append(',')
                .append(InventoryCollector.csv(type)).append(',')
                .append(size).append(',')
                .append(canRead).append(',')
                .append(InventoryCollector.csv(status)).append(',')
                .append(InventoryCollector.csv(relative)).append(',')
                .append(InventoryCollector.csv(sha)).append(',')
                .append(InventoryCollector.csv(error)).append('\n');
    }

    private static void copy(File source, File destination) throws IOException {
        try (FileInputStream input = new FileInputStream(source);
                FileOutputStream output = new FileOutputStream(destination)) {
            byte[] bytes = new byte[128 * 1024];
            int count;
            while ((count = input.read(bytes)) != -1) output.write(bytes, 0, count);
            output.getFD().sync();
        }
    }

    private static String safeSystemRelative(File file) {
        String absolute = file.getAbsolutePath().replace('\\', '/');
        String[] segments = absolute.split("/");
        StringBuilder safe = new StringBuilder();
        for (String segment : segments) {
            if (segment.isEmpty()) continue;
            if (safe.length() > 0) safe.append('/');
            safe.append(InventoryCollector.safeName(segment));
        }
        return safe.toString();
    }

    private static String canonical(File file) {
        try {
            return file.getCanonicalPath();
        } catch (IOException unavailable) {
            return null;
        }
    }

    private static void addAppRoots(List<Spec> specs) {
        for (String root : new String[] {
                "/system/app", "/system/priv-app", "/product/app", "/product/priv-app",
                "/vendor/app", "/vendor/priv-app", "/odm/app", "/oem/app"
        }) specs.add(new Spec(root, 3, false));
    }

    private static void addCopiedRoots(List<Spec> specs) {
        for (String root : new String[] {
                "/system/framework", "/product/framework", "/vendor/framework",
                "/odm/framework", "/system/etc/permissions", "/vendor/etc/permissions",
                "/product/etc/permissions", "/odm/etc/permissions", "/system/etc/sysconfig",
                "/vendor/etc/sysconfig", "/product/etc/sysconfig", "/odm/etc/sysconfig",
                "/system/build.prop", "/vendor/build.prop", "/product/build.prop",
                "/odm/build.prop"
        }) specs.add(new Spec(root, 2, true));
    }

    private static void addListingRoots(List<Spec> specs) {
        for (String root : new String[] {
                "/system/lib64", "/system/lib", "/vendor/lib64", "/vendor/lib",
                "/product/lib64", "/product/lib", "/odm/lib64", "/odm/lib",
                "/system/etc", "/vendor/etc", "/product/etc", "/odm/etc",
                "/data/ota_package", "/data/ota", "/cache/recovery", "/cache/ota"
        }) specs.add(new Spec(root, 1, false));
    }

    private static void write(File file, String text) throws IOException {
        try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(
                new FileOutputStream(file), StandardCharsets.UTF_8))) {
            writer.write(text);
        }
    }

    private static String now() {
        return new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(new Date());
    }

    static final class Facts {
        final int visitedEntries;
        final int fileCount;
        final int readableFileCount;
        final int copiedAssetCount;
        final long readableBytes;
        final boolean truncated;

        Facts(int visitedEntries, int fileCount, int readableFileCount, int copiedAssetCount,
                long readableBytes, boolean truncated) {
            this.visitedEntries = visitedEntries;
            this.fileCount = fileCount;
            this.readableFileCount = readableFileCount;
            this.copiedAssetCount = copiedAssetCount;
            this.readableBytes = readableBytes;
            this.truncated = truncated;
        }
    }

    private static final class Spec {
        final String path;
        final int maxDepth;
        final boolean copy;

        Spec(String path, int maxDepth, boolean copy) {
            this.path = path;
            this.maxDepth = maxDepth;
            this.copy = copy;
        }
    }

    private static final class WalkTotals {
        int visited;
        int files;
        int readable;
        int copied;
        long readableBytes;

        void add(WalkTotals other) {
            visited += other.visited;
            files += other.files;
            readable += other.readable;
            copied += other.copied;
            readableBytes += other.readableBytes;
        }
    }

    private static final class FileFacts {
        final long size;
        final boolean readable;
        final boolean copied;

        FileFacts(long size, boolean readable, boolean copied) {
            this.size = size;
            this.readable = readable;
            this.copied = copied;
        }
    }
}
