# Releasing Fud AI on the computer

The workflow is `.github/workflows/computer-release.yml`. It publishes nothing until its switches are on.

## Each release

1. Set `version` in `computer/Cargo.toml` and in `server.json` here, add its section to `RELEASE_NOTES.md`, run `cargo check` so `Cargo.lock` follows, run the tests on a Mac, and commit.
2. Start the workflow **Computer release** by hand. It tests, builds all six programs, starts each one and makes the packages. It uploads nothing.
3. Push the tag, such as `computer-v2.0.0`.
4. Run the **MCP Registry** workflow once the version is on npm.

Every step can run again after a failure. What is public already is left alone.

| Where | How | Switch (repository variable) |
| --- | --- | --- |
| GitHub Releases | six archives, `SHA256SUMS` and the source of this folder | `COMPUTER_RELEASE` (main switch) |
| npm | `fud-ai` and six `fud-ai-<system>-<cpu>` packages (Windows on ARM: `@apoorvdarshan/fud-ai-win32-arm64`) | `COMPUTER_PUBLISH_NPM` |
| macOS signature | in the archives, npm and Homebrew | `COMPUTER_SIGN_MACOS` |
| crates.io | `fud-ai` and `fud-ai-*` | `COMPUTER_PUBLISH_CRATES` |
| Homebrew tap | `Formula/fud-ai.rb` | `COMPUTER_UPDATE_TAP` |
| winget, Scoop | files in the `packages` artifact, sent by hand | none |

## Before the first release

- Make the GitHub environment `computer-release` that only `computer-v*` tags may use.
- **npm:** done, all seven packages trust this workflow and environment. A new package has to be published once by hand from the artifact with `publish-npm.sh`, then `npm trust github <package> --file computer-release.yml --repo apoorvdarshan/fud-ai --env computer-release --allow-publish`.
- **crates.io:** the same. The first time, run `release.py crates` in a throwaway checkout and `cargo publish --workspace --allow-dirty`. The parts are called `fud-ai-core` and so on there, because `fud-core` belongs to someone else.
- **Homebrew:** nothing to set up. The tap looks at npm every six hours and updates its formula by itself. To have it at once, make a fine-grained token that can write the contents of `apoorvdarshan/homebrew-tap` and nothing else, save it as the secret `HOMEBREW_TAP_TOKEN` of the environment, and turn the switch on.
- The JavaScript program in `plugins/fud-ai/server` is no longer on npm. The Claude and Cursor plugins and the download for Claude Desktop still use it, because it needs no program per system.
- **macOS:** `sign-macos.sh` signs both programs and has Apple check them, so a download from the browser opens without a warning. The certificate (`DEVELOPER_ID_APPLICATION_P12` and `_PASSWORD`) ends on 1 February 2027. Releases stop at that step then, until a new one is saved; what was signed before keeps working.

## Checking the files here

```sh
python3 -m unittest discover computer/release
shellcheck computer/release/*.sh
actionlint .github/workflows/computer-release.yml
```
