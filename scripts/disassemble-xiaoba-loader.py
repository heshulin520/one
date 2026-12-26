"""Disassemble the APK's ARM64 loader without loading or executing it.

Capstone is kept in .toolchain/python-re rather than the global environment.
Only executable sections and entry-point metadata are emitted, never data keys.
"""

import argparse
import importlib.util
import hashlib
import json
import struct
import sys
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / ".toolchain/python-re"))

from capstone import Cs, CS_ARCH_ARM64, CS_MODE_LITTLE_ENDIAN
spec = importlib.util.spec_from_file_location("theme_inspector", Path(__file__).with_name("inspect-xiaoba-theme.py"))
inspector = importlib.util.module_from_spec(spec)
spec.loader.exec_module(inspector)
elf_summary = inspector.elf_summary


LOADER = "assets/nlibs_x0/arm64/lib8aa959cad95990d4.so"


def decode_bitcode(data, report):
    from cryptography.hazmat.decrepit.ciphers.algorithms import ARC4
    from cryptography.hazmat.primitives.ciphers import Cipher

    expected = "6f462c65ff7a6300b13a77b404b227c021a68f29eef0af534ba20feed315ce02"
    if hashlib.sha256(data).hexdigest() != expected:
        raise ValueError("This decoder is limited to the inspected loader snapshot")
    symbol = next(s for s in report["defined_dynamic_symbols"] if s["name"] == "nxe4f9ea7c9a793efa")
    section = next(s for s in report["section_details"] if s["name"] == ".data")
    offset = section["offset"] + symbol["address"] - section["address"]
    if not section["offset"] <= offset <= section["offset"] + section["size"] - 16:
        raise ValueError("Key reference outside data section")
    bitcode = next(s for s in report["section_details"] if s["name"] == ".bitcode")
    decryptor = Cipher(ARC4(data[offset:offset + 16]), mode=None).decryptor()
    decoded = decryptor.update(data[bitcode["offset"]:bitcode["offset"] + bitcode["size"]]) + decryptor.finalize()
    engine = Cs(CS_ARCH_ARM64, CS_MODE_LITTLE_ENDIAN)
    instructions = list(engine.disasm(decoded, bitcode["address"]))
    if sum(i.size for i in instructions) != len(decoded):
        raise ValueError("Decoded bitcode is not a complete ARM64 instruction stream")
    return bitcode, decoded


def disassemble(apk, output, decode=False):
    with zipfile.ZipFile(apk) as archive:
        data = archive.read(LOADER)
    report = elf_summary(data)
    sections = {s["name"]: s for s in report["section_details"]}
    symbols = {s["address"]: s["name"] for s in report["defined_dynamic_symbols"]}
    shoff = struct.unpack_from("<Q", data, 40)[0]
    shnum = struct.unpack_from("<H", data, 60)[0]
    raw_sections = [struct.unpack_from("<IIQQQQIIQQ", data, shoff + i * 64) for i in range(shnum)]
    dynsym = next(s for s in raw_sections if s[1] == 11)
    strtab = raw_sections[dynsym[6]]

    def symbol_name(index):
        offset = struct.unpack_from("<I", data, dynsym[4] + index * 24)[0] + strtab[4]
        return data[offset:data.index(b"\0", offset)].decode("utf-8", errors="replace")

    plt = sections[".plt"]
    rela_plt = sections[".rela.plt"]
    for index, offset in enumerate(range(rela_plt["offset"], rela_plt["offset"] + rela_plt["size"], 24)):
        _, info, _ = struct.unpack_from("<QQq", data, offset)
        symbols[plt["address"] + 32 + index * 16] = symbol_name(info >> 32) + "@plt"
    init_array = sections[".init_array"]
    entries = []
    for section in raw_sections:
        if section[1] != 4:
            continue
        for offset in range(section[4], section[4] + section[5], 24):
            location, info, addend = struct.unpack_from("<QQq", data, offset)
            if init_array["address"] <= location < init_array["address"] + init_array["size"]:
                entries.append({"array_address": location, "function_address": addend, "relocation_type": info & 0xffffffff})
                symbols.setdefault(addend, "constructor")
    engine = Cs(CS_ARCH_ARM64, CS_MODE_LITTLE_ENDIAN)
    engine.skipdata = True
    decoded_region = decode_bitcode(data, report) if decode else None
    with output.open("w", encoding="utf-8") as stream:
        stream.write("# Static ARM64 disassembly; target code has not been executed.\n")
        stream.write(f"# Bitcode statically decoded: {decode}\n")
        stream.write("# Entry points: " + json.dumps(entries) + "\n")
        for name in [".text", ".bitcode", ".plt"]:
            if name == ".bitcode" and not decode:
                continue
            section = sections[name]
            body = decoded_region[1] if name == ".bitcode" else data[section["offset"]:section["offset"] + section["size"]]
            stream.write("\n# " + name + "\n")
            for instruction in engine.disasm(body, section["address"]):
                if instruction.address in symbols:
                    stream.write("\n# " + symbols[instruction.address] + "\n")
                target = None
                if instruction.mnemonic in ("bl", "b") and instruction.op_str.startswith("#"):
                    target = int(instruction.op_str[1:], 0)
                annotation = " ; " + symbols[target] if target in symbols else ""
                stream.write(f"{instruction.address:08x}: {instruction.mnemonic:8s} {instruction.op_str}{annotation}\n")
    print(json.dumps({"entry_points": entries, "defined_symbols": report["defined_dynamic_symbols"],
                      "output": str(output.resolve())}, indent=2))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--decode-bitcode", action="store_true")
    args = parser.parse_args()
    disassemble(args.apk, args.out, args.decode_bitcode)
