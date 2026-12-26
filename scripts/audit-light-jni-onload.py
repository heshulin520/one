"""Bounded offline disassembly of liblight's exported JNI_OnLoad only."""

import argparse
import hashlib
import importlib.util
import json
import struct
import sys
import zipfile
from pathlib import Path

spec = importlib.util.spec_from_file_location(
    "light_recheck", Path(__file__).with_name("audit-xiaoba-recheck.py"))
recheck = importlib.util.module_from_spec(spec)
spec.loader.exec_module(recheck)
LIGHT_HASH = "4b6c5f014c08fb5c6949cfbd3773c7f30e7f3379c7bf3803ed18b56ee394ce1c"


def function_bytes(data, symbol):
    metadata = recheck.elf_metadata(data)
    if metadata["machine"] != 183:
        raise ValueError("Expected AArch64")
    address, size = symbol["virtual_address"], symbol["size"]
    if address % 4 or size % 4 or not 0 < size <= 4096:
        raise ValueError("Unaligned or oversized JNI_OnLoad")
    header = struct.unpack_from("<HHIQQQIHHHHHH", data, 16)
    matches = []
    for i in range(header[11]):
        section = struct.unpack("<IIQQQQIIQQ", recheck.checked_slice(data, header[5] + i * 64, 64))
        if section[1] != 8 and section[2] & 6 == 6 and section[3] <= address:
            relative = address - section[3]
            if relative + size <= section[5]:
                offset = section[4] + relative
                matches.append((offset, recheck.checked_slice(data, offset, size)))
    if len(matches) != 1:
        raise ValueError("Function must map to exactly one file-backed executable section")
    return matches[0]


def decode(code, address, engine):
    rows = []
    expected = address
    for instruction in engine.disasm(code, address):
        if instruction.address != expected or instruction.size != 4:
            raise ValueError("Non-contiguous AArch64 disassembly")
        rows.append({"virtual_address": instruction.address,
                     "function_byte_offset": instruction.address - address,
                     "mnemonic": instruction.mnemonic, "operands": instruction.op_str})
        expected += instruction.size
    if expected != address + len(code):
        raise ValueError("Incomplete AArch64 disassembly")
    return rows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--workspace", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    workspace, out = args.workspace.resolve(), args.out.resolve()
    if out.name != "jni-onload.json" or out.parent.parent != workspace / "apk-analysis/xiaoba-v3-0-10-25/recheck":
        raise ValueError("Use jni-onload.json in a dedicated evidence run")
    if out.exists() or not out.parent.is_dir():
        raise ValueError("Preserve old evidence")
    apk = workspace / "xiaoba-launcher-v3.0-10-25.apk"
    recheck.audit.require_hash(apk, recheck.audit.APK_HASH)
    with zipfile.ZipFile(apk) as archive:
        data = archive.read("lib/arm64-v8a/liblight.so")
    if hashlib.sha256(data).hexdigest() != LIGHT_HASH:
        raise ValueError("Native hash mismatch")
    symbols = [s for s in recheck.elf_metadata(data)["reviewed_exports"] if s["name"] == "JNI_OnLoad"]
    if len(symbols) != 1:
        raise ValueError("Expected one reviewed JNI_OnLoad")
    offset, code = function_bytes(data, symbols[0])
    sys.path.insert(0, str(workspace / ".toolchain/python-re"))
    import capstone
    if capstone.__version__ != "5.0.6":
        raise ValueError("Use the reviewed local Capstone 5.0.6")
    engine = capstone.Cs(capstone.CS_ARCH_ARM64, capstone.CS_MODE_LITTLE_ENDIAN)
    rows = decode(code, symbols[0]["virtual_address"], engine)
    recheck.audit.write_json(out, {
        "library_sha256": LIGHT_HASH, "tool": "Capstone", "tool_version": capstone.__version__,
        "scope": "JNI_OnLoad exported function, no strings, init credentials or target code execution",
        "function_file_offset": offset, "symbol": symbols[0], "instructions": rows,
        "runtime_registration_verified": False, "target_executed": False})
    print(json.dumps({"instructions": len(rows), "out": str(out)}))


if __name__ == "__main__":
    main()
