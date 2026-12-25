# The AI part (`fud_assistant`)

What `providers()`, `status()`, `connect()`, `choose()` and `analyze_food()` take and return.
The examples follow the answers this crate gives in its tests, shortened or filled in where that helps. Over the web, the methods
are called `providers`, `status`, `connect` and `use` (for `choose`) in `POST /api/ai`, and
`POST /api/ai/food` for `analyze_food`.

Every answer has `ok`. When something fails, `message` is ready to show and never repeats a key:

```json
{ "ok": false, "error": "bad_key", "message": "Groq didn't accept the key. Check it and paste it again." }
```

Codes to act on: `no_ai`, `no_key`, `bad_key`, `no_credit`, `daily_quota`, `quota`, `rate_limit`,
`overloaded`, `offline`, `connection`, `timeout`, `model_gone`, `no_model`, `no_vision`, `too_large`,
`photo`, `truncated`, `unreadable`, `not_installed`, `signed_out`, `not_connected`, `bad_address`,
`bad_request`, `sign_in_expired`, `stopped`, `unknown_provider`, `only_speech`, `no_speech`,
`not_saved`, `failed`. Treat one you don't know like `failed`.
Barcodes add `bad_barcode`, `not_found`, `no_nutrition` and `unavailable`; speech adds `no_speech_ai` and
`no_words`.

## `providers()`

Programs come first, then services, local servers and `custom`. It asks local servers, installed
programs and connected services, all at once, and answers after 0.4 seconds at most. What is still being
looked at says so, and goes on in the background: ask again until nothing has `checking` or `loadingModels`.
A finished look at a program is kept for 5 minutes, one that found it signed out for 4 seconds.

```json
{
  "ok": true,
  "providers": [
    {
      "id": "claude-code", "name": "Claude Code", "kind": "program",
      "needsKey": false, "keyUrl": null, "free": false,
      "models": [
        { "id": "haiku", "name": "Claude Haiku", "vision": true },
        { "id": "default", "name": "Your default", "vision": true }
      ],
      "defaultModel": "sonnet", "model": null,
      "ready": true, "status": "Installed and signed in",
      "installHint": "https://code.claude.com/docs/en/setup",
      "note": "Counts towards the limits of your own Claude plan.",
      "billsKey": null, "installed": true, "signedIn": true, "version": "2.1.358",
      "signIn": "claude auth login", "speech": false, "chat": true
    },
    {
      "id": "groq", "name": "Groq", "kind": "key",
      "needsKey": true, "keyUrl": "https://console.groq.com/keys", "free": true,
      "models": [
        { "id": "qwen/qwen3.8-27b", "name": "qwen/qwen3.8-27b", "vision": true },
        { "id": "openai/gpt-oss-20b", "name": "openai/gpt-oss-20b", "vision": false }
      ],
      "defaultModel": "qwen/qwen3.8-27b", "model": "qwen/qwen3.8-27b",
      "ready": true, "status": "Connected with GROQ_API_KEY", "installHint": null,
      "note": "Free with a daily limit, and fast.",
      "env": "GROQ_API_KEY", "baseUrl": null, "signIn": null, "speech": true, "chat": true
    }
  ]
}
```

| Field | Meaning |
| --- | --- |
| `kind` | `program`, `key`, `local` or `custom` |
| `ready` | A key is saved, a local server is running with a model, or a program is installed and not known to be signed out. It doesn't mean it is the chosen one; that is in `status()`. |
| `checking` | Programs and local servers: not known yet whether it is signed in or running. `status` is "Checking". An installed program is `ready` meanwhile. |
| `loadingModels` | `models` isn't complete yet |
| `model` | The model saved for it, or `null` |
| `models[].vision` | `null` when nobody knows. The list is empty for a local server that isn't running. |
| `installHint` | A web page, for programs and local servers |
| `signIn` | Program: the command to type in a terminal. OpenRouter: `"browser"`. Otherwise `null`. |
| `signedIn` | Programs only. `null` when only a real question would show it. |
| `billsKey` | Programs only. The environment variable whose key pays instead of the plan, or `null`. |
| `env` | Not for programs. An environment variable with a key that can be used, or `null`. |
| `baseUrl` | The address, for `local` and `custom` |
| `speech`, `chat` | Can turn speech into text; can answer. Deepgram and AssemblyAI have `chat: false`. |

With `ANTHROPIC_API_KEY` set, Claude Code says so in three places. The same goes for
`ANTHROPIC_AUTH_TOKEN`, and for Codex with `CODEX_API_KEY`:

```json
{
  "status": "Installed, bills ANTHROPIC_API_KEY",
  "note": "ANTHROPIC_API_KEY is set, so Claude Code bills that key instead of your plan. Unset it to use your plan.",
  "billsKey": "ANTHROPIC_API_KEY"
}
```

Codex ignores `OPENAI_API_KEY` here, so nothing is said about it. Grok only uses `XAI_API_KEY` when
nobody is signed in; its `note` says that.

## `status()`

Quick: it asks no server, program or keychain.

```json
{
  "ok": true,
  "ready": true, "provider": "groq", "name": "Groq", "model": "qwen/qwen3.8-27b", "vision": true,
  "billsKey": null,
  "backups": [{ "provider": "mistral", "name": "Mistral", "model": "mistral-small-2603", "ready": true }],
  "speech": { "provider": "groq", "model": "whisper-large-v3-turbo", "name": "Groq" },
  "context": "I'm vegan.", "referenceFoods": false,
  "signIn": null
}
```

Without an AI, `ready` is `false` and `provider`, `name` and `model` are `null`. `speech` is `null`
when nothing can turn speech into text. `vision` is also true when only a backup can see photos.
While a sign-in is open, `signIn` is `{ "provider": "openrouter", "url": "https://openrouter.ai/auth?…" }`.

## `connect(args)`

Checks the AI with a tiny real question and saves it only when that works. This can take some
seconds, for a program or a local model up to minutes.

| Argument | Meaning |
| --- | --- |
| `provider` | Its `id` |
| `key` | For services. Without one, the saved key is used, then the one in `env`. |
| `useEnv` | `true` changes from a saved key to the one in `env` |
| `model` | Optional |
| `baseUrl` | For `local` and `custom`: `localhost:8080` is enough |
| `signIn`, `code` | OpenRouter only, see below |

```json
{ "provider": "mistral", "key": "…" }
```

```json
{
  "ok": true, "provider": "mistral", "model": "mistral-small-2603", "selected": false,
  "warning": "Too many requests to Mistral right now. Wait a minute and try again."
}
```

- `warning` is `null`, or says why it can't answer right now although it is connected and saved.
  Show it.
- `selected` says whether this is now the chosen AI. Only the first one becomes that by itself; for
  a later one, offer `choose`.
- A program that isn't there or isn't signed in adds what helps:

```json
{
  "ok": false, "error": "not_installed", "message": "Goose isn't installed on this computer.",
  "installHint": "https://goose-docs.ai/docs/getting-started/installation"
}
```

```json
{
  "ok": false, "error": "signed_out", "message": "GitHub Copilot CLI isn't signed in. Sign in to it and try again.",
  "signIn": "copilot login"
}
```

### Signing in to OpenRouter

The terminal can do it in one call, which opens the browser and waits up to ten minutes:

```json
{ "provider": "openrouter", "signIn": true }
```

The web page opens the address itself. First `start`, which returns at once:

```json
{ "provider": "openrouter", "signIn": "start" }
```

```json
{
  "ok": true,
  "signIn": { "url": "https://openrouter.ai/auth?callback_url=http%3A%2F%2Flocalhost%3A50086%2Fcallback&code_challenge=…&code_challenge_method=S256&key_label=Fud+AI&state=…" }
}
```

Then `wait`, which answers when the person has agreed (up to ten minutes):

```json
{ "provider": "openrouter", "signIn": "wait" }
```

If the browser is on another computer and can't come back, send the code from its address instead:

```json
{ "provider": "openrouter", "code": "…" }
```

`true`, `wait` and `code` end like any other `connect`:

```json
{ "ok": true, "provider": "openrouter", "model": "openrouter/free", "selected": true, "warning": null }
```

`sign_in_expired` means: begin again with `start`. `stopped` means the person said no.

## `choose(args)`

Changes only what is given and returns the same as `status()`.

```json
{
  "provider": "groq", "model": "qwen/qwen3.8-27b",
  "backups": [{ "provider": "mistral" }, { "provider": "claude-code", "model": "haiku" }],
  "speech": "groq", "context": "I'm vegan.", "referenceFoods": true
}
```

- `backups` replaces the whole list, in order. `[]` removes all.
- `speech` is an ID, `{ "provider", "model" }`, `"whisper"` for the program on this computer, or
  `null` for automatic.
- `context` is the person's own words for every request, up to 4000 characters.
- `referenceFoods` uses USDA values where a food's name is clear.
- A service without a key answers `not_connected`; connect it first.

## `analyze_food(request, events)`

```json
{ "text": "an egg", "photos": [{ "data": "<base64>", "type": "image/jpeg" }], "kind": "auto", "context": { "language": "en" } }
```

This is the web's form; in Rust it is a `FoodRequest`. `text` or a photo is enough. `kind` is
`food`, `label` or `auto`. `context.language` is optional and only `language` is read.

On the way come `{ "type": "progress", "text": "Looking at your photo" }` and, when a backup takes
over, `{ "type": "progress", "text": "Asking Mistral" }`. Then:

```json
{
  "ok": true,
  "foods": [
    {
      "name": "Egg", "brand": null, "emoji": "🥚", "grams": 50.0,
      "serving": { "amount": 1.0, "unit": "piece", "options": [{ "unit": "piece", "grams": 50.0 }] },
      "calories": 72, "protein": 6.3, "carbs": 0.4, "fat": 4.8,
      "nutrients": { "sodium": 71.0 },
      "ingredients": [], "allergens": ["egg"], "confidence": "estimate"
    }
  ],
  "provider": "groq", "model": "qwen/qwen3.8-27b"
}
```

- `provider` and `model` are the ones that answered, which can be a backup.
- `grams` and `emoji` can be `null`. A nutrient that isn't known is missing, never 0.
- `nutrients` uses the diary's keys (`saturatedFat`), and `label.mcg.Chromium` for others on a label.
- `ingredients` holds `{ "name", "grams", "calories", "protein", "carbs", "fat" }`, some with
  `allergens` or `reference`. The food's own numbers are their sum.
- `confidence` is `estimate`, `label` or `reference`. With `reference`, the food's field of that name
  has the USDA name.
- `question` from the contract is never sent.
