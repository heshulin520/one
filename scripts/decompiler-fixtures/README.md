# Decompiler Validation Fixtures

These self-authored fixtures benchmark analysis tools, not any third-party
application. The runner accepts no APK input, changes no licensing logic,
and never installs software on an emulator or vehicle.

Run from the workspace:

```powershell
.\scripts\test-decompiler-benchmark.ps1
```

The workflow compiles Java without debug metadata, converts it to API 28 DEX,
then compares JADX auto, JADX restructure, and DEX -> dex2jar -> CFR.
Each output must compile again and pass the unchanged test driver.
JADX auto also exports structured and raw control-flow graphs.
A separate CFR classfile control profile skips DEX conversion, to distinguish
classfile round-trip results from Android DEX results.
The converted dex2jar JAR is also verified and behavior-tested on a classpath
that excludes the original fixture. JVM verification is never disabled to
make a failed conversion appear successful.

The fixtures cover twelve methods: long-to-float division, numeric guards,
dense/sparse switches, nested loops and labeled jumps, multi-catch/finally,
returns through finally, signed bytes and bit shifts, object casts,
string building, hash-colliding string switches, and bounded float blending.
Inputs include null, invalid text, integer overflow, NaN and infinity.

Each run writes a separate folder under `decompiler-evidence/`, including tool
logs, generated sources, control-flow graphs, recompiled classes, behavioral
results and source/DEX hashes. Tool errors, unsupported-method placeholders,
compile failures and behavior mismatches remain failures, not successful
source recovery.
The runner also snapshots its own source and inputs, records tool hashes and
commands, and reports each method independently instead of stopping at the
first failing assertion. An empty tool log is still saved.
The process exits nonzero if any profile fails; partial method passes do not
turn a failed profile into a pass. The classfile control is not counted in
`passed_dex_profiles`.

An additional `jadx-preserve-casts-experiment` uses JADX's API with finally
extraction and `SimplifyVisitor` disabled. Its launcher checks a fixed SHA-256
and rejects everything except the reviewed synthetic DEX. It does not patch
generated Java, copy the original source into the output, or accept an APK.
This experiment is tied to JADX 1.5.7 and the current fixture; it is not a
general-purpose correctness fix for arbitrary applications.

Finite-input behavioral tests do not prove full semantic equivalence.
These fixtures do not test Android Canvas, resource inflation, Kotlin metadata,
native code, application integration, vehicle interfaces or commercial
protections. They neither train the model nor guarantee original-source
recovery or a complete UI/function clone.
