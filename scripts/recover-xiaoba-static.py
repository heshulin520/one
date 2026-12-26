"""Static recovery for the exact user-supplied APK snapshot.

Reproduces observed data transformations; never loads native target code,
installs the app, changes checks, or contacts its services. Key material is
kept in memory and excluded from reports.
"""

import argparse
import hashlib
import hmac
import io
import json
import re
import struct
import zipfile
import zlib
from pathlib import Path

from cryptography.hazmat.primitives.ciphers.aead import AESGCM


APK_SHA256 = "098d0e34df96bc0e8eef5ed402698811cbcc4dce60f860c54e3d323e10b9ffab"
LOADER = "assets/nlibs_x0/arm64/lib8aa959cad95990d4.so"
PACKAGE = b"com.xiaoba.launcher"


def xor_bytes(left, right):
    if len(left) != len(right):
        raise ValueError("Mismatched XOR operand sizes")
    return bytes(a ^ b for a, b in zip(left, right))


def cstring(data):
    return data.split(b"\0", 1)[0]


def hmac256(key, message):
    return hmac.new(key, message, hashlib.sha256).digest()


def derive_keys(loader):
    # Virtual addresses in .rodata match file offsets in this snapshot.
    # Observed at 0x39e10/0x3b884 and 0x39e60/0x39bd0.
    seed = cstring(xor_bytes(loader[0x16a40:0x16a50], loader[0x168f0:0x16900]))
    domain = cstring(xor_bytes(loader[0x16cc8:0x16cd0], loader[0x16d08:0x16d10])
                     + xor_bytes(b"\xf8\xef", b"\xc9\xef"))
    random_key = loader[786369:786385]
    root_key = xor_bytes(random_key, hmac256(seed, domain)[:16])
    # Observed at 0xb3644/0x3c178; no search or guessed version keys.
    build = cstring(xor_bytes(loader[0x1bd85:0x1bd95], loader[0x16700:0x16710]))
    config_key = hmac256(root_key, PACKAGE + b"_" + build)
    return root_key, config_key


def decrypt_gcm(key, blob):
    if len(blob) < 29:
        raise ValueError("GCM envelope too short")
    # 0x4d12c: nonce[12], ciphertext, authentication tag[16], no AAD.
    return AESGCM(key).decrypt(blob[:12], blob[12:], None)


def envelope_literals(loader):
    # AY string initializers and XOR masks observed in 0x4d684..0x4e1a4.
    seed = cstring(xor_bytes(loader[0x16870:0x16880], loader[0x16910:0x16920]))
    length_label = cstring(xor_bytes(loader[0x16bc8:0x16bd0], loader[0x16cf8:0x16d00])
                          + xor_bytes(bytes.fromhex("16f4a0deb5"), bytes.fromhex("7b95d3b5b5")))
    magic_label = cstring(xor_bytes(loader[0x16bd8:0x16be0], loader[0x16b80:0x16b88])
                         + xor_bytes(bytes.fromhex("ce27b539"), bytes.fromhex("e3518739")))
    directory_label = cstring(xor_bytes(loader[0x16c80:0x16c88], loader[0x16cd8:0x16ce0])
                             + xor_bytes(bytes.fromhex("77a9b1"), bytes.fromhex("45d5b1")))
    body_label = cstring(xor_bytes(loader[0x16cb0:0x16cb8], loader[0x16b40:0x16b48])
                        + xor_bytes(bytes.fromhex("690b65"), bytes.fromhex("5b7765")))
    return hmac256(seed, length_label)[:4], hmac256(seed, magic_label)[:8], directory_label, body_label


def recover_dex_archive(loader, root_key, signature_context, combined):
    mask, magic, directory_label, body_label = envelope_literals(loader)
    directory_size = int.from_bytes(xor_bytes(combined[-4:], mask), "big")
    if not 29 <= directory_size <= 972 or directory_size + 4 >= len(combined):
        raise ValueError("Invalid protected directory size")
    prefix_size = len(combined) - directory_size - 4
    directory_key = hmac256(root_key, directory_label + signature_context)
    body_key = hmac256(root_key, body_label + signature_context)
    directory = decrypt_gcm(directory_key, combined[prefix_size:-4])
    if len(directory) < 48 or directory[:8] != magic:
        raise ValueError("Invalid protected directory magic")
    version, count, total = struct.unpack_from("<HHI", directory, 8)
    if version != 2 or not 1 <= count <= 64 or len(directory) != 48 + 14 * count or total > 64 * 1024 * 1024:
        raise ValueError("Unsupported protected directory")
    records = {}
    ranges = []
    for i in range(count):
        index, offset, length, plain_size = struct.unpack_from("<HIII", directory, 48 + 14 * i)
        if index >= count or index in records or plain_size == 0 or length != plain_size + 28:
            raise ValueError("Invalid chunk record")
        if offset + length > prefix_size or plain_size > total:
            raise ValueError("Chunk outside protected body")
        ranges.append((offset, offset + length))
        records[index] = (length, offset, plain_size)
    ordered = sorted(ranges)
    if any(left[1] > right[0] for left, right in zip(ordered, ordered[1:])):
        raise ValueError("Overlapping chunks")
    if sum(r[2] for r in records.values()) != total:
        raise ValueError("Chunk size total mismatch")
    result = bytearray()
    for index in range(count):
        length, offset, plain_size = records[index]
        piece = decrypt_gcm(body_key, combined[offset:offset + length])
        if len(piece) != plain_size:
            raise ValueError("Decoded chunk size mismatch")
        result.extend(piece)
    if hashlib.sha256(result).digest() != directory[16:48]:
        raise ValueError("Decoded archive digest mismatch")
    return bytes(result), count


def rc4(key, data):
    if not 1 <= len(key) <= 256:
        raise ValueError("Invalid RC4 key length")
    state = list(range(256))
    j = 0
    for i in range(256):
        j = (j + state[i] + key[i % len(key)]) & 255
        state[i], state[j] = state[j], state[i]
    i = j = 0
    result = bytearray(len(data))
    for offset, byte in enumerate(data):
        i = (i + 1) & 255
        j = (j + state[i]) & 255
        state[i], state[j] = state[j], state[i]
        result[offset] = byte ^ state[(state[i] + state[j]) & 255]
    return bytes(result)


def parse_method_records(data):
    # Native readers 0x4e914..0x4e984 and section loop 0xb3194..0xb3314.
    if not 4 <= len(data) <= 32 * 1024 * 1024:
        raise ValueError("Invalid method records size")
    version, count = struct.unpack_from("<HH", data)
    if version != 2 or not 1 <= count <= 64 or len(data) < 4 + 4 * count:
        raise ValueError("Unsupported method records header")
    offsets = struct.unpack_from("<" + "I" * count, data, 4)
    if offsets[0] != 4 + 4 * count or list(offsets) != sorted(set(offsets)):
        raise ValueError("Invalid method section offsets")
    sections = []
    for section, start in enumerate(offsets):
        end = offsets[section + 1] if section + 1 < count else len(data)
        if start + 2 > end or end > len(data):
            raise ValueError("Method section outside records")
        method_count = struct.unpack_from("<H", data, start)[0]
        cursor = start + 2
        methods = {}
        for _ in range(method_count):
            if cursor + 8 > end:
                raise ValueError("Truncated method record")
            index, size = struct.unpack_from("<II", data, cursor)
            cursor += 8
            if index > 65535 or index in methods or size == 0 or size % 2:
                raise ValueError("Invalid method record")
            if cursor + size > end:
                raise ValueError("Method instructions outside section")
            methods[index] = data[cursor:cursor + size]
            cursor += size
        if cursor != end:
            raise ValueError("Unexpected method section trailer")
        sections.append(methods)
    return sections


def uleb(data, offset):
    value = 0
    for shift in range(0, 35, 7):
        if offset >= len(data):
            raise ValueError("Truncated DEX ULEB128")
        byte = data[offset]
        offset += 1
        if shift == 28 and byte > 15:
            raise ValueError("DEX ULEB128 overflow")
        value |= (byte & 127) << shift
        if byte < 128:
            return value, offset
    raise ValueError("Invalid DEX ULEB128")


def dex_code_offsets(data):
    if len(data) < 112 or not re.fullmatch(rb"dex\n0[0-9]{2}\0", data[:8]):
        raise ValueError("Not a standard DEX")
    size, header_size, endian = struct.unpack_from("<III", data, 32)
    if size != len(data) or header_size != 112 or endian != 0x12345678:
        raise ValueError("Invalid DEX header")
    field_count = struct.unpack_from("<I", data, 80)[0]
    method_count = struct.unpack_from("<I", data, 88)[0]
    class_count, class_offset, data_size, data_offset = struct.unpack_from("<IIII", data, 96)
    if class_offset < 112 or class_offset + 32 * class_count > size:
        raise ValueError("DEX class table outside file")
    if data_offset < 112 or data_offset + data_size != size:
        raise ValueError("Invalid DEX data bounds")
    methods = {}
    ranges = []
    for i in range(class_count):
        cursor = struct.unpack_from("<I", data, class_offset + 32 * i + 24)[0]
        if cursor == 0:
            continue
        if not data_offset <= cursor < size:
            raise ValueError("DEX class data outside data section")
        counts = []
        for _ in range(4):
            count, cursor = uleb(data, cursor)
            counts.append(count)
        if sum(counts[:2]) > field_count or sum(counts[2:]) > method_count:
            raise ValueError("Invalid DEX class member count")
        for _ in range(sum(counts[:2])):
            _, cursor = uleb(data, cursor)
            _, cursor = uleb(data, cursor)
        # Index deltas restart for direct and virtual method lists.
        for count in counts[2:]:
            index = 0
            for _ in range(count):
                diff, cursor = uleb(data, cursor)
                index += diff
                _, cursor = uleb(data, cursor)
                code_offset, cursor = uleb(data, cursor)
                if index >= method_count or index in methods:
                    raise ValueError("Invalid DEX method index")
                methods[index] = code_offset
                if code_offset:
                    if code_offset % 4 or not data_offset <= code_offset <= size - 16:
                        raise ValueError("DEX code header outside data section")
                    instruction_size = struct.unpack_from("<I", data, code_offset + 12)[0] * 2
                    end = code_offset + 16 + instruction_size
                    if end > size:
                        raise ValueError("DEX instructions outside file")
                    ranges.append((code_offset, end))
    ranges.sort()
    if any(a[1] > b[0] for a, b in zip(ranges, ranges[1:])):
        raise ValueError("Overlapping DEX code items")
    return methods


def restore_methods(data, records, config_key):
    if len(config_key) != 32:
        raise ValueError("Expected 32-byte method key context")
    offsets = dex_code_offsets(data)
    patches = []
    for index, encrypted in records.items():
        code_offset = offsets.get(index, 0)
        if code_offset == 0:
            raise ValueError("Method record has no corresponding code item")
        size = struct.unpack_from("<I", data, code_offset + 12)[0] * 2
        if size != len(encrypted):
            raise ValueError("Method instruction length mismatch")
        # Verified in this loader at 0xb5500..0xb5550: config AES key[32]
        # followed by method index LE[4], RC4 KSA/PRGA at 0x4e364/0x4e448.
        patches.append((code_offset + 16, rc4(config_key + struct.pack("<I", index), encrypted)))
    result = bytearray(data)
    for offset, plain in patches:
        result[offset:offset + len(plain)] = plain
    result[12:32] = hashlib.sha1(result[32:]).digest()
    struct.pack_into("<I", result, 8, zlib.adler32(result[12:]) & 0xffffffff)
    return bytes(result)


def recover(apk, out):
    with apk.open("rb") as stream:
        apk_hash = hashlib.file_digest(stream, "sha256").hexdigest()
    if apk_hash != APK_SHA256:
        raise ValueError("Recovery is limited to the inspected APK snapshot")
    with zipfile.ZipFile(apk) as archive:
        loader = archive.read(LOADER)
        root_key, config_key = derive_keys(loader)
        config = json.loads(decrypt_gcm(config_key, archive.read("assets/cf1efd953d2597ee29")))
        # 0xc9100 + 0x48 is app_sign_sha256, not dex_sign (+0x60).
        signature_context = config["app_sign_sha256"].encode("utf-8")
        dex_zip, chunk_count = recover_dex_archive(loader, root_key, signature_context, archive.read("classes.dex"))
        method_label = cstring(xor_bytes(loader[0x16c58:0x16c60], loader[0x16c68:0x16c70])
                               + xor_bytes(b"\xd1\x4b", b"\xad\x4b"))
        method_data = decrypt_gcm(hmac256(root_key, method_label + signature_context), archive.read("assets/ci5e463e758ca6ee14"))
    method_sections = parse_method_records(method_data)
    out.mkdir(parents=True, exist_ok=True)
    recovered_entries = []
    with zipfile.ZipFile(io.BytesIO(dex_zip)) as archive:
        entries = archive.infolist()
        if len(entries) > 64 or sum(e.file_size for e in entries) > 64 * 1024 * 1024:
            raise ValueError("Decoded archive exceeds extraction limits")
        names = [e.filename for e in entries]
        if len(set(names)) != len(names):
            raise ValueError("Duplicate decoded archive entry")
        expected = ["classes.dex"] + [f"classes{i}.dex" for i in range(2, len(entries) + 1)]
        if set(names) != set(expected) or len(method_sections) > len(entries):
            raise ValueError("DEX and method section association mismatch")
        entries.sort(key=lambda e: expected.index(e.filename))
        for dex_index, entry in enumerate(entries):
            if not re.fullmatch(r"classes(?:[2-9]|[1-9][0-9]+)?\.dex", entry.filename):
                raise ValueError("Unexpected decoded archive entry")
            if entry.file_size > 32 * 1024 * 1024:
                raise ValueError("Decoded DEX exceeds extraction limit")
            body = archive.read(entry)
            if not body.startswith(b"dex\n"):
                raise ValueError("Decoded entry is not standard DEX")
            records = method_sections[dex_index] if dex_index < len(method_sections) else {}
            restored = restore_methods(body, records, config_key)
            (out / ("hollow-" + entry.filename)).write_bytes(body)
            (out / ("restored-" + entry.filename)).write_bytes(restored)
            recovered_entries.append({"path": "hollow-" + entry.filename, "size": len(body),
                                      "sha256": hashlib.sha256(body).hexdigest(),
                                      "restored_path": "restored-" + entry.filename,
                                      "restored_sha256": hashlib.sha256(restored).hexdigest(),
                                      "restored_method_count": len(records),
                                      "dex_method_records_present": dex_index < len(method_sections)})
    (out / "method-records.bin").write_bytes(method_data)
    report = {
        "apk_sha256": APK_SHA256,
        "target_code_executed": False,
        "shell_config_authenticated": True,
        "shell_config_fields": sorted(config.keys()),
        "application_name": config.get("app_name"),
        "component_factory": config.get("acf_name"),
        "jni_class": config.get("jni_cls_name"),
        "dex_archive_authenticated": True,
        "dex_archive_chunk_count": chunk_count,
        "method_records_authenticated": True,
        "method_records_size": len(method_data),
        "method_instructions_restored": True,
        "restored_method_count": sum(len(s) for s in method_sections),
        "recovered_dex_entries": recovered_entries,
        "theme_code_recovered": False,
    }
    (out / "recovery-status.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, ensure_ascii=True, indent=2))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    recover(args.apk, args.out)
