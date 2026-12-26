package dev.instrument.osncollector;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.ComponentInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import android.content.pm.ProviderInfo;
import android.content.pm.ServiceInfo;
import android.content.pm.Signature;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.util.DisplayMetrics;
import android.view.Display;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class InventoryCollector {
    public static final String SCHEMA = "osn-collector/1";
    private static final long STORAGE_RESERVE_BYTES = 512L * 1024L * 1024L;
    private static final Pattern PROPERTY = Pattern.compile("^\\[([^]]+)]\\s*:\\s*\\[(.*)]$");
    private static final Pattern SENSITIVE_PROPERTY = Pattern.compile(
            "(serial|vin|imei|meid|iccid|android_id|device_id|mac|bssid|wifi.*address|"
                    + "bluetooth.*address|account|token|secret|password)",
            Pattern.CASE_INSENSITIVE);
    private static final String[] VENDOR_PREFIXES = {
            "com.ecarx", "com.geely", "com.lynk", "com.autonavi", "com.baidu",
            "com.netease.cloudmusic.iot", "com.sinyee", "com.qti", "com.qualcomm"
    };

    private final Context context;
    private final Map<String, String> permissionProtectionCache = new HashMap<>();

    public InventoryCollector(Context context) {
        this.context = context.getApplicationContext();
    }

    public CollectionResult collect(boolean copyReadableApks, boolean extractSystemAssets,
            ProgressListener progress) throws IOException, JSONException {
        File root = collectionsRoot();
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        File directory = uniqueDirectory(root, "OSN采集_" + stamp);
        if (!directory.mkdirs()) throw new IOException("Cannot create collection directory");
        File copiedApkDirectory = new File(directory, "apk");
        if (copyReadableApks && !copiedApkDirectory.mkdirs()) {
            throw new IOException("Cannot create APK directory");
        }

        progress.onProgress("读取系统、显示和属性", 0, 1);
        String generatedAt = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US)
                .format(new Date());
        JSONObject system = collectSystem(generatedAt);
        writeJson(new File(directory, "system.json"), system);

        progress.onProgress("抓取系统服务、显示和 HAL 快照", 0, 1);
        SystemEvidenceCollector.Facts systemEvidence =
                SystemEvidenceCollector.collect(directory, progress);

        progress.onProgress("盘点系统框架、权限配置和 OTA 路径", 0, 1);
        FilesystemEvidenceCollector.Facts systemFiles =
                FilesystemEvidenceCollector.collect(directory, extractSystemAssets, progress);
        UpdatePackageCollector.Facts updatePackages =
                UpdatePackageCollector.collect(context, directory, extractSystemAssets, progress);

        PackageManager packageManager = context.getPackageManager();
        int flags = PackageManager.GET_ACTIVITIES
                | PackageManager.GET_SERVICES
                | PackageManager.GET_RECEIVERS
                | PackageManager.GET_PROVIDERS
                | PackageManager.GET_PERMISSIONS
                | PackageManager.GET_SIGNATURES
                | PackageManager.GET_DISABLED_COMPONENTS;
        List<PackageInfo> packages = new ArrayList<>(
                packageManager.getInstalledPackages(flags));
        packages.sort(Comparator.comparing(value -> value.packageName));

        JSONArray packageArray = new JSONArray();
        JSONArray componentArray = new JSONArray();
        JSONArray permissionArray = new JSONArray();
        StringBuilder packageCsv = new StringBuilder();
        packageCsv.append(utf8Bom()).append(
                "package,label,version_name,version_code,uid,is_system,is_updated_system,"
                        + "debuggable,target_sdk,min_sdk,primary_cpu_abi,source_dir,source_size,"
                        + "split_count,activities,services,receivers,providers,readable_apk_files,"
                        + "copied_apk_files,signature_sha256\n");
        StringBuilder apkCsv = new StringBuilder();
        apkCsv.append(utf8Bom()).append(
                "package,path,file_name,exists,can_read,size,sha256,copy_status,"
                        + "copied_relative_path,copy_error\n");
        StringBuilder componentCsv = new StringBuilder();
        componentCsv.append(utf8Bom()).append(
                "type,package,component,exported,enabled,permission,authorities,intent_actions\n");

        int systemPackages = 0;
        int userPackages = 0;
        int readableApks = 0;
        int copiedApks = 0;
        int failedApks = 0;
        long readableApkBytes = 0L;

        for (int index = 0; index < packages.size(); index++) {
            PackageInfo info = packages.get(index);
            progress.onProgress("分析应用 " + info.packageName, index, packages.size());
            PackageFacts facts = collectPackage(packageManager, info, directory,
                    copyReadableApks, apkCsv, componentArray, componentCsv, permissionArray);
            packageArray.put(facts.json);
            readableApks += facts.readableApkCount;
            copiedApks += facts.copiedApkCount;
            failedApks += facts.failedApkCount;
            readableApkBytes += facts.readableApkBytes;
            if (facts.systemPackage) systemPackages++;
            else userPackages++;
            packageCsv.append(csv(info.packageName)).append(',')
                    .append(csv(facts.label)).append(',')
                    .append(csv(info.versionName)).append(',')
                    .append(info.getLongVersionCode()).append(',')
                    .append(info.applicationInfo.uid).append(',')
                    .append(facts.systemPackage).append(',')
                    .append(facts.updatedSystemPackage).append(',')
                    .append(facts.debuggable).append(',')
                    .append(info.applicationInfo.targetSdkVersion).append(',')
                    .append(info.applicationInfo.minSdkVersion).append(',')
                    .append(csv(stringField(info.applicationInfo, "primaryCpuAbi"))).append(',')
                    .append(csv(info.applicationInfo.sourceDir)).append(',')
                    .append(facts.primarySize).append(',')
                    .append(facts.splitCount).append(',')
                    .append(info.activities == null ? 0 : info.activities.length).append(',')
                    .append(info.services == null ? 0 : info.services.length).append(',')
                    .append(info.receivers == null ? 0 : info.receivers.length).append(',')
                    .append(info.providers == null ? 0 : info.providers.length).append(',')
                    .append(facts.readableApkCount).append(',')
                    .append(facts.copiedApkCount).append(',')
                    .append(csv(facts.signatureSha256)).append('\n');
        }

        JSONObject packageRoot = new JSONObject()
                .put("schema", "osn-collector/packages-v1")
                .put("generatedAt", generatedAt)
                .put("source", "android.content.pm.PackageManager")
                .put("packageCount", packages.size())
                .put("systemPackageCount", systemPackages)
                .put("userPackageCount", userPackages)
                .put("readableApkFileCount", readableApks)
                .put("copiedApkFileCount", copiedApks)
                .put("copyReadableApksRequested", copyReadableApks)
                .put("packages", packageArray);
        writeJson(new File(directory, "packages.json"), packageRoot);
        writeText(new File(directory, "packages.csv"), packageCsv.toString());
        writeText(new File(directory, "apk-files.csv"), apkCsv.toString());
        writeText(new File(directory, "components.csv"), componentCsv.toString());

        JSONArray vendorCandidates = new JSONArray();
        for (PackageInfo info : packages) {
            for (String prefix : VENDOR_PREFIXES) {
                if (info.packageName.startsWith(prefix)) {
                    vendorCandidates.put(info.packageName);
                    break;
                }
            }
        }
        JSONObject interfaces = new JSONObject()
                .put("schema", "osn-collector/interfaces-v1")
                .put("generatedAt", generatedAt)
                .put("description",
                        "PackageManager-visible components, permissions and shared libraries. "
                                + "Visibility is not proof of access or runtime compatibility.")
                .put("heuristicVendorPackages", vendorCandidates)
                .put("sharedLibraries", collectSharedLibraries(packageManager))
                .put("components", componentArray)
                .put("permissions", permissionArray);
        writeJson(new File(directory, "interfaces.json"), interfaces);

        JSONObject summary = new JSONObject()
                .put("schema", SCHEMA)
                .put("generatedAt", generatedAt)
                .put("packageCount", packages.size())
                .put("systemPackageCount", systemPackages)
                .put("userPackageCount", userPackages)
                .put("readableApkFileCount", readableApks)
                .put("copiedApkFileCount", copiedApks)
                .put("failedApkFileCount", failedApks)
                .put("copyReadableApksRequested", copyReadableApks)
                .put("extractSystemAssetsRequested", extractSystemAssets)
                .put("systemEvidence", new JSONObject()
                        .put("commandCount", systemEvidence.commandCount)
                        .put("capturedCount", systemEvidence.capturedCount)
                        .put("outputBytes", systemEvidence.outputBytes)
                        .put("largestOutputBytes", systemEvidence.largestOutputBytes)
                        .put("report", "system-dumps/commands.json"))
                .put("systemFiles", new JSONObject()
                        .put("visitedEntries", systemFiles.visitedEntries)
                        .put("fileCount", systemFiles.fileCount)
                        .put("readableFileCount", systemFiles.readableFileCount)
                        .put("copiedAssetCount", systemFiles.copiedAssetCount)
                        .put("readableBytes", systemFiles.readableBytes)
                        .put("truncated", systemFiles.truncated)
                        .put("report", "system-files.json"))
                .put("updatePackages", new JSONObject()
                        .put("scannedEntries", updatePackages.scannedEntries)
                        .put("candidateCount", updatePackages.candidateCount)
                        .put("candidateBytes", updatePackages.candidateBytes)
                        .put("copiedCount", updatePackages.copiedCount)
                        .put("copiedBytes", updatePackages.copiedBytes)
                        .put("truncated", updatePackages.truncated)
                        .put("report", "update-packages.json"))
                .put("limits", new JSONObject()
                        .put("unprivilegedPackageManagerInventory", true)
                        .put("arbitraryDataAppRead", false)
                        .put("adbOrPlatformSignatureBypass", false)
                        .put("onDeviceDecompilation", false)
                        .put("updatePackagesApplied", false)
                        .put("automaticUpload", false));
        writeJson(new File(directory, "summary.json"), summary);
        writeText(new File(directory, "README.txt"), readme(summary));

        progress.onProgress("正在打包 ZIP", packages.size(), packages.size());
        File zip = new File(root, directory.getName() + ".zip");
        zipDirectory(directory, zip);
        progress.onProgress("采集完成", packages.size(), packages.size());
        return new CollectionResult(directory, zip, packages.size(), systemPackages, userPackages,
                readableApks, copiedApks, failedApks, readableApkBytes,
                systemEvidence.commandCount, systemFiles.fileCount,
                systemFiles.copiedAssetCount, updatePackages.candidateCount,
                updatePackages.copiedCount, updatePackages.copiedBytes);
    }

    private PackageFacts collectPackage(PackageManager pm, PackageInfo info, File directory,
            boolean copyReadable, StringBuilder apkCsv, JSONArray componentArray,
            StringBuilder componentCsv, JSONArray permissionArray) throws JSONException {
        ApplicationInfo app = info.applicationInfo;
        JSONObject item = new JSONObject();
        String label;
        try {
            CharSequence rawLabel = app != null ? pm.getApplicationLabel(app) : info.packageName;
            label = rawLabel == null ? info.packageName : rawLabel.toString();
        } catch (RuntimeException unavailable) {
            label = info.packageName;
        }
        int appFlags = app == null ? 0 : app.flags;
        boolean system = (appFlags & ApplicationInfo.FLAG_SYSTEM) != 0;
        boolean updatedSystem = (appFlags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
        boolean debuggable = (appFlags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        String signatureSha256 = signatureSha256(info.signatures);

        String primaryCpuAbi = stringField(app, "primaryCpuAbi");
        List<String> paths = new ArrayList<>();
        if (app != null && app.sourceDir != null) paths.add(app.sourceDir);
        String[] splitSourceDirs = stringArrayField(info, "splitSourceDirs");
        if (splitSourceDirs != null) Collections.addAll(paths, splitSourceDirs);
        paths = new ArrayList<>(new LinkedHashSet<>(paths));

        JSONArray apkFiles = new JSONArray();
        int readableFiles = 0;
        int copiedFiles = 0;
        int failedFiles = 0;
        long readableBytes = 0L;
        long primarySize = -1L;
        for (int index = 0; index < paths.size(); index++) {
            String path = paths.get(index);
            File source = new File(path);
            boolean exists = source.exists();
            boolean canRead = exists && source.isFile() && source.canRead();
            long size = exists ? source.length() : -1L;
            if (index == 0) primarySize = size;
            if (canRead) {
                readableFiles++;
                if (size > 0) readableBytes += size;
            }
            JSONObject file = new JSONObject()
                    .put("path", path)
                    .put("fileName", source.getName())
                    .put("exists", exists)
                    .put("canRead", canRead)
                    .put("size", size)
                    .put("copyStatus", "NOT_REQUESTED");
            String sha = JSONObject.NULL.toString();
            String copiedRelative = JSONObject.NULL.toString();
            String copyError = JSONObject.NULL.toString();
            if (copyReadable && canRead) {
                CopyOutcome outcome = copyApk(source, directory, info.packageName, index);
                if (outcome.copied) {
                    copiedFiles++;
                    sha = outcome.sha256;
                    copiedRelative = outcome.relativePath;
                    file.put("copyStatus", "COPIED")
                            .put("sha256", outcome.sha256)
                            .put("copiedRelativePath", outcome.relativePath)
                            .put("copiedSize", outcome.bytes);
                } else {
                    failedFiles++;
                    copyError = outcome.error;
                    file.put("copyStatus", outcome.status).put("copyError", outcome.error);
                }
            } else if (copyReadable) {
                file.put("copyStatus", "SKIPPED_NOT_READABLE");
            }
            apkFiles.put(file);
            apkCsv.append(csv(info.packageName)).append(',')
                    .append(csv(path)).append(',')
                    .append(csv(source.getName())).append(',')
                    .append(exists).append(',')
                    .append(canRead).append(',')
                    .append(size).append(',')
                    .append(csv(sha)).append(',')
                    .append(file.optString("copyStatus", "NOT_REQUESTED")).append(',')
                    .append(csv(copiedRelative)).append(',')
                    .append(csv(copyError)).append('\n');
        }

        addComponents("activity", info.packageName, info.activities,
                componentArray, componentCsv);
        addComponents("service", info.packageName, info.services,
                componentArray, componentCsv);
        addComponents("receiver", info.packageName, info.receivers,
                componentArray, componentCsv);
        addComponents("provider", info.packageName, info.providers,
                componentArray, componentCsv);
        addPermissions(pm, info.packageName, info.requestedPermissions,
                info.requestedPermissionsFlags, permissionArray);

        try {
            item.put("packageName", info.packageName)
                    .put("label", label)
                    .put("versionName", nullable(info.versionName))
                    .put("versionCode", info.getLongVersionCode())
                    .put("uid", app == null ? -1 : app.uid)
                    .put("isSystem", system)
                    .put("isUpdatedSystem", updatedSystem)
                    .put("isDebuggable", debuggable)
                    .put("targetSdk", app == null ? -1 : app.targetSdkVersion)
                    .put("minSdk", app == null ? -1 : app.minSdkVersion)
                    .put("processName", nullable(app == null ? null : app.processName))
                    .put("primaryCpuAbi", nullable(primaryCpuAbi))
                    .put("nativeLibraryDir", nullable(app == null ? null : app.nativeLibraryDir))
                    .put("sourceDir", nullable(app == null ? null : app.sourceDir))
                    .put("publicSourceDir", nullable(app == null ? null : app.publicSourceDir))
                    .put("dataDir", nullable(app == null ? null : app.dataDir))
                    .put("firstInstallTime", info.firstInstallTime)
                    .put("lastUpdateTime", info.lastUpdateTime)
                    .put("signatureSha256", nullable(signatureSha256))
                    .put("splitCount", info.splitNames == null ? 0 : info.splitNames.length)
                    .put("apkFiles", apkFiles)
                    .put("requestedPermissions",
                            strings(info.requestedPermissions))
                    .put("componentCounts", new JSONObject()
                            .put("activities", info.activities == null ? 0 : info.activities.length)
                            .put("services", info.services == null ? 0 : info.services.length)
                            .put("receivers", info.receivers == null ? 0 : info.receivers.length)
                            .put("providers", info.providers == null ? 0 : info.providers.length));
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
        return new PackageFacts(item, label, system, updatedSystem, debuggable,
                readableFiles, copiedFiles, failedFiles, readableBytes, primarySize,
                paths.size(), signatureSha256);
    }

    private void addComponents(String type, String packageName, ComponentInfo[] components,
            JSONArray output, StringBuilder csvOutput) throws JSONException {
        if (components == null) return;
        for (ComponentInfo component : components) {
            if (component == null) continue;
            String authorities = component instanceof ProviderInfo
                    ? stringField(component, "authorities") : null;
            JSONArray actions = new JSONArray();
            android.content.IntentFilter[] intentFilters = intentFilterArrayField(component);
            if (intentFilters != null) {
                for (android.content.IntentFilter filter : intentFilters) {
                    if (filter == null || filter.countActions() == 0) continue;
                    for (int index = 0; index < filter.countActions(); index++) {
                        actions.put(filter.getAction(index));
                    }
                }
            }
            JSONObject entry = new JSONObject()
                    .put("type", type)
                    .put("packageName", packageName)
                    .put("name", component.name)
                    .put("exported", component.exported)
                    .put("enabled", component.enabled)
                    .put("permission", nullable(stringField(component, "permission")))
                    .put("processName", nullable(component.processName))
                    .put("authorities", nullable(authorities))
                    .put("intentActions", actions);
            output.put(entry);
            csvOutput.append(csv(type)).append(',')
                    .append(csv(packageName)).append(',')
                    .append(csv(component.name)).append(',')
                    .append(component.exported).append(',')
                    .append(component.enabled).append(',')
                    .append(csv(stringField(component, "permission"))).append(',')
                    .append(csv(authorities)).append(',')
                    .append(csv(join(actions))).append('\n');
        }
    }

    private void addPermissions(PackageManager pm, String packageName, String[] requested,
            int[] flags, JSONArray output) throws JSONException {
        if (requested == null) return;
        for (int index = 0; index < requested.length; index++) {
            String permission = requested[index];
            boolean granted = flags != null && index < flags.length
                    && (flags[index] & PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0;
            String protection = permissionProtectionCache.get(permission);
            if (protection == null) {
                protection = "UNKNOWN";
                try {
                    PermissionInfo info = pm.getPermissionInfo(permission, 0);
                    protection = protectionName(info.protectionLevel);
                } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
                    // OEM-specific permission metadata may not be exposed.
                }
                permissionProtectionCache.put(permission, protection);
            }
            output.put(new JSONObject()
                    .put("packageName", packageName)
                    .put("permission", permission)
                    .put("granted", granted)
                    .put("protectionLevel", protection)
                    .put("requestedFlags", flags != null && index < flags.length ? flags[index] : -1));
        }
    }

    private JSONObject collectSystem(String generatedAt) throws JSONException {
        JSONObject root = new JSONObject();
        ActivityManager activityManager = context.getSystemService(ActivityManager.class);
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        if (activityManager != null) activityManager.getMemoryInfo(memory);
        Runtime runtime = Runtime.getRuntime();
        JSONObject build = new JSONObject()
                .put("manufacturer", Build.MANUFACTURER)
                .put("brand", Build.BRAND)
                .put("model", Build.MODEL)
                .put("device", Build.DEVICE)
                .put("product", Build.PRODUCT)
                .put("board", Build.BOARD)
                .put("hardware", Build.HARDWARE)
                .put("display", Build.DISPLAY)
                .put("id", Build.ID)
                .put("incremental", Build.VERSION.INCREMENTAL)
                .put("type", Build.TYPE)
                .put("tags", Build.TAGS)
                .put("fingerprint", Build.FINGERPRINT)
                .put("bootloader", nullable(Build.BOOTLOADER))
                .put("radio", nullable(Build.getRadioVersion()));
        JSONObject android = new JSONObject()
                .put("release", Build.VERSION.RELEASE)
                .put("sdk", Build.VERSION.SDK_INT)
                .put("previewSdk", Build.VERSION.PREVIEW_SDK_INT)
                .put("securityPatch", nullable(Build.VERSION.SECURITY_PATCH));
        JSONObject memoryJson = new JSONObject()
                .put("totalBytes", memory.totalMem)
                .put("availableBytes", memory.availMem)
                .put("lowMemory", memory.lowMemory)
                .put("thresholdBytes", memory.threshold)
                .put("runtimeMaxBytes", runtime.maxMemory())
                .put("processUsedBytes", runtime.totalMemory() - runtime.freeMemory());
        JSONObject storage = new JSONObject()
                .put("internal", storage(context.getFilesDir().getAbsolutePath()))
                .put("externalApp", context.getExternalFilesDir(null) == null
                        ? JSONObject.NULL
                        : storage(context.getExternalFilesDir(null).getAbsolutePath()))
                .put("publicDownloads", storage(Environment.DIRECTORY_DOWNLOADS));
        root.put("schema", SCHEMA)
                .put("generatedAt", generatedAt)
                .put("collector", new JSONObject()
                        .put("packageName", context.getPackageName())
                        .put("version", appVersion())
                        .put("readOnly", true)
                        .put("networkPermission", false))
                .put("build", build)
                .put("android", android)
                .put("runtime", new JSONObject()
                        .put("javaVmVersion", System.getProperty("java.vm.version"))
                        .put("javaVmName", System.getProperty("java.vm.name"))
                        .put("osArch", System.getProperty("os.arch"))
                        .put("supportedAbis", strings(Build.SUPPORTED_ABIS))
                        .put("supported32BitAbis", strings(Build.SUPPORTED_32_BIT_ABIS))
                        .put("supported64BitAbis", strings(Build.SUPPORTED_64_BIT_ABIS))
                        .put("availableProcessors", runtime.availableProcessors()))
                .put("memory", memoryJson)
                .put("storage", storage)
                .put("displays", collectDisplays())
                .put("systemProperties", collectProperties())
                .put("limits", new JSONObject()
                        .put("serialOrVinRead", false)
                        .put("otherAppDataRead", false)
                        .put("rootOrSystemModification", false)
                        .put("vehicleFunctionsCalled", false));
        return root;
    }

    private JSONArray collectDisplays() throws JSONException {
        JSONArray array = new JSONArray();
        DisplayManager manager = context.getSystemService(DisplayManager.class);
        if (manager == null) return array;
        for (Display display : manager.getDisplays()) {
            DisplayMetrics metrics = new DisplayMetrics();
            display.getRealMetrics(metrics);
            JSONArray modes = new JSONArray();
            Display.Mode[] available = display.getSupportedModes();
            if (available != null) {
                for (Display.Mode mode : available) {
                    modes.put(new JSONObject()
                            .put("modeId", mode.getModeId())
                            .put("width", mode.getPhysicalWidth())
                            .put("height", mode.getPhysicalHeight())
                            .put("refreshRate", mode.getRefreshRate()));
                }
            }
            array.put(new JSONObject()
                    .put("displayId", display.getDisplayId())
                    .put("name", display.getName())
                    .put("isDefault", display.getDisplayId() == Display.DEFAULT_DISPLAY)
                    .put("state", display.getState())
                    .put("flags", display.getFlags())
                    .put("widthPixels", metrics.widthPixels)
                    .put("heightPixels", metrics.heightPixels)
                    .put("densityDpi", metrics.densityDpi)
                    .put("density", metrics.density)
                    .put("refreshRate", display.getRefreshRate())
                    .put("rotation", display.getRotation())
                    .put("presentationCandidate", display.getDisplayId() != Display.DEFAULT_DISPLAY)
                    .put("supportedModes", modes));
        }
        return array;
    }

    private JSONArray collectProperties() throws JSONException {
        JSONArray array = new JSONArray();
        Process process = null;
        try {
            process = new ProcessBuilder("/system/bin/getprop").redirectErrorStream(true).start();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    Matcher match = PROPERTY.matcher(line);
                    if (!match.matches()) continue;
                    String key = match.group(1);
                    if (SENSITIVE_PROPERTY.matcher(key).find()) continue;
                    array.put(new JSONObject().put("name", key).put("value", match.group(2)));
                }
            }
            process.waitFor(5, TimeUnit.SECONDS);
        } catch (Exception unavailable) {
            array.put(new JSONObject()
                    .put("name", "collector.error")
                    .put("value", unavailable.getClass().getSimpleName()));
        } finally {
            if (process != null) process.destroy();
        }
        return array;
    }

    private static JSONArray collectSharedLibraries(PackageManager pm) throws JSONException {
        JSONArray libraries = new JSONArray();
        try {
            String[] names = pm.getSystemSharedLibraryNames();
            if (names != null) for (String name : names) libraries.put(name);
        } catch (RuntimeException ignored) {
            // The OEM may restrict shared-library queries.
        }
        return libraries;
    }

    private static JSONObject storage(String path) throws JSONException {
        try {
            StatFs stat = new StatFs(path);
            long block = stat.getBlockSizeLong();
            return new JSONObject()
                    .put("path", path)
                    .put("totalBytes", stat.getBlockCountLong() * block)
                    .put("availableBytes", stat.getAvailableBlocksLong() * block);
        } catch (RuntimeException unavailable) {
            return new JSONObject().put("path", path).put("error",
                    unavailable.getClass().getSimpleName());
        }
    }

    private CopyOutcome copyApk(File source, File directory, String packageName, int index) {
        File packageDirectory = new File(new File(directory, "apk"), safeName(packageName));
        if (!packageDirectory.exists() && !packageDirectory.mkdirs()) {
            return new CopyOutcome(false, "FAILED", null, null, 0L, "Cannot create package directory");
        }
        long size = source.length();
        if (size >= 0 && directory.getUsableSpace() > 0
                && directory.getUsableSpace() < size + STORAGE_RESERVE_BYTES) {
            return new CopyOutcome(false, "SKIPPED_NO_SPACE", null, null, 0L,
                    "Less than 512 MiB would remain after copy");
        }
        String fileName = String.format(Locale.US, "%02d_%s", index, safeName(source.getName()));
        File destination = new File(packageDirectory, fileName);
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (Exception impossible) {
            return new CopyOutcome(false, "FAILED", null, null, 0L, "SHA-256 unavailable");
        }
        long copied = 0L;
        try (FileInputStream input = new FileInputStream(source);
                FileOutputStream output = new FileOutputStream(destination)) {
            byte[] buffer = new byte[128 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
                digest.update(buffer, 0, count);
                copied += count;
            }
            output.getFD().sync();
        } catch (Exception failure) {
            destination.delete();
            return new CopyOutcome(false, "FAILED", null, null, copied,
                    failure.getClass().getSimpleName());
        }
        if (size >= 0 && copied != size) {
            destination.delete();
            return new CopyOutcome(false, "FAILED", null, null, copied,
                    "Copied byte count differs from source");
        }
        String relative;
        try {
            relative = directory.toPath().relativize(destination.toPath()).toString()
                    .replace(File.separatorChar, '/');
        } catch (RuntimeException impossible) {
            relative = "apk/" + packageName + "/" + fileName;
        }
        return new CopyOutcome(true, "COPIED", relative,
                hex(digest.digest()), copied, null);
    }

    private static void zipDirectory(File directory, File destination) throws IOException {
        if (destination.exists() && !destination.delete()) {
            throw new IOException("Cannot replace previous ZIP");
        }
        String prefix = directory.getName() + "/";
        try (ZipOutputStream zip = new ZipOutputStream(
                new FileOutputStream(destination), StandardCharsets.UTF_8)) {
            List<File> files = new ArrayList<>();
            collectFiles(directory, files);
            files.sort(Comparator.comparing(File::getAbsolutePath));
            byte[] buffer = new byte[128 * 1024];
            for (File file : files) {
                String relative = directory.toPath().relativize(file.toPath()).toString()
                        .replace(File.separatorChar, '/');
                zip.putNextEntry(new ZipEntry(prefix + relative));
                try (FileInputStream input = new FileInputStream(file)) {
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        zip.write(buffer, 0, count);
                    }
                }
                zip.closeEntry();
            }
        }
        if (!destination.isFile() || destination.length() == 0) {
            throw new IOException("ZIP was not created");
        }
    }

    private static void collectFiles(File root, List<File> output) {
        File[] children = root.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) collectFiles(child, output);
            else if (child.isFile()) output.add(child);
        }
    }

    private static void writeJson(File file, JSONObject value) throws IOException, JSONException {
        writeText(file, value.toString(2));
    }

    private static void writeText(File file, String value) throws IOException {
        try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(
                new FileOutputStream(file), StandardCharsets.UTF_8))) {
            writer.write(value);
        }
    }

    private File collectionsRoot() throws IOException {
        File root = context.getExternalFilesDir("collections");
        if (root == null) root = new File(context.getFilesDir(), "collections");
        if (!root.exists() && !root.mkdirs()) throw new IOException("Cannot create collections root");
        return root;
    }

    private static File uniqueDirectory(File parent, String name) {
        File candidate = new File(parent, name);
        int suffix = 2;
        while (candidate.exists()) candidate = new File(parent, name + "_" + suffix++);
        return candidate;
    }

    public static String safeName(String value) {
        if (value == null || value.isEmpty()) return "unknown";
        String safe = value.replaceAll("[^A-Za-z0-9._-]", "_");
        if (safe.length() > 120) safe = safe.substring(0, 120);
        return safe.isEmpty() ? "unknown" : safe;
    }

    static String csv(String value) {
        if (value == null) return "";
        return '"' + value.replace("\"", "\"\"") + '"';
    }

    private static String utf8Bom() {
        return "\uFEFF";
    }

    private static String signatureSha256(Signature[] signatures) {
        if (signatures == null || signatures.length == 0) return null;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (Signature signature : signatures) digest.update(signature.toByteArray());
            return hex(digest.digest());
        } catch (Exception unavailable) {
            return null;
        }
    }

    private static String protectionName(int protection) {
        switch (protection & PermissionInfo.PROTECTION_MASK_BASE) {
            case PermissionInfo.PROTECTION_NORMAL: return "normal";
            case PermissionInfo.PROTECTION_DANGEROUS: return "dangerous";
            case PermissionInfo.PROTECTION_SIGNATURE: return "signature";
            case PermissionInfo.PROTECTION_INTERNAL: return "internal";
            default: return "level_" + protection;
        }
    }

    private String appVersion() {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0)
                    .versionName;
        } catch (Exception unavailable) {
            return "unknown";
        }
    }

    private static JSONArray strings(String[] values) throws JSONException {
        JSONArray array = new JSONArray();
        if (values != null) for (String value : values) if (value != null) array.put(value);
        return array;
    }

    private static String stringField(Object target, String name) {
        Object value = field(target, name);
        return value instanceof String ? (String) value : null;
    }

    private static String[] stringArrayField(Object target, String name) {
        Object value = field(target, name);
        return value instanceof String[] ? (String[]) value : null;
    }

    private static android.content.IntentFilter[] intentFilterArrayField(Object target) {
        Object value = field(target, "intentFilters");
        return value instanceof android.content.IntentFilter[]
                ? (android.content.IntentFilter[]) value : null;
    }

    private static Object field(Object target, String name) {
        if (target == null) return null;
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                java.lang.reflect.Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(target);
            } catch (NoSuchFieldException missing) {
                type = type.getSuperclass();
            } catch (RuntimeException | IllegalAccessException unavailable) {
                return null;
            }
        }
        return null;
    }

    private static String join(JSONArray values) {
        StringBuilder text = new StringBuilder();
        for (int index = 0; index < values.length(); index++) {
            if (index > 0) text.append('|');
            text.append(values.optString(index));
        }
        return text.toString();
    }

    private static Object nullable(String value) {
        return value == null ? JSONObject.NULL : value;
    }

    private static String hex(byte[] bytes) {
        StringBuilder value = new StringBuilder(bytes.length * 2);
        for (byte item : bytes) value.append(String.format(Locale.US, "%02x", item & 0xff));
        return value.toString();
    }

    private static String readme(JSONObject summary) throws JSONException {
        return "LYNK OS N 采集器 0.2.1\n\n"
                + "安全边界\n"
                + "- 只读取当前应用有权访问的信息；不 root、不改 ADB/工程菜单、不绕过签名、不联网。\n"
                + "- sourceDir 被 PackageManager 列出，不代表普通应用能读取它的文件。\n"
                + "- 普通 APK 不能代替 ADB，也不能在车机上完成 JADX 反编译。\n\n"
                + "文件说明\n"
                + "- system.json：Build、Android、ABI、内存、存储、显示、过滤后的系统属性。\n"
                + "- packages.json：应用、版本、ABI、APK 路径、签名、组件计数和可读性。\n"
                + "- packages.csv：便于用表格筛选的应用汇总。\n"
                + "- components.csv / interfaces.json：Activity/Service/Receiver/Provider、导出状态和请求权限。\n"
                + "- apk-files.csv：每个 base/split APK 的路径、大小、复制结果和 SHA-256。\n"
                + "- system-dumps/：服务、显示、SurfaceFlinger、HAL、SELinux 和挂载快照。\n"
                + "- system-files.json / .csv：系统框架、权限 XML、属性、应用目录和 OTA 路径的可读性。\n"
                + "- system-assets/：仅在用户勾选系统资产且文件确实可读时存在。\n"
                + "- update-packages.json / .csv：更新包和固件候选、容器识别、复制与 SHA-256。\n"
                + "- apk/ 与 update-packages/：复制开关关闭时不存在或为空。\n\n"
                + "重要：更新包只被识别和复制，不会被安装、执行或刷入。OTA 常见 ZIP 需在电脑上\n"
                + "先用 payload_dumper 提取 payload.bin 对应分区，再分析 APK、JAR 和权限配置。\n\n"
                + "本次汇总\n" + summary.toString(2) + "\n";
    }

    private static final class PackageFacts {
        final JSONObject json;
        final String label;
        final boolean systemPackage;
        final boolean updatedSystemPackage;
        final boolean debuggable;
        final int readableApkCount;
        final int copiedApkCount;
        final int failedApkCount;
        final long readableApkBytes;
        final long primarySize;
        final int splitCount;
        final String signatureSha256;

        PackageFacts(JSONObject json, String label, boolean systemPackage,
                boolean updatedSystemPackage, boolean debuggable, int readableApkCount,
                int copiedApkCount, int failedApkCount, long readableApkBytes, long primarySize,
                int splitCount, String signatureSha256) {
            this.json = json;
            this.label = label;
            this.systemPackage = systemPackage;
            this.updatedSystemPackage = updatedSystemPackage;
            this.debuggable = debuggable;
            this.readableApkCount = readableApkCount;
            this.copiedApkCount = copiedApkCount;
            this.failedApkCount = failedApkCount;
            this.readableApkBytes = readableApkBytes;
            this.primarySize = primarySize;
            this.splitCount = splitCount;
            this.signatureSha256 = signatureSha256;
        }
    }

    private static final class CopyOutcome {
        final boolean copied;
        final String status;
        final String relativePath;
        final String sha256;
        final long bytes;
        final String error;

        CopyOutcome(boolean copied, String status, String relativePath, String sha256,
                long bytes, String error) {
            this.copied = copied;
            this.status = status;
            this.relativePath = relativePath;
            this.sha256 = sha256;
            this.bytes = bytes;
            this.error = error;
        }
    }
}
