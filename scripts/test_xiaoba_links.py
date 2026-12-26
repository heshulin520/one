"""Synthetic parser checks; no target APK or OEM code is run."""

import importlib.util
import unittest
from pathlib import Path


spec = importlib.util.spec_from_file_location("links", Path(__file__).with_name("extract-xiaoba-links.py"))
links = importlib.util.module_from_spec(spec)
spec.loader.exec_module(links)


class LinkTests(unittest.TestCase):
    def test_method_body_ignores_strings_and_comments(self):
        text = 'public void x() { "{}"; /* } */ if (true) { a(); } // }\n b(); } void y(){}'
        body = links.method_body(text, "public void x()")
        self.assertIn("b();", body)
        self.assertNotIn("void y", body)

    def test_unclosed_method_rejected(self):
        with self.assertRaises(ValueError):
            links.method_body("public void x() {", "public void x()")

    def test_virtual_sensor_owner_and_unknown_numeric_id(self):
        rows = links.sensor_mappings('x0 = a70.lOol("TYPE_INS_FUEL_CONSUMPTION", "vehicle.fuel");')
        self.assertTrue(rows[0]["constant_owner"].endswith("IVirtualSensor"))
        self.assertIsNone(rows[0]["numeric_id"])

    def test_unassigned_handbrake_retained(self):
        row = links.sensor_mappings('a70.IOoO("SENSOR_TYPE_HANDBRAKE_STATE", "brake");')[0]
        self.assertIsNone(row["variable"])

    def test_registration_requires_exact_reviewed_sequence(self):
        text = "public final void j(Method method) { m(method,x0); }"
        with self.assertRaises(ValueError):
            links.subscriptions(text, [])

    def test_geely_not_in_navigation_whitelist(self):
        whitelist = links.navigation_whitelist('lIlI = new String[]{"com.autonavi.amapauto"};')
        self.assertNotIn("com.geely.map", whitelist)

    def test_signal_aliases_are_constant_names_not_method_invocations(self):
        rows = links.car_signal_mappings('''public static void i() {
I = u42.OlIl("speed.config", "getSpeedA", "getSpeedB");
a0 = u42.OIlI("getRpm", "rpm.config");
h0 = eu.lIOl("powerflow.config");
}''')
        self.assertEqual(rows[0]["signal_id_field_candidates"], ["SignalId_SpeedA", "SignalId_SpeedB"])
        self.assertEqual(rows[1]["fallback_configuration_key"], "rpm.config")
        self.assertEqual(rows[2]["signal_id_field_candidates"], [])
        self.assertTrue(all(row["numeric_id"] is None for row in rows))
        self.assertTrue(rows[0]["aliases_are_not_invoked_getter_methods"])

    def test_non_getter_signal_alias_rejected(self):
        with self.assertRaises(ValueError):
            links.car_signal_mappings('public static void i() { I = u42.OIlI("Speed", "config"); }')

    def test_battery_intermediate_not_duplicated_as_registered_property(self):
        rows = links.car_signal_mappings('''public static void i() {
int iOOll = u42.OOll("DispHvBattLvlOfChrg");
if (iOOll == 0) { iOOll = eu.lIOl("battery.config"); }
j0 = iOOll;
}''')
        self.assertEqual(rows, [])

    def test_metadata_visibility_does_not_require_numeric_value(self):
        row = {"constant_owner": "C", "field": "F"}
        self.assertTrue(links.field_metadata(row, {"C": {"fields": ["F"]}}))
        self.assertTrue(links.field_metadata(row, {"C": {"target_fields": [{"name": "F"}]}}))
        self.assertFalse(links.field_metadata(row, {}))

    def test_full_registration_order_preserved(self):
        variables = [f"s{i}" for i in range(16)]
        text = "public final void j(Method method) {" + "".join(
            f"m(method,{variable});" for variable in variables) + "}"
        rows = [{"variable": variable, "numeric_id": None} for variable in variables]
        result = links.subscriptions(text, rows)
        self.assertEqual([row["variable"] for row in result], variables)
        self.assertEqual([row["registration_order"] for row in result], list(range(1, 17)))
        self.assertFalse(any(row["runtime_verified"] for row in result))


if __name__ == "__main__":
    unittest.main(verbosity=2)
