# Connect to ChatGPT: the server

The Cloudflare Worker at https://connect.fud-ai.app. It lets ChatGPT read the food diary in Fud AI and
log, change or delete food and water in it. ChatGPT can't reach a phone, so the phone keeps an encrypted
copy here. [`shared/chatgpt-link/README.md`](../../shared/chatgpt-link/README.md) says how the phones, this
server and ChatGPT talk. It has nothing to do with the website's Worker in `web/`.

| Path | For |
|---|---|
| `/v1/links…` | The phones: create a link, sync, get a code, status, turn off |
| `/authorize` | The page where a person types the code from the phone, in the app's 20 languages |
| `/oauth/token`, `/oauth/register`, `/.well-known/oauth-…` | OAuth 2.1 with PKCE, by [`@cloudflare/workers-oauth-provider`](https://github.com/cloudflare/workers-oauth-provider) |
| `/mcp` | The MCP server with seven tools. Their names and fields come from `computer_link_tools.json` |
| `/.well-known/openai-apps-challenge` | `OPENAI_CHALLENGE`, for OpenAI's domain check |
| `/` | Goes to the [setup guide](https://www.fud-ai.app/guides/connect-chatgpt) |

## Run and test

```sh
npm ci
npm run check    # types and tests
npm run dev      # http://localhost:8787, needs .dev.vars
npm run e2e      # plays a phone and ChatGPT against npm run dev
```

`.dev.vars` is ignored by Git. Any values work on your computer:

```
CODE_SECRET=at-least-32-characters-of-anything-you-like
DEMO_USER=reviewer
DEMO_PASSWORD=anything
DEMO_KEY=AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=
```

To connect ChatGPT itself, the server has to be deployed: ChatGPT only talks to public https addresses.

## Deploy

1. Set the four secrets. Make random ones with `openssl rand -base64 32`.

   ```sh
   npx wrangler secret put CODE_SECRET
   ```

   | Secret | What it is |
   |---|---|
   | `CODE_SECRET` | At least 32 random characters. Protects open codes and hashes addresses for the limits. Changing it only cancels codes that are open right now |
   | `DEMO_USER`, `DEMO_PASSWORD` | The reviewer sign-in. Without all three `DEMO_` secrets, the page doesn't offer it |
   | `DEMO_KEY` | 32 random bytes in base64, the key of the sample diary |

2. `npm run deploy` runs the checks first. The first time, it creates the KV namespace `OAUTH_KV` and
   writes its id to `wrangler.toml`. Commit that. It also sets up the domain `connect.fud-ai.app`.
3. For OpenAI's domain check, put the text it shows in `OPENAI_CHALLENGE` in `wrangler.toml` and deploy again.

## The plugin

`plugin/` is what goes to OpenAI: the listing, the server's address, a short skill and the review test cases.
`npm run plugin` checks it and makes `dist/fud-ai-chatgpt-plugin.zip`. Upload that in the
[OpenAI dashboard](https://developers.openai.com/plugins/deploy/submission). A video of the test cases and the
reviewer's name and password go in the dashboard, never in the ZIP.

The reviewer sign-in opens a made-up diary with the last 30 days. It needs no phone, takes changes itself and
starts fresh every day.

## What is stored, and for how long

| What | Where | Until |
|---|---|---|
| Days and goals, encrypted by the phone | `Link`, one Durable Object for each link | The phone replaces them. Days go after 90 days |
| Changes waiting for the phone, encrypted | `Link` | The phone has made them |
| The first answer to a log call, encrypted, so a repeated call doesn't log twice | `Link` | A minute, removed with the next sync or change |
| Link id, SHA-256 of the phone's token, `ios` or `android`, and when it was created, connected, last synced and last used | `Link` | The link is deleted |
| An open code as a keyed hash, with the phone's key encrypted by `CODE_SECRET` and the code together | `OneTimeCode` | It is used, or 10 minutes |
| ChatGPT's sign-in: token hashes, scopes, link id, and the phone's key encrypted so that only ChatGPT's token opens it | `OAUTH_KV` | Turned off, or 60 days without use |
| Wrong codes, counted by a keyed hash of the address | `Guesses`, in memory only | A few minutes |

A link is deleted when the person turns it off, when nobody connects within 24 hours, or when the phone hasn't
synced for 60 days. Cloudflare can restore a Durable Object to any point in the last 30 days, so deleted
data stays there for that long. That is why the phone's key and codes are never written readable.

The key passes through the server's memory while it answers ChatGPT. It isn't kept there.

## Logs

`src/log.ts` writes the only lines: the kind of request, how it went, how long it took. Never food, codes,
keys, tokens, links or addresses; `test/server.test.ts` checks that. Cloudflare's own invocation logs would add
headers with IP addresses, so `invocation_logs` is off, query strings are removed, and there are no traces.
Don't turn them on, and don't add Logpush or a Tail Worker. `wrangler tail` and the dashboard's live view
show headers and IP addresses of requests while you watch, whatever these settings say.

## Good to know

- chatgpt.com sometimes refuses the request for its public client file from Workers, and always does from
  `wrangler dev`. `src/chatgpt.ts` then uses a copy. If ChatGPT ever changes its redirect address, change it there too.
- After five wrong codes or passwords, an address waits 1 minute, then 2, 4 and so on, up to an hour. Cloudflare
  forgets the count when it clears the memory, and a limit of 10 tries a minute stays in any case.
- Sign-ins are in KV, which can take a minute to follow. A link that was turned off is refused at once anyway,
  because every call also asks the link itself.
