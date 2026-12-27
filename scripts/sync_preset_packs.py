#!/usr/bin/env python3
"""Single-source-of-truth sync for Netcat NG `.ncng.json` Preset Packs.

Extracts the curated FOSS community preset JSON definitions directly from:
    android/app/src/foss/kotlin/org/mewx/nc/flavor/FlavorPresetCatalog.kt
validates them against Schema v1, and writes canonical pretty-printed `.ncng.json`
files into BOTH:
    presets/<slug>.ncng.json
    website/public/presets/<slug>.ncng.json

Also keeps `presets/embedded-elf-demo.ncng.json` synced into `website/public/presets/`.

Usage:
    python scripts/sync_preset_packs.py          # write/update files
    python scripts/sync_preset_packs.py --check  # fail with exit 1 if any file drifted
"""

from __future__ import annotations

import argparse
import json
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
CATALOG_KT = ROOT / "android" / "app" / "src" / "foss" / "kotlin" / "org" / "mewx" / "nc" / "flavor" / "FlavorPresetCatalog.kt"
PRESETS_DIR = ROOT / "presets"
WEBSITE_PRESETS_DIR = ROOT / "website" / "public" / "presets"

FOSS_PACKS = [
    ("PS5_CORE_ELF_PACK_JSON", "ps5-core.ncng.json"),
    ("PS5_EXTENDED_ELF_PACK_JSON", "ps5-extended.ncng.json"),
    ("PS4_COMMUNITY_ELF_PACK_JSON", "ps4-community.ncng.json"),
]

NEUTRAL_DEMO_FILENAME = "embedded-elf-demo.ncng.json"


def extract_kotlin_raw_string(source: str, var_name: str) -> str:
    pattern = re.compile(
        rf'private\s+val\s+{re.escape(var_name)}\s*=\s*"""(.*?)"""\.trimIndent\(\)',
        re.DOTALL,
    )
    match = pattern.search(source)
    if not match:
        raise ValueError(f"Could not find Kotlin raw string constant '{var_name}' in {CATALOG_KT}")
    return match.group(1).strip()


def validate_schema_v1(obj: dict, filename: str) -> None:
    if obj.get("schemaVersion") != 1:
        raise ValueError(f"{filename}: schemaVersion must be 1")
    if not isinstance(obj.get("packName"), str) or not obj["packName"].strip():
        raise ValueError(f"{filename}: packName must be non-empty string")
    for idx, ep in enumerate(obj.get("endpoints", [])):
        port = ep.get("port")
        if not isinstance(port, int) or not (1 <= port <= 65535):
            raise ValueError(f"{filename}: endpoints[{idx}].port invalid: {port}")
    for idx, src in enumerate(obj.get("remoteSources", [])):
        kind = src.get("kind", "GITHUB_RELEASE")
        if kind == "GITHUB_RELEASE":
            if not src.get("repo"):
                raise ValueError(f"{filename}: remoteSources[{idx}] missing repo")
        elif kind == "HTTPS_URL":
            if not str(src.get("url", "")).startswith("https://"):
                raise ValueError(f"{filename}: remoteSources[{idx}] url must start with https://")
        else:
            raise ValueError(f"{filename}: remoteSources[{idx}] unsupported kind: {kind}")


def format_canonical(raw_json: str, filename: str) -> str:
    parsed = json.loads(raw_json)
    validate_schema_v1(parsed, filename)
    return json.dumps(parsed, indent=2, ensure_ascii=False) + "\n"


def sync_file(target: pathlib.Path, content: str, check_only: bool) -> list[str]:
    if target.is_file() and target.read_text(encoding="utf-8") == content:
        return []
    if check_only:
        return [f"DRIFT: {target.relative_to(ROOT)} is out of sync with FlavorPresetCatalog.kt"]
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(content, encoding="utf-8", newline="\n")
    print(f"[SYNC] Wrote {target.relative_to(ROOT)}")
    return []


def main() -> int:
    parser = argparse.ArgumentParser(description="Sync Netcat NG preset packs across FOSS catalog, presets/, and website.")
    parser.add_argument("--check", action="store_true", help="Verify files are in sync without modifying them.")
    args = parser.parse_args()

    kt_text = CATALOG_KT.read_text(encoding="utf-8")
    errors: list[str] = []

    for var_name, filename in FOSS_PACKS:
        raw = extract_kotlin_raw_string(kt_text, var_name)
        canonical = format_canonical(raw, filename)
        errors.extend(sync_file(PRESETS_DIR / filename, canonical, args.check))
        errors.extend(sync_file(WEBSITE_PRESETS_DIR / filename, canonical, args.check))

    demo_src = PRESETS_DIR / NEUTRAL_DEMO_FILENAME
    if not demo_src.is_file():
        demo_src = WEBSITE_PRESETS_DIR / NEUTRAL_DEMO_FILENAME
    demo_canonical = format_canonical(demo_src.read_text(encoding="utf-8"), NEUTRAL_DEMO_FILENAME)
    errors.extend(sync_file(PRESETS_DIR / NEUTRAL_DEMO_FILENAME, demo_canonical, args.check))
    errors.extend(sync_file(WEBSITE_PRESETS_DIR / NEUTRAL_DEMO_FILENAME, demo_canonical, args.check))

    if errors:
        print("Preset sync check FAILED:", file=sys.stderr)
        for err in errors:
            print(f"  - {err}", file=sys.stderr)
        print("Run `python scripts/sync_preset_packs.py` to regenerate.", file=sys.stderr)
        return 1

    print("[PASS] All 4 preset packs synced and validated against Schema v1.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
