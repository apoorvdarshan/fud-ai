# Contributing to Fud AI

Thanks for your interest in contributing! Fud AI is an open-source, "bring-your-own-key" calorie tracker. The repo is a monorepo:

- `ios/` — SwiftUI iOS app (current release: v8.0 build 40)
- `android/` — Kotlin + Jetpack Compose app (Android 8.0 and later)
- `web/` — marketing site at [fud-ai.app](https://fud-ai.app) (plain HTML/CSS, Cloudflare Workers Static Assets)

PRs, bug reports, and feature ideas for any of these are welcome.

## Localization

Ukrainian (Android + iOS) was authored by [Oleksandr Belei](https://github.com/oleksandr-belei) (#184 → #270).

## Health Connect

Android Health Connect nutrition write retries (queue + foreground drain for unconfirmed food sync) were contributed by [Claeshs](https://github.com/Claeshs) (#204 → #272).

## Getting Started (iOS)

1. Fork the repo
2. Clone your fork
3. Open `ios/calorietracker.xcodeproj` in Xcode (16+)
4. Build and run on a simulator or device running iOS 17.6 or later

For normal feature work, just Xcode and a valid Apple developer account are enough.

## Getting Started (Android)

1. Fork the repo
2. Clone your fork
3. Open `android/` in Android Studio (Narwhal or newer), let Gradle sync
4. Hit ▶ Run on a connected device or emulator (Android 8.0 / API 26+)

CLI alternative:

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
cd android
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.apoorvdarshan.calorietracker/.MainActivity
```

Android Studio is needed for the SDK + bundled JDK, but you can do all your day-to-day editing/building/installing from the terminal once it's installed.

## Getting Started (Web)

1. Fork the repo
2. Clone your fork
3. `cd web && npx serve -l 8000` (pages link to clean URLs like `/privacy`, which `serve` maps to `privacy.html` the way the live site does)
4. Open http://localhost:8000

The site is plain HTML/CSS with a validation-only npm build step and no framework. It is deployed with Cloudflare Workers Static Assets from `web/` using `web/wrangler.toml`.

Website screenshots live in `web/assets/screenshots/`, and the README’s pictures and memes in `docs/readme/`. When replacing screenshots, update the whole set together so the website and README stay in sync. `scripts/screenshots/capture-ios.sh` captures them from the Debug app on a headless simulator, with demo data and screens from `ios/calorietracker/Services/ScreenshotMode.swift`. Convert the PNGs with `cwebp -q 92 -m 6 -metadata none`. App Store and Play listing images live in `store/screenshots/` and `store/graphics/` (see [store/README.md](store/README.md#metadata-layout)). Promo, social and launch graphics do not belong in the repository.

## First-Run Setup (both platforms)

Go to **Settings → AI Access** in the running app and set AI Mode to BYOK, then paste an API key in **Settings → AI Models** for any of the 18 supported providers (Gemini, OpenAI, Claude, Grok, Meta Muse, OpenRouter, Together AI, Groq, Hugging Face, Fireworks AI, DeepInfra, Mistral, DeepSeek, Alibaba Qwen, Z.ai GLM, Cerebras, Ollama for local, or any custom OpenAI-compatible endpoint). A free Gemini key from [aistudio.google.com/apikey](https://aistudio.google.com/apikey) is the fastest way to get started. Keys are stored in iOS Keychain (iOS) or EncryptedSharedPreferences/AES-256 (Android). Food-description analysis for text, voice-transcribed, and Siri food logs can use Apple Intelligence on-device only as the final fallback after BYOK provider/fallback attempts fail on supported iPhones. (The optional Fud AI Premium proxy from earlier versions has been discontinued — the app is BYOK-only.)

Barcode logging on iOS and Android uses Open Food Facts directly from the device and does not require an API key. If a packaged food is missing or incomplete there, the app should report that clearly and let the user photograph the packaging through Camera or Photos instead of inventing values. Camera and Photos both support up to 10 separate images with an optional note; keep that shared capture-review-analysis path and the same retry/edit flow on both platforms.

For a codebase overview, start with the Architecture and Source Layout sections in [`README.md`](README.md), then follow the platform-specific patterns already used beside the code you are changing.

## Code Style (iOS)

- **SwiftUI** with `@Observable` (not `ObservableObject`)
- Environment injection via `.environment()` (not `.environmentObject()`)
- Main actor isolation is default (`SWIFT_DEFAULT_ACTOR_ISOLATION = MainActor`) — no manual `@MainActor` annotations needed
- Services are stateless structs with static methods (`GeminiService`, `ChatService`, `SpeechService`, etc.)
- Xcode auto-discovers files via `PBXFileSystemSynchronizedRootGroup` — **do not** edit `project.pbxproj` to register source files
- Every user-facing string must be added to `ios/calorietracker/Localizable.xcstrings`; English is required, and touched translations should be updated wherever practical
- All data persistence is local (`UserDefaults` + iOS Keychain). No Core Data. No iCloud/CloudKit except the optional user-initiated iCloud Backup in Settings → Data Management.
- Keep fasting sessions in their dedicated local store. Do not represent a skipped meal as a fast or write fasting records into nutrition/HealthKit paths
- Siri/App Intents live under `ios/calorietracker/AppIntents/`; phrase-help UI is opened from + → Describe Meal → Siri Phrases on iOS

## Code Style (Android)

- **Jetpack Compose** with manual DI via `FudAIApp.container` (`AppContainer`) — no Hilt
- Each screen has a `*ViewModel` exposing `StateFlow<UiState>`; UI collects via `collectAsState()`
- Repositories expose `Flow<T>` from DataStore; ViewModels `combine()` them into screen state
- Every user-facing string lives in `app/src/main/res/values/strings.xml`; English is required, and touched translations should be updated in the 19 non-English locale files (`values-{ar,az,cs,de,es,fr,hi,in,it,ja,ko,nl,pl,pt-rBR,ro,ru,tr,uk,zh-rCN}/strings.xml`; `in` is Indonesian) wherever practical
- Model enums (`Gender`, `MealType`, `AIProvider`, etc.) expose `@get:StringRes val displayNameRes: Int` — no hardcoded `displayName: String` strings
- All data persistence is local (DataStore Preferences + EncryptedSharedPreferences). No Room, no Firebase. No Google Drive except the optional user-initiated Google Drive Backup in Settings → Data Management (OAuth only when that toggle is turned on).
- Keep fasting sessions in their dedicated repository. Do not represent a skipped meal as a fast or write fasting records into nutrition/Health Connect paths
- When touching the release build path: keep R8 keep rules in `app/proguard-rules.pro` for kotlinx.serialization, Glance, WorkManager+Room, Health Connect — these all crash production-only without explicit keeps

## Pull Requests

1. Create a branch from `main`
2. Keep changes focused — one feature or fix per PR
3. Test on a real device if possible (the Release config is intentional — it matches what users see)
4. Run the Codex review before opening the PR if you have it set up: `codex exec review --commit <SHA> --full-auto`
5. Address P1 and P2 findings. P3 is judgment-call
6. Write a clear PR description explaining the **why**, not just the **what**

## Automated tests and release checks

Major new functionality must include automated tests for its behavior. Bug fixes
should include a regression test when practical. Cover successful inputs, invalid
inputs and failure paths; keep mobile behavior aligned across iOS and Android.
Explain any testing limitation in the pull request. Device checks complement the
automated suite rather than replacing it.

Run the checks relevant to your change before opening a pull request:

```bash
cd web
npm ci
npm run check
```

```bash
cd android
./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleRelease -PworkoutVectors=none
```

The web suite includes fast-check generated-input tests for malformed JSON,
unknown fields and score validation. They run 1,000 generated cases per property
on each check; use the reported seed and shrink path to reproduce a failure.

Run the iOS unit and UI suites on an Apple Silicon Mac with a supported Xcode:

```bash
bash scripts/test-ios.sh
```

See [iOS testing](docs/ios-testing.md) for simulator requirements, test isolation,
results, and coverage limits. You can also use Xcode's Test action. See
[Android testing](docs/android-testing.md) to run the instrumentation/UI suite on
a disposable emulator and inspect its reports. The suite uses the isolated Debug
app; real hardware and store sandbox checks remain separate.
Do not uninstall an existing app or clear its data as part of routine validation.

Run **Quality checks** manually for web tests, Android unit tests, Release lint,
unsigned Release packaging and Android emulator instrumentation/UI tests.
Run **iOS tests** manually for the Debug simulator app, unit tests and key UI
flows. It fails if either test bundle runs no tests.
Release workflows require Quality checks and their offline store-script tests
before creating their release artifacts/entries, and the iOS Release workflow
also runs the iOS tests on the tagged commit before it archives anything. App
Store builds are archived, signed and uploaded by the iOS Release workflow on
`ios-v*` tags (see [store/README.md](store/README.md)). Resolve lint errors;
review warnings and document any accepted limitations before release. Security
findings require explicit triage and remediation, not a blanket lint baseline.

## Release notes

iPhone release tags are `ios-vX.Y`. Android release tags are `android-vX.Y`. Before creating one, add a matching `## <tag>` section to
[`RELEASE_NOTES.md`](RELEASE_NOTES.md). Summarize user-visible changes, upgrade
impact and publicly known security fixes, including identifiers when available.
Do not substitute raw commit logs for release notes. Keep App Store and Google
Play copy aligned with this summary. A tag without a section still gets a GitHub
Release with GitHub's generated notes; an empty or duplicated section fails the
release before anything is built.

## Reporting Issues

- **Bug:** [open the bug report form](https://github.com/apoorvdarshan/fud-ai/issues/new?template=bug_report.yml) — steps to reproduce, expected vs actual, device + OS, app version, AI provider when relevant, and Siri/Shortcuts details when relevant
- **Feature:** [open the feature request form](https://github.com/apoorvdarshan/fud-ai/issues/new?template=feature_request.yml) — problem, proposed solution, and target platforms

Or pick from [the issue chooser](https://github.com/apoorvdarshan/fud-ai/issues/new/choose). Security issues: use [private vulnerability reporting](https://github.com/apoorvdarshan/fud-ai/security/advisories/new), not a public issue.

## Adding an AI Provider

The app already supports 18 providers (counting Ollama and custom endpoints) across 3 API dialects. Add it to **both clients** to keep parity:

**iOS:**
1. Add a case to `AIProvider` in `ios/calorietracker/Models/AIProvider.swift` and set its `apiFormat` and `logoAssetName`
2. Add its models, base URL and limits to `ios/calorietracker/Resources/SharedAI/ai_provider_catalog.json`, which both apps read ([fields](docs/ai-provider-refresh.md#the-shared-catalog))
3. **If `apiFormat == .openaiCompatible`** → done; `GeminiService` + `ChatService` route automatically
4. **Custom shape** → add a branch in both `GeminiService.callAI` and `ChatService.sendMessage`; keep the 1s/2s/4s exponential-backoff loop for 503/529/429

**Android:** mirror the same enum case in `android/.../models/AIProvider.kt`, with the iOS raw value as its `@SerialName`, and set its `apiFormat`. Custom shapes need a new client in `services/ai/` and a branch in both `FoodAnalysisService` + `ChatService`. `RetryPolicy` already handles backoff — just route through it.

Include vision-capable model IDs since the app needs vision for food photo analysis.

## Adding a Speech-to-Text Provider

**iOS:** extend `SpeechProvider` in `ios/calorietracker/Models/SpeechProvider.swift` and add the handler in `SpeechService.transcribe`. **Android:** extend `models/SpeechProvider.kt` and add a client in `services/speech/`. Its models go in the shared `ai_provider_catalog.json`. Follow the pattern from the existing providers (OpenAI, Groq, Deepgram, AssemblyAI).

## Localization

iOS ships 17 locale resources; Android ships 17. English is the complete fallback on both platforms, so a missing translation must never block rendering or produce an empty label. Update every affected locale when practical and call out intentional fallback copy in the PR.

**iOS:** Add to `ios/calorietracker/Localizable.xcstrings` (String Catalog) — Xcode auto-extracts new English strings on build with `SWIFT_EMIT_LOC_STRINGS = YES`, but leaves the other locale columns empty. Fill the translations you are changing and verify fallback behavior for the rest.

**Android:** Add the key to `app/src/main/res/values/strings.xml`, then update the relevant non-English `values-*/strings.xml` files. Android intentionally falls back to the default English resource while locale updates are completed; release lint disables only `MissingTranslation` for that reason. Enums use `displayNameRes: Int` instead of `displayName: String` — see the existing `MealType` / `WeightGoal` for the pattern.

Before committing, build both platform resources so malformed translations and format-argument mismatches fail locally, then spot-check any locale files you touched.

## Website sitemap

Set the canonical URL and the `WebPage` structured data's `dateModified`
when you create or substantially edit an indexable page. Run
`npm --prefix web run sitemap` and commit the generated XML.
The web build checks that the sitemap and robots.txt agree with the site.
Pages marked `noindex` (such as meal sharing and 404) are left out.

User-facing how-to pages live in `web/content/guides-*.mjs`. Add a distinct
topic with concrete steps, a limitation or troubleshooting detail, and useful
related links. Use official sources when comparing another app. The build
renders `/guides` and `/guides/<slug>` as static pages; edit the content files,
not the generated HTML. Supply an updated date on the record when revising a
guide substantially, then regenerate the sitemap. Paragraphs and list items can
use `code` spans and `[label](href)` links, and a `{ list: [...] }` block
renders a bulleted list. Give a new guide its publication date after the
updated date on the record.

The free calorie counter page exists in other languages. Its text lives in
`web/content/landings/<folder>.mjs`, one file per language, and the build
renders `/<folder>/<slug>`; edit those files, not the generated HTML, and set
`updated`. Check one language with `node scripts/build-landings.mjs de` (from
`web/`). To add a language, list it in `web/content/landings.mjs` and
`web/.gitignore`, add its text file, then add its `hreflang` link to
`free-ai-calorie-tracker.html` and its name to the footer in `index.html`. The
sitemap build fails when the versions don't list the same set. If a language
needs letters the site's fonts lack, add them as a separate font file.

## Contact

If you want to chat before opening a big PR, or you hit a wall and need help:

- **Email:** **apoorv@fud-ai.app** or **ad13dtu@gmail.com**
- **X:** [@fudaiapp](https://x.com/fudaiapp)
- **Instagram:** [@fudaiapp](https://www.instagram.com/fudaiapp/)
- **GitHub Issues:** [github.com/apoorvdarshan/fud-ai/issues](https://github.com/apoorvdarshan/fud-ai/issues)
- **Discord:** [discord.gg/Py4VrFctP3](https://discord.gg/Py4VrFctP3) — in the Fud AI server, use **`/ask`** to question the helper bot

## License

By contributing, you agree that your contributions will be licensed under the [MIT License](LICENSE).
