"""Simplify verified entry goto trampolines in an analysis-only DEX copy.

Only changes a leading goto chain which resolves to the instruction immediately
after that leading goto. No checks, class initializers, or application behavior
are removed. Neither the input DEX nor the APK is modified or executed.
"""

import argparse
import hashlib
import importlib.util
import json
import struct
import zlib
from pathlib import Path


spec = importlib.util.spec_from_file_location("recovery", Path(__file__).with_name("recover-xiaoba-static.py"))
recovery = importlib.util.module_from_spec(spec)
spec.loader.exec_module(recovery)


def goto_target(data, start, units, pc):
    if not 0 <= pc < units:
        raise ValueError("Goto target outside code item")
    word = struct.unpack_from("<H", data, start + 2 * pc)[0]
    op = word & 255
    if op == 0x28:
        width = 1
        delta = struct.unpack("<b", bytes([word >> 8]))[0]
    elif op in (0x29, 0x2a):
        width = 2 if op == 0x29 else 3
        if pc + width > units:
            raise ValueError("Truncated goto instruction")
        delta = struct.unpack_from("<h" if width == 2 else "<i", data, start + 2 * (pc + 1))[0]
    else:
        return None
    target = pc + delta
    if not 0 <= target < units:
        raise ValueError("Goto target outside code item")
    return width, target


def normalize(data):
    result = bytearray(data)
    changed = []
    for index, code_offset in recovery.dex_code_offsets(data).items():
        if not code_offset:
            continue
        start = code_offset + 16
        units = struct.unpack_from("<I", data, code_offset + 12)[0]
        entry = 0
        while entry < min(units, 8) and struct.unpack_from("<H", data, start + 2 * entry)[0] == 0:
            entry += 1
        first = goto_target(data, start, units, entry) if entry < units else None
        if first is None:
            continue
        width, pc = first
        fallthrough = entry + width
        seen = {entry}
        hops = 0
        while pc != fallthrough and pc not in seen and hops < 16:
            seen.add(pc)
            skipped = 0
            while pc < units and struct.unpack_from("<H", data, start + 2 * pc)[0] == 0 and skipped < 8:
                pc += 1
                skipped += 1
            if pc == fallthrough:
                break
            if pc >= units:
                break
            branch = goto_target(data, start, units, pc)
            if branch is None:
                break
            _, pc = branch
            hops += 1
        if pc == fallthrough:
            # Same register state at the first real instruction; size unchanged.
            result[start + 2 * entry:start + 2 * fallthrough] = bytes(2 * width)
            changed.append(index)
    result[12:32] = hashlib.sha1(result[32:]).digest()
    struct.pack_into("<I", result, 8, zlib.adler32(result[12:]) & 0xffffffff)
    return bytes(result), changed


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("dex", type=Path)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    if args.dex.resolve() == args.out.resolve():
        raise ValueError("Input must remain unchanged")
    original = args.dex.read_bytes()
    normalized, changed = normalize(original)
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_bytes(normalized)
    report = {
        "analysis_only": True, "target_code_executed": False,
        "transformation": "leading goto chain to fallthrough replaced with equal-sized nops",
        "input_sha256": hashlib.sha256(original).hexdigest(),
        "output_sha256": hashlib.sha256(normalized).hexdigest(),
        "normalized_method_count": len(changed),
        "method_indexes": changed,
    }
    args.out.with_suffix(".normalization.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(f"Analysis-only entry trampolines simplified: {len(changed)}")
