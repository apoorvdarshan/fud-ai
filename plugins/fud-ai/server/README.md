# Fud AI for the AI on your computer

Lets any AI app that supports MCP use the [Fud AI](https://www.fud-ai.app) calorie tracker on your phone. Tell Claude, Codex, OpenCode or another assistant what you ate, and it goes into your diary.

**You need the free Fud AI app, version 9.3.0 or newer, on your phone:** [App Store](https://apps.apple.com/app/id6758935726) · [Google Play](https://play.google.com/store/apps/details?id=com.apoorvdarshan.calorietracker)

## Add it to your AI app

```json
{
  "mcpServers": {
    "fud-ai": { "command": "npx", "args": ["-y", "fud-ai"] }
  }
}
```

It needs Node.js 18.17 or newer. [Steps for Claude, Codex, OpenCode and others](https://www.fud-ai.app/guides/connect-computer).

## Connect your phone

1. In Fud AI, open Settings → Connect to Computer, turn it on and keep the page open.
2. Tell your AI: "Connect to Fud AI on my phone."
3. If both screens show the same code, tap Allow.

Then try "I had two eggs and toast, log it" or "How much protein do I have left today?"

## What it can do

- Log and correct food, water, weight, fasts and workouts
- Read your diary, totals and progress
- Change goals and settings

Deletes and changes to goals or settings ask on the phone first.

## Privacy

It talks straight to your phone over your own Wi-Fi, or your Tailscale network, and the connection is encrypted. There is no account and no server of ours in between. The AI app you use does see what it reads and logs. This computer keeps the connection key, the list of tools and, if you turn on Save for Later, what still waits to be added. Fud AI has to be open on the phone's screen.

[Source code](https://github.com/apoorvdarshan/fud-ai/tree/main/plugins/fud-ai) · [Report a problem](https://github.com/apoorvdarshan/fud-ai/issues) · MIT License
