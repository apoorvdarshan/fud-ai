# Fud AI for the AI on your computer

Lets any AI app that supports MCP use [Fud AI](https://www.fud-ai.app) on your phone: log and correct food, water, weight and workouts, read your diary, and change goals and settings.

It connects straight to your phone over your own Wi-Fi, encrypted. With [Tailscale](https://tailscale.com) on for both, it also works on different networks. There is no account and no server in between. Fud AI has to be open on the phone's screen. On Android, **Work in the Background** keeps it working while the app is closed. **Save for Later** keeps what you log while the phone can't be reached, and adds it when Fud AI is open again.

## Add it to your AI app

| App | How |
|---|---|
| Claude Desktop | Open [fud-ai.mcpb](https://www.fud-ai.app/downloads/fud-ai.mcpb) and choose Install |
| Claude Code | `claude plugin marketplace add apoorvdarshan/fud-ai --sparse .claude-plugin plugins`<br>`claude plugin install fud-ai@fud-ai` |
| Codex | `codex plugin marketplace add apoorvdarshan/fud-ai --sparse .claude-plugin --sparse plugins`<br>`codex plugin add fud-ai@fud-ai` |
| OpenCode | `opencode mcp add fud-ai --global -- npx -y --allow-remote=all https://www.fud-ai.app/downloads/fud-ai.tgz` |
| Anything else | Add a local (stdio) MCP server with the settings below |

```json
{
  "mcpServers": {
    "fud-ai": {
      "command": "npx",
      "args": ["-y", "--allow-remote=all", "https://www.fud-ai.app/downloads/fud-ai.tgz"]
    }
  }
}
```

All except Claude Desktop need Node.js 18.17 or newer. npm 12 only runs a package from a web address when `--allow-remote=all` is there; it applies to this command alone.

## Connect your phone

1. In Fud AI, open Settings → Connect to Computer, turn it on and keep the page open.
2. Tell your AI: "Connect to Fud AI on my phone."
3. If both screens show the same code, tap Allow.

To use it away from home, have Tailscale on for the phone and the computer, and turn on Also Use Tailscale on that same page.

Deletes and changes to goals or settings ask on the phone first. [Full guide and help](https://www.fud-ai.app/guides/connect-computer).

## What's here

- `server`: the MCP server. No packages to install. `npm test` runs its tests against a pretend phone.
- `skills/fud-ai`: tells the AI how to log food well. Claude Code and Codex install it with the plugin.
- [`shared/computer-link`](../../shared/computer-link/README.md): how the phone and computer talk.

After changing `server`, run `python3 scripts/build_computer_downloads.py`.
