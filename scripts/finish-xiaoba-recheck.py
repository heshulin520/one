"""Package bounded recheck evidence, not proprietary recovered source or APKs."""

import argparse
import hashlib
import importlib.util
import io
import json
import shutil
import struct
import sys
import unittest
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

spec = importlib.util.spec_from_file_location(
    "finish_recheck", Path(__file__).with_name("audit-xiaoba-recheck.py"))
recheck = importlib.util.module_from_spec(spec)
spec.loader.exec_module(recheck)


def load(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def public_class_matches(data, address):
    expected = b"com/xlsyn/light/LightHandler\0"
    header = struct.unpack_from("<HHIQQQIHHHHHH", data, 16)
    for i in range(header[11]):
        section = struct.unpack("<IIQQQQIIQQ", recheck.checked_slice(data, header[5] + i * 64, 64))
        relative = address - section[3]
        if section[1] != 8 and section[2] & 2 and 0 <= relative <= section[5] - len(expected):
            return recheck.checked_slice(data, section[4] + relative, len(expected)) == expected
    return False


def jni_callsite(native, onload, data):
    library = next(l for l in native["libraries"] if l["path"] == "lib/arm64-v8a/liblight.so")
    candidates = library["static_registration_table_candidates"]
    table = 0x610D0
    if sorted(c["table_virtual_address"] for c in candidates) != list(range(table, table + 8 * 24, 24)):
        raise ValueError("Expected eight contiguous exact-signature JNI candidates")
    # This reviewed sequence is evidence for this hash only, not a general JNI resolver.
    expected = {
        844: ("adrp", "x1, #0x48000"), 848: ("add", "x1, x1, #0x998"),
        852: ("ldr", "x8, [x0]"), 856: ("ldr", "x8, [x8, #0x30]"),
        860: ("blr", "x8"), 864: ("mov", "x20, x0"),
        868: ("cbz", "x20, #0x2f188"), 872: ("ldr", "x0, [sp, #0x10]"),
        876: ("adrp", "x2, #0x61000"), 880: ("add", "x2, x2, #0xd0"),
        884: ("mov", "w3, #8"), 888: ("ldr", "x8, [x0]"),
        892: ("mov", "x1, x20"), 896: ("ldr", "x8, [x8, #0x6b8]"),
        900: ("blr", "x8"),
    }
    rows = {row["function_byte_offset"]: row for row in onload["instructions"]}
    for offset, (mnemonic, operands) in expected.items():
        if offset not in rows or (rows[offset]["mnemonic"], rows[offset]["operands"]) != (mnemonic, operands):
            raise ValueError("Reviewed JNI callsite changed")
    if not public_class_matches(data, 0x48998):
        raise ValueError("Referenced public LightHandler class name did not match")
    return {
        "library_sha256": library["sha256"], "evidence_level": "static_call_sequence",
        "public_class": "com/xlsyn/light/LightHandler", "class_string_virtual_address": 0x48998,
        "method_table_virtual_address": table, "method_count": 8,
        "jni_table_slot_byte_offset": 0x6B8, "jni_table_slot_index": 215,
        "jni_slot_interpretation": "RegisterNatives in standard JNI64 table",
        "instructions": [rows[offset] for offset in expected],
        "branch_reachability_on_device_verified": False, "runtime_registration_verified": False,
        "native_init_or_permission_verified": False,
    }


def tool_tests():
    suite = unittest.TestSuite()
    sys.path.insert(0, str(Path(__file__).parent))
    for pattern in ("test_xiaoba*.py", "test_interface_depth.py", "test_light_jni.py"):
        suite.addTests(unittest.defaultTestLoader.discover(str(Path(__file__).parent), pattern=pattern))
    stream = io.StringIO()
    result = unittest.TextTestRunner(stream=stream, verbosity=1).run(suite)
    record = {
        "tests": result.testsRun, "failures": len(result.failures), "errors": len(result.errors),
        "skipped": len(result.skipped), "successful": result.wasSuccessful(),
        "scope": "self-authored fixtures and offline analysis tool regressions",
    }
    if not result.wasSuccessful():
        raise ValueError(stream.getvalue())
    return record, stream.getvalue()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--workspace", type=Path, required=True)
    parser.add_argument("--main-run", type=Path, required=True)
    parser.add_argument("--native-run", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--package", type=Path, required=True)
    args = parser.parse_args()
    workspace = args.workspace.resolve()
    main_run, native_run, out, package = [p.resolve() for p in (
        args.main_run, args.native_run, args.out, args.package)]
    evidence_root = workspace / "apk-analysis/xiaoba-v3-0-10-25/recheck"
    if any(p.parent != evidence_root for p in (main_run, native_run, out)):
        raise ValueError("Evidence must stay within reviewed recheck root")
    if package.parent != workspace / "delivery" or out.exists() or package.exists():
        raise ValueError("Preserve old artifacts and use the delivery directory")
    apk = workspace / "xiaoba-launcher-v3.0-10-25.apk"
    assistant = workspace / "delivery/unified-0.6.9/\u4eea\u8868\u52a9\u624b_0.6.9.apk"
    recheck.audit.require_hash(apk, recheck.audit.APK_HASH)
    recheck.audit.require_hash(assistant, recheck.ASSISTANT_HASH)
    source_root = workspace / "InstrumentAssistant/embrace-study/src/main/java/dev/instrument/embracestudy"
    sources = load(main_run / "assistant-source-hashes.json")
    for source in sources["files"]:
        recheck.audit.require_hash(source_root / source["file"], source["sha256"])
    recheck.audit.require_hash(workspace / "InstrumentAssistant/embrace-study/build.gradle.kts",
                              sources["build_script_sha256"])
    verification = load(main_run / "independent-verification.json")
    if verification["mismatched_methods"] or len(verification["matched_methods"]) != 98:
        raise ValueError("Focused independent instruction verification incomplete")
    native, onload = load(native_run / "native-metadata.json"), load(native_run / "jni-onload.json")
    with zipfile.ZipFile(apk) as archive:
        data = archive.read("lib/arm64-v8a/liblight.so")
    if hashlib.sha256(data).hexdigest() != onload["library_sha256"]:
        raise ValueError("Onload evidence hash mismatch")
    callsite = jni_callsite(native, onload, data)
    tests, test_log = tool_tests()
    host = {"tests": 0, "failures": 0, "errors": 0, "skipped": 0, "suites": 0}
    results = workspace / "InstrumentAssistant/embrace-study/build/test-results/testDebugUnitTest"
    xmls = sorted(results.glob("TEST-*.xml"))
    for path in xmls:
        root = ET.parse(path).getroot()
        host["suites"] += 1
        for key in ("tests", "failures", "errors", "skipped"):
            host[key] += int(root.attrib.get(key, 0))
    if host["tests"] != 209 or any(host[k] for k in ("failures", "errors", "skipped")):
        raise ValueError("Current host results must be 209 complete passing tests")
    lint_path = workspace / "InstrumentAssistant/embrace-study/build/reports/lint-results-debug.xml"
    lint = [{"id": issue.attrib["id"], "severity": issue.attrib["severity"]}
            for issue in ET.parse(lint_path).getroot().findall("issue")]
    if any(row["severity"] in ("Error", "Fatal") for row in lint):
        raise ValueError("Lint contains errors")
    out.mkdir()
    recheck.audit.write_json(out / "jni-callsite.json", callsite)
    recheck.audit.write_json(out / "test-verification.json", {
        "analysis_tools": tests, "assistant_host_tests": host, "lint": lint,
        "forced_rerun_command_succeeded": True,
        "initial_host_attempt": "failed_before_tests_due_to_space_containing_inherited_native_search_path",
        "retry_environment": "local JDK17 plus Windows-only PATH, current process only",
        "emulator_used_this_run": False, "vehicle_connected_this_run": False,
        "new_apk_built_this_run": False, "delivery_apk_unchanged": True,
        "source_to_delivery_reproducibility_verified": False})
    (out / "tool-tests.log").write_text(test_log, encoding="utf-8")
    graph_names = {
        "Lhl0;->IllI()V", "Lhl0;->setContentSuppressed(Z)V",
        "Lnx3;->lOlI(F)F", "Lnx3;->IllI(F Z)Z", "Lqk0;->Q(Landroid/view/View;)V",
        "Lqk0;->llOI(F)V", "Lqk0;->Y(Landroid/view/View;)V", "Lqk0;->D0([I [I [I)V",
        "Lqk0;->H0(I I I)V", "Lzr2;->OIlI()V", "Lzr2;->IloO()V",
        "Lx42;->IlOl(Lw42;)V", "Lx42;->setEnabled(Z)V", "Lx42;->setPublishingEnabled(Z)V",
        "Lpr;->IOIO(Ljava/util/ArrayList; Lorg/json/JSONObject;)V",
    }
    wanted = {s.replace(" ", "") for s in graph_names}
    links = []
    for graph in load(main_run / "method-graphs.json"):
        if graph["signature"].replace(" ", "") not in wanted:
            continue
        instructions = [row for block in graph["blocks"] for row in block["instructions"]
                        if "target" in row or "field" in row or "literal" in row]
        # Numeric constants, public method/field references only; no raw arbitrary strings.
        links.append({"signature": graph["signature"], "instructions": instructions})
    if len(links) != len(wanted):
        raise ValueError("Focused link evidence missing")
    recheck.audit.write_json(out / "interface-links.json", {
        "methods": links, "byte_offsets_relative_to_method": True, "runtime_connections_verified": False})
    copied = [
        main_run / "summary.json", main_run / "independent-verification.json",
        main_run / "source-coverage.json", main_run / "simple-quality.json",
        main_run / "diagnostic-quality.json", main_run / "assistant-source-hashes.json",
        main_run / "vehicle-metadata-facts.json", native_run / "native-metadata.json",
        workspace / "\u6df1\u5ea6\u590d\u6838.md",
    ]
    for path in copied:
        shutil.copyfile(path, out / path.name)
    test_out = out / "host-test-results"
    test_out.mkdir()
    for path in xmls:
        shutil.copyfile(path, test_out / path.name)
    shutil.copyfile(lint_path, out / lint_path.name)
    files = sorted(p for p in out.rglob("*") if p.is_file())
    hashes = {str(p.relative_to(out)).replace("\\", "/"): recheck.audit.digest(p) for p in files}
    recheck.audit.write_json(out / "manifest.json", {"files": hashes,
        "contains_apks": False, "contains_proprietary_recovered_source": False,
        "contains_activation_material": False})
    with zipfile.ZipFile(package, "x", compression=zipfile.ZIP_DEFLATED) as archive:
        for path in sorted(p for p in out.rglob("*") if p.is_file()):
            archive.write(path, str(path.relative_to(out)))
    with zipfile.ZipFile(package) as archive:
        if archive.testzip() is not None:
            raise ValueError("Packaged evidence CRC check failed")
        for name, expected_hash in hashes.items():
            if hashlib.sha256(archive.read(name)).hexdigest() != expected_hash:
                raise ValueError("Packaged evidence changed")
            if name.endswith(".json"):
                json.loads(archive.read(name))
    print(json.dumps({"package": str(package), "sha256": recheck.audit.digest(package),
                      "analysis_tool_tests": tests, "host_tests": host,
                      "static_jni_methods": callsite["method_count"]}))


if __name__ == "__main__":
    main()
