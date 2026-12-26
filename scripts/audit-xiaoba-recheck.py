"""Read-only, hash-bound interface recheck against assistant 0.6.9."""

import argparse
import copy
import json
import re
import struct
import sys
import zipfile
from pathlib import Path

import importlib.util

spec = importlib.util.spec_from_file_location(
    "recheck_depth", Path(__file__).with_name("audit-interface-depth.py"))
depth = importlib.util.module_from_spec(spec)
spec.loader.exec_module(depth)
enhanced, audit = depth.enhanced, depth.audit
ASSISTANT_HASH = "2fa1f0d0c73c0d4e4d2f23488e140d296882355c3ef9b14f18fee89b77d19420"
NORMALIZED_HASH = "b40dd51f8446401a9d5e00946b45df76ecfea94703ea93f69855a2791485f1b9"
FOCUS = copy.deepcopy(depth.FOCUS)
FOCUS["nx3"] |= {"lOlI", "IllI", "OIl1", "IlIO", "r", "lOOI"}
FOCUS["qk0"] |= {"D0", "H0", "Y", "Z", "Q", "llIO", "llOI", "c"}
FOCUS["hl0"] |= {"setContentSuppressed", "show", "dismiss", "onStart", "onStop"}
FOCUS["aj0"] = {"getDisplay", "getDisplayIdByAndroidVersion", "IllI"}
FOCUS["zr2"] = {"IOoO", "IloO", "OIlI", "llIO"}
FOCUS["mr2"] = {"IllI", "lIlI", "llIO", "IOoO"}
FOCUS["nr2"] = {"IllI", "lIlI", "IlOl"}
FOCUS["pr"] = {"IllI", "IlOl", "IOIO", "OOll", "lIlI", "OlIl", "lOlO"}
FOCUS["x42"] = {"IlOl", "lIlI", "setEnabled", "setPublishingEnabled"}
FOCUS["w42"] = {"<init>"}
ASSISTANT_FILES = depth.ASSISTANT_FILES + (
    "ConnectionRecovery.java", "ConnectionTrace.java", "NavigationMessageProbe.java",
    "StudyView.java", "FuelConsumption.java",
)


def checked_slice(data, offset, length):
    if offset < 0 or length < 0 or offset > len(data) or length > len(data) - offset:
        raise ValueError("ELF range outside file")
    return data[offset:offset + length]


def cstring(table, offset):
    if not 0 <= offset < len(table):
        raise ValueError("Invalid ELF string offset")
    end = table.find(b"\0", offset)
    if end < 0 or end - offset > 4096:
        raise ValueError("Invalid or oversized ELF metadata string")
    return table[offset:end].decode("utf-8", errors="replace")


def elf_metadata(data):
    """Only ELF headers, dynamic dependencies and public LightHandler symbols."""
    if len(data) < 64 or data[:7] != b"\x7fELF\x02\x01\x01":
        raise ValueError("Expected ELF64 little-endian version 1")
    header = struct.unpack_from("<HHIQQQIHHHHHH", data, 16)
    machine, section_offset, section_size, count = header[1], header[5], header[10], header[11]
    if section_size != 64 or not 0 < count <= 8192:
        raise ValueError("Unsupported or missing ELF section table")
    checked_slice(data, section_offset, section_size * count)
    sections = [struct.unpack("<IIQQQQIIQQ",
                checked_slice(data, section_offset + i * section_size, 64))
                for i in range(count)]
    needed, symbols = [], []
    for section in sections:
        _, kind, _, _, offset, size, link, _, _, entsize = section
        if kind not in (6, 11):
            continue
        if link >= count:
            raise ValueError("Invalid linked string table")
        strings = checked_slice(data, sections[link][4], sections[link][5])
        expected = 16 if kind == 6 else 24
        if entsize != expected or size % expected:
            raise ValueError("Invalid ELF table entry size")
        table = checked_slice(data, offset, size)
        for start in range(0, len(table), expected):
            if kind == 6:
                tag, value = struct.unpack_from("<qQ", table, start)
                if tag == 0:
                    break
                if tag == 1:
                    needed.append(cstring(strings, value))
            else:
                name_offset, info, visibility, index, address, length = struct.unpack_from(
                    "<IBBHQQ", table, start)
                if not name_offset or not index or info >> 4 not in (1, 2) or visibility & 3 not in (0, 3):
                    continue
                name = cstring(strings, name_offset)
                if name == "JNI_OnLoad" or name.startswith("Java_com_xlsyn_light_LightHandler_"):
                    symbols.append({"name": name, "virtual_address": address, "size": length})
    return {"elf_class": 64, "endianness": "little", "machine": machine,
            "needed_libraries": sorted(set(needed)), "reviewed_exports": symbols,
            "dynamic_registration_resolved": False, "code_executed": False}


def registration_candidates(data, declarations):
    """Match exact public JNI names/signatures to relocated triples, not registration."""
    elf_metadata(data)
    header = struct.unpack_from("<HHIQQQIHHHHHH", data, 16)
    if header[1] != 183:
        raise ValueError("JNI relocation audit only supports AArch64")
    sections = [struct.unpack("<IIQQQQIIQQ", checked_slice(data, header[5] + i * 64, 64))
                for i in range(header[11])]
    allocated = [s for s in sections if s[2] & 2 and s[1] != 8 and s[5]]
    for section in allocated:
        checked_slice(data, section[4], section[5])

    def file_offset(address, size):
        for section in allocated:
            if section[3] <= address and size <= section[5] - (address - section[3]):
                return section[4] + address - section[3]
        return None

    relocations = {}
    for section in sections:
        if section[1] != 4:
            continue
        if section[9] != 24 or section[5] % 24:
            raise ValueError("Invalid RELA entries")
        table = checked_slice(data, section[4], section[5])
        for start in range(0, len(table), 24):
            slot, info, addend = struct.unpack_from("<QQq", table, start)
            if slot in relocations:
                raise ValueError("Ambiguous duplicate relocation slot")
            if info & 0xFFFFFFFF == 1027 and addend >= 0:  # R_AARCH64_RELATIVE
                relocations[slot] = addend
            else:
                # Unresolved relocation slots must not fall back to raw file words.
                relocations[slot] = None

    def pointer(address):
        if address in relocations:
            return relocations[address]
        offset = file_offset(address, 8)
        return struct.unpack("<Q", checked_slice(data, offset, 8))[0] if offset is not None else None

    def locations(text):
        needle = text.encode("utf-8") + b"\0"
        addresses = set()
        for section in allocated:
            contents = checked_slice(data, section[4], section[5])
            start = 0
            while (hit := contents.find(needle, start)) >= 0:
                if hit == 0 or contents[hit - 1] == 0:
                    addresses.add(section[3] + hit)
                start = hit + 1
        return addresses

    candidates = []
    for declaration in declarations:
        tail = declaration["signature"].split("->", 1)[1]
        name, descriptor = tail.split("(", 1)
        name_addresses, signature_addresses = locations(name), locations("(" + descriptor)
        slots = {slot for slot, value in relocations.items() if value in name_addresses}
        for section in allocated:
            if section[2] & 4:  # Do not interpret executable bytes as method tables.
                continue
            contents = checked_slice(data, section[4], section[5])
            for start in range(0, len(contents) - 7, 8):
                slot = section[3] + start
                if slot not in relocations and struct.unpack_from("<Q", contents, start)[0] in name_addresses:
                    slots.add(slot)
        for slot in sorted(slots):
            if not any(not s[2] & 4 and s[3] <= slot
                       and slot + 24 <= s[3] + s[5] for s in allocated):
                continue
            if pointer(slot + 8) not in signature_addresses:
                continue
            function = pointer(slot + 16)
            if function is None or not any(s[2] & 4 and s[3] <= function < s[3] + s[5] for s in allocated):
                continue
            table_offset, function_offset = file_offset(slot, 24), file_offset(function, 4)
            if table_offset is None or function_offset is None:
                continue
            candidates.append({"signature": declaration["signature"], "table_virtual_address": slot,
                               "table_file_offset": table_offset, "function_virtual_address": function,
                               "function_file_offset": function_offset,
                               "pointer_resolution": "AArch64 RELATIVE relocation or unrelocated absolute word",
                               "registration_or_invocation_verified": False})
    return candidates


def jni_escape(value):
    output = []
    for char in value:
        if char.isascii() and char.isalnum():
            output.append(char)
        elif char == "/":
            output.append("_")
        elif char == "_":
            output.append("_1")
        elif char == ";":
            output.append("_2")
        elif char == "[":
            output.append("_3")
        else:
            for i in range(0, len(encoded := char.encode("utf-16-be")), 2):
                output.append("_0" + encoded[i:i + 2].hex())
    return "".join(output)


def native_inventory(apk, dex):
    declarations = []
    for method in dex.get_encoded_methods():
        if method.get_class_name() == "Lcom/xlsyn/light/LightHandler;" and method.get_access_flags() & 0x100:
            declarations.append({"signature": audit.method_signature(method).replace(" ", ""),
                                 "candidate_exports": [], "runtime_binding_verified": False})
    libraries = []
    with zipfile.ZipFile(apk) as archive:
        for entry in archive.infolist():
            if re.fullmatch(r"lib/[^/]+/[^/]+\.so", entry.filename):
                if entry.file_size > 64_000_000:
                    raise ValueError("Unexpected native size")
                data = archive.read(entry)
                import hashlib
                libraries.append({"path": entry.filename, "sha256": hashlib.sha256(data).hexdigest(),
                                  **elf_metadata(data)})
                if entry.filename == "lib/arm64-v8a/liblight.so":
                    libraries[-1]["static_registration_table_candidates"] = registration_candidates(data, declarations)
    for declaration in declarations:
        name, descriptor_tail = declaration["signature"].split("->", 1)[1].split("(", 1)
        short = "Java_" + jni_escape("com/xlsyn/light/LightHandler") + "_" + jni_escape(name)
        descriptor = "(" + descriptor_tail
        long = short + "__" + jni_escape(descriptor.split(")", 1)[0][1:])
        matches = [{"library": library["path"], **export}
                   for library in libraries for export in library["reviewed_exports"]
                   if export["name"] in (short, long)]
        declaration["candidate_exports"] = matches
    return {"libraries": libraries, "light_handler_native_declarations": declarations,
            "scope": "ELF metadata, public LightHandler names and relocated JNI table candidates, not native semantics",
            "unknown_or_unmatched_is_not_absent": True, "loaded_libraries_verified": False}


def validate_graphs(graphs, selected):
    expected = {(owner, name) for owner, names in FOCUS.items() for name in names}
    missing = sorted(expected - selected)
    if missing:
        raise ValueError(f"Missing reviewed method names: {missing}")
    signatures = [row["signature"] for row in graphs]
    if len(signatures) != len(set(signatures)):
        raise ValueError("Duplicate method signature")


def snapshot_sources(workspace, out):
    root = workspace / "InstrumentAssistant/embrace-study/src/main/java/dev/instrument/embracestudy"
    target = out / "assistant-source"
    target.mkdir()
    files = []
    for name in ASSISTANT_FILES:
        data = (root / name).read_bytes()
        (target / name).write_bytes(data)
        files.append({"file": name, "sha256": audit.digest(root / name)})
    build = workspace / "InstrumentAssistant/embrace-study/build.gradle.kts"
    (target / "build.gradle.kts").write_bytes(build.read_bytes())
    return {"files": files, "build_script_sha256": audit.digest(build),
            "source_to_delivery_reproducibility_verified": False}


def compare_run(out):
    graphs = json.loads((out / "method-graphs.json").read_text(encoding="utf-8"))
    independent = json.loads((out / "disassemble/independent-instructions.json").read_text(encoding="utf-8"))
    verification = enhanced.compare(independent, graphs)
    audit.write_json(out / "independent-verification.json", verification)
    if verification["mismatched_methods"]:
        raise ValueError("Independent parsers disagree")
    names = (out / "classes.txt").read_text(encoding="utf-8").splitlines()
    coverage = {}
    for mode in ("simple", "diagnostic"):
        quality = audit.source_quality(out / mode / "sources")
        audit.write_json(out / f"{mode}-quality.json", quality)
        coverage[mode] = enhanced.source_coverage(quality, names)
    audit.write_json(out / "source-coverage.json", coverage)
    if any(row["missing_classes"] or row["unexpected_classes"] or row["duplicate_classes"]
           for row in coverage.values()):
        raise ValueError("Requested Java coverage incomplete")
    audit.write_json(out / "reflection-evidence.json", enhanced.reflection_evidence(graphs))
    print(json.dumps({"matched_methods": len(verification["matched_methods"]),
                      "mismatched_methods": len(verification["mismatched_methods"]),
                      "coverage": coverage, "semantic_equivalence_verified": False}))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--workspace", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--compare-only", action="store_true")
    parser.add_argument("--native-only", action="store_true")
    args = parser.parse_args()
    workspace, out = args.workspace.resolve(), args.out.resolve()
    if out.parent != workspace / "apk-analysis/xiaoba-v3-0-10-25/recheck":
        raise ValueError("Use a dedicated recheck child directory")
    apk = workspace / "xiaoba-launcher-v3.0-10-25.apk"
    assistant = workspace / "delivery/unified-0.6.9/仪表助手_0.6.9.apk"
    raw = workspace / "apk-analysis/xiaoba-v3-0-10-25/static-recovery/restored-classes.dex"
    normalized = workspace / "apk-analysis/xiaoba-v3-0-10-25/theme-recovery/analysis-normalized.dex"
    log = workspace / "日志包/a_01.json (1)"
    for path, expected in ((apk, audit.APK_HASH), (assistant, ASSISTANT_HASH),
                           (raw, audit.DEX_HASHES[raw.name]), (normalized, NORMALIZED_HASH),
                           (log, depth.LOG_HASH)):
        audit.require_hash(path, expected)
    if args.compare_only:
        compare_run(out)
        return
    if out.exists():
        raise ValueError("Preserve existing evidence")
    out.mkdir(parents=True)
    if args.native_only:
        sys.path.insert(0, str(workspace / ".toolchain/python-re/androguard-audit"))
        from loguru import logger
        logger.remove()
        from androguard.core.dex import DEX
        audit.write_json(out / "native-metadata.json", native_inventory(apk, DEX(raw.read_bytes())))
        audit.write_json(out / "summary.json", {
            "apk_sha256": audit.digest(apk), "raw_dex_sha256": audit.digest(raw),
            "native_only": True, "target_executed": False, "runtime_binding_verified": False})
        print(json.dumps({"native_metadata_out": str(out)}))
        return
    (out / "classes.txt").write_text("\n".join("defpackage." + owner for owner in FOCUS) + "\n",
                                    encoding="utf-8")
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
    audit.write_json(out / "method-graphs.json", graphs)
    try:
        validate_graphs(graphs, selected)
    except ValueError as problem:
        audit.write_json(out / "analysis-errors.json", {"status": "incomplete", "error": str(problem)})
        raise
    audit.write_json(out / "analysis-errors.json", {"status": "complete", "errors": []})
    audit.write_json(out / "native-metadata.json", native_inventory(apk, dex))
    audit.write_json(out / "assistant-source-hashes.json", snapshot_sources(workspace, out))
    audit.write_json(out / "vehicle-metadata-facts.json", depth.inventory_facts(
        json.loads(log.read_text(encoding="utf-8-sig"))))
    # Direct invokes are evidence locations, not reflection/dynamic-dispatch resolution.
    calls = [{"source": graph["signature"], "byte_offset": row["offset"], "target": row["target"]}
             for graph in graphs for block in graph["blocks"] for row in block["instructions"]
             if row.get("target")]
    audit.write_json(out / "direct-calls.json", calls)
    audit.write_json(out / "summary.json", {
        "apk_sha256": audit.digest(apk), "assistant_apk_sha256": audit.digest(assistant),
        "assistant_version": "0.6.9-recovery", "raw_dex_sha256": audit.digest(raw),
        "normalized_dex_sha256": audit.digest(normalized), "vehicle_metadata_sha256": audit.digest(log),
        "focused_classes": len(FOCUS), "method_graphs": len(graphs), "direct_invoke_sites": len(calls),
        "blocks": sum(len(g["blocks"]) for g in graphs),
        "target_executed": False, "vehicle_connected": False, "vehicle_writes_sent": 0,
        "authorization_bypass": False, "semantic_equivalence_verified": False,
        "scope": "projection lifecycle, sensor display path, navigation sources, public native metadata"})
    print(json.dumps({"classes": len(FOCUS), "method_graphs": len(graphs), "out": str(out)}))


if __name__ == "__main__":
    main()
