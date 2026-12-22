#!/usr/bin/env python3
"""Rebuild and check the shared AI prompt examples.

Both apps render every template in ai_prompts.json and compare the result with
shared/ai-prompts/examples.json. Run this after changing a prompt; `--check`
only reports. The format is described in shared/ai-prompts/README.md.
"""

import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PROMPTS = ROOT / "ios/calorietracker/Resources/SharedAI/ai_prompts.json"
EXAMPLES = ROOT / "shared/ai-prompts/examples.json"
SOURCES = {
    "iOS": (ROOT / "ios/calorietracker", "*.swift"),
    "Android": (ROOT / "android/app/src/main/java", "*.kt"),
}
SLOT = re.compile(r"\{\{(>\s*)?([a-z0-9_.]+)\}\}")


def slots(templates, name, seen=()):
    """Every value `name` needs, including those of the templates it includes."""
    if name not in templates:
        sys.exit(f"No template named {name}")
    if name in seen:
        sys.exit(f"{name} includes itself")
    found = set()
    for include, slot in SLOT.findall(templates[name]):
        found |= slots(templates, slot, (*seen, name)) if include else {slot}
    return found


def render(templates, name, values):
    return SLOT.sub(
        lambda match: render(templates, match[2], values) if match[1] else values[match[2]],
        templates[name],
    )


def unused(templates):
    """Templates no other template includes and neither app names."""
    included = {slot for text in templates.values() for include, slot in SLOT.findall(text) if include}
    code = "".join(path.read_text(encoding="utf-8") for root, glob in SOURCES.values() for path in root.rglob(glob))
    return [name for name in templates if name not in included and f'"{name}"' not in code]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="fail when the examples are out of date")
    arguments = parser.parse_args()

    templates = {
        name: "\n".join(lines) for name, lines in json.loads(PROMPTS.read_text(encoding="utf-8"))["templates"].items()
    }
    current = EXAMPLES.read_text(encoding="utf-8")
    samples = json.loads(current)["samples"]

    needed = {name: slots(templates, name) for name in templates}
    everything = set().union(*needed.values())
    if missing := everything - samples.keys():
        sys.exit(f"Add samples to {EXAMPLES.name} for: {', '.join(sorted(missing))}")
    if extra := samples.keys() - everything:
        sys.exit(f"No template uses these samples: {', '.join(sorted(extra))}")
    if idle := unused(templates):
        sys.exit(f"Neither app uses: {', '.join(idle)}")

    cases = []
    for name in templates:
        values = {slot: samples[slot] for slot in samples if slot in needed[name]}
        cases.append({"template": name, "values": values, "expected": render(templates, name, values).split("\n")})
    updated = json.dumps({"samples": samples, "cases": cases}, ensure_ascii=False, indent=2) + "\n"

    if arguments.check:
        if updated != current:
            sys.exit(f"{EXAMPLES.relative_to(ROOT)} is out of date; run {Path(__file__).name}")
    else:
        EXAMPLES.write_text(updated, encoding="utf-8")
    print(f"{len(cases)} templates")


if __name__ == "__main__":
    main()
