"""Extract bounded interface metadata. Never load or execute APK/vehicle code."""

import argparse
import csv
import hashlib
import importlib.util
import json
import re
import shutil
import zipfile
from pathlib import Path


spec = importlib.util.spec_from_file_location("audit", Path(__file__).with_name("audit-xiaoba.py"))
audit = importlib.util.module_from_spec(spec)
spec.loader.exec_module(audit)
SENSOR = "com.ecarx.xui.adaptapi.car.sensor."
RESOLVERS = {"IOoO": SENSOR + "ISensor", "lOol": SENSOR + "IVirtualSensor",
             "llIO": SENSOR + "ISensorEvent"}


def method_body(text, signature):
    start = text.index(signature)
    left = text.index("{", start)
    depth = 1
    # Ignore braces in strings/comments, while retaining source positions.
    tokens = re.finditer(r'"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|//[^\n]*|/\*[\s\S]*?\*/|[{}]',
                         text[left + 1:])
    for token in tokens:
        if token.group() == "{":
            depth += 1
        elif token.group() == "}":
            depth -= 1
            if depth == 0:
                return text[left + 1:left + 1 + token.start()]
    raise ValueError(f"Unclosed method: {signature}")


def sensor_mappings(text):
    rows = []
    for match in re.finditer(
            r'(?:(\w+)\s*=\s*)?a70\.(IOoO|lOol|llIO)\("([A-Z0-9_]+)", "([^"]+)"\);', text):
        variable, resolver, field, fallback = match.groups()
        rows.append({"variable": variable, "constant_owner": RESOLVERS[resolver],
                     "field": field, "fallback_configuration_key": fallback,
                     "numeric_id": None, "numeric_id_status": "runtime_field_or_configuration_unresolved",
                     "source": "defpackage/nx3.java", "line": text.count("\n", 0, match.start()) + 1})
    return rows


def subscriptions(text, rows):
    body = method_body(text, "public final void j(Method method)")
    sequence = re.findall(r"\bm\(method,\s*(\w+)\);", body)
    indexed = {row["variable"]: row for row in rows if row["variable"]}
    if len(sequence) != 16 or len(set(sequence)) != 16 or any(v not in indexed for v in sequence):
        raise ValueError("Unexpected reference sensor registration sequence")
    return [dict(indexed[variable], registration_order=i + 1,
                 listener="ISensor$ISensorListener", requested_rate_literal=0,
                 rate_semantics_verified=False, runtime_verified=False)
            for i, variable in enumerate(sequence)]


def navigation_whitelist(text):
    match = re.search(r'lIlI = new String\[\]\{([^}]+)\}', text)
    if not match:
        raise ValueError("Navigation package allowlist missing")
    return re.findall(r'"([^"]+)"', match.group(1))


def car_signal_mappings(text):
    body = method_body(text, "public static void i()")
    rows = []
    pattern = r'\b(\w+) = (u42\.(?:OlIl|OIlI)|eu\.lIOl)\(([^;\n]+)\);'
    for match in re.finditer(pattern, body):
        variable, resolver, args = match.groups()
        # The local battery fallback is recorded separately as the j0 branch.
        if variable == "iOOll":
            continue
        values = re.findall(r'"([^"]+)"', args)
        if resolver == "u42.OlIl":
            fallback, getters = values[0], values[1:]
        elif resolver == "u42.OIlI":
            getters, fallback = values[:1], values[1]
        else:
            getters, fallback = [], values[0]
        if any(not name.startswith("get") for name in getters):
            raise ValueError("Unexpected signal ID alias")
        rows.append({
            "variable": variable, "resolver": resolver,
            "signal_id_owner": "ecarx.car.hardware.signal.CarSignalManager",
            "signal_id_field_candidates": ["SignalId_" + name[3:] for name in getters],
            "candidate_order_preserved": True,
            "fallback_configuration_key": fallback, "numeric_id": None,
            "numeric_id_status": "runtime_field_or_configuration_unresolved",
            "aliases_are_not_invoked_getter_methods": True,
            "all_candidates_are_not_all_registered_or_applicable": True,
            "source": "defpackage/nx3.java",
            "line": text.count("\n", 0, text.index(body) + match.start()) + 1,
        })
    return rows


def field_metadata(row, classes):
    observed = classes.get(row["constant_owner"], {})
    declared = {field.split()[-1] for field in observed.get("fields", [])}
    targeted = {field["name"] for field in observed.get("target_fields", [])}
    return row["field"] in declared | targeted


def source_ref(text, token, name):
    at = text.index(token)
    return {"source": name, "line": text.count("\n", 0, at) + 1}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--workspace", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    workspace, out = args.workspace.resolve(), args.out.resolve()
    if out.parent != workspace / "delivery" or out.name != "投屏数据_1128":
        raise ValueError("Use the dedicated, named delivery directory")
    archive = out.with_suffix(".zip")
    if out.exists() or archive.exists():
        raise ValueError("Preserve earlier evidence; do not overwrite delivery")
    audit.require_hash(workspace / "xiaoba-launcher-v3.0-10-25.apk", audit.APK_HASH)
    assistant_apk = workspace / "delivery/unified-0.6.7/仪表助手_0.6.7.apk"
    audit.require_hash(assistant_apk, "42faedc5055c2d7179292bdedff9d753aac215e51876e40048afc012dc528ea2")
    root = workspace / "apk-analysis/xiaoba-v3-0-10-25/business-jadx/sources/defpackage"
    source_names = ("nx3", "uw3", "a70", "i4", "lk2", "fx3", "ek0", "vw3", "aj0",
                    "ad0", "vc0", "hl0", "qk0", "zt0", "bj1", "ch2", "a6", "b6", "d6",
                    "u42", "r00", "q00", "ls2")
    sources = {name: (root / (name + ".java")).read_text(encoding="utf-8") for name in source_names}
    rows = sensor_mappings(sources["nx3"])
    registered = subscriptions(sources["nx3"], rows)
    car_signals = car_signal_mappings(sources["nx3"])
    if 'int iOOll = u42.OOll("DispHvBattLvlOfChrg");' not in sources["nx3"] or "j0 = iOOll;" not in sources["nx3"]:
        raise ValueError("Special battery signal resolution changed")
    log_path = workspace / "日志包/a_01.json (1)"
    audit.require_hash(log_path, "08c0523d8fee528fe358fd4d01afbdbc68603d2e48b04b86d858c5a2e876ff88")
    log = json.loads(log_path.read_text(encoding="utf-8-sig"))
    inventory = audit.vehicle_inventory(log_path)
    for row in registered:
        row["field_visible_in_user_metadata"] = field_metadata(row, inventory["classes"])
        row["vehicle_field_value_read"] = False
    whitelist = navigation_whitelist(sources["ch2"])
    if "if (ch2.llIO(d6Var.lOol))" not in sources["b6"]:
        raise ValueError("Navigation subscription requests no longer conditional")
    if "attributes.width = 1920;" not in sources["hl0"] or "attributes.height = 720;" not in sources["hl0"]:
        raise ValueError("Reference main-window dimensions changed")
    if 'jSONObjectOptJSONObject4.optInt("distance", 0)' not in sources["d6"]:
        raise ValueError("Reference TMC segment distance field changed")
    flags = int(re.search(r"window.addFlags\((\d+)\)", sources["hl0"]).group(1))
    system_ui = int(re.search(r"setSystemUiVisibility\((\d+)\)", sources["hl0"]).group(1))
    claims = {
        "target_executed": False, "vehicle_connected": False, "vehicle_writes_sent": False,
        "permission_bypass": False, "native_or_protected_configurations_decoded": False,
        "semantic_equivalence_verified": False,
    }
    projection = {
        "main_dashboard": {
            "path": ["qk0.e", "aj0.getDisplay", "qk0.F", "hl0.Presentation"],
            "android9_default_display_id": 2,
            "display_role_verified_for_user_car": False,
            "width_px": 1920, "height_px": 720, "x_px": 0, "y_px": 0,
            "gravity_literal": 8388659, "flags_added": flags, "flags_added_hex": hex(flags),
            "system_ui_literal": system_ui,
            "android9_window_type_branches": {
                "topmost_over_tbt": 2058, "nonzero_keep_mode": 2038, "default": 2037,
            },
            "flags_are_added_not_total_effective_flags": True,
            "references": [source_ref(sources["hl0"], "public final void IllI()", "defpackage/hl0.java"),
                           source_ref(sources["qk0"], "public final int lOOI()", "defpackage/qk0.java"),
                           source_ref(sources["aj0"], "private int getDisplayIdByAndroidVersion()", "defpackage/aj0.java")],
        },
        "cross_screen_lyrics": {
            "path": ["vc0.run(case0)", "ad0.lIlI", "createDisplayContext", "WindowManager.addView"],
            "android9_default_display_id": 2, "width_px": 1920, "height_px": 720,
            "x_px": 0, "y_px": 0, "gravity_literal": 51, "flags_constructor_literal": 1320,
            "android9_window_type_default": 2038, "android9_topmost_window_type": 2058,
            "display_missing_retry_ms": 500, "attempt_limit": 10,
            "references": [source_ref(sources["ad0"], "public final void lIlI(", "defpackage/ad0.java")],
        },
        "dim_route": {
            "creation_path": ["DimInteraction.create(Context)", "getDimMenuInteraction()"],
            "constant_owner": "com.ecarx.xui.adaptapi.diminteraction.DimInteraction",
            "read_method": "getNaviMode()", "write_method": "switchNaviMode(int)",
            "show_request_literal": 3,
            "mode_meaning_verified": False,
            "restore_not_unconditionally_1": True,
            "not_implemented_in_assistant": True,
            "write_not_attempted": True,
            "reference": source_ref(sources["zt0"], "public static void llOI(Context", "defpackage/zt0.java"),
        },
        "assistant_0_6_7": {
            "normal_theme": {"width_px": 960, "height_px": 360, "x_px": 480, "y_px": 180},
            "large_theme": {"width_px": 1440, "height_px": 540, "x_px": 240, "y_px": 90},
            "calculated_display": {"width_px": 1920, "height_px": 1080, "assumed_viewport_height_px": 720},
            "window_routes": ["standard_presentation", "authorized_overlay_2038"],
            "physical_visible_region_known": False,
            "oem_warning_coexistence_verified": False,
            "manually_confirmed_parked_test_ms": 15000,
        }, **claims,
    }
    vehicle = {
        "public_path": ["Car.create(Context)", "ICar.getSensorManager()",
                        "ISensor.registerListener(ISensorListener,int,int)",
                        "ISensor.getSensorLatestValue(int)", "ISensor.getSensorEvent(int)"],
        "reference_registration_count": len(registered), "registration_order": registered,
        "registration_slots_are_not_successful_runtime_subscriptions": True,
        "all_constant_candidates": rows,
        "handbrake_resolved_but_not_in_reference_16": True,
        "car_signal_reference_path": [
            'ServiceManager.getService("ecarxcar_service")', "IECarXCar.Stub.asInterface(IBinder)",
            "ECarXCar.createCar(Context,IECarXCar)",
            'getCarManager("car_signal",IECarXCar)', "SignalFilter.add(Integer)",
            "registerCallback(CarSignalEventCallback,SignalFilter)",
            "registerCallback(CarSignalEventCallback,SignalFilter,Handler)",
            "registerCallback(CarSignalEventCallback,SignalFilter,Executor)",
            "onChangeEvent(ECarXCarPropertyValue)", "getPropertyId()", "getValue()",
        ],
        "car_signal_property_candidates": car_signals,
        "additional_battery_signal_branch": {
            "variable": "j0", "signal_id_field": "SignalId_DispHvBattLvlOfChrg",
            "fallback_configuration_key": "vehicle_data.l09_signal_hv_battery_soc",
            "numeric_id": None, "runtime_verified": False,
        },
        "car_signal_numeric_property_ids": None,
        "constant_resolution": "Runtime public SDK fields first; configuration fallback when missing. No guessed numeric IDs.",
        "reference_conversion_fragments": {
            "normal_ISensor_speed": "raw * 3.6; accepted 0 <= km/h < 500",
            "DIM_priority_hold_ms": 1500,
            "CS11_A4_speed": "different branch; do not apply to CS11",
            "rpm_valid_reference_range": "0 <= raw < 10000",
            "rpm_ignition_filter": "LOCK/OFF or raw <= 50 -> zero",
            "rpm_change_threshold": 5,
            "average_fuel": "prefer valid ONE_IGNITION, otherwise AVG",
            "fuel_validation": "average excludes Float.MIN_VALUE; 0 <= value < 1000",
            "fuel_change_threshold": 0.1,
            "unit_of_fuel_not_verified": True,
            "indoor_temperature_offset_reference_only": -3,
        },
        "instrument_speed_rpm_sink": ["uw3", "nx3", "fx3/kx3 listeners", "ek0", "qk0",
                                      "ccx1va8aki6zfepw.setSpeed/setRpm"],
        "fuel_sink_confirmed_fragment": ["vw3", "fx3.lOlO", "ek0.lOlO",
                                         "qk0.I0/J0/K0", "qk0.Z refresh scheduling"],
        "fuel_to_embrace_gauge_connection_verified": False,
        "setGaugeValues_only_direct_call_found_is_settings_preview": True,
        "emphasis_gauge_separate_signal_candidates": {
            "class": "defpackage.ls2",
            "aliases": re.findall(r'"(get[^"]+)"', re.search(
                r'String\[\] lOlO = \{([^}]+)\}', sources["ls2"]).group(1)),
            "activation": "live signals AND CORNER layout AND attached AND a non-speed/non-rpm gauge",
            "not_fuel_fields": True, "runtime_verified": False,
            "decompiled_polling_method_has_unresolved_control_flow": True,
        },
        "assistant_subscribed_fields": [
            "SENSOR_TYPE_CAR_SPEED", "SENSOR_TYPE_CAR_SPEED_FROM_IPK", "SENSOR_TYPE_RPM",
        ],
        "assistant_fuel_not_wired": True,
        "CS11_A4_match_for_user_model": "CS11 does not contain CS11_A4",
        **claims,
    }
    navigation = {
        "bind_action": "com.autonavi.amapauto.aidl.json_protocol_service",
        "user_navigation_package": "com.geely.map", "user_navigation_version": "100.304.003",
        "reference_receiver_client": "XiaoBaLauncherHub",
        "assistant_client_policy": "Own package + parked session UUID; do not impersonate reference",
        "conditional_request_package_whitelist": whitelist,
        "user_geely_package_on_request_whitelist": "com.geely.map" in whitelist,
        "requests_not_evidence_of_geely_root_cause": True,
        "conditional_requests": [{"protocolId": 30005, "data": {"type": 0}},
                                 {"protocolId": 30436, "data": {"enable": 1}}],
        "received_protocols": {
            "80189": ["trafficLightStatus", "dir", "redLightCountDownSeconds",
                      "greenLightCountDownSeconds", "greenLightLastSecond"],
            "80194": ["data[]", "trafficLightStatus", "dir", "countdown fields"],
            "30435": ["tmcInfoList[]", "status", "distance", "totalDistance", "remainDistance"],
        },
        "receiver_protocol_gate": "AMAP whitelist: only 30005/30435 here; other packages: all listed d6 handlers",
        "countdown_reference": "first positive: redLightCountDownSeconds, greenLightCountDownSeconds, greenLightLastSecond",
        "status_mapping_reference": {"2": "red", "5": "green", "8": "yellow", "7": "clear"},
        "multi_light_reference_preserves_arrays": True,
        "assistant_multi_light_without_direction_unresolved": True,
        "real_callback_received_in_user_log": False,
        "references": [source_ref(sources["b6"], "if (ch2.llIO(d6Var.lOol))", "defpackage/b6.java"),
                       source_ref(sources["ch2"], "public static boolean llIO(String str)", "defpackage/ch2.java")],
        **claims,
    }
    source_paths = [root / (name + ".java") for name in source_names]
    source_paths.append(root.parent / "com/xiaoba/launcher/screencast/ccx1va8aki6zfepw.java")
    assistant_root = workspace / "InstrumentAssistant/embrace-study/src/main/java/dev/instrument/embracestudy"
    source_paths.extend(assistant_root / (name + ".java") for name in (
        "ProjectionPlacement", "ParkedProjectionOutput", "VehicleSensorProbe",
        "VehicleReferenceFrame", "ParkedReferenceSession", "NavigationJsonBridge", "NavigationProtocol"))
    provenance = {
        "apk_sha256": audit.APK_HASH, "assistant_apk_sha256": audit.digest(assistant_apk),
        "user_log_sha256": audit.digest(log_path),
        "source_snapshot_files": [{"path": path.relative_to(workspace).as_posix(),
                                   "sha256": audit.digest(path)} for path in source_paths],
        "source_fragments_not_whole_program_equivalence": True,
        "source_copied_into_package": False, **claims,
    }
    user_evidence = {
        "system": log["system"], "diagnostic_app": log["own_application"],
        "permissions_scope": log["own_permissions"],
        "visible_displays": log["visible_displays"],
        "navigation": log["navigation_service_resolution"],
        "vehicle_connected": log["vehicle_interfaces"].get("vehicle_connected"),
        "live_signals_read": log["vehicle_interfaces"].get("live_signals_read"),
        "integration_ready": log["vehicle_interfaces"].get("integration_ready"),
        "this_log_is_not_current_assistant_runtime_evidence": True,
    }
    out.mkdir()
    for name, data in (("投屏.json", projection), ("车辆连接.json", vehicle),
                       ("导航连接.json", navigation), ("用户日志.json", user_evidence),
                       ("来源.json", provenance)):
        audit.write_json(out / name, data)
    with (out / "信号.csv").open("w", encoding="utf-8-sig", newline="") as handle:
        keys = ("registration_order", "constant_owner", "field", "fallback_configuration_key",
                "numeric_id_status", "field_visible_in_user_metadata", "line")
        writer = csv.DictWriter(handle, keys)
        writer.writeheader()
        writer.writerows({key: row.get(key) for key in keys} for row in registered)
    shutil.copyfile(workspace / "投屏数据核对.md", out / "重点核对.md")
    manifest = [{"name": path.name, "bytes": path.stat().st_size, "sha256": audit.digest(path)}
                for path in sorted(out.iterdir())]
    audit.write_json(out / "文件校验.json", manifest)
    with zipfile.ZipFile(archive, "x", compression=zipfile.ZIP_DEFLATED) as bundle:
        for path in sorted(out.iterdir()):
            bundle.write(path, out.name + "/" + path.name)
    with zipfile.ZipFile(archive) as bundle:
        expected_names = {out.name + "/" + record["name"] for record in manifest}
        expected_names.add(out.name + "/文件校验.json")
        if set(bundle.namelist()) != expected_names or len(bundle.namelist()) != len(expected_names):
            raise ValueError("Unexpected or duplicated package entry")
        if json.loads(bundle.read(out.name + "/文件校验.json")) != manifest:
            raise ValueError("Packaged checksum manifest changed")
        for record in manifest:
            content = bundle.read(out.name + "/" + record["name"])
            if len(content) != record["bytes"] or hashlib.sha256(content).hexdigest() != record["sha256"]:
                raise ValueError("Packaged metadata does not match checksum manifest")
            if record["name"].endswith(".json"):
                json.loads(content)
        signal_rows = list(csv.DictReader(bundle.read(out.name + "/信号.csv")
                                         .decode("utf-8-sig").splitlines()))
        if len(signal_rows) != 16:
            raise ValueError("Packaged signal row count changed")
    print(json.dumps({"archive": str(archive), "registered_signals": len(registered),
                      "constant_candidates": len(rows), "car_signal_candidates": len(car_signals),
                      "visible_sensor_fields": sum(row["field_visible_in_user_metadata"] for row in registered),
                      "geely_request_whitelisted": "com.geely.map" in whitelist,
                      "zip_checksums_verified": True, **claims}, ensure_ascii=True))


if __name__ == "__main__":
    main()
