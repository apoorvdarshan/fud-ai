# Fud AI as a browser extension

The whole diary in Chrome, Edge or Brave, without the program from `computer/`. It is made for Chromebooks that have no Linux, and works on any computer with Chrome 122 or newer.

The toolbar button opens Fud AI in a tab. Right-click it and choose **Open side panel** to log beside another page.

It isn't in the Chrome Web Store yet. The draft for that is in [STORE.md](STORE.md).

## Try it

You need [Rust](https://rustup.rs) and Python 3.11 or newer.

```sh
rustup target add wasm32-unknown-unknown
./build.py
```

Then open `chrome://extensions`, turn on Developer mode, choose **Load unpacked** and pick `computer/target/extension/unpacked`. The zip for the store is beside it. The first build takes a few minutes, because it also builds `wasm-bindgen`.

## What works

| Without a key | With your own AI key |
| --- | --- |
| Logging by hand, search in the basic foods, barcodes by number, camera or photo | A photo, a label or your own words |
| Goals, water, weight, body fat, measurements, fasting, workouts, progress, health | Voice, with a service that understands speech |
| Export and import of diary files, backup and restore, undo | Coach |

A diary file from Fud AI on a phone or another computer can be imported under Settings, Data, and the other way round.

## What is left out

- **The phone's diary.** The app on the phone is reached over plain network connections, which an extension can't open. Everything about it is hidden. Move a diary with an export file instead.
- **AI programs on the computer**, such as Claude Code or Codex, Whisper, MCP and the terminal. An extension can't start programs.
- **Finding Ollama or LM Studio by itself.** Their address can be typed in under "Your own server". Ollama has to be started with `OLLAMA_ORIGINS=chrome-extension://*`.
- **Signing in to OpenRouter with a button.** It needs a server on this computer. A key works.
- **New AI models between versions.** `www.fud-ai.app/ai-models/v1.json` doesn't let extensions read it (it would need the header `access-control-allow-origin: *`), so the list is the one of the build. Any other model can be typed in.
- **Other languages.** The page is only in English so far, here as on the computer.
- **Daily copies.** Chrome keeps one diary, and removing the extension deletes it. Make a backup under Settings, Data.

In the side panel, Chrome doesn't ask for the camera or microphone. Allow them once in the tab.

## How it is built

The same page and the same Rust as `fud-ai web`, not a second version in JavaScript:

```
page (crates/web/public) → page/api.js → page/worker.js → src/lib.rs → crates/core, crates/ai
                                              ↓                              ↓
                                     page/storage.js (IndexedDB)     page/net.js (fetch)
```

- `crates/core` and `crates/ai` are compiled to WebAssembly. What a browser doesn't have is swapped in small files: `crates/types/src/platform.rs`, `crates/core/src/browser_store.rs` in place of SQLite, and `crates/ai/src/browser/` in place of the HTTP client and the programs.
- **One worker** has the diary for all tabs and the side panel, so they never disagree. It answers a request only once IndexedDB has the change. When saving fails, the page says so and the diary goes back to what was saved.
- `page/background.js` opens the tab and serves the photos.
- The page asks `extension` in `lib.js` what to hide. It is `null` everywhere else.

SQLite in WebAssembly was the other choice. It would have kept `store.rs` as it is, but adds about a megabyte and needs its own file system, while the diary fits in memory: three years of food open in about a tenth of a second.

## Permissions

| Permission | Why |
| --- | --- |
| `sidePanel` | Fud AI beside another page |
| `unlimitedStorage` | So Chrome doesn't delete the diary when the disk is full |
| One website, asked for when it is needed | To reach the AI service you connect. It is given back when you disconnect it |

Nothing is asked for at the start, and there are no content scripts: Fud AI can't see the pages you visit. The key is kept in this browser's storage, which is not encrypted, and is sent only to its own service, in a header. Redirects are never followed.

What goes out: your question and photos to your AI, a barcode's number to Open Food Facts, a request for the list of AI models to fud-ai.app, and the exercise photos from GitHub when you open the exercise library.

## Checks

```sh
node --test test/                          # the diary, backups, and where a key goes
node test/browser.mjs FOLDER [PICTURES]    # everything in a hidden Chrome; FOLDER has playwright-core in node_modules
```

Both use what `build.py` made. The version is the one in `computer/Cargo.toml`. Two builds of the same source with the same Rust give the same zip.
