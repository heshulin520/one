package dev.instrument.embracestudy;

import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Display;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class CarCompatibility {
    private static final String[] PERMISSIONS = {
        "android.permission.SYSTEM_ALERT_WINDOW", "android.permission.INTERNAL_SYSTEM_WINDOW",
        "android.permission.CAPTURE_VIDEO_OUTPUT", "android.car.permission.CAR_SPEED",
        "android.car.permission.CAR_ENERGY", "android.car.permission.CAR_ENGINE_DETAILED",
        "android.car.permission.CAR_DISPLAY_IN_CLUSTER"
    };
    private static final String[] APIS = {
        "com.ecarx.xui.adaptapi.car.Car", "com.ecarx.xui.adaptapi.car.ICar",
        "com.ecarx.xui.adaptapi.car.sensor.ISensor",
        "com.ecarx.xui.adaptapi.car.sensor.IVirtualSensor", "ecarx.car.ECarXCar",
        "android.car.Car"
    };

    private CarCompatibility() {}

    @SuppressWarnings("deprecation")
    static JSONObject collect(Context context) throws JSONException {
        JSONObject report = new JSONObject().put("scope_package", context.getPackageName())
                .put("android_release", Build.VERSION.RELEASE).put("android_api", Build.VERSION.SDK_INT)
                .put("manufacturer", Build.MANUFACTURER).put("model", Build.MODEL)
                .put("vehicle_methods_invoked", false).put("physical_output_attempted", false)
                .put("display_roles_verified", false).put("live_vehicle_data_connected", false);
        try {
            report.put("overlay_allowed", Settings.canDrawOverlays(context));
        } catch (RuntimeException unavailable) {
            report.put("overlay_allowed", JSONObject.NULL);
        }
        JSONArray displays = new JSONArray();
        report.put("displays", displays);
        try {
            DisplayManager manager = context.getSystemService(DisplayManager.class);
            Display[] visible = manager == null ? new Display[0] : manager.getDisplays();
            for (int i = 0; i < Math.min(visible.length, 32); i++) {
                Display display = visible[i];
                DisplayMetrics metrics = new DisplayMetrics();
                display.getRealMetrics(metrics);
                displays.put(new JSONObject().put("id", display.getDisplayId())
                        .put("width", metrics.widthPixels).put("height", metrics.heightPixels)
                        .put("density_dpi", metrics.densityDpi).put("refresh_hz", display.getRefreshRate())
                        .put("flags", display.getFlags())
                        .put("presentation", (display.getFlags() & Display.FLAG_PRESENTATION) != 0)
                        .put("physical_role", "unknown"));
            }
            report.put("displays_complete", manager != null && visible.length <= 32);
        } catch (RuntimeException unavailable) {
            report.put("displays_complete", false);
        }
        JSONArray permissions = new JSONArray();
        for (String name : PERMISSIONS) {
            permissions.put(new JSONObject().put("name", name)
                    .put("scope_package", context.getPackageName())
                    .put("state", permissionState(context, name)));
        }
        report.put("permissions", permissions);
        report.put("connection_gap_inventory",
                dev.instrument.diagnostics.ConnectionGapInventory.collect(context.getClassLoader()));
        JSONArray apis = new JSONArray();
        for (String name : APIS)
            apis.put(new JSONObject().put("class", name).put("status", classStatus(name, context.getClassLoader())));
        return report.put("apis", apis);
    }

    static String permissionState(Context context, String name) {
        try {
            return context.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED ? "granted" : "denied";
        } catch (RuntimeException unavailable) {
            return "unavailable";
        }
    }

    static String classStatus(String name, ClassLoader loader) {
        try {
            Class.forName(name, false, loader);
            return "visible_metadata_only";
        } catch (ClassNotFoundException missing) {
            return "not_visible_in_app_classloader";
        } catch (LinkageError | RuntimeException unavailable) {
            return "metadata_unavailable";
        }
    }

    static String format(Context context, JSONObject report) throws JSONException {
        StringBuilder text = new StringBuilder(context.getString(R.string.car_info_device,
                report.getString("android_release"), report.getInt("android_api"),
                report.getString("manufacturer"), report.getString("model"), report.getString("scope_package")));
        text.append("\n\n").append(context.getString(R.string.car_info_displays));
        JSONArray displays = report.getJSONArray("displays");
        for (int i = 0; i < displays.length(); i++) {
            JSONObject display = displays.getJSONObject(i);
            text.append("\n").append(context.getString(R.string.car_info_display, display.getInt("id"),
                    display.getInt("width"), display.getInt("height"), display.getInt("density_dpi"),
                    display.getDouble("refresh_hz"), context.getString(display.getBoolean("presentation")
                            ? R.string.car_info_yes : R.string.car_info_no), display.getInt("flags")));
        }
        if (!report.optBoolean("displays_complete") || displays.length() == 0)
            text.append("\n").append(context.getString(R.string.car_info_unavailable));
        text.append("\n\n").append(context.getString(R.string.car_info_permissions));
        text.append("\n").append(context.getString(R.string.car_info_overlay,
                report.isNull("overlay_allowed") ? context.getString(R.string.car_info_unavailable)
                        : context.getString(report.getBoolean("overlay_allowed")
                                ? R.string.car_info_yes : R.string.car_info_no)));
        JSONArray permissions = report.getJSONArray("permissions");
        for (int i = 0; i < permissions.length(); i++) {
            JSONObject permission = permissions.getJSONObject(i);
            int label = "granted".equals(permission.getString("state")) ? R.string.car_info_granted
                    : "denied".equals(permission.getString("state")) ? R.string.car_info_denied
                    : R.string.car_info_unavailable;
            text.append("\n").append(permission.getString("name")).append("：").append(context.getString(label));
        }
        text.append("\n\n").append(context.getString(R.string.car_info_apis));
        JSONArray apis = report.getJSONArray("apis");
        for (int i = 0; i < apis.length(); i++) {
            JSONObject api = apis.getJSONObject(i);
            int label = "visible_metadata_only".equals(api.getString("status")) ? R.string.car_info_visible
                    : "not_visible_in_app_classloader".equals(api.getString("status")) ? R.string.car_info_invisible
                    : R.string.car_info_unavailable;
            text.append("\n").append(api.getString("class")).append("：").append(context.getString(label));
        }
        return text.append("\n\n").append(context.getString(R.string.car_info_limit))
                .append("\n\n").append(context.getString(R.string.car_info_reference)).toString();
    }
}
