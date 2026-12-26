<p align="center">
  <a href="https://fud-ai.app"><img src="web/assets/opengraph.jpg" width="100%" alt="Fud AI: Just say what you ate. Brulee, a pink ice-cream character, says egg on toast and a latte is 454 calories, above photos of ramen, egg on toast, a latte and an apple."></a>
</p>

<h1 align="center">Fud AI</h1>

<p align="center">
  <strong>A free, open-source calorie tracker for iPhone and Android.</strong><br>
  Talk to it, snap a photo, scan a barcode or type. You check the numbers, then they go in your diary.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/iOS-17.6+-blue?logo=apple" alt="iOS">
  <img src="https://img.shields.io/badge/Android-8.0+-green?logo=android" alt="Android">
  <img src="https://img.shields.io/badge/swift-5-orange?logo=swift" alt="Swift">
  <img src="https://img.shields.io/badge/kotlin-2.2-7F52FF?logo=kotlin" alt="Kotlin">
  <img src="https://img.shields.io/badge/UI-SwiftUI%20%2F%20Compose-purple" alt="UI">
  <img src="https://img.shields.io/badge/privacy-local--first-brightgreen" alt="Local-first privacy">
  <img src="https://img.shields.io/badge/languages-iOS%2019%20%2F%20Android%2019-blue" alt="iOS 19 languages / Android 19 languages">
  <img src="https://img.shields.io/badge/license-MIT-green" alt="License">
  <img src="https://img.shields.io/badge/Udyam-Registered-green" alt="Udyam Registered">
  <img src="https://img.shields.io/badge/D--U--N--S-311099925-blue" alt="D-U-N-S 311099925">
  <a href="https://github.com/apoorvdarshan/fud-ai/stargazers"><img src="https://img.shields.io/github/stars/apoorvdarshan/fud-ai?style=flat&logo=github&color=yellow" alt="GitHub stars"></a>
  <a href="https://apps.apple.com/us/app/fud-ai-calorie-tracker/id6758935726"><img src="https://img.shields.io/badge/App%20Store-Download-black?logo=apple" alt="App Store"></a>
  <a href="https://play.google.com/store/apps/details?id=com.apoorvdarshan.calorietracker"><img src="https://img.shields.io/badge/Google%20Play-Download-414141?logo=googleplay" alt="Google Play"></a>
</p>

---

Open-source calorie and nutrition tracker for iPhone, iPad, and Android. Log food by voice, photo, barcode, text, or manual entry; review the estimate before saving; and track macros, water, progress, and workouts. Use your own AI key, choose a supported on-device option, or subscribe to optional Hosted Plus/Pro without managing a key. The core tracker has no required account, general Fud AI-operated cloud sync, analytics, or ads. The optional 18+ Weekly Challenge shares a display profile and aggregate scores, not your raw diary.

**In 9.3.0:** Home has the calorie gauge with maintenance and deficit beside it, and Camera and Voice sit next to the round **+**, with your voice assistant above it. Progress has three pages: Progress, Challenge and Health. New since 9.2.0: planning food up to 14 days ahead, foods that log themselves, Connect to Computer, 12 more vitamins and minerals, nutrient limits, USDA numbers, your own serving units, a smoother weight trend, and any number of backup AI models. [Release notes](RELEASE_NOTES.md)

**On your computer:** [download the app for Mac or Windows](https://www.fud-ai.app/download). It's free, needs no account, and works with or without your phone.

Normal updates preserve existing local and Health data.

[App Store](https://apps.apple.com/us/app/fud-ai-calorie-tracker/id6758935726) · [Google Play](https://play.google.com/store/apps/details?id=com.apoorvdarshan.calorietracker) · [Mac and Windows](https://www.fud-ai.app/download) · [Website](https://fud-ai.app) · [Discord `/ask`](https://discord.gg/Py4VrFctP3) · [Report an Issue](https://github.com/apoorvdarshan/fud-ai/issues/new?template=bug_report.yml) · [Request a Feature](https://github.com/apoorvdarshan/fud-ai/issues/new?template=feature_request.yml)

---

## Screenshots

Real screens from the iPhone app, captured on a simulator with made-up data using [`scripts/screenshots/capture-ios.sh`](scripts/screenshots/capture-ios.sh). Android has the same pages, and both have a light mode too.

<table>
  <tr>
    <td align="center" valign="top" width="33%">
      <img src="web/assets/screenshots/home.webp" width="230" alt="Home with the calorie gauge, macro bars, water and today's diary">
      <br><br>
      <b>Home</b>
      <br>
      <sub>What you've had and what's left, with maintenance and your deficit beside the gauge. Meals, water and fasts share one diary.</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="web/assets/screenshots/live-voice.webp" width="230" alt="Live Voice confirming eggs and a latte, with an Undo button">
      <br><br>
      <b>Live Voice</b>
      <br>
      <sub>Talk to log meals, scan food and ask about your day, with an Undo for every change. Runs on Plus or Pro, or your own Gemini, OpenAI, xAI or Qwen key.</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="web/assets/screenshots/food.webp" width="230" alt="A yogurt bowl entry with its photo, calories, macros and serving">
      <br><br>
      <b>Edit Food</b>
      <br>
      <sub>Every entry keeps its photo, serving and full nutrition. Change any value and the day's totals update.</sub>
    </td>
  </tr>
  <tr>
    <td align="center" valign="top" width="33%">
      <img src="web/assets/screenshots/nutrition.webp" width="230" alt="Nutrition Details with water, macros and other nutrients">
      <br><br>
      <b>Nutrition Details</b>
      <br>
      <sub>Everything you've had today against your goals, from water and macros to vitamins and minerals.</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="web/assets/screenshots/progress.webp" width="230" alt="Progress with the weight chart, trend line and forecast">
      <br><br>
      <b>Progress</b>
      <br>
      <sub>Weight, body fat and calories over any dates, with a smooth trend and a forecast for your goal.</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="web/assets/screenshots/weekly-challenge.webp" width="230" alt="Weekly Challenge with rank, points and a bar for each day">
      <br><br>
      <b>Weekly Challenge</b>
      <br>
      <sub>Optional, 18+. Earn points for logging and hitting your goals, and see where you rank this week.</sub>
    </td>
  </tr>
  <tr>
    <td align="center" valign="top" width="33%">
      <img src="web/assets/screenshots/health.webp" width="230" alt="Health page with an estimated health age and diet quality">
      <br><br>
      <b>Health</b>
      <br>
      <sub>An estimated health age and a diet quality score, worked out on your phone. Not a medical assessment.</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="web/assets/screenshots/coach.webp" width="230" alt="Coach suggesting dinners that fit the calories and protein left">
      <br><br>
      <b>Coach</b>
      <br>
      <sub>Ask about your own numbers. Coach looks up your diary, weight, workouts, water and steps to answer.</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="web/assets/screenshots/workouts.webp" width="230" alt="Workout diary with sets, reps, weight and the calorie burn button">
      <br><br>
      <b>Workouts</b>
      <br>
      <sub>Log sets, reps, weight and effort, then work out the calories you burned.</sub>
    </td>
  </tr>
  <tr>
    <td align="center" valign="top" width="33%">
      <img src="web/assets/screenshots/exercise-library.webp" width="230" alt="Exercise library with search, filters and photos">
      <br><br>
      <b>Exercise Library</b>
      <br>
      <sub>877 exercises with photos, filters by muscle and equipment, and a page for each one.</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="web/assets/screenshots/ai-models.webp" width="230" alt="AI Models settings with a provider, model, key and backup">
      <br><br>
      <b>AI Models</b>
      <br>
      <sub>Use any of 18 providers with your own key, or a model on your phone. Add backups, and see the free options.</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="web/assets/screenshots/voice-settings.webp" width="230" alt="Voice Assistant settings with the orb and eight characters">
      <br><br>
      <b>Voice Assistant</b>
      <br>
      <sub>Talk to the plain orb or one of eight characters, and give yours a name, a color and a personality.</sub>
    </td>
  </tr>
</table>

## Features

### Logging
- **Photo & Scan menu** — open Camera to take a photo or scan a barcode, or choose Photos to import an image
- **Multi-photo Camera** — keep taking photos, review them horizontally, add an optional note, then analyze up to 10 separate images together
- **iOS Share Extension** — send a food photo from Photos or another app directly into Fud AI for review and logging
- **Barcode lookup** — scan packaged foods on iOS and Android and fill nutrition from Open Food Facts when product data is available
- **USDA reference values (optional)** — when the AI names a generic food that matches the USDA database bundled in the app, its calorie and macro estimate is replaced with USDA values for the estimated weight. Matched ingredients are marked USDA; it works offline, needs no key and is off by default
- **Multi-photo library import** — select up to 10 existing images, add an optional note, and analyze them together
- **Plan ahead** — add food to any day up to 14 days from now; it waits there and starts counting when the day comes
- **Text input** — type food descriptions
- **Voice input** — speak your meals hands-free (6 STT options with per-provider language selection, see below)
- **iOS Siri Shortcuts** — say phrases like "Log food in Fud AI", "Calories today in Fud AI", or "Log my weight in Fud AI"; the phrase guide lives under + → Describe Meal → Siri Phrases. Shortcuts actions also log water, read a day's diary, edit or delete an entry, and export the diary as JSON or CSV
- **Manual Entry** — log known calories and macros without AI
- **Smart serving units** — AI can show slices, pieces, cups, ml, or other visible serving units while grams stay the source of truth. You can also name your own, such as “one yogurt”
- **Review nutrition unlock** — correct calories, macros, and detailed nutrients before logging, then lock again so serving changes scale from your edits
- **Meal What if?** — preview how a reviewed meal changes today's calories and macros, then ask AI for a practical suggestion before logging
- **Saved Meals** — Recents, Frequent, and Favorites with safer swipe actions, search, and drag-to-reorder
- **Repeating foods** — choose Repeat… on a logged food (a daily vitamin, your morning coffee) and it logs itself on the days and at the time you pick; pause it, skip the next day, or stop it from Saved Meals. Entries are added when the app opens, once per day, and a deleted one never comes back
- **Retryable analysis** — failed image analysis offers Retry and Cancel without limiting the number of retries

### Intelligence
- **AI Coach tab** — multi-turn chat with memory. Coach can look up your weight, body fat, measurements, nutrients against your goals, water, steps, workouts (from the app or a watch), logged fasts, saved and planned foods, diet quality and health age, then answer questions like "what's my expected weight in 30 days?", "am I getting enough fiber?" or "how did my training go this week?". It also knows where everything is in the app, so you can ask how to do something. It never treats a missing meal log as proof that you fasted. Camera/photo attachments work on both platforms. Memory persists across launches; Reset starts a fresh conversation. Long-press any reply to copy.
- **AI Access** — free Bring Your Own Key: pick provider, model, custom instructions, and speech language directly on device. Add as many backup models as you like; when one fails or hits its limit, the next one answers. Text and chat use the same models as photos, or their own. (The optional Fud AI Premium proxy from earlier iOS versions has been discontinued.)
- **Apple Intelligence** — on supported iPhones, choose it as your model or as one of your backups. It runs on the phone and needs no key. Reading food photos with it needs iOS 27.
- **AI optional nutrient goals** — estimate detailed nutrient goals from profile data without changing calorie/protein/carbs/fat formulas.
- **Goal-aware prompt chips** — suggested questions change based on whether your goal is Lose / Gain / Maintain
- **Weight forecast and trend** — when you could reach your goal weight, on your calorie goal and at your recent pace. A smooth trend line evens out daily ups and downs, and a note tells you when a sudden jump on the scale is probably water. Coach uses the same dates.
- **Resilient requests** — transient provider overloads (503 / 529 / 429) auto-retry with 1s / 2s / 4s exponential backoff across both food analysis and Coach chat, so short spikes resolve invisibly

### Tracking
- **Expanded nutrients** per entry — macros plus sugar, fiber, fats, cholesterol, sodium, potassium, calcium, iron, magnesium, zinc, vitamins, folate, omega-3, and more when available
- **Custom Home nutrient cards** — swap the top cards from protein/carbs/fat to fiber, sodium, vitamin D, calcium, or other tracked nutrients
- **Optional nutrient goals and limits** — set or AI-estimate a goal, or an upper limit, for the non-macro nutrients; these stay separate from the calorie and macro calculator
- **Scrollable week calendar** — swipe to any past week, configurable start day
- **Food log sorting** — keep the default grouped view, or sort meal sections by latest logging order from the Home screen
- **Progress charts** — switch between weight, optional body fat, and calculated workout burn, alongside calorie history and macro averages (1W to All Time, or a custom range with your own start and end dates)
- **Diet quality score and health age** — Progress scores the nutrients you log (0–100, against general dietary guidelines) and estimates a health age from weight, activity, diet quality and water; both are calculated on the device, explained in the app, and can be switched off in App Settings. Not a medical assessment. Rules: [shared/health-insights](shared/health-insights/README.md)
- **Progress summaries** — weight and body-fat ranges show average and net change for the selected week, month, or longer window
- **Decimal nutrition totals** — macros and detailed nutrients preserve decimal precision in logs, Home, widgets, and View More
- **Weight History** — tap-to-delete past entries and sync supported deletions to Apple Health / Health Connect
- **Goal tracking** — set target weight, BMR/TDEE auto-calculation; goal-reached alert fires from both manual logs and Apple Health reads
- **Adaptive Goals** — weekly calorie correction from observed weight trend; pinned macros stay pinned and unlocked macros auto-balance. On by default for new installs (stays off if you hand-edit your plan during onboarding)
- **Six activity levels** — Sedentary, Light, Moderate, Active, Very Active, and Extra Active use work and training descriptions instead of step-count requirements
- **Custom meal times** — choose when Breakfast, Lunch, Dinner, and Snack begin; the app uses those boundaries for automatic meal grouping
- **Optional water tracking** — off by default; set any practical daily goal, quick-log one to three glasses or a custom amount, see progress below calories, optionally schedule a local reminder once a day or every 1–4 hours between two times, and optionally write water logs to Apple Health / Health Connect behind their own switch
- **Optional fasting tracking** — off by default; choose a 1–168 hour goal, start/end/cancel from the Home + menu, keep an active timer through app restarts, optionally receive a local goal alert, and edit or delete completed sessions without changing nutrition totals

### Workouts
- **Workout diary & logger** — plan exercises by day, swipe between weeks, and log sets, reps, weight, and RPE without starting a timer
- **Gender-aware exercise illustrations** — selected exercise detail views use matched four-phase male/female v2 sequences in one consistent hand-drawn visual system, with the original exercise photos retained as the fallback for entries that do not yet have authored artwork
- **Calculated workout burn** — estimate a day's calorie burn from the logged work, review or delete burn history in Progress, and optionally sync those records with Apple Health / Health Connect
- **Exercise library** — switch in place to 877 exercises with photos, primary/secondary muscle and equipment filters, search, sort, and per-exercise detail pages; the last diary/library view persists
- **Coach workout context** — Coach can retrieve workout plans, preferences, completed sessions, sets, reps, RPE, and calculated burn when answering training questions

### Health & platform
- **Apple Health** — bidirectional sync for body measurements, meal nutrition, and calculated workout calories; Siri food/weight logs use the same HealthKit paths, and Energy Burn Goals can estimate calorie targets from active/total energy while macros stay editable
- **Use it from your computer** — turn on Connect to Computer and the AI on your computer (Claude, Codex, OpenCode or any app that supports MCP) can log meals, answer questions about your diary and change goals in the app on your phone. It runs over your own Wi-Fi or Tailscale, asks on the phone before deletes and settings, and is off by default. [Set it up](https://www.fud-ai.app/guides/connect-computer) · [Source](plugins/fud-ai)
- **Fud AI on the computer** — the tracker itself for macOS, Windows and Linux. [Download the app](https://www.fud-ai.app/download) for Mac or Windows, or run `npx fud-ai web` for the browser and `npx fud-ai tui` for the terminal. Free, with your own AI (a key, a local model, or Claude Code, Codex and others you are signed in to), and with its own diary or the one on your phone. [Commands and pictures](computer)
- **Bluetooth scales** — step on your smart scale with Fud AI open and the weight is logged for you, with Undo, on iOS and Android. Reads Fitdays / iComon, Xiaomi Mi, Renpho / QN, OKOK / Chipsea, Etekcity, Eufy, Yunmai, PICOOC, Sinocare / IFIT and Scale Up scales, plus scales that follow the Bluetooth weight-scale standard. Listen-only: no command is ever sent to the scale, and a connected scale is let go within seconds so its own app can reach it. Turned on in Settings › Health & Data, after which the Progress weight and body-fat cards have a From Scale button that shows the weight as it is read, and a scale that is awake can be chosen without standing on it. Body fat is logged with the weight on scales that broadcast their body measurement (verified on a Fitdays scale): it is estimated in the app from the scale's resistance reading, your height, weight and sex with published equations, so it differs from the scale's own app. No muscle, bone or visceral-fat figures. Only while the app is in front; connect-type scales are decoded from published protocol descriptions and are less proven than broadcast ones. On Android 12 and later it uses the Nearby devices permission, declared as never used for location; Android 11 and older only hand Bluetooth search results to an app with the Location permission, so it is asked for there when a scale is searched for, and the location itself is never read
- **Health Connect** — Android sync for nutrition, weight, body fat, and calculated workout calories, with permission reconciliation and backfill support; Energy Burn Goals can use recent energy data for calorie targets; optional read-only import of workouts other apps (Garmin Connect, Coros, Strava, Samsung Health, Fitbit, …) share with Health Connect into Workouts and Progress
- **Local-only fasting records** — fasting sessions are intentionally not written to Apple Health or Health Connect; eligible OS backup/device transfer may still include them according to device settings
- **Restore after a reinstall** — on a fresh install or new phone, food, weight, body-fat, and calculated workout-burn records previously written by Fud AI can restore from Apple Health / Health Connect; local workout plans and set details require an OS backup/device transfer
- **Optional iCloud / Google Drive Backup** — off until you turn it on in Settings → Data Management; iPhone uses iCloud, Android uses Google Drive after sign-in at that toggle, or when a returning user taps Restore on the Welcome back screen during setup; restore keeps original Health IDs so samples are not duplicated
- **Apple Watch** — watchOS app and complications show calories, macros, and compact water progress when water tracking is enabled
- **Widgets** — iOS offers Fud AI in Small, Medium, and Large, small Protein, and a separate small/Lock Screen Water widget; the small Water widget has a **+** that adds 250 ml without opening the app (it is saved to the diary, and to Apple Health when that is on, the next time Fud AI opens); Android offers Calorie, Protein, Today, and Water Glance widgets that update from local snapshots
- **Share the App** — native iOS share sheet from About → forwards App Store URL plus a personalized message and `fud-ai.app` link; message body localized into all 18 iOS languages
- **Update check** — About shows the installed app version, opens the App Store / Play Store when a newer version is available, and shows a tab dot for pending updates
- **Theme color** — iOS and Android Settings let users change the app accent, with matching home screen / launcher icons
- **Languages** — iOS and Android support 19 languages: Arabic, Azerbaijani, Czech, Dutch, English, French, German, Hindi, Italian, Japanese, Korean, Polish, Portuguese (Brazil), Romanian, Russian, Simplified Chinese, Spanish, Turkish, Ukrainian. The app auto-selects by the phone's Language setting.
- **Meal reminders** — customizable breakfast, lunch, dinner notifications
- **Dark mode** — system, light, or dark
- **Metric & imperial** units

## AI Providers

Pick a provider for food analysis, meal what-if suggestions, optional nutrient-goal estimation, and Coach chat. BYOK requests go directly to the configured provider. Apple Intelligence on supported iPhones and downloadable Gemma models are separate on-device options. Not every provider model accepts photos or supports Coach's tools.

| Provider | Format | Highlight | Needs API Key |
|----------|--------|-----------|:---:|
| Google Gemini | Gemini API | Gemini 3.5 Flash-Lite (default), Gemini 4 Hydrogen | Yes |
| OpenAI | Chat Completions and Responses | GPT-5.4 Mini (default), GPT-6 Luna, optional 6.1/6.2 | Yes |
| Anthropic Claude | Messages API | Sonnet 5 (default), Haiku 5.5, Sonnet and Opus 5.6 | Yes |
| xAI Grok | OpenAI-compatible | Grok 4.6, 4.3 and 4.7 | Yes |
| Meta Muse | OpenAI-compatible | Muse Ember 1.1 (default), Muse Spark 1.3, Muse Wonder 1.0; not available in every country | Yes |
| OpenRouter | OpenAI-compatible | Presets and free-form IDs; free routing depends on capacity and region | Yes, or sign in |
| Together AI | OpenAI-compatible | Qwen 3.5 9B, Kimi K3.1 Pro, MiniMax M3.1 Flash (text) | Yes |
| Groq | OpenAI-compatible | Qwen 3.8 27B (text and images), GPT-OSS (text) | Yes |
| Hugging Face | OpenAI-compatible | Gemma 4 / 3 and Qwen 3.5 / 2.5 VL (open-weight router, free-form IDs) | Yes, or sign in |
| Fireworks AI | OpenAI-compatible | Kimi K3, MiniMax M3.1 Flash, GLM 5.3 Flash | Yes |
| DeepInfra | OpenAI-compatible | Gemma 4 / 3 vision models, GLM 5.3 Flash | Yes |
| Mistral | OpenAI-compatible | Mistral Small and Large 4, Mistral 5 Flash and Nano, Ministral 14B | Yes |
| DeepSeek | OpenAI-compatible | DeepSeek Flash (photos and text), V4 Pro (text) | Yes |
| Alibaba Qwen | OpenAI-compatible | Qwen 3.8 Flash and Qwen4-Max; Qwen Live uses a separate workspace key | Yes |
| Z.ai GLM | OpenAI-compatible | GLM 5.3 Flash (default), GLM 5.4 | Yes |
| Cerebras | OpenAI-compatible | Qwen 3.8 27B (photos and text), GPT-OSS 120B (text) | Yes |
| Ollama | OpenAI-compatible (local) | Qwen 3 VL, Gemma 4, Llama 3.2 Vision, LLaVA, Moondream | No |
| Custom (OpenAI-compatible) | OpenAI-compatible | You set base URL + free-form model name | Optional |

## Speech-to-Text Providers

Pick how voice input is transcribed. System Speech Recognition shows live partial results, but may use the network depending on the device and language. Recorded providers show text after you stop. Use Provider Auto, Use Device Language, or an explicit hint where supported.

| Provider | Notes |
|----------|-------|
| System Speech Recognition | Built-in live recognition; not guaranteed offline |
| Downloadable speech models | Whisper Base, Parakeet v3, Qwen3-ASR; see [model requirements](local-models/README.md) |
| Apple SpeechAnalyzer | Optional offline recorded transcription on supported iOS devices with the selected language asset installed |
| Gemini Audio | Gemini 3.5 Transcribe in verbatim mode |
| OpenAI | GPT-Transcribe via `/v1/audio/transcriptions` |
| Groq | Whisper Large v3, optional Turbo |
| Mistral | Voxtral Mini Transcribe 3, optional Small |
| Deepgram | Nova-3 for BYOK; explicit language detection with Automatic |
| AssemblyAI | STT 3.7 with Universal-2 for broader language coverage |

For Android phones where native speech is inconsistent, Groq (Whisper) or Deepgram are recommended alternatives; the developer currently uses Groq.

OpenRouter and Hugging Face also work without a key to paste: tap **Sign In with OpenRouter** or **Sign In with Hugging Face** and use your own account there. [How it works](docs/ai-sign-in.md).

API keys and sign-ins are stored encrypted on-device: **iOS Keychain** on iOS and **EncryptedSharedPreferences backed by Android Keystore** on Android.

[Release notes and upgrade changes](RELEASE_NOTES.md)

## How It Works

```
Photo(s) / Text / Voice
        │
        ▼
  BYOK provider API
        │
        └── Your backup models, in your order, if configured (on iPhone these can include Apple Intelligence)
        │
        ▼
  JSON nutrition response
        │
        ▼
  User reviews & edits
        │
        ▼
  FoodStore.addEntry()  ──▶  UserDefaults (local) + Apple Health (optional)
```

For the Coach chat, every turn builds a slim system prompt from your live profile, BMR formula in use, weight forecast, today's date/timezone, and a one-line snapshot of available data. Coach then pulls relevant ranges of weight, body fat, measurements, nutrient totals, food entries, water, steps, workouts, or explicitly logged fasting sessions on demand via tool calling — ask "what was my weight in March?" or "how did my completed fasts line up with training this week?" and it fetches only the slice it needs. Coach never infers fasting from gaps in the food log.

## Calorie & Macro Calculation

The app calculates personalized daily targets using established nutrition science formulas:

| Step | Formula | Details |
|------|---------|---------|
| **BMR** | Katch-McArdle | `370 + 21.6 × lean mass (kg)` — used when body fat % is known |
| **BMR** | Mifflin-St Jeor | `10w + 6.25h − 5a ± 5` — fallback when body fat is unknown |
| **TDEE** | BMR × activity | Multiplier ranges from 1.2 (sedentary) to 1.9 (extra active) |
| **Daily Calories** | TDEE + adjustment | Adjustment = `weeklyChangeKg × 7700 / 7` (deficit or surplus) |
| **Protein** | Activity + goal | `0.8 – 2.2 g/kg` body weight by activity, plus +0.2 g/kg during cutting phase (Helms et al 2014); when body fat % is known, Activity Level also shows the equivalent g/kg lean-mass multiplier |
| **Fat** | Fixed ratio | `0.6 g/kg` body weight |
| **Carbs** | Auto-balanced | Remainder from calories − protein − fat (any macro can be pinned; max 2 pinned) |

All values can be manually overridden in Settings, with a **Recalculate Goals** button to snap back to formula defaults.

## Architecture

| Component | Details |
|-----------|---------|
| **Language** | Swift 5, SwiftUI, iOS 17.6+ |
| **Storage** | UserDefaults (local JSON), Keychain (API keys) |
| **AI** | `GeminiService` for food + label analysis, `ChatService` for multi-turn Coach chat, both route across all 18 providers |
| **Speech** | Native `SFSpeechRecognizer` / Android `SpeechRecognizer` or remote providers via `SpeechService` (m4a upload) |
| **Health** | HealthKit / Health Connect read-write paths for body measurements, meal nutrition, calculated workout calories, and opt-in water writes, with UUID-tagged samples for safe delete |
| **Pattern** | `@Observable` + `.environment()`, main actor isolation |
| **Localization** | `Localizable.xcstrings` (String Catalog), 18 iOS languages, auto-selected by iPhone's system language |
| **Dependencies** | Native platform frameworks; detailed app data and API keys remain local, with only opt-in Weekly Challenge profile/aggregate fields sent to Fud AI |

### Repo Layout

```
fud-ai/
├── ios/          # SwiftUI iOS app (iOS 17.6+)
├── android/      # Kotlin + Jetpack Compose app (Android 8.0+)
├── web/          # Marketing site — https://fud-ai.app (static HTML/CSS, Cloudflare Workers)
├── APPSTORE.md   # App Store Connect listing copy (iOS)
├── PLAYSTORE.md  # Google Play Console listing copy (Android)
└── README, LICENSE, CONTRIBUTING, SECURITY, .github/
```

### Source Layout (iOS)

```
ios/
├── calorietracker.xcodeproj/         # Xcode project
├── calorietrackerTests/              # Unit test target (boilerplate)
├── calorietrackerUITests/            # UI test target (boilerplate)
├── FudAIWidgets/                     # Widget extension target (Home + Lock Screen)
└── calorietracker/
    ├── calorietrackerApp.swift       # Entry point, environment setup
    ├── ContentView.swift             # 5-tab layout (Home, Progress, Coach, Settings, Workouts)
    ├── Localizable.xcstrings         # String Catalog, 19 languages
    ├── Models/
    │   ├── AIProvider.swift          # LLM providers and settings; models are in Resources/SharedAI
    │   ├── SpeechProvider.swift      # 6 STT options + Keychain settings
    │   ├── ChatMessage.swift         # Coach chat message model
    │   ├── UserProfile.swift         # BMR/TDEE/macro calculations
    │   ├── FoodEntry.swift           # Food item with macros and expanded optional nutrients
    │   └── WeightEntry.swift         # Weight log entry
    ├── Views/
    │   ├── OnboardingView.swift      # 15-step onboarding flow
    │   ├── ChatView.swift            # Coach tab: bubbles, prompt chips, reset
    │   ├── FoodResultView.swift      # AI result review & edit
    │   ├── RecentsView.swift         # Saved Meals (Recents / Frequent / Favorites)
    │   ├── VoiceInputView.swift      # Native + remote STT routing
    │   ├── HomeComponents.swift      # Week strip, macro cards
    │   ├── ProgressComponents.swift  # Shared progress cards, nutrition averages, stats
    │   ├── WeightAndBodyFatCharts.swift # Weight and body fat trend charts
    │   ├── WeightAndBodyFatLogs.swift # Weight and body fat log sheets, history
    │   └── BluetoothScaleSettingsView.swift # Bluetooth scale settings and the "Logged / Undo" card
    ├── Services/
    │   ├── GeminiService.swift       # Food/label analysis, routes 18 providers
    │   ├── ChatService.swift         # Multi-turn Coach chat, routes 18 providers
    │   ├── SpeechService.swift       # Remote STT router (Gemini / OpenAI / Groq / Deepgram / AssemblyAI)
    │   ├── WeightPrediction.swift    # Weight forecast, shared by Progress, Home and Coach
    │   ├── WeightTrend.swift         # Trend line on the weight chart, note about water weight
    │   ├── KeychainHelper.swift      # iOS Keychain wrapper
    │   └── Scale/
    │       ├── ScaleDecoder.swift            # Byte formats of the Bluetooth scale families
    │       ├── ScaleWeighIn.swift            # When a reading is finished; log, ask, or already logged
    │       └── BluetoothScaleManager.swift   # Listen-only CoreBluetooth reader for the chosen scale
    └── Stores/
        ├── FoodStore.swift            # Food CRUD + favorites
        ├── WeightStore.swift          # Weight CRUD (auto-syncs profile weight)
        ├── ProfileStore.swift         # @Observable wrapper over UserProfile
        ├── ChatStore.swift            # Coach chat history (persisted locally)
        ├── NotificationManager.swift  # Local notification scheduler, including optional water reminders
        ├── WaterStore.swift           # Local water entries and daily goal
        ├── StrengthWorkoutStore.swift # Local workout diary, sets, and burn history
        └── HealthKitManager.swift     # Apple Health bridge (body + nutrition + workout burn + water)
```

## Build & Run

```bash
# Clone. --filter=blob:none downloads only the files in the current version,
# not every image and binary in the history.
git clone --filter=blob:none https://github.com/apoorvdarshan/fud-ai.git
cd fud-ai
```

### iOS

```bash
xcodebuild -project ios/calorietracker.xcodeproj \
  -scheme calorietracker \
  -destination 'platform=iOS Simulator,name=iPhone 17 Pro' build
```

Open `ios/calorietracker.xcodeproj` in Xcode, select your device, and run.

### Android

Open `android/` in Android Studio (Narwhal or newer), let Gradle sync, hit ▶ Run. Or from the CLI:

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
cd android
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.apoorvdarshan.calorietracker/.MainActivity
```

First launch walks you through onboarding (sex, birthday, height/weight with metric/imperial toggle, body fat %, one of six activity levels with a protein-target preview, goal, goal speed, notifications, Apple Health / Health Connect, AI access setup, and review). A free Gemini key is available at [aistudio.google.com/apikey](https://aistudio.google.com/apikey). You can change provider anytime in **Settings → AI Access**.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) for guidelines. Bug reports and feature requests welcome.

Adding a new translation? Open `ios/calorietracker/Localizable.xcstrings` in Xcode and fill in your language column — everything else is already wired.

## Security

See [SECURITY.md](SECURITY.md). Use [private vulnerability reporting](https://github.com/apoorvdarshan/fud-ai/security/advisories/new) for sensitive issues.

## Privacy

The core tracker has no required account, general Fud AI-operated cloud sync, or analytics. BYOK keys are protected by iOS Keychain or Android EncryptedSharedPreferences, and AI requests go directly to the provider you choose. Hosted Plus/Pro requests go through Fud AI's service. Eligible data stays on the device unless you use a feature that sends it elsewhere, such as AI analysis, optional health sync or cloud backup, or sharing. Fud AI also makes service requests such as downloading exercise illustrations and checking for updates.

The optional 18+ Weekly Challenge shares a display name, optional social handle, participant ID, and bounded weekly totals; no raw food logs, workouts, body measurements, or photos are sent to the challenge service. Share links can be opened by anyone who has them. **Delete All Data** clears the current app installation and requests challenge deletion when applicable; it does not remove Apple Health, Health Connect, or older backups. See the [Privacy Policy](https://fud-ai.app/privacy) and [Terms](https://fud-ai.app/terms).

## Business Registration

Fud AI is a Udyam-registered micro enterprise in India, operating as a sole proprietorship in Services. Registration number: **UDYAM-DL-06-0225072**, registered on **9 September 2026**.

Its Dun & Bradstreet D-U-N-S Number is **311099925**, issued on **28 October 2026**.

## License

MIT License. See [LICENSE](LICENSE).

## Contact

- **Developer:** Apoorv Darshan
- **Email:** apoorv@fud-ai.app or ad13dtu@gmail.com
- **Discord:** [Join the Fud AI server](https://discord.gg/Py4VrFctP3) — use **`/ask`** in the server to get help from the Fud AI bot
- **Follow on X:** [@fudaiapp](https://x.com/fudaiapp)
- **Follow on Instagram:** [@fudaiapp](https://www.instagram.com/fudaiapp/)
- **Follow on LinkedIn:** [Fud AI](https://www.linkedin.com/company/fud-ai-app)
- **Report an Issue:** [github.com/apoorvdarshan/fud-ai/issues/new?template=bug_report.yml](https://github.com/apoorvdarshan/fud-ai/issues/new?template=bug_report.yml)
- **Request a Feature:** [github.com/apoorvdarshan/fud-ai/issues/new?template=feature_request.yml](https://github.com/apoorvdarshan/fud-ai/issues/new?template=feature_request.yml)

## Support the Project

Fud AI is free with your own API key (BYOK), open source, and privacy-first — no ads. Hosted AI is optional: 3 free scans to try it with no key, then the Plus plan. If it helps you, consider supporting development (the in-app Tip Jar is under Settings → Support Fud AI on iOS and Android) — every bit keeps this project alive.

[![Ko-fi](https://img.shields.io/badge/Ko--fi-Support-ff5e5b?logo=kofi)](https://ko-fi.com/apoorvdarshan)
[![Discord](https://img.shields.io/badge/Discord-%2Fask-5865F2?logo=discord&logoColor=white)](https://discord.gg/Py4VrFctP3)
[![Product Hunt](https://img.shields.io/badge/Product%20Hunt-Vote-orange?logo=producthunt)](https://www.producthunt.com/products/fud-ai)

You can also help by [joining the Fud AI Discord](https://discord.gg/Py4VrFctP3) and using **`/ask`**, [voting on Product Hunt](https://www.producthunt.com/products/fud-ai), [starring the repo](https://github.com/apoorvdarshan/fud-ai), [filing bugs](https://github.com/apoorvdarshan/fud-ai/issues/new?template=bug_report.yml), or [requesting features](https://github.com/apoorvdarshan/fud-ai/issues/new?template=feature_request.yml).

## Star History

<a href="https://github.com/apoorvdarshan/fud-ai/stargazers">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://fud-ai.app/star-history.svg?theme=dark&amp;v=refresh-20260908" />
    <source media="(prefers-color-scheme: light)" srcset="https://fud-ai.app/star-history.svg?v=refresh-20260908" />
    <img alt="Fud AI GitHub star history chart" src="https://fud-ai.app/star-history.svg?v=refresh-20260908" />
  </picture>
</a>

## Contributors

Thanks to everyone who has contributed to making Fud AI better:

<a href="https://github.com/apoorvdarshan/fud-ai/graphs/contributors">
  <img src="https://contrib.rocks/image?repo=apoorvdarshan/fud-ai&amp;max=100&amp;columns=12" alt="Contributors" />
</a>

## Credits

Exercise data, muscle glyphs, and barcode nutrition data come from open projects — see [ASSET_CREDITS.md](ASSET_CREDITS.md).
