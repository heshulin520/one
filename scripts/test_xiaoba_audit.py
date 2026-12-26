"""Synthetic tests for the read-only audit; no APK or vehicle code is executed."""

import importlib.util
import hashlib
import json
import tempfile
import unittest
import zipfile
from pathlib import Path


spec = importlib.util.spec_from_file_location("audit", Path(__file__).with_name("audit-xiaoba.py"))
audit = importlib.util.module_from_spec(spec)
spec.loader.exec_module(audit)
query_spec = importlib.util.spec_from_file_location("query", Path(__file__).with_name("query-xiaoba-audit.py"))
query = importlib.util.module_from_spec(query_spec)
query_spec.loader.exec_module(query)
verify_spec = importlib.util.spec_from_file_location(
    "verify", Path(__file__).with_name("verify-xiaoba-audit.py"))
verify = importlib.util.module_from_spec(verify_spec)
verify_spec.loader.exec_module(verify)


def package_fixture(directory, mutate=None):
    files = {name: (b"{}" if name.endswith(".json") else b"fixture") for name in verify.REQUIRED}
    files["结果.json"] = json.dumps({
        "target_executed": False, "full_feature_parity_verified": False,
    }).encode("utf-8")
    files["验证.json"] = json.dumps({key: False for key in (
        "target_application_executed", "vehicle_connected", "apk_rebuilt",
        "semantic_equivalence_verified")}).encode("utf-8")
    for name, count in (("功能.csv", 22), ("接口.csv", 163)):
        files[name] = ("id\n" + "".join(f"{i}\n" for i in range(count))).encode("utf-8")
    files[verify.MANIFEST] = json.dumps([
        {"name": name, "bytes": len(data), "sha256": hashlib.sha256(data).hexdigest()}
        for name, data in files.items()
    ], ensure_ascii=False).encode("utf-8")
    if mutate:
        mutate(files)
    path = Path(directory) / "fixture.zip"
    with zipfile.ZipFile(path, "w") as archive:
        for name, data in files.items():
            archive.writestr("小八核对_1128/" + name, data)
    return path


class AuditTests(unittest.TestCase):
    def test_scene_null_and_escaped_text(self):
        entry = audit.scene_entries('IllI("x", "g", "a\\"b", "desc", "tile", null, null, "key", 1, 0);')[0]
        self.assertEqual(entry["title"], 'a"b')
        self.assertIsNone(entry["switch"])
        self.assertEqual(entry["setting"], "key")

    def test_scene_duplicates_rejected(self):
        line = 'IllI("x", "g", "a", "b", "tile", null, null, null, 1, 0);'
        with self.assertRaises(ValueError):
            audit.scene_entries(line + "\n" + line)

    def test_scene_incomplete_rejected(self):
        with self.assertRaises(ValueError):
            audit.scene_entries('IllI("x", "g", "a");')

    def test_markers_not_secrets(self):
        self.assertTrue(audit.retained_literal("SENSOR_TYPE_CAR_SPEED", set()))
        self.assertTrue(audit.retained_literal("com.ecarx.sdk.Vehicle", set()))
        self.assertTrue(audit.retained_literal("registerListener", set()))
        for literal in ("password=synthetic", "com.ecarx.sdk.Vehicle token=synthetic",
                        "SENSOR_TYPE_CAR_SPEED=secret", "https://server/token"):
            self.assertFalse(audit.retained_literal(literal, set()))

    def test_protected_classes_excluded(self):
        for name in ("com.xiaoba.launcher.license.Verify", "com.xiaoba.smartcontroller.rt.RtGuard"):
            self.assertFalse(audit.allowed_class(name))
        self.assertTrue(audit.allowed_class("defpackage.nx3"))

    def test_hash_refuses_unreviewed_input(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "fixture"
            path.write_bytes(b"synthetic")
            audit.require_hash(path, audit.digest(path))
            with self.assertRaises(ValueError):
                audit.require_hash(path, "0" * 64)

    def test_manifest_keeps_declaration_not_grant(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "manifest.xml"
            path.write_text('''<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="p">
<uses-permission android:name="permission.TEST"/><uses-sdk android:targetSdkVersion="28"/>
<application><service android:name=".S" android:exported="false"/>
<activity android:name="A"><intent-filter><action android:name="action.TEST"/></intent-filter></activity>
</application></manifest>''', encoding="utf-8")
            result = audit.manifest_inventory(path)
            self.assertEqual([c["name"] for c in result["components"]], ["p.S", "p.A"])
            self.assertEqual(result["components"][0]["exported_declared"], "false")
            self.assertIsNone(result["components"][1]["exported_declared"])
            self.assertTrue(result["declaration_is_not_grant"])
            self.assertFalse(result["components"][0]["runtime_available"])

    def test_vehicle_probe_not_runtime_success(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "metadata.json"
            path.write_text(json.dumps({
                "own_application": {"package": "p"},
                "vehicle_interfaces": {"api_reference_probes": [{
                    "class": "C", "status": "visible_metadata_only",
                    "public_methods": ["get"], "public_field_names": ["F"],
                    "methods_invoked": False}],
                    "vehicle_connected": False, "live_signals_read": False},
            }), encoding="utf-8")
            result = audit.vehicle_inventory(path)
            self.assertTrue(result["metadata_only"])
            self.assertFalse(result["vehicle_connected"])
            self.assertFalse(result["classes"]["C"]["methods_invoked"])
            self.assertEqual(result["scope_package"], "p")

    def test_quality_does_not_assert_equivalence(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "A.java"
            path.write_text('/* JADX ERROR */ throw new UnsupportedOperationException("Method not decompiled: x");',
                            encoding="utf-8")
            row = audit.source_quality(Path(directory))[0]
            self.assertEqual(row["stub_count"], 1)
            self.assertEqual(row["error_count"], 1)
            self.assertEqual(len(row["sha256"]), 64)

    def test_class_descriptor(self):
        self.assertEqual(audit.class_name("Lcom/ecarx/sdk/A;"), "com.ecarx.sdk.A")

    def test_query_exact_method_not_prefix_match(self):
        indexes = [{"input": "fixture.dex", "methods": [], "markers": [], "calls": [
            {"caller": "LX;->run()V", "callee": "La;->get()V", "byte_offset": 2},
            {"caller": "LX;->run()V", "callee": "La;->getMore()V", "byte_offset": 4},
        ]}]
        result = query.query(indexes, "defpackage.a", "get")
        self.assertEqual(len(result["direct_callers"]), 1)
        self.assertEqual(result["direct_callers"][0]["byte_offset"], 2)
        self.assertFalse(result["runtime_dispatch_resolved"])

    def test_instruction_index_and_exclusion(self):
        class Instruction:
            def __init__(self, opcode, reference, length):
                self.opcode, self.reference, self.length = opcode, reference, length
            def get_op_value(self): return self.opcode
            def get_ref_kind(self): return self.reference
            def get_length(self): return self.length
            def get_name(self): return "fixture"
        class Code:
            def get_bc(self): return self
            def get_instructions(self):
                return iter([Instruction(0x1a, 0, 4), Instruction(0x6e, 0, 6),
                             Instruction(0x52, 0, 4), Instruction(0x22, 0, 4)])
        class Method:
            def __init__(self, owner): self.owner = owner
            def get_class_name(self): return self.owner
            def get_name(self): return "test"
            def get_descriptor(self): return "()V"
            def get_method_idx(self): return 0
            def get_access_flags(self): return 0
            def get_code(self): return Code()
        class Dex:
            def __init__(self, data): pass
            def get_encoded_methods(self):
                return [Method("La;"), Method("Lcom/xiaoba/launcher/license/Verify;")]
            def get_classes(self): return ["a", "excluded"]
            def get_cm_string(self, index): return "registerListener"
            def get_cm_method(self, index): return ["Lcom/ecarx/A;", "get", ["()", "V"]]
            def get_cm_field(self, index): return ["Lcom/ecarx/A;", "I", "F"]
            def get_cm_type(self, index): return "Lcom/ecarx/A;"
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "fixture.dex"
            path.write_bytes(b"synthetic")
            result = audit.index_dex(path, Dex, set())
        self.assertEqual(result["excluded_methods"], 1)
        self.assertEqual(result["calls"][0]["byte_offset"], 4)
        self.assertFalse(result["calls"][0]["dispatch_resolved"])
        self.assertEqual(result["fields"][0]["byte_offset"], 10)
        self.assertEqual(result["types"][0]["byte_offset"], 14)
        self.assertEqual(result["markers"][0]["kind"], "reflection_candidate")
        self.assertEqual(result["instruction_errors"], [])

    def test_resource_anchor_candidates_are_not_handler_proof(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "A.java").write_text('findViewById(2131290001); "tile"; 21312900010;',
                                         encoding="utf-8")
            (root / "public.xml").write_text('<resources><public type="id" name="tile" id="0x7f090001"/></resources>',
                                            encoding="utf-8")
            value = int("7f090001", 16)
            (root / "A.java").write_text(f'findViewById({value}); "tile"; {value}0;', encoding="utf-8")
            result = audit.source_anchor_references(root, [{"tile": "tile"}], root / "public.xml")
            self.assertEqual(len(result["references"]), 2)
            self.assertFalse(result["references"][0]["handler_relationship_verified"])

    def test_empty_anchor_set(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            path = root / "public.xml"
            path.write_text("<resources/>", encoding="utf-8")
            self.assertEqual(audit.source_anchor_references(root, [], path)["references"], [])

    def test_setting_key_is_not_a_missing_resource(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "A.java").write_text('"enabled"; "missing_tile";', encoding="utf-8")
            path = root / "public.xml"
            path.write_text("<resources/>", encoding="utf-8")
            result = audit.source_anchor_references(
                root, [{"tile": "missing_tile", "setting": "enabled"}], path)
            self.assertEqual(result["anchors_without_public_id"], ["missing_tile"])
            self.assertEqual(result["setting_keys"], ["enabled"])
            self.assertEqual(len(result["references"]), 2)

    def test_probe_statuses_and_truncation_not_overwritten(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "metadata.json"
            path.write_text(json.dumps({
                "own_application": {"package": "p"},
                "vehicle_interfaces": {
                    "api_reference_probes": [{"class": "C", "status": "not_found", "members_truncated": True}],
                    "targeted_api_probes": [{"class": "C", "status": "visible_metadata_only", "members_truncated": False,
                                             "target_fields": [{"name": "F", "status": "visible_metadata_only", "value_read": False}]}],
                },
            }), encoding="utf-8")
            entry = audit.vehicle_inventory(path)["classes"]["C"]
            self.assertEqual(entry["statuses"], ["not_found", "visible_metadata_only"])
            self.assertTrue(entry["members_truncated"])
            self.assertFalse(entry["target_fields"][0]["value_read"])

    def test_package_integrity_and_rows(self):
        with tempfile.TemporaryDirectory() as directory:
            result = verify.verify(package_fixture(directory))
            self.assertTrue(result["all_checksums_match"])
            self.assertEqual(result["csv_rows"]["功能.csv"], 22)
            self.assertFalse(result["contains_apk_or_recovered_source"])

    def test_package_rejects_tampered_content(self):
        with tempfile.TemporaryDirectory() as directory:
            path = package_fixture(directory, lambda files: files.update({"逐项核对.md": b"tampered"}))
            with self.assertRaisesRegex(ValueError, "Checksum mismatch"):
                verify.verify(path)

    def test_package_rejects_recovered_source(self):
        with tempfile.TemporaryDirectory() as directory:
            path = package_fixture(directory, lambda files: files.update({"A.java": b"synthetic"}))
            with self.assertRaisesRegex(ValueError, "unapproved"):
                verify.verify(path)

    def test_package_rejects_unsafe_paths(self):
        with tempfile.TemporaryDirectory() as directory:
            path = package_fixture(directory, lambda files: files.update({"../outside.txt": b"fixture"}))
            with self.assertRaisesRegex(ValueError, "Unsafe"):
                verify.verify(path)


if __name__ == "__main__":
    unittest.main(verbosity=2)
