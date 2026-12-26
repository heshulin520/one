"""Offline parser/recovery tests; synthetic inputs never execute APK code."""

import hashlib
import importlib.util
import struct
import unittest
import zlib
from pathlib import Path
from unittest.mock import patch

from cryptography.exceptions import InvalidTag
from cryptography.hazmat.primitives.ciphers.aead import AESGCM


def load_script(name):
    spec = importlib.util.spec_from_file_location(name, Path(__file__).with_name(name + ".py"))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


recovery = load_script("recover-xiaoba-static")
inspector = load_script("inspect-xiaoba-theme")
normalizer = load_script("normalize-xiaoba-analysis")


def dex_fixture():
    data = bytearray(196)
    data[:8] = b"dex\n035\0"
    struct.pack_into("<III", data, 32, len(data), 112, 0x12345678)
    struct.pack_into("<II", data, 88, 1, 112)
    struct.pack_into("<IIII", data, 96, 1, 120, 44, 152)
    struct.pack_into("<I", data, 144, 152)
    data[152:159] = b"\0\0\x01\0\0\x01\xb0"
    data[159] = 1
    struct.pack_into("<HHHHII", data, 176, 1, 0, 0, 0, 0, 2)
    data[192:196] = b"\x12\x00\x0e\x00"
    data[12:32] = hashlib.sha1(data[32:]).digest()
    struct.pack_into("<I", data, 8, zlib.adler32(data[12:]) & 0xffffffff)
    return bytes(data)


def method_fixture(records):
    section = struct.pack("<H", len(records))
    for index, body in records:
        section += struct.pack("<II", index, len(body)) + body
    return struct.pack("<HHI", 2, 1, 8) + section


class StaticRecoveryTests(unittest.TestCase):
    def test_rc4_known_vector(self):
        self.assertEqual(recovery.rc4(b"Key", b"Plaintext").hex(), "bbf316e8d940af0ad3")

    def test_rc4_36_byte_key(self):
        key = bytes(range(36))
        plain = b"synthetic method bytes"
        self.assertEqual(recovery.rc4(key, recovery.rc4(key, plain)), plain)

    def test_rc4_rejects_empty_key(self):
        with self.assertRaises(ValueError):
            recovery.rc4(b"", b"x")

    def test_gcm_authentication(self):
        key, nonce = bytes(range(32)), bytes(range(12))
        blob = nonce + AESGCM(key).encrypt(nonce, b"synthetic records", None)
        self.assertEqual(recovery.decrypt_gcm(key, blob), b"synthetic records")
        with self.assertRaises(InvalidTag):
            recovery.decrypt_gcm(key, blob[:-1] + bytes([blob[-1] ^ 1]))

    def test_gcm_truncated(self):
        with self.assertRaises(ValueError):
            recovery.decrypt_gcm(bytes(32), bytes(28))

    def test_record_parser(self):
        body = bytes(range(4))
        self.assertEqual(recovery.parse_method_records(method_fixture([(7, body)])), [{7: body}])

    def test_record_parser_rejects_truncation(self):
        with self.assertRaises(ValueError):
            recovery.parse_method_records(method_fixture([(7, b"ab")])[:-1])

    def test_record_parser_rejects_duplicate(self):
        with self.assertRaises(ValueError):
            recovery.parse_method_records(method_fixture([(7, b"ab"), (7, b"cd")]))

    def test_record_parser_rejects_odd_size(self):
        with self.assertRaises(ValueError):
            recovery.parse_method_records(method_fixture([(7, b"a")]))

    def test_record_parser_rejects_invalid_section(self):
        with self.assertRaises(ValueError):
            recovery.parse_method_records(struct.pack("<HHI", 2, 1, 0))

    def test_record_parser_rejects_trailer(self):
        with self.assertRaises(ValueError):
            recovery.parse_method_records(method_fixture([]) + b"x")

    def test_dex_method_offsets(self):
        self.assertEqual(recovery.dex_code_offsets(dex_fixture()), {0: 176})

    def test_restore_changes_only_instructions_and_hashes(self):
        data, key, plain = dex_fixture(), bytes(range(32)), b"\x12\x10\x0e\x00"
        encrypted = recovery.rc4(key + struct.pack("<I", 0), plain)
        result = recovery.restore_methods(data, {0: encrypted}, key)
        self.assertEqual(result[192:196], plain)
        self.assertEqual(result[32:192], data[32:192])
        self.assertEqual(result[:8], data[:8])
        self.assertEqual(result[12:32], hashlib.sha1(result[32:]).digest())
        self.assertEqual(struct.unpack_from("<I", result, 8)[0], zlib.adler32(result[12:]) & 0xffffffff)
        self.assertEqual(data, dex_fixture())

    def test_restore_rejects_unmapped_method(self):
        with self.assertRaises(ValueError):
            recovery.restore_methods(dex_fixture(), {1: b"abcd"}, bytes(32))

    def test_restore_rejects_size_mismatch(self):
        with self.assertRaises(ValueError):
            recovery.restore_methods(dex_fixture(), {0: b"ab"}, bytes(32))

    def test_dex_rejects_bad_code_bounds(self):
        data = bytearray(dex_fixture())
        struct.pack_into("<I", data, 188, 100)
        with self.assertRaises(ValueError):
            recovery.dex_code_offsets(data)

    def test_dex_rejects_bad_class_bounds(self):
        data = bytearray(dex_fixture())
        struct.pack_into("<I", data, 100, len(data))
        with self.assertRaises(ValueError):
            recovery.dex_code_offsets(data)

    def test_uleb_overflow_and_truncation(self):
        for data in (b"\xff\xff\xff\xff\x10", b"\x80"):
            with self.assertRaises(ValueError):
                recovery.uleb(data, 0)

    def test_inspector_rejects_truncated_dex(self):
        with self.assertRaises(ValueError):
            inspector.dex_summary(b"dex\n035\0")

    def test_inspector_rejects_truncated_elf(self):
        with self.assertRaises(ValueError):
            inspector.elf_summary(b"\x7fELF\x02\x01")

    def test_normalize_only_entry_trampoline(self):
        data = bytearray(dex_fixture()) + bytes(8)
        struct.pack_into("<I", data, 32, len(data))
        struct.pack_into("<I", data, 104, len(data) - 152)
        struct.pack_into("<I", data, 188, 6)
        data[192:204] = b"\x29\0\x04\0\x0e\0\0\0\x29\0\xfe\xff"
        result, changed = normalizer.normalize(bytes(data))
        self.assertEqual(changed, [0])
        self.assertEqual(result[192:196], bytes(4))
        self.assertEqual(result[196:], data[196:])
        self.assertEqual(result[32:192], data[32:192])

    def test_normalize_preserves_nontrampoline(self):
        data = dex_fixture()
        self.assertEqual(normalizer.normalize(data), (data, []))

    def test_normalize_after_leading_nop(self):
        data = bytearray(dex_fixture()) + bytes(8)
        struct.pack_into("<I", data, 32, len(data))
        struct.pack_into("<I", data, 104, len(data) - 152)
        struct.pack_into("<I", data, 188, 6)
        data[192:204] = b"\0\0\x28\x03\x0e\0\0\0\x29\0\xfe\xff"
        result, changed = normalizer.normalize(bytes(data))
        self.assertEqual(changed, [0])
        self.assertEqual(result[192:196], bytes(4))
        self.assertEqual(result[196:], data[196:])

    def test_normalize_nop_in_trampoline(self):
        data = bytearray(dex_fixture()) + bytes(10)
        struct.pack_into("<I", data, 32, len(data))
        struct.pack_into("<I", data, 104, len(data) - 152)
        struct.pack_into("<I", data, 188, 7)
        data[192:206] = b"\x29\0\x04\0\x0e\0\0\0\0\0\x29\0\xfd\xff"
        result, changed = normalizer.normalize(bytes(data))
        self.assertEqual(changed, [0])
        self.assertEqual(result[192:196], bytes(4))
        self.assertEqual(result[196:], data[196:])

    def test_normalize_rejects_out_of_bounds_branch(self):
        data = bytearray(dex_fixture())
        data[192:196] = b"\x29\0\xff\x7f"
        with self.assertRaises(ValueError):
            normalizer.normalize(bytes(data))

    def test_chunk_recovery_and_bounds(self):
        key, signature, mask, magic = bytes(32), b"test", b"MASK", b"TESTMAGC"
        labels = b"directory", b"body"
        nonce, plain = bytes(12), b"synthetic archive"
        body_key = recovery.hmac256(key, labels[1] + signature)
        piece = nonce + AESGCM(body_key).encrypt(nonce, plain, None)

        def envelope(offset, length):
            directory = magic + struct.pack("<HHI", 2, 1, len(plain)) + hashlib.sha256(plain).digest()
            directory += struct.pack("<HIII", 0, offset, length, len(plain))
            directory_key = recovery.hmac256(key, labels[0] + signature)
            blob = nonce + AESGCM(directory_key).encrypt(nonce, directory, None)
            return piece + blob + recovery.xor_bytes(struct.pack(">I", len(blob)), mask)

        with patch.object(recovery, "envelope_literals", return_value=(mask, magic, *labels)):
            self.assertEqual(recovery.recover_dex_archive(b"", key, signature, envelope(0, len(piece))), (plain, 1))
            with self.assertRaises(ValueError):
                recovery.recover_dex_archive(b"", key, signature, envelope(1, len(piece)))


if __name__ == "__main__":
    unittest.main()
