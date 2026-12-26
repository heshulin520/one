"""Bounded interface lifecycle audit of fixed APKs. Never executes target code."""

import argparse
import importlib.util
import json
import sys
from pathlib import Path


def load_script(name, filename):
    spec = importlib.util.spec_from_file_location(name, Path(__file__).with_name(filename))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


enhanced = load_script("depth_enhanced", "enhance-xiaoba-analysis.py")
audit = enhanced.audit
ASSISTANT_HASH = "18eaeef9200c17566eb7444e474b9d52e7525d71f663a493ec25b3a8d4c0e876"
LOG_HASH = "08c0523d8fee528fe358fd4d01afbdbc68603d2e48b04b86d858c5a2e876ff88"
FOCUS = {
    "nx3": {"<init>", "lIOl", "k", "l", "j", "m", "s", "f", "a", "lOlO",
            "IOOl", "v", "OllO", "IOlI", "lOlI", "IlIO", "OIl1",
            "getCurrentGearLeverString", "getCurrentActualGearString"},
    "uw3": {"invoke"},
    "cx3": {"run"},
    "lk2": {"run"},
    "ti": {"run"},
    "i4": {"IloI", "OIOl"},
    "zt0": {"lloO", "lOlI", "OIlI", "OOll", "llOI"},
    "ut0": {"invoke"},
    "d6": {"IlOl", "OIlI", "OlIl", "IllI", "llIO", "lIlI"},
    "a6": {"accept"},
    "b6": {"onServiceConnected", "onServiceDisconnected"},
    "c6": {"received", "receivedSync"},
    "ch2": {"llIO"},
    "hl0": {"<init>", "IllI"},
    "qk0": {"e", "F", "llOI", "lOOI"},
    "u42": {"OOll", "OlIl", "OIlI", "lloO"},
    "a70": {"IOoO", "lOol", "llIO", "oIl1"},
}
ASSISTANT_FILES = (
    "VehicleSensorProbe.java", "VehicleReferenceFrame.java", "ParkedReferenceSession.java",
    "NavigationJsonBridge.java", "NavigationProtocol.java", "ParkedProjectionOutput.java",
    "ProjectionPlacement.java", "NetEaseBridge.java",
)


def inventory_facts(log):
    vehicle = log.get("vehicle_interfaces", {})
    return {
        "system": {key: log.get("system", {}).get(key)
                   for key in ("model", "android_release", "sdk_int")},
        "vehicle_connected": vehicle.get("vehicle_connected"),
        "live_signals_read": vehicle.get("live_signals_read"),
        "integration_ready": vehicle.get("integration_ready"),
        "runtime_callback_samples": False,
        "metadata_is_not_current_assistant_permission": True,
    }


def validate_graphs(graphs, selected):
    expected = {(owner, name) for owner, names in FOCUS.items() for name in names}
    missing = sorted(expected - selected)
    if missing:
        raise ValueError(f"Missing method targets: {missing}")
    signatures = [graph["signature"] for graph in graphs]
    if len(set(signatures)) != len(signatures):
        raise ValueError("Duplicate method signature")


def compare_run(out):
    graphs = json.loads((out / "method-graphs.json").read_text(encoding="utf-8"))
    independent = json.loads(
        (out / "disassemble/independent-instructions.json").read_text(encoding="utf-8"))
    result = enhanced.compare(independent, graphs)
    audit.write_json(out / "independent-verification.json", result)
    if result["mismatched_methods"]:
        raise ValueError("Independent instruction parsing disagreed")
    names = (out / "classes.txt").read_text(encoding="utf-8").splitlines()
    coverage = {}
    for mode in ("simple", "diagnostic"):
        quality = audit.source_quality(out / mode / "sources")
        audit.write_json(out / f"{mode}-quality.json", quality)
        coverage[mode] = enhanced.source_coverage(quality, names)
    audit.write_json(out / "source-coverage.json", coverage)
    if any(row["missing_classes"] or row["unexpected_classes"] or row["duplicate_classes"]
           for row in coverage.values()):
        raise ValueError("Incomplete requested Java coverage")
    audit.write_json(out / "reflection-evidence.json", enhanced.reflection_evidence(graphs))
    print(json.dumps({
        "matched_methods": len(result["matched_methods"]),
        "mismatched_methods": len(result["mismatched_methods"]),
        "coverage": coverage,
        "semantic_equivalence_verified": False,
    }, ensure_ascii=True))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--workspace", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--compare-only", action="store_true")
    args = parser.parse_args()
    workspace, out = args.workspace.resolve(), args.out.resolve()
    parent = workspace / "apk-analysis/xiaoba-v3-0-10-25/interface-depth"
    if out.parent != parent:
        raise ValueError("Use a dedicated fresh interface-depth child directory")
    apk = workspace / "xiaoba-launcher-v3.0-10-25.apk"
    assistant = workspace / "delivery/unified-0.6.8/仪表助手_0.6.8.apk"
    raw = workspace / "apk-analysis/xiaoba-v3-0-10-25/static-recovery/restored-classes.dex"
    normalized = workspace / "apk-analysis/xiaoba-v3-0-10-25/theme-recovery/analysis-normalized.dex"
    log = workspace / "日志包/a_01.json (1)"
    for path, expected in ((apk, audit.APK_HASH), (assistant, ASSISTANT_HASH),
                           (raw, audit.DEX_HASHES[raw.name]), (log, LOG_HASH),
                           (normalized, "b40dd51f8446401a9d5e00946b45df76ecfea94703ea93f69855a2791485f1b9")):
        audit.require_hash(path, expected)
    if args.compare_only:
        compare_run(out)
        return
    if out.exists():
        raise ValueError("Preserve existing evidence; choose a new run")
    out.mkdir(parents=True)
    (out / "classes.txt").write_text(
        "\n".join("defpackage." + name for name in FOCUS) + "\n", encoding="utf-8")
    sys.path.insert(0, str(workspace / ".toolchain/python-re/androguard-audit"))
    from loguru import logger
    logger.remove()
    from androguard.core.dex import DEX
    from androguard.core.analysis.analysis import MethodAnalysis
    dex = DEX(raw.read_bytes())
    graphs, selected = [], set()
    for method in dex.get_encoded_methods():
        owner = method.get_class_name()[1:-1].replace("/", ".")
        if owner not in FOCUS or method.get_name() not in FOCUS[owner] or method.get_code() is None:
            continue
        selected.add((owner, method.get_name()))
        graphs.append(enhanced.method_graph(dex, method, MethodAnalysis))
    validate_graphs(graphs, selected)
    audit.write_json(out / "method-graphs.json", graphs)
    api = workspace / "InstrumentAssistant/embrace-study/src/main/java/dev/instrument/embracestudy"
    snapshot = [{"file": name, "sha256": audit.digest(api / name)} for name in ASSISTANT_FILES]
    audit.write_json(out / "assistant-source-hashes.json", snapshot)
    audit.write_json(out / "vehicle-metadata-facts.json", inventory_facts(
        json.loads(log.read_text(encoding="utf-8-sig"))))
    summary = {
        "apk_sha256": audit.digest(apk), "assistant_apk_sha256": audit.digest(assistant),
        "raw_dex_sha256": audit.digest(raw), "normalized_dex_sha256": audit.digest(normalized),
        "vehicle_metadata_sha256": audit.digest(log),
        "focused_classes": len(FOCUS), "method_name_targets": sum(map(len, FOCUS.values())),
        "method_graphs": len(graphs),
        "blocks": sum(len(g["blocks"]) for g in graphs),
        "normal_edges": sum(len(g["normal_edges"]) for g in graphs),
        "conservative_exception_edges": sum(len(g["exception_edges"]) for g in graphs),
        "target_executed": False, "vehicle_connected": False, "vehicle_writes_sent": 0,
        "authorization_bypass": False, "semantic_equivalence_verified": False,
        "scope": "interface initialization, polling, callbacks and lifecycle; no native or protected configuration",
    }
    audit.write_json(out / "summary.json", summary)
    print(json.dumps(summary, ensure_ascii=True))


if __name__ == "__main__":
    main()
