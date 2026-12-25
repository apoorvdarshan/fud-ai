# Releasing Fud AI on the computer

Nothing here has run yet. The workflow does nothing until it is copied to `.github/workflows/`, and publishes nothing until its switches are on.

## Each release

1. Set `version` in `computer/Cargo.toml`, run `cargo check` so `Cargo.lock` follows, and commit.
2. Start the workflow **Computer release** by hand. It tests, builds all six programs, starts each one and makes the packages. It uploads nothing.
3. Push the tag, such as `computer-v2.0.0`.
4. Run the **MCP Registry** workflow once the version is on npm.

Every step can run again after a failure. What is public already is left alone.

| Where | How | Switch (repository variable) |
| --- | --- | --- |
| GitHub Releases | six archives and `SHA256SUMS` | `COMPUTER_RELEASE` (main switch) |
| npm | `fud-ai` and six `fud-ai-<system>-<cpu>` packages | `COMPUTER_PUBLISH_NPM` |
| crates.io | `fud-ai` and `fud-ai-*` | `COMPUTER_PUBLISH_CRATES` |
| Homebrew tap | `Formula/fud-ai.rb` | `COMPUTER_UPDATE_TAP` |
| winget, Scoop | files in the `packages` artifact, sent by hand | none |

## Before the first release

- Copy `computer-release.yml` to `.github/workflows/`, and make the GitHub environment `computer-release` that only `computer-v*` tags may use.
- **npm:** trusted publishing works only for packages that exist. Publish the six small packages once by hand from the artifact with `publish-npm.sh`, then name this workflow and environment as trusted publisher of all seven.
- **crates.io:** the same. The first time, run `release.py crates` in a throwaway checkout and `cargo publish --workspace --allow-dirty`. The parts are called `fud-ai-core` and so on there, because `fud-core` belongs to someone else.
- **Homebrew:** a fine-grained token that can write the contents of `apoorvdarshan/homebrew-tap` and nothing else, as the secret `HOMEBREW_TAP_TOKEN` of the environment. The new formula replaces the one that needs Node.js.
- **MCP Registry:** `server.json` and the check in `mcp-registry.yml` still read `plugins/fud-ai/server/package.json`, so move or update them together with the switch to this program. `scripts/build_computer_downloads.py` also still packs the JavaScript program.
- **macOS:** the programs aren't notarized. npm and Homebrew installs start anyway; a download from the browser has to be allowed in System Settings → Privacy & Security.

## Checking the files here

```sh
python3 -m unittest discover computer/release
shellcheck computer/release/*.sh
actionlint computer/release/computer-release.yml
```
