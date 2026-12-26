"""Export the recovered Carplay theme evidence, not a runnable application."""

import argparse
import hashlib
import importlib.util
import json
import re
import shutil
import struct
from pathlib import Path


def load_script(name):
    spec = importlib.util.spec_from_file_location(name, Path(__file__).with_name(name + ".py"))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


recovery = load_script("recover-xiaoba-static")
inspector = load_script("inspect-xiaoba-theme")
TARGET_FILE = "com/xiaoba/launcher/screencast/ccx1va8aki6zfepw.java"
COMPANIONS = {
    "w00": "style enum, includes EMBRACE",
    "aw": "cover/lyrics/map center enum",
    "bw": "cover-derived and fixed tint options",
    "bv3": "cover/song/lyrics input interface",
    "v00": "overall gauge layout",
    "t00": "embrace arc geometry",
    "u00": "scale range/ticks/redline/format",
    "s00": "palette values",
    "kb3": "RPM smoothing",
    "oy2": "smoothing state used by kb3",
    "rd1": "animation frame scheduling",
    "ow1": "karaoke timing model",
    "gq2": "karaoke line timing",
    "xh": "lyric scrolling state",
    "us3": "lyric scrolling result",
    "ls2": "center transition snapshot",
    "ml3": "song identity",
}
CRITICAL = {"OIlI", "onDraw"}


def target_methods(data):
    offsets = recovery.dex_code_offsets(data)
    summary = inspector.dex_summary(data)
    if not summary["target_is_defined"] or not summary["checksum_valid"] or not summary["signature_valid"]:
        raise ValueError("Target DEX definition or checksums invalid")
    string_count, string_offset = struct.unpack_from("<II", data, 56)
    type_count, type_offset = struct.unpack_from("<II", data, 64)
    proto_count, proto_offset = struct.unpack_from("<II", data, 72)
    method_count, method_offset = struct.unpack_from("<II", data, 88)
    strings = []
    for i in range(string_count):
        at = struct.unpack_from("<I", data, string_offset + 4 * i)[0]
        _, at = recovery.uleb(data, at)
        end = data.find(b"\0", at)
        if end < 0:
            raise ValueError("Unterminated DEX string")
        strings.append(data[at:end].decode("utf-8", errors="replace"))
    types = [strings[struct.unpack_from("<I", data, type_offset + 4 * i)[0]] for i in range(type_count)]
    if proto_offset + proto_count * 12 > len(data) or method_offset + method_count * 8 > len(data):
        raise ValueError("DEX ID table outside file")
    results = []
    for index, code_offset in sorted(offsets.items()):
        owner, proto, name = struct.unpack_from("<HHI", data, method_offset + 8 * index)
        if owner >= len(types) or proto >= proto_count or name >= len(strings):
            raise ValueError("Invalid DEX method ID")
        if types[owner] != inspector.TARGET:
            continue
        _, return_type, params_offset = struct.unpack_from("<III", data, proto_offset + 12 * proto)
        if return_type >= len(types):
            raise ValueError("Invalid DEX return type")
        params = []
        if params_offset:
            if params_offset + 4 > len(data):
                raise ValueError("DEX parameters outside file")
            count = struct.unpack_from("<I", data, params_offset)[0]
            if params_offset + 4 + 2 * count > len(data):
                raise ValueError("DEX parameter table outside file")
            for i in range(count):
                param = struct.unpack_from("<H", data, params_offset + 4 + 2 * i)[0]
                if param >= len(types):
                    raise ValueError("Invalid DEX parameter type")
                params.append(types[param])
        method = {"method_index": index, "name": strings[name],
                  "descriptor": "(" + "".join(params) + ")" + types[return_type],
                  "code_offset": code_offset, "instruction_bytes": 0}
        if code_offset:
            registers, incoming, outgoing, tries, debug, units = struct.unpack_from("<HHHHII", data, code_offset)
            instructions = data[code_offset + 16:code_offset + 16 + units * 2]
            method.update({"instruction_bytes": len(instructions),
                           "instruction_sha256": hashlib.sha256(instructions).hexdigest(),
                           "registers": registers, "incoming_registers": incoming,
                           "outgoing_registers": outgoing, "try_blocks": tries})
        results.append(method)
    return summary, results


def extract(analysis):
    out = analysis / "theme-recovery"
    sources = analysis / "business-jadx/sources"
    data = (analysis / "static-recovery/restored-classes.dex").read_bytes()
    summary, methods = target_methods(data)
    primary = sources / TARGET_FILE
    java = primary.read_text(encoding="utf-8")
    imports = re.findall(r"^import ([\w.$]+);", java, flags=re.M)
    copied = []
    selected = [(TARGET_FILE, "original Carplay view, all five styles")]
    selected.extend((f"defpackage/{name}.java", role) for name, role in COMPANIONS.items())
    for relative, role in selected:
        source = sources / relative
        destination = out / "study-sources" / relative
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(source, destination)
        copied.append({"source": "business-jadx/sources/" + relative,
                       "export": "theme-recovery/study-sources/" + relative,
                       "role": role, "sha256": hashlib.sha256(source.read_bytes()).hexdigest()})
    instruction_dir = out / "method-instructions"
    instruction_dir.mkdir(parents=True, exist_ok=True)
    for method in methods:
        if method["name"] in CRITICAL:
            start = method["code_offset"] + 16
            relative = f"method-instructions/{method['method_index']}-{method['name']}.insns.bin"
            (out / relative).write_bytes(data[start:start + method["instruction_bytes"]])
            method["instruction_export"] = relative
    unresolved = re.findall(r'throw new UnsupportedOperationException\("Method not decompiled: [^(]+\.([^(]+)\(', java)
    cfr_path = out / "cfr-android/com/xiaoba/launcher/screencast/ccx1va8aki6zfepw.java"
    cfr = cfr_path.read_text(encoding="utf-8") if cfr_path.exists() else ""
    cfr_summary = out / "cfr-android/summary.txt"
    cfr_warnings = cfr_summary.read_text(encoding="utf-8") if cfr_summary.exists() else ""
    report = {
        "target_class": inspector.TARGET,
        "selected_style": "EMBRACE",
        "selected_style_config": "embrace",
        "target_code_executed": False,
        "analysis_only": True,
        "application_modified": False,
        "standalone_buildable_verified": False,
        "apk_sha256": recovery.APK_SHA256,
        "restored_dex_sha256": hashlib.sha256(data).hexdigest(),
        "defined_classes": summary["class_count"],
        "dex_checksum_valid": summary["checksum_valid"],
        "dex_signature_valid": summary["signature_valid"],
        "target_defined_method_count": len(methods),
        "target_instruction_bytes": sum(m["instruction_bytes"] for m in methods),
        "target_methods": methods,
        "java_imports": imports,
        "java_unresolved_methods": unresolved,
        "cfr_arc_method_body_available": "public final void OIlI(" in cfr and "this.llIO(" in cfr,
        "cfr_warnings": cfr_warnings.splitlines(),
        "exported_sources": copied,
        "excluded_integrations": ["native loader", "license services", "vehicle output",
                                  "CarPlay protocol", "Amap transport", "network lyrics"],
    }
    (out / "theme-evidence.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({k: report[k] for k in [
        "selected_style", "target_defined_method_count", "target_instruction_bytes",
        "dex_checksum_valid", "dex_signature_valid", "java_unresolved_methods",
        "cfr_arc_method_body_available", "standalone_buildable_verified",
    ]}, indent=2))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("analysis", type=Path)
    args = parser.parse_args()
    extract(args.analysis.resolve())
