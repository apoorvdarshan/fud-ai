#!/usr/bin/env python3
"""Write the Calculation Methods texts of both apps from shared/calculation-methods/text.

    python3 scripts/build_calculation_methods.py           write both apps' files
    python3 scripts/build_calculation_methods.py --check   exit 1 if a file is out of date
"""

import argparse
import json
import re
import sys
from pathlib import Path
from xml.sax.saxutils import escape

ROOT = Path(__file__).resolve().parents[1]
TEXT = ROOT / "shared/calculation-methods/text"
IOS = ROOT / "ios/calorietracker/CalculationMethods.xcstrings"
ANDROID = ROOT / "android/app/src/main/res"
LOCALES = "en ar az cs de es fr hi id it ja ko nl pl pt-BR ro ru tr uk zh-Hans".split()
# Android keeps the old code "in" for Indonesian: it never looks in values-id.
ANDROID_CODES = {"en": "", "id": "-in", "pt-BR": "-pt-rBR", "zh-Hans": "-zh-rCN"}
NUMBER = re.compile(r"\d+")


def load(locale):
    texts = json.loads((TEXT / f"{locale}.json").read_text(encoding="utf-8"))
    for key, text in texts.items():
        if not text.strip() or text != text.strip() or "%1" in text or "%@" in text:
            raise ValueError(f"{locale}: {key} is empty, padded or has a placeholder")
    return texts


def check(locale, texts, english):
    """Every text is there, and formulas keep their lines and numbers."""
    if texts.keys() != english.keys():
        raise ValueError(f"{locale}: keys differ: {sorted(texts.keys() ^ english.keys())}")
    for key, source in english.items():
        if source.count("\n") != texts[key].count("\n"):
            raise ValueError(f"{locale}: {key} has a different number of lines")
        # Decimal commas and digit grouping may differ, the digits may not.
        if key.endswith(("_formula", "_factors")) and sorted(NUMBER.findall(source)) != sorted(NUMBER.findall(texts[key])):
            raise ValueError(f"{locale}: {key} has different numbers")


def for_platform(texts, platform):
    """Texts naming Apple Health or Health Connect are written once per platform, as `key.ios` and `key.android`."""
    result = {}
    for key, text in texts.items():
        name, _, only = key.partition(".")
        if not only or only == platform:
            result[name] = text
    return result


def outputs():
    english = load("en")
    strings = {key: {"extractionState": "manual", "localizations": {}} for key in for_platform(english, "ios")}
    for locale in LOCALES:
        texts = load(locale)
        check(locale, texts, english)
        for key, text in for_platform(texts, "ios").items():
            strings[key]["localizations"][locale] = {"stringUnit": {"state": "translated", "value": text}}
        lines = [
            '<?xml version="1.0" encoding="utf-8"?>',
            "<!-- Written by scripts/build_calculation_methods.py from shared/calculation-methods/text. -->",
            "<resources>",
        ]
        for key, text in for_platform(texts, "android").items():
            value = escape(text).replace("\\", "\\\\").replace("'", "\\'").replace('"', '\\"').replace("\n", "\\n")
            lines.append(f'    <string name="calc_{key}" formatted="false">{value}</string>')
        folder = ANDROID / f"values{ANDROID_CODES.get(locale, f'-{locale}')}"
        yield folder / "calculation_methods.xml", "\n".join([*lines, "</resources>", ""])
    catalog = {"sourceLanguage": "en", "strings": dict(sorted(strings.items())), "version": "1.0"}
    yield IOS, json.dumps(catalog, ensure_ascii=False, indent=2, separators=(",", " : ")) + "\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--check", action="store_true", help="only compare with the committed files")
    options = parser.parse_args()
    stale = []
    for path, content in list(outputs()):
        if options.check:
            if not path.is_file() or path.read_text(encoding="utf-8") != content:
                stale.append(str(path.relative_to(ROOT)))
        else:
            path.write_text(content, encoding="utf-8")
    if stale:
        sys.exit("Out of date, run scripts/build_calculation_methods.py:\n" + "\n".join(stale))


if __name__ == "__main__":
    main()
