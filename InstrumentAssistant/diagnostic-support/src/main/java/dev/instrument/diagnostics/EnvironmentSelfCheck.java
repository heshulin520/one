package dev.instrument.diagnostics;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Read-only, three-state environment self-check derived from facts already present in a
 * diagnostic report. This class never collects new facts, never transacts with a Binder,
 * never opens a network/USB/VPN path and never starts a service.
 *
 * <p>Design rule learned from the LYNK OS N CarPlay adapter: a purely static check that is
 * fully "met" must NOT be presented as "usable". Live signals, physical output and warning
 * coexistence always stay at "待验证" until a real parked-session observation exists.
 */
public final class EnvironmentSelfCheck {
    // Machine codes are stable; labels are the Chinese tri-state shown in reports.
    public static final String MET = "已满足";
    public static final String ACTION = "需处理";
    public static final String VERIFY = "待验证";

    private EnvironmentSelfCheck() {}

    /**
     * @param report a diagnostic report with the standard schema-2 keys; missing keys are
     *               treated as "未取得" (unverified), never guessed as pass.
     */
    public static JSONObject evaluate(JSONObject report) throws JSONException {
        JSONObject source = report == null ? new JSONObject() : report;
        JSONArray groups = new JSONArray();
        groups.put(group("应用与环境", appGroup(source)));
        groups.put(group("车辆接口", vehicleGroup(source)));
        groups.put(group("导航与显示", navDisplayGroup(source)));

        int action = 0, verify = 0, met = 0;
        for (int g = 0; g < groups.length(); g++) {
            JSONArray items = groups.getJSONObject(g).getJSONArray("items");
            String worst = MET;
            for (int i = 0; i < items.length(); i++) {
                String state = items.getJSONObject(i).getString("state");
                if (ACTION.equals(state)) action++;
                else if (VERIFY.equals(state)) verify++;
                else met++;
                if (rank(state) > rank(worst)) worst = state;
            }
            groups.getJSONObject(g).put("state", worst);
        }
        return new JSONObject()
                .put("scope", "仅静态可读事实；不发起连接、不绑定服务、不写车辆、不申请权限")
                .put("static_only", true)
                .put("groups", groups)
                .put("summary", new JSONObject()
                        .put("已满足", met).put("需处理", action).put("待验证", verify)
                        .put("group_priority", "需处理 > 待验证 > 已满足"))
                .put("all_met_is_not_usable", true)
                .put("conclusion", "静态全满足也不代表物理仪表、真实车辆数据或原车警告共存可用；"
                        + "实时项必须停车会话实车验收")
                .put("read_only", true)
                .put("side_effects", "none");
    }

    private static JSONArray appGroup(JSONObject source) throws JSONException {
        JSONArray items = new JSONArray();
        JSONObject system = source.optJSONObject("system");
        int sdk = system == null ? -1 : system.optInt("sdk_int", -1);
        String maker = system == null ? "" : system.optString("manufacturer", "");
        String model = system == null ? "" : system.optString("model", "");
        if (system == null) {
            items.put(item("osn_platform", "OS N 2.0 平台环境",
                    VERIFY, "未取得系统事实，不能推断平台"));
        } else if (sdk == 28 && "QUALCOMM".equalsIgnoreCase(maker) && "CS11".equalsIgnoreCase(model)) {
            items.put(item("osn_platform", "OS N 2.0 平台环境", MET,
                    "API 28 / QUALCOMM / CS11 与本工程实测目标一致"));
        } else {
            items.put(item("osn_platform", "OS N 2.0 平台环境", ACTION,
                    "sdk=" + sdk + " / " + maker + " / " + model + " 与实测目标不符，需在目标车机运行"));
        }

        JSONArray abis = system == null ? null : system.optJSONArray("supported_abis");
        boolean arm64 = false;
        if (abis != null) for (int i = 0; i < abis.length(); i++)
            if ("arm64-v8a".equals(abis.optString(i))) arm64 = true;
        items.put(item("abi_arm64", "ABI arm64-v8a", arm64 ? MET : VERIFY,
                arm64 ? "声明支持 arm64-v8a" : "未声明 arm64-v8a，原生库兼容性待验证"));

        JSONObject permissions = source.optJSONObject("own_permissions");
        if (permissions == null) {
            items.put(item("overlay_permission", "悬浮窗/显示权限", VERIFY, "未取得权限事实"));
        } else {
            Object overlay = permissions.opt("can_draw_overlays");
            boolean granted = Boolean.TRUE.equals(overlay);
            items.put(item("overlay_permission", "悬浮窗/显示权限", granted ? MET : ACTION,
                    granted ? "可绘制悬浮窗（仍需 P 挡前台投放才生效）"
                            : "SYSTEM_ALERT_WINDOW 未授予或未取得；需人工确认，静态不猜 pass"));
        }

        //覆盖升级签名只能由 apksigner 对安装包核验，静态报告不得宣称。
        items.put(item("upgrade_signature", "覆盖升级签名", VERIFY,
                "静态报告无法核验证书指纹；交付时另用 apksigner 核验 83847ff9…cbd8375"));
        return items;
    }

    private static JSONArray vehicleGroup(JSONObject source) throws JSONException {
        JSONArray items = new JSONArray();
        JSONObject inventory = source.optJSONObject("vehicle_interfaces");
        if (inventory == null) {
            items.put(item("ecarx_class", "ECARX 公开类可见性", VERIFY, "未取得接口事实"));
            items.put(item("car_signal_entry", "CarSignal 公开入口", VERIFY, "未取得接口事实"));
        } else {
            boolean truncated = inventory.optBoolean("package_list_truncated", false);
            boolean queried = inventory.has("matched_package_count");
            String classState = queried ? MET : (truncated ? ACTION : VERIFY);
            items.put(item("ecarx_class", "ECARX 公开类可见性", classState,
                    queried ? "公开接口元信息可读（接口可见 ≠ 调用返回 ≠ 显示正确）"
                            : "包元数据受限或查询失败；类不可见不代表车机没有该接口"));
            items.put(item("car_signal_entry", "CarSignal 公开入口", VERIFY,
                    "公开 createCar 路径仅元信息；实际订阅与时效待停车会话验证"));
        }
        items.put(item("live_vehicle_signal", "实时车速/转速/挡位", VERIFY,
                "需要 P 挡停车会话的真实回调；静态元数据不证明单位或来源"));
        return items;
    }

    private static JSONArray navDisplayGroup(JSONObject source) throws JSONException {
        JSONArray items = new JSONArray();
        JSONArray displays = source.optJSONArray("visible_displays");
        boolean display2 = false;
        if (displays != null) for (int i = 0; i < displays.length(); i++) {
            JSONObject d = displays.optJSONObject(i);
            if (d != null && d.optInt("display_id", -1) == 2) display2 = true;
        }
        if (displays == null) {
            items.put(item("display2", "Display 2 固定目标", VERIFY, "未取得显示列表"));
        } else if (display2) {
            items.put(item("display2", "Display 2 固定目标", MET,
                    "Display 2 可见；仍不据此推定角色，不自动降级到其他屏"));
        } else {
            items.put(item("display2", "Display 2 固定目标", ACTION,
                    "可见列表无 Display 2；应明确报错，不降级到 Display 1/3"));
        }

        JSONObject nav = source.optJSONObject("navigation_service_resolution");
        if (nav == null) {
            items.put(item("nav_service", "导航 JSON 服务元信息", VERIFY, "未取得服务事实"));
        } else {
            JSONObject explicit = nav.optJSONObject("explicit_osn_service");
            String status = explicit == null ? "" : explicit.optString("status", "");
            Object perm = explicit == null ? null : explicit.opt("permission_granted_to_scope");
            boolean denied = explicit != null && Boolean.FALSE.equals(perm);
            String state = denied ? ACTION : ("visible_metadata_only".equals(status) ? MET : VERIFY);
            items.put(item("nav_service", "导航 JSON 服务元信息", state,
                    denied ? "服务所需权限未授予本应用；需人工确认"
                            : "元信息可见/未取得；被动订阅，不绑定、不启动导航"));
        }
        items.put(item("live_nav_data", "实时红绿灯/转向/路况", VERIFY,
                "来源与时效必须实车验收；禁止本地倒数或虚拟读秒"));
        return items;
    }

    private static JSONObject group(String name, JSONArray items) throws JSONException {
        return new JSONObject().put("group", name).put("items", items);
    }

    private static JSONObject item(String id, String label, String state, String detail)
            throws JSONException {
        return new JSONObject().put("id", id).put("label", label)
                .put("state", state).put("detail", detail)
                .put("live_evidence_required", VERIFY.equals(state));
    }

    private static int rank(String state) {
        if (ACTION.equals(state)) return 3;
        if (VERIFY.equals(state)) return 2;
        return 1;
    }
}
