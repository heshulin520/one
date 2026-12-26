package dev.instrument.diagnostics;

import android.content.Context;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Public service resolution only. Does not start navigation or transact with a Binder. */
public final class NavigationServiceInventory {
    public static final String ACTION = "com.autonavi.amapauto.aidl.json_protocol_service";

    private NavigationServiceInventory() {}

    public static JSONObject collect(Context context) throws JSONException {
        JSONObject result = new JSONObject().put("action", ACTION)
                .put("scope_package", context.getPackageName()).put("binding_attempted", false)
                .put("live_navigation_connected", false).put("coverage_complete", false);
        JSONArray services = new JSONArray();
        result.put("services", services);
        PackageManager pm = context.getPackageManager();
        JSONObject explicit = new JSONObject().put("package", "com.geely.map")
                .put("component", "com.autonavi.amapauto.protocol.service.JsonProtocolService")
                .put("binding_attempted", false);
        result.put("explicit_osn_service", explicit);
        try {
            ServiceInfo info = pm.getServiceInfo(new ComponentName("com.geely.map",
                    "com.autonavi.amapauto.protocol.service.JsonProtocolService"), 0);
            explicit.put("status", "visible_metadata_only").put("exported", info.exported)
                    .put("enabled", info.enabled)
                    .put("application_enabled", info.applicationInfo != null && info.applicationInfo.enabled)
                    .put("required_permission", info.permission == null ? JSONObject.NULL : info.permission)
                    .put("permission_granted_to_scope", info.permission == null ? JSONObject.NULL
                            : context.checkSelfPermission(info.permission) == PackageManager.PERMISSION_GRANTED);
        } catch (PackageManager.NameNotFoundException missing) {
            explicit.put("status", "not_visible_or_not_installed");
        } catch (RuntimeException unavailable) {
            explicit.put("status", "query_failed");
        }
        try {
            List<ResolveInfo> matches = pm.queryIntentServices(new Intent(ACTION), 0);
            for (ResolveInfo match : matches) {
                if (services.length() >= 32) { result.put("truncated", true); break; }
                ServiceInfo info = match.serviceInfo;
                if (info == null) continue;
                JSONObject service = new JSONObject().put("package", info.packageName)
                        .put("component", info.name).put("exported", info.exported)
                        .put("enabled", info.enabled).put("application_enabled",
                                info.applicationInfo != null && info.applicationInfo.enabled)
                        .put("required_permission", info.permission == null ? JSONObject.NULL : info.permission)
                        .put("permission_granted_to_scope", info.permission == null ? JSONObject.NULL
                                : context.checkSelfPermission(info.permission) == PackageManager.PERMISSION_GRANTED);
                try {
                    PackageInfo pkg = pm.getPackageInfo(info.packageName, 0);
                    service.put("version_name", pkg.versionName).put("version_code", pkg.getLongVersionCode());
                } catch (PackageManager.NameNotFoundException | RuntimeException missing) {
                    service.put("version_status", "metadata_unavailable");
                }
                services.put(service);
            }
            result.put("status", services.length() == 0
                    ? "not_resolved_not_proof_of_absence" : "resolved_metadata_only");
        } catch (RuntimeException unavailable) { result.put("status", "query_failed"); }
        return result;
    }
}
