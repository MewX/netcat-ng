#!/usr/bin/env python3
"""Generates Android Adaptive Icons, Android 13+ Monochrome Themed Icon,
Android 7.0-7.1 legacy vector icons, and full-bleed Google Play 512x512 assets
from branding/netcat-ng-logo.svg with zero clip-path aliasing.
"""

from __future__ import annotations

import math
import pathlib
import shutil
import struct
import subprocess
import tempfile
import zlib

ROOT = pathlib.Path(__file__).resolve().parent.parent
BRANDING_DIR = ROOT / "branding"
ANDROID_RES = ROOT / "android" / "app" / "src" / "main" / "res"

BG_COLOR = "#1240BF"
WAVE_SIGNAL_COLOR = "#00E8BA"
CAT_FILL_COLOR = "#F6F8FF"
DATA_WAVE_COLOR = "#4378FF"
CHEVRON_COLOR = "#0E2E8C"
UNDERSCORE_COLOR = "#2860F0"

CAT_HEAD_PATH = (
    "M238.6,183.6 "
    "C261.3,183.6 281.4,187.4 296.5,181.1 "
    "C314.2,173.6 331.8,143.3 345.7,139.5 "
    "C358.3,135.8 370.9,145.8 372.1,163.5 "
    "C374.7,191.2 377.2,218.9 381.0,244.1 "
    "C398.6,292.0 394.8,357.5 357.0,395.3 "
    "C324.3,428.1 281.4,435.6 238.6,435.6 "
    "C195.7,435.6 152.9,428.1 120.1,395.3 "
    "C82.3,357.5 78.6,292.0 96.2,244.1 "
    "C100.0,218.9 102.5,191.2 105.0,163.5 "
    "C106.3,145.8 118.9,135.8 131.5,139.5 "
    "C145.3,143.3 163.0,173.6 180.6,181.1 "
    "C195.7,187.4 215.9,183.6 238.6,183.6 Z"
)

WAVE1_PATH = "M363.9,106.5 A45.4,45.4 0 0,1 399.4,144.6"
WAVE2_PATH = "M370.7,74.5 A78.1,78.1 0 0,1 431.9,140.0"
CHEVRON_STROKE_PATH = "M175.6,246.6 L226.0,276.9 L175.6,307.1"
UNDERSCORE_STROKE_PATH = "M252.4,307.1 L305.4,307.1"


def eval_cubic(p0, p1, p2, p3, t):
    mt = 1.0 - t
    x = mt**3 * p0[0] + 3 * mt**2 * t * p1[0] + 3 * mt * t**2 * p2[0] + t**3 * p3[0]
    y = mt**3 * p0[1] + 3 * mt**2 * t * p1[1] + 3 * mt * t**2 * p2[1] + t**3 * p3[1]
    return (x, y)


def split_cubic(p0, p1, p2, p3, t):
    """Exact de Casteljau split of cubic Bezier at parameter t in [0, 1]."""
    def lerp(a, b):
        return (a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t)
    p01 = lerp(p0, p1)
    p12 = lerp(p1, p2)
    p23 = lerp(p2, p3)
    p012 = lerp(p01, p12)
    p123 = lerp(p12, p23)
    p0123 = lerp(p012, p123)
    left = (p0, p01, p012, p0123)
    right = (p0123, p123, p23, p3)
    return left, right


def find_cubic_intersection(c1, c2):
    """Find intersection (t1, t2) between two cubic Beziers via grid + Nelder-Mead/Newton refinement."""
    best = (1e18, 0.5, 0.5)
    n = 400
    pts1 = [eval_cubic(*c1, i / n) for i in range(n + 1)]
    pts2 = [eval_cubic(*c2, j / n) for j in range(n + 1)]
    for i, a in enumerate(pts1):
        for j, b in enumerate(pts2):
            d2 = (a[0] - b[0]) ** 2 + (a[1] - b[1]) ** 2
            if d2 < best[0]:
                best = (d2, i / n, j / n)
    _, t1, t2 = best
    # Local coordinate refinement
    step = 1.0 / n
    for _ in range(45):
        best_local = (1e18, t1, t2)
        for di in (-1, 0, 1):
            for dj in (-1, 0, 1):
                u1 = min(1.0, max(0.0, t1 + di * step))
                u2 = min(1.0, max(0.0, t2 + dj * step))
                p = eval_cubic(*c1, u1)
                q = eval_cubic(*c2, u2)
                d2 = (p[0] - q[0]) ** 2 + (p[1] - q[1]) ** 2
                if d2 < best_local[0]:
                    best_local = (d2, u1, u2)
        t1, t2 = best_local[1], best_local[2]
        step *= 0.5
    p = eval_cubic(*c1, t1)
    q = eval_cubic(*c2, t2)
    err = math.hypot(p[0] - q[0], p[1] - q[1])
    assert err < 1e-6, f"Bezier intersection error too high: {err}"
    return t1, t2, p


def compute_clipped_data_wave_path() -> str:
    """Computes the exact closed Bezier intersection of the bottom Cobalt data wave
    with the cat head silhouette so Android VectorDrawable needs ZERO <clip-path>.
    """
    # Cat head bottom-right cheek: (381.0,244.1) -> (357.0,395.3)
    right_cheek = ((381.0, 244.1), (398.6, 292.0), (394.8, 357.5), (357.0, 395.3))
    # Cat head bottom chin right->center->left
    chin_right = ((357.0, 395.3), (324.3, 428.1), (281.4, 435.6), (238.6, 435.6))
    chin_left = ((238.6, 435.6), (195.7, 435.6), (152.9, 428.1), (120.1, 395.3))
    # Cat head bottom-left cheek: (120.1,395.3) -> (96.2,244.1)
    left_cheek = ((120.1, 395.3), (82.3, 357.5), (78.6, 292.0), (96.2, 244.1))

    # Top wave cubics: left->mid->right
    wave_left = ((62.2, 367.6), (127.7, 346.4), (190.7, 351.2), (238.6, 365.1))
    wave_right = ((238.6, 365.1), (286.5, 378.9), (349.5, 382.4), (415.0, 357.5))

    tw_l, tc_l, pt_l = find_cubic_intersection(wave_left, left_cheek)
    tw_r, tc_r, pt_r = find_cubic_intersection(wave_right, right_cheek)

    _, wave_l_in = split_cubic(*wave_left, tw_l)
    wave_r_in, _ = split_cubic(*wave_right, tw_r)
    _, right_cheek_bot = split_cubic(*right_cheek, tc_r)
    left_cheek_bot, _ = split_cubic(*left_cheek, tc_l)

    def fmt_c(seg):
        _, c1, c2, p3 = seg
        return f"C{c1[0]:.2f},{c1[1]:.2f} {c2[0]:.2f},{c2[1]:.2f} {p3[0]:.2f},{p3[1]:.2f}"

    return " ".join([
        f"M{pt_l[0]:.2f},{pt_l[1]:.2f}",
        fmt_c(wave_l_in),
        fmt_c(wave_r_in),
        fmt_c(right_cheek_bot),
        fmt_c(chin_right),
        fmt_c(chin_left),
        fmt_c(left_cheek_bot),
        "Z",
    ])


def compute_chevron_outline_path() -> str:
    """Computes exact closed outline of stroked chevron (P0 -> P1 -> P2)
    with stroke-width=25.8 (radius r=12.9), round caps and round join.
    """
    p0 = (175.6, 246.6)
    p1 = (226.0, 276.9)
    p2 = (175.6, 307.1)
    r = 25.8 / 2.0

    def unit_and_normals(a, b):
        dx, dy = b[0] - a[0], b[1] - a[1]
        L = math.hypot(dx, dy)
        ux, uy = dx / L, dy / L
        # In screen coords (x right, y down):
        # Right-hand normal (clockwise from u): (-uy, ux)
        # Left-hand normal (counter-clockwise from u): (uy, -ux)
        return (ux, uy), (-uy, ux), (uy, -ux)

    def add(p, v, s=1.0):
        return (p[0] + v[0] * s, p[1] + v[1] * s)

    def line_intersect(a, va, b, vb):
        # Solve a + t*va = b + s*vb
        det = va[0] * (-vb[1]) - va[1] * (-vb[0])
        dx, dy = b[0] - a[0], b[1] - a[1]
        t = (dx * (-vb[1]) - dy * (-vb[0])) / det
        return (a[0] + t * va[0], a[1] + t * va[1])

    u1, n1_r, n1_l = unit_and_normals(p0, p1)
    u2, n2_r, n2_l = unit_and_normals(p1, p2)

    # Outer side of '>' is LEFT normal (n1_l on top leg going down-right, n2_l on bottom leg going down-left)
    # Wait: check signs!
    # u1 = (+0.857, +0.515) -> n1_l = (+0.515, -0.857) (UP-RIGHT = outside!), n1_r = (-0.515, +0.857) (DOWN-LEFT = inside!)
    # u2 = (-0.857, +0.515) -> n2_l = (+0.515, +0.857) (DOWN-RIGHT = outside!), n2_r = (-0.515, -0.857) (UP-LEFT = inside!)
    p0_out = add(p0, n1_l, r)
    p0_in = add(p0, n1_r, r)
    p1_out1 = add(p1, n1_l, r)
    p1_out2 = add(p1, n2_l, r)
    p2_out = add(p2, n2_l, r)
    p2_in = add(p2, n2_r, r)

    # Inner miter vertex where inside edges intersect
    p1_in = line_intersect(p0_in, u1, p2_in, u2)

    # Trace clockwise around the chevron:
    # p0_out -> p1_out1 -> round arc around p1 (CW, sweep=1) to p1_out2
    # -> p2_out -> round cap around p2 (CW, sweep=1) to p2_in
    # -> p1_in -> p0_in -> round cap around p0 (CW, sweep=1) back to p0_out
    return (
        f"M{p0_out[0]:.2f},{p0_out[1]:.2f} "
        f"L{p1_out1[0]:.2f},{p1_out1[1]:.2f} "
        f"A{r:.2f},{r:.2f} 0 0,1 {p1_out2[0]:.2f},{p1_out2[1]:.2f} "
        f"L{p2_out[0]:.2f},{p2_out[1]:.2f} "
        f"A{r:.2f},{r:.2f} 0 0,1 {p2_in[0]:.2f},{p2_in[1]:.2f} "
        f"L{p1_in[0]:.2f},{p1_in[1]:.2f} "
        f"L{p0_in[0]:.2f},{p0_in[1]:.2f} "
        f"A{r:.2f},{r:.2f} 0 0,1 {p0_out[0]:.2f},{p0_out[1]:.2f} Z"
    )


def compute_underscore_outline_path() -> str:
    """Computes exact stadium/capsule closed outline of horizontal underscore line
    (252.4, 307.1) -> (305.4, 307.1) with stroke-width=25.8 (r=12.9).
    """
    x1, x2, y, r = 252.4, 305.4, 307.1, 12.9
    return (
        f"M{x1:.2f},{y - r:.2f} "
        f"L{x2:.2f},{y - r:.2f} "
        f"A{r:.2f},{r:.2f} 0 0,1 {x2:.2f},{y + r:.2f} "
        f"L{x1:.2f},{y + r:.2f} "
        f"A{r:.2f},{r:.2f} 0 0,1 {x1:.2f},{y - r:.2f} Z"
    )


def rounded_rect_path(size: float, rx: float) -> str:
    s, r = size, rx
    return (
        f"M{r:g},0 L{s - r:g},0 "
        f"A{r:g},{r:g} 0 0,1 {s:g},{r:g} "
        f"L{s:g},{s - r:g} "
        f"A{r:g},{r:g} 0 0,1 {s - r:g},{s:g} "
        f"L{r:g},{s:g} "
        f"A{r:g},{r:g} 0 0,1 0,{s - r:g} "
        f"L0,{r:g} "
        f"A{r:g},{r:g} 0 0,1 {r:g},0 Z"
    )


def circle_path(size: float) -> str:
    r = size / 2.0
    return f"M{r:g},0 A{r:g},{r:g} 0 1,1 {r:g},{size:g} A{r:g},{r:g} 0 1,1 {r:g},0 Z"


def ensure_rgba32_png(png_path: pathlib.Path) -> None:
    """Converts an 8-bit RGB (color_type=2) PNG into an opaque 32-bit RGBA (color_type=6) PNG
    so Google Play Console's strict '32-bit PNG (with alpha)' validator always accepts it.
    """
    raw = png_path.read_bytes()
    assert raw[:8] == b"\x89PNG\r\n\x1a\n", f"Invalid PNG signature: {png_path}"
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
    assert bit_depth == 8 and interlace == 0, f"Unsupported PNG format: depth={bit_depth}, interlace={interlace}"
    if color_type == 6:
        return  # Already 32-bit RGBA
    assert color_type == 2, f"Unexpected PNG color_type={color_type}"

    decompressed = zlib.decompress(b"".join(idat_parts))
    bpp = 3
    stride = w * bpp
    # Reconstruct scanlines using PNG filter rules (0=None, 1=Sub, 2=Up, 3=Average, 4=Paeth)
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
                b = prev[i]
                row[i] = (row[i] + ((a + b) >> 1)) & 0xFF
        elif ftype == 4:
            for i in range(stride):
                a = row[i - bpp] if i >= bpp else 0
                b = prev[i]
                c = prev[i - bpp] if i >= bpp else 0
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                pr = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                row[i] = (row[i] + pr) & 0xFF
        elif ftype != 0:
            raise ValueError(f"Unknown PNG filter type: {ftype}")
        prev = row
        # Write filter=0 + opaque RGBA scanline
        rgba_rows.append(0)
        for i in range(0, stride, 3):
            rgba_rows.extend((row[i], row[i + 1], row[i + 2], 255))

    def chunk(ctype: bytes, data: bytes) -> bytes:
        return struct.pack(">I", len(data)) + ctype + data + struct.pack(">I", zlib.crc32(ctype + data) & 0xFFFFFFFF)

    new_ihdr = struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)
    new_idat = zlib.compress(bytes(rgba_rows), level=9)
    png_path.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", new_ihdr) + chunk(b"IDAT", new_idat) + chunk(b"IEND", b""))


def write_text(path: pathlib.Path, content: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content, encoding="utf-8", newline="\n")
    print(f"[WROTE] {path.relative_to(ROOT)}")


def main() -> None:
    clipped_wave = compute_clipped_data_wave_path()
    chevron_outline = compute_chevron_outline_path()
    underscore_outline = compute_underscore_outline_path()

    # 1. Full-bleed SVG in branding/
    raw_svg = (BRANDING_DIR / "netcat-ng-logo.svg").read_text(encoding="utf-8")
    fullbleed_svg = raw_svg.replace(' rx="116"', "")
    write_text(BRANDING_DIR / "netcat-ng-logo-fullbleed.svg", fullbleed_svg)

    # 2. Android Adaptive Icon Background (108dp full-bleed #1240BF)
    write_text(
        ANDROID_RES / "drawable" / "ic_launcher_background.xml",
        f"""<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <!-- Full-bleed Cobalt Blue foundation (from branding/netcat-ng-logo.svg) -->
    <path
        android:fillColor="{BG_COLOR}"
        android:pathData="M0,0h108v108h-108z" />
</vector>
""",
    )

    # 3. Android Adaptive Icon Foreground (108dp canvas; viewport 768x768 with +128,+128 maps 512px -> 72dp exact)
    write_text(
        ANDROID_RES / "drawable" / "ic_launcher_foreground.xml",
        f"""<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="768"
    android:viewportHeight="768">
    <!-- Maps branding/netcat-ng-logo.svg (512x512) 1:1 into Android's 72dp visible safe viewport -->
    <group
        android:translateX="128"
        android:translateY="128">
        <!-- Network broadcast signal waves -->
        <path
            android:pathData="{WAVE1_PATH}"
            android:strokeColor="{WAVE_SIGNAL_COLOR}"
            android:strokeWidth="20.2"
            android:strokeLineCap="round" />
        <path
            android:pathData="{WAVE2_PATH}"
            android:strokeColor="{WAVE_SIGNAL_COLOR}"
            android:strokeWidth="20.2"
            android:strokeLineCap="round" />

        <!-- Minimalist cat head silhouette + pre-clipped Cobalt data wave (zero clip-path aliasing) -->
        <path
            android:fillColor="{CAT_FILL_COLOR}"
            android:pathData="{CAT_HEAD_PATH}" />
        <path
            android:fillColor="{DATA_WAVE_COLOR}"
            android:pathData="{clipped_wave}" />

        <!-- Terminal prompt (>_) -->
        <path
            android:pathData="{CHEVRON_STROKE_PATH}"
            android:strokeColor="{CHEVRON_COLOR}"
            android:strokeWidth="25.8"
            android:strokeLineCap="round"
            android:strokeLineJoin="round" />
        <path
            android:pathData="{UNDERSCORE_STROKE_PATH}"
            android:strokeColor="{UNDERSCORE_COLOR}"
            android:strokeWidth="25.8"
            android:strokeLineCap="round" />
    </group>
</vector>
""",
    )

    # 4. Android 13+ Material You Monochrome Icon (evenOdd knockout of >_ + broadcast waves)
    write_text(
        ANDROID_RES / "drawable" / "ic_launcher_monochrome.xml",
        f"""<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="768"
    android:viewportHeight="768">
    <group
        android:translateX="128"
        android:translateY="128">
        <!-- Network broadcast signal waves -->
        <path
            android:pathData="{WAVE1_PATH}"
            android:strokeColor="#FFFFFF"
            android:strokeWidth="20.2"
            android:strokeLineCap="round" />
        <path
            android:pathData="{WAVE2_PATH}"
            android:strokeColor="#FFFFFF"
            android:strokeWidth="20.2"
            android:strokeLineCap="round" />
        <!-- Cat head silhouette with terminal prompt (>_) knocked out via evenOdd fill -->
        <path
            android:fillColor="#FFFFFF"
            android:fillType="evenOdd"
            android:pathData="{CAT_HEAD_PATH} {chevron_outline} {underscore_outline}" />
    </group>
</vector>
""",
    )

    # 5. Standalone full-bleed vector (in-app top bar brand badge) & Legacy Android 7.0-7.1 vector mipmaps
    def build_full_vector(bg_path: str, size_dp: int = 48) -> str:
        return f"""<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="{size_dp}dp"
    android:height="{size_dp}dp"
    android:viewportWidth="512"
    android:viewportHeight="512">
    <path
        android:fillColor="{BG_COLOR}"
        android:pathData="{bg_path}" />
    <path
        android:pathData="{WAVE1_PATH}"
        android:strokeColor="{WAVE_SIGNAL_COLOR}"
        android:strokeWidth="20.2"
        android:strokeLineCap="round" />
    <path
        android:pathData="{WAVE2_PATH}"
        android:strokeColor="{WAVE_SIGNAL_COLOR}"
        android:strokeWidth="20.2"
        android:strokeLineCap="round" />
    <path
        android:fillColor="{CAT_FILL_COLOR}"
        android:pathData="{CAT_HEAD_PATH}" />
    <path
        android:fillColor="{DATA_WAVE_COLOR}"
        android:pathData="{clipped_wave}" />
    <path
        android:pathData="{CHEVRON_STROKE_PATH}"
        android:strokeColor="{CHEVRON_COLOR}"
        android:strokeWidth="25.8"
        android:strokeLineCap="round"
        android:strokeLineJoin="round" />
    <path
        android:pathData="{UNDERSCORE_STROKE_PATH}"
        android:strokeColor="{UNDERSCORE_COLOR}"
        android:strokeWidth="25.8"
        android:strokeLineCap="round" />
</vector>
"""

    write_text(
        ANDROID_RES / "drawable" / "ic_brand_logo.xml",
        build_full_vector("M0,0h512v512h-512z", size_dp=36),
    )
    write_text(
        ANDROID_RES / "mipmap-anydpi-v24" / "ic_launcher.xml",
        build_full_vector(rounded_rect_path(512.0, 116.0), size_dp=48),
    )
    write_text(
        ANDROID_RES / "mipmap-anydpi-v24" / "ic_launcher_round.xml",
        build_full_vector(circle_path(512.0), size_dp=48),
    )

    # 6. Render exact 512x512 full-bleed PNG for Google Play Console upload via headless Chromium
    chrome_candidates = [
        shutil.which("chrome"),
        shutil.which("chromium"),
        shutil.which("msedge"),
        r"C:\Program Files\Google\Chrome\Application\chrome.exe",
        r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
        r"C:\Program Files\Microsoft\Edge\Application\msedge.exe",
    ]
    browser = next((c for c in chrome_candidates if c and pathlib.Path(c).is_file()), None)
    if browser:
        out_png = BRANDING_DIR / "play-store-icon-512.png"
        with tempfile.TemporaryDirectory() as td:
            html = pathlib.Path(td) / "render.html"
            html.write_text(
                f"""<!doctype html>
<html><head><meta charset="utf-8"><style>
html,body{{margin:0;padding:0;width:512px;height:512px;overflow:hidden;background:{BG_COLOR};}}
svg{{display:block;width:512px;height:512px;}}
</style></head><body>{fullbleed_svg}</body></html>""",
                encoding="utf-8",
            )
            subprocess.run(
                [
                    browser,
                    "--headless=new",
                    "--disable-gpu",
                    "--hide-scrollbars",
                    "--force-device-scale-factor=1",
                    "--window-size=512,512",
                    f"--screenshot={out_png}",
                    html.as_uri(),
                ],
                check=True,
            )
        ensure_rgba32_png(out_png)
        size_kb = out_png.stat().st_size / 1024.0
        print(f"[WROTE] {out_png.relative_to(ROOT)} (512x512 32-bit RGBA, {size_kb:.1f} KiB)")
    else:
        print("[WARN] No headless Chromium/Edge found; skipped play-store-icon-512.png export.")

    # Print diagnostic summary for visual verification
    print("\n--- Generated Paths Summary ---")
    print("Clipped Data Wave:", clipped_wave)
    print("Chevron Outline  :", chevron_outline)
    print("Underscore Outline:", underscore_outline)


if __name__ == "__main__":
    main()
