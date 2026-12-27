#!/usr/bin/env python3
"""Generates framed 1080x1920 (9:16) Google Play Store phone screenshots
(32-bit RGBA PNG, 100% neutral & Play-compliant) in branding/screenshots/play-store/.

Uses headless Chromium/Edge (same pipeline as generate_play_feature_graphic.py)
for razor-sharp typography, Cobalt/Midnight Material 3 Expressive gradients, and
rounded Pixel device bezels with zero external Python dependencies.
"""

from __future__ import annotations

import base64
import pathlib
import shutil
import struct
import subprocess
import tempfile
import zlib
from dataclasses import dataclass

ROOT = pathlib.Path(__file__).resolve().parent.parent
BRANDING_DIR = ROOT / "branding"
SCREENSHOTS_DIR = BRANDING_DIR / "screenshots"
OUT_DIR = SCREENSHOTS_DIR / "play-store"

CANVAS_W = 1080
CANVAS_H = 1920


@dataclass(frozen=True)
class SlideSpec:
    output_name: str
    source_rel: str
    eyebrow: str
    headline_line1: str
    headline_line2: str
    subtitle: str
    bg_css: str
    accent_hex: str
    is_dark: bool = False


SLIDES: list[SlideSpec] = [
    SlideSpec(
        output_name="01_play_stream_library.png",
        source_rel="pixel8-play/play_02_stream_connected.png",
        eyebrow="RAW TCP & ELF STREAMING",
        headline_line1="Stream Local Files",
        headline_line2="& GitHub ELFs",
        subtitle="One-tap Quick Flows, live RTT probe & version-pinned releases",
        bg_css=(
            "radial-gradient(ellipse 88% 46% at 50% 0%, rgba(67, 120, 255, 0.18), transparent 68%),"
            "radial-gradient(ellipse 74% 44% at 88% 86%, rgba(0, 232, 186, 0.20), transparent 64%),"
            "linear-gradient(170deg, #F9FBFF 0%, #EFF4FF 44%, #E6EEFF 78%, #F5F9FF 100%)"
        ),
        accent_hex="#00B894",
        is_dark=False,
    ),
    SlideSpec(
        output_name="02_play_transfer_wavy.png",
        source_rel="pixel8-play/play_03_stream_transfer_active.png",
        eyebrow="MATERIAL 3 EXPRESSIVE",
        headline_line1="Live Wavy Progress",
        headline_line2="& Throughput",
        subtitle="Zero-buffering raw TCP streaming with foreground tracking",
        bg_css=(
            "radial-gradient(ellipse 80% 44% at 18% 6%, rgba(0, 232, 186, 0.20), transparent 64%),"
            "radial-gradient(ellipse 84% 50% at 84% 22%, rgba(67, 120, 255, 0.16), transparent 68%),"
            "linear-gradient(170deg, #F8FAFF 0%, #EEF4FF 46%, #E7F0FF 80%, #F4F8FF 100%)"
        ),
        accent_hex="#00B894",
        is_dark=False,
    ),
    SlideSpec(
        output_name="03_play_transfer_verified.png",
        source_rel="pixel8-play/play_04_stream_transfer_completed.png",
        eyebrow="INTEGRITY GUARANTEED",
        headline_line1="End-to-End",
        headline_line2="SHA-256 Verified",
        subtitle="TOFU release hash pinning, digest checks & one-tap hash copy",
        bg_css=(
            "radial-gradient(ellipse 82% 46% at 76% 6%, rgba(0, 212, 168, 0.22), transparent 64%),"
            "radial-gradient(ellipse 84% 50% at 16% 86%, rgba(67, 120, 255, 0.16), transparent 68%),"
            "linear-gradient(170deg, #F7FCFB 0%, #EEF5FF 44%, #E6EFFC 78%, #F4F9FF 100%)"
        ),
        accent_hex="#00A884",
        is_dark=False,
    ),
    SlideSpec(
        output_name="04_play_terminal_dual.png",
        source_rel="pixel8-live/14_terminal_dual_dark.png",
        eyebrow="OPENBSD NC / NCAT COMPATIBLE",
        headline_line1="Dual UTF-8 & HEX",
        headline_line2="Socket Terminal",
        subtitle="TCP/UDP, IPv6, TLS, SOCKS5/HTTP proxy & quick macros",
        bg_css=(
            "radial-gradient(ellipse 85% 44% at 50% 4%, rgba(40, 96, 240, 0.55), transparent 66%),"
            "radial-gradient(ellipse 70% 42% at 15% 88%, rgba(0, 232, 186, 0.22), transparent 64%),"
            "linear-gradient(170deg, #040C24 0%, #091E54 38%, #0B2A78 68%, #030816 100%)"
        ),
        accent_hex="#7CC2FF",
        is_dark=True,
    ),
    SlideSpec(
        output_name="05_play_listen_ipv6.png",
        source_rel="pixel8-play/play_06_listen_dark.png",
        eyebrow="DUAL-STACK LAN LISTENER",
        headline_line1="Listen (nc -l / -k)",
        headline_line2="Over IPv4 & IPv6",
        subtitle="Receive streams directly to file with QR, mDNS & CLI copy",
        bg_css=(
            "radial-gradient(ellipse 80% 44% at 82% 8%, rgba(124, 194, 255, 0.40), transparent 64%),"
            "radial-gradient(ellipse 75% 46% at 18% 82%, rgba(0, 232, 186, 0.22), transparent 64%),"
            "linear-gradient(170deg, #030B20 0%, #082362 40%, #0E3494 70%, #030918 100%)"
        ),
        accent_hex="#00E8BA",
        is_dark=True,
    ),
    SlideSpec(
        output_name="06_play_presets_manager.png",
        source_rel="pixel8-play/play_05_hosts_presets_manager.png",
        eyebrow="PORTABLE .NCNG.JSON PACKS",
        headline_line1="Import, Cherry-Pick",
        headline_line2="& Share Presets",
        subtitle="Clipboard, HTTPS URL or file import with one-tap URL refresh",
        bg_css=(
            "radial-gradient(ellipse 86% 46% at 30% 4%, rgba(67, 120, 255, 0.18), transparent 66%),"
            "radial-gradient(ellipse 74% 46% at 84% 88%, rgba(0, 232, 186, 0.19), transparent 64%),"
            "linear-gradient(170deg, #F9FBFF 0%, #EEF3FF 44%, #E6EEFF 78%, #F6F9FF 100%)"
        ),
        accent_hex="#00B894",
        is_dark=False,
    ),
    SlideSpec(
        output_name="07_play_hosts_scanner.png",
        source_rel="pixel8-live/07_hosts_endpoints.png",
        eyebrow="ZERO-LOCATION DISCOVERY",
        headline_line1="Fast LAN Scanner",
        headline_line2="& Live RTT Ping",
        subtitle="Forced Wi-Fi LAN routing — zero GPS or background tracking",
        bg_css=(
            "radial-gradient(ellipse 82% 46% at 72% 6%, rgba(67, 120, 255, 0.17), transparent 66%),"
            "radial-gradient(ellipse 76% 46% at 18% 86%, rgba(0, 232, 186, 0.20), transparent 64%),"
            "linear-gradient(170deg, #F8FAFF 0%, #EFF4FF 44%, #E7F0FF 80%, #F5F9FF 100%)"
        ),
        accent_hex="#00B894",
        is_dark=False,
    ),
    SlideSpec(
        output_name="08_play_onboarding_modes.png",
        source_rel="pixel8-play/play_01_onboarding.png",
        eyebrow="OPEN SOURCE · ZERO SERVERS",
        headline_line1="Simple Sender or",
        headline_line2="Pro Netcat Toolkit",
        subtitle="Apache-2.0, zero analytics — customize modules anytime",
        bg_css=(
            "radial-gradient(ellipse 86% 46% at 50% 4%, rgba(67, 120, 255, 0.18), transparent 68%),"
            "radial-gradient(ellipse 76% 44% at 84% 88%, rgba(0, 232, 186, 0.20), transparent 64%),"
            "linear-gradient(170deg, #FAFCFF 0%, #EFF4FF 46%, #E6EEFF 80%, #F6F9FF 100%)"
        ),
        accent_hex="#00B894",
        is_dark=False,
    ),
]


def ensure_rgba32_png(png_path: pathlib.Path, expected_w: int, expected_h: int) -> tuple[int, int, int]:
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
    assert (w, h) == (expected_w, expected_h), f"Expected {expected_w}x{expected_h}, got {w}x{h}"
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


def data_uri(path: pathlib.Path, mime: str = "image/png") -> str:
    b64 = base64.b64encode(path.read_bytes()).decode("ascii")
    return f"data:{mime};base64,{b64}"


def render_html(spec: SlideSpec, shot_uri: str) -> str:
    if spec.is_dark:
        eyebrow_bg = "rgba(255, 255, 255, 0.12)"
        eyebrow_border = "rgba(135, 190, 255, 0.36)"
        eyebrow_color = "#E2F0FF"
        dot_shadow = f"0 0 14px {spec.accent_hex}"
        h1_color = "#FFFFFF"
        h1_shadow = "0 6px 26px rgba(0, 10, 36, 0.42)"
        h1_accent_grad = "linear-gradient(90deg, #B3DCFF 0%, #00E8BA 100%)"
        subtitle_color = "rgba(232, 242, 255, 0.90)"
        glow_bg = "radial-gradient(ellipse 60% 55% at 50% 48%, rgba(67, 120, 255, 0.32), transparent 72%)"
        phone_bg = "linear-gradient(155deg, #3C5AA6 0%, #111D3B 35%, #070E20 100%)"
        phone_border = "rgba(152, 202, 255, 0.46)"
        phone_shadow = (
            "0 42px 96px rgba(0, 6, 24, 0.72), "
            "0 10px 30px rgba(0, 14, 48, 0.50), "
            "inset 0 1px 1px rgba(255, 255, 255, 0.22)"
        )
        screen_bg = "#050D21"
        wave_stroke = "#00E8BA"
        wave_opacity = "0.24"
    else:
        eyebrow_bg = "rgba(18, 64, 191, 0.08)"
        eyebrow_border = "rgba(18, 64, 191, 0.22)"
        eyebrow_color = "#0E2E8C"
        dot_shadow = f"0 0 10px rgba(0, 184, 148, 0.45)"
        h1_color = "#0B1B3F"
        h1_shadow = "none"
        h1_accent_grad = "linear-gradient(90deg, #003791 0%, #1240BF 58%, #00A884 100%)"
        subtitle_color = "#3B4F75"
        glow_bg = "radial-gradient(ellipse 62% 56% at 50% 50%, rgba(18, 64, 191, 0.14), transparent 72%)"
        phone_bg = "linear-gradient(155deg, #32436B 0%, #172038 42%, #0D1426 100%)"
        phone_border = "rgba(18, 64, 191, 0.26)"
        phone_shadow = (
            "0 36px 84px rgba(10, 32, 92, 0.24), "
            "0 10px 26px rgba(10, 32, 92, 0.13), "
            "inset 0 1px 1px rgba(255, 255, 255, 0.28)"
        )
        screen_bg = "#FFFFFF"
        wave_stroke = "#1240BF"
        wave_opacity = "0.18"

    return f"""<!doctype html>
<html>
<head>
<meta charset="utf-8">
<style>
  * {{ box-sizing: border-box; }}
  html, body {{
    margin: 0;
    padding: 0;
    width: {CANVAS_W}px;
    height: {CANVAS_H}px;
    overflow: hidden;
    font-family: 'Segoe UI', system-ui, -apple-system, Roboto, sans-serif;
    color: {h1_color};
  }}
  .canvas {{
    position: relative;
    width: {CANVAS_W}px;
    height: {CANVAS_H}px;
    background: {spec.bg_css};
    display: flex;
    flex-direction: column;
    align-items: center;
    padding: 70px 64px 52px;
  }}
  .header {{
    width: 100%;
    text-align: center;
    z-index: 3;
    display: flex;
    flex-direction: column;
    align-items: center;
  }}
  .eyebrow {{
    display: inline-flex;
    align-items: center;
    gap: 12px;
    padding: 10px 22px;
    border-radius: 999px;
    background: {eyebrow_bg};
    border: 1.5px solid {eyebrow_border};
    font-size: 21px;
    font-weight: 800;
    letter-spacing: 0.08em;
    color: {eyebrow_color};
    margin-bottom: 24px;
    backdrop-filter: blur(8px);
  }}
  .dot {{
    width: 11px;
    height: 11px;
    border-radius: 50%;
    background: {spec.accent_hex};
    box-shadow: {dot_shadow};
  }}
  h1 {{
    margin: 0 0 18px;
    font-size: 68px;
    font-weight: 800;
    line-height: 1.08;
    letter-spacing: -0.03em;
    color: {h1_color};
    text-shadow: {h1_shadow};
  }}
  .h1-accent {{
    background: {h1_accent_grad};
    -webkit-background-clip: text;
    background-clip: text;
    color: transparent;
    text-shadow: none;
  }}
  .subtitle {{
    margin: 0;
    max-width: 880px;
    font-size: 29px;
    font-weight: 500;
    line-height: 1.38;
    color: {subtitle_color};
  }}
  .device-wrap {{
    margin-top: auto;
    position: relative;
    z-index: 3;
    display: flex;
    justify-content: center;
    align-items: center;
  }}
  .device-glow {{
    position: absolute;
    width: 720px;
    height: 1320px;
    border-radius: 90px;
    background: {glow_bg};
    filter: blur(28px);
    z-index: 1;
  }}
  .phone {{
    position: relative;
    z-index: 2;
    width: 636px;
    padding: 13px;
    border-radius: 54px;
    background: {phone_bg};
    border: 2px solid {phone_border};
    box-shadow: {phone_shadow};
  }}
  .phone img {{
    display: block;
    width: 100%;
    height: auto;
    border-radius: 42px;
    background: {screen_bg};
  }}
  .wave {{
    position: absolute;
    left: 0;
    right: 0;
    bottom: 0;
    width: {CANVAS_W}px;
    height: 54px;
    opacity: {wave_opacity};
    z-index: 1;
  }}
</style>
</head>
<body>
  <div class="canvas">
    <div class="header">
      <div class="eyebrow"><span class="dot"></span>{spec.eyebrow}</div>
      <h1>{spec.headline_line1}<br><span class="h1-accent">{spec.headline_line2}</span></h1>
      <p class="subtitle">{spec.subtitle}</p>
    </div>

    <div class="device-wrap">
      <div class="device-glow"></div>
      <div class="phone">
        <img src="{shot_uri}" alt="{spec.eyebrow}" />
      </div>
    </div>

    <svg class="wave" viewBox="0 0 1080 54" fill="none">
      <path d="M0 30 Q 45 8, 90 30 T 180 30 T 270 30 T 360 30 T 450 30 T 540 30 T 630 30 T 720 30 T 810 30 T 900 30 T 990 30 T 1080 30"
            stroke="{wave_stroke}" stroke-width="5" stroke-linecap="round" />
    </svg>
  </div>
</body>
</html>
"""


def find_browser() -> str:
    candidates = [
        shutil.which("chrome"),
        shutil.which("chromium"),
        shutil.which("msedge"),
        r"C:\Program Files\Google\Chrome\Application\chrome.exe",
        r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
        r"C:\Program Files\Microsoft\Edge\Application\msedge.exe",
    ]
    browser = next((c for c in candidates if c and pathlib.Path(c).is_file()), None)
    if not browser:
        raise SystemExit("No headless Chromium/Edge browser found.")
    return browser


def main() -> None:
    browser = find_browser()
    OUT_DIR.mkdir(parents=True, exist_ok=True)

    with tempfile.TemporaryDirectory() as td:
        tmp_dir = pathlib.Path(td)
        for idx, spec in enumerate(SLIDES, start=1):
            src = SCREENSHOTS_DIR / spec.source_rel
            if not src.is_file():
                raise SystemExit(f"Missing source screenshot: {src}")
            out_png = OUT_DIR / spec.output_name
            html_file = tmp_dir / f"slide_{idx:02d}.html"
            html_file.write_text(render_html(spec, data_uri(src)), encoding="utf-8")
            subprocess.run(
                [
                    browser,
                    "--headless=new",
                    "--disable-gpu",
                    "--hide-scrollbars",
                    "--force-device-scale-factor=1",
                    f"--window-size={CANVAS_W},{CANVAS_H}",
                    f"--screenshot={out_png}",
                    html_file.as_uri(),
                ],
                check=True,
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
            )
            w, h, ct = ensure_rgba32_png(out_png, CANVAS_W, CANVAS_H)
            print(
                f"[WROTE] {out_png.relative_to(ROOT)} "
                f"({w}x{h}, RGBA32 ct={ct}, {out_png.stat().st_size / 1024:.1f} KiB)"
            )


if __name__ == "__main__":
    main()
