"""Bounded CFG and same-block reflection evidence; never execute target code."""

import argparse
import hashlib
import importlib.util
import json
import re
import sys
import urllib.request
from pathlib import Path


spec = importlib.util.spec_from_file_location("audit", Path(__file__).with_name("audit-xiaoba.py"))
audit = importlib.util.module_from_spec(spec)
spec.loader.exec_module(audit)
FOCUS = {
    "qk0": {"<init>", "e", "F", "lOOI", "b0", "R0", "Q", "llOI"},
    "hl0": {"IllI"},
    "ad0": {"lIlI"},
    "aj0": {"getDisplay", "getDisplayIdByAndroidVersion"},
    "zt0": {"OOll", "I1I1", "llOI", "lloO"},
    "nx3": {"i", "j", "k", "l", "m", "lIOl", "lOlI", "IOlI"},
    "uw3": {"invoke"},
    "a70": {"IOoO", "lOol", "llIO", "oIl1"},
    "u42": {"OIlI", "OlIl", "OOll", "lloO"},
    "ls2": {"IIlO", "lOol", "OIlI", "lIlI"},
    "com.xiaoba.launcher.screencast.ccx1va8aki6zfepw": {
        "OIlI", "onDraw", "setLiveSignals", "setGaugeValues", "lIIo", "oooI"},
}
EXTRA_NAMES = {"getDimMenuInteraction", "getNaviMode", "switchNaviMode", "getDisplay",
               "getCarManager", "add", "onChangeEvent", "getClass", "getMethod",
               "getField", "getDeclaredMethod", "getDeclaredField", "getInt", "invoke"}
PRIMITIVES = {"Boolean": "Z", "Byte": "B", "Short": "S", "Character": "C",
              "Integer": "I", "Long": "J", "Float": "F", "Double": "D", "Void": "V"}


def retain(value):
    if re.search(r"password|secret|token|authorization|license", value, re.I):
        return False
    return (audit.retained_literal(value, set()) or value in EXTRA_NAMES
            or re.fullmatch(r"get[A-Za-z0-9_]+", value) is not None
            or re.fullmatch(r"(?:vehicle_data|sensor|engine_rpm|turn_signal|ignition_state)\.[a-z0-9_]+", value) is not None)


def value_text(value):
    return value[1] if value and value[0] in {"string", "class"} else None


def class_arguments(value, heap):
    if not value or value[0] != "array":
        return None
    item = heap.get(value[1])
    if item is None or any(v is None or v[0] != "class" for v in item):
        return None
    return [v[1] for v in item]


def trace_block(instructions):
    state, heap, findings, calls = {}, {}, [], []
    pending = None
    for row in instructions:
        name, regs, offset = row["opcode"], row.get("registers", []), row["offset"]
        if name.startswith("move-result"):
            state.pop(regs[0], None)
            if pending is not None:
                state[regs[0]] = pending
            if "wide" in name:
                state.pop(regs[0] + 1, None)
            pending = None
            continue
        pending = None
        if name.startswith(("move-object", "move/from", "move/16")) or name == "move":
            source = state.get(regs[1])
            state.pop(regs[0], None)
            if source is not None:
                state[regs[0]] = source
        elif name.startswith("const-string"):
            state.pop(regs[0], None)
            literal = row.get("literal")
            if isinstance(literal, str) and retain(literal):
                state[regs[0]] = ("string", literal)
        elif name == "const-class":
            state[regs[0]] = ("class", row["type"])
        elif name.startswith("const") and isinstance(row.get("literal"), int):
            state[regs[0]] = ("int", row["literal"])
            if "wide" in name:
                state.pop(regs[0] + 1, None)
        elif name == "new-array":
            count = state.get(regs[1])
            state.pop(regs[0], None)
            if row.get("type") == "[Ljava/lang/Class;" and count and count[0] == "int" and 0 <= count[1] <= 16:
                heap[offset] = [None] * count[1]
                state[regs[0]] = ("array", offset)
        elif name.startswith("filled-new-array"):
            if row.get("type") == "[Ljava/lang/Class;":
                heap[offset] = [state.get(reg) for reg in regs]
                pending = ("array", offset)
        elif name == "aput-object":
            array, index = state.get(regs[1]), state.get(regs[2])
            if array and array[0] == "array" and array[1] in heap:
                items = heap[array[1]]
                if index and index[0] == "int" and 0 <= index[1] < len(items):
                    items[index[1]] = state.get(regs[0])
                else:
                    heap[array[1]] = [None] * len(items)
        elif name.startswith("sget"):
            state.pop(regs[0], None)
            if "wide" in name:
                state.pop(regs[0] + 1, None)
            match = re.fullmatch(r"Ljava/lang/(\w+);->TYPE:Ljava/lang/Class;", row.get("field", ""))
            if name == "sget-object" and match and match[1] in PRIMITIVES:
                state[regs[0]] = ("class", PRIMITIVES[match[1]])
        elif name.startswith("invoke-"):
            target = row.get("target", "")
            args = [state.get(reg) for reg in regs]
            owner, _, tail = target.partition("->")
            member = tail.split("(")[0]
            if (owner == "Ljava/lang/Class;" and member == "forName"):
                literal = value_text(args[0]) if args else None
                if literal and audit.API_CLASS.search(literal):
                    pending = ("class", "L" + literal.replace(".", "/") + ";")
            elif owner == "Ljava/lang/Class;" and member in {
                    "getMethod", "getDeclaredMethod", "getField", "getDeclaredField"}:
                item = {
                    "offset": offset, "operation": member,
                    "owner_descriptor": args[0][1] if args and args[0] and args[0][0] == "class" else None,
                    "member": value_text(args[1]) if len(args) > 1 else None,
                    "parameter_types": class_arguments(args[2], heap) if len(args) > 2 else None,
                    "same_basic_block_only": True, "runtime_verified": False,
                }
                findings.append(item)
                pending = ("lookup", len(findings) - 1)
            elif owner in {"Ljava/lang/reflect/Method;", "Ljava/lang/reflect/Field;"} and member in {"invoke", "getInt"}:
                lookup = findings[args[0][1]] if args and args[0] and args[0][0] == "lookup" else None
                findings.append({"offset": offset, "operation": member,
                                 "lookup_offset": lookup["offset"] if lookup else None,
                                 "owner_descriptor": lookup.get("owner_descriptor") if lookup else None,
                                 "member": lookup.get("member") if lookup else None,
                                 "parameter_types": lookup.get("parameter_types") if lookup else None,
                                 "same_basic_block_only": True, "runtime_verified": False})
            if member in audit.REFLECTION | EXTRA_NAMES or owner in {"La70;", "Lu42;"}:
                calls.append({"offset": offset, "target": target,
                              "constant_arguments": [
                                  {"register": reg, "kind": arg[0], "value": arg[1]}
                                  for reg, arg in zip(regs, args)
                                  if arg and arg[0] in {"class", "string", "int"}],
                              "runtime_verified": False})
            # An unknown callee may mutate a passed array.
            if owner != "Ljava/lang/Class;":
                for arg in args:
                    if arg and arg[0] == "array":
                        heap.pop(arg[1], None)
        elif name == "check-cast":
            pass
        elif regs and not name.startswith(("if-", "goto", "return", "throw", "monitor-", "iput", "sput", "aput", "fill-array")):
            state.pop(regs[0], None)
            if any(word in name for word in ("wide", "long", "double")):
                state.pop(regs[0] + 1, None)
    return {"reflection": findings, "constant_calls": calls}


def instruction_row(dex, instruction, offset):
    name = instruction.get_name()
    row = {"offset": offset, "bytes": instruction.get_length(), "opcode": name,
           "registers": [int(o[1]) for o in instruction.get_operands(offset) if int(o[0]) == 0]}
    op = instruction.get_op_value()
    if op in {0x1a, 0x1b}:
        text = dex.get_cm_string(instruction.get_ref_kind())
        if retain(text):
            row["literal"] = text
        else:
            row["string_redacted"] = True
    elif op == 0x1c or op in {0x1f, 0x22, 0x23, 0x24, 0x25}:
        row["type"] = dex.get_cm_type(instruction.get_ref_kind())
    elif 0x12 <= op <= 0x19:
        literals = [o[1] for o in instruction.get_operands(offset) if int(o[0]) == 1]
        if literals:
            row["literal"] = int(literals[0])
    elif 0x52 <= op <= 0x6d:
        target = dex.get_cm_field(instruction.get_ref_kind())
        row["field"] = target[0] + "->" + target[2] + ":" + target[1]
    elif 0x6e <= op <= 0x72 or 0x74 <= op <= 0x78:
        target = dex.get_cm_method(instruction.get_ref_kind())
        row["target"] = (target[0] + "->" + target[1] + "".join(target[2])).replace(" ", "")
    return row


def method_graph(dex, method, analysis_type):
    analysis = analysis_type(dex, method)
    blocks, edges, exceptions, traces = [], [], [], []
    for block in analysis.get_basic_blocks():
        offset = block.get_start()
        instructions = []
        for instruction in block.get_instructions():
            instructions.append(instruction_row(dex, instruction, offset))
            offset += instruction.get_length()
        if offset != block.get_end():
            raise ValueError("Basic block byte coverage mismatch")
        blocks.append({"start": block.get_start(), "end": block.get_end(), "instructions": instructions})
        for source, target, child in block.get_next():
            edges.append({"from": block.get_start(), "to": child.get_start(),
                          "instruction_offset": source, "target_offset": target})
        exception = block.get_exception_analysis()
        if exception:
            for kind, target, handler in exception.exceptions:
                exceptions.append({"from": block.get_start(), "to": handler.get_start() if handler else None,
                                   "handler_offset": target, "exception_type": kind,
                                   "edge_is_conservative": True})
        traces.append({"block_start": block.get_start(), **trace_block(instructions)})
    return {"signature": audit.method_signature(method).replace(" ", ""),
            "registers": method.get_code().get_registers_size(),
            "blocks": blocks, "normal_edges": edges, "exception_edges": exceptions,
            "traces": traces, "runtime_reachability_verified": False,
            "cross_block_or_interprocedural_inference": False}


def fetch(url):
    request = urllib.request.Request(url, headers={"User-Agent": "InstrumentAssistant-static-study"})
    with urllib.request.urlopen(request, timeout=40) as response:
        data = response.read(1_000_001)
    if len(data) > 1_000_000:
        raise ValueError("Documentation exceeds bounded download size")
    return data


def github_study(out):
    directory = out / "github"
    directory.mkdir()
    records = []
    for owner, repo, ref, files in (
            ("skylot", "jadx", "v1.5.7", ["README.md"]),
            ("androguard", "androguard", "v4.1.4", ["README.md", "androguard/core/analysis/analysis.py"]),
            ("google", "smali", "main", ["README.md"])):
        commit_url = f"https://api.github.com/repos/{owner}/{repo}/commits/{ref}"
        metadata = fetch(commit_url)
        commit = json.loads(metadata)["sha"]
        (directory / f"{repo}-commit.json").write_bytes(metadata)
        for file in files:
            url = f"https://raw.githubusercontent.com/{owner}/{repo}/{commit}/{file}"
            data = fetch(url)
            destination = directory / f"{repo}-{Path(file).name}"
            destination.write_bytes(data)
            records.append({"repository": f"{owner}/{repo}", "ref": ref, "commit": commit,
                            "url": url, "path": destination.relative_to(out).as_posix(),
                            "sha256": hashlib.sha256(data).hexdigest(),
                            "fetched_documentation_not_executed": True})
    audit.write_json(out / "github-sources.json", records)


def compare(independent, graphs):
    methods = {row["signature"]: row for row in independent["methods"]}
    matches, mismatches = [], []
    aliases = {"fill-array-data-payload": "array-payload"}
    for graph in graphs:
        reference = methods.get(graph["signature"])
        parsed = sorted((row["offset"], row["bytes"], aliases.get(row["opcode"], row["opcode"]))
                        for block in graph["blocks"] for row in block["instructions"])
        other = [(row["offset"], row["bytes"], row["opcode"]) for row in reference["instructions"]] if reference else []
        if not reference or parsed != other or reference["registers"] != graph["registers"]:
            mismatches.append({"signature": graph["signature"],
                               "androguard_instruction_count": len(parsed),
                               "dexlib_instruction_count": len(other),
                               "missing_independent_method": reference is None})
        else:
            matches.append({"signature": graph["signature"], "instructions": len(parsed)})
    return {"matched_methods": matches, "mismatched_methods": mismatches,
            "comparison": "opcode, byte offset, instruction width and register count only",
            "semantic_equivalence_verified": False}


def source_coverage(quality, names):
    expected = {name.removeprefix("defpackage.") for name in names}
    exported = [row["path"].removesuffix(".java").replace("/", ".").removeprefix("defpackage.")
                for row in quality]
    found = set(exported)
    return {"requested_classes": len(expected), "exported_requested_classes": len(found & expected),
            "missing_classes": sorted(expected - found), "unexpected_classes": sorted(found - expected),
            "duplicate_classes": sorted(name for name in found if exported.count(name) > 1),
            "semantic_equivalence_verified": False}


def reflection_evidence(graphs):
    rows = [{"signature": graph["signature"], "block_start": trace["block_start"], **item}
            for graph in graphs for trace in graph["traces"] for item in trace["reflection"]]
    return {"operations": rows, "operation_count": len(rows),
            "known_member_count": sum(row["member"] is not None for row in rows),
            "known_owner_count": sum(row["owner_descriptor"] is not None for row in rows),
            "same_basic_block_only": True, "runtime_verified": False,
            "unknown_values_left_null": True}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--workspace", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--compare-only", action="store_true")
    args = parser.parse_args()
    workspace, out = args.workspace.resolve(), args.out.resolve()
    parent = workspace / "apk-analysis/xiaoba-v3-0-10-25/enhanced"
    if out.parent != parent:
        raise ValueError("Keep outputs in the dedicated analysis directory")
    if args.compare_only:
        graphs = json.loads((out / "method-graphs.json").read_text(encoding="utf-8"))
        result = compare(json.loads((out / "disassemble/independent-instructions.json").read_text(encoding="utf-8")),
                         graphs)
        audit.write_json(out / "independent-verification.json", result)
        names = (out / "classes.txt").read_text(encoding="utf-8").splitlines()
        coverage = {}
        for profile in ("simple", "diagnostic"):
            quality = audit.source_quality(out / profile / "sources")
            audit.write_json(out / (profile + "-quality.json"), quality)
            coverage[profile] = source_coverage(quality, names)
        audit.write_json(out / "source-coverage.json", coverage)
        audit.write_json(out / "reflection-evidence.json", reflection_evidence(graphs))
        print(json.dumps({"matched_methods": len(result["matched_methods"]),
                          "mismatches": len(result["mismatched_methods"]),
                          "source_coverage": coverage}, ensure_ascii=True))
        if result["mismatched_methods"]:
            raise ValueError("Independent DEX parsing disagreed; inspect retained evidence")
        if any(row["missing_classes"] or row["unexpected_classes"] or row["duplicate_classes"]
               for row in coverage.values()):
            raise ValueError("Incomplete or out-of-scope Java export; inspect retained coverage")
        return
    if out.exists():
        raise ValueError("Preserve previous evidence; use a fresh output")
    apk = workspace / "xiaoba-launcher-v3.0-10-25.apk"
    raw = workspace / "apk-analysis/xiaoba-v3-0-10-25/static-recovery/restored-classes.dex"
    audit.require_hash(apk, audit.APK_HASH)
    audit.require_hash(raw, audit.DEX_HASHES[raw.name])
    out.mkdir(parents=True)
    github_study(out)
    names = [("defpackage." + name) if "." not in name else name for name in FOCUS]
    (out / "classes.txt").write_text("\n".join(names) + "\n", encoding="utf-8")
    sys.path.insert(0, str(workspace / ".toolchain/python-re/androguard-audit"))
    from loguru import logger
    logger.remove()
    from androguard.core.dex import DEX
    from androguard.core.analysis.analysis import MethodAnalysis
    dex = DEX(raw.read_bytes())
    graphs, errors, selected = [], [], []
    for method in dex.get_encoded_methods():
        owner = method.get_class_name()[1:-1].replace("/", ".")
        if owner not in FOCUS or method.get_name() not in FOCUS[owner] or method.get_code() is None:
            continue
        selected.append((owner, method.get_name()))
        try:
            graphs.append(method_graph(dex, method, MethodAnalysis))
        except Exception as error:
            errors.append({"signature": audit.method_signature(method),
                           "error": type(error).__name__, "message": str(error)[:180]})
    expected = {(owner, name) for owner, names in FOCUS.items() for name in names}
    missing = sorted(expected - set(selected))
    audit.write_json(out / "method-graphs.json", graphs)
    audit.write_json(out / "analysis-errors.json", {"errors": errors, "missing_method_targets": missing})
    cfg = out / "cfg"
    cfg.mkdir()
    for graph in graphs:
        file = hashlib.sha256(graph["signature"].encode()).hexdigest()[:16] + ".dot"
        lines = ["digraph method {", '  label=' + json.dumps(graph["signature"]) + ";"]
        lines.extend(f'  b{block["start"]} [label="{block["start"]}..{block["end"]}"];'
                     for block in graph["blocks"])
        lines.extend(f'  b{edge["from"]} -> b{edge["to"]};' for edge in graph["normal_edges"])
        lines.extend(f'  b{edge["from"]} -> b{edge["to"]} [style=dashed];'
                     for edge in graph["exception_edges"] if edge["to"] is not None)
        (cfg / file).write_text("\n".join(lines + ["}"]) + "\n", encoding="utf-8")
        graph["cfg_file"] = "cfg/" + file
    audit.write_json(out / "method-graphs.json", graphs)
    summary = {
        "apk_sha256": audit.digest(apk), "dex_sha256": audit.digest(raw),
        "focused_classes": len(FOCUS), "method_targets": len(expected),
        "graphs": len(graphs), "blocks": sum(len(g["blocks"]) for g in graphs),
        "normal_edges": sum(len(g["normal_edges"]) for g in graphs),
        "exception_edges": sum(len(g["exception_edges"]) for g in graphs),
        "reflection_operations": sum(len(t["reflection"]) for g in graphs for t in g["traces"]),
        "constant_argument_calls": sum(len(t["constant_calls"]) for g in graphs for t in g["traces"]),
        "errors": len(errors), "missing_method_targets": missing,
        "target_executed": False, "vehicle_connected": False, "vehicle_writes_sent": False,
        "semantic_equivalence_verified": False, "authorization_bypass": False,
        "scope": "reviewed primary DEX methods; not full APK/native/protected configuration recovery",
    }
    audit.write_json(out / "summary.json", summary)
    print(json.dumps(summary, ensure_ascii=True))
    if errors or missing:
        raise ValueError("Incomplete focused export; inspect retained error report")


if __name__ == "__main__":
    main()
