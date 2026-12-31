#!/usr/bin/env python3
"""Syncs a published GitHub Release's verified FOSS APK metadata into
website/public/latest-release.json for automated PR creation into `main`.

Modeled after Wenku8's release-sync workflow:
  1. Fetches target GitHub Release metadata (by release ID, tag, or latest).
  2. Skips drafts & pre-releases unless explicitly allowed.
  3. Locates `netcat-ng-foss-release.v<versionName>.<versionCode>.apk`.
  4. Downloads the APK anonymously over public HTTPS, computes SHA-256 + byte size.
  5. When Android SDK build-tools (`apksigner`, `aapt2`) are available, verifies
     APK signature, package ID (`org.mewx.nc`), versionCode, and versionName.
  6. Guards against accidental downgrades when older releases are edited.
  7. Atomically updates `website/public/latest-release.json` and writes GitHub
     Actions outputs + PR description markdown.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import pathlib
import re
import shutil
import subprocess
import tempfile
import urllib.error
import urllib.parse
import urllib.request
from typing import Any

ROOT = pathlib.Path(__file__).resolve().parent.parent
DEFAULT_MANIFEST = ROOT / "website" / "public" / "latest-release.json"
DEFAULT_PLAY_URL = "https://play.google.com/store/apps/details?id=org.mewx.nc"
EXPECTED_PACKAGE = "org.mewx.nc"
MAX_APK_BYTES = 20 * 1024 * 1024  # 20 MiB generous sanity ceiling (FOSS APK is ~2.1 MiB)

APK_NAME_RE = re.compile(
    r"^netcat-ng-foss-release\.v([0-9]+\.[0-9]+\.[0-9]+(?:-[0-9A-Za-z.-]+)?)\.([0-9]+)\.apk$"
)
BADGING_PKG_RE = re.compile(
    r"package:\s+name='([^']+)'\s+versionCode='(\d+)'\s+versionName='([^']+)'"
)


def parse_apk_filename(file_name: str) -> tuple[str, int] | None:
    m = APK_NAME_RE.match(file_name.strip())
    if not m:
        return None
    return m.group(1), int(m.group(2))


def find_foss_apk_asset(assets: list[dict[str, Any]]) -> tuple[dict[str, Any], str, int] | None:
    matches: list[tuple[dict[str, Any], str, int]] = []
    for asset in assets:
        name = str(asset.get("name") or "")
        parsed = parse_apk_filename(name)
        if parsed is not None:
            matches.append((asset, parsed[0], parsed[1]))
    if len(matches) != 1:
        return None
    return matches[0]


def format_mib(size_bytes: int) -> str:
    return f"{size_bytes / (1024 * 1024):.2f} MiB"


def format_manifest_path(manifest_path: pathlib.Path, root: pathlib.Path = ROOT) -> str:
    resolved_manifest = manifest_path.resolve()
    resolved_root = root.resolve()
    try:
        return resolved_manifest.relative_to(resolved_root).as_posix()
    except ValueError:
        return str(manifest_path)


def find_android_tool(tool_name: str) -> str | None:
    direct = shutil.which(tool_name)
    if direct:
        return direct
    sdk_roots = [
        os.environ.get("ANDROID_HOME"),
        os.environ.get("ANDROID_SDK_ROOT"),
        "/usr/local/lib/android/sdk",
    ]
    for root in sdk_roots:
        if not root:
            continue
        bt_dir = pathlib.Path(root) / "build-tools"
        if not bt_dir.is_dir():
            continue
        versions = sorted(bt_dir.iterdir(), reverse=True)
        for ver_dir in versions:
            for candidate in (ver_dir / tool_name, ver_dir / f"{tool_name}.exe", ver_dir / f"{tool_name}.bat"):
                if candidate.is_file():
                    return str(candidate)
    return None


def verify_apk_binary(
    apk_path: pathlib.Path,
    expected_version_name: str,
    expected_version_code: int,
    require_tools: bool = False,
) -> list[str]:
    notes: list[str] = []

    apksigner = find_android_tool("apksigner")
    if apksigner:
        res = subprocess.run([apksigner, "verify", "--verbose", str(apk_path)], capture_output=True, text=True)
        if res.returncode != 0:
            raise RuntimeError(f"apksigner verification failed:\n{res.stderr or res.stdout}")
        notes.append("`apksigner verify` passed (valid release APK signature)")
    elif require_tools:
        raise RuntimeError("Required Android build-tool 'apksigner' not found in PATH/ANDROID_HOME")
    else:
        notes.append("`apksigner` not found in PATH/ANDROID_HOME (skipped local signature check)")

    aapt2 = find_android_tool("aapt2")
    if aapt2:
        res = subprocess.run([aapt2, "dump", "badging", str(apk_path)], capture_output=True, text=True)
        if res.returncode != 0:
            raise RuntimeError(f"aapt2 dump badging failed:\n{res.stderr or res.stdout}")
        m = BADGING_PKG_RE.search(res.stdout)
        if not m:
            raise RuntimeError("Could not parse package header from aapt2 dump badging")
        pkg, vcode_str, vname = m.group(1), m.group(2), m.group(3)
        vcode = int(vcode_str)
        if pkg != EXPECTED_PACKAGE:
            raise RuntimeError(f"APK package mismatch: expected '{EXPECTED_PACKAGE}', got '{pkg}'")
        if vcode != expected_version_code:
            raise RuntimeError(f"APK versionCode mismatch: filename={expected_version_code}, manifest={vcode}")
        accepted_names = {expected_version_name, f"{expected_version_name}-foss"}
        if vname not in accepted_names:
            raise RuntimeError(
                f"APK versionName mismatch: expected one of {sorted(accepted_names)}, got '{vname}'"
            )
        notes.append(f"`aapt2` verified `package={pkg}`, `versionCode={vcode}`, `versionName={vname}`")
    elif require_tools:
        raise RuntimeError("Required Android build-tool 'aapt2' not found in PATH/ANDROID_HOME")
    else:
        notes.append("`aapt2` not found in PATH/ANDROID_HOME (skipped badging check)")

    return notes


def github_api_get(url: str, token: str | None = None) -> dict[str, Any]:
    headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": "netcat-ng-website-release-sync",
    }
    if token:
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(url, headers=headers)
    with urllib.request.urlopen(req, timeout=30) as resp:
        return json.loads(resp.read().decode("utf-8"))


def download_public_apk(download_url: str, dest: pathlib.Path) -> tuple[int, str]:
    # Trap: enforce HTTPS-only before urlopen() so misconfigured/tampered release metadata
    # can never downgrade APK verification to cleartext HTTP or local file:// reads.
    parsed = urllib.parse.urlparse(download_url.strip())
    if parsed.scheme.lower() != "https" or not parsed.netloc:
        raise ValueError(f"APK download URL must use https:// scheme, got: {download_url!r}")
    req = urllib.request.Request(download_url.strip(), headers={"User-Agent": "netcat-ng-website-release-sync"})
    hasher = hashlib.sha256()
    total = 0
    with urllib.request.urlopen(req, timeout=60) as resp, dest.open("wb") as out:
        while True:
            chunk = resp.read(65536)
            if not chunk:
                break
            total += len(chunk)
            if total > MAX_APK_BYTES:
                raise RuntimeError(f"APK exceeds {format_mib(MAX_APK_BYTES)} ceiling")
            hasher.update(chunk)
            out.write(chunk)
    if total <= 0:
        raise RuntimeError("Downloaded APK is empty (0 bytes)")
    return total, hasher.hexdigest()


def write_manifest_atomic(manifest_path: pathlib.Path, formatted: str) -> None:
    """Atomically write manifest bytes via same-directory temp file + os.replace()."""
    manifest_path.parent.mkdir(parents=True, exist_ok=True)
    tmp_path: pathlib.Path | None = None
    try:
        with tempfile.NamedTemporaryFile(
            mode="wb",
            dir=manifest_path.parent,
            prefix=f".{manifest_path.name}.",
            suffix=".tmp",
            delete=False,
        ) as tmp:
            tmp_path = pathlib.Path(tmp.name)
            tmp.write(formatted.encode("utf-8"))
            tmp.flush()
            os.fsync(tmp.fileno())
        os.replace(tmp_path, manifest_path)
    except Exception:
        if tmp_path is not None and tmp_path.exists():
            tmp_path.unlink(missing_ok=True)
        raise


def build_manifest_dict(
    release: dict[str, Any],
    apk_asset: dict[str, Any],
    version_name: str,
    version_code: int,
    size_bytes: int,
    sha256_hex: str,
    existing_play_url: str | None = None,
) -> dict[str, Any]:
    return {
        "schemaVersion": 1,
        "tag": str(release["tag_name"]).strip(),
        "versionName": version_name,
        "versionCode": version_code,
        "publishedAt": str(release.get("published_at") or release.get("created_at") or "").strip(),
        "releaseUrl": str(release["html_url"]).strip(),
        "playStoreUrl": (existing_play_url or DEFAULT_PLAY_URL).strip(),
        "fossApk": {
            "fileName": str(apk_asset["name"]).strip(),
            "downloadUrl": str(apk_asset["browser_download_url"]).strip(),
            "sizeBytes": size_bytes,
            "sha256": sha256_hex,
        },
    }


def evaluate_release_eligibility(
    release: dict[str, Any],
    existing_manifest: dict[str, Any] | None,
    allow_prerelease: bool = False,
    allow_rollback: bool = False,
) -> tuple[bool, str, tuple[dict[str, Any], str, int] | None]:
    if release.get("draft"):
        return False, f"Release `{release.get('tag_name')}` is a draft.", None
    if release.get("prerelease") and not allow_prerelease:
        return False, f"Release `{release.get('tag_name')}` is a pre-release (allow_prerelease=false).", None

    assets = release.get("assets") or []
    found = find_foss_apk_asset(assets)
    if found is None:
        return (
            False,
            f"Release `{release.get('tag_name')}` does not contain exactly one "
            "`netcat-ng-foss-release.v<versionName>.<versionCode>.apk` asset.",
            None,
        )

    asset, version_name, version_code = found
    if existing_manifest and not allow_rollback:
        cur_code = int(existing_manifest.get("versionCode") or 0)
        if version_code < cur_code:
            return (
                False,
                f"Skipping downgrade: release `{release.get('tag_name')}` has versionCode={version_code}, "
                f"which is older than current website versionCode={cur_code}.",
                None,
            )

    return True, "Eligible", (asset, version_name, version_code)


def write_github_outputs(path: str | None, outputs: dict[str, str]) -> None:
    if not path:
        return
    with open(path, "a", encoding="utf-8") as fh:
        for k, v in outputs.items():
            clean = str(v).replace("\r", " ").replace("\n", " ")
            fh.write(f"{k}={clean}\n")


def run_self_test() -> None:
    assert parse_apk_filename("netcat-ng-foss-release.v1.0.0.1.apk") == ("1.0.0", 1)
    assert parse_apk_filename("netcat-ng-foss-release.v1.2.3-rc1.42.apk") == ("1.2.3-rc1", 42)
    assert parse_apk_filename("netcat-ng-play-release.v1.0.0.1.apk") is None
    assert parse_apk_filename("app-foss-release.apk") is None

    existing = {"schemaVersion": 1, "tag": "v1.2.0", "versionName": "1.2.0", "versionCode": 5}
    sample_asset = {
        "name": "netcat-ng-foss-release.v1.1.0.4.apk",
        "browser_download_url": "https://example.invalid/netcat-ng-foss-release.v1.1.0.4.apk",
    }
    # Downgrade blocked by default
    ok, reason, _ = evaluate_release_eligibility(
        {"tag_name": "v1.1.0", "draft": False, "prerelease": False, "assets": [sample_asset]},
        existing_manifest=existing,
    )
    assert not ok and "downgrade" in reason.lower()

    # Rollback allowed explicitly
    ok2, _, found2 = evaluate_release_eligibility(
        {"tag_name": "v1.1.0", "draft": False, "prerelease": False, "assets": [sample_asset]},
        existing_manifest=existing,
        allow_rollback=True,
    )
    assert ok2 and found2 is not None and found2[2] == 4

    # Draft & prerelease skipped
    ok_draft, _, _ = evaluate_release_eligibility(
        {"tag_name": "v2.0.0", "draft": True, "prerelease": False, "assets": [sample_asset]},
        existing_manifest=None,
    )
    assert not ok_draft
    ok_pre, _, _ = evaluate_release_eligibility(
        {"tag_name": "v2.0.0-beta1", "draft": False, "prerelease": True, "assets": [sample_asset]},
        existing_manifest=None,
    )
    assert not ok_pre

    # Manifest roundtrip
    m = build_manifest_dict(
        release={
            "tag_name": "v1.3.0",
            "published_at": "2026-12-30T00:00:00Z",
            "html_url": "https://github.com/MewX/netcat-ng/releases/tag/v1.3.0",
        },
        apk_asset={
            "name": "netcat-ng-foss-release.v1.3.0.6.apk",
            "browser_download_url": "https://github.com/MewX/netcat-ng/releases/download/v1.3.0/netcat-ng-foss-release.v1.3.0.6.apk",
        },
        version_name="1.3.0",
        version_code=6,
        size_bytes=2_300_000,
        sha256_hex="a" * 64,
    )
    assert m["versionCode"] == 6 and m["fossApk"]["sha256"] == "a" * 64
    assert m["playStoreUrl"] == DEFAULT_PLAY_URL

    # Manifest path formatting handles relative, absolute, and out-of-repo paths
    assert format_manifest_path(DEFAULT_MANIFEST) == "website/public/latest-release.json"
    rel_manifest = pathlib.Path("website/public/latest-release.json")
    assert format_manifest_path(rel_manifest, root=pathlib.Path.cwd()) == "website/public/latest-release.json"
    outside_manifest = ROOT.parent / "__outside_latest_release__.json"
    assert format_manifest_path(outside_manifest, root=ROOT) == str(outside_manifest)

    print("[PASS] sync_website_release.py self-tests passed.")


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--self-test", action="store_true")
    ap.add_argument("--manifest", type=pathlib.Path, default=DEFAULT_MANIFEST)
    ap.add_argument("--repo", default=os.environ.get("GITHUB_REPOSITORY", "MewX/netcat-ng"))
    ap.add_argument("--release-id", default=os.environ.get("RELEASE_ID", ""))
    ap.add_argument("--release-tag", default=os.environ.get("INPUT_RELEASE_TAG", ""))
    ap.add_argument(
        "--allow-prerelease",
        action="store_true",
        default=os.environ.get("INPUT_ALLOW_PRERELEASE", "").lower() == "true",
    )
    ap.add_argument(
        "--allow-rollback",
        action="store_true",
        default=os.environ.get("INPUT_ALLOW_ROLLBACK", "").lower() == "true",
    )
    ap.add_argument(
        "--require-apk-tools",
        action="store_true",
        default=os.environ.get("INPUT_REQUIRE_APK_TOOLS", "").lower() == "true",
        help="Fail instead of skipping if apksigner or aapt2 is unavailable.",
    )
    ap.add_argument("--github-output", default=os.environ.get("GITHUB_OUTPUT"))
    ap.add_argument("--pr-body-file", type=pathlib.Path)
    args = ap.parse_args()

    if args.self_test:
        run_self_test()
        return

    token = os.environ.get("GH_TOKEN") or os.environ.get("GITHUB_TOKEN")
    if args.release_tag.strip():
        api_url = f"https://api.github.com/repos/{args.repo}/releases/tags/{args.release_tag.strip()}"
    elif args.release_id.strip():
        api_url = f"https://api.github.com/repos/{args.repo}/releases/{args.release_id.strip()}"
    else:
        api_url = f"https://api.github.com/repos/{args.repo}/releases/latest"

    try:
        release = github_api_get(api_url, token=token)
    except urllib.error.HTTPError as e:
        reason = f"Failed to fetch release from `{api_url}` (HTTP {e.code})."
        print(f"[SKIP] {reason}")
        write_github_outputs(args.github_output, {"status": "skipped", "reason": reason})
        return

    existing_manifest: dict[str, Any] | None = None
    if args.manifest.is_file():
        existing_manifest = json.loads(args.manifest.read_text(encoding="utf-8"))

    eligible, reason, found = evaluate_release_eligibility(
        release,
        existing_manifest=existing_manifest,
        allow_prerelease=args.allow_prerelease,
        allow_rollback=args.allow_rollback,
    )
    if not eligible or found is None:
        print(f"[SKIP] {reason}")
        write_github_outputs(args.github_output, {"status": "skipped", "reason": reason})
        return

    apk_asset, version_name, version_code = found
    tag = str(release["tag_name"]).strip()
    download_url = str(apk_asset["browser_download_url"]).strip()

    with tempfile.TemporaryDirectory() as td:
        tmp_apk = pathlib.Path(td) / str(apk_asset["name"])
        size_bytes, sha256_hex = download_public_apk(download_url, tmp_apk)
        verify_notes = verify_apk_binary(
            tmp_apk,
            version_name,
            version_code,
            require_tools=args.require_apk_tools,
        )

    new_manifest = build_manifest_dict(
        release=release,
        apk_asset=apk_asset,
        version_name=version_name,
        version_code=version_code,
        size_bytes=size_bytes,
        sha256_hex=sha256_hex,
        existing_play_url=(existing_manifest or {}).get("playStoreUrl"),
    )

    formatted = json.dumps(new_manifest, indent=2, ensure_ascii=False) + "\n"
    write_manifest_atomic(args.manifest, formatted)

    slug = re.sub(r"[^a-zA-Z0-9._-]+", "-", tag).strip("-")
    branch_name = f"chore/website-release-{slug}"
    pr_title = f"chore(website): sync latest release {tag} (v{version_name}.{version_code})"

    if args.pr_body_file:
        checks_md = "\n".join(f"- {n}" for n in verify_notes)
        body = f"""## Automated Website Release Sync — `{tag}`

Updates [`website/public/latest-release.json`](website/public/latest-release.json) so **https://nc.mewx.org** displays the latest published FOSS release version, direct APK download URL, size, and verified SHA-256 checksum.

### Release Summary
- **Release Tag**: [{tag}]({new_manifest["releaseUrl"]})
- **Version**: `v{version_name}` (`versionCode={version_code}`)
- **FOSS APK**: `{new_manifest["fossApk"]["fileName"]}` ({format_mib(size_bytes)})
- **SHA-256**: `{sha256_hex}`
- **Google Play**: {new_manifest["playStoreUrl"]}

### Automated APK Verification
{checks_md}

<details>
<summary>Preview updated <code>website/public/latest-release.json</code></summary>

```json
{formatted.strip()}
```
</details>
"""
        args.pr_body_file.parent.mkdir(parents=True, exist_ok=True)
        args.pr_body_file.write_text(body, encoding="utf-8", newline="\n")

    write_github_outputs(
        args.github_output,
        {
            "status": "ready",
            "tag": tag,
            "file_name": new_manifest["fossApk"]["fileName"],
            "sha256": sha256_hex,
            "size_bytes": str(size_bytes),
            "branch_name": branch_name,
            "pr_title": pr_title,
        },
    )
    print(
        f"[READY] Updated {format_manifest_path(args.manifest)} -> {tag} "
        f"({format_mib(size_bytes)}, sha256={sha256_hex[:12]}...)"
    )


if __name__ == "__main__":
    main()
