#!/usr/bin/env python3
"""Checks every translation of the launcher's texts against the English original.

Usage: python3 .claude/skills/translations/check_strings.py [language ...]

Reports per language: missing and surplus keys, placeholders that differ, apostrophes that are
not escaped, texts that are still English, and whether locale.xml names the language.
Exits with 1 if anything other than "still English" was found.
"""
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

RES = Path(__file__).resolve().parents[3] / "app/src/main/res"
PLACEHOLDER = re.compile(r"%(?:\d+\$)?[sdf]|%%")
# Names that stay as they are in every language.
KEPT = {"app_name"}


def strings(path):
    """name -> raw text between the tags, as written in the file (escapes kept)."""
    text = path.read_text(encoding="utf-8")
    ET.fromstring(text)  # fails loudly on broken XML
    found = {}
    for match in re.finditer(r'<string\s+name="([^"]+)"([^>]*)>(.*?)</string>', text, re.S):
        if 'translatable="false"' not in match.group(2):
            found[match.group(1)] = match.group(3)
    return found


def main():
    base = strings(RES / "values/strings.xml")
    wanted = sys.argv[1:]
    folders = sorted(p for p in RES.glob("values-*") if (p / "strings.xml").exists())
    bad = False
    for folder in folders:
        lang = folder.name.removeprefix("values-")
        if wanted and lang not in wanted:
            continue
        mine = strings(folder / "strings.xml")
        problems = []
        missing = sorted(set(base) - set(mine) - KEPT)
        surplus = sorted(set(mine) - set(base))
        if missing:
            problems.append(f"missing: {', '.join(missing)}")
        if surplus:
            problems.append(f"not in the original: {', '.join(surplus)}")
        for name in sorted(set(base) & set(mine)):
            if sorted(PLACEHOLDER.findall(base[name])) != sorted(PLACEHOLDER.findall(mine[name])):
                problems.append(f"placeholders differ: {name}")
            quoted = mine[name].startswith('"') and mine[name].endswith('"')
            if not quoted and re.search(r"(?<!\\)'", mine[name]):
                problems.append(f"apostrophe without backslash: {name}")
        locale = folder / "locale.xml"
        if not locale.exists() or f">{lang}<" not in locale.read_text(encoding="utf-8"):
            problems.append("locale.xml is missing or does not name this language (ui_language)")
        same = [n for n in sorted(set(base) & set(mine)) if base[n] == mine[n] and len(base[n]) > 25]
        print(f"{lang}: {len(mine)} of {len(base) - len(KEPT)} texts" + ("" if problems else ", ok"))
        for problem in problems:
            print(f"  {problem}")
        if same:
            print(f"  still English ({len(same)}): {', '.join(same[:8])}{' …' if len(same) > 8 else ''}")
        bad = bad or bool(problems)
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
