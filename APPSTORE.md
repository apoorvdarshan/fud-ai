# App Store Listing

App Store listing source for Fud AI 9.7.0 on iPhone, iPad, and Apple Watch. App Store Connect is the source of truth for submission status.

## App Name
```
Fud AI - Calorie Tracker
```

## Subtitle (30 chars max)
```
Food Scanner & Macro Counter
```

## Promotional Text (170 chars max)
```
New look, a weight forecast, meals planned ahead and your 2026 Wrapped. Snap a meal to get calories and macros. 3 free AI scans, or use your own key free.
```

## Keywords (100 chars max)
```
nutrition,protein,diet,weight,loss,photo,barcode,fasting,keto,meal,diary,workout,water,carb,bodyfat
```

## Category
```
Primary: Health & Fitness
Secondary: Food & Drink
```

## Description
```
Track calories and macros by taking a photo, scanning a barcode, typing, or talking to Brulee. Review the nutrition estimates before saving a meal.

HOME AND PROGRESS
See calories, maintenance and your deficit on Home. Tap + to log food or plan it up to two weeks ahead. Progress shows trends, a weight forecast, diet quality and the optional Weekly Challenge.

LIVE VOICE
Tap the orb on Home and tell Brulee what you ate or ask how you're tracking against your goals. Start Live Voice from Siri, the Action Button, or Control Center on supported devices. The food camera can use AR to help estimate portion sizes.

Nutrition includes custom goals plus caffeine, creatine, and other performance compounds. Optional fasting adds timers, editable history, goals, alerts, and Coach context. Apple Watch can log water; import Watch workouts from HealthKit when Health is enabled.

Free, open source, privacy-first. Try up to 3 free AI scans with no key; your own AI key stays free and unlimited, or choose the optional Plus plan. No ads; optional tips support development.

LOG MEALS
Use Camera or Photos (up to 10 images and a note), Barcode, Voice, Text, Manual Entry, Saved Meals, Copy from Day, Siri, or the Log Food widget. Choose which food actions appear in Home +.

AI ACCESS
Bring Your Own Key supports Gemini, OpenAI, Claude, Grok, Meta, Groq, OpenRouter, Hugging Face, Mistral, Qwen, Z.ai, Ollama, any OpenAI-compatible endpoint, and more. Add backup models. Or start with up to 3 free AI scans, then optional Plus, with no key.

CONNECT TO COMPUTER
Off by default. Use your diary from the Fud AI app for Mac and Windows, or let AI apps such as Claude Code or Codex use it, over your own network.

6 SPEECH-TO-TEXT OPTIONS
Native iOS, Gemini Audio, OpenAI Whisper, Groq, Deepgram, and AssemblyAI, with selectable language handling.

REVIEW BEFORE LOGGING
Unlock Nutrition to correct calories, macros, and detailed nutrients. What if? previews daily macro impact before saving.

COACH
Ask about your targets, forecast, food log, workouts, and logged fasts.

WORKOUTS
Plan by day and log sets, reps, weight, and RPE without a timer. Create custom exercises, autofill sets from lift history, and quick-log Walk/Run. The 881-exercise library includes filters, search, sorting, and details.

EXPANDED NUTRIENTS
Track macros plus fiber, sugar, fats, sodium, minerals, vitamins, folate, omega-3, and more when available.

PERSONALIZED GOALS
BMR and TDEE calculators, six activity levels, automatic or editable macros, nutrient goals, meal-time boundaries, and Adaptive Goals.

WIDGETS
Home Screen Fud AI widgets in Small, Medium, and Large; Protein and Water widgets; calorie/macro Lock Screen widgets; Log Food widget. Apple Watch shows calories, macros, and water when enabled.

OPTIONAL WATER TRACKING
Off by default. Set a daily goal, quick-log glasses or a custom amount, schedule a reminder, and use the Water widget. Optionally sync water with Apple Health.

OPTIONAL FASTING TRACKING
Off by default. Choose a 1–168 hour goal, start or end from Home +, get optional alerts, and edit completed sessions. Not written to Apple Health.

PRIVACY
No account required for core tracking, and no ads or behavioral tracking. Your own AI keys stay in Keychain. Challenges are optional and use a display name and aggregate scores, not raw food, water, workout, Health, or weight records. If you use Hosted AI, request content passes through Fud AI's proxy. MIT licensed.

APPLE HEALTH
Optional sync for nutrition, weight, height, body fat, and calculated workout calories, and optional water sync. Daily steps can appear on Home. External samples can auto-import. Apple Watch workouts can import as read-only history. Energy Burn Goals can use active/total energy.

Fud AI is not medical advice — consult a healthcare professional before significant diet changes.

Terms: https://fud-ai.app/terms.html
Privacy: https://fud-ai.app/privacy.html
Source: https://github.com/apoorvdarshan/fud-ai

```

## What's New (v9.7.0)
```
• Challenge groups: make a private group for friends and family in the Weekly Challenge (18+) and invite them with a link.
• Distance and time for walks, runs, rides, hikes and swims, with your pace or speed and a weekly chart in Progress.
• Tap the calorie dial on Home to see how the day's number is worked out: your goal, what you ate and that day's activity.
• COROS watches: sign in to your COROS account and your workouts come in by themselves. Settings → Health & Data.
• Use Kitchen Scale: read a food's weight from a supported Bluetooth kitchen scale.
• New exercises: Swimming, Hiking, Bird Dog and Diaphragmatic Breathing.
• What you wrote about a meal is still there if the AI fails or you tap Cancel.
• A food scan can finish while you use another app for a moment.
• Apple Watch: rings for calories and protein.
• Coach answers in the language you write in.

Fixed: repeating foods keep their photo, and the progressive meal choice stays on when you add photos.
```

## Privacy URL
```
https://fud-ai.app/privacy.html
```

## Terms URL
```
https://fud-ai.app/terms.html
```

## App Privacy (App Store Connect)

The optional Weekly Challenge introduces first-party server collection. Update the App Privacy answers before submission; all of these are linked to the pseudonymous challenge participant ID, used only for App Functionality, and not used for tracking:

- Contact Info → Name: the chosen public challenge display name.
- Identifiers → User ID: the generated participant ID and optional X or Instagram handle.
- Health & Fitness → Health: weekly aggregate nutrition, consistency, and hydration points and qualifying-day counts only.
- Health & Fitness → Fitness: weekly activity points, qualifying-day count and capped aggregate activity calories only. If the person turns on counting Apple Health workouts, only the number of workout days changes.
- User Content → Other User Content: an optional moderation-report explanation typed by the reporter, and the names people give their private challenge groups.

Connect to ChatGPT (9.7.0, off by default) keeps an encrypted 90-day copy of food, water and goals on Fud AI's server for the person who turned it on. The Health and Other User Content answers above already cover it. COROS workouts stay on the phone, so they add nothing.

**Published on 30 December 2026:** those five are linked, not tracking, App Functionality. Photos or Videos, Audio Data, Purchase History and Other Data Types stay declared as not linked.

Do not declare raw meals, food names, water entries, workout details, Apple Health records, body weight, weight loss, date of birth, contacts, precise location, analytics, advertising data, or tracking for this feature; the challenge does not transmit them.

## Support URL
```
https://fud-ai.app
```

## Marketing URL
```
https://fud-ai.app
```

## v7 Hosted AI products (Plus / Pro / credits) — iOS

See `docs/HOSTED_AI_REVENUECAT.md` for the RevenueCat + App Store Connect checklist.

**Scope:** iOS only in this release. Android remains BYOK + Ko-fi (no Play hosted billing yet).

**Entitlements:** `plus`, `pro` (Pro includes Plus)

**Subscriptions:**
- `com.apoorvdarshan.calorietracker.plus.monthly` (~$8.99)
- `com.apoorvdarshan.calorietracker.plus.yearly` (~$39.99)
- `com.apoorvdarshan.calorietracker.pro.monthly` (~$19.99)
- `com.apoorvdarshan.calorietracker.pro.yearly` (~$179.99)

**Credit packs (consumables):**
- `com.apoorvdarshan.calorietracker.credits.50` ($1.99)
- `com.apoorvdarshan.calorietracker.credits.150` ($4.99)
- `com.apoorvdarshan.calorietracker.credits.400` ($9.99)

**Tips:** `…tip.snack`, `…tip.proteinshake`, `…tip.lunch`, `…tip.feast`, `…tip.supporter`

Free forever = full app + BYOK. Hosted AI is optional: up to 3 free hosted scans once without a plan, while the shared daily free allowance lasts, then Plus. Pro is no longer offered to new subscribers.

## Reviewer Notes
```
Fud AI 9.7.0 supports iPhone and iPad, with a companion Apple Watch app. The app uses bottom tabs and a shared diary date for its week strip and calendar.

Onboarding: There is no Fud AI account or required purchase. The AI setup step offers Start Free (up to 3 free AI scans on Fud AI's hosted service with no key, while that day's shared free allowance lasts; after them the app offers the Plus plan or your own key) and Bring Your Own Key. To review with your own key, choose Bring Your Own Key and Google Gemini, keep the default model, and paste the review key from App Review Information into the in-app API Key field before continuing. This is a provider key, not a Fud AI account password. If the app is already set up, choose Bring Your Own Key in Settings → AI Access, then select Google Gemini and paste the key in Settings → AI Models.

Core review path: After onboarding, use Home → + → Manual Entry or Barcode to log a meal. Neither feature sends an AI request. Open the food diary and Progress to see the result. The app has no ads and does not request tracking.

AI review path: Try photo or text meal analysis, or open the orb on Home to try Brulee Live Voice after granting microphone access. Live Voice uses a separate live model and requires provider access to that model. For example, say “I had a bowl of oatmeal and a banana.”

Optional purchases: the Plus Hosted AI subscription is available from AI Access, the end of onboarding, or after the free scans, and credit packs from AI Access once a plan is active; the Tip Jar (Snack, Protein Shake, Lunch, Feast and Supporter in Settings → Support Fud AI) is optional and unlocks nothing. Core tracking and the bring-your-own-key option do not require a subscription.

Optional Weekly Challenge: Open Progress and select Weekly Challenge. Participation requires confirming age 18+ and accepting the Community Rules. Leaderboards receive a public display name and aggregate scores, not raw meal, workout, or Apple Health records. Participants can report or block other users and leave to delete their remote challenge data.

Optional Connect to Computer (Settings): off by default. It lets the Fud AI computer app, or AI software, on a computer the person approves use the app's diary over the local network while Fud AI is open, which is why the app asks for Local Network access and lists a Bonjour service. Nothing passes through our servers. No computer is needed to review the rest of the app.

Optional COROS connection (Settings → Health & Data → COROS): only for people with a COROS sports watch, who sign in on COROS's own page. It reads workouts only, straight from COROS to the phone. Optional Connect to ChatGPT (Settings): off by default; it keeps an encrypted copy of recent food, water and goals on our server, and turning it off deletes that copy. Optional Use Kitchen Scale reads the weight from a Bluetooth scale. None of them is needed to review the app.

Optional Health and fasting: Apple Health is opt-in. Fasting can be enabled in Settings and started from Home → +. Fasting is local-only and can be ended or cancelled.
```
