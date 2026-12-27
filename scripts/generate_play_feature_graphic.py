#!/usr/bin/env python3
"""Generates the 1024x500 Google Play Store Feature Graphic (32-bit RGBA PNG,
strictly neutral & Play-compliant) at branding/play-store-feature-1024x500.png.
"""

from __future__ import annotations

import base64
import pathlib
import shutil
import struct
import subprocess
import tempfile
import zlib

ROOT = pathlib.Path(__file__).resolve().parent.parent
BRANDING_DIR = ROOT / "branding"
OUT_PNG = BRANDING_DIR / "play-store-feature-1024x500.png"


def ensure_rgba32_png(png_path: pathlib.Path) -> tuple[int, int, int]:
    raw = png_path.read_bytes()
    assert raw[:8] == b"\x89PNG\r\n\x1a\n"
    pos = 8
    ihdr = None
    idat_parts: list[bytes] = []
    while pos < len(raw):
        length, ctype = struct.unpack(">I4s", raw[pos : pos + 8])
        cdata = raw[pos + 8 : pos + 8 + length]
        pos += 12 + length
        if ctype == b"IHDR":
            ihdr = cdata
        elif ctype == b"IDAT":
            idat_parts.append(cdata)
        elif ctype == b"IEND":
            break
    assert ihdr is not None
    w, h, bit_depth, color_type, comp, filt, interlace = struct.unpack(">IIBBBBB", ihdr)
    assert (w, h) == (1024, 500), f"Expected 1024x500, got {w}x{h}"
    if color_type == 6:
        return w, h, color_type
    assert color_type == 2 and bit_depth == 8 and interlace == 0

    decompressed = zlib.decompress(b"".join(idat_parts))
    bpp = 3
    stride = w * bpp
    prev = bytearray(stride)
    rgba_rows = bytearray()
    offset = 0
    for _ in range(h):
        ftype = decompressed[offset]
        offset += 1
        row = bytearray(decompressed[offset : offset + stride])
        offset += stride
        if ftype == 1:
            for i in range(bpp, stride):
                row[i] = (row[i] + row[i - bpp]) & 0xFF
        elif ftype == 2:
            for i in range(stride):
                row[i] = (row[i] + prev[i]) & 0xFF
        elif ftype == 3:
            for i in range(stride):
                a = row[i - bpp] if i >= bpp else 0
                row[i] = (row[i] + ((a + prev[i]) >> 1)) & 0xFF
        elif ftype == 4:
            for i in range(stride):
                a = row[i - bpp] if i >= bpp else 0
                b = prev[i]
                c = prev[i - bpp] if i >= bpp else 0
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                pr = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                row[i] = (row[i] + pr) & 0xFF
        prev = row
        rgba_rows.append(0)
        for i in range(0, stride, 3):
            rgba_rows.extend((row[i], row[i + 1], row[i + 2], 255))

    def chunk(ctype: bytes, data: bytes) -> bytes:
        return struct.pack(">I", len(data)) + ctype + data + struct.pack(">I", zlib.crc32(ctype + data) & 0xFFFFFFFF)

    new_ihdr = struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)
    new_idat = zlib.compress(bytes(rgba_rows), level=9)
    png_path.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", new_ihdr) + chunk(b"IDAT", new_idat) + chunk(b"IEND", b""))
    return w, h, 6


def data_uri(path: pathlib.Path, mime: str) -> str:
    b64 = base64.b64encode(path.read_bytes()).decode("ascii")
    return f"data:{mime};base64,{b64}"


def main() -> None:
    chrome_candidates = [
        shutil.which("chrome"),
        shutil.which("chromium"),
        shutil.which("msedge"),
        r"C:\Program Files\Google\Chrome\Application\chrome.exe",
        r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
        r"C:\Program Files\Microsoft\Edge\Application\msedge.exe",
    ]
    browser = next((c for c in chrome_candidates if c and pathlib.Path(c).is_file()), None)
    if not browser:
        raise SystemExit("No headless Chromium/Edge browser found.")

    logo_uri = data_uri(BRANDING_DIR / "netcat-ng-logo.svg", "image/svg+xml")
    shot_primary = data_uri(BRANDING_DIR / "screenshots" / "pixel8-play" / "play_02_stream_connected.png", "image/png")
    shot_secondary = data_uri(BRANDING_DIR / "screenshots" / "pixel8-live" / "14_terminal_dual_dark.png", "image/png")

    html = f"""<!doctype html>
<html>
<head>
<meta charset="utf-8">
<style>
  * {{ box-sizing: border-box; }}
  html, body {{
    margin: 0;
    padding: 0;
    width: 1024px;
    height: 500px;
    overflow: hidden;
    font-family: 'Segoe UI', system-ui, -apple-system, Roboto, sans-serif;
    color: #FFFFFF;
  }}
  .canvas {{
    position: relative;
    width: 1024px;
    height: 500px;
    background:
      radial-gradient(ellipse 68% 85% at 80% 35%, rgba(0, 232, 186, 0.24), transparent 62%),
      radial-gradient(ellipse 62% 88% at 18% 12%, rgba(67, 120, 255, 0.56), transparent 65%),
      linear-gradient(142deg, #001F5C 0%, #003791 36%, #1039B2 64%, #050D21 100%);
    display: flex;
    align-items: center;
    padding: 0 58px;
  }}
  .left {{
    width: 556px;
    z-index: 3;
  }}
  .brand-row {{
    display: flex;
    align-items: center;
    gap: 18px;
    margin-bottom: 18px;
  }}
  .logo {{
    width: 78px;
    height: 78px;
    border-radius: 20px;
    box-shadow: 0 12px 32px rgba(0, 12, 42, 0.52), 0 0 0 1.5px rgba(135, 190, 255, 0.42);
  }}
  .badge {{
    display: inline-flex;
    align-items: center;
    gap: 8px;
    padding: 6px 14px;
    border-radius: 999px;
    background: rgba(255, 255, 255, 0.13);
    border: 1px solid rgba(107, 179, 255, 0.36);
    font-size: 13px;
    font-weight: 700;
    letter-spacing: 0.04em;
    color: #DCEBFF;
  }}
  .dot {{
    width: 8px;
    height: 8px;
    border-radius: 50%;
    background: #00E8BA;
    box-shadow: 0 0 10px #00E8BA;
  }}
  h1 {{
    margin: 0 0 8px;
    font-size: 56px;
    font-weight: 800;
    line-height: 1.04;
    letter-spacing: -0.03em;
  }}
  .subtitle-accent {{
    font-size: 28px;
    font-weight: 800;
    letter-spacing: -0.02em;
    background: linear-gradient(90deg, #9AD0FF 0%, #00E8BA 100%);
    -webkit-background-clip: text;
    background-clip: text;
    color: transparent;
    margin: 0 0 14px;
  }}
  .desc {{
    margin: 0 0 22px;
    font-size: 17px;
    line-height: 1.48;
    color: rgba(235, 243, 255, 0.9);
    max-width: 500px;
  }}
  .cli {{
    display: inline-flex;
    align-items: center;
    gap: 10px;
    padding: 10px 16px;
    border-radius: 14px;
    background: rgba(3, 10, 28, 0.68);
    border: 1px solid rgba(107, 179, 255, 0.34);
    font-family: Consolas, 'Cascadia Mono', monospace;
    font-size: 14.5px;
    color: #9ED1FF;
    margin-bottom: 18px;
  }}
  .cli-p {{ color: #00E8BA; font-weight: 700; }}
  .chips {{
    display: flex;
    gap: 10px;
  }}
  .chip {{
    padding: 6px 13px;
    border-radius: 999px;
    background: rgba(5, 13, 33, 0.48);
    border: 1px solid rgba(135, 190, 255, 0.28);
    font-size: 12.5px;
    font-weight: 700;
    color: #E5EFFF;
  }}
  .right {{
    position: absolute;
    right: 36px;
    top: 28px;
    width: 400px;
    height: 472px;
    z-index: 2;
  }}
  .phone {{
    position: absolute;
    border-radius: 28px;
    padding: 6px;
    background: linear-gradient(155deg, #324D8E 0%, #0A1328 100%);
    border: 1.5px solid rgba(140, 194, 255, 0.42);
    box-shadow: 0 24px 60px rgba(0, 6, 24, 0.68);
  }}
  .phone img {{
    display: block;
    width: 100%;
    border-radius: 22px;
  }}
  .p1 {{
    width: 214px;
    left: 24px;
    top: 10px;
    transform: rotate(-2.5deg);
    z-index: 3;
  }}
  .p2 {{
    width: 192px;
    right: 10px;
    top: 52px;
    transform: rotate(4.5deg);
    z-index: 2;
    opacity: 0.94;
  }}
  .wave {{
    position: absolute;
    left: 0;
    right: 0;
    bottom: 0;
    width: 1024px;
    height: 42px;
    opacity: 0.32;
    z-index: 1;
  }}
</style>
</head>
<body>
  <div class="canvas">
    <div class="left">
      <div class="brand-row">
        <img class="logo" src="{logo_uri}" alt="Netcat NG" />
        <div class="badge"><span class="dot"></span>OPEN SOURCE · ZERO SERVERS</div>
      </div>
      <h1>Netcat NG</h1>
      <div class="subtitle-accent">TCP &amp; ELF Stream</div>
      <p class="desc">Modern raw TCP/UDP binary streaming, chained flows, nc -l listener, and live UTF-8 / HEX socket console.</p>
      <div class="cli"><span class="cli-p">$</span> nc -N 192.168.1.50 9021 &lt; firmware.elf</div>
      <div class="chips">
        <span class="chip">SHA-256 Verified</span>
        <span class="chip">Wi-Fi LAN Binding</span>
        <span class="chip">Material 3 Expressive</span>
      </div>
    </div>

    <div class="right">
      <div class="phone p1"><img src="{shot_primary}" alt="Stream Connected Light" /></div>
      <div class="phone p2"><img src="{shot_secondary}" alt="Terminal Dual HEX" /></div>
    </div>

    <svg class="wave" viewBox="0 0 1024 42" fill="none">
      <path d="M0 24 Q 32 6, 64 24 T 128 24 T 192 24 T 256 24 T 320 24 T 384 24 T 448 24 T 512 24 T 576 24 T 640 24 T 704 24 T 768 24 T 832 24 T 896 24 T 960 24 T 1024 24"
            stroke="#00E8BA" stroke-width="4" stroke-linecap="round" />
    </svg>
  </div>
</body>
</html>
"""

    with tempfile.TemporaryDirectory() as td:
        html_file = pathlib.Path(td) / "feature.html"
        html_file.write_text(html, encoding="utf-8")
        subprocess.run(
            [
                browser,
                "--headless=new",
                "--disable-gpu",
                "--hide-scrollbars",
                "--force-device-scale-factor=1",
                "--window-size=1024,500",
                f"--screenshot={OUT_PNG}",
                html_file.as_uri(),
            ],
            check=True,
        )

    w, h, ct = ensure_rgba32_png(OUT_PNG)
    print(f"[WROTE] {OUT_PNG.relative_to(ROOT)} ({w}x{h}, 32-bit RGBA color_type={ct}, {OUT_PNG.stat().st_size / 1024:.1f} KiB)")


if __name__ == "__main__":
    main()
