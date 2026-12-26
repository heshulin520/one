"""Read-only package inspection: DEX structure, payload signatures and ELF imports.

This never loads the target libraries or installs/runs the APK.
"""

import argparse
import collections
import hashlib
import io
import json
import math
import re
import struct
import zipfile
import zlib
from pathlib import Path


TARGET = "Lcom/xiaoba/launcher/screencast/ccx1va8aki6zfepw;"
INTERESTING = re.compile(
    r"carplay|embrace|screencast|ccx1va8aki6zfepw|dex|classloader|"
    r"cbde|rde|rt-libs|ci5e463e|cf1efd|JNI_OnLoad|RegisterNatives|"
    r"mmap|mprotect|dlopen|inflate|uncompress|decrypt|aes|rc4|code_cache",
    re.I,
)


def entropy(data):
    if not data:
        return 0
    counts = collections.Counter(data)
    return round(-sum((n / len(data)) * math.log2(n / len(data)) for n in counts.values()), 4)


def uleb(data, offset):
    value = 0
    for shift in range(0, 35, 7):
        if offset >= len(data):
            raise ValueError("Truncated ULEB128")
        byte = data[offset]
        offset += 1
        value |= (byte & 127) << shift
        if byte < 128:
            return value, offset
    raise ValueError("Invalid ULEB128")


def dex_summary(data):
    if len(data) < 112 or not re.match(rb"dex\n0[0-9]{2}\0", data[:8]):
        raise ValueError("Not a standard DEX")
    fields = struct.unpack_from("<20I", data, 32)
    (file_size, header_size, endian, link_size, link_off, map_off,
     strings_size, strings_off, types_size, types_off,
     protos_size, protos_off, fields_size, fields_off,
     methods_size, methods_off, classes_size, classes_off,
     data_size, data_off) = fields
    if header_size != 112 or endian != 0x12345678 or not 112 <= file_size <= len(data):
        raise ValueError("Unsupported or invalid DEX header")
    if data_off < header_size or data_off + data_size > file_size:
        raise ValueError("DEX data outside file")
    for offset, count, stride in [
        (strings_off, strings_size, 4), (types_off, types_size, 4),
        (classes_off, classes_size, 32),
    ]:
        if offset + count * stride > file_size:
            raise ValueError("DEX table outside file")
    strings = []
    for index in range(strings_size):
        offset = struct.unpack_from("<I", data, strings_off + 4 * index)[0]
        _, start = uleb(data[:file_size], offset)
        end = data.find(b"\0", start, file_size)
        if end < 0:
            raise ValueError("Unterminated DEX string")
        strings.append(data[start:end].decode("utf-8", errors="replace"))
    type_indexes = [struct.unpack_from("<I", data, types_off + 4 * i)[0] for i in range(types_size)]
    class_indexes = [struct.unpack_from("<I", data, classes_off + 32 * i)[0] for i in range(classes_size)]
    if any(i >= len(strings) for i in type_indexes) or any(i >= types_size for i in class_indexes):
        raise ValueError("DEX index outside table")
    types = [strings[i] for i in type_indexes]
    classes = [types[i] for i in class_indexes]
    data_end = data_off + data_size
    tail_size = int.from_bytes(data[-4:], "big")
    stock_tail_fits = 0 < tail_size <= len(data) - data_end - 4
    return {
        "magic": data[:8].hex(), "physical_size": len(data),
        "header_file_size": file_size, "trailing_bytes": len(data) - file_size,
        "link_size": link_size, "link_offset": link_off, "map_offset": map_off,
        "string_count": strings_size, "type_count": types_size,
        "method_count": methods_size, "class_count": classes_size,
        "classes": classes, "target_is_defined": TARGET in classes,
        "target_is_referenced": TARGET in types or TARGET in strings,
        "matched_strings": [s[:240] for s in strings if INTERESTING.search(s)][:200],
        "data_size": data_size, "data_offset": data_off,
        "declared_data_end": data_end,
        "after_declared_data": {
            "size": len(data) - data_end,
            "entropy": entropy(data[data_end:]),
            "sha256": hashlib.sha256(data[data_end:]).hexdigest(),
        },
        "stock_dpt_tail_probe": {
            "last_u32_be": tail_size, "fits_after_declared_data": stock_tail_fits,
            "zip_local_at_candidate": stock_tail_fits and data[-4-tail_size:-tail_size] == b"PK\x03\x04",
        },
        "checksum_valid": (zlib.adler32(data[12:file_size]) & 0xffffffff) == struct.unpack_from("<I", data, 8)[0],
        "signature_valid": hashlib.sha1(data[32:file_size]).digest() == data[12:32],
    }


def elf_summary(data):
    if len(data) < 64 or data[:6] != b"\x7fELF\x02\x01":
        raise ValueError("Not a little-endian ELF64")
    header = struct.unpack_from("<HHIQQQIHHHHHH", data, 16)
    machine, shoff, shentsize, shnum, shstrndx = header[1], header[5], header[10], header[11], header[12]
    if shentsize != 64 or shoff + shnum * shentsize > len(data) or shstrndx >= shnum:
        raise ValueError("Invalid ELF section table")
    sections = [struct.unpack_from("<IIQQQQIIQQ", data, shoff + i * 64) for i in range(shnum)]

    def section_bytes(section):
        offset, size = section[4], section[5]
        if section[1] == 8:
            return b""
        if offset + size > len(data):
            raise ValueError("ELF section outside file")
        return data[offset:offset + size]

    names = section_bytes(sections[shstrndx])

    def cstring(table, index):
        end = table.find(b"\0", index)
        if index >= len(table) or end < 0:
            raise ValueError("Invalid ELF string offset")
        return table[index:end].decode("utf-8", errors="replace")

    imports, exports, needed, symbols = [], [], [], []
    for section in sections:
        kind, link, stride = section[1], section[6], section[9]
        if kind not in (6, 11):
            continue
        if link >= len(sections):
            raise ValueError("Invalid ELF linked table")
        table = section_bytes(sections[link])
        body = section_bytes(section)
        if kind == 11:
            if stride != 24 or len(body) % stride:
                raise ValueError("Invalid ELF dynamic symbol size")
            for offset in range(0, len(body), stride):
                name, info, other, shndx, value, size = struct.unpack_from("<IBBHQQ", body, offset)
                if name:
                    symbol_name = cstring(table, name)
                    (imports if shndx == 0 else exports).append(symbol_name)
                    if shndx:
                        symbols.append({"name": symbol_name, "address": value, "size": size})
        else:
            if stride != 16 or len(body) % stride:
                raise ValueError("Invalid ELF dynamic table size")
            for offset in range(0, len(body), stride):
                tag, value = struct.unpack_from("<qQ", body, offset)
                if tag == 1:
                    needed.append(cstring(table, value))
    return {
        "machine": machine, "architecture": "aarch64" if machine == 183 else "unknown",
        "sections": [cstring(names, s[0]) for s in sections],
        "section_details": [
            {"name": cstring(names, s[0]), "type": s[1], "flags": s[2],
             "address": s[3], "offset": s[4], "size": s[5],
             "entropy": entropy(section_bytes(s))}
            for s in sections
        ],
        "defined_dynamic_symbols": symbols,
        "needed": needed, "imports": sorted(set(imports)), "exports": sorted(set(exports)),
    }


def binary_summary(data):
    signatures = {}
    for label, pattern in [
        ("dex", rb"dex\n0[0-9]{2}\0"), ("compact_dex", rb"cdex001\0"),
        ("zip_local", rb"PK\x03\x04"), ("zip_end", rb"PK\x05\x06"),
        ("elf", rb"\x7fELF"), ("xbl2", rb"XBL2"),
    ]:
        offsets = [m.start() for m in re.finditer(pattern, data)]
        signatures[label] = {"count": len(offsets), "offsets": offsets[:32]}
    return {
        "size": len(data), "sha256": hashlib.sha256(data).hexdigest(),
        "head_hex": data[:16].hex(), "tail_hex": data[-16:].hex(),
        "entropy": entropy(data), "signatures": signatures,
        "matched_ascii_strings": [
            match.group().decode("ascii")[:240]
            for match in re.finditer(rb"[\x20-\x7e]{5,}", data)
            if INTERESTING.search(match.group().decode("ascii"))
        ][:200],
    }


def inspect(apk):
    result = {"apk": str(apk), "target_class": TARGET, "files": {}, "theme_entries": []}
    with zipfile.ZipFile(apk) as archive:
        for entry in archive.infolist():
            name = entry.filename
            if re.search(r"carplay|embrace", name, re.I):
                result["theme_entries"].append({"path": name, "size": entry.file_size})
            selected = (
                name.endswith((".dex", ".so")) or name.startswith("assets/ci5e463e")
                or name.startswith("assets/cf1efd")
                or name == "assets/recipes_enc/common/carplay.json.xbl"
            )
            if not selected:
                continue
            if entry.file_size > 32 * 1024 * 1024:
                raise ValueError(f"Binary exceeds read limit: {name}")
            data = archive.read(entry)
            item = binary_summary(data)
            for label, parser, magic in [
                ("dex", dex_summary, b"dex\n"), ("elf", elf_summary, b"\x7fELF"),
            ]:
                if data.startswith(magic):
                    try:
                        item[label] = parser(data)
                    except (ValueError, IndexError, struct.error) as error:
                        item[label + "_error"] = str(error)
            # Listing an embedded ZIP is static inspection, not executing its contents.
            if item["signatures"]["zip_end"]["count"]:
                try:
                    with zipfile.ZipFile(io.BytesIO(data)) as nested:
                        item["embedded_zip_entries"] = [
                            {"path": e.filename, "size": e.file_size, "compressed": e.compress_size}
                            for e in nested.infolist()
                        ][:200]
                except (zipfile.BadZipFile, ValueError):
                    item["embedded_zip_status"] = "No readable ZIP directory"
            result["files"][name] = item
    return result


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    report = inspect(args.apk.resolve())
    args.out.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    for name, item in report["files"].items():
        dex = item.get("dex")
        print(f"{name}: {item['size']} bytes, entropy={item['entropy']}")
        if dex:
            print(f"  DEX classes={dex['class_count']}, trailing={dex['trailing_bytes']}, target={dex['target_is_defined']}")
        if item.get("embedded_zip_entries"):
            print(f"  Embedded ZIP entries: {len(item['embedded_zip_entries'])}")
    print(f"Static report: {args.out.resolve()}")
