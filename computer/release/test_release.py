"""python3 -m unittest discover computer/release — uses no network and changes nothing in the checkout."""

import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import tomllib
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import release  # noqa: E402

PROGRAM = b"#!/bin/sh\necho \"started with $*\"\nexit 7\n"


class Release(unittest.TestCase):
    def setUp(self):
        self.folder = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.folder)
        self.archives = self.folder / "archives"
        for target, about in release.TARGETS.items():
            release.write(self.archives / about["archive"], release.make_archive(target, PROGRAM))
        for name in release.INSTALLERS:
            release.write(self.archives / name, name)

    def test_a_tag_must_fit_the_version(self):
        release.check_tag(f"computer-v{release.version()}")
        for wrong in ["computer-v0.0.1", f"v{release.version()}", ""]:
            with self.assertRaises(SystemExit):
                release.check_tag(wrong)

    def test_the_registry_listing_has_this_version(self):
        listing = json.loads((release.HERE / "server.json").read_text())
        self.assertEqual([listing["version"], listing["packages"][0]["version"]], [release.version()] * 2)
        self.assertLessEqual(len(listing["description"]), 100)

    def test_the_same_program_makes_the_same_archive(self):
        for target in release.TARGETS:
            self.assertEqual(release.make_archive(target, PROGRAM), release.make_archive(target, PROGRAM))
            self.assertEqual(release.read_program(target, self.archives), PROGRAM)

    def test_a_missing_download_stops_everything(self):
        for name in ["fud-ai-linux-x64.tar.gz", *release.INSTALLERS]:
            (self.archives / name).rename(self.folder / name)
            for make in [release.npm, release.manifests]:
                with self.assertRaises(SystemExit):
                    make(self.archives, self.folder / "out")
            (self.folder / name).rename(self.archives / name)

    def test_npm_packages(self):
        out = self.folder / "npm"
        release.npm(self.archives, out)
        order = (out / "order.txt").read_text().split()
        self.assertEqual((len(order), order[-1]), (7, "fud-ai"))
        main = json.loads((out / "fud-ai/package.json").read_text())
        self.assertEqual(set(main["optionalDependencies"]), set(order[:-1]))
        for name in order:
            self.assertEqual(json.loads((out / name / "package.json").read_text())["version"], release.version())
        self.assertNotIn("scripts", main)

    @unittest.skipIf(not shutil.which("node"), "needs Node.js")
    def test_every_computer_gets_its_package(self):
        out = self.folder / "npm"
        release.npm(self.archives, out)
        for about in release.TARGETS.values():
            system, cpu = about["npm"].split("-")
            start = f"""
                Object.defineProperty(process, "platform", {{ value: "{system}" }});
                Object.defineProperty(process, "arch", {{ value: "{cpu}" }});
                require({json.dumps(str(out / "fud-ai/fud-ai.js"))});"""
            done = subprocess.run(["node", "-e", start], capture_output=True, text=True)
            self.assertIn(f"this computer ({release.package_name(about)}) is missing", done.stderr)

    @unittest.skipIf(os.name == "nt" or not shutil.which("npm"), "needs npm and a shell")
    def test_an_installed_package_starts_the_program(self):
        out, home = self.folder / "npm", self.folder / "home"
        release.npm(self.archives, out)
        name = subprocess.check_output(["node", "-p", "`fud-ai-${process.platform}-${process.arch}`"], text=True).strip()
        modules = home / "node_modules"
        for package in [name, "fud-ai"]:
            packed = subprocess.check_output(["npm", "pack", "--json", str(out / package)], cwd=self.folder, text=True, stderr=subprocess.DEVNULL)
            packed = json.loads(packed)
            packed = packed[0] if isinstance(packed, list) else next(iter(packed.values()))
            (modules / package).mkdir(parents=True)
            subprocess.check_call(["tar", "xzf", str(self.folder / packed["filename"]), "-C", str(modules / package), "--strip-components", "1"])
        done = subprocess.run(["node", str(modules / "fud-ai/fud-ai.js"), "log", "2 eggs"], capture_output=True, text=True)
        self.assertEqual((done.returncode, done.stdout), (7, "started with log 2 eggs\n"))
        shutil.rmtree(modules / name)
        done = subprocess.run(["node", str(modules / "fud-ai/fud-ai.js")], capture_output=True, text=True)
        self.assertEqual(done.returncode, 1)
        self.assertIn("without leaving out optional packages", done.stderr)

    def test_store_files(self):
        out = self.folder / "out"
        release.manifests(self.archives, out)
        sums = dict(reversed(line.split()) for line in (out / "SHA256SUMS").read_text().splitlines())
        self.assertEqual(set(sums), {file.name for file in self.archives.iterdir()})
        self.assertEqual(sums["Fud-AI.dmg"], hashlib.sha256(b"Fud-AI.dmg").hexdigest())
        scoop = json.loads((out / "scoop/fud-ai.json").read_text())
        self.assertEqual(scoop["architecture"]["arm64"]["hash"], sums["fud-ai-windows-arm64.zip"])
        self.assertIn("$version/fud-ai-windows-x64.zip", scoop["autoupdate"]["architecture"]["64bit"]["url"])
        for package, file in [("ApoorvDarshan.FudAI", "Fud-AI-Setup.exe"), ("ApoorvDarshan.FudAI.CLI", "fud-ai-windows-x64.zip")]:
            self.assertIn(sums[file].upper(), (out / f"winget/{package}/{package}.installer.yaml").read_text())
            self.assertEqual(len(list((out / "winget" / package).iterdir())), 3)
        self.assertNotIn("## ", (out / "NOTES.md").read_text())

    def test_the_linux_app_has_one_name_everywhere(self):
        """The desktop only shows the right icon and name when all of these agree."""
        desktop = release.WORKSPACE / "crates/desktop"
        found = re.search(r'pub const ID: &str = "(.+)";', (desktop / "src/linux.rs").read_text())[1]
        entry = (desktop / f"linux/{found}.desktop").read_text().splitlines()
        self.assertLessEqual({f"Icon={found}", f"StartupWMClass={found}", "Exec=fud-ai-desktop"}, set(entry))
        for script in ["make-linux.sh", "check-linux.sh"]:
            self.assertIn(f"\nid={found}\n", (release.HERE / "desktop" / script).read_text())

    def test_the_workflow_makes_every_linux_file(self):
        script = (release.HERE / "desktop/make-linux.sh").read_text()
        workflow = (release.WORKSPACE.parent / ".github/workflows/computer-release.yml").read_text()
        for name in release.INSTALLERS[2:]:
            cpu, kind = name.removeprefix("Fud-AI-linux-").split(".")
            self.assertIn(f"\n  {cpu}) ", script)
            self.assertIn(f'"$name.{kind}"', script)
            self.assertIn(f"cpu: {cpu}", workflow)

    @unittest.skipIf(os.name == "nt", "needs a Linux shell")
    def test_the_appimage_says_what_is_missing(self):
        """AppRun starts the program, or names the command for this system when WebKitGTK isn't there."""
        folder = self.folder / "image"
        program = folder / "usr/bin/fud-ai-desktop"
        # On Linux the real variable would list the libraries of /bin/sh, because the program here is a script.
        script = (release.WORKSPACE / "crates/desktop/linux/AppRun").read_text().replace("LD_TRACE_LOADED_OBJECTS", "TRACE")
        release.write(folder / "AppRun", script, 0o755)
        missing = "\tlibwebkit2gtk-4.1.so.0 => not found\n"
        release.write(program, f"#!/bin/sh\nif [ -n \"$TRACE\" ]; then cat {self.folder}/libraries; exit; fi\necho \"started with $*\"\n", 0o755)
        run = lambda: subprocess.run([str(folder / "AppRun"), "mcp"], capture_output=True, text=True)  # noqa: E731
        release.write(self.folder / "libraries", "\tlibc.so.6 => /lib/libc.so.6\n")
        self.assertEqual((run().returncode, run().stdout), (0, "started with mcp\n"))
        release.write(self.folder / "libraries", missing)
        self.assertEqual((run().returncode, run().stdout), (1, ""))
        self.assertIn("needs WebKitGTK 4.1", run().stderr)
        release.write(self.folder / "libraries", "/lib/libc.so.6: version `GLIBC_2.35' not found\n" + missing)
        self.assertIn("needs a newer Linux", run().stderr)

    def test_crates_get_their_public_names(self):
        copy = self.folder / "computer"
        copy.mkdir()
        shutil.copy(release.WORKSPACE / "Cargo.toml", copy)
        for manifest in (release.WORKSPACE / "crates").glob("*/Cargo.toml"):
            (copy / "crates" / manifest.parent.name).mkdir(parents=True)
            shutil.copy(manifest, copy / "crates" / manifest.parent.name)
        release.crates(copy)
        dependencies = tomllib.loads((copy / "Cargo.toml").read_text())["workspace"]["dependencies"]
        self.assertEqual(dependencies["fud-core"], {"path": "crates/core", "package": "fud-ai-core", "version": f"={release.version()}"})
        core = tomllib.loads((copy / "crates/core/Cargo.toml").read_text())
        self.assertEqual((core["package"]["name"], core["lib"]["name"]), ("fud-ai-core", "fud_core"))
        self.assertEqual(tomllib.loads((copy / "crates/cli/Cargo.toml").read_text())["package"]["name"], "fud-ai")
        self.assertIs(tomllib.loads((copy / "crates/desktop/Cargo.toml").read_text())["package"]["publish"], False)


if __name__ == "__main__":
    unittest.main()
