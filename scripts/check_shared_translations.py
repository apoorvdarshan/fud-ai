#!/usr/bin/env python3
"""Lists texts the iOS and Android apps both show but translate differently.

Texts are matched by their English wording, with placeholders, quotes and ellipses written the same way.
A text one app translates in two ways (the same English word used for two things) is skipped for that language.
Deliberate differences go in shared_translations_allowlist.txt, next to this script.

    python3 scripts/check_shared_translations.py             list the differences
    python3 scripts/check_shared_translations.py --lang de   only German
    python3 scripts/check_shared_translations.py --check     also exit 1 if there are any
"""

import argparse
import json
import re
import sys
import xml.etree.ElementTree as ET
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
IOS_CATALOGS = ROOT / "ios/calorietracker"
ANDROID_RESOURCES = ROOT / "android/app/src/main/res"
ALLOWLIST = Path(__file__).resolve().with_name("shared_translations_allowlist.txt")

# iOS code -> Android folder suffix, where they differ.
ANDROID_CODES = {"id": "in", "pt-BR": "pt-rBR", "zh-Hans": "zh-rCN"}
LANGUAGES = ["ar", "az", "cs", "de", "es", "fr", "hi", "id", "it", "ja", "ko", "nl", "pl", "pt-BR", "ro", "ru", "tr", "uk", "zh-Hans"]

PLACEHOLDER = re.compile(r"%(?:(\d+)\$)?[-+0,]*(?:\d+)?(?:\.\d+)?(?:@|(?:ll|l)?[dufsx])|%%|%#@\w+@")
SAME_CHARACTER = str.maketrans({"’": "'", "‘": "'", "“": '"', "”": '"', "\u00a0": " ", "\u202f": " "})


def normalized(text: str) -> str:
    """The text with numbered `{1}` placeholders and one style of quote, ellipsis and space."""
    count = 0

    def number(match: re.Match) -> str:
        nonlocal count
        if match.group() == "%%":
            return "%"
        if match.group(1):
            return "{" + match.group(1) + "}"
        count += 1
        return "{" + str(count) + "}"

    return PLACEHOLDER.sub(number, text).translate(SAME_CHARACTER).replace("...", "…").strip()


def ios_forms(localization: dict) -> dict[str, str]:
    """Text by plural category; plain text is "other". Entries with nested counts are left out."""
    if "substitutions" in localization or "stringSet" in localization:
        return {}
    plural = localization.get("variations", {}).get("plural")
    if plural:
        return {category: form["stringUnit"]["value"] for category, form in plural.items() if "stringUnit" in form}
    unit = localization.get("stringUnit")
    return {"other": unit["value"]} if unit else {}


def ios_texts() -> dict[str, list]:
    texts = defaultdict(list)
    for path in sorted(IOS_CATALOGS.rglob("*.xcstrings")):
        for key, entry in json.loads(path.read_text(encoding="utf-8"))["strings"].items():
            localizations = entry.get("localizations", {})
            if not localizations or entry.get("extractionState") == "stale":
                continue
            english = ios_forms(localizations.get("en", {})).get("other", key)
            translations = {language: ios_forms(localizations.get(language, {})) for language in LANGUAGES}
            texts[normalized(english)].append((f"{path.name}: {key}", translations))
    return texts


def android_text(element: ET.Element) -> str:
    text = re.sub(r"\s+", " ", "".join(element.itertext())).strip()
    if len(text) > 1 and text[0] == text[-1] == '"':
        text = text[1:-1]
    text = re.sub(r"\\u([0-9a-fA-F]{4})", lambda match: chr(int(match.group(1), 16)), text)
    return re.sub(r"\\(.)", lambda match: {"n": "\n", "t": "\t"}.get(match.group(1), match.group(1)), text)


def android_values(folder: str) -> dict[str, dict[str, str]]:
    values = {}
    for path in sorted((ANDROID_RESOURCES / folder).glob("*.xml")):
        for element in ET.parse(path).getroot():
            if element.tag == "string":
                values[element.get("name")] = {"other": android_text(element)}
            elif element.tag == "plurals":
                values[element.get("name")] = {item.get("quantity"): android_text(item) for item in element}
    return values


def android_texts() -> dict[str, list]:
    translations = {language: android_values(f"values-{ANDROID_CODES.get(language, language)}") for language in LANGUAGES}
    texts = defaultdict(list)
    for name, forms in android_values("values").items():
        if "other" in forms:
            texts[normalized(forms["other"])].append(
                (name, {language: translations[language].get(name, {}) for language in LANGUAGES})
            )
    return texts


def single_translation(entries: list, language: str) -> tuple[dict[str, str], bool]:
    """The forms every entry agrees on, and whether the entries disagree."""
    found = [entry[1][language] for entry in entries if entry[1][language]]
    distinct = {tuple(sorted((category, normalized(text)) for category, text in forms.items())) for forms in found}
    if len(distinct) != 1:
        return {}, len(distinct) > 1
    return found[0], False


def allowlist() -> dict[tuple[str, str], int]:
    """`language | English text` lines, `*` for every language; returns the line number of each."""
    allowed = {}
    for number, line in enumerate(ALLOWLIST.read_text(encoding="utf-8").splitlines(), 1):
        if line.strip() and not line.startswith("#"):
            languages, separator, english = line.partition(" | ")
            if not separator:
                sys.exit(f"{ALLOWLIST.name}:{number}: expected `language | English text`")
            for language in languages.split(","):
                allowed[(language.strip(), normalized(english.replace("\\n", "\n")))] = number
    return allowed


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--check", action="store_true", help="exit 1 if there are differences")
    parser.add_argument("--lang", choices=LANGUAGES, help="only this language")
    options = parser.parse_args()

    ios, android, allowed = ios_texts(), android_texts(), allowlist()
    shared = sorted(ios.keys() & android.keys())
    differences, compared, ambiguous, used = 0, 0, 0, set()
    for english in shared:
        lines = []
        for language in [options.lang] if options.lang else LANGUAGES:
            ios_value, ios_ambiguous = single_translation(ios[english], language)
            android_value, android_ambiguous = single_translation(android[english], language)
            ambiguous += ios_ambiguous or android_ambiguous
            for category in ios_value.keys() & android_value.keys():
                compared += 1
                if normalized(ios_value[category]) == normalized(android_value[category]):
                    continue
                rule = next((key for key in ((language, english), ("*", english)) if key in allowed), None)
                if rule:
                    used.add(rule)
                    continue
                differences += 1
                label = language if category == "other" else f"{language} ({category})"
                lines += [f"  {label}", f"    iOS:     {ios_value[category]!r}", f"    Android: {android_value[category]!r}"]
        if lines:
            names = ", ".join(name for name, _ in android[english])
            print(f"\n{english!r}  [{ios[english][0][0].split(':')[0]}; {names}]", *lines, sep="\n")

    unused = [] if options.lang else sorted(allowed[rule] for rule in allowed.keys() - used)
    for number in unused:
        print(f"{ALLOWLIST.name}:{number}: no longer needed")
    print(f"\n{len(shared)} shared texts, {compared} translations compared, {ambiguous} skipped as ambiguous, "
          f"{len(used)} allowed, {differences} different")
    return 1 if options.check and (differences or unused) else 0


if __name__ == "__main__":
    sys.exit(main())
