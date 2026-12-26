#!/usr/bin/env python3
"""Patch NetEase's launch autoplay flag without rebuilding the APK container."""

from __future__ import annotations

import argparse
import hashlib
import json
import struct
import zipfile
import zlib
from pathlib import Path


LOCAL_HEADER = struct.Struct("<IHHHHHIIIHH")
CENTRAL_HEADER = struct.Struct("<IHHHHHHIIIHHHHHII")
EOCD = struct.Struct("<IHHHHIIH")

LOCAL_SIGNATURE = 0x04034B50
CENTRAL_SIGNATURE = 0x02014B50
EOCD_SIGNATURE = 0x06054B50

ENTRY_NAME = "assets/ability.json"
ZIP_ALIGNMENT = 4096
NEW_DOCUMENT = {
    "player": {
        "enableLyric": True,
        "supportBackPlay": True,
    },
    "playWhenLaunch": {
        "enable": False,
        "delay": 0,
    },
}


def find_eocd(data: bytes) -> int:
    search_start = max(0, len(data) - (0xFFFF + EOCD.size))
    for offset in range(len(data) - EOCD.size, search_start - 1, -1):
        if data[offset : offset + 4] == b"PK\x05\x06":
            (_, _, _, _, _, cd_size, cd_offset, comment_size) = EOCD.unpack_from(
                data, offset
            )
            if offset + EOCD.size + comment_size == len(data):
                if cd_offset + cd_size <= offset:
                    return offset
    raise ValueError("No valid ZIP end-of-central-directory record found")


def find_entry(data: bytes, wanted_name: str) -> tuple[int, int, int]:
    eocd_offset = find_eocd(data)
    (_, _, _, _, _, cd_size, cd_offset, _) = EOCD.unpack_from(data, eocd_offset)
    cursor = cd_offset
    cd_end = cd_offset + cd_size
    match: tuple[int, int, int] | None = None
    while cursor < cd_end:
        if CENTRAL_HEADER.unpack_from(data, cursor)[0] != CENTRAL_SIGNATURE:
            raise ValueError(f"Invalid central-directory record at {cursor}")
        values = CENTRAL_HEADER.unpack_from(data, cursor)
        flags = values[3]
        method = values[4]
        crc = values[7]
        compressed_size = values[8]
        file_size = values[9]
        name_size = values[10]
        extra_size = values[11]
        comment_size = values[12]
        local_offset = values[16]
        name_start = cursor + CENTRAL_HEADER.size
        raw_name = data[name_start : name_start + name_size]
        if flags & 0x800:
            name = raw_name.decode("utf-8")
        else:
            name = raw_name.decode("cp437")
        if name == wanted_name:
            match = (cursor, method, crc)
            match += (compressed_size, file_size, local_offset)
        cursor = name_start + name_size + extra_size + comment_size
    if cursor != cd_end:
        raise ValueError("Central directory has an invalid length")
    if match is None:
        raise ValueError(f"Missing ZIP entry: {wanted_name}")
    return match


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for block in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def patch(input_path: Path, output_path: Path) -> dict[str, object]:
    if not input_path.is_file():
        raise ValueError(f"Input APK does not exist: {input_path}")
    if output_path.exists():
        raise ValueError(f"Refusing to overwrite existing output: {output_path}")
    if input_path.resolve() == output_path.resolve():
        raise ValueError("Input and output must be different files")

    data = input_path.read_bytes()
    eocd_offset = find_eocd(data)
    (_, _, _, _, _, old_cd_size, old_cd_offset, _) = EOCD.unpack_from(
        data, eocd_offset
    )
    (
        old_cd_record_offset,
        method,
        old_crc,
        old_compressed_size,
        old_file_size,
        local_offset,
    ) = find_entry(data, ENTRY_NAME)
    if method != zipfile.ZIP_DEFLATED:
        raise ValueError(f"Expected deflated entry, found method {method}")

    local = LOCAL_HEADER.unpack_from(data, local_offset)
    if local[0] != LOCAL_SIGNATURE:
        raise ValueError("Invalid local ZIP header")
    name_size = local[9]
    extra_size = local[10]
    local_name = data[local_offset + LOCAL_HEADER.size : local_offset + LOCAL_HEADER.size + name_size]
    if local_name.decode("utf-8") != ENTRY_NAME:
        raise ValueError("Local and central ZIP entry names do not match")
    if local[6] != old_crc or local[7] != old_compressed_size or local[8] != old_file_size:
        raise ValueError("Local and central ZIP entry metadata do not match")

    data_start = local_offset + LOCAL_HEADER.size + name_size + extra_size
    old_payload = data[data_start : data_start + old_compressed_size]
    decompressor = zlib.decompressobj(-15)
    old_document_bytes = decompressor.decompress(old_payload) + decompressor.flush()
    if decompressor.unused_data or decompressor.unconsumed_tail:
        raise ValueError("The existing asset is not a single raw-deflate stream")
    old_document = json.loads(old_document_bytes)
    if "playWhenLaunch" in old_document:
        raise ValueError("Asset already has playWhenLaunch; refusing to patch twice")
    if old_document.get("player") != {"enableLyric": True, "supportBackPlay": True}:
        raise ValueError(f"Unexpected existing ability.json content: {old_document!r}")

    json_bytes = json.dumps(
        NEW_DOCUMENT, ensure_ascii=False, separators=(",", ":")
    ).encode("utf-8")
    # A stored deflate stream has five bytes of framing. Pad the JSON with
    # trailing whitespace so the entry grows by exactly one page. This keeps
    # every later local-header and native-library offset page aligned.
    target_payload_size = old_compressed_size + ZIP_ALIGNMENT
    target_asset_size = target_payload_size - 5
    if target_asset_size < len(json_bytes):
        raise ValueError("Alignment padding would truncate the JSON document")
    new_document_bytes = json_bytes + b" " * (target_asset_size - len(json_bytes))
    compressor = zlib.compressobj(level=0, wbits=-15)
    new_payload = compressor.compress(new_document_bytes) + compressor.flush()
    if len(new_payload) != target_payload_size:
        raise ValueError(
            f"Expected {target_payload_size} aligned payload bytes, got {len(new_payload)}"
        )
    new_crc = zlib.crc32(new_document_bytes) & 0xFFFFFFFF
    delta = len(new_payload) - old_compressed_size

    patched = bytearray(data[:data_start] + new_payload + data[data_start + old_compressed_size :])
    struct.pack_into(
        "<III",
        patched,
        local_offset + 14,
        new_crc,
        len(new_payload),
        len(new_document_bytes),
    )

    new_cd_offset = old_cd_offset + delta
    new_cd_size = old_cd_size
    cursor = new_cd_offset
    cd_end = new_cd_offset + new_cd_size
    adjusted_entries = 0
    seen_target = False
    while cursor < cd_end:
        values = CENTRAL_HEADER.unpack_from(patched, cursor)
        if values[0] != CENTRAL_SIGNATURE:
            raise ValueError(f"Invalid shifted central-directory record at {cursor}")
        name_size = values[10]
        extra_size = values[11]
        comment_size = values[12]
        raw_name = patched[
            cursor + CENTRAL_HEADER.size : cursor + CENTRAL_HEADER.size + name_size
        ]
        name = raw_name.decode("utf-8" if values[3] & 0x800 else "cp437")
        entry_local_offset = values[16]
        if name == ENTRY_NAME:
            if entry_local_offset != local_offset:
                raise ValueError("Target entry offset changed unexpectedly")
            struct.pack_into("<III", patched, cursor + 16, new_crc, len(new_payload), len(new_document_bytes))
            seen_target = True
        elif entry_local_offset > local_offset:
            struct.pack_into("<I", patched, cursor + 42, entry_local_offset + delta)
            adjusted_entries += 1
        cursor += CENTRAL_HEADER.size + name_size + extra_size + comment_size
    if cursor != cd_end or not seen_target:
        raise ValueError("Failed to update the shifted central directory")

    new_eocd_offset = eocd_offset + delta
    if patched[new_eocd_offset : new_eocd_offset + 4] != b"PK\x05\x06":
        raise ValueError("EOCD did not shift with the archive data")
    struct.pack_into("<I", patched, new_eocd_offset + 16, new_cd_offset)

    with output_path.open("xb") as handle:
        handle.write(patched)

    with zipfile.ZipFile(output_path) as archive:
        bad_entry = archive.testzip()
        if bad_entry is not None:
            output_path.unlink(missing_ok=True)
            raise ValueError(f"Patched APK failed ZIP CRC check: {bad_entry}")
        installed_document = json.loads(archive.read(ENTRY_NAME))
        if installed_document != NEW_DOCUMENT:
            output_path.unlink(missing_ok=True)
            raise ValueError("Patched asset readback did not match the desired document")

    return {
        "input": str(input_path),
        "input_sha256": hashlib.sha256(data).hexdigest(),
        "output": str(output_path),
        "output_sha256": sha256(output_path),
        "entry": ENTRY_NAME,
        "old_size": old_file_size,
        "new_stored_size": len(new_document_bytes),
        "new_json_size": len(json_bytes),
        "delta_bytes": delta,
        "alignment": ZIP_ALIGNMENT,
        "zip_entries_shifted": adjusted_entries,
        "document": NEW_DOCUMENT,
        "zip_crc_check": "passed",
    }


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("input", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    print(json.dumps(patch(args.input, args.output), ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
