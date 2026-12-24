#!/usr/bin/env python3
"""Packs plugins/fud-ai/server into the one-file extension Claude Desktop installs.

    python3 scripts/build_claude_desktop_extension.py           write web/downloads/fud-ai.mcpb
    python3 scripts/build_claude_desktop_extension.py --check   exit 1 if that file is out of date
"""

import io
import json
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PLUGIN = ROOT / "plugins/fud-ai"
SERVER = PLUGIN / "server"
OUTPUT = ROOT / "web/downloads/fud-ai.mcpb"


def files() -> dict[str, bytes]:
    package = json.loads((SERVER / "package.json").read_text())
    manifest = {
        "manifest_version": "0.3",
        "name": package["name"],
        "display_name": "Fud AI",
        "version": package["version"],
        "description": package["description"],
        "author": {"name": "Apoorv Darshan", "url": "https://www.fud-ai.app"},
        "homepage": package["homepage"],
        "documentation": package["homepage"],
        "support": "https://github.com/apoorvdarshan/fud-ai/issues",
        "privacy_policies": ["https://www.fud-ai.app/privacy"],
        "icon": "icon.png",
        "license": package["license"],
        "keywords": package["keywords"],
        "server": {
            "type": "node",
            "entry_point": "server/fud-ai.mjs",
            "mcp_config": {"command": "node", "args": ["${__dirname}/server/fud-ai.mjs"]},
        },
        "tools_generated": True,
        "compatibility": {"platforms": ["darwin", "win32", "linux"], "runtimes": {"node": package["engines"]["node"]}},
    }
    packed = {"manifest.json": (json.dumps(manifest, indent=2, ensure_ascii=False) + "\n").encode()}
    packed["icon.png"] = (PLUGIN / ".claude-plugin/icon.png").read_bytes()
    for path in [SERVER / "package.json", SERVER / "fud-ai.mjs", SERVER / "tools.json", *sorted((SERVER / "lib").glob("*.mjs"))]:
        packed[f"server/{path.relative_to(SERVER).as_posix()}"] = path.read_bytes()
    return packed


def main() -> int:
    wanted = files()
    if "--check" in sys.argv[1:]:
        if OUTPUT.exists():
            with zipfile.ZipFile(OUTPUT) as archive:
                if {name: archive.read(name) for name in archive.namelist()} == wanted:
                    return 0
        print(f"{OUTPUT.relative_to(ROOT)} is out of date; run scripts/build_claude_desktop_extension.py")
        return 1
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w", zipfile.ZIP_DEFLATED) as archive:
        for name, data in wanted.items():
            # One fixed date, so the same files always make the same archive.
            entry = zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0))
            entry.compress_type = zipfile.ZIP_DEFLATED
            entry.external_attr = 0o644 << 16
            archive.writestr(entry, data)
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    OUTPUT.write_bytes(buffer.getvalue())
    print(f"Wrote {OUTPUT.relative_to(ROOT)} ({len(buffer.getvalue()) // 1024} KB)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
