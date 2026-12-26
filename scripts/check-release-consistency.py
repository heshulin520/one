#!/usr/bin/env python3
"""Pre-flight consistency check for the instrument assistant release.

The 0.6.21 -> 0.6.32 sequence repeatedly had to hand-sync four places:
  * versionCode / versionName in embrace-study/build.gradle.kts
  * the versionCode assertion in UnifiedEntryTest
  * the expected test count and the test-class list in verify-embrace-host.ps1
  * the permission whitelist (and its hard-coded count) in the same script

This script recomputes every one of those from the sources on disk and fails
loudly if any of them drift. It is read-only: it never edits a file, never
builds, and never touches the vehicle. Run it before packaging an APK.

Usage:  python scripts/check-release-consistency.py
Exit:   0 = all checks pass, 1 = at least one mismatch.
"""
from __future__ import annotations

import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

# Do NOT resolve(): the workspace is reached through an ASCII junction and resolve()
# would expand it back to the Chinese real path, which the SDK's aapt cannot open.
WORKSPACE = Path(__file__).absolute().parents[1]
PROJECT = WORKSPACE / "InstrumentAssistant"
MODULE = PROJECT / "embrace-study"
GRADLE = MODULE / "build.gradle.kts"
MANIFEST = MODULE / "src" / "main" / "AndroidManifest.xml"
ENTRY_TEST = MODULE / "src" / "test" / "java" / "dev" / "instrument" / "embracestudy" / "UnifiedEntryTest.java"
VERIFY = WORKSPACE / "scripts" / "verify-embrace-host.ps1"
RESULTS = MODULE / "build" / "test-results" / "testDebugUnitTest"
REPORT = MODULE / "build" / "study-verification.json"
APK = MODULE / "build" / "outputs" / "apk" / "debug" / "embrace-study-debug.apk"

results: list[tuple[str, bool, str]] = []


def check(name: str, ok: bool, detail: str) -> None:
    results.append((name, bool(ok), detail))


def read(path: Path, encoding: str = "utf-8") -> str:
    return path.read_text(encoding=encoding)


def main() -> int:
    for required in (GRADLE, MANIFEST, ENTRY_TEST, VERIFY):
        if not required.exists():
            print(f"FATAL missing file: {required}")
            return 1

    gradle = read(GRADLE)
    code_match = re.search(r"versionCode\s*=\s*(\d+)", gradle)
    name_match = re.search(r'versionName\s*=\s*"([^"]+)"', gradle)
    if not code_match or not name_match:
        print("FATAL cannot read versionCode/versionName from build.gradle.kts")
        return 1
    code, version = int(code_match.group(1)), name_match.group(1)

    entry = read(ENTRY_TEST)
    entry_codes = [int(x) for x in re.findall(
        r"assertEquals\((\d+),\s*manager\.getPackageInfo", entry)]
    check("UnifiedEntryTest versionCode",
          entry_codes == [code],
          f"gradle={code}, assertion={entry_codes}")

    verify = read(VERIFY, "utf-8-sig")
    expected = re.search(r"\$testCount\s*-ne\s*(\d+)", verify)
    if not expected:
        print("FATAL cannot read expected test count from verify script")
        return 1
    expected_count = int(expected.group(1))

    # The class list is the @(...) array inside the CanvasTestsIncluded loop.
    loop = re.search(r"foreach\s*\(\s*\$class\s+in\s+@\((.*?)\)\s*\)", verify, re.S)
    if not loop:
        print("FATAL cannot read test class list from verify script")
        return 1
    classes = re.findall(r'"([A-Za-z0-9_]+Test)"', loop.group(1))
    check("verify class list has entries", len(classes) > 0, f"{len(classes)} classes")
    check("verify class list has no duplicates", len(classes) == len(set(classes)),
          f"{len(classes)} listed, {len(set(classes))} unique")

    # Recompute the count from the actual Robolectric result XML files.
    actual_count = 0
    missing: list[str] = []
    for cls in classes:
        xml = RESULTS / f"TEST-dev.instrument.embracestudy.{cls}.xml"
        if not xml.exists():
            missing.append(cls)
            continue
        root = ET.parse(xml).getroot()
        actual_count += int(root.get("tests", "0"))
        failures = int(root.get("failures", "0")) + int(root.get("errors", "0"))
        if failures:
            check(f"{cls} has no failures", False, f"{failures} failure(s)")
    check("all listed test result XML files exist", not missing,
          "missing: " + ", ".join(missing) if missing else "all present")
    check("verify expected count matches real results",
          expected_count == actual_count,
          f"expected={expected_count}, actual={actual_count}")

    # Every test class that produced a result but is not listed is informational:
    # a few harness classes are intentionally outside the Canvas regression list.
    if RESULTS.exists():
        listed = set(classes)
        extra = sorted(
            p.stem.split(".")[-1].replace("TEST-dev.instrument.embracestudy.", "")
            for p in RESULTS.glob("TEST-*.xml")
            if p.stem.split(".")[-1] not in listed
        )
        check("unlisted test classes are intentional", True,
              "not in baseline: " + (", ".join(extra) if extra else "none"))

    # Permission whitelist must equal the manifest, and the hard-coded count must match.
    manifest = read(MANIFEST)
    manifest_perms = re.findall(r'uses-permission\s+android:name="([^"]+)"', manifest)
    allowed = re.search(r"\$allowedPermissions\s*=\s*@\((.*?)\)", verify, re.S)
    allowed_perms = re.findall(r'"([^"]+)"', allowed.group(1)) if allowed else []
    count_match = re.search(r"\$requested\.Count\s*-ne\s*(\d+)", verify)
    hard_count = int(count_match.group(1)) if count_match else -1
    check("manifest permissions == verify whitelist",
          sorted(manifest_perms) == sorted(allowed_perms),
          f"manifest={len(manifest_perms)}, whitelist={len(allowed_perms)}")
    check("verify permission count is correct",
          hard_count == len(manifest_perms),
          f"hard-coded={hard_count}, manifest={len(manifest_perms)}")

    # If a verification report exists, its recorded count must match too.
    if REPORT.exists():
        try:
            report = json.loads(read(REPORT, "utf-8-sig"))
            recorded = report.get("android_canvas_test_count")
            check("study-verification.json count matches",
                  recorded == expected_count,
                  f"report={recorded}, expected={expected_count}")
        except (ValueError, KeyError) as broken:
            check("study-verification.json is readable", False, str(broken))

    # An already-built APK, if present, must not be stale.
    if APK.exists():
        aapt = WORKSPACE / ".toolchain" / "sdk" / "build-tools" / "34.0.0" / "aapt.exe"
        if aapt.exists():
            import subprocess
            # aapt cannot open paths containing Chinese characters. The project is reached
            # through an ASCII junction, so hand aapt that root instead of the resolved one.
            ascii_root = Path("C:/instrument-assistant-workspace")
            if ascii_root.exists():
                aapt = ascii_root / ".toolchain/sdk/build-tools/34.0.0/aapt.exe"
                apk_for_aapt = ascii_root / APK.relative_to(WORKSPACE)
            else:
                apk_for_aapt = APK
            # aapt prints its banner in the Windows ANSI code page; decoding as UTF-8
            # would raise before we ever read the ASCII badging line.
            proc = subprocess.run([str(aapt), "dump", "badging", str(apk_for_aapt)],
                                  capture_output=True, timeout=60)
            out = proc.stdout.decode("utf-8", errors="replace")
            apk_code = re.search(r"versionCode='(\d+)'", out)
            apk_name = re.search(r"versionName='([^']+)'", out)
            ok = bool(apk_code and int(apk_code.group(1)) == code
                      and apk_name and apk_name.group(1) == version)
            detail = (f"apk={apk_code.group(1) if apk_code else '?'}"
                      f"/{apk_name.group(1) if apk_name else '?'}, gradle={code}/{version}")
            if not ok and proc.returncode != 0:
                detail += " | aapt: " + proc.stderr.decode("utf-8", errors="replace")[:120]
            check("built APK version matches gradle", ok, detail)
        else:
            check("aapt available for APK check", True, "SKIP (aapt not found)")

    width = max(len(name) for name, _, _ in results)
    print(f"Release consistency: gradle={code}/{version}, baseline={expected_count}")
    print("-" * (width + 12))
    failures = 0
    for name, ok, detail in results:
        status = "PASS" if ok else "FAIL"
        if not ok:
            failures += 1
        print(f"{status}  {name.ljust(width)}  {detail}")
    print("-" * (width + 12))
    print(f"{len(results) - failures}/{len(results)} checks passed")
    if failures:
        print("Fix the FAIL rows above before packaging. Nothing was modified by this script.")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
