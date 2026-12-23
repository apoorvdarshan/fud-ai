# Fud AI in your AI chat

Tell ChatGPT, Claude or another AI what you ate, and get a link that opens the meal in Fud AI, ready to add.

**Connector address:** `https://mcp.fud-ai.app/mcp` (no account or key needed)

How to connect each AI: https://www.fud-ai.app/guides/log-food-from-ai-chat

## What it does

It is a small [MCP](https://modelcontextprotocol.io) server with two actions:

| Action | What it does |
| --- | --- |
| `search_foods` | Looks up a plain food in the [USDA list the apps use](../shared/reference-foods/README.md) |
| `create_meal_link` | Turns foods and their nutrition into an "Add to Fud AI" link, with a small meal card in chats that show cards |

The AI chat works out what is on the plate. The server only looks things up and builds the link, so it stores nothing, needs no account, and can't read anyone's diary. Nothing is logged until the person confirms the meal in the app.

It is a separate Cloudflare Worker from the [website](../web), with its own limits, so it can't slow the site down.

## The link

```
https://mcp.fud-ai.app/add?f=White+rice,200g,260kcal,4.8P,57.2C,0.4F&f=Boiled+egg,50g,78kcal,6.3P,0.6C,5.3F&meal=lunch
```

The meal is written in the link in plain words, for two reasons: AI chats often retype links, and people can see what they are adding. A link with any unreadable food is refused, so a typing slip can't log a wrong meal. The format is described in the [Fud AI skill](../skills/fud-ai/SKILL.md), which lets an AI write the link with no connector at all.

On a phone, `/add` forwards to `https://www.fud-ai.app/add-meal?d=…`, the link both apps already open. On a computer it shows the meal and a code to scan.

## Run your own

You don't need to. If you prefer your own copy, you need Node 22 or later and a Cloudflare account.

```sh
git clone --filter=blob:none https://github.com/apoorvdarshan/fud-ai.git
cd fud-ai/mcp
npm ci
```

In `wrangler.toml`, delete the `[[routes]]` and `[limits]` blocks and set `workers_dev = true`. Then:

```sh
npx wrangler deploy
```

Wrangler prints your address. Add `/mcp` to the end and use it as the connector address. Links it makes use your address too, and still open the same app.

To try it on your computer first, run `npm run dev`.

## Working on it

```sh
npm run check    # types and tests
npm run deploy   # the same checks, then publish
```

Pushing to `main` publishes the website but not this server; run `npm run deploy` here.
