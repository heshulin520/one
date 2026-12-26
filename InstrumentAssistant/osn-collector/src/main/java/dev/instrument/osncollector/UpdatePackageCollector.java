package dev.instrument.osncollector;

import android.content.Context;
import android.os.Environment;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Finds and optionally copies update containers without applying or executing them. */
final class UpdatePackageCollector {
    private static final int MAX_ENTRIES = 20000;
    private static final int MAX_ZIP_DIRECTORY_ENTRIES = 256;
    private static final long COPY_RESERVE = 1024L * 1024L * 1024L;
    private static final long MAX_COPY_BYTES = 8L * 1024L * 1024L * 1024L;
    private static final String[] EXTENSIONS = {
            ".zip", ".bin", ".img", ".payload", ".ota", ".upd",
            ".tgz", ".tar", ".gz", ".7z", ".pkg"
    };

    private UpdatePackageCollector() {}

    static Facts collect(Context context, File collectionDirectory, boolean copyCandidates,
            ProgressListener progress) throws IOException, JSONException {
        List<Root> roots = roots(context, collectionDirectory);
        File output = new File(collectionDirectory, "update-packages");
        if (copyCandidates && !output.mkdirs() && !output.isDirectory()) {
            throw new IOException("Cannot create update-packages directory");
        }

        JSONArray probes = new JSONArray();
        JSONArray candidates = new JSONArray();
        StringBuilder csv = new StringBuilder("\uFEFF");
        csv.append("path,root,file_name,size,can_read,classification,payload_bin,"
                + "updater_script,zip_entries,copy_status,copied_relative_path,sha256,error\n");
        Set<String> visited = new HashSet<>();
        int scanned = 0;
        int candidateCount = 0;
        int copiedCount = 0;
        long candidateBytes = 0L;
        long copiedBytes = 0L;

        for (int rootIndex = 0; rootIndex < roots.size(); rootIndex++) {
            Root root = roots.get(rootIndex);
            progress.onProgress("扫描更新包位置 " + root.path, rootIndex, roots.size());
            File file = new File(root.path);
            boolean exists = file.exists();
            boolean directory = file.isDirectory();
            boolean canRead = exists && file.canRead();
            String[] children = directory ? file.list() : null;
            probes.put(new JSONObject()
                    .put("path", root.path)
                    .put("kind", root.kind)
                    .put("exists", exists)
                    .put("isDirectory", directory)
                    .put("canRead", canRead)
                    .put("listable", children != null)
                    .put("entryCount", children == null ? JSONObject.NULL : children.length));
            if (!exists || !canRead) continue;
            if (file.isFile() && isCandidate(file)) {
                scanned++;
                CandidateFacts facts = inspect(file, output, copyCandidates, candidates.length());
                candidateCount++;
                candidateBytes += Math.max(0L, facts.size);
                copiedCount += facts.copied ? 1 : 0;
                copiedBytes += facts.copiedBytes;
                candidates.put(facts.json);
                appendCsv(csv, root, facts);
                continue;
            }
            if (directory) {
                WalkTotals totals = walk(root, file, 0, output, copyCandidates,
                        visited, candidates, csv);
                scanned += totals.scanned;
                candidateCount += totals.candidates;
                copiedCount += totals.copied;
                candidateBytes += totals.candidateBytes;
                copiedBytes += totals.copiedBytes;
            }
            if (scanned >= MAX_ENTRIES) break;
        }

        boolean truncated = scanned >= MAX_ENTRIES;
        JSONObject rootJson = new JSONObject()
                .put("schema", "osn-collector/update-packages-v1")
                .put("generatedAt", now())
                .put("description",
                        "Candidates are identified by name and container signatures. "
                                + "Candidate does not mean OSN-compatible, authentic or installable.")
                .put("scannedEntries", scanned)
                .put("candidateCount", candidateCount)
                .put("candidateBytes", candidateBytes)
                .put("copyRequested", copyCandidates)
                .put("copiedCount", copiedCount)
                .put("copiedBytes", copiedBytes)
                .put("maxEntries", MAX_ENTRIES)
                .put("maxCopyBytesPerFile", MAX_COPY_BYTES)
                .put("copyReserveBytes", COPY_RESERVE)
                .put("truncated", truncated)
                .put("safety",
                        new JSONObject()
                                .put("packagesApplied", false)
                                .put("packagesExecuted", false)
                                .put("systemPropertiesChanged", false))
                .put("probes", probes)
                .put("candidates", candidates);
        write(new File(collectionDirectory, "update-packages.json"), rootJson.toString(2));
        write(new File(collectionDirectory, "update-packages.csv"), csv.toString());
        return new Facts(scanned, candidateCount, candidateBytes, copiedCount, copiedBytes,
                truncated);
    }

    private static WalkTotals walk(Root root, File directory, int depth, File output,
            boolean copyCandidates, Set<String> visited, JSONArray candidates,
            StringBuilder csv) throws IOException, JSONException {
        WalkTotals totals = new WalkTotals();
        if (depth > root.maxDepth || totals.scanned >= MAX_ENTRIES) return totals;
        if (isExcluded(directory)) return totals;
        File[] children = directory.listFiles();
        if (children == null) return totals;
        List<File> sorted = new ArrayList<>();
        for (File child : children) sorted.add(child);
        sorted.sort(Comparator.comparing(File::getName));
        for (File child : sorted) {
            if (totals.scanned >= MAX_ENTRIES) break;
            String canonical = canonical(child);
            if (canonical != null && !visited.add(canonical)) continue;
            totals.scanned++;
            if (child.isDirectory()) {
                WalkTotals nested = walk(root, child, depth + 1, output, copyCandidates,
                        visited, candidates, csv);
                totals.add(nested);
            } else if (child.isFile() && isCandidate(child)) {
                CandidateFacts facts = inspect(child, output, copyCandidates,
                        candidates.length());
                totals.candidates++;
                totals.candidateBytes += Math.max(0L, facts.size);
                if (facts.copied) {
                    totals.copied++;
                    totals.copiedBytes += facts.copiedBytes;
                }
                candidates.put(facts.json);
                appendCsv(csv, root, facts);
            }
        }
        return totals;
    }

    private static CandidateFacts inspect(File source, File output, boolean copyRequested,
            int index) throws IOException, JSONException {
        boolean canRead = source.isFile() && source.canRead();
        long size = source.length();
        ContainerType container = containerType(source, canRead);
        JSONArray entries = new JSONArray();
        boolean payloadBin = false;
        boolean updaterScript = false;
        boolean metadata = false;
        if (container == ContainerType.ANDROID_OTA_ZIP) {
            int limit = Math.min(MAX_ZIP_DIRECTORY_ENTRIES, 256);
            try (ZipFile zip = new ZipFile(source)) {
                Enumeration<? extends ZipEntry> enumeration = zip.entries();
                while (enumeration.hasMoreElements() && entries.length() < limit) {
                    ZipEntry entry = enumeration.nextElement();
                    String name = entry.getName() == null ? "" : entry.getName();
                    String lower = name.toLowerCase(Locale.US);
                    if (lower.equals("payload.bin") || lower.endsWith("/payload.bin")) {
                        payloadBin = true;
                    }
                    if (lower.endsWith("meta-inf/com/google/android/update-binary")
                            || lower.endsWith("meta-inf/com/google/android/updater-script")
                            || lower.endsWith("meta-inf/com/android/metadata")) {
                        updaterScript = true;
                    }
                    if (lower.endsWith("meta-inf/com/android/metadata")) metadata = true;
                    if (entries.length() < 80) {
                        entries.put(new JSONObject()
                                .put("name", name)
                                .put("size", entry.getSize())
                                .put("directory", entry.isDirectory()));
                    }
                }
            } catch (IOException | RuntimeException unreadableZip) {
                container = ContainerType.UNREADABLE_ZIP;
            }
        }
        if (payloadBin || updaterScript) {
            container = ContainerType.ANDROID_OTA_ZIP;
        } else if (container == ContainerType.ANDROID_OTA_ZIP) {
            container = ContainerType.ZIP_ARCHIVE;
        }

        String status = "NOT_REQUESTED";
        String relative = null;
        String sha = null;
        String error = null;
        long copiedBytes = 0L;
        boolean copied = false;
        if (copyRequested) {
            if (!canRead || size <= 0) {
                status = "SKIPPED_NOT_READABLE";
                error = size <= 0 ? "Empty or inaccessible file" : "File is not readable";
            } else if (size > MAX_COPY_BYTES) {
                status = "SKIPPED_TOO_LARGE";
                error = "File exceeds the per-file copy limit";
            } else if (output.getUsableSpace() > 0
                    && output.getUsableSpace() < size + COPY_RESERVE) {
                status = "SKIPPED_NO_SPACE";
                error = "Less than 1 GiB would remain after copy";
            } else {
                String fileName = String.format(Locale.US, "%04d_%s",
                        index + 1, InventoryCollector.safeName(source.getName()));
                File destination = new File(output, fileName);
                try {
                    sha = copyAndHash(source, destination);
                    if (destination.length() != size) {
                        destination.delete();
                        throw new IOException("Copied size differs");
                    }
                    copied = true;
                    copiedBytes = size;
                    status = "COPIED";
                    relative = "update-packages/" + fileName;
                } catch (Exception failure) {
                    destination.delete();
                    status = "FAILED";
                    error = failure.getClass().getSimpleName();
                }
            }
        }

        JSONObject json = new JSONObject()
                .put("path", source.getAbsolutePath())
                .put("fileName", source.getName())
                .put("size", size)
                .put("canRead", canRead)
                .put("classification", container.name())
                .put("hasPayloadBin", payloadBin)
                .put("hasUpdaterOrMetadata", updaterScript)
                .put("hasAndroidMetadata", metadata)
                .put("zipEntriesTruncated", entries.length() >= MAX_ZIP_DIRECTORY_ENTRIES)
                .put("zipEntries", entries)
                .put("copyStatus", status)
                .put("copiedBytes", copiedBytes)
                .put("copiedRelativePath", nullable(relative))
                .put("sha256", nullable(sha))
                .put("error", nullable(error));
        return new CandidateFacts(json, size, copied, copiedBytes, payloadBin, updaterScript,
                entries.length(), status, relative, sha, error);
    }

    private static ContainerType containerType(File file, boolean canRead) {
        String name = file.getName().toLowerCase(Locale.US);
        byte[] header = readHeader(file, canRead);
        if (header.length >= 4 && header[0] == 'P' && header[1] == 'K') {
            return ContainerType.ANDROID_OTA_ZIP;
        }
        if (header.length >= 4 && header[0] == 'C' && header[1] == 'r'
                && header[2] == 'A' && header[3] == 'U') {
            return ContainerType.UPDATE_PAYLOAD;
        }
        if (header.length >= 4 && (header[0] & 0xff) == 0xed
                && (header[1] & 0xff) == 0x26 && (header[2] & 0xff) == 0xff
                && (header[3] & 0xff) == 0x3a) {
            return ContainerType.ANDROID_SPARSE_IMAGE;
        }
        if (name.endsWith(".img")) return ContainerType.FIRMWARE_IMAGE;
        if (name.endsWith(".zip")) return ContainerType.ZIP_ARCHIVE;
        if (name.endsWith(".bin") || name.endsWith(".payload")) {
            return ContainerType.FIRMWARE_IMAGE;
        }
        return ContainerType.UPDATE_CONTAINER;
    }

    private static byte[] readHeader(File file, boolean canRead) {
        if (!canRead) return new byte[0];
        try (FileInputStream input = new FileInputStream(file)) {
            byte[] bytes = new byte[8];
            int total = 0;
            while (total < bytes.length) {
                int count = input.read(bytes, total, bytes.length - total);
                if (count < 0) break;
                total += count;
            }
            if (total == bytes.length) return bytes;
            byte[] partial = new byte[total];
            System.arraycopy(bytes, 0, partial, 0, total);
            return partial;
        } catch (IOException unavailable) {
            return new byte[0];
        }
    }

    private static String copyAndHash(File source, File destination) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (Exception impossible) {
            throw new IllegalStateException(impossible);
        }
        try (FileInputStream input = new FileInputStream(source);
                FileOutputStream output = new FileOutputStream(destination)) {
            byte[] buffer = new byte[128 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
                digest.update(buffer, 0, count);
            }
            output.getFD().sync();
        }
        return hex(digest.digest());
    }

    private static List<Root> roots(Context context, File collectionDirectory) {
        List<Root> roots = new ArrayList<>();
        for (String path : new String[] {
                "/data/ota_package", "/data/ota", "/data/vendor/ota", "/cache/recovery",
                "/cache/ota"
        }) roots.add(new Root(path, "system_ota_path", 3));

        Set<String> publicRoots = new HashSet<>();
        addRoot(publicRoots, Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), "public_download", 4);
        addRoot(publicRoots, Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOCUMENTS), "public_document", 4);
        File external = Environment.getExternalStorageDirectory();
        addRoot(publicRoots, external, "external_storage", 3);
        File[] appDirs = context.getExternalFilesDirs(null);
        if (appDirs != null) {
            for (File appDir : appDirs) {
                if (appDir == null) continue;
                File storage = storageMount(appDir);
                addRoot(publicRoots, storage, "mounted_storage", 3);
            }
        }
        for (String path : publicRoots) {
            if (!isWithin(path, collectionDirectory.getAbsolutePath())) {
                roots.add(new Root(path, "public_or_mounted_storage", 4));
            }
        }
        roots.sort(Comparator.comparing(root -> root.path));
        return roots;
    }

    private static void addRoot(Set<String> roots, File root, String kind, int depth) {
        if (root != null && root.getAbsolutePath().startsWith("/")) {
            roots.add(root.getAbsolutePath());
        }
    }

    private static File storageMount(File appDir) {
        File current = appDir;
        while (current != null) {
            File parent = current.getParentFile();
            if (parent != null && "/storage".equals(parent.getAbsolutePath())) return current;
            current = parent;
        }
        return null;
    }

    private static boolean isWithin(String path, String parent) {
        String normalized = path.replace('\\', '/');
        String normalizedParent = parent.replace('\\', '/').replaceAll("/+$", "");
        return normalized.equals(normalizedParent)
                || normalized.startsWith(normalizedParent + "/");
    }

    private static boolean isCandidate(File file) {
        String name = file.getName().toLowerCase(Locale.US);
        for (String extension : EXTENSIONS) if (name.endsWith(extension)) return true;
        return false;
    }

    private static boolean isExcluded(File directory) {
        String path = directory.getAbsolutePath().replace('\\', '/');
        return path.contains("/Android/data")
                || path.contains("/Android/obb")
                || path.endsWith("/collections");
    }

    private static String canonical(File file) {
        try {
            return file.getCanonicalPath();
        } catch (IOException unavailable) {
            return null;
        }
    }

    private static void appendCsv(StringBuilder csv, Root root, CandidateFacts facts) {
        String path = facts.json.optString("path", "");
        String fileName = facts.json.optString("fileName", "");
        String classification = facts.json.optString("classification", "");
        String canRead = String.valueOf(facts.json.optBoolean("canRead", false));
        String size = String.valueOf(facts.size);
        csv.append(InventoryCollector.csv(path)).append(',')
                .append(InventoryCollector.csv(root.path)).append(',')
                .append(InventoryCollector.csv(fileName)).append(',')
                .append(size).append(',')
                .append(canRead).append(',')
                .append(InventoryCollector.csv(classification)).append(',')
                .append(facts.payloadBin).append(',')
                .append(facts.updaterScript).append(',')
                .append(facts.zipEntryCount).append(',')
                .append(InventoryCollector.csv(facts.copyStatus)).append(',')
                .append(InventoryCollector.csv(facts.relative)).append(',')
                .append(InventoryCollector.csv(facts.sha256)).append(',')
                .append(InventoryCollector.csv(facts.error)).append('\n');
    }

    private static void write(File file, String value) throws IOException {
        try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(
                new FileOutputStream(file), StandardCharsets.UTF_8))) {
            writer.write(value);
        }
    }

    private static String now() {
        return new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(new Date());
    }

    private static Object nullable(String value) {
        return value == null ? JSONObject.NULL : value;
    }

    private static String hex(byte[] bytes) {
        StringBuilder value = new StringBuilder(bytes.length * 2);
        for (byte item : bytes) value.append(String.format(Locale.US, "%02x", item & 0xff));
        return value.toString();
    }

    static final class Facts {
        final int scannedEntries;
        final int candidateCount;
        final long candidateBytes;
        final int copiedCount;
        final long copiedBytes;
        final boolean truncated;

        Facts(int scannedEntries, int candidateCount, long candidateBytes, int copiedCount,
                long copiedBytes, boolean truncated) {
            this.scannedEntries = scannedEntries;
            this.candidateCount = candidateCount;
            this.candidateBytes = candidateBytes;
            this.copiedCount = copiedCount;
            this.copiedBytes = copiedBytes;
            this.truncated = truncated;
        }
    }

    private enum ContainerType {
        ANDROID_OTA_ZIP,
        UPDATE_PAYLOAD,
        ANDROID_SPARSE_IMAGE,
        FIRMWARE_IMAGE,
        ZIP_ARCHIVE,
        UPDATE_CONTAINER,
        UNREADABLE_ZIP
    }

    private static final class Root {
        final String path;
        final String kind;
        final int maxDepth;

        Root(String path, String kind, int maxDepth) {
            this.path = path;
            this.kind = kind;
            this.maxDepth = maxDepth;
        }
    }

    private static final class CandidateFacts {
        final JSONObject json;
        final long size;
        final boolean copied;
        final long copiedBytes;
        final boolean payloadBin;
        final boolean updaterScript;
        final int zipEntryCount;
        final String copyStatus;
        final String relative;
        final String sha256;
        final String error;

        CandidateFacts(JSONObject json, long size, boolean copied, long copiedBytes,
                boolean payloadBin, boolean updaterScript, int zipEntryCount,
                String copyStatus, String relative, String sha256, String error) {
            this.json = json;
            this.size = size;
            this.copied = copied;
            this.copiedBytes = copiedBytes;
            this.payloadBin = payloadBin;
            this.updaterScript = updaterScript;
            this.zipEntryCount = zipEntryCount;
            this.copyStatus = copyStatus;
            this.relative = relative;
            this.sha256 = sha256;
            this.error = error;
        }
    }

    private static final class WalkTotals {
        int scanned;
        int candidates;
        int copied;
        long candidateBytes;
        long copiedBytes;

        void add(WalkTotals other) {
            scanned += other.scanned;
            candidates += other.candidates;
            copied += other.copied;
            candidateBytes += other.candidateBytes;
            copiedBytes += other.copiedBytes;
        }
    }
}
