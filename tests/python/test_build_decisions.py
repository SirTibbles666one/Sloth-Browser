#!/usr/bin/env python3
"""Harness checks for the DNS default (A23) and the release certificate."""
import contextlib
import hashlib
import importlib.util
import io
import struct
import subprocess
import sys
import tempfile
import unittest
import zipfile
import zlib
from pathlib import Path
from unittest import mock

sys.dont_write_bytecode = True
ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))
import dns_default

NEW = "b29c6c7f60d31209baf24014963a3630a0c087d0e8d81555a98206b3b2becab6"
OLD = "3d38d9070b9042b879eb96bbafe949e2dabbf8f6fc798bcc8d60149cd0a947af"


def seal(data):
    data = bytearray(data)
    data[12:32] = hashlib.sha1(data[32:]).digest()
    struct.pack_into("<I", data, 8, zlib.adler32(data[12:]))
    return bytes(data)


def string(data, offset):
    index = struct.unpack_from("<H", data, offset + 2)[0]
    table = struct.unpack_from("<I", data, 60)[0]
    p = struct.unpack_from("<I", data, table + index * 4)[0] + 1
    return bytes(data[p:data.index(0, p)]).decode()


def fixture():
    """A small stand-in with the same DEX offsets; the real base is not redistributed."""
    d = bytearray(0x766700)
    d[:8] = b"dex\n035\0"
    count, table = 0x9336, 0x70
    struct.pack_into("<II", d, 56, count, table)
    p = table + count * 4
    values = {0x8DC3: b"controld", 0x9284: b"device", 0x9335: b"dnsMode"}
    for i in range(count):
        struct.pack_into("<I", d, table + i * 4, p)
        if i in values:
            v = values[i]
            d[p:p + len(v) + 2] = bytes([len(v)]) + v + b"\0"
            p += len(v) + 2
    code = bytes.fromhex("d50e0008" "380e0500" "1a0ec38d" "2803" "080e3a00")
    d[0x76661C:0x76661C + len(code)] = code
    # Saved-settings reader: optString("dnsMode", "controld").
    d[0x765BDC:0x765BE4] = bytes.fromhex("1a033593" "1a06c38d")
    # The settings screen's Control D choice.
    d[0x7452FA:0x7452FE] = bytes.fromhex("1a03c38d")
    return seal(d)


def apk(path, dex):
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("AndroidManifest.xml", struct.pack("<I", 1108) + "1108".encode("utf-16-le"))
        if dex is not None:
            z.writestr("classes2.dex", dex)
        z.writestr("classes4.dex", b"old four")
        z.writestr("classes5.dex", b"old five")
    return path


class BuildDecisions(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.dir = Path(self.tmp.name)

    def package(self, dex):
        base = apk(self.dir / "base.apk", dex)
        four, five = self.dir / "four.dex", self.dir / "five.dex"
        four.write_bytes(b"new four")
        five.write_bytes(b"new five")
        out = self.dir / "out.apk"
        r = subprocess.run([sys.executable, "-B", str(ROOT / "tools/build_apk2.py"),
                            str(base), str(out), "1108", "1257", str(four), str(five)],
                           capture_output=True, text=True)
        return r, out

    def test_new_installs_default_to_device_dns(self):
        original = fixture()
        r, out = self.package(original)
        self.assertEqual(r.returncode, 0, r.stderr)
        with zipfile.ZipFile(out) as z:
            patched = z.read("classes2.dex")
            self.assertEqual(z.read("classes4.dex"), b"new four")
            self.assertEqual(z.read("classes5.dex"), b"new five")
        self.assertEqual(string(original, 0x766624), "controld")
        self.assertEqual(string(patched, 0x766624), "device")
        self.assertEqual(patched[12:32], hashlib.sha1(patched[32:]).digest())
        self.assertEqual(struct.unpack_from("<I", patched, 8)[0], zlib.adler32(patched[12:]))
        dns_default.verify(patched)

    def test_saved_settings_and_control_d_option_are_unchanged(self):
        original = fixture()
        patched = dns_default.patch(original)
        changed = [i for i in range(32, len(original)) if original[i] != patched[i]]
        self.assertTrue(changed)
        self.assertTrue(set(changed) <= {0x766626, 0x766627})
        self.assertEqual(string(patched, 0x765BE0), "controld")
        self.assertEqual(string(patched, 0x7452FA), "controld")

    def test_unexpected_or_missing_dex_is_refused(self):
        original = fixture()
        changed = bytearray(original)
        changed[0x766624] = 0
        corrupt = bytearray(original)
        corrupt[-1] ^= 1
        for data in (seal(changed), bytes(corrupt), b"dex\n035\0", dns_default.patch(original)):
            with self.assertRaises(SystemExit):
                dns_default.patch(data)
        r, _ = self.package(None)
        self.assertNotEqual(r.returncode, 0)
        self.assertIn("classes2.dex", r.stderr)

    def gate(self, cert, dex):
        spec = importlib.util.spec_from_file_location("ship_gate", ROOT / "audit/ship_gate.py")
        gate = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(gate)
        path = apk(self.dir / "gate.apk", dex)

        def run(args, **kwargs):
            text = f"Signer #1 certificate SHA-256 digest: {cert}\n"
            if "--verbose" in args:
                text = "Verified using v2 scheme (APK Signature Scheme v2): true\n" \
                       "Verified using v3 scheme (APK Signature Scheme v3): true\n"
            return subprocess.CompletedProcess(args, 0, stdout=text, stderr="")

        out = io.StringIO()
        code = 0
        with mock.patch.object(sys, "argv", ["ship_gate.py", str(path), "1108", str(ROOT / "src")]), \
             mock.patch.object(gate, "sdk_tool", return_value=Path("apksigner")), \
             mock.patch.object(gate, "version_of", return_value=("1108", "1108", None)), \
             mock.patch.object(gate.subprocess, "run", side_effect=run), \
             contextlib.redirect_stdout(out):
            try:
                gate.main()
            except SystemExit as e:
                code = e.code
        return code, out.getvalue()

    def test_ship_gate_checks_default_dns(self):
        _, old = self.gate(NEW, fixture())
        self.assertIn("FAIL    default DNS", old)
        _, new = self.gate(NEW, dns_default.patch(fixture()))
        self.assertIn("default DNS: ok device", new)
        _, missing = self.gate(NEW, None)
        self.assertIn("FAIL    default DNS", missing)

    def test_release_certificate_is_accepted(self):
        _, out = self.gate(NEW, dns_default.patch(fixture()))
        self.assertIn("certificate: ok b29c6c7f", out)

    def test_former_release_certificate_is_refused(self):
        code, out = self.gate(OLD, dns_default.patch(fixture()))
        self.assertNotEqual(code, 0)
        self.assertIn("certificate: FAIL 3d38d907", out)

    def test_release_docs_and_workflow_name_current_certificate(self):
        doc = (ROOT / "docs/RELEASING.md").read_text()
        current = doc.split("Signing continuity is not optional.", 1)[1].split("History,", 1)[0]
        self.assertIn(NEW, current)
        self.assertNotIn(OLD, doc)
        self.assertIn("| 1256 on | b29c6c7f... alone |", doc)
        workflow = (ROOT / ".github/workflows/release.yml").read_text()
        self.assertIn("The certificate must be b29c6c7f...b2becab6", workflow)
        self.assertIn("Signed with b29c6c7f...b2becab6.", workflow)
        self.assertNotIn("3d38", workflow)


if __name__ == "__main__":
    unittest.main()
