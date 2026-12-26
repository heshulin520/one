"""Generate an isolated center from selected original cover/LRC drawing helpers."""

import argparse
import hashlib
import json
import re
from pathlib import Path

METHODS = ("lloO", "mbn", "IOIO", "Il1l", "IloO", "OOll", "OloI", "o1Ol")


def select_method(source, name):
    match = re.search(
        r"^    public (?:static |final )?(?:float|boolean|void) "
        + re.escape(name) + r"\([^)]*\) \{", source, re.M)
    if match is None:
        raise ValueError("Selected original drawing helper missing: " + name)
    end = source.index("\n    }", match.end()) + len("\n    }")
    method = source[match.start():end]
    if any(word in method for word in ("JniBridge", "Class.forName", "native ", "Runtime.")):
        raise ValueError("Unexpected loader integration in selected drawing helper")
    return method


def prepare(analysis):
    component = analysis / "theme-recovery/isolated-embrace"
    original = analysis / "business-jadx/sources/com/xiaoba/launcher/screencast/ccx1va8aki6zfepw.java"
    evidence = json.loads((analysis / "theme-recovery/theme-evidence.json").read_text(encoding="utf-8"))
    expected = next(entry["sha256"] for entry in evidence["exported_sources"]
                    if entry["source"].endswith("screencast/ccx1va8aki6zfepw.java"))
    if hashlib.sha256(original.read_bytes()).hexdigest() != expected:
        raise ValueError("Original View source no longer matches the study evidence")
    source = original.read_text(encoding="utf-8")
    methods = {name: select_method(source, name) for name in METHODS}
    # IOIO raw instructions L22..L6a perform long-to-float before division.
    old = "(Math.max(0L, j) % jRound) / jRound"
    if methods["IOIO"].count(old) != 1:
        raise ValueError("Unexpected IOIO snapshot; refuse an unverified arithmetic repair")
    adapted = []
    for name, method in methods.items():
        method = method.replace("se2.OlIl(", "alpha(").replace("this.f28.IlOl", "centerWidth")
        if name == "IOIO":
            method = method.replace(old, "((float) (Math.max(0L, j) % jRound)) / ((float) jRound)")
        adapted.append(method)
    template = component / "templates/EmbraceCenter.java.in"
    java = template.read_text(encoding="utf-8")
    if java.count("/* ORIGINAL_DRAWING_METHODS */") != 1:
        raise ValueError("Invalid center template")
    java = java.replace("/* ORIGINAL_DRAWING_METHODS */", "\n\n".join(adapted))
    out = component / "build/generated/dev/instrument/recovered/EmbraceCenter.java"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(java, encoding="utf-8")
    report = {
        "source_sha256": hashlib.sha256(original.read_bytes()).hexdigest(),
        "template_sha256": hashlib.sha256(template.read_bytes()).hexdigest(),
        "selected_original_methods": {name: hashlib.sha256(text.encode()).hexdigest()
                                      for name, text in methods.items()},
        "restored_dex_sha256": evidence["restored_dex_sha256"],
        "original_method_records": [
            method for method in evidence["target_methods"] if method["name"] in METHODS
        ],
        "adaptations": [
            "Replace pure alpha multiplication helper reference with a local helper",
            "Replace layout center width lookup with the recovered f8/f9 width",
            "Repair JADX integer division in IOIO using original long-to-float instructions",
            "Reconstruct only l0Ol's plain LRC fallback, not word-timed karaoke",
        ],
        "reconstructed_state_helpers": [
            "O1lO / o0oO / lOOI: 280ms center snapshot and background-alpha interpolation",
        ],
        "excluded": ["native initializer", "media repository", "network lyrics", "map",
                     "compact layout", "word-timed karaoke"],
        "generated_source_sha256": hashlib.sha256(java.encode()).hexdigest(),
        "full_center_parity_verified": False,
    }
    (component / "build/center-evidence.json").write_text(
        json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print("Prepared 8 original center helpers plus an isolated plain-LRC fallback")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("analysis", type=Path)
    args = parser.parse_args()
    prepare(args.analysis.resolve())
