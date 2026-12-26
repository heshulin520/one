"""Read-only ZIP verification; checksums are integrity checks, not a signature."""

import argparse
import csv
import hashlib
import io
import json
import re
import zipfile
from pathlib import Path, PurePosixPath


REQUIRED = {
    "逐项核对.md", "结果.json", "验证.json", "功能.json", "功能.csv", "接口.json",
    "接口.csv", "清单.json", "配置.json", "覆盖.json", "旧源码.json", "新源码.json",
    "指令稿.json", "调用索引.json", "附属索引.json", "附属源码.json", "入口索引.json",
    "包结构.json", "实车对照.json", "工具测试.txt", "反编译诊断.json",
    "结构结果.json", "指令结果.json",
}
OPTIONAL = {"首次尝试.json"}
MANIFEST = "文件校验.json"


def verify(path):
    with zipfile.ZipFile(path) as archive:
        names = archive.namelist()
        if len(names) != len(set(names)):
            raise ValueError("Duplicate ZIP entries")
        files = {}
        roots = set()
        for item in archive.infolist():
            name = item.filename
            parts = PurePosixPath(name).parts
            if "\\" in name or name.startswith("/") or ".." in parts:
                raise ValueError("Unsafe ZIP member path")
            if item.is_dir():
                if len(parts) != 1:
                    raise ValueError("Unexpected nested directory")
                roots.add(parts[0])
                continue
            if len(parts) != 2:
                raise ValueError("Only report files in one dedicated directory are allowed")
            roots.add(parts[0])
            files[parts[1]] = item
        if len(roots) != 1 or not re.fullmatch(r"小八核对_\d{4}", next(iter(roots))):
            raise ValueError("Unexpected audit directory")
        if not REQUIRED.issubset(files) or set(files) - REQUIRED - OPTIONAL - {MANIFEST}:
            raise ValueError("Missing reports or unapproved archive content")
        if MANIFEST not in files:
            raise ValueError("Checksum manifest missing")
        manifest = json.loads(archive.read(files[MANIFEST]).decode("utf-8-sig"))
        listed = {row["name"]: row for row in manifest}
        if len(listed) != len(manifest) or set(listed) != set(files) - {MANIFEST}:
            raise ValueError("Checksum list does not exactly cover report files")
        total = 0
        for name, row in listed.items():
            digest = hashlib.sha256()
            size = 0
            with archive.open(files[name]) as handle:
                for chunk in iter(lambda: handle.read(1024 * 1024), b""):
                    size += len(chunk)
                    digest.update(chunk)
            if size != row["bytes"] or digest.hexdigest().lower() != row["sha256"].lower():
                raise ValueError(f"Checksum mismatch: {name}")
            total += size
        # Parse separately so the large call index does not stay in memory.
        for name in files:
            if name.endswith(".json"):
                with archive.open(files[name]) as handle:
                    json.load(io.TextIOWrapper(handle, encoding="utf-8-sig"))
        def read_json(name):
            return json.loads(archive.read(files[name]).decode("utf-8-sig"))
        counts = {}
        for name, expected in (("功能.csv", 22), ("接口.csv", 163)):
            text = archive.read(files[name]).decode("utf-8-sig")
            counts[name] = len(list(csv.DictReader(io.StringIO(text))))
            if counts[name] != expected:
                raise ValueError(f"Unexpected audit row count: {name}")
        summary, verification = read_json("结果.json"), read_json("验证.json")
        if summary.get("target_executed") is not False or summary.get("full_feature_parity_verified") is not False:
            raise ValueError("Unexpected runtime or equivalence claim")
        for key in ("target_application_executed", "vehicle_connected", "apk_rebuilt",
                    "semantic_equivalence_verified"):
            if verification.get(key) is not False:
                raise ValueError(f"Unexpected verification claim: {key}")
        return {
            "archive": str(path.resolve()), "report_files": len(listed),
            "checked_uncompressed_bytes": total, "csv_rows": counts,
            "all_checksums_match": True, "json_readable": True,
            "contains_apk_or_recovered_source": False,
            "checksum_manifest_is_not_a_signature": True,
        }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path)
    args = parser.parse_args()
    # ASCII escapes keep captured JSON valid across Windows console encodings.
    print(json.dumps(verify(args.archive), ensure_ascii=True, indent=2))


if __name__ == "__main__":
    main()
