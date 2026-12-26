package dev.instrument.diagnostics;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.ComponentInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import android.content.pm.ProviderInfo;
import android.content.pm.ServiceInfo;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class VehicleInterfaceInventory {
    private static final int PACKAGE_LIMIT = 128;
    private static final int PACKAGE_BYTE_LIMIT = 1024 * 1024;
    private static final int COMPONENT_LIMIT = 64;
    private static final int PERMISSION_LIMIT = 96;
    private static final int MEMBER_LIMIT = 256;
    private static final String[] SIGNAL_FIELDS = {
        "SENSOR_TYPE_CAR_SPEED", "SENSOR_TYPE_CAR_SPEED_FROM_IPK", "SENSOR_TYPE_RPM",
        "SENSOR_TYPE_GEAR", "SENSOR_TYPE_IGNITION_STATE", "SENSOR_TYPE_HANDBRAKE_STATE"
    };
    private static final String[] FUEL_FIELDS = {
        "TYPE_INS_FUEL_CONSUMPTION", "TYPE_AVG_FUEL_CONSUMPTION",
        "TYPE_AVG_FUEL_CONSUMPTION_ONE_IGNITION", "TYPE_FUEL_PERCENTAGE"
    };
    private static final String[] PRIORITY_PACKAGES = {
        "com.xiaoba.launcher", "dev.instrument.embracestudy", "com.netease.cloudmusic.iot",
        "com.autonavi.amapauto", "com.autonavi.amapauto.ailabs", "com.geely.navigation", "com.geely.map",
        "com.geely.dimmenu", "com.geely.hud", "com.ecarx.car", "com.android.car", "cn.navitool",
        "com.geely.flymelink", "com.geely.carlink"
    };
    // Names are interoperability references only: no recovered implementation is executed.
    private static final String[][] REFERENCES = {
        {"com.ecarx.xui.adaptapi.car.Car", "DIM 静态 i4 / Car.create 路径"},
        {"com.ecarx.xui.adaptapi.car.ICar", "DIM 静态 jz0 / ICar 路径"},
        {"com.ecarx.xui.adaptapi.car.sensor.ISensor", "DIM 静态 a70 / 传感器字段路径"},
        {"com.ecarx.xui.adaptapi.car.sensor.ISensorEvent", "DIM 静态 a70 / 传感器事件路径"},
        {"com.ecarx.xui.adaptapi.car.sensor.ISensor$ISensorListener", "DIM 静态 nx3 / 车速转速监听路径"},
        {"ecarx.car.ECarXCar", "DIM 静态 nx3 / createCar 路径"},
        {"ecarx.car.IECarXCar", "DIM 静态 nx3 / ecarxcar_service 接口路径"},
        {"ecarx.car.hardware.signal.CarSignalManager$CarSignalEventCallback", "DIM 静态 nx3 / CarSignal 路径"},
        {"ecarx.car.hardware.signal.SignalFilter", "DIM 静态 nx3 / 信号过滤器路径"},
        {"ecarx.car.hardware.property.PropertyIdString", "DIM 静态 nx3 / 属性映射路径"},
        {"com.geely.os.car.GlyCar", "DIM 静态 HvacReflectionController / 吉利 API 路径"},
        {"com.ecarx.sdk.vehicle.VehicleAPI", "DIM 静态 u6lp / VehicleAPI 路径"},
        {"com.ecarx.sdk.openapi.ECarXApiClient$Callback", "DIM 静态 u6lp / 回调路径"},
        {"android.car.Car", "标准 Android Automotive 对照，不推定 OS N 支持"},
        {"android.car.hardware.property.CarPropertyManager", "标准 Android Automotive 属性对照"},
        {"android.car.hardware.CarSensorManager", "标准 Android Automotive 传感器对照"}
    };

    private VehicleInterfaceInventory() {}

    static JSONObject collect(Context context) throws JSONException {
        JSONObject result = new JSONObject()
                .put("collection_mode", "只读接口元信息；没有创建车辆对象或调用车控方法")
                .put("vehicle_connected", false)
                .put("live_signals_read", false)
                .put("integration_ready", false)
                .put("all_vehicle_interfaces_enumerated", false)
                .put("xiaoba_comparison", "只对照用户提供 APK 的静态引用，不等于该通道在本固件全部验证通过")
                .put("class_visibility_limit", "类不可见不代表车机没有此接口；可能需要厂商 SDK 库、权限或系统签名")
                .put("limits", new JSONObject().put("packages", PACKAGE_LIMIT)
                        .put("components_per_kind_per_package", COMPONENT_LIMIT)
                        .put("permissions_per_package", PERMISSION_LIMIT)
                        .put("public_members_per_class", MEMBER_LIMIT)
                        .put("package_metadata_bytes", PACKAGE_BYTE_LIMIT))
                .put("unavailable_collections", new JSONArray(Arrays.asList(
                        "Binder/VHAL 服务全表：普通 APK 无完整公开枚举接口，未使用隐藏 ServiceManager",
                        "实时车速/转速、挡位、停车状态：未订阅或调用车辆方法",
                        "系统签名专属权限、车辆警告共存、物理仪表输出：未验证",
                        "动态注册广播、运行时 Binder 协议、非公开 SDK 与所有接口完整性：普通 APK 无法保证枚举",
                        "Flyme Link 会话、手机互联状态、内容接口记录：未绑定、未读取；导出组件不等于可接管",
                        "原应用账号、激活、密钥、应用私有数据：不采集")))
                .put("signal_references", new JSONArray(Arrays.asList(SIGNAL_FIELDS)))
                .put("signal_references_are_observations", false)
                .put("fuel_references", new JSONArray(Arrays.asList(FUEL_FIELDS)))
                .put("binder_name_references_only", new JSONArray(Arrays.asList("ecarxcar_service")));
        PackageManager manager = context.getPackageManager();
        result.put("automotive_feature", manager.hasSystemFeature("android.hardware.type.automotive"));
        JSONArray libraries = new JSONArray();
        try {
            String[] names = manager.getSystemSharedLibraryNames();
            if (names != null) for (String name : names) {
                String lower = name.toLowerCase(Locale.ROOT);
                if (lower.contains("car") || lower.contains("geely") || lower.contains("automotive")
                        || lower.contains("flyme") || lower.contains("meizu") || lower.contains("linkunion"))
                    libraries.put(name);
            }
            result.put("vehicle_shared_libraries_status", "完成，仅保留车辆相关库名");
        } catch (RuntimeException failure) {
            result.put("vehicle_shared_libraries_status", failure.getClass().getSimpleName());
        }
        result.put("vehicle_shared_libraries", libraries);
        try {
            ActivityManager activityManager = context.getSystemService(ActivityManager.class);
            if (activityManager != null) {
                ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
                activityManager.getMemoryInfo(memory);
                result.put("total_memory_bytes", memory.totalMem);
            }
        } catch (RuntimeException failure) {
            result.put("memory_query_status", failure.getClass().getSimpleName());
        }
        JSONArray packages = new JSONArray();
        result.put("related_packages", packages);
        try {
            List<String> names = new ArrayList<>();
            java.util.Map<String, Integer> priorities = new java.util.HashMap<>();
            for (PackageInfo info : manager.getInstalledPackages(0)) {
                if (context.getPackageName().equals(info.packageName)) continue;
                boolean relevant = isRelevantPackage(info.packageName);
                if (!relevant && info.applicationInfo != null) {
                    // An unknown traffic-light helper may have no recognizable package prefix.
                    try {
                        relevant = isRelevantLabel(manager.getApplicationLabel(info.applicationInfo).toString());
                    } catch (RuntimeException unavailableLabel) {
                        // A package can disappear during collection; keep collecting other candidates.
                    }
                }
                if (relevant) {
                    names.add(info.packageName);
                    int priority = packagePriority(info.packageName);
                    if (info.applicationInfo != null) try {
                        String label = manager.getApplicationLabel(info.applicationInfo).toString();
                        if (label.contains("红绿灯") || label.contains("导航")
                                || isInterconnectionLabel(label))
                            priority = Math.min(priority, 1);
                    } catch (RuntimeException unavailableLabel) { /* Package metadata is optional. */ }
                    priorities.put(info.packageName, priority);
                }
            }
            names.sort(Comparator.comparingInt((String name) -> priorities.get(name)).thenComparing(name -> name));
            result.put("matched_package_count", names.size());
            result.put("matched_package_names", limited(names, 256));
            result.put("matched_package_names_truncated", names.size() > 256);
            int packageBytes = 0;
            for (String name : names.subList(0, Math.min(names.size(), PACKAGE_LIMIT))) {
                JSONObject entry;
                try {
                    entry = packageInfo(context, manager.getPackageInfo(name,
                            PackageManager.GET_SERVICES | PackageManager.GET_RECEIVERS
                                    | PackageManager.GET_PROVIDERS | PackageManager.GET_PERMISSIONS
                                    | PackageManager.GET_ACTIVITIES | PackageManager.GET_SHARED_LIBRARY_FILES));
                } catch (PackageManager.NameNotFoundException | RuntimeException failure) {
                    entry = new JSONObject().put("package", name)
                            .put("query_status", failure.getClass().getSimpleName());
                }
                int bytes = entry.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
                if (bytes > PACKAGE_BYTE_LIMIT - packageBytes) break;
                packages.put(entry);
                packageBytes += bytes;
            }
            result.put("retained_package_count", packages.length());
            result.put("package_list_truncated", packages.length() < names.size());
            result.put("package_query_status", "完成；只保留相关包，列表可能受系统可见性限制");
        } catch (RuntimeException failure) {
            result.put("package_query_status", failure.getClass().getSimpleName());
        }
        JSONArray priorityQueries = new JSONArray();
        for (String name : PRIORITY_PACKAGES) {
            JSONObject query = new JSONObject().put("package", name);
            try {
                PackageInfo info = manager.getPackageInfo(name, 0);
                query.put("status", "visible_metadata_only").put("version_name", info.versionName);
            } catch (PackageManager.NameNotFoundException failure) {
                query.put("status", "not_visible_or_not_installed");
            } catch (RuntimeException failure) {
                query.put("status", "metadata_unavailable").put("error_type", failure.getClass().getSimpleName());
            }
            priorityQueries.put(query);
        }
        result.put("priority_package_queries", priorityQueries);
        JSONArray interconnection = new JSONArray();
        for (int i = 0; i < packages.length(); i++) {
            JSONObject entry = packages.getJSONObject(i);
            String name = entry.getString("package");
            if (isInterconnectionPackage(name) || isInterconnectionLabel(entry.optString("label"))) {
                interconnection.put(new JSONObject().put("package", name).put("label", entry.opt("label"))
                        .put("metadata_in", "vehicle_interfaces.related_packages")
                        .put("services", entry.optInt("service_count"))
                        .put("receivers", entry.optInt("receiver_count"))
                        .put("providers", entry.optInt("provider_count"))
                        .put("activities", entry.optInt("activity_count"))
                        .put("details_truncated", entry.optBoolean("details_truncated")));
            }
        }
        result.put("phone_interconnection", new JSONObject()
                .put("collection_mode", "Flyme Link / Carlink 公开组件与权限元信息；没有接管互联")
                .put("connection_attempted", false).put("provider_records_read", false)
                .put("integration_ready", false).put("complete_inventory_verified", false)
                .put("packages", interconnection)
                .put("coverage_limit", "仅本应用可见且保留的包；具体服务协议、会话和非公开 SDK 未验证"));
        JSONArray probes = new JSONArray();
        for (String[] reference : REFERENCES) {
            probes.put(probe(reference[0], reference[1], context.getClassLoader()));
        }
        result.put("api_reference_probes", probes);
        result.put("connection_gap_inventory", ConnectionGapInventory.collect(context.getClassLoader()));
        result.put("targeted_api_probes", new JSONArray()
                .put(targetedProbe("com.ecarx.xui.adaptapi.car.sensor.ISensor", SIGNAL_FIELDS, context.getClassLoader()))
                .put(targetedProbe("com.ecarx.xui.adaptapi.car.sensor.IVirtualSensor", FUEL_FIELDS, context.getClassLoader()))
                .put(probe("com.ecarx.xui.adaptapi.car.base.ICarFunction",
                        "ICar.getICarFunction 返回类型，仅补采公开元信息", context.getClassLoader()))
                .put(probe("com.ecarx.xui.adaptapi.car.base.ICarInfo", "实车 ICar 公开返回类型", context.getClassLoader()))
                .put(probe("com.ecarx.xui.adaptapi.car.diagnostics.IDiagnostics", "实车 ICar 公开返回类型", context.getClassLoader()))
                .put(probe("com.ecarx.xui.adaptapi.car.hev.IHev", "实车 ICar 公开返回类型", context.getClassLoader()))
                .put(probe("com.ecarx.xui.adaptapi.car.roadpath.IRoadPath", "实车 ICar 公开返回类型", context.getClassLoader()))
                .put(probe("com.ecarx.xui.adaptapi.car.userprofile.ICarKey", "实车 ICar 公开返回类型", context.getClassLoader()))
                .put(probe("com.ecarx.xui.adaptapi.car.userprofile.IUserProfile", "实车 ICar 公开返回类型", context.getClassLoader())));
        return result;
    }

    static int packagePriority(String name) {
        if (Arrays.asList(PRIORITY_PACKAGES).contains(name)) return 0;
        if (isInterconnectionPackage(name)) return 0;
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.startsWith("com.autonavi.") || lower.contains("navigation")
                || lower.contains("traffic") || lower.contains("tbt")) return 1;
        return 2;
    }

    static JSONObject targetedProbe(String className, String[] targets, ClassLoader loader) throws JSONException {
        JSONObject result = new JSONObject().put("class", className).put("class_initialized", false)
                .put("methods_invoked", false).put("field_values_read", false).put("usable", JSONObject.NULL)
                .put("requested_fields_are_observations", false)
                .put("requested_field_names", new JSONArray(Arrays.asList(targets)));
        JSONArray fields = new JSONArray();
        result.put("target_fields", fields);
        try {
            Class<?> type = Class.forName(className, false, loader);
            result.put("status", "visible_metadata_only");
            for (String name : targets) {
                JSONObject field = new JSONObject().put("name", name).put("value_read", false);
                try {
                    Field member = type.getField(name);
                    field.put("status", "visible_metadata_only").put("type", member.getType().getName())
                            .put("static", Modifier.isStatic(member.getModifiers()));
                } catch (NoSuchFieldException missing) {
                    field.put("status", "not_found_in_visible_class");
                }
                fields.put(field);
            }
        } catch (ClassNotFoundException missing) {
            result.put("status", "not_visible_in_app_classloader");
        } catch (LinkageError | RuntimeException unavailable) {
            result.put("status", "metadata_unavailable").put("error_type", unavailable.getClass().getSimpleName());
        }
        return result;
    }

    static boolean isRelevantPackage(String name) {
        if (name == null) return false;
        if (isInterconnectionPackage(name)) return true;
        for (String prefix : new String[] {"com.ecarx.", "ecarx.", "com.geely.", "com.lynk.",
                "com.lynkco.", "com.flyme.auto.", "com.meizu.flymeauto.", "com.android.car."}) {
            if (name.startsWith(prefix)) return true;
        }
        if (name.startsWith("com.autonavi.")) return true;
        return Arrays.asList("com.android.car", "com.xiaoba.launcher", "com.baidu.BaiduMap",
                "com.netease.cloudmusic.iot", "dev.instrument.embracestudy").contains(name);
    }

    static boolean isRelevantLabel(String label) {
        return label != null && (label.contains("红绿灯") || label.contains("导航")
                || label.contains("车机") || label.contains("仪表")
                || isInterconnectionLabel(label));
    }

    static boolean isInterconnectionPackage(String name) {
        if (name == null) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.equals("com.geely.flymelink") || lower.equals("com.geely.carlink")
                || lower.startsWith("com.flyme.linkunion.") || lower.equals("com.flyme.linkunion")
                || lower.startsWith("com.flymelink.") || lower.equals("com.flymelink")
                || lower.startsWith("com.meizu.flymelink.") || lower.equals("com.meizu.flymelink")
                || lower.startsWith("com.flyme.auto.virtualdevice.") || lower.equals("com.flyme.auto.virtualdevice");
    }

    private static boolean isInterconnectionLabel(String label) {
        if (label == null) return false;
        String lower = label.toLowerCase(Locale.ROOT).replace(" ", "");
        return label.contains("无界互联") || label.contains("手机互联") || label.contains("车联")
                || lower.contains("flymelink") || lower.contains("carlink");
    }

    static JSONObject probe(String className, String reference, ClassLoader loader) throws JSONException {
        JSONObject probe = new JSONObject().put("class", className).put("reference", reference)
                .put("usable", JSONObject.NULL).put("methods_invoked", false)
                .put("class_initialized", false);
        try {
            Class<?> type = Class.forName(className, false, loader);
            probe.put("status", "visible_metadata_only");
            List<String> methods = new ArrayList<>();
            for (Method method : type.getMethods()) {
                if (method.getDeclaringClass() == Object.class) continue;
                methods.add(method.toGenericString());
            }
            methods.sort(String::compareTo);
            List<String> fields = new ArrayList<>();
            for (Field field : type.getFields()) {
                fields.add(field.getType().getName() + " " + field.getName());
            }
            fields.sort(String::compareTo);
            probe.put("public_methods", limited(methods, MEMBER_LIMIT))
                    .put("public_method_count", methods.size())
                    .put("public_field_names", limited(fields, MEMBER_LIMIT))
                    .put("public_field_count", fields.size())
                    .put("members_truncated", methods.size() > MEMBER_LIMIT || fields.size() > MEMBER_LIMIT);
        } catch (ClassNotFoundException failure) {
            probe.put("status", "not_visible_in_app_classloader");
        } catch (LinkageError | RuntimeException failure) {
            probe.put("status", "metadata_unavailable").put("error_type", failure.getClass().getSimpleName());
        }
        return probe;
    }

    @SuppressWarnings("deprecation")
    private static JSONObject packageInfo(Context context, PackageInfo info) throws JSONException {
        JSONObject result = new JSONObject().put("package", info.packageName)
                .put("version_name", info.versionName).put("version_code", info.getLongVersionCode())
                .put("label", info.applicationInfo == null ? JSONObject.NULL
                        : context.getPackageManager().getApplicationLabel(info.applicationInfo).toString())
                .put("system_app", info.applicationInfo != null
                        && (info.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0)
                .put("target_sdk", info.applicationInfo == null ? JSONObject.NULL : info.applicationInfo.targetSdkVersion)
                .put("services", components(context, info.services))
                .put("service_count", info.services == null ? 0 : info.services.length)
                .put("receivers", components(context, info.receivers))
                .put("receiver_count", info.receivers == null ? 0 : info.receivers.length)
                .put("providers", components(context, info.providers))
                .put("provider_count", info.providers == null ? 0 : info.providers.length)
                .put("activities", components(context, info.activities))
                .put("activity_count", info.activities == null ? 0 : info.activities.length)
                .put("shared_library_files", limited(info.applicationInfo == null
                        || info.applicationInfo.sharedLibraryFiles == null ? new ArrayList<>()
                        : Arrays.asList(info.applicationInfo.sharedLibraryFiles), 32))
                .put("requested_permissions", limited(info.requestedPermissions == null
                        ? new ArrayList<>() : Arrays.asList(info.requestedPermissions), PERMISSION_LIMIT));
        JSONArray permissionStates = new JSONArray();
        if (info.requestedPermissions != null) {
            for (String name : Arrays.asList(info.requestedPermissions).subList(0,
                    Math.min(info.requestedPermissions.length, PERMISSION_LIMIT))) {
                JSONObject state = new JSONObject().put("name", name).put("scope_package", info.packageName);
                try {
                    state.put("granted", context.getPackageManager().checkPermission(name, info.packageName)
                            == PackageManager.PERMISSION_GRANTED);
                    state.put("protection_level", context.getPackageManager().getPermissionInfo(name, 0).protectionLevel);
                } catch (PackageManager.NameNotFoundException | RuntimeException unavailable) {
                    state.put("query_status", "metadata_unavailable");
                }
                permissionStates.put(state);
            }
        }
        result.put("requested_permission_states", permissionStates);
        JSONArray declared = new JSONArray();
        if (info.permissions != null) {
            for (int i = 0; i < Math.min(info.permissions.length, PERMISSION_LIMIT); i++) {
                PermissionInfo permission = info.permissions[i];
                declared.put(new JSONObject().put("name", permission.name)
                        .put("protection_level", permission.protectionLevel));
            }
        }
        result.put("declared_permissions", declared);
        result.put("details_truncated", count(info.services) > COMPONENT_LIMIT
                || count(info.receivers) > COMPONENT_LIMIT || count(info.providers) > COMPONENT_LIMIT
                || count(info.activities) > COMPONENT_LIMIT
                || count(info.permissions) > PERMISSION_LIMIT || count(info.requestedPermissions) > PERMISSION_LIMIT);
        result.put("library_list_truncated", info.applicationInfo != null
                && count(info.applicationInfo.sharedLibraryFiles) > 32);
        return result;
    }

    private static JSONArray components(Context context, ComponentInfo[] components) throws JSONException {
        JSONArray result = new JSONArray();
        if (components == null) return result;
        ComponentInfo[] ordered = components.clone();
        Arrays.sort(ordered, Comparator.comparing(component -> component.name));
        for (int i = 0; i < Math.min(ordered.length, COMPONENT_LIMIT); i++) {
            ComponentInfo component = ordered[i];
            JSONObject entry = new JSONObject().put("name", component.name)
                    .put("exported", component.exported).put("enabled", component.enabled)
                    .put("process_name", component.processName)
                    .put("application_enabled", component.applicationInfo == null
                            ? JSONObject.NULL : component.applicationInfo.enabled)
                    .put("connection_attempted", false);
            String permission = null;
            if (component instanceof ServiceInfo) permission = ((ServiceInfo) component).permission;
            if (component instanceof android.content.pm.ActivityInfo) {
                permission = ((android.content.pm.ActivityInfo) component).permission;
            }
            if (component instanceof ProviderInfo) {
                ProviderInfo provider = (ProviderInfo) component;
                entry.put("authority", provider.authority)
                        .put("read_permission", provider.readPermission)
                        .put("write_permission", provider.writePermission)
                        .put("read_permission_metadata", permissionMetadata(context, provider.readPermission))
                        .put("write_permission_metadata", permissionMetadata(context, provider.writePermission))
                        .put("records_read", false);
            } else {
                entry.put("required_permission", permission == null ? JSONObject.NULL : permission);
                entry.put("required_permission_metadata", permissionMetadata(context, permission));
                entry.put("permission_granted_to_diagnostic", permission == null ? JSONObject.NULL
                        : context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED);
            }
            result.put(entry);
        }
        return result;
    }

    private static Object permissionMetadata(Context context, String name) throws JSONException {
        if (name == null) return JSONObject.NULL;
        JSONObject metadata = new JSONObject().put("name", name).put("scope_package", context.getPackageName());
        JSONObject assistant = new JSONObject().put("scope_package", "dev.instrument.embracestudy")
                .put("app_op_checked", false).put("component_access_verified", false);
        metadata.put("assistant_permission_state", assistant);
        try {
            context.getPackageManager().getPackageInfo("dev.instrument.embracestudy", 0);
            assistant.put("status", "visible_permission_metadata")
                    .put("granted", context.getPackageManager().checkPermission(name,
                            "dev.instrument.embracestudy") == PackageManager.PERMISSION_GRANTED);
        } catch (PackageManager.NameNotFoundException missing) {
            assistant.put("status", "not_visible_or_not_installed").put("granted", JSONObject.NULL);
        } catch (RuntimeException unavailable) {
            assistant.put("status", "query_failed").put("granted", JSONObject.NULL);
        }
        try {
            metadata.put("granted_to_diagnostic", context.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED);
            PermissionInfo info = context.getPackageManager().getPermissionInfo(name, 0);
            metadata.put("declared_by_package", info.packageName).put("protection_level", info.protectionLevel);
        } catch (PackageManager.NameNotFoundException | RuntimeException unavailable) {
            metadata.put("query_status", "metadata_unavailable");
        }
        return metadata;
    }

    private static int count(Object[] values) { return values == null ? 0 : values.length; }
    private static JSONArray limited(List<String> values, int limit) {
        return new JSONArray(values.subList(0, Math.min(values.size(), limit)));
    }
}
