# Fud AI

Tell Claude what you ate, and it goes into the Fud AI calorie tracker on your phone. It can also log water, weight and workouts, read your diary, and change your goals.

**You need the free Fud AI app, version 9.3.0 or newer, on your phone:** [App Store](https://apps.apple.com/app/id6758935726) · [Google Play](https://play.google.com/store/apps/details?id=com.apoorvdarshan.calorietracker)

You also need Node.js 18.17 or newer on your computer, and an AI app that runs on that computer, such as Claude Code. Claude in a web browser or on a phone can't start this plugin's program.

## Connect your phone

1. In Fud AI, open Settings → Connect to Computer, turn it on and keep that page open. The phone and the computer have to be on the same Wi-Fi.
2. Say: "Connect to Fud AI on my phone."
3. If the phone shows the same six-digit code, tap Allow.

This is needed once for each phone. Afterwards, Fud AI has to be open on the phone's screen while you use it.

## Try it

- "I had two eggs and a slice of toast. Log it as breakfast."
- "How much protein do I have left today?"
- "That rice was 150 g, not 200. Fix it."
- "Compare my last two weeks of calories and weight."

## What it runs on your computer

- Your AI app starts one Node.js program from this plugin, `server/fud-ai.mjs`. It has no other packages, installs nothing and downloads no code. It stops when the AI app closes it.
- To find phones, it asks your local network which devices announce Fud AI (Bonjour). If Tailscale is installed, it also runs `tailscale status --json` to see which of your iPhones and Android phones are online, and tries Fud AI's port on them.
- While something waits to be added to your diary, it looks for the phone every five seconds. If Save for Later is off, it also does this for ten minutes after you last used it.

## What it sends, and where

- It connects straight to your phone, over your Wi-Fi or your own Tailscale network. There is no account, no analytics, and no Fud AI server in between.
- It sends the phone this computer's name when you first connect, and then each action your AI app asks for, such as a meal to log. The phone answers with what was asked, such as diary entries, body data, workouts or settings.
- The first messages, which hold this computer's name and the keys to start with, are readable on your network. Everything after them is encrypted with AES-256-GCM. The matching six-digit code shows that nobody is in between.
- Your AI app sees what the plugin reads and logs, so its company's privacy policy applies to that.
- The phone tells the program which actions it supports, so the list matches your version of the app.

## What it stores on your computer

In a `fud-ai` folder in your user settings (`~/.config/fud-ai` on Mac and Linux, `%APPDATA%\fud-ai` on Windows):

- `phones.json`: the phones you connected, their addresses, and the key each one gave this computer.
- `tools.json`: the list of actions the phone supports.
- `later`: only if you turn on Save for Later in Fud AI. What you logged while the phone was away waits here, and is deleted once it is added or refused.

On Mac and Linux, only your own user account can read these files. To remove everything, delete that folder. To cut off a computer, remove it in Fud AI under Settings → Connect to Computer.

## What asks you first

Deleting something, or changing goals, profile or settings, waits until you tap Allow on the phone. You can turn that off in the app. Logging and correcting entries doesn't ask on the phone.

Nutrition numbers are the AI's estimates, not medical advice.

## If it doesn't connect

- Keep Fud AI open and on screen. It stops answering when the phone is locked.
- Guest and office Wi-Fi often keep devices apart, and so can a VPN. Or turn on Tailscale on both devices, and Also Use Tailscale on the Connect to Computer page.
- On a Mac, allow your AI app under System Settings → Privacy & Security → Local Network, then reopen it.
- If the phone still isn't found, tell your AI the address shown on the Connect to Computer page.

[Full guide](https://www.fud-ai.app/guides/connect-computer) · [Get help or report a bug](https://github.com/apoorvdarshan/fud-ai/issues) · [Report a security problem](https://github.com/apoorvdarshan/fud-ai/security/advisories/new) · [Privacy policy](https://www.fud-ai.app/privacy) · [Source on main](https://github.com/apoorvdarshan/fud-ai/tree/main/plugins/fud-ai) · MIT License

This branch holds only the plugin, copied from `plugins/fud-ai` on `main`. Please send changes there.
