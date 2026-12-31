# Fud AI on the computer

Count calories on your computer, with the AI you already have. Use it together with the Fud AI app on your phone, or without a phone. It is free.

**[Download the app for Mac, Windows or Linux](https://www.fud-ai.app/download)**. It needs macOS 12 or newer, Windows 10 or 11, or [one of these Linux systems](#the-app-on-linux).

Or use it from a terminal:

```sh
npx fud-ai web
```

That opens Fud AI in your browser. `npx fud-ai demo` shows it with a made-up diary first, and yours isn't touched.

![Fud AI in a browser: calories, macros, water, the week and today's meals](pictures/web.webp)

`npx fud-ai tui` opens the same diary in your terminal.

![Fud AI in a terminal: a calorie gauge, macro bars, water and today's meals](pictures/terminal.webp)

There are commands too:

```
$ fud-ai today --date yesterday
Friday, 25 December                         On this computer

  1,849 of 1,806 kcal                                43 over
  ██████████████████████████████████████████████████████████

  Protein   ████████████████████████████         143 / 101 g
  Carbs     ██████████████████░░░░░░░░░░         160 / 254 g
  Fat       ████████████████████████████           71 / 42 g
  Water     ██████████████░░░░░░░░░░░░░░    1,000 / 2,000 ml

  Breakfast                                              432
    08:14 🍳 Scrambled eggs on sourdough                 432
    11:31 Water                                       250 ml
```

<sub>From the demo diary.</sub>

## Install

| | |
| --- | --- |
| An app with its own window, for Mac, Windows and Linux | [fud-ai.app/download](https://www.fud-ai.app/download) |
| In Chrome, Edge or Brave, also on a Chromebook | [Chrome Web Store](https://chromewebstore.google.com/detail/apoohfnngiccnjocgejnadcfabfnakna), with [its own diary](extension/README.md) |
| With Node.js, on any system | `npm install -g fud-ai` |
| Homebrew, on macOS and Linux | `brew install fud-ai` |
| Without any of these | the program for the terminal, for macOS, Windows or Linux, from [Releases](https://github.com/apoorvdarshan/fud-ai/releases) |

### The app on Linux

The files are on [Releases](https://github.com/apoorvdarshan/fud-ai/releases?q=computer&expanded=true). Take `x64` for Intel and AMD, or `arm64` for ARM.

| Your system | File | Install it |
| --- | --- | --- |
| Ubuntu 22.04, Linux Mint 21, Debian 12 or newer | `Fud-AI-linux-x64.deb` | `sudo apt install ./Fud-AI-linux-x64.deb` |
| Fedora | `Fud-AI-linux-x64.rpm` | `sudo dnf install ./Fud-AI-linux-x64.rpm` |
| Another one, or without installing | `Fud-AI-linux-x64.AppImage` | allow it to run (`chmod +x`), then open it |

It needs glibc 2.35 and WebKitGTK 4.1 (2.38 or newer). The .deb and .rpm bring WebKitGTK along, and the AppImage says what to install when it is missing. For a newer version, download the same kind of file again: Fud AI tells you when there is one and never changes itself.

For voice, the system needs GStreamer's “good” plugins, which most desktops have. On Wayland the window opens where the desktop puts it, because apps can't choose that there.

## Start

1. **Open it:** the app, `fud-ai web` in the browser, or `fud-ai tui` in the terminal.
2. **Connect your AI:** in Settings → AI, or with `fud-ai ai connect`. That can be a key of one of about 50 services (some have a free plan), a model on your own computer through Ollama, LM Studio and others, or a program you are signed in to already, such as Claude Code or Codex.
3. **Log something:**

   ```sh
   fud-ai log 2 eggs and toast
   fud-ai log --photo lunch.jpg --meal lunch
   ```

   You see the estimate first. Press Enter to save it, or write what to change.

## With your phone

You need the free app: [App Store](https://apps.apple.com/app/id6758935726) · [Google Play](https://play.google.com/store/apps/details?id=com.apoorvdarshan.calorietracker)

1. In Fud AI on your phone, open Settings → Connect to Computer, turn it on and keep the page open.
2. On this computer, open Settings → Phone in Fud AI, or run `fud-ai connect`.
3. If both screens show the same code, tap Allow.

Your computer now shows and changes the diary on your phone. It opens at once with what was read last, then asks the phone. When the phone isn't reachable, that stays on the screen, with its time. To log food meanwhile, turn on Save for Later on the phone's Connect to Computer page. It is added once Fud AI is open again.

Did you use the diary on this computer before? It is kept. `fud-ai link move` shows what can be added to your phone and asks first. `fud-ai link computer` and `fud-ai link phone` switch between the two.

## With your AI app

Claude, Codex, OpenCode, Cursor and other apps that support MCP can read and fill the same diary:

```json
{
  "mcpServers": {
    "fud-ai": { "command": "npx", "args": ["-y", "fud-ai"] }
  }
}
```

[Steps for each app](https://www.fud-ai.app/guides/connect-computer). Then say "I had two eggs and toast, log it". Deletes and changes to goals or settings ask you first.

## Commands

| | |
| --- | --- |
| `fud-ai web`, `fud-ai tui` | open the app |
| `fud-ai log 2 eggs` | estimate, ask, save. `--yes` saves right away |
| `fud-ai today`, `fud-ai week` | see a day (`--date yesterday`) or the last 7 days |
| `fud-ai water 500ml`, `fud-ai weight 77kg` | log water or weight |
| `fud-ai ai` | show, connect, use or disconnect an AI |
| `fud-ai connect`, `fud-ai link` | connect a phone, choose the diary |
| `fud-ai export`, `fud-ai import` | a diary file as CSV, JSON or Markdown; adds a JSON one |
| `fud-ai backup`, `fud-ai restore` | everything in this computer's diary, as one file |
| `fud-ai completions zsh` | completions for your shell |

`--json` prints JSON for scripts. With the phone's diary, `--fresh` makes `today` and `week` wait for the phone instead of giving what was read last. The exit code is 0 when it worked, 1 when it didn't, 2 when the command was written wrong and 3 when the phone couldn't be reached. `fud-ai help log` explains one command.

## Your data

There is no account and no server of ours. The computer's diary is on your computer, and a phone is reached directly over your own Wi-Fi or Tailscale network, encrypted. What you ask your AI goes to the AI you chose. Barcodes are looked up at Open Food Facts.

Your files are in the folder that `fud-ai about` shows. They include a private copy of the phone's diary, so it can be shown when the phone is away; `fud-ai link forget` deletes it. Keys for an AI go in your system's keychain where there is one.

Once a day, Fud AI asks npm whether there is a newer version, and only tells you. On a Mac, the app can then update itself: click “Update and Restart” and it downloads that version from GitHub, checks that it is ours and unchanged, and opens again. Without that click nothing is downloaded or installed. If it can't replace itself, for example because it wasn't moved to Applications, it opens the download page, as it does on Windows and Linux. While it is open, it also gets the newest list of AI models from fud-ai.app, so a retired model can be replaced without an update; the request says nothing about you. `FUD_AI_NO_UPDATE_CHECK=1` turns both off.

Nutrition numbers are estimates, not medical advice.

## What the phone can't show here yet

With the phone's diary open, some things are only on the phone: photos, notes and ingredients of a food, the weight forecast, and some settings. Past fasts can't be moved to the phone.

## Build it yourself

With [Rust](https://rustup.rs):

```sh
cargo run --package fud-ai -- demo
cargo test --workspace
```

On Linux the app with its own window, and so `--workspace`, also needs `libwebkit2gtk-4.1-dev` (Fedora: `webkit2gtk4.1-devel`).

How the parts fit: [CONTRACT.md](CONTRACT.md). How a release is made: [release/README.md](release/README.md).

## Support

Fud AI is free. If it helps you, [Ko-fi](https://ko-fi.com/apoorvdarshan) and [GitHub Sponsors](https://github.com/sponsors/apoorvdarshan) keep it going. [Report a problem](https://github.com/apoorvdarshan/fud-ai/issues) · MIT License
