#!/usr/bin/env python3
"""Makes what a release of Fud AI on the computer needs. Nothing here uploads anything.

    release.py version [TAG]                 print the version; fail when the tag is another one
    release.py archive TARGET PROGRAM OUT    one download, such as fud-ai-macos-arm64.tar.gz
    release.py npm ARCHIVES OUT              the npm packages, one folder each, from the downloads
    release.py manifests ARCHIVES OUT        SHA256SUMS, Homebrew, Scoop and winget files
    release.py crates                        rename and version the crates in this checkout for crates.io
"""

import argparse
import gzip
import hashlib
import io
import json
import re
import sys
import tarfile
import tomllib
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
WORKSPACE = HERE.parent
TARGETS = json.loads((HERE / "targets.json").read_text())
# The app in a window of its own, for those who never use a terminal.
INSTALLERS = ["Fud-AI.dmg", "Fud-AI-Setup.exe"]
DOWNLOADS = [*(about["archive"] for about in TARGETS.values()), *INSTALLERS]
REPOSITORY = "https://github.com/apoorvdarshan/fud-ai"
SITE = "https://www.fud-ai.app"
DESCRIPTION = "Calorie tracker for your browser and terminal, with your own AI"
KEYWORDS = ["calorie-tracker", "nutrition", "food-diary", "macros", "health", "cli", "tui", "mcp", "mcp-server", "model-context-protocol", "fud-ai"]
# "fud-core" on crates.io is someone else's, so all parts get one clear prefix there.
CRATES = {name: "fud-ai-" + name.removeprefix("fud-") for name in ["fud-types", "fud-core", "fud-assistant", "fud-link", "fud-web", "fud-tui"]}


def version(workspace: Path = WORKSPACE) -> str:
    found = tomllib.loads((workspace / "Cargo.toml").read_text())["workspace"]["package"]["version"]
    if not re.fullmatch(r"\d+\.\d+\.\d+", found):
        raise SystemExit(f"The version must look like 2.0.0, not {found}")
    return found


def check_tag(tag: str) -> None:
    if tag != f"computer-v{version()}":
        raise SystemExit(f"The tag {tag} doesn't fit version {version()} in computer/Cargo.toml")


def program_name(target: str) -> str:
    return "fud-ai.exe" if TARGETS[target]["os"] == "win32" else "fud-ai"


def package_name(about: dict) -> str:
    """npm's spam filter refuses the plain name of the one for Windows on ARM, and says to use a scope then."""
    return ("@apoorvdarshan/" if about["npm"] == "win32-arm64" else "") + f"fud-ai-{about['npm']}"


def licence() -> bytes:
    return (WORKSPACE.parent / "plugins/fud-ai/server/LICENSE").read_bytes()


# One fixed date and order, so the same program always makes the same file.
def make_archive(target: str, program: bytes) -> bytes:
    files = [(program_name(target), program, 0o755), ("LICENSE", licence(), 0o644)]
    buffer = io.BytesIO()
    if TARGETS[target]["archive"].endswith(".zip"):
        with zipfile.ZipFile(buffer, "w", zipfile.ZIP_DEFLATED) as archive:
            for name, data, mode in files:
                entry = zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0))
                entry.compress_type = zipfile.ZIP_DEFLATED
                entry.external_attr = mode << 16
                archive.writestr(entry, data)
        return buffer.getvalue()
    with tarfile.open(fileobj=buffer, mode="w", format=tarfile.USTAR_FORMAT) as archive:
        for name, data, mode in files:
            entry = tarfile.TarInfo(name)
            entry.size, entry.mtime, entry.mode = len(data), 1767225600, mode
            archive.addfile(entry, io.BytesIO(data))
    return gzip.compress(buffer.getvalue(), mtime=0)


def read_program(target: str, archives: Path) -> bytes:
    path, name = archives / TARGETS[target]["archive"], program_name(target)
    if path.suffix == ".zip":
        with zipfile.ZipFile(path) as archive:
            return archive.read(name)
    with tarfile.open(path) as archive:
        return archive.extractfile(name).read()


def check_complete(archives: Path) -> None:
    missing = [name for name in DOWNLOADS if not (archives / name).is_file()]
    if missing:
        raise SystemExit(f"Missing: {', '.join(missing)}")


def write(path: Path, data: bytes | str, mode: int = 0o644) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data.encode() if isinstance(data, str) else data)
    path.chmod(mode)


def npm(archives: Path, out: Path) -> None:
    """The small packages come first in `order.txt`: fud-ai needs them to be there already."""
    check_complete(archives)
    number, order = version(), []
    shared = {
        "version": number, "license": "MIT", "author": "Apoorv Darshan (https://www.fud-ai.app)", "homepage": SITE,
        "repository": {"type": "git", "url": f"git+{REPOSITORY}.git", "directory": "computer"}, "bugs": f"{REPOSITORY}/issues",
    }
    for target, about in TARGETS.items():
        name, program = package_name(about), program_name(target)
        manifest = {"name": name, "description": f"The Fud AI program for {about['npm']}. Install fud-ai instead.", **shared,
                    "os": [about["os"]], "cpu": [about["cpu"]], "files": [program], "preferUnplugged": True}
        write(out / name / "package.json", json.dumps(manifest, indent=2) + "\n")
        write(out / name / program, read_program(target, archives), 0o755)
        write(out / name / "LICENSE", licence())
        write(out / name / "README.md", f"The Fud AI program for {about['npm']}. Install [fud-ai](https://www.npmjs.com/package/fud-ai), which picks the right one.\n")
        order.append(name)
    manifest = {
        "name": "fud-ai", "mcpName": "io.github.apoorvdarshan/fud-ai", "description": DESCRIPTION, **shared,
        "bin": {"fud-ai": "fud-ai.js"}, "files": ["fud-ai.js"], "engines": {"node": ">=18.17"}, "keywords": KEYWORDS,
        "optionalDependencies": {name: number for name in order},
    }
    write(out / "fud-ai/package.json", json.dumps(manifest, indent=2) + "\n")
    write(out / "fud-ai/fud-ai.js", (HERE / "npm/fud-ai.js").read_bytes(), 0o755)
    write(out / "fud-ai/README.md", (HERE / "npm/README.md").read_bytes())
    write(out / "fud-ai/LICENSE", licence())
    write(out / "order.txt", "\n".join([*order, "fud-ai"]) + "\n")


def manifests(archives: Path, out: Path) -> None:
    check_complete(archives)
    number = version()
    digests = {name: hashlib.sha256((archives / name).read_bytes()).hexdigest() for name in DOWNLOADS}
    sums = {about["npm"]: digests[about["archive"]] for about in TARGETS.values()}
    urls = {about["npm"]: f"{REPOSITORY}/releases/download/computer-v{number}/{about['archive']}" for about in TARGETS.values()}
    # The section of this tag in RELEASE_NOTES.md. Without one, GitHub writes the notes.
    notes = (WORKSPACE.parent / "RELEASE_NOTES.md").read_text().split(f"\n## computer-v{number}\n")
    if len(notes) == 2:
        write(out / "NOTES.md", notes[1].split("\n## ")[0].strip() + "\n")
    write(out / "SHA256SUMS", "".join(f"{digest}  {name}\n" for name, digest in digests.items()))

    formula = (HERE / "homebrew.rb.in").read_text().replace("@VERSION@", number)
    for name in ["darwin-arm64", "darwin-x64", "linux-arm64", "linux-x64"]:
        formula = formula.replace(f"@URL {name}@", urls[name]).replace(f"@SHA {name}@", sums[name])
    write(out / "homebrew/fud-ai.rb", formula)

    windows = {"64bit": "win32-x64", "arm64": "win32-arm64"}
    download = f"{REPOSITORY}/releases/download/computer-v$version/"
    archive = {about["npm"]: about["archive"] for about in TARGETS.values()}
    scoop = {
        "version": number, "description": DESCRIPTION, "homepage": SITE, "license": "MIT",
        "architecture": {bits: {"url": urls[name], "hash": sums[name]} for bits, name in windows.items()},
        "bin": "fud-ai.exe",
        "checkver": {"url": "https://registry.npmjs.org/fud-ai/latest", "jsonpath": "$.version"},
        "autoupdate": {"architecture": {bits: {"url": download + archive[name]} for bits, name in windows.items()}},
    }
    write(out / "scoop/fud-ai.json", json.dumps(scoop, indent=4) + "\n")

    # winget has the app and the command-line program as two packages. The names in "Installed apps"
    # differ, or winget would take one for the other and offer the wrong update.
    schema = "# yaml-language-server: $schema=https://aka.ms/winget-manifest.{}.1.28.0.schema.json\n\n"
    setup = "Fud-AI-Setup.exe"
    programs = "".join(
        f"  - Architecture: {cpu}\n    InstallerUrl: {urls[name]}\n    InstallerSha256: {sums[name].upper()}\n"
        for cpu, name in [("x64", "win32-x64"), ("arm64", "win32-arm64")]
    )
    packages = {
        "ApoorvDarshan.FudAI": {
            # One file for both processors: the setup picks the right program.
            "installer": "InstallerType: nullsoft\nScope: user\nUpgradeBehavior: install\nProductCode: Fud AI\n"
                         "Dependencies:\n  PackageDependencies:\n    - PackageIdentifier: Microsoft.EdgeWebView2Runtime\n"
                         f"Installers:\n  - Architecture: x64\n    InstallerUrl: {REPOSITORY}/releases/download/computer-v{number}/{setup}\n"
                         f"    InstallerSha256: {digests[setup].upper()}\n",
            "name": "Fud AI", "description": "Free, open-source calorie tracker that uses your own AI",
            "moniker": "fud-ai", "tags": ["ai", "calorie-counter", "calorie-tracker", "fitness", "food", "nutrition"],
        },
        "ApoorvDarshan.FudAI.CLI": {
            "installer": "InstallerType: zip\nNestedInstallerType: portable\nNestedInstallerFiles:\n  - RelativeFilePath: fud-ai.exe\n"
                         f"    PortableCommandAlias: fud-ai\nInstallers:\n{programs}",
            "name": "Fud AI CLI", "description": DESCRIPTION,
            "moniker": "fud-ai-cli", "tags": ["calorie-tracker", "cli", "mcp", "nutrition", "tui"],
        },
    }
    for package, about in packages.items():
        folder = out / "winget" / package
        head = f"PackageIdentifier: {package}\nPackageVersion: {number}\n"
        write(folder / f"{package}.yaml", schema.format("version") + head + "DefaultLocale: en-US\nManifestType: version\nManifestVersion: 1.28.0\n")
        write(folder / f"{package}.installer.yaml", schema.format("installer") + head
              + f"{about['installer']}ManifestType: installer\nManifestVersion: 1.28.0\n")
        write(folder / f"{package}.locale.en-US.yaml", schema.format("defaultLocale") + head
              + "PackageLocale: en-US\nPublisher: Apoorv Darshan\nPublisherUrl: https://www.fud-ai.app\n"
              + f"PublisherSupportUrl: {REPOSITORY}/issues\nPackageName: {about['name']}\nPackageUrl: {SITE}\nLicense: MIT\nLicenseUrl: {REPOSITORY}/blob/main/plugins/fud-ai/server/LICENSE\n"
              + f"ShortDescription: {about['description']}\nMoniker: {about['moniker']}\nTags:\n" + "".join(f"  - {tag}\n" for tag in about["tags"])
              + f"ReleaseNotesUrl: {REPOSITORY}/releases/tag/computer-v{number}\nManifestType: defaultLocale\nManifestVersion: 1.28.0\n")


def crates(workspace: Path = WORKSPACE) -> None:
    """The code keeps saying `fud_core`; only the names on crates.io differ."""
    root = workspace / "Cargo.toml"
    text, number = root.read_text(), version(workspace)
    for name, published in CRATES.items():
        text, count = re.subn(
            rf'(?m)^{name} = \{{ path = "(crates/[a-z]+)" \}}$',
            lambda found, name=name, published=published: f'{name} = {{ path = "{found[1]}", package = "{published}", version = "={number}" }}', text)
        if count != 1:
            raise SystemExit(f"{name} isn't in {root} as expected")
    root.write_text(text)
    for manifest in sorted((workspace / "crates").glob("*/Cargo.toml")):
        text = manifest.read_text()
        name = tomllib.loads(text)["package"]["name"]
        if name in CRATES:
            text = text.replace(f'name = "{name}"\n', f'name = "{CRATES[name]}"\n', 1)
            if "[lib]" not in text:
                text += f'\n[lib]\nname = "{name.replace("-", "_")}"\n'
            manifest.write_text(text)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="command", required=True)
    commands.add_parser("version").add_argument("tag", nargs="?")
    archive = commands.add_parser("archive")
    archive.add_argument("target", choices=TARGETS)
    archive.add_argument("program", type=Path)
    archive.add_argument("out", type=Path)
    for name in ["npm", "manifests"]:
        command = commands.add_parser(name)
        command.add_argument("archives", type=Path)
        command.add_argument("out", type=Path)
    commands.add_parser("crates")
    args = parser.parse_args()
    if args.command == "version":
        if args.tag:
            check_tag(args.tag)
        print(version())
    elif args.command == "archive":
        write(args.out / TARGETS[args.target]["archive"], make_archive(args.target, args.program.read_bytes()))
    elif args.command == "crates":
        crates()
    else:
        {"npm": npm, "manifests": manifests}[args.command](args.archives, args.out)


if __name__ == "__main__":
    sys.exit(main())
