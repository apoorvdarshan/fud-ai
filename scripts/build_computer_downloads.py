#!/usr/bin/env python3
"""Packs plugins/fud-ai/server into the two files people download from the website:

    web/downloads/fud-ai.mcpb   the extension Claude Desktop installs with a double-click
    web/downloads/fud-ai.tgz    the npm package any other AI app starts with npx

    python3 scripts/build_computer_downloads.py           write both
    python3 scripts/build_computer_downloads.py --check   exit 1 if one is out of date
"""

import gzip
import io
import json
import sys
import tarfile
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PLUGIN = ROOT / "plugins/fud-ai"
SERVER = PLUGIN / "server"
EXTENSION = ROOT / "web/downloads/fud-ai.mcpb"
PACKAGE = ROOT / "web/downloads/fud-ai.tgz"


def program() -> dict[str, bytes]:
    paths = [SERVER / "package.json", SERVER / "fud-ai.mjs", SERVER / "tools.json", *sorted((SERVER / "lib").glob("*.mjs"))]
    return {path.relative_to(SERVER).as_posix(): path.read_bytes() for path in paths}


def extension() -> dict[str, bytes]:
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
    return packed | {f"server/{name}": data for name, data in program().items()}


def package() -> dict[str, bytes]:
    return {f"package/{name}": data for name, data in program().items()}


def read_zip(path: Path) -> dict[str, bytes]:
    with zipfile.ZipFile(path) as archive:
        return {name: archive.read(name) for name in archive.namelist()}


def read_tar(path: Path) -> dict[str, bytes]:
    with tarfile.open(path) as archive:
        return {entry.name: archive.extractfile(entry).read() for entry in archive}


# One fixed date and order, so the same files always make the same download.
def make_zip(files: dict[str, bytes]) -> bytes:
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w", zipfile.ZIP_DEFLATED) as archive:
        for name, data in files.items():
            entry = zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0))
            entry.compress_type = zipfile.ZIP_DEFLATED
            entry.external_attr = 0o644 << 16
            archive.writestr(entry, data)
    return buffer.getvalue()


def make_tar(files: dict[str, bytes]) -> bytes:
    buffer = io.BytesIO()
    with tarfile.open(fileobj=buffer, mode="w", format=tarfile.USTAR_FORMAT) as archive:
        for name, data in files.items():
            entry = tarfile.TarInfo(name)
            entry.size, entry.mtime = len(data), 1767225600
            entry.mode = 0o755 if name.endswith("fud-ai.mjs") else 0o644
            archive.addfile(entry, io.BytesIO(data))
    return gzip.compress(buffer.getvalue(), mtime=0)


def main() -> int:
    downloads = [(EXTENSION, extension(), read_zip, make_zip), (PACKAGE, package(), read_tar, make_tar)]
    old = [path for path, files, read, _ in downloads if not path.exists() or read(path) != files]
    if "--check" in sys.argv[1:]:
        for path in old:
            print(f"{path.relative_to(ROOT)} is out of date; run scripts/build_computer_downloads.py")
        return 1 if old else 0
    for path, files, _, make in downloads:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(make(files))
        print(f"Wrote {path.relative_to(ROOT)} ({path.stat().st_size // 1024} KB)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
