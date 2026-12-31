#!/usr/bin/env python3
"""
Automated i18n verification gate for Netcat NG.

Checks:
1. Total supported locales <= 10 (en + values-* directories) and exact parity with res/xml/locales_config.xml.
2. Every strings.xml is well-formed XML with zero duplicate keys and zero empty values.
3. Every values-*/strings.xml has 100% key parity with translatable keys in values/strings.xml
   (no missing keys, no orphan keys, no overriding translatable="false" keys).
4. Exact printf format-specifier parity (%1$s, %2$d, etc.) between base English and each translation.
5. Android apostrophe escaping safety (flags unescaped ' outside "..." strings).
6. Play Store compliance check: zero forbidden console/jailbreak terms across all locales.
"""

from __future__ import annotations

import argparse
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"
PRINTF_RE = re.compile(r"%(?:(\d+)\$)?[-#+0,(]*\d*(?:\.\d+)?[bBhHsScCdoxXeEfgGaA]")
MALFORMED_PRINTF_RE = re.compile(r"%(?:\d+\$|[-#+0,(]+\d*(?:\.\d+)?[A-Za-z]|[A-Za-z])")
STRAY_PERCENT_RE = re.compile(r"(?<!\d)%(?:\s|$)")

FORBIDDEN_TOKENS = [
    "ps5upload",
    "ps4upload",
    "etahen",
    "goldhen",
    "kstuff",
    "shadowmount",
    "jailbreak",
    "fpkg",
    "playstation",
]


def qualifier_to_bcp47(dir_name: str) -> str:
    raw = dir_name.removeprefix("values-")
    return re.sub(r"-r([A-Z]{2})$", r"-\1", raw)


def extract_format_specifiers(text: str) -> list[str]:
    # Ignore literal %%
    cleaned = text.replace("%%", "")
    return sorted(m.group(0) for m in PRINTF_RE.finditer(cleaned))


def find_malformed_percent(text: str) -> str | None:
    """Detect dangling or malformed '%' tokens that break Android String.format().

    Trap: non-formatted strings like '100% locally' are valid when loaded via getString(id)
    without args, whereas ANY single '%' inside a formatted string (containing %1$s/%d/etc.)
    crashes java.util.Formatter with UnknownFormatConversionException unless escaped as '%%'.
    """
    cleaned = text.replace("%%", "")
    specs = PRINTF_RE.findall(cleaned)
    remainder = PRINTF_RE.sub("", cleaned)
    if specs and "%" in remainder:
        return "unescaped or malformed '%' inside formatted string (escape literal percent as '%%')"
    if MALFORMED_PRINTF_RE.search(remainder) or STRAY_PERCENT_RE.search(remainder):
        return "malformed or dangling '%' format specifier"
    return None


def has_unescaped_apostrophe(text: str) -> bool:
    stripped = text.strip()
    if len(stripped) >= 2 and stripped.startswith('"') and stripped.endswith('"'):
        return False
    # Check for any ' not immediately preceded by an odd number of backslashes
    for m in re.finditer(r"'", text):
        idx = m.start()
        bs = 0
        j = idx - 1
        while j >= 0 and text[j] == "\\":
            bs += 1
            j -= 1
        if bs % 2 == 0:
            return True
    return False


def has_unescaped_interior_double_quote(text: str) -> bool:
    """Flag unescaped double quotes inside Android string values (outer \"...\" wrapper allowed)."""
    stripped = text.strip()
    inner = stripped[1:-1] if (len(stripped) >= 2 and stripped.startswith('"') and stripped.endswith('"')) else text
    for m in re.finditer(r'"', inner):
        idx = m.start()
        bs = 0
        j = idx - 1
        while j >= 0 and inner[j] == "\\":
            bs += 1
            j -= 1
        if bs % 2 == 0:
            return True
    return False


def parse_strings_xml(path: Path) -> tuple[dict[str, str], set[str], list[str]]:
    errors: list[str] = []
    values: dict[str, str] = {}
    non_translatable: set[str] = set()

    try:
        tree = ET.parse(path)
    except ET.ParseError as exc:
        return {}, set(), [f"{path}: XML parse error: {exc}"]

    root = tree.getroot()
    if root.tag != "resources":
        errors.append(f"{path}: root tag must be <resources>, got <{root.tag}>")
        return values, non_translatable, errors

    for elem in root.findall("string"):
        name = elem.attrib.get("name")
        if not name:
            errors.append(f"{path}: <string> missing 'name' attribute")
            continue
        if name in values:
            errors.append(f"{path}: duplicate string key '{name}'")
            continue
        text = "".join(elem.itertext())
        if not text.strip():
            errors.append(f"{path}: empty string value for '{name}'")
        if has_unescaped_apostrophe(text):
            errors.append(f"{path}: unescaped apostrophe in '{name}': {text!r}")
        if has_unescaped_interior_double_quote(text):
            errors.append(f"{path}: unescaped double quote in '{name}': {text!r}")
        if elem.attrib.get("formatted", "true").lower() != "false":
            pct_err = find_malformed_percent(text)
            if pct_err:
                errors.append(f"{path}: {pct_err} in '{name}': {text!r}")
        lowered = text.lower()
        for token in FORBIDDEN_TOKENS:
            if token in lowered:
                errors.append(f"{path}: forbidden Play compliance token '{token}' in '{name}'")
        values[name] = text
        if elem.attrib.get("translatable", "true").lower() == "false":
            non_translatable.add(name)

    return values, non_translatable, errors


def parse_locales_config(path: Path) -> tuple[list[str], list[str]]:
    if not path.exists():
        return [], [f"Missing locales_config.xml at {path}"]
    try:
        tree = ET.parse(path)
    except ET.ParseError as exc:
        return [], [f"{path}: XML parse error: {exc}"]
    root = tree.getroot()
    locales: list[str] = []
    seen: set[str] = set()
    errors: list[str] = []
    for elem in root.findall("locale"):
        name = elem.attrib.get(f"{ANDROID_NS}name")
        if not name:
            errors.append(f"{path}: <locale> entry missing android:name attribute")
            continue
        if name in seen:
            errors.append(f"{path}: duplicate <locale> entry '{name}'")
            continue
        seen.add(name)
        locales.append(name)
    return locales, errors


def main() -> int:
    parser = argparse.ArgumentParser(description="Verify Netcat NG Android i18n resources.")
    parser.add_argument("--res-dir", type=Path, required=True, help="Path to app/src/main/res")
    parser.add_argument("--max-locales", type=int, default=10, help="Hard cap on total supported locales")
    args = parser.parse_args()

    res_dir: Path = args.res_dir
    base_xml = res_dir / "values" / "strings.xml"
    if not base_xml.exists():
        print(f"FAIL: Base strings.xml not found at {base_xml}", file=sys.stderr)
        return 1

    errors: list[str] = []
    base_values, base_non_translatable, base_errs = parse_strings_xml(base_xml)
    errors.extend(base_errs)

    app_name = base_values.get("app_name", "")
    if "app_name" not in base_non_translatable:
        errors.append("Base strings.xml: 'app_name' must be translatable=\"false\"")
    if len(app_name) > 30:
        errors.append(f"Base strings.xml: 'app_name' length ({len(app_name)}) exceeds 30-char Play Store limit")

    translatable_keys = set(base_values.keys()) - base_non_translatable

    locale_dirs = sorted(
        p for p in res_dir.iterdir()
        if p.is_dir() and p.name.startswith("values-") and (p / "strings.xml").exists()
    )
    total_locales = 1 + len(locale_dirs)
    if total_locales > args.max_locales:
        errors.append(f"Total supported locales ({total_locales}) exceeds hard limit ({args.max_locales})")

    bcp47_from_dirs = ["en"] + [qualifier_to_bcp47(d.name) for d in locale_dirs]
    locales_config_path = res_dir / "xml" / "locales_config.xml"
    configured_locales, lc_errs = parse_locales_config(locales_config_path)
    errors.extend(lc_errs)

    if set(bcp47_from_dirs) != set(configured_locales):
        errors.append(
            f"locales_config.xml mismatch: dirs={sorted(bcp47_from_dirs)} vs locales_config={sorted(configured_locales)}"
        )

    for loc_dir in locale_dirs:
        loc_xml = loc_dir / "strings.xml"
        loc_values, _, loc_errs = parse_strings_xml(loc_xml)
        errors.extend(loc_errs)

        loc_keys = set(loc_values.keys())
        missing = sorted(translatable_keys - loc_keys)
        extra = sorted(loc_keys - translatable_keys)
        if missing:
            errors.append(f"{loc_dir.name}: missing {len(missing)} key(s): {', '.join(missing[:10])}")
        if extra:
            errors.append(f"{loc_dir.name}: unexpected/non-translatable key(s): {', '.join(extra[:10])}")

        for key in sorted(translatable_keys & loc_keys):
            base_specs = extract_format_specifiers(base_values[key])
            loc_specs = extract_format_specifiers(loc_values[key])
            if base_specs != loc_specs:
                errors.append(
                    f"{loc_dir.name}: format specifier mismatch in '{key}': base={base_specs} vs translated={loc_specs}"
                )

    if errors:
        print("i18n verification FAILED:", file=sys.stderr)
        for err in errors:
            print(f"  - {err}", file=sys.stderr)
        return 1

    print(
        f"i18n verification PASSED: {total_locales} locales ({', '.join(bcp47_from_dirs)}), "
        f"{len(translatable_keys)} translatable keys verified across all locales (<= {args.max_locales} cap)."
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
