"""앱 아이콘 (docs/icon-192.png, icon-512.png) 만들기 — 외부 라이브러리 없이. 남색 바탕 + 흰 쿼드콥터."""
import math, struct, zlib, sys
from pathlib import Path

BG = (31, 78, 120); FG = (255, 255, 255); ACC = (245, 165, 36)

def shape(x, y):
    """0~1 좌표에서 (r,g,b) 반환. 바깥(둥근 모서리 밖)은 None"""
    r = 0.2
    cx, cy = min(max(x, r), 1 - r), min(max(y, r), 1 - r)
    if (x - cx) ** 2 + (y - cy) ** 2 > r * r:
        return None
    # 쿼드콥터: 대각선 팔 + 네 개의 프로펠러 고리 + 가운데 몸통
    px, py = x - 0.5, y - 0.5
    for sx in (-1, 1):
        for sy in (-1, 1):
            ox, oy = 0.22 * sx, 0.22 * sy
            dd = math.hypot(px - ox, py - oy)
            if 0.095 < dd < 0.135:
                return FG
            # 팔
            t = (px * sx + py * sy) / 2 ** .5
            n = abs(px * sy - py * sx) / 2 ** .5
            if 0 < t < 0.29 and n < 0.028:
                return FG
    if abs(px) < 0.085 and abs(py) < 0.085:
        return ACC
    return BG

def png(size, path):
    ss = 4
    rows = []
    for j in range(size):
        row = bytearray([0])
        for i in range(size):
            acc = [0, 0, 0, 0]
            for a in range(ss):
                for b in range(ss):
                    c = shape((i + (a + .5) / ss) / size, (j + (b + .5) / ss) / size)
                    if c:
                        acc[0] += c[0]; acc[1] += c[1]; acc[2] += c[2]; acc[3] += 255
            n = ss * ss
            alpha = acc[3] // n
            cov = acc[3] // 255 or 1
            row += bytes([acc[0] // cov, acc[1] // cov, acc[2] // cov, alpha])
        rows.append(bytes(row))
    raw = zlib.compress(b"".join(rows), 9)
    def chunk(t, d): return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
    Path(path).write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0))
                           + chunk(b"IDAT", raw) + chunk(b"IEND", b""))

out = Path(sys.argv[1] if len(sys.argv) > 1 else "docs")
png(192, out / "icon-192.png"); png(512, out / "icon-512.png")
