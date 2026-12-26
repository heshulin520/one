"""Audit-scoping regression tests; no target APK or vehicle calls."""

import importlib.util
import unittest
from pathlib import Path


spec = importlib.util.spec_from_file_location(
    "depth", Path(__file__).with_name("audit-interface-depth.py"))
depth = importlib.util.module_from_spec(spec)
spec.loader.exec_module(depth)


class DepthTests(unittest.TestCase):
    def test_scope_excludes_activation_and_native_entrypoints(self):
        self.assertEqual(len(depth.FOCUS), 17)
        self.assertNotIn("<clinit>", set().union(*depth.FOCUS.values()))
        self.assertEqual(depth.FOCUS["i4"], {"IloI", "OIOl"})
        self.assertIn("f", depth.FOCUS["nx3"])
        self.assertIn("run", depth.FOCUS["cx3"])

    def test_fixed_assistant_hash_not_previous_release(self):
        self.assertEqual(len(depth.ASSISTANT_HASH), 64)
        self.assertTrue(depth.ASSISTANT_HASH.startswith("18eaeef9"))

    def test_metadata_missing_states_stay_unknown(self):
        facts = depth.inventory_facts({})
        self.assertIsNone(facts["vehicle_connected"])
        self.assertFalse(facts["runtime_callback_samples"])

    def test_metadata_presence_is_not_success(self):
        facts = depth.inventory_facts({"vehicle_interfaces": {
            "vehicle_connected": False, "live_signals_read": False,
            "integration_ready": False}})
        self.assertFalse(facts["vehicle_connected"])
        self.assertTrue(facts["metadata_is_not_current_assistant_permission"])

    def test_missing_method_fails_closed(self):
        with self.assertRaises(ValueError):
            depth.validate_graphs([], set())

    def test_overload_signatures_not_deduplicated_by_method_name(self):
        selected = {(owner, method) for owner, methods in depth.FOCUS.items() for method in methods}
        depth.validate_graphs([{"signature": "Ln;->m(I)V"}, {"signature": "Ln;->m(F)V"}], selected)
        with self.assertRaises(ValueError):
            depth.validate_graphs([{"signature": "Ln;->m(I)V"}, {"signature": "Ln;->m(I)V"}], selected)


if __name__ == "__main__":
    unittest.main()
