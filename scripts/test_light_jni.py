"""Synthetic file ranges and instruction fixtures, never target native code."""

import importlib.util
import struct
import unittest
from pathlib import Path
from types import SimpleNamespace

spec = importlib.util.spec_from_file_location(
    "light_onload", Path(__file__).with_name("audit-light-jni-onload.py"))
light = importlib.util.module_from_spec(spec)
spec.loader.exec_module(light)
from test_xiaoba_recheck import registration_fixture


class Engine:
    def __init__(self, rows):
        self.rows = rows

    def disasm(self, code, address):
        return iter(self.rows)


class OnloadTests(unittest.TestCase):
    def test_file_backed_function_mapping(self):
        data, _, _ = registration_fixture()
        offset, code = light.function_bytes(data, {"virtual_address": 0x3000, "size": 4})
        self.assertEqual(data[offset:offset + 4], code)
        self.assertEqual(code, b"\xc0\x03\x5f\xd6")

    def test_wrong_architecture_alignment_and_size_fail_closed(self):
        data, _, _ = registration_fixture()
        for address, size in ((0x3001, 4), (0x3000, 5), (0x3000, 0), (0x3000, 4100), (0x3000, 8)):
            with self.assertRaises(ValueError):
                light.function_bytes(data, {"virtual_address": address, "size": size})
        struct.pack_into("<H", data, 18, 62)
        with self.assertRaises(ValueError):
            light.function_bytes(data, {"virtual_address": 0x3000, "size": 4})

    def test_non_executable_section_not_a_function(self):
        data, _, _ = registration_fixture()
        struct.pack_into("<Q", data, 64 + 3 * 64 + 8, 2)
        with self.assertRaises(ValueError):
            light.function_bytes(data, {"virtual_address": 0x3000, "size": 4})

    def test_contiguous_decode_and_incomplete_or_variable_width_rejection(self):
        row = SimpleNamespace(address=0x3000, size=4, mnemonic="ret", op_str="")
        self.assertEqual(light.decode(b"\0" * 4, 0x3000, Engine([row]))[0]["mnemonic"], "ret")
        for rows in ([], [SimpleNamespace(address=0x3004, size=4)],
                     [SimpleNamespace(address=0x3000, size=2)]):
            with self.assertRaises(ValueError):
                light.decode(b"\0" * 4, 0x3000, Engine(rows))


if __name__ == "__main__":
    unittest.main()
