<p align="center">
  <a href="https://fud-ai.app"><img src="docs/readme/hero.webp" width="100%" alt="Just say what you ate. Just snap what you ate. Just type what you ate. Fud AI on a phone and in a Mac window, between real food."></a>
</p>

<h1 align="center">Fud AI</h1>

<p align="center">
  <strong>A free, open-source calorie tracker for iPhone, Android, Mac, Windows, Linux and Chrome.</strong><br>
  Say it, snap it, scan it or type it. You check the numbers, then they go in your diary.<br>
  No account. No ads. 20 languages.
</p>

<p align="center">
  <a href="https://apps.apple.com/us/app/fud-ai-calorie-tracker/id6758935726"><img src="docs/readme/get-iphone.webp" width="19%" alt="Get Fud AI for iPhone on the App Store"></a>
  <a href="https://play.google.com/store/apps/details?id=com.apoorvdarshan.calorietracker"><img src="docs/readme/get-android.webp" width="19%" alt="Get Fud AI for Android on Google Play"></a>
  <a href="https://www.fud-ai.app/download"><img src="docs/readme/get-mac.webp" width="19%" alt="Download Fud AI for Mac, macOS 12 or newer"></a>
  <a href="https://www.fud-ai.app/download"><img src="docs/readme/get-windows.webp" width="19%" alt="Download Fud AI for Windows 10 and 11"></a>
  <a href="#in-the-terminal"><img src="docs/readme/get-terminal.webp" width="19%" alt="Use Fud AI in the terminal"></a>
</p>

<p align="center">
  <a href="https://github.com/apoorvdarshan/fud-ai/stargazers"><img src="https://img.shields.io/github/stars/apoorvdarshan/fud-ai?style=flat&logo=github&label=stars&color=ff375f" alt="GitHub stars"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-4d0f33" alt="MIT license"></a>
  <a href="https://discord.gg/Py4VrFctP3"><img src="https://img.shields.io/badge/Discord-join-5865F2?logo=discord&logoColor=white" alt="Join the Discord"></a>
</p>

<p align="center">
  <a href="#what-you-can-do">What you can do</a> · <a href="#on-every-screen">Get it</a> · <a href="#new-in-this-version">What’s new</a> · <a href="#everything-it-does">Everything it does</a> · <a href="#bring-your-own-ai">Your own AI</a> · <a href="#privacy">Privacy</a> · <a href="#questions">Questions</a> · <a href="#build-it-yourself">Build it</a>
</p>

---

<p align="center">Most calorie apps make you search a list. This one listens.</p>

<p align="center">
  <img src="docs/readme/meme-chicken.webp" width="560" alt="Moving meme. Brulee, a pink ice-cream character, shakes its head at a list of 4,000 results for chicken: Chicken breast raw, Chicken brest, Linda’s chicken, Chicken breast FINAL 2, Chicken probably. Below, Brulee nods at: “I had chicken.”">
</p>

Try it in one line, with a made-up diary. There’s nothing to sign up for, and your own diary isn’t touched:

```sh
npx fud-ai demo
```

## What you can do

| You | Fud AI |
| --- | --- |
| **“Two eggs and a latte.”** | Live Voice logs it. Water and weight, too, or ask it about your day. Every change has an Undo. |
| **Snap a photo, a label or a barcode** | Works out the numbers. You check them, fix what’s off, and save. |
| **“What’s left today?”** | Home shows calories, macros, water, your maintenance and your deficit, all at the top. |
| **“What’s for dinner?”** | Coach reads your diary before it answers, so you get a useful reply. |
| **Step on the scale** | Draws a smooth weight line and a forecast for your goal, and says when a jump is probably water. |
| **“Did I get any zinc?”** | Counts fiber, iron, zinc, B vitamins, iodine and more, with goals or upper limits. |
| **Go to the gym** | Logs sets, reps, weight and effort. 881 exercises, with photos. |
| **Eat the whole pizza** | The box says it serves 4. You say 1. Use slices, cups, or a unit you name yourself. We don’t judge. |

<img src="docs/readme/iphone.webp" width="100%" alt="Five iPhone screens: Home, Live Voice, a meal, Progress and Coach">

<details>
<summary><b>What each screen does</b></summary>
<br>

| Screen | What it’s for |
| --- | --- |
| **Home** | What you've had and what's left, with maintenance and your deficit beside the gauge. Meals, water and fasts share one diary. |
| **Live Voice** | Talk to log meals, scan food and ask about your day, with an Undo for every change. Runs on Plus or Pro, or your own Gemini, OpenAI, xAI or Qwen key. |
| **Edit Food** | Every entry keeps its photo, serving and full nutrition. Change any value and the day's totals update. |
| **Nutrition Details** | Everything you've had today against your goals, from water and macros to vitamins and minerals. |
| **Progress** | Weight, body fat and calories over any dates, with a smooth trend and a forecast for your goal. |
| **Weekly Challenge** | Optional, 18+. Earn points for logging and hitting your goals, and see where you rank this week. |
| **Health** | An estimated health age and a diet quality score, worked out on your phone. Not a medical assessment. |
| **Coach** | Ask about your own numbers. Coach looks up your diary, weight, workouts, water and steps to answer. |
| **Workouts** | Log sets, reps, weight and effort, then work out the calories you burned. |
| **Exercise Library** | 881 exercises with photos, filters by muscle and equipment, and a page for each one. |
| **AI Models** | Use any of 18 providers with your own key, or a model on your phone. Add backups, and see the free options. |
| **Voice Assistant** | Talk to the plain orb or one of eight characters, and give yours a name, a color and a personality. |

There is a light mode, too. The screens are real, with made-up data, captured with [`scripts/screenshots/capture-ios.sh`](scripts/screenshots/capture-ios.sh). See them all on [fud-ai.app](https://www.fud-ai.app/#screens).

</details>

<details>
<summary><b>Pictures of Android, iPad, Apple Watch, Mac, Windows and the terminal</b></summary>
<br>

<img src="docs/readme/everywhere.webp" width="100%" alt="Fud AI on every screen: iPhone, Android, iPad, Apple Watch, Mac, Windows and terminal">

<img src="docs/readme/android.webp" width="100%" alt="Five Android screens: Home, Live Voice, Nutrition Details, Weekly Challenge and Workouts">

<img src="docs/readme/ipad.webp" width="100%" alt="Home on an iPad, Home and Coach on an open iPhone Duo, and today's calories on an Apple Watch">

<img src="docs/readme/desktop.webp" width="100%" alt="Fud AI in a Mac window with Home, and in Windows windows with Coach and Workouts">

<img src="docs/readme/terminal.webp" width="100%" alt="Fud AI in a terminal: Home, Progress and Health">

</details>

## On every screen

| | Get it | Needs |
| --- | --- | --- |
| **iPhone and iPad** | [App Store](https://apps.apple.com/us/app/fud-ai-calorie-tracker/id6758935726) | iOS 17.6 or newer. Comes with an Apple Watch app and widgets |
| **Android** | [Google Play](https://play.google.com/store/apps/details?id=com.apoorvdarshan.calorietracker), or an APK from [Releases](https://github.com/apoorvdarshan/fud-ai/releases) | Android 8.0 or newer |
| **Mac** | [Download](https://www.fud-ai.app/download) | macOS 12 or newer, Apple silicon or Intel |
| **Windows** | [Download](https://www.fud-ai.app/download) | Windows 10 or 11, also on ARM |
| **Linux** | [Download](https://www.fud-ai.app/download#linux) as a .deb, .rpm or AppImage | Ubuntu 22.04, Debian 12, Fedora 39 or newer, also on ARM |
| **Chrome** | [Chrome Web Store](https://chromewebstore.google.com/detail/apoohfnngiccnjocgejnadcfabfnakna) | Chrome 122 or newer, also on Chromebooks, and in Edge or Brave. Keeps its own diary |
| **Browser** | `npx fud-ai web` | macOS, Windows or Linux |
| **Terminal** | `npx fud-ai tui`, or `brew install fud-ai` | macOS, Windows or Linux |

The computer can keep its own diary, or show and change the one on your phone. The Chrome extension only keeps its own.

### On your computer

<img src="docs/readme/demo-computer.webp" width="100%" alt="Moving demo: typing 2 eggs and toast on a computer, checking 253 kcal and adding it to the diary">

### In the terminal

```sh
npx fud-ai tui                    # the whole app, in your terminal
fud-ai log 2 eggs and toast       # or one line at a time: 253 kcal, saved
fud-ai today
fud-ai water 500ml
```

`npm install -g fud-ai` keeps the short command. [Every command, and how to connect an AI](computer)

## New in this version

<img src="docs/readme/meme-news.webp" align="right" width="40%" alt="Moving meme: Fud News, live. Breaking: scale up 0.8 kg. Experts say “no idea”. Salt flees the scene. Evacuate the bathroom? Then the app’s note: it’s probably water. Never mind. Sorry, scale.">

**On the phone (9.6.0)**

- **Say it instead of typing.** A microphone on photo notes, on Reprocess with AI and on your instructions for the AI.
- **Do the math in the box.** Half the fries went to a friend? Type `250−30`.
- **A Nutrients widget** with up to 8 nutrients you pick, and a color for each.
- **Better food icons.** Change a food’s emoji or add a photo later. Barcode and typed foods get a matching emoji by themselves.
- **Day Starts At.** A 1 am snack can count for the day before.
- **Now in Indonesian.** Selamat makan!
- **Water from other apps**, if you turn it on, and a choice of how Home shows your deficit.
- **A backup for our AI (Plus and Pro).** When it can’t be reached, Apple Intelligence can answer on your iPhone.
- **On Android:** Google Drive backups keep running, Samsung Health workout calories are right, and there’s a Log Food widget.

<details>
<summary><b>New in 9.3.0</b></summary>

- **Calmer scale days.** A note tells you when a sudden jump is probably water, not fat.
- **Weight forecast.** When you may reach your goal, on your calorie goal and at your recent pace, with dates for the next kilos.
- **Your 2026, in food.** Wrapped shows your days logged, calories and top foods, with a summary to share. It’s in Progress until January 31.
- **Plan two weeks ahead.** Tuesday’s breakfast? Done. Planned food counts once the day comes.
- **Repeat a food.** Same latte every morning? Pick the days and the time, and it goes in by itself.
- **12 more vitamins and minerals.** You ate metal today. There are also optional USDA values for generic foods.
- **Your own units.** One blue mug, a bowl, a handful. Say what one weighs and use it.
- **A new Home and food camera.** Maintenance and deficit beside the gauge, and a flashlight button for dark restaurants.
- **A Health page** with a diet quality score and a health age estimate. Not a medical assessment.
- **Connect to Computer**, and as many backup AI models as you like.

</details>

**On the computer (2.4)**

- **A real app for Mac, Windows and Linux.** Download it, double-click it. No terminal needed.
- **A Chrome extension**, for Chromebooks too, with its own diary.
- **About 50 AI services**, models on your own computer, or a program you’re signed in to already, such as Claude Code or Codex.

[All release notes](RELEASE_NOTES.md)

<br clear="both">

## How it works

1. **You** say it, snap it, scan it or type it.
2. **Your AI** works out the grams and nutrients.
3. **You, again,** check the numbers and fix what’s wrong.
4. **Your diary** keeps it, on your own device.

AI numbers are estimates, and they depend on the photo, your description and the model. That’s why you see every one before it’s saved, and can change any of them.

## Everything it does

<details>
<summary><b>Logging food</b></summary>
<br>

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
- **Food emojis** — scanned and manual foods get a fitting emoji by themselves (can be turned off); tap a food’s emoji on its edit page to pick another or add a photo
- **Smart serving units** — AI can show slices, pieces, cups, ml, or other visible serving units while grams stay the source of truth. You can also name your own, such as “one yogurt”
- **Review nutrition unlock** — correct calories, macros, and detailed nutrients before logging, then lock again so serving changes scale from your edits
- **Meal What if?** — preview how a reviewed meal changes today's calories and macros, then ask AI for a practical suggestion before logging
- **Saved Meals** — Recents, Frequent, and Favorites with safer swipe actions, search, and drag-to-reorder
- **Repeating foods** — choose Repeat… on a logged food (a daily vitamin, your morning coffee) and it logs itself on the days and at the time you pick; pause it, skip the next day, or stop it from Saved Meals. Entries are added when the app opens, once per day, and a deleted one never comes back
- **Retryable analysis** — failed image analysis offers Retry and Cancel without limiting the number of retries

</details>

<details>
<summary><b>Coach and forecasts</b></summary>
<br>

- **AI Coach tab** — multi-turn chat with memory. Coach can look up your weight, body fat, measurements, nutrients against your goals, water, steps, workouts (from the app or a watch), logged fasts, saved and planned foods, diet quality and health age, then answer questions like "what's my expected weight in 30 days?", "am I getting enough fiber?" or "how did my training go this week?". It also knows where everything is in the app, so you can ask how to do something. It never treats a missing meal log as proof that you fasted. Camera/photo attachments work on both platforms. Memory persists across launches; Reset starts a fresh conversation. Long-press any reply to copy.
- **AI Access** — free Bring Your Own Key: pick provider, model, custom instructions, and speech language directly on device. Add as many backup models as you like; when one fails or hits its limit, the next one answers. Text and chat use the same models as photos, or their own.
- **Apple Intelligence** — on supported iPhones, choose it as your model or as one of your backups. It runs on the phone and needs no key. With hosted AI, it answers by itself when our service can't be reached; you can pick a downloaded Gemma model instead, or turn this off. Reading food photos with it needs iOS 27.
- **AI optional nutrient goals** — estimate detailed nutrient goals from profile data without changing calorie/protein/carbs/fat formulas.
- **Goal-aware prompt chips** — suggested questions change based on whether your goal is Lose / Gain / Maintain
- **Weight forecast and trend** — when you could reach your goal weight, on your calorie goal and at your recent pace. A smooth trend line evens out daily ups and downs, and a note tells you when a sudden jump on the scale is probably water. Coach uses the same dates.
- **Resilient requests** — transient provider overloads (503 / 529 / 429) auto-retry with 1s / 2s / 4s exponential backoff across both food analysis and Coach chat, so short spikes resolve invisibly

</details>

<details>
<summary><b>Calories, nutrients, weight, water and fasting</b></summary>
<br>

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

</details>

<details>
<summary><b>Workouts</b></summary>
<br>

- **Workout diary & logger** — plan exercises by day, swipe between weeks, and log sets, reps, weight, and RPE without starting a timer
- **Gender-aware exercise illustrations** — selected exercise detail views use matched four-phase male/female v2 sequences in one consistent hand-drawn visual system, with the original exercise photos retained as the fallback for entries that do not yet have authored artwork
- **Calculated workout burn** — estimate a day's calorie burn from the logged work, review or delete burn history in Progress, and optionally sync those records with Apple Health / Health Connect
- **Exercise library** — switch in place to 881 exercises with photos, primary/secondary muscle and equipment filters, search, sort, and per-exercise detail pages; the last diary/library view persists
- **Coach workout context** — Coach can retrieve workout plans, preferences, completed sessions, sets, reps, RPE, and calculated burn when answering training questions

</details>

<details>
<summary><b>Health apps, widgets, scales, backup and languages</b></summary>
<br>

- **Apple Health** — bidirectional sync for body measurements, meal nutrition, and calculated workout calories; Siri food/weight logs use the same HealthKit paths, and Energy Burn Goals can estimate calorie targets from active/total energy while macros stay editable
- **Use it from your computer** — turn on Connect to Computer and the AI on your computer (Claude, Codex, OpenCode or any app that supports MCP) can log meals, answer questions about your diary and change goals in the app on your phone. It runs over your own Wi-Fi or Tailscale, asks on the phone before deletes and settings, and is off by default. [Set it up](https://www.fud-ai.app/guides/connect-computer) · [Source](plugins/fud-ai)
- **Connect to ChatGPT** — ask ChatGPT about your diary, and let it log or fix food, on your phone or computer. Needs Fud AI 9.7.0 or newer and is off by default; while it is on, an encrypted copy of your last 90 days of food, water and goals is kept on our server. [Set it up](https://www.fud-ai.app/guides/connect-chatgpt)
- **Fud AI on the computer** — the tracker itself for macOS, Windows and Linux. [Download the app](https://www.fud-ai.app/download), or run `npx fud-ai web` for the browser and `npx fud-ai tui` for the terminal. Free, with your own AI (a key, a local model, or Claude Code, Codex and others you are signed in to), and with its own diary or the one on your phone. [Commands and pictures](computer)
- **Bluetooth scales** — step on your smart scale with Fud AI open and the weight is logged for you, with Undo, on iOS and Android. Reads Fitdays / iComon, Xiaomi Mi, Renpho / QN, OKOK / Chipsea, Etekcity, Eufy, Yunmai, PICOOC, Sinocare / IFIT and Scale Up scales, plus scales that follow the Bluetooth weight-scale standard. Listen-only: no command is ever sent to the scale, and a connected scale is let go within seconds so its own app can reach it. Turned on in Settings › Health & Data, after which the Progress weight and body-fat cards have a From Scale button that shows the weight as it is read, and a scale that is awake can be chosen without standing on it. Body fat is logged with the weight on scales that broadcast their body measurement (verified on a Fitdays scale): it is estimated in the app from the scale's resistance reading, your height, weight and sex with published equations, so it differs from the scale's own app. No muscle, bone or visceral-fat figures. Only while the app is in front; connect-type scales are decoded from published protocol descriptions and are less proven than broadcast ones. On Android 12 and later it uses the Nearby devices permission, declared as never used for location; Android 11 and older only hand Bluetooth search results to an app with the Location permission, so it is asked for there when a scale is searched for, and the location itself is never read
- **Bluetooth kitchen scales** — tap Use Kitchen Scale under a food or ingredient amount to weigh it, with Tare for the bowl, on iOS and Android. Reads Renpho ES-SNG01, Etekcity ESN00, ENS-C551S and Luminary, Arboleaf QN-KS, Futula Kitchen Scale 3 and 5, LEFU CK811, AccuWeight CK780BLE, Bookoo Themis and Felicita Arc. Built from [recorded readings and published protocols](shared/kitchen-scale-readings); we have not tried these scales ourselves yet
- **Health Connect** — Android sync for nutrition, weight, body fat, and calculated workout calories, with permission reconciliation and backfill support; Energy Burn Goals can use recent energy data for calorie targets; optional read-only import of workouts other apps (Garmin Connect, Coros, Strava, Samsung Health, Fitbit, …) share with Health Connect into Workouts and Progress
- **COROS** — optional, free and read-only: sign in to your COROS account and its workouts appear in Workouts and Progress on iPhone and Android, straight from COROS to your phone; a workout that is also in Apple Health or Health Connect shows only once
- **Local-only fasting records** — fasting sessions are intentionally not written to Apple Health or Health Connect; eligible OS backup/device transfer may still include them according to device settings
- **Restore after a reinstall** — on a fresh install or new phone, food, weight, body-fat, and calculated workout-burn records previously written by Fud AI can restore from Apple Health / Health Connect; local workout plans and set details require an OS backup/device transfer
- **Optional iCloud / Google Drive Backup** — off until you turn it on in Settings → Data Management; iPhone uses iCloud, Android uses Google Drive after sign-in at that toggle, or when a returning user taps Restore on the Welcome back screen during setup; restore keeps original Health IDs so samples are not duplicated
- **Apple Watch** — watchOS app and complications show calories, macros, and compact water progress when water tracking is enabled
- **Widgets** — iOS offers Fud AI in Small, Medium, and Large, small Protein, a Medium/Large Nutrients list, and a separate small/Lock Screen Water widget; the small Water widget has a **+** that adds 250 ml without opening the app (it is saved to the diary, and to Apple Health when that is on, the next time Fud AI opens); Android offers Calorie, Protein, Today, Water, and resizable Nutrients Glance widgets that update from local snapshots. The Nutrients widget lists up to 8 nutrients you pick in Nutrition Details
- **Share the App** — native iOS share sheet from About → forwards App Store URL plus a personalized message and `fud-ai.app` link; message body localized into the app's languages
- **Update check** — About shows the installed app version, opens the App Store / Play Store when a newer version is available, and shows a tab dot for pending updates
- **Theme color** — iOS and Android Settings let users change the app accent, with matching home screen / launcher icons
- **Nutrient colors** — give single nutrients their own color on Home, in Nutrition Details, in Progress, and in the widgets; the others and calories keep the theme color
- **Languages** — iOS and Android support 20 languages: Arabic, Azerbaijani, Czech, Dutch, English, French, German, Hindi, Indonesian, Italian, Japanese, Korean, Polish, Portuguese (Brazil), Romanian, Russian, Simplified Chinese, Spanish, Turkish, Ukrainian. The app auto-selects by the phone's Language setting.
- **Meal reminders** — customizable breakfast, lunch, dinner notifications
- **Dark mode** — system, light, or dark
- **Metric & imperial** units

</details>

<a id="calorie--macro-calculation"></a>
<details>
<summary><b>The formulas behind your goals</b></summary>
<br>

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

</details>

## Bring your own AI

Fud AI doesn’t lock you to one model. On the phone there are three ways in:

| | Costs | Good to know |
| --- | --- | --- |
| **Your own key** | What your provider charges. Some, such as Google Gemini, have a free plan with limits | 18 providers, and as many backups as you like. When one hits its limit, the next one answers |
| **A model on your phone** | Nothing | Gemma, or Apple Intelligence on supported iPhones. Works offline |
| **Hosted Plus or Pro** | A subscription, after 3 free scans | No key to manage |

Logging by hand, barcodes, water, weight, fasting and workouts need no AI at all.

<details>
<summary><b>The 18 AI providers on the phone</b></summary>
<br>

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

</details>

<details>
<summary><b>Voice input: speech-to-text providers</b></summary>
<br>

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


</details>

For Android phones where native speech is inconsistent, Groq (Whisper) or Deepgram are recommended alternatives; the developer currently uses Groq.

OpenRouter and Hugging Face also work without a key to paste: tap **Sign In with OpenRouter** or **Sign In with Hugging Face** and use your own account there. [How it works](docs/ai-sign-in.md).

API keys and sign-ins are stored encrypted on-device: **iOS Keychain** on iOS and **EncryptedSharedPreferences backed by Android Keystore** on Android.

**Already use Claude Code, Codex or OpenCode?** They can log food and read your diary through MCP. [Set it up](https://www.fud-ai.app/guides/connect-computer) · [Source](plugins/fud-ai)

## Privacy

The core tracker has no required account, general Fud AI-operated cloud sync, or analytics. BYOK keys are protected by iOS Keychain or Android EncryptedSharedPreferences, and AI requests go directly to the provider you choose. Hosted Plus/Pro requests go through Fud AI's service. Eligible data stays on the device unless you use a feature that sends it elsewhere, such as AI analysis, optional health sync or cloud backup, or sharing. If you turn on Connect to ChatGPT, an encrypted copy of your last 90 days of food, water and goals is kept on Fud AI's server until you turn it off. Fud AI also makes service requests such as downloading exercise illustrations and checking for updates.

The optional 18+ Weekly Challenge shares a display name, optional social handle, participant ID, bounded weekly totals, and the private groups you create or join; no raw food logs, workouts, body measurements, or photos are sent to the challenge service. Share links can be opened by anyone who has them. **Delete All Data** clears the current app installation, deletes the Connect to ChatGPT copy, and requests challenge deletion when applicable; it does not remove Apple Health, Health Connect, or older backups. See the [Privacy Policy](https://fud-ai.app/privacy) and [Terms](https://fud-ai.app/terms).

See [SECURITY.md](SECURITY.md). Use [private vulnerability reporting](https://github.com/apoorvdarshan/fud-ai/security/advisories/new) for sensitive issues.

## Questions

<img src="docs/readme/meme-coach.webp" align="right" width="33%" alt="Moving meme: 1:48 am, someone in bed asks Coach “What did I eat last Tuesday”. “Pizza.” “Twice.” At 1:49: “WHO TOLD YOU”. “You did.”">

Coach takes questions at 1 am. These are the ones we get in daylight:

<details><summary><b>Is it really free?</b></summary><br>Yes. The app is free on iPhone, Android, Mac, Windows, Linux and Chrome, with no ads and no Fud AI account. With your own AI key you pay your provider, if it charges at all. Hosted Plus and Pro are optional.</details>

<details><summary><b>How accurate are the numbers?</b></summary><br>They’re estimates. Clear photos and a few words about the portion help a lot. You can also turn on USDA values for generic foods, scan a label, or type exact numbers.</details>

<details><summary><b>Can I use it without internet?</b></summary><br>Yes for manual logging, your diary, workouts and models that run on your device. Online AI and barcode lookups need a connection.</details>

<details><summary><b>Do my iPhone and my computer share a diary?</b></summary><br>They can. Turn on Connect to Computer on the phone and approve your computer once. Then the computer shows and changes the diary on your phone, over your own network.</details>

<details><summary><b>Why does Windows say “Windows protected your PC”?</b></summary><br>The Windows app isn’t signed yet. Choose <b>More info</b>, then <b>Run anyway</b>.</details>

<details><summary><b>Who is the pink one?</b></summary><br>Brulee. One of eight characters you can talk to in Live Voice. A plain orb is there too, if you prefer your calorie tracker without a face.</details>

More answers in the [guides](https://www.fud-ai.app/guides), or ask with `/ask` in the [Discord](https://discord.gg/Py4VrFctP3).

<br clear="both">

## Build it yourself

```bash
# --filter=blob:none downloads only the files in the current version,
# not every image and binary in the history.
git clone --filter=blob:none https://github.com/apoorvdarshan/fud-ai.git
cd fud-ai
```

**iOS:** open `ios/calorietracker.xcodeproj` in Xcode, choose your device and run. Or:

```bash
xcodebuild -project ios/calorietracker.xcodeproj \
  -scheme calorietracker \
  -destination 'platform=iOS Simulator,name=iPhone 17 Pro' build
```

**Android:** open `android/` in Android Studio and run. Or:

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
cd android
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

**Computer:** see [computer/README.md](computer/README.md).

A free Gemini key is available at [aistudio.google.com/apikey](https://aistudio.google.com/apikey). You can change the provider any time in **Settings → AI Models**.

```
fud-ai/
├── ios/          # SwiftUI app for iPhone, iPad and Apple Watch
├── android/      # Kotlin and Jetpack Compose app
├── computer/     # Mac, Windows, browser and terminal, in Rust
├── plugins/      # MCP server for AI apps
├── shared/       # Rules and examples both phone apps are tested against
├── web/          # fud-ai.app, on Cloudflare Workers
└── services/     # Discord bot, hosted AI and the ChatGPT connection
```

<details>
<summary><b>Architecture</b></summary>
<br>

| Component | Details |
|-----------|---------|
| **Language** | Swift 5, SwiftUI, iOS 17.6+ |
| **Storage** | UserDefaults (local JSON), Keychain (API keys) |
| **AI** | `GeminiService` for food + label analysis, `ChatService` for multi-turn Coach chat, both route across all 18 providers |
| **Speech** | Native `SFSpeechRecognizer` / Android `SpeechRecognizer` or remote providers via `SpeechService` (m4a upload) |
| **Health** | HealthKit / Health Connect read-write paths for body measurements, meal nutrition, calculated workout calories, and opt-in water writes, with UUID-tagged samples for safe delete |
| **Pattern** | `@Observable` + `.environment()`, main actor isolation |
| **Localization** | `Localizable.xcstrings` (String Catalog), 20 languages, auto-selected by iPhone's system language |
| **Dependencies** | Native platform frameworks; detailed app data and API keys remain local, with only opt-in Weekly Challenge profile/aggregate fields, and the encrypted copy for Connect to ChatGPT if you turn it on, sent to Fud AI |

For the Coach chat, every turn builds a slim system prompt from your live profile, BMR formula in use, weight forecast, today's date/timezone, and a one-line snapshot of available data. Coach then pulls relevant ranges of weight, body fat, measurements, nutrient totals, food entries, water, steps, workouts, or explicitly logged fasting sessions on demand via tool calling — ask "what was my weight in March?" or "how did my completed fasts line up with training this week?" and it fetches only the slice it needs. Coach never infers fasting from gaps in the food log.

</details>

<details>
<summary><b>Source layout (iOS)</b></summary>
<br>

```
ios/
├── calorietracker.xcodeproj/         # Xcode project
├── calorietrackerTests/              # Unit tests
├── calorietrackerUITests/            # UI tests
├── FudAIWidgets/                     # Widget extension target (Home + Lock Screen)
└── calorietracker/
    ├── calorietrackerApp.swift       # Entry point, environment setup
    ├── ContentView.swift             # 5-tab layout (Home, Progress, Coach, Settings, Workouts)
    ├── Localizable.xcstrings         # String Catalog, 20 languages
    ├── Models/
    │   ├── AIProvider.swift          # LLM providers and settings; models are in Resources/SharedAI
    │   ├── SpeechProvider.swift      # 6 STT options + Keychain settings
    │   ├── ChatMessage.swift         # Coach chat message model
    │   ├── UserProfile.swift         # BMR/TDEE/macro calculations
    │   ├── FoodEntry.swift           # Food item with macros and expanded optional nutrients
    │   └── WeightEntry.swift         # Weight log entry
    ├── Views/
    │   ├── OnboardingView.swift      # Onboarding flow
    │   ├── ChatView.swift            # Coach tab: bubbles, prompt chips, reset
    │   ├── FoodResultView.swift      # AI result review & edit
    │   ├── RecentsView.swift         # Saved Meals (Recents / Frequent / Favorites)
    │   ├── VoiceInputView.swift      # Native + remote STT routing
    │   ├── HomeComponents.swift      # Week strip, macro cards
    │   ├── ProgressComponents.swift  # Shared progress cards, nutrition averages, stats
    │   ├── WeightAndBodyFatCharts.swift # Weight and body fat trend charts
    │   ├── WeightAndBodyFatLogs.swift # Weight and body fat log sheets, history
    │   ├── BluetoothScaleSettingsView.swift # Bluetooth scale settings and the "Logged / Undo" card
    │   └── KitchenScaleSheet.swift   # Use Kitchen Scale button and its sheet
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
    │       ├── BluetoothScaleManager.swift   # Listen-only CoreBluetooth reader for the chosen scale
    │       ├── KitchenScaleDecoder.swift     # Byte formats of the kitchen scales, tare, when a weight is steady
    │       └── KitchenScaleManager.swift     # Listen-only CoreBluetooth reader for the kitchen scale sheet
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

</details>

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) for guidelines. Bug reports and feature requests welcome.

Adding a new translation? Open `ios/calorietracker/Localizable.xcstrings` in Xcode and fill in your language column — everything else is already wired.

<a href="https://github.com/apoorvdarshan/fud-ai/graphs/contributors">
  <img src="https://contrib.rocks/image?repo=apoorvdarshan/fud-ai&amp;max=100&amp;columns=12" alt="Contributors" />
</a>

<a href="https://github.com/apoorvdarshan/fud-ai/stargazers">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://fud-ai.app/star-history.svg?theme=dark&amp;v=refresh-20260908" />
    <source media="(prefers-color-scheme: light)" srcset="https://fud-ai.app/star-history.svg?v=refresh-20260908" />
    <img alt="Fud AI GitHub star history chart" src="https://fud-ai.app/star-history.svg?v=refresh-20260908" />
  </picture>
</a>

## Support Fud AI

Fud AI is free and independent. If it helps you, a star, a rating in your store or a coffee keeps it going. The app has a tip jar, too, in Settings → Support Fud AI.

[![GitHub Sponsors](https://img.shields.io/badge/GitHub-Sponsor-ff375f?logo=githubsponsors&logoColor=white)](https://github.com/sponsors/apoorvdarshan)
[![Ko-fi](https://img.shields.io/badge/Ko--fi-Support-ff5e5b?logo=kofi)](https://ko-fi.com/apoorvdarshan)
[![Product Hunt](https://img.shields.io/badge/Product%20Hunt-Vote-orange?logo=producthunt)](https://www.producthunt.com/products/fud-ai)

## Contact

**Developer:** Apoorv Darshan · apoorv@fud-ai.app or ad13dtu@gmail.com

[X](https://x.com/fudaiapp) · [Instagram](https://www.instagram.com/fudaiapp/) · [LinkedIn](https://www.linkedin.com/company/fud-ai-app) · [Discord](https://discord.gg/Py4VrFctP3) · [Report a bug](https://github.com/apoorvdarshan/fud-ai/issues/new?template=bug_report.yml) · [Request a feature](https://github.com/apoorvdarshan/fud-ai/issues/new?template=feature_request.yml)

<details>
<summary><b>Business registration</b></summary>
<br>

Fud AI is a Udyam-registered micro enterprise in India, operating as a sole proprietorship in Services. Registration number: **UDYAM-DL-06-0225072**, registered on **9 September 2026**.

Its Dun & Bradstreet D-U-N-S Number is **311099925**, issued on **28 October 2026**.

</details>

## License and credits

MIT License. See [LICENSE](LICENSE). Exercise data, muscle glyphs, food photos and barcode nutrition data come from open projects: [ASSET_CREDITS.md](ASSET_CREDITS.md).
