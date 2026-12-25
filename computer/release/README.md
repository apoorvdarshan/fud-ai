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
| GitHub Releases | six archives and `SHA256SUMS` | `COMPUTER_RELEASE` (main switch) |
| npm | `fud-ai` and six `fud-ai-<system>-<cpu>` packages (Windows on ARM: `@apoorvdarshan/fud-ai-win32-arm64`) | `COMPUTER_PUBLISH_NPM` |
| crates.io | `fud-ai` and `fud-ai-*` | `COMPUTER_PUBLISH_CRATES` |
| Homebrew tap | `Formula/fud-ai.rb` | `COMPUTER_UPDATE_TAP` |
| winget, Scoop | files in the `packages` artifact, sent by hand | none |

## Before the first release

- Make the GitHub environment `computer-release` that only `computer-v*` tags may use.
- **npm:** trusted publishing works only for packages that exist. Publish the six small packages once by hand from the artifact with `publish-npm.sh`, then name this workflow and environment as trusted publisher of all seven.
- **crates.io:** the same. The first time, run `release.py crates` in a throwaway checkout and `cargo publish --workspace --allow-dirty`. The parts are called `fud-ai-core` and so on there, because `fud-core` belongs to someone else.
- **Homebrew:** a fine-grained token that can write the contents of `apoorvdarshan/homebrew-tap` and nothing else, as the secret `HOMEBREW_TAP_TOKEN` of the environment. The new formula replaces the one that needs Node.js.
- The JavaScript program in `plugins/fud-ai/server` is no longer on npm. The Claude and Cursor plugins and the download for Claude Desktop still use it, because it needs no program per system.
- **macOS:** the programs aren't notarized. npm and Homebrew installs start anyway; a download from the browser has to be allowed in System Settings → Privacy & Security.

## Checking the files here

```sh
python3 -m unittest discover computer/release
shellcheck computer/release/*.sh
actionlint .github/workflows/computer-release.yml
```
