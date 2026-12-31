#!/usr/bin/env python3
"""Automated Google Play compliance gate for Netcat NG (play flavor).

Checks:
1. Merged AndroidManifest.xml (<uses-permission> and <uses-permission-sdk-23>) contains
   ZERO prohibited permissions and stays within the strict allowlist.
2. Play release APK/AAB contains ZERO embedded binary/script assets
   (.elf, .bin, .hex, .uf2, .lua, .jar) under assets/ or res/raw/.
3. Play release APK/AAB DEX, resources.arsc (UTF-8 & UTF-16LE), AAB base/resources.pb,
   res/xml/*.xml, JSON, and manifest contain ZERO leaked foss-only strings/URLs.
4. Optional release artifact size ceiling check (default 6.0 MiB).
"""

from __future__ import annotations

import argparse
import pathlib
import re
import sys
import xml.etree.ElementTree as ET
import zipfile

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"

FORBIDDEN_EMBEDDED_EXTENSIONS = (".elf", ".bin", ".hex", ".uf2", ".lua", ".jar")

ALLOWED_PERMISSIONS = {
    "android.permission.INTERNET",
    "android.permission.ACCESS_NETWORK_STATE",
    "android.permission.CHANGE_WIFI_MULTICAST_STATE",
    "android.permission.ACCESS_LOCAL_NETWORK",
    "android.permission.FOREGROUND_SERVICE",
    "android.permission.FOREGROUND_SERVICE_DATA_SYNC",
    "android.permission.POST_NOTIFICATIONS",
    # Added automatically by AndroidX / Play Core tooling if present; kept explicit if ever needed:
    "org.mewx.nc.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
}

FORBIDDEN_PERMISSIONS = {
    "android.permission.MANAGE_EXTERNAL_STORAGE",
    "android.permission.REQUEST_INSTALL_PACKAGES",
    "android.permission.ACCESS_FINE_LOCATION",
    "android.permission.ACCESS_COARSE_LOCATION",
    "android.permission.READ_EXTERNAL_STORAGE",
    "android.permission.WRITE_EXTERNAL_STORAGE",
}

# Strings/URLs that must NEVER appear inside the compiled `play` flavor artifact.
FORBIDDEN_PLAY_STRINGS = [
    b"ps5upload",
    b"ps4upload",
    b"etahen",
    b"goldhen",
    b"kstuff",
    b"shadowmount",
    b"jailbreak",
    b"fpkg",
    b"playstation",
]


def check_manifest(manifest_path: pathlib.Path) -> list[str]:
    errors: list[str] = []
    if not manifest_path.is_file():
        return [f"Merged manifest not found: {manifest_path}"]

    tree = ET.parse(manifest_path)
    root = tree.getroot()
    found_perms: set[str] = set()
    # Trap: Android also allows SDK-23+ permissions via <uses-permission-sdk-23>; inspect both tags.
    for tag in ("uses-permission", "uses-permission-sdk-23"):
        for elem in root.findall(tag):
            name = elem.attrib.get(f"{ANDROID_NS}name")
            if name:
                found_perms.add(name)

    forbidden_hits = sorted(found_perms & FORBIDDEN_PERMISSIONS)
    if forbidden_hits:
        errors.append(f"Forbidden permissions in play manifest: {', '.join(forbidden_hits)}")

    unexpected = sorted(found_perms - ALLOWED_PERMISSIONS)
    if unexpected:
        errors.append(f"Unexpected permissions outside allowlist: {', '.join(unexpected)}")

    print(f"[OK] Checked manifest permissions ({len(found_perms)} declared): {', '.join(sorted(found_perms))}")
    return errors


def check_archive(archive_path: pathlib.Path, max_mb: float) -> list[str]:
    errors: list[str] = []
    if not archive_path.is_file():
        return [f"Artifact not found: {archive_path}"]

    size_mb = archive_path.stat().st_size / (1024 * 1024)
    print(f"[INFO] Artifact {archive_path.name}: {size_mb:.2f} MiB (limit: {max_mb:.2f} MiB)")
    if size_mb > max_mb:
        errors.append(f"Artifact {archive_path.name} is {size_mb:.2f} MiB, exceeding {max_mb:.2f} MiB limit")

    with zipfile.ZipFile(archive_path, "r") as zf:
        for info in zf.infolist():
            lower_name = info.filename.lower()
            is_asset_or_raw = (
                lower_name.startswith("assets/")
                or "/assets/" in lower_name
                or lower_name.startswith("res/raw/")
                or "/res/raw/" in lower_name
                or "/raw/" in lower_name
            )
            if is_asset_or_raw and lower_name.endswith(FORBIDDEN_EMBEDDED_EXTENSIONS):
                errors.append(f"Bundled external binary forbidden in play artifact: {info.filename}")

            # Scan DEX, APK resources.arsc, AAB protobuf resources.pb, res/xml/*, JSON, and manifest.
            should_scan = (
                lower_name.endswith(".dex")
                or lower_name.endswith("resources.arsc")
                or lower_name.endswith("resources.pb")
                or lower_name.endswith(".json")
                or lower_name.endswith("androidmanifest.xml")
                or (
                    lower_name.endswith(".xml")
                    and (lower_name.startswith("res/xml/") or "/res/xml/" in lower_name)
                )
            )
            if should_scan:
                # Trap: Android resources.arsc can store string pools in UTF-16LE in addition to
                # UTF-8. Lowering raw bytes normalizes ASCII A-Z -> a-z while leaving UTF-16LE
                # null high-bytes intact, catching both encodings without decode errors.
                blob = zf.read(info.filename).lower()
                for token in FORBIDDEN_PLAY_STRINGS:
                    token_utf16le = token.decode("ascii").encode("utf-16-le")
                    if token in blob or token_utf16le in blob:
                        errors.append(
                            f"Forbidden play-flavor token '{token.decode('ascii')}' leaked in {info.filename}"
                        )

    return errors


def split_variant(variant: str) -> tuple[str, str]:
    """Split camelCase Gradle variant (e.g. 'playRelease') into (flavor, build_type)."""
    parts = re.findall(r"[a-z0-9]+|[A-Z][a-z0-9]*", variant)
    if len(parts) >= 2:
        build_type = parts[-1].lower()
        flavor = "".join(parts[:-1])
        flavor = flavor[0].lower() + flavor[1:]
        return flavor, build_type
    return "", variant.lower()


def resolve_variant_outputs(android_dir: pathlib.Path, variant: str) -> tuple[pathlib.Path, list[pathlib.Path]]:
    app_build = android_dir / "app" / "build"
    cap_variant = variant[0].upper() + variant[1:] if variant else ""
    flavor, build_type = split_variant(variant)

    manifest_candidates = [
        app_build / "intermediates" / "merged_manifest" / variant / f"process{cap_variant}MainManifest" / "AndroidManifest.xml",
        app_build / "intermediates" / "merged_manifests" / variant / f"process{cap_variant}Manifest" / "AndroidManifest.xml",
    ]
    manifest_path = next((p for p in manifest_candidates if p.is_file()), None)
    if manifest_path is None:
        matches = sorted(app_build.glob(f"intermediates/merged_manifest*/{variant}/**/AndroidManifest.xml"))
        manifest_path = matches[0] if matches else manifest_candidates[0]

    apk_glob = f"outputs/apk/{flavor}/{build_type}/*.apk" if flavor else f"outputs/apk/{build_type}/*.apk"
    artifacts = sorted(app_build.glob(f"outputs/bundle/{variant}/*.aab")) + sorted(app_build.glob(apk_glob))
    return manifest_path, artifacts


def main() -> int:
    parser = argparse.ArgumentParser(description="Verify Google Play compliance for Netcat NG play build.")
    parser.add_argument(
        "--android-dir",
        type=pathlib.Path,
        default=pathlib.Path("android"),
        help="Path to android/ Gradle root directory",
    )
    parser.add_argument(
        "--variant",
        default="playRelease",
        help="Variant to verify (default: playRelease)",
    )
    parser.add_argument(
        "--max-mb",
        type=float,
        default=6.0,
        help="Maximum allowed artifact size in MiB (default: 6.0)",
    )
    args = parser.parse_args()

    app_build = args.android_dir / "app" / "build"
    manifest_path, artifacts = resolve_variant_outputs(args.android_dir, args.variant)

    errors: list[str] = []
    errors.extend(check_manifest(manifest_path))

    if not artifacts:
        errors.append(f"No {args.variant} AAB/APK found under {app_build / 'outputs'}")
    for art in artifacts:
        errors.extend(check_archive(art, args.max_mb))

    if errors:
        print("\n[FAIL] Google Play compliance check failed:", file=sys.stderr)
        for err in errors:
            print(f"  - {err}", file=sys.stderr)
        return 1

    print("\n[PASS] All Google Play compliance checks passed cleanly!")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
