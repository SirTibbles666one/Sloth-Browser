#!/usr/bin/env python3
"""Make the phone's own DNS setting the default for new installs (A23).

In the pinned 1108 base, classes2.dex holds SlothSettings. Its Kotlin default constructor
sets dnsMode to "controld". A fresh install has no saved settings, and
SlothSettings$Companion.from(null) returns those defaults.

Only that one const-string changes, to the existing string "device". Saved settings are read
by the unchanged from() code: every value it saved is kept, including an explicit "controld".
The fallback for old saved JSON that has no dnsMode also stays as it was.
"""
import hashlib
import struct
import zlib

# SlothSettings synthetic default constructor, instruction 0062: const-string v14, "controld".
OFFSET = 0x766624
START = OFFSET - 8
BEFORE = bytes.fromhex("d50e0008" "380e0500" "1a0ec38d" "2803" "080e3a00")
AFTER = bytes.fromhex("d50e0008" "380e0500" "1a0e8492" "2803" "080e3a00")


def _string(data, index):
    count, offset = struct.unpack_from("<II", data, 56)
    if index >= count:
        raise SystemExit("classes2.dex: DNS string index is out of range")
    p = struct.unpack_from("<I", data, offset + 4 * index)[0]
    while data[p] & 0x80:
        p += 1
    p += 1
    end = data.index(0, p)
    return bytes(data[p:end])


def _integrity(data):
    return (bytes(data[12:32]) == hashlib.sha1(data[32:]).digest()
            and struct.unpack_from("<I", data, 8)[0] == zlib.adler32(data[12:]))


def _check(data, expected):
    try:
        if len(data) < START + len(expected) or bytes(data[:4]) != b"dex\n":
            raise SystemExit("classes2.dex: not the expected DEX file")
        if bytes(data[START:START + len(expected)]) != expected:
            raise SystemExit("classes2.dex: unexpected DNS default code; refusing to continue")
        if _string(data, 0x8DC3) != b"controld" or _string(data, 0x9284) != b"device":
            raise SystemExit("classes2.dex: unexpected DNS strings; refusing to continue")
        if not _integrity(data):
            raise SystemExit("classes2.dex: invalid DEX checksum or signature")
    except (struct.error, IndexError, ValueError) as e:
        raise SystemExit(f"classes2.dex: malformed DEX file ({e})")


def patch(data):
    _check(data, BEFORE)
    out = bytearray(data)
    out[START:START + len(AFTER)] = AFTER
    out[12:32] = hashlib.sha1(out[32:]).digest()
    struct.pack_into("<I", out, 8, zlib.adler32(out[12:]))
    return bytes(out)


def verify(data):
    _check(data, AFTER)
