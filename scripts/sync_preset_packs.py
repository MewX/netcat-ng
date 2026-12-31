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


REPO_SLUG_RE = re.compile(r"^[^/\s]+/[^/\s]+$")
HTTPS_REPO_RE = re.compile(r"^https://[^/\s]+/[^/\s]+/[^/\s]+/?$")
VALID_STEP_TYPES = {"WAIT_FOR_PORT", "SEND_SOURCE", "DELAY_MS", "SEND_PACKET"}
VALID_PACKET_FORMATS = {"UTF8", "HEX"}
VALID_PACKET_PROTOCOLS = {"TCP", "UDP"}


def _is_strict_int(value: object) -> bool:
    # Trap: in Python `bool` subclasses `int` (`isinstance(True, int) == True`),
    # so JSON `true`/`false` would pass naive `isinstance(v, int)` port/timeout checks!
    return isinstance(value, int) and not isinstance(value, bool)


def validate_schema_v1(obj: dict, filename: str) -> None:
    if not isinstance(obj, dict):
        raise ValueError(f"{filename}: root JSON value must be an object")
    schema_version = obj.get("schemaVersion")
    if not _is_strict_int(schema_version) or schema_version != 1:
        raise ValueError(f"{filename}: schemaVersion must be integer 1")
    if not isinstance(obj.get("packName"), str) or not obj["packName"].strip():
        raise ValueError(f"{filename}: packName must be non-empty string")

    endpoints = obj.get("endpoints", [])
    if not isinstance(endpoints, list):
        raise ValueError(f"{filename}: endpoints must be a list")
    for idx, ep in enumerate(endpoints):
        if not isinstance(ep, dict):
            raise ValueError(f"{filename}: endpoints[{idx}] must be an object")
        host = ep.get("host")
        if not isinstance(host, str) or not host.strip():
            raise ValueError(f"{filename}: endpoints[{idx}].host must be non-empty string")
        name = ep.get("name")
        if not isinstance(name, str) or not name.strip():
            raise ValueError(f"{filename}: endpoints[{idx}].name must be non-empty string")
        port = ep.get("port")
        if not _is_strict_int(port) or not (1 <= port <= 65535):
            raise ValueError(f"{filename}: endpoints[{idx}].port invalid: {port!r}")

    remote_sources = obj.get("remoteSources", [])
    if not isinstance(remote_sources, list):
        raise ValueError(f"{filename}: remoteSources must be a list")
    source_ids: set[str] = set()
    for idx, src in enumerate(remote_sources):
        if not isinstance(src, dict):
            raise ValueError(f"{filename}: remoteSources[{idx}] must be an object")
        src_id = src.get("id", "")
        if isinstance(src_id, str) and src_id.strip():
            if src_id in source_ids:
                raise ValueError(f"{filename}: duplicate remoteSources id '{src_id}'")
            source_ids.add(src_id)
        kind = src.get("kind", "GITHUB_RELEASE")
        if kind == "GITHUB_RELEASE":
            repo = src.get("repo")
            if not isinstance(repo, str) or not (REPO_SLUG_RE.match(repo.strip()) or HTTPS_REPO_RE.match(repo.strip())):
                raise ValueError(f"{filename}: remoteSources[{idx}].repo must be 'owner/repo' or https:// host URL, got {repo!r}")
        elif kind == "HTTPS_URL":
            url = src.get("url")
            if not isinstance(url, str) or not url.startswith("https://") or any(ch.isspace() for ch in url):
                raise ValueError(f"{filename}: remoteSources[{idx}].url must start with https:// and contain no whitespace")
        else:
            raise ValueError(f"{filename}: remoteSources[{idx}] unsupported kind: {kind}")

    flows = obj.get("flows", [])
    if not isinstance(flows, list):
        raise ValueError(f"{filename}: flows must be a list")
    for f_idx, flow in enumerate(flows):
        if not isinstance(flow, dict):
            raise ValueError(f"{filename}: flows[{f_idx}] must be an object")
        if not isinstance(flow.get("name"), str) or not flow["name"].strip():
            raise ValueError(f"{filename}: flows[{f_idx}].name must be non-empty string")
        steps = flow.get("steps", [])
        if not isinstance(steps, list) or not steps:
            raise ValueError(f"{filename}: flows[{f_idx}].steps must be a non-empty list")
        for s_idx, step in enumerate(steps):
            if not isinstance(step, dict):
                raise ValueError(f"{filename}: flows[{f_idx}].steps[{s_idx}] must be an object")
            stype = step.get("type")
            if stype not in VALID_STEP_TYPES:
                raise ValueError(f"{filename}: flows[{f_idx}].steps[{s_idx}].type invalid: {stype!r}")
            if stype == "WAIT_FOR_PORT":
                timeout_sec = step.get("timeoutSec", 30)
                if not _is_strict_int(timeout_sec) or timeout_sec <= 0:
                    raise ValueError(f"{filename}: flows[{f_idx}].steps[{s_idx}].timeoutSec must be > 0, got {timeout_sec!r}")
            elif stype == "SEND_SOURCE":
                ref_id = step.get("sourceId")
                if not isinstance(ref_id, str) or not ref_id.strip():
                    raise ValueError(f"{filename}: flows[{f_idx}].steps[{s_idx}].sourceId must be non-empty")
                if ref_id not in source_ids:
                    raise ValueError(
                        f"{filename}: flows[{f_idx}].steps[{s_idx}].sourceId '{ref_id}' does not match any remoteSources[].id"
                    )
            elif stype == "DELAY_MS":
                dur = step.get("durationMs", 0)
                if not _is_strict_int(dur) or dur < 0:
                    raise ValueError(f"{filename}: flows[{f_idx}].steps[{s_idx}].durationMs must be >= 0, got {dur!r}")
            elif stype == "SEND_PACKET":
                fmt = str(step.get("format", "UTF8")).upper()
                proto = str(step.get("protocol", "TCP")).upper()
                if fmt not in VALID_PACKET_FORMATS:
                    raise ValueError(f"{filename}: flows[{f_idx}].steps[{s_idx}].format invalid: {fmt!r}")
                if proto not in VALID_PACKET_PROTOCOLS:
                    raise ValueError(f"{filename}: flows[{f_idx}].steps[{s_idx}].protocol invalid: {proto!r}")
                if fmt == "HEX":
                    raw_hex = re.sub(r"\s+", "", str(step.get("payload", "")))
                    if not raw_hex or len(raw_hex) % 2 != 0 or not re.fullmatch(r"[0-9a-fA-F]+", raw_hex):
                        raise ValueError(f"{filename}: flows[{f_idx}].steps[{s_idx}] invalid HEX payload")


def format_canonical(raw_json: str, filename: str) -> str:
    parsed = json.loads(raw_json)
    validate_schema_v1(parsed, filename)
    return json.dumps(parsed, indent=2, ensure_ascii=False) + "\n"


def _display_path(target: pathlib.Path) -> str:
    try:
        return str(target.relative_to(ROOT))
    except ValueError:
        return str(target)


def sync_file(target: pathlib.Path, content: str, check_only: bool) -> list[str]:
    expected_bytes = content.encode("utf-8")
    # Trap: Path.read_text() translates CRLF -> LF on Windows and silently hides line-ending drift.
    # Compare raw UTF-8 LF bytes so CI and Windows agree strictly.
    if target.is_file() and target.read_bytes() == expected_bytes:
        return []
    if check_only:
        return [f"DRIFT: {_display_path(target)} is out of sync with FlavorPresetCatalog.kt"]
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_bytes(expected_bytes)
    print(f"[SYNC] Wrote {_display_path(target)}")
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
