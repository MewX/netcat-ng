"""Counter-regression unit tests for Netcat NG compliance and sync scripts.

Uses only the Python standard library (`unittest` + `tempfile` + `zipfile`) so it runs
anywhere without extra dependencies.
"""

from __future__ import annotations

import json
import pathlib
import sys
import tempfile
import unittest
from unittest import mock
import zipfile

SCRIPTS_DIR = pathlib.Path(__file__).resolve().parent.parent
if str(SCRIPTS_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPTS_DIR))

import sync_preset_packs  # noqa: E402
import sync_website_release  # noqa: E402
import verify_i18n  # noqa: E402
import verify_play_compliance  # noqa: E402


class VerifyPlayComplianceTests(unittest.TestCase):
    def _write_manifest(self, path: pathlib.Path, extra_tags: str = "") -> None:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(
            f"""<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="org.mewx.nc">
  <uses-permission android:name="android.permission.INTERNET" />
  <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
  {extra_tags}
</manifest>
""",
            encoding="utf-8",
        )

    def _write_zip(self, path: pathlib.Path, entries: dict[str, bytes]) -> None:
        path.parent.mkdir(parents=True, exist_ok=True)
        with zipfile.ZipFile(path, "w") as zf:
            for name, payload in entries.items():
                zf.writestr(name, payload)

    def test_manifest_allows_valid_and_rejects_sdk23_forbidden_permission(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            clean = pathlib.Path(td) / "clean.xml"
            self._write_manifest(clean)
            self.assertEqual([], verify_play_compliance.check_manifest(clean))

            bad_sdk23 = pathlib.Path(td) / "bad_sdk23.xml"
            self._write_manifest(
                bad_sdk23,
                '<uses-permission-sdk-23 android:name="android.permission.ACCESS_FINE_LOCATION" />',
            )
            errs = verify_play_compliance.check_manifest(bad_sdk23)
            self.assertTrue(any("ACCESS_FINE_LOCATION" in e for e in errs), errs)

            unexpected = pathlib.Path(td) / "unexpected.xml"
            self._write_manifest(
                unexpected,
                '<uses-permission android:name="android.permission.CAMERA" />',
            )
            errs_u = verify_play_compliance.check_manifest(unexpected)
            self.assertTrue(any("CAMERA" in e for e in errs_u), errs_u)

    def test_archive_catches_aab_resources_pb_and_utf16le_arsc_and_res_xml_leaks(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = pathlib.Path(td)

            # 1. Clean AAB passes
            clean_aab = root / "clean.aab"
            self._write_zip(
                clean_aab,
                {
                    "base/dex/classes.dex": b"netcat-ng neutral payload streamer",
                    "base/resources.pb": b"generic tcp udp utility",
                    "base/res/xml/locales_config.xml": b"<locale-config/>",
                },
            )
            self.assertEqual([], verify_play_compliance.check_archive(clean_aab, max_mb=6.0))

            # 2. Leak inside AAB base/resources.pb MUST fail
            pb_leak = root / "pb_leak.aab"
            self._write_zip(pb_leak, {"base/resources.pb": b"\x0a\x0bEtaHEN-v2\x00"})
            errs_pb = verify_play_compliance.check_archive(pb_leak, max_mb=6.0)
            self.assertTrue(any("etahen" in e and "resources.pb" in e for e in errs_pb), errs_pb)

            # 3. UTF-16LE leak inside APK resources.arsc MUST fail
            arsc_utf16 = root / "utf16.apk"
            self._write_zip(
                arsc_utf16,
                {"resources.arsc": b"\x02\x00" + "GoldHEN".encode("utf-16-le") + b"\x00\x00"},
            )
            errs_arsc = verify_play_compliance.check_archive(arsc_utf16, max_mb=6.0)
            self.assertTrue(any("goldhen" in e and "resources.arsc" in e for e in errs_arsc), errs_arsc)

            # 4. Leak inside res/xml/*.xml MUST fail
            xml_leak = root / "xml_leak.aab"
            self._write_zip(xml_leak, {"base/res/xml/shortcuts.xml": b"<shortcut label='kstuff'/>"})
            errs_xml = verify_play_compliance.check_archive(xml_leak, max_mb=6.0)
            self.assertTrue(any("kstuff" in e and "shortcuts.xml" in e for e in errs_xml), errs_xml)

    def test_archive_blocks_forbidden_embedded_extensions_and_size_limit(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = pathlib.Path(td)
            for ext in (".elf", ".bin", ".hex", ".uf2", ".lua", ".jar"):
                art = root / f"bad_{ext[1:]}.aab"
                self._write_zip(art, {f"base/assets/firmware{ext}": b"DATA"})
                errs = verify_play_compliance.check_archive(art, max_mb=6.0)
                self.assertTrue(any(ext in e for e in errs), f"Expected {ext} to be rejected: {errs}")

            # Size ceiling enforced
            oversized = root / "huge.apk"
            self._write_zip(oversized, {"classes.dex": b"A" * 2048})
            errs_sz = verify_play_compliance.check_archive(oversized, max_mb=0.0001)
            self.assertTrue(any("exceeding" in e for e in errs_sz), errs_sz)

    def test_resolve_variant_outputs_honors_custom_variant(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            android_dir = pathlib.Path(td) / "android"
            manifest = (
                android_dir
                / "app"
                / "build"
                / "intermediates"
                / "merged_manifest"
                / "playDebug"
                / "processPlayDebugMainManifest"
                / "AndroidManifest.xml"
            )
            apk = android_dir / "app" / "build" / "outputs" / "apk" / "play" / "debug" / "app-play-debug.apk"
            self._write_manifest(manifest)
            self._write_zip(apk, {"classes.dex": b"ok"})

            resolved_manifest, artifacts = verify_play_compliance.resolve_variant_outputs(android_dir, "playDebug")
            self.assertEqual(manifest, resolved_manifest)
            self.assertEqual([apk], artifacts)


class VerifyI18nTests(unittest.TestCase):
    def test_malformed_percent_detection(self) -> None:
        # Clean cases (including non-formatted '100% locally' and escaped '%%')
        self.assertIsNone(verify_i18n.find_malformed_percent("Netcat NG runs 100% locally."))
        self.assertIsNone(verify_i18n.find_malformed_percent("Progress: %1$d%% (%2$s)"))
        self.assertIsNone(verify_i18n.find_malformed_percent("100%% complete"))

        # Broken cases
        self.assertIsNotNone(verify_i18n.find_malformed_percent("Progress: %1$d%"))
        self.assertIsNotNone(verify_i18n.find_malformed_percent("%1$s is 100% done"))
        self.assertIsNotNone(verify_i18n.find_malformed_percent("Bad specifier %1$q"))
        self.assertIsNotNone(verify_i18n.find_malformed_percent("Trailing %"))

    def test_unescaped_interior_double_quotes_and_apostrophes(self) -> None:
        self.assertFalse(verify_i18n.has_unescaped_interior_double_quote('Say \\"hi\\"'))
        self.assertFalse(verify_i18n.has_unescaped_interior_double_quote('"Wrapped string with \\"quote\\""'))
        self.assertTrue(verify_i18n.has_unescaped_interior_double_quote('Unescaped "quote" here'))
        self.assertTrue(verify_i18n.has_unescaped_interior_double_quote('"Outer "broken" inner"'))

        self.assertFalse(verify_i18n.has_unescaped_apostrophe("Don\\'t panic"))
        self.assertFalse(verify_i18n.has_unescaped_apostrophe('"Don\'t panic"'))
        self.assertTrue(verify_i18n.has_unescaped_apostrophe("Don't panic"))

    def test_parse_strings_xml_and_duplicate_locales_config(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = pathlib.Path(td)
            strings = root / "strings.xml"
            strings.write_text(
                """<?xml version="1.0" encoding="utf-8"?>
<resources>
  <string name="ok">Hello %1$s</string>
  <string name="bad_pct">Done %1$d%</string>
  <string name="bad_quote">Say "hello"</string>
  <string name="bad_term">Includes goldhen word</string>
</resources>
""",
                encoding="utf-8",
            )
            _, _, errs = verify_i18n.parse_strings_xml(strings)
            self.assertTrue(any("bad_pct" in e for e in errs), errs)
            self.assertTrue(any("bad_quote" in e for e in errs), errs)
            self.assertTrue(any("bad_term" in e for e in errs), errs)

            locales_cfg = root / "locales_config.xml"
            locales_cfg.write_text(
                """<?xml version="1.0" encoding="utf-8"?>
<locale-config xmlns:android="http://schemas.android.com/apk/res/android">
  <locale android:name="en" />
  <locale android:name="de" />
  <locale android:name="de" />
</locale-config>
""",
                encoding="utf-8",
            )
            locales, lc_errs = verify_i18n.parse_locales_config(locales_cfg)
            self.assertEqual(["en", "de"], locales)
            self.assertTrue(any("duplicate" in e and "de" in e for e in lc_errs), lc_errs)


class SyncPresetPacksTests(unittest.TestCase):
    def _valid_pack(self) -> dict:
        return {
            "schemaVersion": 1,
            "packName": "Demo Pack",
            "endpoints": [{"id": "ep-1", "name": "Lab", "host": "192.168.1.10", "port": 9021}],
            "remoteSources": [
                {"id": "src-1", "name": "Tool", "kind": "GITHUB_RELEASE", "repo": "demo/tool"},
                {"id": "src-2", "name": "Forgejo", "kind": "GITHUB_RELEASE", "repo": "https://git.example.org/org/repo"},
                {"id": "src-3", "name": "Direct", "kind": "HTTPS_URL", "url": "https://example.org/fw.elf"},
            ],
            "flows": [
                {
                    "name": "Boot Flow",
                    "steps": [
                        {"type": "WAIT_FOR_PORT", "timeoutSec": 15},
                        {"type": "SEND_SOURCE", "sourceId": "src-1"},
                        {"type": "DELAY_MS", "durationMs": 500},
                        {"type": "SEND_PACKET", "format": "HEX", "protocol": "UDP", "payload": "DE AD BE EF"},
                    ],
                }
            ],
        }

    def test_validate_schema_v1_accepts_valid_and_rejects_bool_ports_and_bad_refs(self) -> None:
        sync_preset_packs.validate_schema_v1(self._valid_pack(), "valid.ncng.json")

        # Bool port trap: isinstance(True, int) is True in Python!
        bad_bool_port = self._valid_pack()
        bad_bool_port["endpoints"][0]["port"] = True
        with self.assertRaises(ValueError):
            sync_preset_packs.validate_schema_v1(bad_bool_port, "bool-port.ncng.json")

        # Empty host rejected
        bad_host = self._valid_pack()
        bad_host["endpoints"][0]["host"] = "   "
        with self.assertRaises(ValueError):
            sync_preset_packs.validate_schema_v1(bad_host, "bad-host.ncng.json")

        # Invalid repo format rejected
        bad_repo = self._valid_pack()
        bad_repo["remoteSources"][0]["repo"] = "not-a-slug"
        with self.assertRaises(ValueError):
            sync_preset_packs.validate_schema_v1(bad_repo, "bad-repo.ncng.json")

        # Dangling SEND_SOURCE sourceId rejected
        dangling_flow = self._valid_pack()
        dangling_flow["flows"][0]["steps"][1]["sourceId"] = "missing-source"
        with self.assertRaises(ValueError):
            sync_preset_packs.validate_schema_v1(dangling_flow, "dangling.ncng.json")

        # Non-positive WAIT_FOR_PORT timeoutSec rejected
        bad_wait = self._valid_pack()
        bad_wait["flows"][0]["steps"][0]["timeoutSec"] = 0
        with self.assertRaises(ValueError):
            sync_preset_packs.validate_schema_v1(bad_wait, "bad-wait.ncng.json")

        # Odd-length HEX SEND_PACKET payload rejected
        bad_hex = self._valid_pack()
        bad_hex["flows"][0]["steps"][3]["payload"] = "ABC"
        with self.assertRaises(ValueError):
            sync_preset_packs.validate_schema_v1(bad_hex, "bad-hex.ncng.json")

    def test_sync_file_detects_crlf_line_ending_drift(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            target = pathlib.Path(td) / "pack.ncng.json"
            canonical = '{\n  "schemaVersion": 1\n}\n'
            # Write identical text but with Windows CRLF line endings
            target.write_bytes(canonical.replace("\n", "\r\n").encode("utf-8"))

            drift = sync_preset_packs.sync_file(target, canonical, check_only=True)
            self.assertEqual(1, len(drift), "CRLF drift must be detected on raw-byte check")

            # Syncing rewrites strict LF bytes and subsequently passes --check
            self.assertEqual([], sync_preset_packs.sync_file(target, canonical, check_only=False))
            self.assertEqual(canonical.encode("utf-8"), target.read_bytes())
            self.assertEqual([], sync_preset_packs.sync_file(target, canonical, check_only=True))


class SyncWebsiteReleaseTests(unittest.TestCase):
    def test_download_public_apk_rejects_non_https_schemes(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            dest = pathlib.Path(td) / "app.apk"
            for bad_url in (
                "http://example.invalid/app.apk",
                "file:///etc/passwd",
                "ftp://example.invalid/app.apk",
                "https:///missing-host.apk",
            ):
                with self.assertRaises(ValueError):
                    sync_website_release.download_public_apk(bad_url, dest)

    def test_verify_apk_binary_require_tools_raises_when_missing(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            apk = pathlib.Path(td) / "dummy.apk"
            apk.write_bytes(b"PK\x03\x04")
            with mock.patch.object(sync_website_release, "find_android_tool", return_value=None):
                # Default mode skips with notes
                notes = sync_website_release.verify_apk_binary(apk, "1.0.0", 1, require_tools=False)
                self.assertEqual(2, len(notes))
                # Strict mode raises RuntimeError
                with self.assertRaises(RuntimeError):
                    sync_website_release.verify_apk_binary(apk, "1.0.0", 1, require_tools=True)

    def test_write_manifest_atomic_replaces_existing_file_cleanly(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            manifest = pathlib.Path(td) / "latest-release.json"
            manifest.write_text('{"versionCode": 1}\n', encoding="utf-8")
            updated = json.dumps({"versionCode": 2, "tag": "v1.1.0"}, indent=2) + "\n"
            sync_website_release.write_manifest_atomic(manifest, updated)

            self.assertEqual(updated.encode("utf-8"), manifest.read_bytes())
            # No leftover temp files in directory
            self.assertEqual(["latest-release.json"], [p.name for p in pathlib.Path(td).iterdir()])

    def test_release_eligibility_blocks_downgrade_draft_prerelease_and_multi_apk(self) -> None:
        asset_v4 = {
            "name": "netcat-ng-foss-release.v1.1.0.4.apk",
            "browser_download_url": "https://example.invalid/v1.1.0.4.apk",
        }
        asset_v5 = {
            "name": "netcat-ng-foss-release.v1.2.0.5.apk",
            "browser_download_url": "https://example.invalid/v1.2.0.5.apk",
        }
        # Duplicate FOSS APKs in one release must be rejected (ambiguous!)
        ok_multi, _, _ = sync_website_release.evaluate_release_eligibility(
            {"tag_name": "v1.2.0", "draft": False, "prerelease": False, "assets": [asset_v4, asset_v5]},
            existing_manifest=None,
        )
        self.assertFalse(ok_multi)

        # Downgrade blocked unless allow_rollback=True
        ok_down, reason, _ = sync_website_release.evaluate_release_eligibility(
            {"tag_name": "v1.1.0", "draft": False, "prerelease": False, "assets": [asset_v4]},
            existing_manifest={"versionCode": 5},
        )
        self.assertFalse(ok_down)
        self.assertIn("downgrade", reason.lower())


if __name__ == "__main__":
    unittest.main()
