"""Hash-bound offline index. Static references are never runtime compatibility."""

import argparse
import csv
import hashlib
import json
import re
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path


APK_HASH = "098d0e34df96bc0e8eef5ed402698811cbcc4dce60f860c54e3d323e10b9ffab"
DEX_HASHES = {
    "restored-classes.dex": "1448a1e6fc7e975f402fb88696530635cfb2af202b5a074dfe771405c3b01fe9",
    "restored-classes2.dex": "e8ef9384ccd05a849fc123d8e8a538916023c6dd6252dd3fd743af575066a8ca",
}
ASSET_DEX_HASH = "15f8c31ddb4c8c525cb37a990fd1ff92c0f17c344bb4691a6188799c18b13b1d"
ANDROID = "{http://schemas.android.com/apk/res/android}"
API_CLASS = re.compile(r"^(?:com\.ecarx\.|ecarx\.car\.|android\.car\.|com\.geely\.|"
                       r"com\.autonavi\.amapauto\.aidl\.|com\.flyme\.|com\.meizu\.)")
MARKER = re.compile(r"(?:SENSOR_TYPE_|TYPE_(?:INS_FUEL|AVG_FUEL|FUEL_PERCENTAGE)|RATE_|"
                    r"CAR_MODULE_|FUNC_|PROPERTY_)[A-Z0-9_]*")
CLASS_LITERAL = re.compile(r"(?:[A-Za-z_$][A-Za-z0-9_$]*\.)+[A-Za-z_$][A-Za-z0-9_$]*")
REFLECTION = {
    "create", "createCar", "getSensorManager", "registerListener", "unregisterListener",
    "getSensorLatestValue", "getSensorEvent", "isSensorSupported", "getICarFunction",
    "getICarInfo", "getFunctionValue", "getCustomizeFunctionValue", "setFunctionValue",
    "setCustomizeFunctionValue", "registerFunctionValueWatcher", "unregisterFunctionValueWatcher",
    "registerCallback", "unregisterCallback", "getIntProperty", "getFloatProperty",
    "setIntProperty", "setFloatProperty", "getPropertyId", "getValue",
    "request", "registerReceive", "unregisterCallback", "ecarxcar_service",
}
FOCUS = {
    "defpackage.eg3", "defpackage.nx3", "defpackage.uw3", "defpackage.a70",
    "defpackage.ad0", "defpackage.d6", "defpackage.a6", "defpackage.b6", "defpackage.c6",
    "defpackage.i4", "defpackage.jz0", "defpackage.ig3", "defpackage.fg3", "defpackage.vi",
    "com.xiaoba.launcher.AutoComfortService", "com.xiaoba.launcher.BlindSpotService",
    "com.xiaoba.launcher.PassengerScreenKeepOnService",
    "com.xiaoba.launcher.galaxycluster.GalaxyClusterService",
    "com.xiaoba.launcher.screencast.keeporig.KeepOriginalHudService",
    "com.xiaoba.launcher.receiver.BootReceiver",
    "com.xiaoba.launcher.screencast.ccx1va8aki6zfepw",
}


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def require_hash(path, expected):
    if digest(path) != expected:
        raise ValueError(f"Input provenance mismatch: {path.name}")


def write_json(path, data):
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def class_name(descriptor):
    return descriptor.removeprefix("L").removesuffix(";").replace("/", ".")


def allowed_class(name):
    return ".license." not in name and ".rt." not in name and "RtGuard" not in name


def retained_literal(value, anchors):
    return (value in anchors or value in REFLECTION or MARKER.fullmatch(value) is not None
            or (CLASS_LITERAL.fullmatch(value) is not None and API_CLASS.search(value) is not None))


def source_quality(root):
    rows = []
    for path in sorted(root.rglob("*.java")):
        data = path.read_bytes()
        text = data.decode("utf-8", errors="replace")
        rows.append({
            "path": path.relative_to(root).as_posix(), "bytes": len(data),
            "sha256": hashlib.sha256(data).hexdigest(),
            "stub_count": len(re.findall(r'throw new UnsupportedOperationException\("Method not decompiled:', text)),
            "error_count": text.count("JADX ERROR"),
            "warning_count": text.count("JADX WARN"),
        })
    return rows


def scene_entries(text):
    entries = []
    for line_no, line in enumerate(text.splitlines(), 1):
        match = re.search(r'\bIllI\(("[^"]+", "[^"]+", ".*)', line)
        if not match:
            continue
        tokens = re.findall(r'"(?:\\.|[^"\\])*"|\bnull\b', match.group(1))
        values = [None if t == "null" else json.loads(t) for t in tokens]
        if len(values) < 8:
            raise ValueError(f"Incomplete scene entry on line {line_no}")
        entries.append(dict(zip(("id", "group", "title", "description", "tile", "switch", "detail", "setting"), values[:8]),
                            source="defpackage/eg3.java", line=line_no, entry_kind="dynamic"))
    ids = [entry["id"] for entry in entries]
    if len(ids) != len(set(ids)):
        raise ValueError("Duplicate scene entry IDs")
    return entries


def manifest_inventory(path):
    root = ET.parse(path).getroot()
    application = root.find("application")
    package = root.attrib["package"]
    components = []
    if application is None:
        raise ValueError("No manifest application")
    for node in application:
        if node.tag not in {"activity", "activity-alias", "service", "receiver", "provider"}:
            continue
        name = node.get(ANDROID + "name", "")
        if name.startswith("."):
            name = package + name
        elif name and "." not in name:
            name = package + "." + name
        components.append({
            "kind": node.tag, "name": name, "exported_declared": node.get(ANDROID + "exported"),
            "permission": node.get(ANDROID + "permission"),
            "actions": [n.get(ANDROID + "name") for n in node.findall("intent-filter/action")],
            "authorities": node.get(ANDROID + "authorities"), "runtime_available": False,
            "intent_filters": [{
                "actions": [n.get(ANDROID + "name") for n in f.findall("action")],
                "categories": [n.get(ANDROID + "name") for n in f.findall("category")],
                "data": [{k.removeprefix(ANDROID): v for k, v in n.attrib.items()} for n in f.findall("data")],
            } for f in node.findall("intent-filter")],
        })
    return {
        "package": package, "components": components,
        "permissions": [node.get(ANDROID + "name") for node in root.findall("uses-permission")],
        "uses_libraries": [{k.removeprefix(ANDROID): v for k, v in n.attrib.items()}
                           for n in application.findall("uses-library")],
        "uses_sdk": {k.removeprefix(ANDROID): v for k, v in root.find("uses-sdk").attrib.items()}
                    if root.find("uses-sdk") is not None else {},
        "declaration_is_not_grant": True,
    }


def vehicle_inventory(path):
    report = json.loads(path.read_text(encoding="utf-8-sig"))
    inventory = report["vehicle_interfaces"]
    classes = {}
    for group in ("api_reference_probes", "targeted_api_probes"):
        for probe in inventory.get(group, []):
            entry = classes.setdefault(probe["class"], {"status": probe.get("status"),
                "methods_invoked": probe.get("methods_invoked"), "statuses": [], "methods": [], "fields": [],
                "target_fields": [], "members_truncated": False})
            entry["statuses"] = sorted(set(entry["statuses"] + [probe.get("status", "unknown")]))
            entry["methods"] = sorted(set(entry["methods"] + probe.get("public_methods", [])))
            entry["fields"] = sorted(set(entry["fields"] + probe.get("public_field_names", [])
                                         + [f["name"] for f in probe.get("target_fields", [])]))
            entry["target_fields"].extend({k: f.get(k) for k in ("name", "status", "value_read")}
                                          for f in probe.get("target_fields", []))
            entry["members_truncated"] |= probe.get("members_truncated", False)
    return {
        "sha256": digest(path),
        "scope_package": report["own_application"].get("package_name", report["own_application"].get("package")),
        "vehicle_connected": inventory.get("vehicle_connected"),
        "live_signals_read": inventory.get("live_signals_read"),
        "integration_ready": inventory.get("integration_ready"),
        "classes": classes, "navigation": report.get("navigation_service_resolution"),
        "displays": report.get("visible_displays"), "metadata_only": True,
    }


def method_signature(method):
    return method.get_class_name() + "->" + method.get_name() + method.get_descriptor()


def index_dex(path, dex_type, anchors):
    dex = dex_type(path.read_bytes())
    methods, calls, fields, types, markers, errors = [], [], [], [], [], []
    referenced = set()
    excluded_methods = 0
    for method in dex.get_encoded_methods():
        signature = method_signature(method)
        owner = class_name(method.get_class_name())
        if not allowed_class(owner):
            excluded_methods += 1
            continue
        code = method.get_code()
        methods.append({"signature": signature, "class": owner, "method_index": method.get_method_idx(),
                        "has_code": code is not None, "native": bool(method.get_access_flags() & 0x100)})
        if code is None:
            continue
        try:
            offset = 0
            for instruction in code.get_bc().get_instructions():
                opcode = instruction.get_op_value()
                if 0x6e <= opcode <= 0x72 or 0x74 <= opcode <= 0x78:
                    target = dex.get_cm_method(instruction.get_ref_kind())
                    target_sig = target[0] + "->" + target[1] + "".join(target[2])
                    calls.append({"caller": signature, "callee": target_sig, "byte_offset": offset,
                                  "opcode": instruction.get_name(), "dispatch_resolved": False})
                elif 0x52 <= opcode <= 0x6d:
                    target = dex.get_cm_field(instruction.get_ref_kind())
                    fields.append({"method": signature, "target": target[0] + "->" + target[2] + ":" + target[1],
                                   "byte_offset": offset, "opcode": instruction.get_name()})
                    name = class_name(target[0])
                    if API_CLASS.search(name):
                        referenced.add(name)
                elif opcode in (0x1c, 0x1f, 0x20, 0x22, 0x23, 0x24, 0x25):
                    target = dex.get_cm_type(instruction.get_ref_kind())
                    types.append({"method": signature, "type": target, "byte_offset": offset,
                                  "opcode": instruction.get_name()})
                    name = class_name(target)
                    if API_CLASS.search(name):
                        referenced.add(name)
                elif opcode in (0x1a, 0x1b):
                    value = dex.get_cm_string(instruction.get_ref_kind())
                    if retained_literal(value, anchors):
                        markers.append({"method": signature, "byte_offset": offset, "literal": value,
                                        "kind": "reflection_candidate" if value in REFLECTION else "static_marker"})
                        if API_CLASS.search(value):
                            referenced.add(value)
                offset += instruction.get_length()
        except (ValueError, IndexError, KeyError, TypeError, AttributeError) as error:
            errors.append({"method": signature, "error": type(error).__name__, "message": str(error)[:160]})
    for call in calls:
        name = class_name(call["callee"].split("->")[0])
        if API_CLASS.search(name):
            referenced.add(name)
    return {"input": path.name, "sha256": digest(path), "class_count": len(list(dex.get_classes())),
            "methods": methods, "calls": calls, "fields": fields, "types": types,
            "markers": markers, "instruction_errors": errors, "excluded_methods": excluded_methods,
            "referenced_api_classes": sorted(referenced)}


def apk_inventory(path):
    with zipfile.ZipFile(path) as archive:
        entries = [{"path": item.filename, "bytes": item.file_size, "crc32": f"{item.CRC:08x}"}
                   for item in archive.infolist()]
    return {
        "entries": entries,
        "dex_entries": [item for item in entries if item["path"].endswith(".dex")],
        "native_entries": [item for item in entries if item["path"].endswith(".so")],
        "protected_configuration_entries": [item for item in entries if item["path"].endswith(".xbl")],
        "native_code_analyzed": False,
        "loaded_or_executed": False,
    }


def source_anchor_references(root, entries, public_xml):
    resources = {value for entry in entries for key, value in entry.items()
                 if key in ("tile", "switch", "detail") and value}
    settings = {entry["setting"] for entry in entries if entry.get("setting")}
    anchors = resources | settings
    ids = {int(node.get("id"), 16): node.get("name")
           for node in ET.parse(public_xml).getroot()
           if node.get("type") == "id" and node.get("name") in anchors}
    tokens = {str(value): anchor for value, anchor in ids.items()}
    tokens.update({json.dumps(anchor): anchor for anchor in anchors})
    if not tokens:
        return {"references": [], "anchor_ids": {}, "anchors_without_public_id": [],
                "setting_keys": sorted(settings)}
    pattern = re.compile("|".join(re.escape(token) for token in sorted(tokens, key=len, reverse=True)))
    result = []
    for path in sorted(root.rglob("*.java")):
        name = path.relative_to(root).as_posix()
        if not allowed_class(name.removesuffix(".java").replace("/", ".")):
            continue
        text = path.read_text(encoding="utf-8", errors="replace")
        for match in pattern.finditer(text):
            if match.group(0).isdigit():
                left, right = match.start(), match.end()
                if (left and text[left - 1].isalnum()) or (right < len(text) and text[right].isalnum()):
                    continue
            result.append({"source": name, "line": text.count("\n", 0, match.start()) + 1,
                           "anchor": tokens[match.group(0)], "handler_relationship_verified": False})
    return {"references": result, "anchor_ids": {anchor: value for value, anchor in ids.items()},
            "anchors_without_public_id": sorted(resources - set(ids.values())),
            "setting_keys": sorted(settings)}


def refresh_anchors(workspace, out):
    analysis = workspace / "apk-analysis/xiaoba-v3-0-10-25"
    require_hash(workspace / "xiaoba-launcher-v3.0-10-25.apk", APK_HASH)
    entries = json.loads((out / "features.json").read_text(encoding="utf-8"))
    references = source_anchor_references(analysis / "business-jadx/sources", entries,
                                         analysis / "jadx/resources/res/values/public.xml")
    write_json(out / "source-anchor-references.json", references)
    for entry in entries:
        anchors = {entry[k] for k in ("tile", "switch", "detail", "setting") if entry.get(k)}
        entry["source_references"] = [r for r in references["references"] if r["anchor"] in anchors]
        entry["anchors_without_public_id"] = sorted(anchors & set(references["anchors_without_public_id"]))
    write_json(out / "features.json", entries)
    return references


def supplement(workspace, out):
    analysis = workspace / "apk-analysis/xiaoba-v3-0-10-25"
    apk = workspace / "xiaoba-launcher-v3.0-10-25.apk"
    asset = analysis / "xiaoba_system_link.dex"
    require_hash(apk, APK_HASH)
    require_hash(asset, ASSET_DEX_HASH)
    with zipfile.ZipFile(apk) as archive:
        original = archive.read("assets/xiaoba_system_link.dex")
    if hashlib.sha256(original).hexdigest() != ASSET_DEX_HASH:
        raise ValueError("Asset DEX does not match its original APK entry")
    sys.path.insert(0, str(workspace / ".toolchain/python-re/androguard-audit"))
    from loguru import logger
    logger.remove()
    from androguard.core.dex import DEX
    write_json(out / "asset-dex-index.json", [index_dex(asset, DEX, set())])
    write_json(out / "asset-source-quality.json", source_quality(analysis / "system-link/sources"))
    write_json(out / "apk-inventory.json", apk_inventory(apk))
    vehicle = vehicle_inventory(workspace / "日志包/a_01.json (1)")
    write_json(out / "vehicle-metadata.json", vehicle)
    apis = json.loads((out / "interfaces.json").read_text(encoding="utf-8"))
    for api in apis:
        api["vehicle_metadata"] = vehicle["classes"].get(api["class"])
    write_json(out / "interfaces.json", apis)
    refresh_anchors(workspace, out)
    with (out / "interfaces.csv").open("w", encoding="utf-8-sig", newline="") as handle:
        writer = csv.DictWriter(handle, ("class", "direct_call_count", "probe_statuses", "runtime_verified"))
        writer.writeheader()
        for api in apis:
            metadata = api["vehicle_metadata"]
            writer.writerow({"class": api["class"], "direct_call_count": len(api["direct_calls"]),
                             "probe_statuses": ";".join(metadata["statuses"]) if metadata else "not_probed",
                             "runtime_verified": False})
    summary_path = out / "summary.json"
    if summary_path.is_file():
        summary = json.loads(summary_path.read_text(encoding="utf-8"))
        inventory = apk_inventory(apk)
        summary["asset_dex"] = {
            "sha256": ASSET_DEX_HASH, "matches_original_apk_entry": True,
            "target_executed": False,
            "instruction_errors": len(json.loads((out / "asset-dex-index.json").read_text(encoding="utf-8"))[0]["instruction_errors"]),
        }
        summary["native_entries_listed"] = len(inventory["native_entries"])
        summary["protected_configurations_listed"] = len(inventory["protected_configuration_entries"])
        summary["native_code_and_protected_configurations_fully_analyzed"] = False
        summary.pop("secret_literals_retained", None)
        summary["index_arbitrary_literals_retained"] = False
        summary["source_outputs_sensitive_content_audited"] = False
        summary["api_classes_matched_to_vehicle_metadata"] = sum(api["vehicle_metadata"] is not None for api in apis)
        write_json(summary_path, summary)
    print("Supplementary static asset index complete; no helper executed", flush=True)


def settings_inventory(root):
    result = []
    for path in sorted(root.glob("activity_*.xml")):
        if not re.search(r"dashboard|scene|hud|cluster|music|nav|carplay", path.name):
            continue
        tree = ET.parse(path)
        for node in tree.iter():
            identity = node.get(ANDROID + "id")
            text = node.get(ANDROID + "text")
            if identity or text:
                result.append({"layout": path.name, "id": identity, "text": text, "tag": node.tag})
    return result


def profiles(out, baseline, baseline_rows=None):
    profiles_data = []
    fallback = out / "fallback-expanded" if (out / "fallback-expanded").is_dir() else out / "fallback"
    for name, root in (("baseline", baseline), ("structured", out / "structured/sources"),
                       ("fallback", fallback)):
        rows = baseline_rows if name == "baseline" and baseline_rows is not None else source_quality(root)
        write_json(out / (name + "-quality.json"), rows)
        profiles_data.append({"profile": name, "files": len(rows),
                             "stub_count": sum(row["stub_count"] for row in rows),
                             "files_with_error_or_stub": sum(bool(row["stub_count"] or row["error_count"]) for row in rows),
                             "error_comments": sum(row["error_count"] for row in rows),
                             "semantic_equivalence_verified": False})
    write_json(out / "profiles.json", profiles_data)
    return profiles_data


def expand_targets(out):
    targets = set((out / "fallback-classes.txt").read_text(encoding="utf-8").splitlines()) | FOCUS
    for profile in ("baseline", "structured"):
        for row in json.loads((out / (profile + "-quality.json")).read_text(encoding="utf-8")):
            if row["stub_count"] or row["error_count"]:
                targets.add(row["path"].removesuffix(".java").replace("/", "."))
    targets = sorted(name for name in targets if name and allowed_class(name))
    (out / "fallback-expanded-classes.txt").write_text("\n".join(targets) + "\n", encoding="utf-8")
    summary = json.loads((out / "summary.json").read_text(encoding="utf-8"))
    summary.setdefault("initial_fallback_targets", summary["fallback_targets"])
    summary["fallback_targets"] = len(targets)
    write_json(out / "summary.json", summary)
    return targets


def refresh_fallback(out):
    root = out / "fallback-expanded" if (out / "fallback-expanded").is_dir() else out / "fallback"
    rows = source_quality(root)
    write_json(out / "fallback-quality.json", rows)
    overview = json.loads((out / "profiles.json").read_text(encoding="utf-8"))
    for profile in overview:
        if profile["profile"] == "fallback":
            profile.update(files=len(rows), stub_count=sum(row["stub_count"] for row in rows),
                           files_with_error_or_stub=sum(bool(row["stub_count"] or row["error_count"]) for row in rows),
                           error_comments=sum(row["error_count"] for row in rows))
    write_json(out / "profiles.json", overview)
    summary = json.loads((out / "summary.json").read_text(encoding="utf-8"))
    summary["source_quality"] = overview
    summary["fallback_output_directory"] = root.name
    write_json(out / "summary.json", summary)
    print(json.dumps(overview))


def build(workspace, out):
    analysis = workspace / "apk-analysis/xiaoba-v3-0-10-25"
    sources = analysis / "business-jadx/sources"
    apk = workspace / "xiaoba-launcher-v3.0-10-25.apk"
    require_hash(apk, APK_HASH)
    for name, expected in DEX_HASHES.items():
        require_hash(analysis / "static-recovery" / name, expected)
    entries = scene_entries((sources / "defpackage/eg3.java").read_text(encoding="utf-8"))
    if len(entries) != 19:
        raise ValueError("Reviewed snapshot must contain 19 dynamic scene entries")
    layout_path = analysis / "jadx/resources/res/layout/activity_scene_assistant.xml"
    layout_ids = {node.get(ANDROID + "id") for node in ET.parse(layout_path).iter()}
    for key, title, tile, switch, detail, line in (
        ("legacy-card", "旧布局：仪表卡片配置", "tile_dashboard_card_config", None, None, 410),
        ("legacy-lock", "旧布局：锁车音效", "tile_lock_sound", "tile_lock_sound_switch", "lock_detail", 790),
        ("legacy-mirror", "旧布局：倒车后视镜下翻", "tile_reverse_mirror", "tile_reverse_mirror_switch", "reverse_mirror_detail", 844),
    ):
        if any("@+id/" + value not in layout_ids for value in (tile, switch, detail) if value):
            raise ValueError("Legacy layout anchor missing: " + key)
        entries.append({"id": key, "title": title, "tile": tile, "detail": detail,
                        "switch": switch, "line": line, "entry_kind": "legacy_candidate",
                        "source": "activity_scene_assistant.xml"})
    anchors = {value for entry in entries for name, value in entry.items()
               if name in ("tile", "switch", "detail", "setting") and value}
    vendor = workspace / ".toolchain/python-re/androguard-audit"
    if not vendor.is_dir():
        raise ValueError("Isolated Androguard installation missing")
    sys.path.insert(0, str(vendor))
    from loguru import logger
    logger.remove()
    from androguard.core.dex import DEX
    indexes = []
    for name in DEX_HASHES:
        print("Indexing", name, flush=True)
        indexes.append(index_dex(analysis / "static-recovery" / name, DEX, anchors))
    write_json(out / "dex-index.json", indexes)
    write_json(out / "apk-inventory.json", apk_inventory(apk))
    markers = [marker for index in indexes for marker in index["markers"]]
    for entry in entries:
        entry_anchors = {entry[key] for key in ("tile", "switch", "detail", "setting") if entry.get(key)}
        entry["dex_references"] = [m for m in markers if m["literal"] in entry_anchors]
        entry["runtime_verified"] = False
        entry["reference_is_not_complete_call_chain"] = True
    write_json(out / "features.json", entries)
    write_json(out / "manifest.json", manifest_inventory(analysis / "jadx/resources/AndroidManifest.xml"))
    write_json(out / "settings.json", settings_inventory(analysis / "jadx/resources/res/layout"))
    vehicle = vehicle_inventory(workspace / "日志包/a_01.json (1)")
    write_json(out / "vehicle-metadata.json", vehicle)
    api_names = sorted({name for index in indexes for name in index["referenced_api_classes"]})
    all_calls = [call for index in indexes for call in index["calls"]]
    apis = [{"class": name, "vehicle_metadata": vehicle["classes"].get(name),
             "direct_calls": [call for call in all_calls if class_name(call["callee"].split("->")[0]) == name],
             "not_in_probe_is_not_absent": name not in vehicle["classes"], "runtime_verified": False}
            for name in api_names]
    write_json(out / "interfaces.json", apis)
    rows = source_quality(sources)
    failed = {row["path"].removesuffix(".java").replace("/", ".") for row in rows
              if row["stub_count"] or row["error_count"]}
    targets = sorted(name for name in failed | FOCUS if allowed_class(name))
    (out / "fallback-classes.txt").write_text("\n".join(targets) + "\n", encoding="utf-8")
    with (out / "features.csv").open("w", encoding="utf-8-sig", newline="") as handle:
        writer = csv.DictWriter(handle, ("id", "title", "entry_kind", "source", "reference_count", "runtime_verified"))
        writer.writeheader()
        writer.writerows({key: entry.get(key) for key in writer.fieldnames}
                        | {"reference_count": len(entry["dex_references"])} for entry in entries)
    summary = {
        "apk_sha256": APK_HASH, "target_executed": False, "authorization_bypass": False,
        "analysis_mode": "exact direct invokes and selected literals; not runtime reachability",
        "dex_inputs": [{"file": index["input"], "sha256": index["sha256"],
                        "classes": index["class_count"], "defined_methods": len(index["methods"]),
                        "direct_invokes": len(index["calls"]),
                        "field_references": len(index["fields"]), "type_references": len(index["types"]),
                        "excluded_methods": index["excluded_methods"],
                        "instruction_errors": len(index["instruction_errors"])} for index in indexes],
        "dynamic_features": 19, "legacy_entry_candidates": 3, "api_reference_classes": len(apis),
        "fallback_targets": len(targets), "full_feature_parity_verified": False,
        "reflection_dispatch_and_native_calls_fully_resolved": False,
        "index_arbitrary_literals_retained": False, "source_outputs_sensitive_content_audited": False,
        "vehicle_live_connected": False,
        "vehicle_metadata_sha256": vehicle["sha256"],
        "source_quality": profiles(out, sources, rows),
    }
    write_json(out / "summary.json", summary)
    print(json.dumps({k: summary[k] for k in ("dynamic_features", "legacy_entry_candidates",
                                             "api_reference_classes", "fallback_targets")}))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--workspace", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--profiles-only", action="store_true")
    parser.add_argument("--supplement-only", action="store_true")
    parser.add_argument("--targets-only", action="store_true")
    parser.add_argument("--fallback-only", action="store_true")
    parser.add_argument("--anchors-only", action="store_true")
    args = parser.parse_args()
    workspace, out = args.workspace.resolve(), args.out.resolve()
    intended = workspace / "apk-analysis/xiaoba-v3-0-10-25/comprehensive"
    if not out.is_relative_to(intended) or out == intended:
        raise ValueError("Output must be a dedicated analysis subdirectory")
    out.mkdir(parents=True, exist_ok=True)
    if sum((args.profiles_only, args.supplement_only, args.targets_only,
            args.fallback_only, args.anchors_only)) > 1:
        raise ValueError("Choose only one postprocessing mode")
    if args.anchors_only:
        result = refresh_anchors(workspace, out)
        print(json.dumps({"source_anchor_references": len(result["references"])}))
    elif args.fallback_only:
        refresh_fallback(out)
    elif args.targets_only:
        print(json.dumps({"expanded_fallback_targets": len(expand_targets(out))}))
    elif args.supplement_only:
        supplement(workspace, out)
    elif args.profiles_only:
        summary = json.loads((out / "summary.json").read_text(encoding="utf-8"))
        cache = out / "baseline-quality.json"
        baseline_rows = json.loads(cache.read_text(encoding="utf-8")) if cache.is_file() else None
        summary["baseline_quality_is_initial_run_snapshot"] = baseline_rows is not None
        summary["source_quality"] = profiles(out, workspace / "apk-analysis/xiaoba-v3-0-10-25/business-jadx/sources",
                                            baseline_rows)
        write_json(out / "summary.json", summary)
        print(json.dumps(summary["source_quality"]))
    else:
        build(workspace, out)


if __name__ == "__main__":
    main()
