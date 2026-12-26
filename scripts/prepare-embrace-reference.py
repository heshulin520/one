"""Extract only two pure pixel helpers for offline port comparisons."""

import argparse
import hashlib
import json
import re
from pathlib import Path


def method_text(source, name):
    match = re.search(r"^    public static (?:int|void) " + re.escape(name) + r"\([^)]*\) \{", source, re.M)
    if match is None:
        raise ValueError("Missing selected pixel helper")
    start = match.start()
    end = source.index("\n    }", match.end()) + len("\n    }")
    method = source[start:end]
    if any(word in method for word in ("native", "Class.forName", "Runtime", "JniBridge")):
        raise ValueError("Selected helper contains an unexpected integration")
    return method


def prepare(analysis):
    source_path = analysis / "business-jadx/sources/defpackage/gk2.java"
    source = source_path.read_text(encoding="utf-8")
    helpers = {name: method_text(source, name) for name in ("IlOl", "IIlO")}
    destination = analysis / "theme-recovery/isolated-embrace/build/reference/dev/instrument/recovered/OriginalPixelHelper.java"
    destination.parent.mkdir(parents=True, exist_ok=True)
    java = ("package dev.instrument.recovered;\n"
            "// Generated from two pure helpers only; never loads the original class.\n"
            "final class OriginalPixelHelper {\n"
            + "\n\n".join(helpers.values()) + "\n}\n")
    destination.write_text(java, encoding="utf-8")
    report = {
        "source": str(source_path),
        "source_sha256": hashlib.sha256(source_path.read_bytes()).hexdigest(),
        "detached_methods": {name: hashlib.sha256(text.encode()).hexdigest()
                             for name, text in helpers.items()},
        "original_class_loaded": False,
        "native_loader_used": False,
    }
    (destination.parents[3] / "reference-evidence.json").write_text(
        json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print("Prepared two detached pure pixel helpers; no APK/DEX/native code executed")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("analysis", type=Path)
    args = parser.parse_args()
    prepare(args.analysis.resolve())
