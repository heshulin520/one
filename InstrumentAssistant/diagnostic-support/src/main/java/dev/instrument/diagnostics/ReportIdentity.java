package dev.instrument.diagnostics;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.SystemClock;
import org.json.JSONException;
import org.json.JSONObject;

/** Report identifiers are random file identities, never persistent vehicle identifiers. */
public final class ReportIdentity {
    private ReportIdentity() {}

    public static JSONObject create(Context context) throws JSONException {
        JSONObject apps = new JSONObject();
        for (String name : new String[] {"dev.instrument.embracestudy", "dev.instrument.diagnostics"}) {
            JSONObject app = new JSONObject();
            try {
                PackageInfo info = context.getPackageManager().getPackageInfo(name, 0);
                app.put("status", "visible").put("version_name", info.versionName)
                        .put("version_code", info.getLongVersionCode());
            } catch (PackageManager.NameNotFoundException missing) {
                app.put("status", "not_visible_or_not_installed");
            } catch (RuntimeException unavailable) {
                app.put("status", "query_failed");
            }
            apps.put(name, app);
        }
        return new JSONObject().put("report_id", java.util.UUID.randomUUID().toString())
                .put("captured_wall_ms", System.currentTimeMillis())
                .put("captured_elapsed_ms", SystemClock.elapsedRealtime())
                .put("scope_package", context.getPackageName())
                .put("device_family", new JSONObject().put("manufacturer", Build.MANUFACTURER)
                        .put("model", Build.MODEL).put("android_api", Build.VERSION.SDK_INT)
                        .put("build_display", Build.DISPLAY).put("build_id", Build.ID)
                        .put("build_incremental", Build.VERSION.INCREMENTAL))
                .put("installed_test_apps", apps)
                .put("pairing_limit", "Compare app versions, device family and capture times; not a unique vehicle identity")
                .put("automatic_upload_enabled", false);
    }
}
