# Releasing Fud AI on the computer

The workflow is `.github/workflows/computer-release.yml`. It publishes nothing until its switches are on.

## Each release

1. Set `version` in `computer/Cargo.toml` and in `server.json` here, add its section to `RELEASE_NOTES.md`, run `cargo check` so `Cargo.lock` follows, run the tests on a Mac, and commit.
2. Start the workflow **Computer release** by hand. It tests, builds all six programs and the app for Mac, Windows and Linux, starts each one and makes the packages. It uploads nothing. The artifacts `pictures-*` show the app and its setup on each system.
3. Push the tag, such as `computer-v2.0.0`.
4. Run the **MCP Registry** workflow once the version is on npm.

Every step can run again after a failure. What is public already is left alone.

| Where | How | Switch (repository variable) |
| --- | --- | --- |
| GitHub Releases | six archives, `Fud-AI.dmg`, `Fud-AI-Setup.exe`, the six `Fud-AI-linux-*` files, `SHA256SUMS` and the source of this folder | `COMPUTER_RELEASE` (main switch) |
| npm | `fud-ai` and six `fud-ai-<system>-<cpu>` packages (Windows on ARM: `@apoorvdarshan/fud-ai-win32-arm64`) | `COMPUTER_PUBLISH_NPM` |
| macOS signature | in the archives, npm, Homebrew and `Fud-AI.dmg` | `COMPUTER_SIGN_MACOS` |
| crates.io | `fud-ai` and `fud-ai-*` | `COMPUTER_PUBLISH_CRATES` |
| Homebrew | builds it from the source on the release and follows new versions by itself | none |
| winget, Scoop | files in the `packages` artifact, sent by hand. winget has two packages: `ApoorvDarshan.FudAI` is the app, `ApoorvDarshan.FudAI.CLI` the program for the terminal | none |

## Before the first release

- Make the GitHub environment `computer-release` that only `computer-v*` tags may use.
- **npm:** done, all seven packages trust this workflow and environment. A new package has to be published once by hand from the artifact with `publish-npm.sh`, then `npm trust github <package> --file computer-release.yml --repo apoorvdarshan/fud-ai --env computer-release --allow-publish`.
- **crates.io:** the same. The first time, run `release.py crates` in a throwaway checkout and `cargo publish --workspace --allow-dirty`. The parts are called `fud-ai-core` and so on there, because `fud-core` belongs to someone else.
- **Homebrew:** nothing to set up. `fud-ai` is in Homebrew's own list ([formula](https://github.com/Homebrew/homebrew-core/blob/main/Formula/f/fud-ai.rb)), which looks for new `computer-v*` tags. `fud-ai-<version>-source.tar.gz` has to stay on every release.
- The JavaScript program in `plugins/fud-ai/server` is no longer on npm. The Claude and Cursor plugins and the download for Claude Desktop still use it, because it needs no program per system.
- **macOS:** `sign-macos.sh` signs both programs, the app and its image and has Apple check them, so a download from the browser opens without a warning. The certificate (`DEVELOPER_ID_APPLICATION_P12` and `_PASSWORD`) ends on 1 February 2027. Releases stop at that step then, until a new one is saved; what was signed before keeps working.

## The app for Mac, Windows and Linux

The app is `crates/desktop`. It has no switch of its own: it is part of the main one. The files are in `desktop/`.

- **Mac:** `make-app.sh` joins the programs for both kinds of Mac into `Fud AI.app`, and `make-dmg.sh` packs it. `window.DS_Store` holds the window's size and where the icons are.
- **The Mac app's own update** (`crates/desktop/src/renew.rs`) needs `Fud-AI.dmg` and `SHA256SUMS` on the release `computer-v<version>`, the app and its image signed by team `23RV7FYH36` and accepted by Apple, and the names `Fud AI.app`, `app.fud-ai.computer` and `app.fud-ai.computer.image`. Installed apps have these rules in them, so changing one means everybody has to download the next version by hand. A new certificate of the same team is fine. npm gets a version after GitHub, so nobody is told about one that isn't there yet.
  To try it on a Mac, put a release's `Fud-AI.dmg` and `SHA256SUMS` in a folder and run `desktop/try-update-macos.sh FOLDER`. An older copy built there updates itself in a temporary folder, and then the ways in which it must not are tried.
- **Windows:** `installer.nsi` makes one setup for x64 and ARM64. It installs for one person without an administrator, closes a running app by asking its window, gets WebView2 when it is missing, and never deletes the diary. It isn't signed, so Windows warns about an unknown publisher.
- **Linux:** the program is built in an Ubuntu 22.04 container, the oldest system it runs on, because it uses the system's GTK and WebKitGTK. `make-linux.sh` packs it as an AppImage, a .deb and an .rpm for x64 and ARM64. The AppImage doesn't bring WebKitGTK: `crates/desktop/linux/AppRun` says how to install it when it is missing. The files aren't signed, only listed in `SHA256SUMS`.
- The job `desktop-check` installs, opens, updates and uninstalls the finished files on two Macs and two Windows computers. For Linux it installs, opens and removes them on Ubuntu, Debian and Fedora (`check-linux.sh`). Nothing is published before it passes.
- `Fud-AI.dmg` can also be signed on a Mac that has the certificate in its keychain: run `sign-macos.sh` without `CERTIFICATE_P12`.

## The browser extension

It isn't part of the workflow. `extension/build.py` makes its zip with the same version, and `extension/STORE.md` has the listing in the Chrome Web Store.

## Checking the files here

```sh
python3 -m unittest discover computer/release
shellcheck computer/release/*.sh computer/release/desktop/*.sh
actionlint .github/workflows/computer-release.yml
```
