"""Synthetic evidence tests. No APK classes, OEM services or network are invoked."""

import importlib.util
import unittest
from pathlib import Path

spec = importlib.util.spec_from_file_location("enhanced", Path(__file__).with_name("enhance-xiaoba-analysis.py"))
enhanced = importlib.util.module_from_spec(spec)
spec.loader.exec_module(enhanced)


def row(opcode, regs=(), **kwargs):
    return {"opcode": opcode, "offset": kwargs.pop("offset", 0), "registers": list(regs), **kwargs}


def lookup_prefix():
    return [
        row("const-string", [0], literal="com.ecarx.xui.adaptapi.diminteraction.DimInteraction"),
        row("invoke-static", [0], target="Ljava/lang/Class;->forName(Ljava/lang/String;)Ljava/lang/Class;"),
        row("move-result-object", [1]),
        row("const-string", [2], literal="switchNaviMode"),
    ]


class EnhancedTests(unittest.TestCase):
    def test_class_literal_and_empty_signature(self):
        output = enhanced.trace_block(lookup_prefix() + [
            row("const/4", [3], literal=0),
            row("new-array", [4, 3], type="[Ljava/lang/Class;"),
            row("invoke-virtual", [1, 2, 4], target="Ljava/lang/Class;->getMethod()Ljava/lang/reflect/Method;"),
        ])
        self.assertEqual(output["reflection"][0]["parameter_types"], [])
        self.assertIn("DimInteraction", output["reflection"][0]["owner_descriptor"])
        self.assertFalse(output["reflection"][0]["runtime_verified"])

    def test_primitive_parameter_and_move_alias(self):
        output = enhanced.trace_block(lookup_prefix() + [
            row("const/4", [3], literal=1),
            row("new-array", [4, 3], type="[Ljava/lang/Class;", offset=12),
            row("move-object", [7, 4]),
            row("const/4", [5], literal=0),
            row("sget-object", [6], field="Ljava/lang/Integer;->TYPE:Ljava/lang/Class;"),
            row("aput-object", [6, 7, 5]),
            row("invoke-virtual", [1, 2, 4], target="Ljava/lang/Class;->getMethod()Ljava/lang/reflect/Method;"),
        ])
        self.assertEqual(output["reflection"][0]["parameter_types"], ["I"])

    def test_unknown_register_write_invalidates_class(self):
        output = enhanced.trace_block(lookup_prefix() + [
            row("iget-object", [1, 8], field="LC;->f:Ljava/lang/Object;"),
            row("invoke-virtual", [1, 2, 8], target="Ljava/lang/Class;->getMethod()Ljava/lang/reflect/Method;"),
        ])
        self.assertIsNone(output["reflection"][0]["owner_descriptor"])

    def test_static_wide_write_invalidates_both_registers(self):
        output = enhanced.trace_block(lookup_prefix() + [
            row("sget-wide", [0], field="LC;->f:J"),
            row("invoke-virtual", [1, 2, 8], target="Ljava/lang/Class;->getMethod()Ljava/lang/reflect/Method;"),
        ])
        self.assertIsNone(output["reflection"][0]["owner_descriptor"])

    def test_source_coverage_accepts_raw_and_default_package_names(self):
        result = enhanced.source_coverage(
            [{"path": "qk0.java"}, {"path": "defpackage/hl0.java"}],
            ["defpackage.qk0", "defpackage.hl0"])
        self.assertEqual(result["exported_requested_classes"], 2)
        self.assertEqual(result["missing_classes"], [])
        self.assertEqual(result["unexpected_classes"], [])

    def test_source_coverage_detects_omission_and_duplicate_alias(self):
        result = enhanced.source_coverage(
            [{"path": "qk0.java"}, {"path": "defpackage/qk0.java"}, {"path": "extra.java"}],
            ["defpackage.qk0", "defpackage.hl0"])
        self.assertEqual(result["missing_classes"], ["hl0"])
        self.assertEqual(result["duplicate_classes"], ["qk0"])
        self.assertEqual(result["unexpected_classes"], ["extra"])

    def test_foreign_call_invalidates_array_contents(self):
        output = enhanced.trace_block(lookup_prefix() + [
            row("const/4", [3], literal=0),
            row("new-array", [4, 3], type="[Ljava/lang/Class;"),
            row("invoke-static", [4], target="LX;->modify([Ljava/lang/Class;)V"),
            row("invoke-virtual", [1, 2, 4], target="Ljava/lang/Class;->getMethod()Ljava/lang/reflect/Method;"),
        ])
        self.assertIsNone(output["reflection"][0]["parameter_types"])

    def test_results_are_not_carried_across_basic_blocks(self):
        enhanced.trace_block(lookup_prefix())
        output = enhanced.trace_block([
            row("invoke-virtual", [1, 2, 4], target="Ljava/lang/Class;->getMethod()Ljava/lang/reflect/Method;")])
        self.assertIsNone(output["reflection"][0]["member"])
        self.assertIsNone(output["reflection"][0]["owner_descriptor"])

    def test_invocation_is_linked_to_lookup_but_not_executed(self):
        output = enhanced.trace_block(lookup_prefix() + [
            row("invoke-virtual", [1, 2, 4], target="Ljava/lang/Class;->getMethod()Ljava/lang/reflect/Method;", offset=20),
            row("move-result-object", [6]),
            row("invoke-virtual", [6, 7, 8], target="Ljava/lang/reflect/Method;->invoke()Ljava/lang/Object;", offset=30),
        ])
        self.assertEqual(output["reflection"][1]["lookup_offset"], 20)
        self.assertEqual(output["reflection"][1]["member"], "switchNaviMode")

    def test_uninitialized_parameter_array_stays_unknown(self):
        output = enhanced.trace_block(lookup_prefix() + [
            row("const/4", [3], literal=1),
            row("new-array", [4, 3], type="[Ljava/lang/Class;"),
            row("invoke-virtual", [1, 2, 4], target="Ljava/lang/Class;->getMethod()Ljava/lang/reflect/Method;")])
        self.assertIsNone(output["reflection"][0]["parameter_types"])

    def test_intervening_instruction_discards_pending_result(self):
        output = enhanced.trace_block(lookup_prefix()[:2] + [
            row("nop"), row("move-result-object", [1]),
            row("const-string", [2], literal="getNaviMode"),
            row("invoke-virtual", [1, 2], target="Ljava/lang/Class;->getMethod()Ljava/lang/reflect/Method;")])
        self.assertIsNone(output["reflection"][0]["owner_descriptor"])

    def test_unretained_string_cannot_reuse_old_member(self):
        output = enhanced.trace_block(lookup_prefix() + [
            row("const-string", [2], literal="password=synthetic"),
            row("invoke-virtual", [1, 2, 4], target="Ljava/lang/Class;->getMethod()Ljava/lang/reflect/Method;")])
        self.assertIsNone(output["reflection"][0]["member"])

    def test_secret_and_authorization_literals_excluded(self):
        for value in ("password=synthetic", "getAuthorizationToken", "vehicle_data.secret"):
            self.assertFalse(enhanced.retain(value))
        self.assertTrue(enhanced.retain("getDimMenuInteraction"))
        self.assertTrue(enhanced.retain("SENSOR_TYPE_RPM"))

    def test_independent_width_and_offset_checks(self):
        graph = {"signature": "LC;->m()V", "registers": 2,
                 "blocks": [{"instructions": [{"offset": 0, "bytes": 2, "opcode": "return-void"}]}]}
        independent = {"methods": [{"signature": graph["signature"], "registers": 2,
                                     "instructions": [{"offset": 0, "bytes": 2, "opcode": "return-void"}]}]}
        self.assertEqual(len(enhanced.compare(independent, [graph])["matched_methods"]), 1)
        independent["methods"][0]["instructions"][0]["bytes"] = 4
        self.assertEqual(len(enhanced.compare(independent, [graph])["mismatched_methods"]), 1)

    def test_missing_independent_method_rejected(self):
        output = enhanced.compare({"methods": []}, [{"signature": "LC;->m()V", "registers": 1, "blocks": []}])
        self.assertTrue(output["mismatched_methods"][0]["missing_independent_method"])


if __name__ == "__main__":
    unittest.main(verbosity=2)
