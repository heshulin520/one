package dev.instrument.diagnostics;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Display;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class DiagnosticReport {
    private DiagnosticReport() {}

    static String collect(Context context) {
        try {
            JSONObject report = new JSONObject();
            SimpleDateFormat clock = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT);
            clock.setTimeZone(TimeZone.getTimeZone("UTC"));
            report.put("schema_version", 2);
            report.put("report_identity", ReportIdentity.create(context));
            report.put("collection_evidence_version", 2);
            report.put("captured_at_utc", clock.format(new Date()));
            report.put("说明", context.getString(R.string.report_intro));
            report.put("display_limit", "仅列出系统对本应用可见的屏幕；角色未知，不证明仪表输出可用。");
            report.put("physical_output_attempted", false);
            report.put("adb_status", "未知：未探测网络或修改 ADB 设置");
            report.put("system", new JSONObject()
                    .put("manufacturer", Build.MANUFACTURER)
                    .put("model", Build.MODEL)
                    .put("product", Build.PRODUCT)
                    .put("hardware", Build.HARDWARE)
                    .put("android_release", Build.VERSION.RELEASE)
                    .put("sdk_int", Build.VERSION.SDK_INT)
                    .put("security_patch", Build.VERSION.SECURITY_PATCH)
                    .put("supported_abis", new JSONArray(Build.SUPPORTED_ABIS)));
            report.put("own_application", application(context));
            report.put("own_permissions", permissions(context));
            report.put("vehicle_interfaces", VehicleInterfaceInventory.collect(context));
            report.put("navigation_service_resolution", NavigationServiceInventory.collect(context));
            JSONArray visible = new JSONArray();
            report.put("visible_displays", visible);
            DisplayManager manager = context.getSystemService(DisplayManager.class);
            try {
                if (manager == null) {
                    report.put("display_query_status", "服务不可用");
                } else {
                    Set<Integer> presentations = new HashSet<>();
                    for (Display display : manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)) {
                        presentations.add(display.getDisplayId());
                    }
                    for (Display display : manager.getDisplays()) {
                        visible.put(display(display, presentations.contains(display.getDisplayId())));
                    }
                    report.put("display_query_status", "完成：可见列表可能不完整");
                }
            } catch (RuntimeException failure) {
                report.put("display_query_status", "读取失败：" + failure.getClass().getSimpleName());
            }
            JSONObject inventory = report.getJSONObject("vehicle_interfaces");
            JSONArray gaps = new JSONArray();
            if (visible.length() == 0) gaps.put("visible_displays_missing");
            if (inventory.optBoolean("package_list_truncated")) gaps.put("package_metadata_truncated");
            if (!inventory.has("matched_package_count")) gaps.put("package_query_failed");
            gaps.put("live_signals_require_assistant_session");
            gaps.put("physical_position_requires_photo_and_assistant_projection_record");
            gaps.put("hidden_interfaces_not_fully_enumerated");
            report.put("collection_checklist", new JSONObject()
                    .put("read_only_metadata_collected", true).put("missing_or_limited", gaps)
                    .put("vehicle_integration_verified", false).put("upload_required", "vehicle-diagnostic.json + assistant-session.json + instrument photo"));
            // 三态环境自检：只读取上面已采集的事实，不新增任何探测或副作用。
            // 静态全满足也不宣称可用；实时项恒为待验证。
            report.put("environment_self_check", EnvironmentSelfCheck.evaluate(report));
            return report.toString(2);
        } catch (JSONException failure) {
            throw new IllegalStateException("Could not format the fixed diagnostic schema", failure);
        }
    }

    @SuppressWarnings("deprecation")
    private static JSONObject application(Context context) throws JSONException {
        JSONObject app = new JSONObject().put("package", context.getPackageName());
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            app.put("version_name", info.versionName);
            app.put("version_code", info.getLongVersionCode());
            app.put("target_sdk", context.getApplicationInfo().targetSdkVersion);
            // This section is scoped to our application; the vehicle inventory is separate.
            PackageInfo requested = context.getPackageManager().getPackageInfo(
                    context.getPackageName(), PackageManager.GET_PERMISSIONS);
            app.put("requested_permissions", requested.requestedPermissions == null
                    ? new JSONArray() : new JSONArray(requested.requestedPermissions));
        } catch (PackageManager.NameNotFoundException failure) {
            app.put("query_status", "本应用信息不可用");
        }
        return app;
    }

    private static JSONObject permissions(Context context) throws JSONException {
        JSONObject permissions = new JSONObject();
        permissions.put("scope", "仅本诊断应用；不代表助手或系统应用权限");
        for (String name : new String[] {
                "android.permission.SYSTEM_ALERT_WINDOW",
                "android.permission.INTERNAL_SYSTEM_WINDOW",
                "android.permission.ADD_TRUSTED_DISPLAY",
                "android.permission.CAPTURE_VIDEO_OUTPUT" }) {
            permissions.put(name, context.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED);
        }
        try {
            permissions.put("can_draw_overlays", Settings.canDrawOverlays(context));
        } catch (RuntimeException failure) {
            permissions.put("can_draw_overlays", JSONObject.NULL);
        }
        return permissions;
    }

    @SuppressWarnings("deprecation")
    private static JSONObject display(Display display, boolean presentation) throws JSONException {
        JSONObject result = new JSONObject()
                .put("display_id", display.getDisplayId())
                .put("role", "未知，不推定为仪表")
                .put("valid", display.isValid())
                .put("presentation_candidate", presentation);
        try {
            DisplayMetrics metrics = new DisplayMetrics();
            display.getRealMetrics(metrics);
            Display.Mode mode = display.getMode();
            result.put("width_px", metrics.widthPixels)
                    .put("height_px", metrics.heightPixels)
                    .put("density_dpi", metrics.densityDpi)
                    .put("mode_width_px", mode.getPhysicalWidth())
                    .put("mode_height_px", mode.getPhysicalHeight())
                    .put("refresh_hz", (double) mode.getRefreshRate())
                    .put("rotation", display.getRotation())
                    .put("state", display.getState())
                    .put("flags", display.getFlags());
        } catch (RuntimeException failure) {
            result.put("query_status", "读取失败：" + failure.getClass().getSimpleName());
        }
        return result;
    }

    static void write(OutputStream output, String snapshot) throws IOException {
        if (output == null) throw new IOException("No writable output");
        output.write(snapshot.getBytes(StandardCharsets.UTF_8));
        output.flush();
    }
}
