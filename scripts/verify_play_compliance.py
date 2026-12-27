#!/usr/bin/env python3
"""Automated Google Play compliance gate for Netcat NG (play flavor).

Checks:
1. Merged AndroidManifest.xml contains ZERO prohibited permissions and stays within allowlist.
2. Play release APK/AAB contains ZERO embedded .elf/.bin assets.
3. Play release APK/AAB DEX & resources contain ZERO leaked foss-only strings/URLs.
4. Optional release artifact size ceiling check (default 6.0 MiB).
"""

from __future__ import annotations

import argparse
import pathlib
import sys
import xml.etree.ElementTree as ET
import zipfile

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"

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
    for elem in root.findall("uses-permission"):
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
            if (lower_name.startswith("assets/") or "/assets/" in lower_name or "/raw/" in lower_name) and (
                lower_name.endswith(".elf") or lower_name.endswith(".bin")
            ):
                errors.append(f"Bundled external binary forbidden in play artifact: {info.filename}")

            # Scan DEX, resources.arsc, and XML entries for leaked foss-only tokens
            if (
                lower_name.endswith(".dex")
                or lower_name.endswith("resources.arsc")
                or lower_name.endswith(".json")
                or lower_name.endswith("androidmanifest.xml")
            ):
                blob = zf.read(info.filename).lower()
                for token in FORBIDDEN_PLAY_STRINGS:
                    if token in blob:
                        errors.append(
                            f"Forbidden play-flavor token '{token.decode('ascii')}' leaked in {info.filename}"
                        )

    return errors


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
    manifest_candidates = [
        app_build / "intermediates" / "merged_manifest" / args.variant / "processPlayReleaseMainManifest" / "AndroidManifest.xml",
        app_build / "intermediates" / "merged_manifests" / args.variant / "processPlayReleaseManifest" / "AndroidManifest.xml",
    ]
    manifest_path = next((p for p in manifest_candidates if p.is_file()), None)
    if manifest_path is None:
        # Fallback glob inside intermediates/merged_manifest*
        matches = list(app_build.glob(f"intermediates/merged_manifest*/{args.variant}/**/AndroidManifest.xml"))
        manifest_path = matches[0] if matches else manifest_candidates[0]

    errors: list[str] = []
    errors.extend(check_manifest(manifest_path))

    # Check both AAB and APK if built
    artifacts = list(app_build.glob("outputs/bundle/playRelease/*.aab")) + list(
        app_build.glob("outputs/apk/play/release/*.apk")
    )
    if not artifacts:
        errors.append(f"No playRelease AAB/APK found under {app_build / 'outputs'}")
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
