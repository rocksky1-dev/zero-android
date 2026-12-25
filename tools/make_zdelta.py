#!/usr/bin/env python3
"""
Create a bit-exact ZDELTA1 patch (.zdelta) between two signed APKs.
Matching byte ranges (unchanged native libs, resources, assets) become tiny OP_COPY
records pointing into the installed APK; changed regions become OP_LITERAL bytes.
The entire op stream is gzip-compressed so untouched APKs shrink to a few MB.

Format (inside gzip stream):
  8 bytes:  magic b"ZDELTA1\\x00"
  32 bytes: base_sha256
  32 bytes: target_sha256
  8 bytes:  target_size (uint64 big-endian)
  4 bytes:  op_count    (uint32 big-endian)
  Repeated op_count times:
    1 byte  op_type: 1 = COPY (uint64 src_off, uint32 len), 2 = LITERAL (uint32 len, raw bytes)
"""
import gzip
import hashlib
import struct
import sys
import zipfile

MAGIC = b"ZDELTA1\x00"
OP_COPY = 1
OP_LITERAL = 2
MIN_COPY = 64


def sha256_bytes(data: bytes) -> bytes:
    return hashlib.sha256(data).digest()


def index_apk_chunks(old_path: str, old_data: bytes):
    """Map exact ZIP entry raw-data blobs (and 4KB blocks) -> offsets in old_data."""
    entries = {}
    with zipfile.ZipFile(old_path, "r") as zf:
        for info in zf.infolist():
            if info.compress_size < MIN_COPY:
                continue
            # Local file header ends at header_offset + 30 + fname_len + extra_len
            off = info.header_offset
            if off + 30 > len(old_data):
                continue
            fn_len, ex_len = struct.unpack_from("<HH", old_data, off + 26)
            data_off = off + 30 + fn_len + ex_len
            data_end = data_off + info.compress_size
            if data_end <= len(old_data):
                key = (info.filename, info.CRC, info.compress_size)
                entries[key] = (data_off, info.compress_size)
    return entries


def build_ops(old_path: str, new_path: str, old_data: bytes, new_data: bytes):
    old_entries = index_apk_chunks(old_path, old_data)

    # Collect matching spans (new_start, new_end, old_start) from ZIP entry payload matches
    matches = []
    with zipfile.ZipFile(new_path, "r") as zf:
        for info in zf.infolist():
            if info.compress_size < MIN_COPY:
                continue
            key = (info.filename, info.CRC, info.compress_size)
            if key not in old_entries:
                continue
            off = info.header_offset
            if off + 30 > len(new_data):
                continue
            fn_len, ex_len = struct.unpack_from("<HH", new_data, off + 26)
            n_start = off + 30 + fn_len + ex_len
            n_end = n_start + info.compress_size
            o_start, o_len = old_entries[key]
            if n_end <= len(new_data) and new_data[n_start:n_end] == old_data[o_start:o_start + o_len]:
                matches.append((n_start, n_end, o_start))

    # Sort and merge non-overlapping matches
    matches.sort(key=lambda m: m[0])
    ops = []
    pos = 0

    def emit_literal(start: int, end: int):
        while start < end:
            chunk_end = min(end, start + 1024 * 1024)
            ops.append((OP_LITERAL, new_data[start:chunk_end]))
            start = chunk_end

    for n_start, n_end, o_start in matches:
        if n_start < pos:
            continue
        if n_start > pos:
            emit_literal(pos, n_start)
        length = n_end - n_start
        ops.append((OP_COPY, o_start, length))
        pos = n_end

    if pos < len(new_data):
        emit_literal(pos, len(new_data))

    return ops


def make_zdelta(old_path: str, new_path: str, out_path: str):
    with open(old_path, "rb") as f:
        old_data = f.read()
    with open(new_path, "rb") as f:
        new_data = f.read()

    ops = build_ops(old_path, new_path, old_data, new_data)
    with gzip.open(out_path, "wb", compresslevel=6) as gz:
        gz.write(MAGIC)
        gz.write(sha256_bytes(old_data))
        gz.write(sha256_bytes(new_data))
        gz.write(struct.pack(">QI", len(new_data), len(ops)))
        for op in ops:
            if op[0] == OP_COPY:
                gz.write(struct.pack(">BQI", OP_COPY, op[1], op[2]))
            else:
                payload = op[1]
                gz.write(struct.pack(">BI", OP_LITERAL, len(payload)))
                gz.write(payload)

    import os
    old_mb = len(old_data) / (1024 * 1024)
    new_mb = len(new_data) / (1024 * 1024)
    zd_mb = os.path.getsize(out_path) / (1024 * 1024)
    saved = (1.0 - (os.path.getsize(out_path) / max(1, len(new_data)))) * 100.0
    print(f"ZDELTA1 created: {out_path} ({zd_mb:.2f} MB vs {new_mb:.2f} MB full, saved {saved:.1f}%, {len(ops)} ops, base={old_mb:.2f} MB)")


def verify_zdelta(old_path: str, delta_path: str, out_path: str):
    with open(old_path, "rb") as f:
        old_data = f.read()
    old_sha = sha256_bytes(old_data)

    with gzip.open(delta_path, "rb") as gz:
        magic = gz.read(8)
        assert magic == MAGIC, f"Bad magic: {magic!r}"
        base_sha = gz.read(32)
        target_sha = gz.read(32)
        assert base_sha == old_sha, "Base APK SHA-256 mismatch"
        target_size, op_count = struct.unpack(">QI", gz.read(12))
        h = hashlib.sha256()
        written = 0
        with open(out_path, "wb") as out:
            for _ in range(op_count):
                op_type = struct.unpack(">B", gz.read(1))[0]
                if op_type == OP_COPY:
                    src_off, length = struct.unpack(">QI", gz.read(12))
                    chunk = old_data[src_off:src_off + length]
                    out.write(chunk)
                    h.update(chunk)
                    written += length
                elif op_type == OP_LITERAL:
                    length = struct.unpack(">I", gz.read(4))[0]
                    chunk = gz.read(length)
                    out.write(chunk)
                    h.update(chunk)
                    written += length
                else:
                    raise ValueError(f"Unknown op: {op_type}")
        assert written == target_size, f"Size mismatch: {written} != {target_size}"
        assert h.digest() == target_sha, "Target SHA-256 mismatch"
    print(f"ZDELTA1 verified OK: {out_path} ({written} bytes, SHA-256 match)")


if __name__ == "__main__":
    if len(sys.argv) == 4:
        make_zdelta(sys.argv[1], sys.argv[2], sys.argv[3])
    elif len(sys.argv) == 5 and sys.argv[1] == "--verify":
        verify_zdelta(sys.argv[2], sys.argv[3], sys.argv[4])
    else:
        print("Usage: make_zdelta.py <old.apk> <new.apk> <out.zdelta>", file=sys.stderr)
        print("       make_zdelta.py --verify <old.apk> <patch.zdelta> <rebuilt.apk>", file=sys.stderr)
        sys.exit(2)
