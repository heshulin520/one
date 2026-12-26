"""Self-authored ELF and scoping fixtures; never loads target native code."""

import importlib.util
import struct
import unittest
from pathlib import Path

spec = importlib.util.spec_from_file_location(
    "recheck", Path(__file__).with_name("audit-xiaoba-recheck.py"))
recheck = importlib.util.module_from_spec(spec)
spec.loader.exec_module(recheck)


def elf_fixture():
    strings = b"\0libc.so\0Java_com_xlsyn_light_LightHandler_nativeGetLightInfo\0JNI_OnLoad\0"
    symbol = strings.index(b"Java_")
    load = strings.index(b"JNI_OnLoad")
    payload = bytearray(64 + 4 * 64)
    payload[:16] = b"\x7fELF\x02\x01\x01" + b"\0" * 9
    struct.pack_into("<HHIQQQIHHHHHH", payload, 16, 3, 183, 1, 0, 0, 64, 0, 64, 0, 0, 64, 4, 0)
    string_offset = len(payload)
    payload.extend(strings)
    dynamic_offset = len(payload)
    payload.extend(struct.pack("<qQqQ", 1, 1, 0, 0))
    symbol_offset = len(payload)
    payload.extend(b"\0" * 24)
    payload.extend(struct.pack("<IBBHQQ", symbol, 0x12, 0, 1, 0x1234, 32))
    payload.extend(struct.pack("<IBBHQQ", load, 0x12, 0, 1, 0x5678, 64))
    for i, (kind, offset, size, link, entry) in enumerate([
        (0, 0, 0, 0, 0), (3, string_offset, len(strings), 0, 0),
        (6, dynamic_offset, 32, 1, 16), (11, symbol_offset, 72, 1, 24),
    ]):
        struct.pack_into("<IIQQQQIIQQ", payload, 64 + i * 64,
                         0, kind, 0, 0, offset, size, link, 0, 1, entry)
    return payload


def registration_fixture(relocated=True):
    strings = b"\0nativeGetVersion\0()Ljava/lang/String;\0"
    payload = bytearray(64 + 5 * 64)
    payload[:16] = b"\x7fELF\x02\x01\x01" + b"\0" * 9
    struct.pack_into("<HHIQQQIHHHHHH", payload, 16, 3, 183, 1, 0, 0, 64, 0, 64, 0, 0, 64, 5, 0)
    string_offset = len(payload)
    payload.extend(strings)
    payload.extend(b"\0" * (-len(payload) % 8))
    table_offset = len(payload)
    values = (0x1001, 0x1000 + strings.index(b"("), 0x3000)
    payload.extend(b"\0" * 24 if relocated else struct.pack("<QQQ", *values))
    code_offset = len(payload)
    payload.extend(b"\xc0\x03\x5f\xd6")  # Synthetic AArch64 ret, never executed.
    rela_offset = len(payload)
    for i, value in enumerate(values):
        if relocated:
            payload.extend(struct.pack("<QQq", 0x2000 + i * 8, 1027, value))
    rows = [
        (0, 0, 0, 0, 0, 0), (1, 2, 0x1000, string_offset, len(strings), 0),
        (1, 2, 0x2000, table_offset, 24, 0), (1, 6, 0x3000, code_offset, 4, 0),
        (4, 0, 0, rela_offset, 72 if relocated else 0, 24),
    ]
    for i, (kind, flags, address, offset, size, entry) in enumerate(rows):
        struct.pack_into("<IIQQQQIIQQ", payload, 64 + i * 64,
                         0, kind, flags, address, offset, size, 0, 0, 8, entry)
    return payload, table_offset, rela_offset


class RecheckTests(unittest.TestCase):
    declaration = [{"signature": "Lcom/xlsyn/light/LightHandler;->nativeGetVersion()Ljava/lang/String;"}]

    def test_relocated_and_absolute_jni_triples(self):
        for relocated in (True, False):
            data, table, _ = registration_fixture(relocated)
            rows = recheck.registration_candidates(data, self.declaration)
            self.assertEqual(len(rows), 1)
            self.assertEqual(rows[0]["table_file_offset"], table)
            self.assertEqual(rows[0]["function_virtual_address"], 0x3000)
            self.assertFalse(rows[0]["registration_or_invocation_verified"])

    def test_wrong_descriptor_and_non_executable_target_are_not_matches(self):
        data, _, rela = registration_fixture()
        wrong = [{"signature": "Lcom/xlsyn/light/LightHandler;->nativeGetVersion()I"}]
        self.assertEqual(recheck.registration_candidates(data, wrong), [])
        struct.pack_into("<q", data, rela + 48 + 16, 0x2000)
        self.assertEqual(recheck.registration_candidates(data, self.declaration), [])

    def test_unresolved_relocations_never_fall_back_to_file_words(self):
        data, table, rela = registration_fixture()
        struct.pack_into("<Q", data, table + 16, 0x3000)
        struct.pack_into("<Q", data, rela + 48 + 8, 257)
        self.assertEqual(recheck.registration_candidates(data, self.declaration), [])

    def test_wrong_architecture_and_duplicate_relocations_rejected(self):
        data, _, rela = registration_fixture()
        struct.pack_into("<H", data, 18, 62)
        with self.assertRaises(ValueError):
            recheck.registration_candidates(data, self.declaration)
        data, _, rela = registration_fixture()
        struct.pack_into("<Q", data, rela + 24, 0x2000)
        with self.assertRaises(ValueError):
            recheck.registration_candidates(data, self.declaration)

    def test_executable_method_table_and_truncated_allocated_section_rejected(self):
        data, _, _ = registration_fixture()
        struct.pack_into("<Q", data, 64 + 2 * 64 + 8, 6)
        self.assertEqual(recheck.registration_candidates(data, self.declaration), [])
        data, _, _ = registration_fixture()
        struct.pack_into("<Q", data, 64 + 3 * 64 + 32, len(data) + 1)
        with self.assertRaises(ValueError):
            recheck.registration_candidates(data, self.declaration)

    def test_function_address_requires_four_file_backed_bytes(self):
        data, _, rela = registration_fixture()
        struct.pack_into("<q", data, rela + 48 + 16, 0x3001)
        self.assertEqual(recheck.registration_candidates(data, self.declaration), [])

    def test_native_metadata_keeps_dependencies_and_reviewed_exports(self):
        result = recheck.elf_metadata(elf_fixture())
        self.assertEqual(result["machine"], 183)
        self.assertEqual(result["needed_libraries"], ["libc.so"])
        self.assertEqual(len(result["reviewed_exports"]), 2)
        self.assertEqual(result["reviewed_exports"][0]["virtual_address"], 0x1234)
        self.assertFalse(result["code_executed"])

    def test_truncated_and_wrong_format_elf_rejected(self):
        for value in (b"", bytes(64), elf_fixture()[:100]):
            with self.assertRaises(ValueError):
                recheck.elf_metadata(value)

    def test_invalid_link_and_size_rejected(self):
        for offset, value in ((64 + 2 * 64 + 40, 99), (64 + 3 * 64 + 56, 7)):
            data = elf_fixture()
            struct.pack_into("<I" if offset % 64 == 40 else "<Q", data, offset, value)
            with self.assertRaises(ValueError):
                recheck.elf_metadata(data)

    def test_bad_string_offsets_and_unterminated_strings_rejected(self):
        for table, offset in ((b"x", 0), (b"x\0", 2), (b"x\0", -1)):
            with self.assertRaises(ValueError):
                recheck.cstring(table, offset)

    def test_undefined_and_hidden_exports_not_binding_candidates(self):
        data = elf_fixture()
        symbol_start = struct.unpack_from("<Q", data, 64 + 3 * 64 + 24)[0]
        struct.pack_into("<H", data, symbol_start + 24 + 6, 0)
        struct.pack_into("<B", data, symbol_start + 48 + 5, 2)
        self.assertEqual(recheck.elf_metadata(data)["reviewed_exports"], [])

    def test_jni_names_escape_underscores_arrays_and_unicode(self):
        self.assertEqual(recheck.jni_escape("com/a_b/C"), "com_a_1b_C")
        self.assertEqual(recheck.jni_escape("[Ljava/lang/String;"), "_3Ljava_lang_String_2")
        self.assertEqual(recheck.jni_escape("\u00e9"), "_000e9")

    def test_recheck_extends_not_mutates_historical_scope(self):
        self.assertEqual(len(recheck.depth.FOCUS), 17)
        self.assertNotIn("Y", recheck.depth.FOCUS["qk0"])
        self.assertIn("Y", recheck.FOCUS["qk0"])
        self.assertEqual(recheck.FOCUS["w42"], {"<init>"})
        self.assertNotIn("<clinit>", set().union(*recheck.FOCUS.values()))
        self.assertEqual(len(recheck.ASSISTANT_HASH), 64)

    def test_missing_and_duplicate_methods_fail_closed(self):
        with self.assertRaises(ValueError):
            recheck.validate_graphs([], set())
        selected = {(owner, name) for owner, names in recheck.FOCUS.items() for name in names}
        recheck.validate_graphs([{"signature": "Lx;->m()V"}], selected)
        with self.assertRaises(ValueError):
            recheck.validate_graphs([{"signature": "x"}, {"signature": "x"}], selected)


if __name__ == "__main__":
    unittest.main()
