#!/usr/bin/env python3
"""Builds Fud AI as a browser extension. Nothing here uploads anything.

    build.py            makes ../target/extension/unpacked, and fud-ai-extension-<version>.zip beside it

It needs Rust with `rustup target add wasm32-unknown-unknown`. The tool that connects Rust and
JavaScript is built once into ../target/tools, in the version Cargo.lock has. The same source and the
same Rust always make the same zip.
"""

import hashlib
import json
import os
import shutil
import subprocess
import sys
import tomllib
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
WORKSPACE = HERE.parent
sys.path.insert(0, str(WORKSPACE / "release"))
from release import version  # noqa: E402  The one place with the version is ../Cargo.toml.

PUBLIC = WORKSPACE / "crates/web/public"
TARGET = Path(os.environ.get("CARGO_TARGET_DIR", WORKSPACE / "target")).resolve()
OUT = TARGET / "extension"
WASM = "wasm32-unknown-unknown"
# Only a server needs it.
LEFT_OUT = {"index.html", "manifest.webmanifest"}


def run(*command: object, **more) -> None:
    subprocess.run([str(part) for part in command], cwd=WORKSPACE, check=True, **more)


def bindgen() -> Path:
    packages = tomllib.loads((WORKSPACE / "Cargo.lock").read_text())["package"]
    number = next(one["version"] for one in packages if one["name"] == "wasm-bindgen")
    root = TARGET / "tools"
    program = root / "bin" / ("wasm-bindgen.exe" if os.name == "nt" else "wasm-bindgen")
    found = subprocess.run([program, "--version"], capture_output=True, text=True).stdout.split() if program.exists() else []
    if number not in found:
        run("cargo", "install", "wasm-bindgen-cli", "--version", number, "--locked", "--force", "--root", root)
    return program


def engine(to: Path) -> None:
    sysroot = subprocess.run(["rustc", "--print", "sysroot"], capture_output=True, text=True, check=True).stdout.strip()
    cargo_home = os.environ.get("CARGO_HOME", Path.home() / ".cargo")
    # Else the folders of whoever builds it are in the file.
    names = {cargo_home: "/cargo", sysroot: "/rust", WORKSPACE: "/fud-ai"}
    flags = "\x1f".join(f"--remap-path-prefix={folder}={name}" for folder, name in names.items())
    run("cargo", "build", "--locked", "--release", "--package", "fud-extension", "--target", WASM, "--target-dir", TARGET, env={**os.environ, "CARGO_ENCODED_RUSTFLAGS": flags, "CARGO_PROFILE_RELEASE_STRIP": "debuginfo"})
    run(bindgen(), "--target", "web", "--no-typescript", "--remove-name-section", "--remove-producers-section", "--out-dir", to, TARGET / WASM / "release/fud_extension.wasm")


def page() -> str:
    text = (PUBLIC / "index.html").read_text()
    for old, new in [
        ('<link rel="manifest" href="/manifest.webmanifest">\n', ""),
        ('<script src="/boot.js"></script>\n', '<script src="/boot.js"></script>\n<script src="/api.js"></script>\n'),
    ]:
        if text.count(old) != 1:
            raise SystemExit(f"index.html doesn't have {old.strip()} as expected")
        text = text.replace(old, new)
    return text


def pack(folder: Path, archive: Path) -> None:
    """One fixed date and order."""
    with zipfile.ZipFile(archive, "w") as out:
        for file in sorted(one for one in folder.rglob("*") if one.is_file()):
            entry = zipfile.ZipInfo(file.relative_to(folder).as_posix(), (2026, 1, 1, 0, 0, 0))
            entry.compress_type, entry.external_attr = zipfile.ZIP_DEFLATED, 0o644 << 16
            out.writestr(entry, file.read_bytes(), compresslevel=9)


def main() -> None:
    number, folder = version(), OUT / "unpacked"
    shutil.rmtree(folder, ignore_errors=True)
    shutil.copytree(PUBLIC, folder, ignore=lambda at, names: LEFT_OUT & set(names) | {".DS_Store"} & set(names))
    engine(folder / "engine")
    for file in (HERE / "page").glob("*.js"):
        if (folder / file.name).exists():
            raise SystemExit(f"{file.name} is in the page already")
        shutil.copy(file, folder)
    shutil.copytree(HERE / "icons", folder / "icons", ignore=shutil.ignore_patterns(".DS_Store"))
    (folder / "index.html").write_text(page())
    (folder / "manifest.json").write_text(json.dumps({**json.loads((HERE / "page/manifest.json").read_text()), "version": number}, indent=2, ensure_ascii=False) + "\n")
    shutil.copy(WORKSPACE.parent / "LICENSE", folder / "LICENSE.txt")
    archive = OUT / f"fud-ai-extension-{number}.zip"
    pack(folder, archive)
    print(f"{archive}\n{archive.stat().st_size / 1e6:.1f} MB, SHA-256 {hashlib.sha256(archive.read_bytes()).hexdigest()}")


if __name__ == "__main__":
    main()
