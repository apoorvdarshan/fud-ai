#!/usr/bin/env python3
"""Fails when the computer program's copy of what a computer can do in Fud AI drifts from the
apps' own list, when the list is malformed, or when the plugin's versions differ."""

import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CANONICAL = ROOT / "ios/calorietracker/Resources/SharedAI/computer_link_tools.json"  # Android bundles it too.
PLUGIN = ROOT / "plugins/fud-ai"
COPY = PLUGIN / "server/tools.json"
KINDS = {"read", "show", "write", "setting", "delete"}


def problems_in(catalog: dict) -> list[str]:
    problems, names = [], set()
    for tool in catalog["tools"]:
        name = tool.get("name", "")
        if not name or name in names:
            problems.append(f"missing or duplicate tool name: {name!r}")
        names.add(name)
        if tool.get("kind") not in KINDS:
            problems.append(f"{name}: kind must be one of {sorted(KINDS)}")
        if bool(tool.get("asks")) != (tool.get("kind") in {"setting", "delete"}):
            problems.append(f"{name}: deletes and settings, and nothing else, must ask on the phone")
        if tool.get("parameters", {}).get("type") != "object" or not tool.get("description"):
            problems.append(f"{name}: needs a description and an object schema")
        if "user_confirmed" in tool.get("parameters", {}).get("properties", {}):
            problems.append(f"{name}: a computer can't confirm for the person")
    return problems


def main() -> int:
    canonical = json.loads(CANONICAL.read_text())
    problems = problems_in(canonical)
    if json.loads(COPY.read_text()) != canonical:
        problems.append(f"{COPY.relative_to(ROOT)} differs; copy {CANONICAL.relative_to(ROOT)} over it")
    manifests = [PLUGIN / ".claude-plugin/plugin.json", PLUGIN / ".codex-plugin/plugin.json", PLUGIN / "server/package.json"]
    if len({json.loads(path.read_text())["version"] for path in manifests}) > 1:
        problems.append("the two plugin.json files and server/package.json have different versions")
    for problem in problems:
        print(problem)
    if not problems:
        print(f"{len(canonical['tools'])} computer actions match")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
