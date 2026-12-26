"""Query exact static references, not resolved runtime dispatch or reachability."""

import argparse
import json
from pathlib import Path


def query(indexes, class_name, method=None):
    owner = "L" + class_name.removeprefix("defpackage.").replace(".", "/") + ";"
    prefix = owner + "->" + (method or "")
    matches = lambda signature: (signature.startswith(prefix) and (
        method is None or signature[len(prefix):].startswith("(")))
    return {
        "query_class": class_name, "query_method": method,
        "direct_callers": [dict(call, dex=index["input"]) for index in indexes
                           for call in index["calls"] if matches(call["callee"])],
        "defined_methods": [dict(item, dex=index["input"]) for index in indexes
                            for item in index["methods"] if matches(item["signature"])],
        "selected_literals": [dict(item, dex=index["input"]) for index in indexes
                              for item in index["markers"]
                              if matches(item["method"]) or item["literal"] == class_name],
        "field_references": [dict(item, dex=index["input"]) for index in indexes
                             for item in index.get("fields", [])
                             if matches(item["method"]) or item["target"].startswith(owner + "->")],
        "runtime_dispatch_resolved": False,
        "reflection_literals_are_only_candidates": True,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--audit", type=Path, required=True)
    parser.add_argument("--class", dest="class_name", required=True)
    parser.add_argument("--method")
    args = parser.parse_args()
    if ".license." in args.class_name or ".rt." in args.class_name or "RtGuard" in args.class_name:
        raise ValueError("Protection and authorization logic is outside this audit")
    indexes = json.loads((args.audit / "dex-index.json").read_text(encoding="utf-8"))
    asset = args.audit / "asset-dex-index.json"
    if asset.is_file():
        indexes.extend(json.loads(asset.read_text(encoding="utf-8")))
    print(json.dumps(query(indexes, args.class_name, args.method), ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
