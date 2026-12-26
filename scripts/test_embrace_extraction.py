"""Tests for selecting detached drawing helpers; never load APK/native code."""

import importlib.util
import unittest
from pathlib import Path


def load_script(name):
    spec = importlib.util.spec_from_file_location(name, Path(__file__).with_name(name + ".py"))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


center = load_script("prepare-embrace-center")
pixel = load_script("prepare-embrace-reference")


class DetachedHelperTests(unittest.TestCase):
    def test_preserves_selected_method_text(self):
        selected = "    public final void IOIO(int value) {\n        if (value > 0) {\n            value++;\n        }\n    }"
        source = "public class Fixture {\n" + selected + "\n    public void other() {\n    }\n}"
        self.assertEqual(center.select_method(source, "IOIO"), selected)

    def test_rejects_absent_method(self):
        with self.assertRaises(ValueError):
            center.select_method("public class Empty {}", "IOIO")

    def test_rejects_unterminated_method(self):
        with self.assertRaises(ValueError):
            center.select_method("    public final void IOIO() {\n        int x = 1;", "IOIO")

    def test_rejects_loader_in_selected_helper(self):
        for body in ('JniBridge.clinit();', 'Class.forName("loader");', 'Runtime.exec("x");'):
            with self.subTest(body=body):
                source = "    public final void IOIO() {\n        " + body + "\n    }"
                with self.assertRaises(ValueError):
                    center.select_method(source, "IOIO")

    def test_preserves_static_pixel_helper(self):
        source = "    public static int IIlO(float f) {\n        return Math.round(f * 255);\n    }"
        self.assertEqual(pixel.method_text(source, "IIlO"), source)

    def test_ignores_unselected_loader_method(self):
        selected = "    public static void IlOl(int value) {\n        value++;\n    }"
        source = selected + "\n    public static void load() {\n        JniBridge.clinit();\n    }"
        self.assertEqual(pixel.method_text(source, "IlOl"), selected)
        self.assertNotIn("JniBridge", pixel.method_text(source, "IlOl"))

    def test_rejects_loader_in_pixel_helper(self):
        with self.assertRaises(ValueError):
            pixel.method_text("    public static void IlOl() {\n        Class.forName(\"loader\");\n    }", "IlOl")


if __name__ == "__main__":
    unittest.main()
