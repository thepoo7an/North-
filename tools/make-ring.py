#!/usr/bin/env python3
"""Draws North's shutter ring as a PNG with alpha, from pure geometry.

No image libraries: it renders a supersampled coverage mask and writes the PNG itself, so
the mark is identical everywhere (CI included) and stays crisp at any size.

  make-ring.py OUT.png [SIZE] [OUTER_R] [THICKNESS]
"""
import struct
import sys
import zlib


def ring_png(path: str, size: int = 1024, outer: float = 384.0, thickness: float = 68.0) -> None:
    cx = cy = size / 2.0
    inner = outer - thickness
    ss = 3                      # 3x3 supersampling for smooth edges
    rows = []
    for y in range(size):
        row = bytearray()
        for x in range(size):
            hits = 0
            for sy in range(ss):
                for sx in range(ss):
                    px = x + (sx + 0.5) / ss - cx
                    py = y + (sy + 0.5) / ss - cy
                    d2 = px * px + py * py
                    if inner * inner <= d2 <= outer * outer:
                        hits += 1
            a = int(255 * hits / (ss * ss) + 0.5)
            row += bytes((255, 255, 255, a))
        rows.append(bytes(row))

    raw = b"".join(b"\x00" + r for r in rows)

    def chunk(tag: bytes, data: bytes) -> bytes:
        return (struct.pack(">I", len(data)) + tag + data
                + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF))

    png = (b"\x89PNG\r\n\x1a\n"
           + chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0))
           + chunk(b"IDAT", zlib.compress(raw, 9))
           + chunk(b"IEND", b""))
    with open(path, "wb") as f:
        f.write(png)


if __name__ == "__main__":
    out = sys.argv[1] if len(sys.argv) > 1 else "ring.png"
    size = int(sys.argv[2]) if len(sys.argv) > 2 else 1024
    outer = float(sys.argv[3]) if len(sys.argv) > 3 else 384.0
    thick = float(sys.argv[4]) if len(sys.argv) > 4 else 68.0
    ring_png(out, size, outer, thick)
    print(f"{out}: {size}x{size} ring outer={outer} thick={thick}")
