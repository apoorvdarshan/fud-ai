# AI provider refresh: review and rollout

## The shared catalog

Both apps read their providers' models and settings from one file,
[`ai_provider_catalog.json`](../ios/calorietracker/Resources/SharedAI/ai_provider_catalog.json).
Refresh the lists there; neither app keeps its own copy. iOS bundles the file and
reads it on first use. The Android build compiles it into `BuildConfig`, because
`AIProvider` is used without a `Context` and in plain JVM tests, so a malformed or
missing file fails the build instead of the app.

### Updates without an app update

The website serves the same lists at `https://www.fud-ai.app/ai-models/v1.json`. The phone apps
and the computer version download them about once a day and use them from the next start when
their `revision` is higher than the built-in one. `web/scripts/build-ai-models.mjs` builds the
file on every website deploy from this catalog and from
[`extra_models.json`](../computer/crates/ai/assets/extra_models.json), the models of the services
only the computer version has. Addresses are left out and the apps ignore them, so a download can
change model names and their settings but never where a key is sent, and it can't add a provider.
On-device models, Ollama and Custom come only from the app.

To change a list:

1. Edit the catalog, copy it over `computer/crates/ai/assets/ai_provider_catalog.json` (a test
   keeps the two identical), or edit `extra_models.json`.
2. Raise `revision` in the catalog, even when only `extra_models.json` changed: today's date and a
   number, such as `2026122701`. Going back to an older list also needs a higher number.
3. In `web/`, run `npm run check`, then `npx wrangler deploy`.

Apps already on phones read this file too. Only list a model whose requests they can already make.
When a model needs new app code, or a field changes its meaning, leave `v1.json` alone and give
newer apps a `v2.json`.

### Fields

`chat` holds the AI providers and `speech` the recorded speech providers. `id` is the
name each app stores for the provider, so never change it. Everything but `id` and the
photo or speech models is optional:

| Field | Meaning |
| --- | --- |
| `platforms` | `["ios"]` or `["android"]` for an entry only that app has. Without it the entry is for both. |
| `keyName` | Short name in "Paste X API key" hints. |
| `baseURL` | Default endpoint. Qwen uses Model Studio's public international (Singapore) one. |
| `photoModels`, `textModels`, `models` | Presets in picker order. The first is the default. Without `textModels`, text uses the photo models. |
| `retiring` | Offered models that get the end date note. The date itself is app text. |
| `maxPhotos`, `maxPhotosByModel` | Photos one request accepts. Groq's Qwen models take three (#712); Cerebras gets two because a key may be on its most restrictive tier. |
| `maxRequestBytes` | Largest encoded request. |
| `textOnlyModels` | Models users type in themselves that are known to refuse photos. Matches every `:variant`. |
| `thinkingModels` | Models that always think. Thinking counts toward the token limit, so they get the same extra room as Gemini (8,192 tokens) on top of the user's Max Response Tokens. |
| `reasoningEffort` | Effort sent for a model: `reasoning_effort`, `output_config.effort` for Claude, or OpenRouter's `reasoning.effort` while the user's setting is Auto. |
| `optionalReasoningModels` | OpenRouter models confirmed to accept reasoning effort `none`. Never assume it for others. Matches every `:variant`. |
| `toolsWithoutReasoning` | OpenAI models that take Coach's tools only with reasoning off. |
| `responsesForToolsPrefixes` | OpenAI models (on GMI Cloud, with their `openai/` prefix) that take Coach's tools only through the Responses API. |
| `completionTokenPrefixes` | OpenAI models that need `max_completion_tokens` on a custom endpoint. |
| `replacements`, `photoReplacements`, `textReplacements` | Removed presets and what a saved choice becomes, for both roles or for one. |

When a refresh removes a preset, add its replacement. Saved choices are rewritten once per
`revision` (`migrateModelRegistryIfNeeded` in `AIProvider.swift`, `migrateAIModelSelections` in
`PreferencesStore.kt`). Provider cases, picker order, names, icons, request code, Live Voice models
and AssemblyAI's Universal-2 fallback stay in each app.

`AIProviderCatalogTests` and `AiProviderCatalogTest` check that every provider has one
entry, lists have no duplicates, and replacements lead to offered models. Android refuses
unknown fields, which catches typos.

## The last refresh (December 2026)

OpenAI and Claude have a new default model for people who set them up from now on. Every saved
choice stays except the retired presets below. All added AI models accept photos.

| Provider | Change |
| --- | --- |
| Meta Muse (new) | `muse-ember-1.1` (default), `muse-spark-1.3`, `muse-wonder-1.0`. Sends `max_completion_tokens`; `max_tokens` is a deprecated alias there. `reasoning_effort` `none` is refused, and Ember and Wonder default to `max`. Only the standard models are offered, not the contributor ones Meta trains on. The API is not available in [every country](https://dev.meta.ai/legal/geographic-use-policy). |
| Z.ai GLM (new) | `glm-5.3-flash` (default) and `glm-5.4`. Turning thinking off is refused; the effort is `low`, `high` or `max` (the default). Photos must be under 5 MB, which the app's 1,600 px JPEGs are. An empty balance answers 429 with "Insufficient balance", shown as out of credits. `glm-5.3-flashx` is the same model, faster at over twice the price, and is left out like the text-only GLM models. |
| OpenAI | New default `gpt-6-luna` ($0.10/$0.50 per million tokens) instead of `gpt-5.4-mini`. On photos of 12 weighed dishes from [Nutrition5k](https://github.com/google-research-datasets/Nutrition5k) its calories were off by 29% (median), the old default's by 43%. |
| Claude | New default `claude-haiku-5-5` with effort `low` ($0.10/$0.50) instead of `claude-sonnet-5`: 29% off on the same dishes against 36%. A small sample, so read both as "not worse". Add `claude-sonnet-5-6` and `claude-opus-5-6`. Both always think, so they get `output_config.effort` `low`. |
| Mistral | Add `mistral-5-flash` and `mistral-5-nano` (public preview). Both always reason, according to their model card. |
| Hugging Face, Fireworks, DeepInfra | Add GLM 5.3 Flash, and Hy4.1 Flash on Hugging Face and DeepInfra. |
| OpenRouter | Add Muse Ember 1.1, GLM 5.3 Flash, Mistral 5 Nano, Claude Sonnet 5.6, Kimi K3.2 Flash (always thinks, effort `low`; default `max`) and Hy4.1 Flash (thinking off; it can only be `high` or off). `google/gemini-3.7-flash` ends on January 28, 2027 and becomes `google/gemini-3.8-flash`. |
| Gemini Audio | `gemini-transcribe-1` is the new default: same request, 37% cheaper, with a free tier. `gemini-3.5-transcribe` stays as a choice. |
| Gemini Live Voice | Add `gemini-live-1` (Google's recommended one) and `gemini-4-live`. Same connection and prices as `gemini-3.8-live`, which stays the default; without a thinking level both answer in their fast mode. Vertex AI in `asia-south1` has only 3.8, so Hosted can't move yet. |
| GPT-Live Voice | Add `gpt-live-1.2`. `gpt-live-1`, the default, ends on June 1, 2027. |
| Qwen | Add `qwen4-35b-a3b`. `qwen3-vl-plus` goes offline on March 1, 2027 and becomes `qwen3.7-plus`. |
| Gemini | `gemini-4-argon` is deprecated and already answered by `gemini-4-carbon`, so it becomes that. |

Nothing worth adding was found for xAI, Together, Groq, DeepSeek or Cerebras.

## The refresh before it

No production configuration changes are needed to review this proposal. The
local-model lineup and offline OCR are unchanged. Provider keys, base URLs,
entitlements and fallback choices are preserved except where a removed preset
has an explicit same-provider replacement. Existing working choices and moving
router aliases are not forced onto a new flagship.

| Route | Proposal |
| --- | --- |
| BYOK public defaults | Use Kimi K3 for Fireworks photos, Qwen3.5 9B for Together text; remove the unavailable public-tier presets. Existing dedicated and enterprise endpoints can still use their literal model IDs through Custom (OpenAI-compatible); the public picker does not probe a key's tier. |
| Photo and text | Add DeepSeek Flash and Cerebras Qwen 3.8 vision. Cerebras is capped at two photos and a 10 MiB encoded request to work on its most restrictive public tier. Keep non-vision models in text only. |
| Gemini, Claude, xAI, Mistral | Add Hydrogen, optional Neon/Argon/Carbon, Haiku/Sonnet/Opus 5.5, Grok 4.7, Mistral Large 4 and Ministral 8B. Coach preserves full Gemini function parts and Mistral reasoning blocks during tool exchanges, but shows only the model's answer. |
| OpenAI | Migrate deprecated 4.1/4o Mini/Nano presets to Luna. Keep GPT-5.4 Mini as the default. Optional 6.1 Terra and 6.2 Sol/Astra use Chat Completions for analysis and stateless Responses for Coach's tools. |
| Other opt-in models | Fireworks MiniMax M3.1 Flash / Kimi K3.1 Pro, Together Kimi K3.1 Pro / MiniMax M3.1 Flash (text), Qwen4-Max, OpenRouter DeepSeek V4.1 Flash, and small pinned-size Ollama tags. Router availability is not guaranteed by the underlying model's vendor. |
| Recorded speech | Mistral Voxtral Mini Transcribe 3 and AssemblyAI STT 3.7 are the new defaults (AssemblyAI retains Universal-2). Gemini uses verbatim with `store:false`; OpenAI sends `languages[]`; Deepgram Automatic explicitly detects language. Optional Voxtral Small and Groq Whisper Turbo keep the same account and recorded flow. |
| iOS local speech | Apple SpeechAnalyzer is an optional recorded provider on supported iOS 26+ devices. Pick a language and download its Apple-managed asset in Settings before using it. Native live partials are distinct and not guaranteed offline. |
| Live Voice | Qwen needs a separate Singapore workspace/key. GPT-Live 1.1 and Gemini 3.8 Live Extended Thinking are opt-in; no change to Hosted or existing defaults. |
| Hosted | Keep generation `gemini-3.5-flash-lite`, Live `gemini-3.8-live`, and recorded `nova-2` by default. Compare `nova-3` on staging via the Worker-only override before changing the default. No second billed transcription request. |

## Streaming dictation experiment

Streaming speech-to-text is not Live Voice. The Gemini, OpenAI, Mistral and xAI
adapters here are developer experiments, not mobile picker options. They cover
setup acknowledgment, audio framing, application-controlled completion,
partial/final text handling, and a bounded synthetic-fixture smoke test.

```sh
node --test scripts/test-streaming-stt-wire.mjs
```

The live smoke test takes one provider at a time, requires `ffmpeg` and the
appropriate key in the environment, and can incur usage charges. Run it only
with authorization. It emits timing and a fixture-match flag, not the key or
transcript.

```sh
node scripts/run-streaming-stt-smoke.mjs openai --allow-live
```

Accepted providers: `gemini`, `openai`, `mistral`, `xai`. See the official
[Gemini Live Transcribe](https://aistudio.google.com/docs/live-api/live-transcribe),
[OpenAI Realtime Transcription](https://developers.openai.com/api/docs/guides/realtime-transcription),
[Mistral Realtime Transcribe](https://docs.mistral.ai/studio/audio/speech-to-text/transcribe-in-realtime),
and [xAI speech-to-text](https://docs.x.ai/developers/model-capabilities/audio/speech-to-text)
docs. Connecting these codecs to mobile recording, testing interruption and
network drop, measuring accuracy/latency and checking provider costs are
acceptance gates before exposing streaming to users. xAI standalone STT is not
a replacement for Grok Live Voice.

Fable 5.2 and Grok 4.20 non-reasoning remain comparison candidates rather
than more default presets. Together's conflicting vision listings are not
enough to add photo routes for MiniMax M3.1 Flash, Qwen 3.8 Flash or GLM 5.3 Flash.

## Before merging or deploying

1. Verify both apps' saved primary and backup choices and user-entered router IDs.
2. With approved synthetic inputs, check photos, labels, structured food JSON,
   multiple Coach tool rounds, fixed/automatic dictation and Live Voice
   interruption/camera/reconnect. Documentation and fixture tests don't prove
   a particular account or region is enabled.
3. Stage the Worker model override; check WAV and m4a, Hindi and code switching,
   latency, one-charge behavior and failures before changing any production pin.
