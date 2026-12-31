# Release notes

Historical summaries below are preserved from the store copy at each release tag,
with early Android summaries reconstructed from the corresponding changes.
They describe those versions, not necessarily the current product. Tags with the
same marketing version can share a feature summary while identifying different builds.

## android-v9.7.0

• Challenge groups: make a private group for friends and family in the Weekly Challenge (18+) and invite them with a link.
• Distance and time for walks, runs, rides, hikes and swims, with your pace or speed and a weekly chart in Progress.
• Tap the calorie dial on Home to see how the day's number is worked out: your goal, what you ate and that day's activity.
• COROS watches: sign in to your COROS account and your workouts come in by themselves. Settings → Health & Data.
• Use Kitchen Scale: read a food's weight from a supported Bluetooth kitchen scale.
• New exercises: Swimming, Hiking, Bird Dog and Diaphragmatic Breathing.
• What you wrote about a meal is still there if the AI fails or you tap Cancel.
• Coach answers in the language you write in.
• Fixed: repeating foods keep their photo.

## ios-v9.7.0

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

## android-v9.6.0

• Speak instead of typing: a microphone on the note for meal photos, on Reprocess with AI, and on your custom instructions for the AI.
• Type a sum like 250−30 when you edit an ingredient, enter a food by hand, or correct a nutrition number.
• Nutrients widget with up to 8 nutrients, and a color for each nutrient in Settings → App Settings → Nutrient Colors.
• Google Drive backup keeps running after the first hour, says what went wrong when it can't, and never replaces a backup it hasn't seen.
• A quick slide on the tab bar lands on the tab under your finger.
• Fixed: Gemma on the phone could give unreadable answers. It now runs on the processor.
• Import from Health Connect says more clearly why nothing was found.

## ios-v9.6.0

• Talk instead of typing: a microphone on the note for meal photos, on Reprocess with AI, and on your custom instructions for the AI.
• Type a sum like 250−30 when you edit an ingredient, enter a food by hand, or correct a nutrition number.
• Nutrients widget: choose up to 8 nutrients for your Home Screen. Each nutrient can have its own color in Settings → App Settings → Nutrient Colors.
• Edit Food: change a food's emoji, or add a photo.
• Foods from a barcode or typed by hand get a matching emoji. It comes from your diary, your own AI if you set one up (it gets the food's name), or a built-in list. It never uses a Plus or Pro scan. Turn it off in Settings → App Settings → Automatic Food Emojis.
• Day Starts At: if you eat after midnight, your food and water day can begin later. Settings → Tracking & Notifications.

Fixed: Gemma on the iPhone could give unreadable answers, and the box for typing a meal could flicker on iOS 27.0.

## android-v9.5.0

• Edit Food: change a food's emoji, or add a photo.
• Foods from a barcode or typed by hand get a matching emoji. It comes from your diary, your own AI if you set one up (it gets the food's name), or a built-in list. It never uses a Plus or Pro scan. Turn it off in Settings → App Settings → Automatic Food Emojis.
• Day Starts At: if you eat after midnight, your food and water day can begin later. Settings → Tracking & Notifications.

## ios-v9.5.0

• Edit Food: change a food's emoji, or add a photo.
• Foods from a barcode or typed by hand get a matching emoji. It comes from your diary, your own AI if you set one up (it gets the food's name), or a built-in list. It never uses a Plus or Pro scan. Turn it off in Settings → App Settings → Automatic Food Emojis.
• Day Starts At: if you eat after midnight, your food and water day can begin later. Settings → Tracking & Notifications.

Fixed: the box for typing a meal could flicker on iOS 27.0.

## computer-v2.4.0

Fud AI is an app on Linux now, in its own window like on Mac and Windows.

• **Linux:** `Fud-AI-linux-x64.deb` for Ubuntu, Debian and Mint, `.rpm` for Fedora, `.AppImage` for others, each also for ARM64. It needs Ubuntu 22.04, Debian 12 or newer.
• Voice works on Linux without a separate recorder.
• **GMI Cloud:** OpenAI's models work there now. Thanks to @sn3hhaa.
• Dates under the weight forecast no longer overlap, and the amounts left fit in a narrow window.
• **Mac:** `Fud-AI.dmg`. **Windows:** `Fud-AI-Setup.exe`. Open the new one and it takes the place of the old one. Your diary stays.

The other files below are for the terminal. `npm install -g fud-ai@latest` or `brew upgrade fud-ai` gets that one.

## android-v9.4.0

• Fud AI now speaks Indonesian
• Our app for Mac and Windows: see Connect to Computer
• Log Food widget
• Samsung Health workout calories are right
• Count water from other apps (off until you turn it on)
• Choose how Home shows your deficit
• Recent foods search your whole diary
• Flash and AR right above the shutter, and a light for barcodes
• AI model lists stay up to date by themselves
• Custom headers for your own AI server, and clearer AI errors

## ios-v9.4.0

• Fud AI now speaks Indonesian.
• Fud AI has an app for Mac and Windows. Settings → Connect to Computer shows how to get it and use it with your phone's diary.
• Plus and Pro: when our AI can't be reached, a model on your iPhone answers instead, such as Apple Intelligence. Change it in Settings → AI Access.
• Water from other apps: count what a smart bottle or another app saves to Apple Health. Off until you turn it on.
• Choose how Home shows your deficit.
• Recent foods search your whole diary and show each food and amount once.
• Food camera: Flash and AR sit right above the shutter, and Barcode mode has a light.
• The lists of AI models stay up to date without an app update. New setups start with GPT-6 Luna or Claude Haiku 5.5, which cost much less. Your choice stays.
• Your own AI server can use custom headers, and the app says more clearly why an AI refused a request.
• A short explanation of how workout calories count toward your day.

Also fixed: Gemma could run out of memory when its download finished.

## computer-v2.3.0

The lists of AI models now stay up to date by themselves.

• **New models without a new download.** Once a day at most, Fud AI gets the current list from fud-ai.app. It only holds model names. Nothing about you or your diary is sent. To turn it off, start Fud AI with `FUD_AI_NO_UPDATE_CHECK=1`.
• **Lower cost for new setups.** OpenAI now starts with GPT-6 Luna and Anthropic with Claude Haiku 5.5. What you chose yourself stays.
• **More models:** Gemini 3.8 Flash on OpenRouter, Kimi K3.2 Flash and Tencent Hy4.1 Flash. For your voice, Gemini Transcribe 1 and ElevenLabs Scribe v3.
• A model that its company switched off is replaced by the current one.
• **Mac:** `Fud-AI.dmg`. **Windows:** `Fud-AI-Setup.exe`. Open the new one and it takes the place of the old one. Your diary stays.

The other files below are for the terminal. `npm install -g fud-ai@latest` or `brew upgrade fud-ai` gets that one.

## computer-v2.2.1

A small fix for AI that runs on your own computer, such as Ollama or LM Studio.

• Some models think before they answer. They could run out of room while thinking, and you saw "Couldn't understand the answer". They have more room now.
• **Mac:** `Fud-AI.dmg`. **Windows:** `Fud-AI-Setup.exe`. Open the new one and it takes the place of the old one. Your diary stays.

The other files below are for the terminal. `npm install -g fud-ai@latest` or `brew upgrade fud-ai` gets that one.

## computer-v2.2.0

Fud AI is a real app on Mac and Windows now. Download it, double-click it, and it opens in its own window. No terminal needed.

• **Mac:** `Fud-AI.dmg`, for Apple silicon and Intel, macOS 12 or newer. Signed, and checked by Apple.
• **Windows:** `Fud-AI-Setup.exe`, for Windows 10 and 11, also on ARM. It isn't signed yet, so Windows shows "Windows protected your PC". Choose More info, then Run anyway.
• It has the same screens as `fud-ai web` and uses the same diary, so you can use both.
• It tells you when a new version is out.

The other files below are for the terminal. `npm install -g fud-ai@latest` or `brew upgrade fud-ai` gets that one.

## computer-v2.1.0

• 32 more AI services to choose from, such as Ollama Cloud, Amazon Bedrock, Azure OpenAI, Venice AI, Kilo Gateway, Requesty and Cloudflare Workers AI. The list has a search box now.
• Three more ways to run a model on your own computer are found by themselves: Llama, oMLX and SGLang.
• Speech can go through xAI Grok or ElevenLabs too.
• When a service retires the usual model, connecting picks one it still has.
• On a Mac, a download from this page opens without Apple's warning.
• A wrong xAI key is now called a wrong key.

`npm install -g fud-ai@latest` or `brew upgrade fud-ai` gets it.

## computer-v2.0.0

Fud AI now runs on your computer, in the browser or the terminal. It's free, for macOS, Windows and Linux.

```sh
npx fud-ai web    # in your browser
npx fud-ai tui    # in your terminal
npx fud-ai demo   # look around with a made-up diary
```

• Log food in your own words, or with a photo, a label, a barcode or your voice. You check every estimate before it's saved.
• Home, Progress, Health, Coach, Workouts, water, weight and fasting, as in the phone app.
• Bring your own AI: a key (some have a free plan), a model on your computer with Ollama or LM Studio, or a program you're signed in to already, such as Claude Code, Codex or OpenCode.
• Works without a phone. If you have Fud AI 9.3.0 or newer on one, your computer can show and change the diary on it.
• Commands for the quick things: `fud-ai log 2 eggs and toast`, `fud-ai today`, `fud-ai water 500ml`.
• One small program instead of a Node.js one. It opens in a fraction of a second and uses little memory.
• AI apps that use Fud AI through MCP keep working with the same tools, and can now use the computer's own diary too.

[How to start](https://www.fud-ai.app/guides/fud-ai-on-your-computer) · [All commands](https://github.com/apoorvdarshan/fud-ai/tree/main/computer)

## android-v9.3.0

• Your 2026 Wrapped, in Progress until January 31
• New look, Home and food camera
• Weight forecast and trend line
• Plan meals 2 weeks ahead, or let foods log themselves
• 12 more vitamins and minerals, and your own units
• Health page: diet quality and health age
• Fairer Weekly Challenge
• Connect to Computer: use Fud AI from Claude Code or Codex
• Several backup AI models, and sign in with OpenRouter or Hugging Face
• Faster, with fixes for crashes and freezes

## ios-v9.3.0

A big update: Fud AI looks new and does more.

• Your 2026 Wrapped: look back at your year of logging. Open it from Progress until January 31.
• A new Home, with your estimated maintenance and your deficit beside the calorie gauge.
• A new food camera for photos and barcodes, with a flashlight button.
• Weight forecast: see when you may reach your goal weight, a smoother trend line, and a note when a sudden change is probably water.
• Plan meals up to two weeks ahead, or let a food log itself on the days you choose.
• 12 more vitamins and minerals, your own serving units, and optional USDA values for AI estimates.
• A new Health page in Progress, with a diet quality score and a health age estimate.
• Weekly Challenge is fairer: up to 100 points a day for food, calories and protein, a workout, and water.
• Connect to Computer: let Claude Code, Codex or another AI app on your computer use Fud AI. It's off until you turn it on. Save for Later keeps what you log while your phone is away.
• Add several backup AI models, or sign in with OpenRouter or Hugging Face instead of pasting a key. Meta and Z.ai are new.
• Coach and Live Voice can look up more of what's in your app, including your forecast.
• The Daily Summary tells you the calories and protein you have left.
• New Shortcuts actions, water reminders that repeat, and a water button on the widget.

The app is also faster with a long diary, and more of it is translated.

## android-v9.2.0

Try Fud AI with no key: up to 3 free AI scans while that day's free allowance lasts, then the Plus plan runs the AI for you. Your own key stays free and unlimited, and yearly Plus now costs less. The Total Deficit chart in Progress now shows dates and values, and you can drag across it to read any day's total. A new Supporter tip joins the tip jar.

## ios-v9.2.0

Try Fud AI with no key: up to 3 free AI scans while that day's free allowance lasts, then the Plus plan runs the AI for you. Your own key stays free and unlimited, and yearly Plus now costs less. Drag across the Total Deficit chart in Progress to read any day's running total. Water you log can now be written to Apple Health (Settings → Health & Data). A new Supporter tip joins the tip jar.

## android-v9.1.0

Bluetooth scales: step on your smart scale with Fud AI open and your weight is logged for you, with body fat where your scale measures it. Turn it on in Settings → Health & Data. Estimated Maintenance now learns from your own food and weight logs, and goal recalculation starts from it. Progress adds a running total of your calorie deficit. Also fixes food analysis ending as truncated on newer Gemini models. The What If suggestion now scrolls when it is long.

## ios-v9.1.0

Bluetooth scales: step on your smart scale with Fud AI open and your weight is logged for you, with body fat where your scale measures it. Turn it on in Settings → Health & Data. Estimated Maintenance now learns from your own food and weight logs, and goal recalculation starts from it. Progress adds a running total of your calorie deficit. Also fixes food analysis ending as truncated on newer Gemini models.

## android-v9.0.3

Camera and Voice shortcuts are now beside + on Home. Choose your own actions or hide either button in Settings → + Menu. Unfinished food descriptions, photos, and photo notes are saved when you back out. The workout library now supports Simplified Chinese exercise names and search.

## ios-v9.0.3

Camera and Voice shortcuts are now beside + on Home. Choose your own actions or hide either button in Settings → + Menu. Unfinished food descriptions, photos, and photo notes are saved when you back out. The workout library now supports Simplified Chinese exercise names and search.

## android-v9.0.2

Meet the Live Voice mascots in a short video. Tap the café preview to watch with sound, or choose Not now to skip it. The Live Voice shortcut now sits above the + menu on Home and Workouts. Brulee is the default. Choose Classic Orb or another mascot in Settings → Voice Assistant. The built-in workout library is also restored.

## ios-v9.0.2

Meet the Live Voice mascots in a short video. Tap the café preview to watch with sound, or choose Not now to skip it. The Live Voice shortcut now sits above the + menu on Home and Workouts. Brulee is the default. Choose Classic Orb or another mascot in Settings → Voice Assistant.

## android-v9.0.1

Restores the 877 built-in exercises to Android workout search and workout text analysis. Custom exercises remain available alongside the built-in library.

## ios-v9.0.1

- Home returns to the five-tab layout, seven-day strip, calendar popup, and round **+** menu. Favorites is under **+**, and Live Voice uses the orb or your saved mascot.
- Progress includes the classic Weekly Challenge. Daily and Monthly boards, Weekly Recap, and Include today are no longer shown. Widgets and Apple Watch use the classic design.

## ios-v9.0

Fud AI 9.0 introduces the 04 Flash design for Home, the diary, navigation, and settings. Home Screen widgets, the Apple Watch dashboard and water logger, and Calories, Protein, and Macros complications now match.

• Daily and Monthly Challenges are separate opt-ins alongside Weekly.
• A confirmed update is visible from About → App & Updates. Existing users without an active plan can view optional paid Hosted Plus/Pro plans once after updating; no old launch popups or free-trial claims.

## android-v9.0

Fud AI 9.0 introduces the 04 Flash design for Home, the diary, navigation, and settings. Calorie, Protein, Water, All Metrics, and Live Voice home-screen widgets now match.

• Daily and Monthly Challenges are separate opt-ins alongside Weekly.
• A confirmed update is visible from About → App & Updates. Existing users without an active plan can view optional paid Hosted Plus/Pro plans once after updating; no old launch popups or free-trial claims.

## ios-v8.1.1

Fud AI 8.1.1
• Plus and Pro subscriptions now start at the displayed subscription price, without a free trial.
• Trials already started keep their original terms.
• Using your own API key remains free.

## android-v8.1.1

Fud AI 8.1.1
• Plus and Pro subscriptions now start at the displayed subscription price, without a free trial.
• Trials already started keep their original terms.
• Using your own API key remains free.

## ios-v8.1

Fud AI 8.1
• Eligible yearly Plus and Pro plans can show a 3-day free trial when available in your store.
• Clear trial limits, renewal prices, and trial end dates.
• Optional reminder before your trial ends, when notifications are enabled.
• Existing free users get a one-time invitation. BYOK stays free.

## android-v8.1

Fud AI 8.1
• Eligible yearly Plus and Pro plans can show a 3-day free trial when available in your store.
• Clear trial limits, renewal prices, and trial end dates.
• Optional reminder before your trial ends, when notifications are enabled.
• Existing free users get a one-time invitation. BYOK stays free.

## android-v8.0.1

Fud AI 8.0.1 for Android brings 8.0's Live Voice to Google Play: talk to Fud AI to log meals, scan barcodes and check your progress.

NEW
• Live Voice: tap the orb on Home, or start it from a Quick Settings tile, a launcher shortcut or a home-screen widget. It is included with Plus and Pro, or works with your own Gemini, OpenAI, xAI or Qwen key.
• Workouts: a rest timer, saved routines, Coach exercise suggestions you confirm before anything is added, Fill with AI for custom exercises, and read-only workouts that other apps write to Health Connect.
• Progress: a Weekly Recap card, a Steps tab, arrows to browse earlier periods, and a calorie chart you can tap or scrub.
• Choose kilocalories or kilojoules in Settings.
• Welcome back: returning users can restore a Google Drive backup and import Health Connect data from the first screen.
• Share a meal as a short link that shows a preview, or a direct link that opens Fud AI right away.
• Alibaba Qwen joins the own-key AI providers, and OpenAI gains GPT-6 Sol and Luna presets.
• Optional essential amino acid estimates, and an optional USDA FoodData Central barcode fallback with your own free API key.
• The app is now translated into Turkish.

IMPROVED
• Hide the Progress, Coach or Workouts tab, set your own water quick-add amounts, and see your estimated maintenance in Daily Targets.
• Settings shows the space photos, on-device models and caches use, with Clear Cache and Compress Photos.
• More reliable Google Drive backup and restore, Health Connect history imports, and resumable on-device model downloads.
• Every in-app camera focuses before it takes a photo, and you can tap the preview to focus on food or a barcode up close.

FIXED
• Connecting Health Connect during setup no longer crashes on phones that refuse its permission or settings screen.
• Voice Assistant, AI Access and About settings open right away instead of waiting for the other settings to load.

Existing logs, goals, Health data, widgets, workout history, and BYOK settings are preserved during a normal update.

## ios-v8.0

Fud AI 8.0 for iPhone and iPad adds Live Voice: talk to Fud AI to log meals, scan barcodes and check your progress.

NEW
• Live Voice: tap the orb on Home, or start it from Siri, the Action Button or Control Center (iOS 18 and later). Included with Plus and Pro, or use your own Gemini, OpenAI, xAI or Qwen key.
• Fud AI now runs on iPad.
• The food camera measures the table under your food with AR, so the AI can size portions from real dimensions.
• Workouts: a rest timer, saved routines, Coach exercise suggestions you confirm before anything is added, and Fill with AI or a photo for custom exercises.
• Progress: a Weekly Recap card, a Steps tab, arrows to browse earlier periods, and a calorie chart you can tap or scrub.
• Choose kilocalories or kilojoules in Settings.
• Welcome back: returning users can restore an iCloud backup and import Apple Health data from the first screen.
• Share a meal as a short link that shows a preview, or a direct link that opens Fud AI right away.
• Alibaba Qwen joins the own-key AI providers, and OpenAI gains GPT-6 Sol and Luna presets.
• Optional essential amino acid estimates, and an optional USDA FoodData Central barcode fallback with your own free API key.
• Fud AI is now translated into Turkish.

IMPROVED
• Hide the Progress, Coach or Workouts tab, set your own water quick-add amounts, and see your estimated maintenance in Daily Targets.
• Settings shows the space photos, on-device models and caches use, with cleanup actions.
• Sharper camera focus on close-up food and barcodes, and tap the preview to focus.
• Log a weigh-in on an earlier day, delete weights from Weight History, and more reliable Apple Health weight imports.
• Resumable on-device model downloads and more reliable iCloud backups.

Existing logs, goals, Health data, widgets, workout history, and BYOK settings are preserved during a normal update.

## android-v8.0

Fud AI 8.0 for Android adds Live Voice: talk to Fud AI to log meals, scan barcodes and check your progress.

NEW
• Live Voice: tap the orb on Home, or start it from a Quick Settings tile, a launcher shortcut or a home-screen widget. It is included with Plus and Pro, or works with your own Gemini, OpenAI, xAI or Qwen key.
• Workouts: a rest timer, saved routines, Coach exercise suggestions you confirm before anything is added, Fill with AI for custom exercises, and read-only workouts that other apps write to Health Connect.
• Progress: a Weekly Recap card, a Steps tab, arrows to browse earlier periods, and a calorie chart you can tap or scrub.
• Choose kilocalories or kilojoules in Settings.
• Welcome back: returning users can restore a Google Drive backup and import Health Connect data from the first screen.
• Share a meal as a short link that shows a preview, or a direct link that opens Fud AI right away.
• Alibaba Qwen joins the own-key AI providers, and OpenAI gains GPT-6 Sol and Luna presets.
• Optional essential amino acid estimates, and an optional USDA FoodData Central barcode fallback with your own free API key.
• The app is now translated into Turkish.

IMPROVED
• Hide the Progress, Coach or Workouts tab, set your own water quick-add amounts, and see your estimated maintenance in Daily Targets.
• Settings shows the space photos, on-device models and caches use, with Clear Cache and Compress Photos.
• More reliable Google Drive backup and restore, Health Connect history imports, and resumable on-device model downloads.
• Every in-app camera focuses before it takes a photo, and you can tap the preview to focus on food or a barcode up close.

Existing logs, goals, Health data, widgets, workout history, and BYOK settings are preserved during a normal update.

## android-v7.2.1

Fud AI 7.2.1 for Android adds Live Voice: talk to Fud AI to log meals, scan barcodes and check your progress.

NEW
• Live Voice: tap the orb on Home, or start it from a Quick Settings tile, a launcher shortcut or a home-screen widget. It is included with Plus and Pro, or works with your own Gemini, OpenAI, xAI or Qwen key.
• Workouts: a rest timer, saved routines, Coach exercise suggestions you confirm before anything is added, Fill with AI for custom exercises, and read-only workouts that other apps write to Health Connect.
• Progress: a Weekly Recap card, a Steps tab, arrows to browse earlier periods, and a calorie chart you can tap or scrub.
• Choose kilocalories or kilojoules in Settings.
• Welcome back: returning users can restore a Google Drive backup and import Health Connect data from the first screen.
• Alibaba Qwen joins the own-key AI providers, and OpenAI gains GPT-6 Sol and Luna presets.
• Optional essential amino acid estimates, and an optional USDA FoodData Central barcode fallback with your own free API key.
• The app is now translated into Turkish.

IMPROVED
• Hide the Progress, Coach or Workouts tab, set your own water quick-add amounts, and see your estimated maintenance in Daily Targets.
• Settings shows the space photos, on-device models and caches use, with Clear Cache and Compress Photos.
• More reliable Google Drive backup and restore, Health Connect history imports, and resumable on-device model downloads.
• Every in-app camera focuses before it takes a photo, and you can tap the preview to focus on food or a barcode up close.

Existing logs, goals, Health data, widgets, workout history, and BYOK settings are preserved during a normal update.

## android-v7.2

Fud AI 7.2 for Android adds optional Plus and Pro plans, so Fud AI can run the AI for you with no API keys to manage. Bring Your Own Key stays free forever.

NEW
• Optional Plus (30 AI actions a day) and Pro (60 a day) plans through Google Play, with monthly or yearly billing and optional credit packs for busy days.
• Settings → AI Access switches between your own key (BYOK) and Hosted AI, and shows today's usage and credits.
• Onboarding lets you pick Hosted AI instead of setting up a key.
• The tip jar now uses Google Play.

IMPROVED
• Coach and food-logging errors now appear in your language.
• Existing users see the optional plan offer once after updating, and only when the plans can be bought.

Existing logs, goals, Health data, widgets, workout history, and BYOK settings are preserved during a normal update.

## ios-v7.1.2

Fud AI 7.1.2 is an iOS-only release that keeps the 7.1 update and makes the optional Plus/Pro hosted AI easier to find.

NEW
• Optional Plus and Pro plans, if you want Fud AI to run the AI for you with no API keys to manage. Bring Your Own Key stays free forever.
• Existing users see the hosted plan offer once after updating, so it is easy to switch when juggling keys feels like a chore.

IMPROVED
• Weekly Challenge standings, Help & Feedback on GitHub or Discord, and on-device food photos with Apple Intelligence on iOS 27 carry over from 7.1.
• The hosted plan offer only appears when the plans are purchasable, so it never dead-ends on an unavailable screen.

Existing logs, goals, Health data, widgets, workout history, and BYOK settings are preserved during a normal update.

## android-v7.1.1

Fud AI 7.1.1 for Android removes the beta signup and keeps the 7.1 update.

IMPROVED
• Removed Join Beta from Settings.
• Weekly Challenge places, the language picker, and Help & Feedback from 7.1 are included.

Existing logs, goals, Health data, widgets, workout history, and BYOK settings are preserved during a normal update.

## android-v7.1

Fud AI 7.1 — clearer Weekly Challenge places, easier feedback, and an in-app language picker.

NEW
• Weekly Challenge standings show a podium for 1st–3rd, your week as progress bars, and 20 places per page (#1–#20, then #21–#40). Everyone gets their own place. Matching scores are decided by the other day counts, then workout calories, then who reached those totals first. How points work explains that order.
• Help & Feedback can open a bug or feature request on GitHub or Discord.
• Android can use the in-app language picker.

IMPROVED
• Onboarding names the API key after the provider you choose and asks you to accept Terms before continuing.
• Home can keep fiber visible next to water, and Review Food uses the ingredient-list totals.
• The one-time Product Hunt reminder is September 29, 2026, with a vote sheet on that day.
• Reliability fixes for the Home + menu, barcode focus, and food-scan sheets.

Existing logs, goals, Health data, widgets, workout history, and BYOK settings are preserved during a normal update.

## ios-v7.1

Fud AI 7.1 — clearer Weekly Challenge places, easier feedback, and on-device food photos on iOS 27.

NEW
• Weekly Challenge standings show a podium for 1st–3rd, your week as progress bars, and 20 places per page (#1–#20, then #21–#40). Everyone gets their own place. Matching scores are decided by the other day counts, then workout calories, then who reached those totals first. How points work explains that order.
• Help & Feedback can open a bug or feature request on GitHub or Discord.
• On iOS 27, Apple Intelligence can analyze food photos on-device when you select it. Text, voice, and Siri food descriptions can still use it as the final on-device fallback.
• Android can use the in-app language picker.

IMPROVED
• Onboarding names the API key after the provider you choose and asks you to accept Terms before continuing.
• Home can keep fiber visible next to water, and Review Food uses the ingredient-list totals.
• The one-time Product Hunt reminder is September 29, 2026, with a vote sheet on that day.
• Reliability fixes for the Home + menu, barcode focus, and food-scan sheets.

Existing logs, goals, Health data, widgets, workout history, and BYOK settings are preserved during a normal update.

## ios-v7.1.1

Fud AI 7.1.1 — the 7.1 update with the beta signup removed, ready for the App Store.

NEW
• Weekly Challenge standings show a podium for 1st–3rd, your week as progress bars, and 20 places per page (#1–#20, then #21–#40). Everyone gets their own place. Matching scores are decided by the other day counts, then workout calories, then who reached those totals first. How points work explains that order.
• Help & Feedback can open a bug or feature request on GitHub or Discord.
• On iOS 27, Apple Intelligence can analyze food photos on-device when you select it. Text, voice, and Siri food descriptions can still use it as the final on-device fallback.

IMPROVED
• Onboarding names the API key after the provider you choose and asks you to accept Terms before continuing.
• Home can keep fiber visible next to water, and Review Food uses the ingredient-list totals.
• The one-time Product Hunt reminder is September 29, 2026, with a vote sheet on that day.
• Reliability fixes for the Home + menu, barcode focus, and food-scan sheets.

Existing logs, goals, Health data, widgets, workout history, and BYOK settings are preserved during a normal update.

## android-v7.0.1

Fud AI 7.0.1 — food-scan reliability for Gemini BYOK on Android.

FIXED
• Food Scan / Describe food no longer sits on analyzing forever after opening the app (especially the first scan with Gemini Flash Lite).
• Gemini 3 requests send the right generation config and parse multi-part thinking responses correctly.
• Progress tab My Progress / Weekly Challenge selector no longer leaves empty track on the right.

IMPROVED
• Cold-start image prep and preference loading for faster first scans.
• Safer photo import and draft handling around analysis.

Existing logs, goals, Health data, widgets, workout history, and BYOK settings are preserved during a normal update.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v7.0.1) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v7.0.1)


## v7.0

Fud AI 7.0 — optional hosted AI on iPhone, richer workouts and Health insights, and two new languages.

NEW
• Choose Bring Your Own Key or optional Plus/Pro hosted AI during onboarding (iOS). Hosted uses a daily action pool plus credit packs; free forever stays fully usable with your own keys. Android remains BYOK + Ko-fi.
• See daily steps from Apple Health / Health Connect on Home, plus a clearer burn/deficit line. Adaptive Goals is on by default for new setups.
• Import Apple Watch workouts from HealthKit into Workouts and Progress (iOS).
• Log Walk/Run from the Workouts menu; create custom exercises; smarter search; set autofill from lift history with Coach-aware training context.
• Set meal log date and time on the review sheet; configure which actions appear in Home +; add the iOS Log Food widget.
• Pinch-zoom meal photos and optionally save them to the gallery after a successful log.
• Czech and Ukrainian join the app — 18 languages on iOS and Android.
• Optional iCloud / Google Drive backup gains sign-out, account switch, and a clearer rollout disclaimer.

IMPROVED
• Faster Workouts open and smoother meal/Coach photo thumbnails.
• More reliable Health Connect nutrition writes, diary safety guards, and exercise demos that load on demand.
• Community links for Discord and Instagram in Settings.
• Reliability, privacy-documentation, and security updates.

Existing logs, goals, Health data, widgets, workout history, and BYOK settings are preserved during a normal update.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v7.0) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v7.0)


## android-v7.0

Fud AI 7.0 — richer workouts and Health insights, two new languages, and BYOK AI (hosted Plus/Pro stays iOS-first).

NEW
• See daily steps from Health Connect on Home, plus a clearer burn/deficit line. Adaptive Goals is on by default for new setups.
• Log Walk/Run from the Workouts menu; create custom exercises; smarter search; set autofill from lift history with Coach-aware training context.
• Set meal log date and time on the review sheet; configure which actions appear in Home +.
• Pinch-zoom meal photos and optionally save them to the gallery after a successful log.
• Czech and Ukrainian join the app — 18 languages on iOS and Android.
• Optional Google Drive backup gains sign-out, account switch, and a clearer rollout disclaimer.

IMPROVED
• Faster Workouts open and smoother meal/Coach photo thumbnails.
• More reliable Health Connect nutrition writes, diary safety guards, and exercise demos that load on demand.
• Community links for Discord and Instagram in Settings.
• Reliability, privacy-documentation, and security updates.

Existing logs, goals, Health data, widgets, workout history, and BYOK settings are preserved during a normal update.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v7.0) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v7.0)


## v6.1

Fud AI 6.1 — optional intermittent fasting, clearer tracking, and reliability improvements.

NEW
• Optional fasting tracking, disabled by default, with a custom 1–168 hour goal.
• Start, end, or cancel from the Home + menu; active timers persist across app restarts.
• Review, edit, or delete completed fasting sessions without changing calories or macros.
• Receive an optional one-time local alert when the goal is reached. The fast continues until you end it.
• Coach can review explicitly logged fasting history when relevant and never infers a fast from missing meal logs.

IMPROVED
• Fasting records use a separate local store and are never written to Apple Health.
• Disabling fasting cancels an active timer while preserving completed history.
• Reliability and security updates across the app and bundled web tooling.

Existing logs, goals, Health data, widgets, workout history, and BYOK settings are preserved during a normal update.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v6.1) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v6.1)


## android-v6.1

• Optional fasting tracker with a persistent timer, custom 1–168 hour goal, editable history, and an optional local goal alert.
• Start, end, or cancel from Home. Fasting stays separate from nutrition and Health Connect; Coach can review only explicitly logged fasts.
• Reliability and security improvements.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v6.1) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v6.1)


## v6.0

Fud AI 6.0 — workout logging on iPhone, faster meal reuse, and updated AI access.

NEW
• Workout diary and logger with weekly navigation, sets, reps, weight, RPE, and no required timer.
• Calculate a day's workout calorie burn, review or delete burn history in Progress, and optionally sync it with Apple Health.
• Switch between the diary and the 873-exercise library. Your last view persists; new installs start in the diary.
• Coach can retrieve workout plans, preferences, completed sessions, and logged sets when answering training questions.
• Choose a water unit and see compact water progress on Apple Watch when water tracking is enabled.

IMPROVED
• Saved Meal destinations open directly; Recent and Frequent use rolling history windows, and copied foods use the current time and meal boundary.
• Food-diary exports now include every stored nutrient.
• Current supported AI model presets, legacy Gemini migration, and configurable timeouts for Ollama/custom endpoints.
• More reliable provider responses, local vision requests, widgets, settings rendering, image cleanup, and keyboard dismissal.

Existing logs, goals, Health data, widgets, and BYOK settings are preserved during a normal update.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v6.0) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v6.0)


## android-v6.0

• New workout diary/logger: plan exercises, enter sets, reps, weight and RPE, estimate daily calorie burn, and review workout history.
• Switch between the logger and 873-exercise library; your last view stays selected.
• Faster meal reuse, complete nutrient export, and selectable water units.
• Updated AI model presets, configurable local/custom timeouts, Health Connect workout sync, and reliability fixes.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v6.0) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v6.0)


## v5.11

Fud AI 5.11 — more reliable widgets, faster logging, optional water tracking, and clearer goals.

NEW
• Camera and Photos now accept up to 10 images in one analysis. Add an optional note, review every image, and keep Retry available if the AI request fails.
• A cleaner grouped add menu: Photo & Scan, Describe Meal, Reuse Meal, and optional Water.
• Optional water tracking is off by default. Choose a daily goal, log one to three glasses or a custom amount, see progress below calories, enable a local reminder, and add a separate Water widget to Home or Lock Screen.
• Six clearer activity levels describe work and training without requiring step counts.
• Customize the times that Breakfast, Lunch, Dinner, and Snack begin.
• Automatic meal assignment follows those custom time boundaries.

IMPROVED
• Home and Lock Screen calorie, protein, and water widgets now use more reliable shared updates so current values appear consistently after app updates.
• Photo previews now fit the complete image on both the capture review and food review screens.
• Weekly weight-change controls consistently follow your selected unit during onboarding and later edits.
• Health settings now offer Manage Access so permissions are easier to review or change.
• Water and nutrition widgets keep values comfortably inside their gauges.
• General refinements and fixes across logging and settings.

No data migration is required. Existing logs, goals, Health data, widgets, and BYOK settings are preserved. Water tracking stays off until you enable it.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v5.11) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v5.11)


## v5.1

Fud AI 5.1 — faster logging, optional water tracking, and clearer goals.

NEW
• Camera and Photos now accept up to 10 images in one analysis. Add an optional note, review every image, and keep Retry available if the AI request fails.
• A cleaner grouped add menu: Photo & Scan, Describe Meal, Reuse Meal, and optional Water.
• Optional water tracking is off by default. Choose a daily goal, log one to three glasses or a custom amount, see progress below calories, enable a local reminder, and add a separate Water widget to Home or Lock Screen.
• Six clearer activity levels describe work and training without requiring step counts.
• Customize the times that Breakfast, Lunch, Dinner, and Snack begin.
• Automatic meal assignment follows those custom time boundaries.

IMPROVED
• Photo previews now fit the complete image on both the capture review and food review screens.
• Weekly weight-change controls consistently follow your selected unit during onboarding and later edits.
• Health settings now offer Manage Access so permissions are easier to review or change.
• Water and nutrition widgets keep values comfortably inside their gauges.
• General refinements and fixes across logging and settings.

No data migration is required. Existing logs, goals, Health data, widgets, and BYOK settings are preserved. Water tracking stays off until you enable it.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v5.1) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v5.1)


## android-v3.1

• Analyze up to 10 camera or library photos together, add an optional note, and retry failed requests.
• Optional local water tracking: custom goal, glass shortcuts, reminder, progress, and a separate Water widget.
• Six clearer activity levels and customizable Breakfast, Lunch, Dinner, and Snack times.
• Complete image previews, corrected weekly-change units, configurable meal defaults, and easier Health Connect access.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v3.1) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v3.1)


## v5.0-build30

Fud AI 5.0 — Workouts, a Home redesign, and fully free.

NEW
• Workouts tab: browse an 873-exercise library with photos, primary/secondary muscle and equipment filters, search, sort, and per-exercise detail pages.
• Home redesign: speedometer calorie gauge, vertical macro bars, four nutrient cards, and a floating add button. Widgets, Lock Screen, and Apple Watch match the new design and follow your chosen nutrient cards.
• Fud AI is now fully free — the Premium subscription has been removed. Bring your own AI key (a free Gemini key takes a minute). No ads; there's an optional Tip Jar in Settings → About if you'd like to support development.
• Ask Coach by voice with the new inline recorder.
• Share any meal as a link that opens straight in Fud AI.
• Export your food diary as JSON, Markdown, or CSV from Settings.
• Reprocess a logged meal with AI: adjust its name, serving, or note and re-analyze.
• Camera + Camera now keeps both shots, stitched side by side.
• 10 new theme colors (18 total), picked inline in Settings.
• Reinstalled or got a new iPhone? Your food log, weight, and body fat now restore automatically from Apple Health.

IMPROVED
• Adaptive Goals and Energy Burn have graduated from Experimental and are on by default for new installs.
• Body fat history: review and delete individual entries, just like weight.
• Height and weight units can be set independently.
• Progress charts stay readable across dense, multi-year ranges.
• Refreshed onboarding: a quick feature tour, clearer AI and privacy notes, and your plan ready at the end.
• Meal sections show combined nutrition totals; exercise search keeps filters pinned; the keyboard dismisses as you scroll.
• General refinements and fixes.

No data migration is required. Existing logs, goals, widgets, and BYOK settings are preserved. If you had a Premium subscription, cancel it from your Apple ID subscription settings — this version no longer uses it.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v5.0-build30) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v5.0-build30)


## v5.0-build29

Fud AI 5.0 — Workouts, a Home redesign, and fully free.

NEW
• Workouts tab: browse an 873-exercise library with photos, primary/secondary muscle and equipment filters, search, sort, and per-exercise detail pages.
• Home redesign: speedometer calorie gauge, vertical macro bars, four nutrient cards, and a floating add button. Widgets, Lock Screen, and Apple Watch match the new design and follow your chosen nutrient cards.
• Fud AI is now fully free — the Premium subscription has been removed. Bring your own AI key (a free Gemini key takes a minute). No ads; there's an optional Tip Jar in Settings → About if you'd like to support development.
• Ask Coach by voice with the new inline recorder.
• Share any meal as a link that opens straight in Fud AI.
• Export your food diary as JSON, Markdown, or CSV from Settings.
• Reprocess a logged meal with AI: adjust its name, serving, or note and re-analyze.
• Camera + Camera now keeps both shots, stitched side by side.
• 10 new theme colors (18 total), picked inline in Settings.
• Reinstalled or got a new iPhone? Your food log, weight, and body fat now restore automatically from Apple Health.

IMPROVED
• Adaptive Goals and Energy Burn have graduated from Experimental and are on by default for new installs.
• Body fat history: review and delete individual entries, just like weight.
• Height and weight units can be set independently.
• Progress charts stay readable across dense, multi-year ranges.
• Refreshed onboarding: a quick feature tour, clearer AI and privacy notes, and your plan ready at the end.
• Meal sections show combined nutrition totals; exercise search keeps filters pinned; the keyboard dismisses as you scroll.
• General refinements and fixes.

No data migration is required. Existing logs, goals, widgets, and BYOK settings are preserved. If you had a Premium subscription, cancel it from your Apple ID subscription settings — this version no longer uses it.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v5.0-build29) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v5.0-build29)


## v5.0-build28

Fud AI 5.0 — Workouts, a Home redesign, and fully free.

NEW
• Workouts tab: browse an 873-exercise library with photos, primary/secondary muscle and equipment filters, search, sort, and per-exercise detail pages.
• Home redesign: speedometer calorie gauge, vertical macro bars, four nutrient cards, and a floating add button. Widgets, Lock Screen, and Apple Watch match the new design and follow your chosen nutrient cards.
• Fud AI is now fully free — the Premium subscription has been removed. Bring your own AI key (a free Gemini key takes a minute). A small banner ad keeps the app free, and there's an optional Tip Jar in Settings → About if you'd like to support development.
• Ask Coach by voice with the new inline recorder.
• Share any meal as a link that opens straight in Fud AI.
• Export your food diary as JSON, Markdown, or CSV from Settings.
• Reprocess a logged meal with AI: adjust its name, serving, or note and re-analyze.
• Camera + Camera now keeps both shots, stitched side by side.
• 10 new theme colors (18 total), picked inline in Settings.
• Reinstalled or got a new iPhone? Your food log, weight, and body fat now restore automatically from Apple Health.

IMPROVED
• Adaptive Goals and Energy Burn have graduated from Experimental and are on by default for new installs.
• Body fat history: review and delete individual entries, just like weight.
• Height and weight units can be set independently.
• Progress charts stay readable across dense, multi-year ranges.
• Refreshed onboarding: a quick feature tour, clearer AI and privacy notes, and your plan ready at the end.
• Meal sections show combined nutrition totals; exercise search keeps filters pinned; the keyboard dismisses as you scroll.
• General refinements and fixes.

No data migration is required. Existing logs, goals, widgets, and BYOK settings are preserved. If you had a Premium subscription, cancel it from your Apple ID subscription settings — this version no longer uses it.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v5.0-build28) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v5.0-build28)


## android-v3.0.4

• New Workouts tab: 873 exercises with photos, filters, search, and detail pages.
• Home redesign: speedometer gauge, macro bars, nutrient cards, floating add button — widgets match.
• Ask Coach by voice, share meals as links, export your diary, reprocess meals with AI.
• 10 new theme colors, body-fat history, independent units.
• Reinstalled? Your food log, weight, and body fat restore from Health Connect.
• Adaptive Goals and Energy Burn on by default.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v3.0.4) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v3.0.4)


## android-v3.0.3

• New Workouts tab: 873 exercises with photos, filters, search, and detail pages.
• Home redesign: speedometer gauge, macro bars, nutrient cards, floating add button — widgets match.
• Ask Coach by voice, share meals as links, export your diary, reprocess meals with AI.
• 10 new theme colors, body-fat history, independent units.
• Reinstalled? Your food log, weight, and body fat restore from Health Connect.
• Adaptive Goals and Energy Burn on by default.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v3.0.3) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v3.0.3)


## android-v3.0.2

• New Workouts tab: 873 exercises with photos, filters, search, and detail pages.
• Home redesign: speedometer gauge, macro bars, nutrient cards, floating add button — widgets match.
• Ask Coach by voice, share meals as links, export your diary, reprocess meals with AI.
• 10 new theme colors, body-fat history, independent units.
• Reinstalled? Your food log, weight, and body fat restore from Health Connect.
• Adaptive Goals and Energy Burn on by default. A small banner ad keeps Fud AI free.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v3.0.2) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v3.0.2)


## v5.0

Fud AI 5.0 — Workouts, a Home redesign, and fully free.

NEW
• Workouts tab: browse an 873-exercise library with photos, primary/secondary muscle and equipment filters, search, sort, and per-exercise detail pages.
• Home redesign: speedometer calorie gauge, vertical macro bars, four nutrient cards, and a floating add button. Widgets, Lock Screen, and Apple Watch match the new design and follow your chosen nutrient cards.
• Fud AI is now fully free — the Premium subscription has been removed. Bring your own AI key (a free Gemini key takes a minute). A small banner ad keeps the app free, and there's an optional Tip Jar in Settings → About if you'd like to support development.
• Ask Coach by voice with the new inline recorder.
• Share any meal as a link that opens straight in Fud AI — on iPhone or Android.
• Export your food diary as JSON, Markdown, or CSV from Settings.
• Reprocess a logged meal with AI: adjust its name, serving, or note and re-analyze.
• Camera + Camera now keeps both shots, stitched side by side.
• 10 new theme colors (18 total), picked inline in Settings.
• Reinstalled or got a new iPhone? Your food log, weight, and body fat now restore automatically from Apple Health.

IMPROVED
• Adaptive Goals and Energy Burn have graduated from Experimental and are on by default for new installs.
• Body fat history: review and delete individual entries, just like weight.
• Height and weight units can be set independently.
• Progress charts stay readable across dense, multi-year ranges.
• Refreshed onboarding: a quick feature tour, clearer AI and privacy notes, and your plan ready at the end.
• Meal sections show combined nutrition totals; exercise search keeps filters pinned; the keyboard dismisses as you scroll.
• General refinements and fixes.

No data migration is required. Existing logs, goals, widgets, and BYOK settings are preserved. If you had a Premium subscription, cancel it from your Apple ID subscription settings — this version no longer uses it.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v5.0) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v5.0)


## android-v3.0.1

• New Workouts tab: 873 exercises with photos, filters, search, and detail pages.
• Home redesign: speedometer gauge, macro bars, nutrient cards, floating add button — widgets match.
• Ask Coach by voice, share meals as links, export your diary, reprocess meals with AI.
• 10 new theme colors, body-fat history, independent units.
• Reinstalled? Your food log, weight, and body fat restore from Health Connect.
• Adaptive Goals and Energy Burn on by default. A small banner ad keeps Fud AI free.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v3.0.1) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v3.0.1)


## android-v3.0

• New Workouts tab: 873 exercises with photos, filters, search, and detail pages.
• Home redesign: speedometer gauge, macro bars, nutrient cards, floating add button — widgets match.
• Ask Coach by voice, share meals as links, export your diary, reprocess meals with AI.
• 10 new theme colors, body-fat history, independent units.
• Reinstalled? Your food log, weight, and body fat restore from Health Connect.
• Adaptive Goals and Energy Burn on by default. A small banner ad keeps Fud AI free.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v3.0) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v3.0)


## v4.4-build25

Fud AI 4.4 — Smarter, AI-powered goals.

NEW
• Recalculate Goals now uses AI. It sets your daily calories and macros from your profile — and as you keep logging, refines them from your real intake and weight trend (a true "hit and trial" estimate of your maintenance). Works with Fud AI Premium or your own provider key, and falls back to the standard formula when AI isn't available.
• Recalculate also refreshes your optional nutrient targets — fiber, sugar, sodium, and more.
• Onboarding now sets up your AI up front (Premium, or bring your own provider, model, and key) and builds your starting plan with AI.
• Lock any calculated calorie or macro target so Recalculate and Adaptive keep it fixed — reset to auto-balance anytime.
• New optional body measurements (waist, hips, neck, and more) in Settings → Personal Info feed Recalculate Goals and the Coach.

IMPROVED
• Energy Burn Goals is now part of Adaptive Goals — one simpler toggle. When Apple Health is connected, your weekly auto-correction also factors the calories you actually burned.
• Swipe left or right on the calorie area of Home to move between days; the week strip follows along.
• Coach replies now render formatted text — headings, bold, and bullet lists — so guidance is easier to read.
• Weight goals read clearer: Lose / Cutting, Maintain / Recomp, and Gain / Bulking.
• Get notified when a new version is available, with an App Updates toggle in Notifications.
• Food log times now follow your phone's 12- or 24-hour clock.
• General refinements and fixes.

No data migration is required. Existing logs, goals, widgets, Premium, and BYOK settings are preserved.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v4.4-build25) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v4.4-build25)


## android-v2.3.0

• Recalculate Goals is now AI-powered — it sets your calories and macros from your profile and refines them from your logged intake and weight trend. Falls back to the standard formula offline.
• Onboarding now sets up your AI provider and key, then builds your starting plan with AI.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v2.3.0) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v2.3.0)


## android-v2.2.2

• Text food entry keeps the keyboard open while examples rotate.
• Native Android voice now falls back when on-device language support is missing. Try Groq (Whisper) or Deepgram for more consistent transcription.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v2.2.2) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v2.2.2)


## v4.3-build24

Fud AI 4.3 — Apple Intelligence fallback and Polish localization fixes.

NEW
• Text, voice-transcribed, and Siri food logging now try the active AI access path first: Premium Gemini, or your BYOK provider plus configured fallback.
• On supported iPhones, Apple Intelligence can run as a final on-device fallback when those provider attempts fail.
• Apple Intelligence fallback keeps the existing serving-unit review behavior and skips unsupported scripts.
• Photo scans, nutrition label scans, and Coach continue using the configured AI access path.
• Polish now covers dynamic nutrient names, meal types, Settings labels, and locale-aware date/time display.
• Polish "Log" wording has been corrected to "Dodaj" / "Dodaj wagę" where appropriate.

No data migration is required. Existing logs, goals, widgets, Premium, and BYOK settings are preserved.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v4.3-build24) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v4.3-build24)


## android-v2.2.1

• Review Food keeps the Log button visible on narrow Android screens.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v2.2.1) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v2.2.1)


## v4.1-build21

Fud AI 4.1 — clearer widgets and Experimental goal tools.

NEW
• Review Food now has a Nutrition lock: unlock to correct calories, macros, and detailed nutrients before logging, then lock again so serving changes scale from those edits.
• Review Food now has a What if? check that previews macro impact and can ask AI for a practical suggestion before logging.
• Siri Shortcuts on iOS can log food, read today's calories, and log weight. Phrase examples are now in Settings → Siri Phrases.
• Energy Burn Goals and Adaptive Goals are now clearly marked Experimental in Settings.
• Adaptive Goals can make a small weekly calorie correction from your weight trend while keeping pinned macros intact.
• Activity Level now shows protein targets in g/kg body weight, or an equivalent lean-mass multiplier when body fat is set.
• Lock Screen rectangular widgets now show current / goal values in clean metric rows.
• Lock Screen circular widgets now use larger value-first previews for faster reading.
• Lock Screen calories, carbs, and fiber now use distinct icons instead of repeated leaves.
• The calorie rectangular widget shows calories plus all three selected Home nutrients.
• The iOS Home Screen widget gallery keeps the small Fud AI Protein widget while removing its duplicate medium Home widget.
• The separate nutrient Lock Screen widget no longer offers a duplicate rectangular option.
• iOS AI access is BYOK-only again; legacy hosted AI access has been removed.

No data migration is required. Existing logs, goals, widgets, and BYOK settings are preserved.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v4.1-build21) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v4.1-build21)


## android-v2.2

• Energy Burn Goals auto-refresh once per day on open.
• Uses recent completed Health Connect burn data from 14 days.
• Adaptive Goals (Experimental) can add a weekly trend correction.
• Activity Level shows protein g/kg; body-fat entries switch it to lean-mass equivalent.
• Nutrition lock lets you edit calories/macros before logging.
• What if? in Review Food previews macro impact and AI suggestion before logging.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v2.2) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v2.2)


## v4.0-build16

Fud AI 4.0 — Apple Watch, faster sharing, and clearer nutrition totals.

NEW
• Added Apple Watch app and complications for calories and macros at a glance.
• Added iOS Share Extension support so food photos can be sent into Fud AI from Photos and other apps.
• Added optional Apple Health energy-burn goals in Goal Settings.
• Macro and nutrient totals now keep decimal precision across logs, Home, widgets, and View More.
• Weight and body-fat progress now show average and net change summaries.
• Added Gemini 3.5 Flash and a default grams setting with an in-app explanation.

Macros remain editable after energy-burn goal estimates, BYOK mode remains available, and existing logged data is preserved on update.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v4.0-build16) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v4.0-build16)


## android-v2.1.0

• Health Connect can estimate calorie goals from energy burn; macros stay editable.
• Decimal macro grams are preserved in logs, Home, nutrition details, and widgets.
• Progress shows current, goal, net change, and average for weight/body fat.
• Quantity fields support comma decimals, clearer cursor/clear behavior, and tap-out keyboard dismiss.
• Removed unused nutrition-read permission; future-day logging no longer crashes with Health Connect.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v2.1.0) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v2.1.0)


## v3.6-build15

Fud AI 3.5 — faster packaged-food logging and cleaner Plus access.

NEW
• Added barcode logging for packaged foods using Open Food Facts.
• Added a weekly Fud AI Plus plan alongside monthly and yearly.
• Fud AI Plus voice now uses Deepgram through the secure proxy.
• Added a 60-second cap for Plus voice recordings.
• Added a one-time update popup for barcode + Plus changes.
• Added direct App Store subscription management.
• Added image attachments in Coach chat.

BYOK mode remains available, and existing calorie/macro goal calculations are unchanged.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v3.6-build15) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v3.6-build15)


## android-v2.0.0

• Barcode logging for packaged foods with Open Food Facts.
• Copy meals from another date.
• Edit a food's logged date and time.
• Attach camera or photo-library images in Coach.
• Gemini Flash Lite moved to the GA model.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v2.0.0) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v2.0.0)


## v3.5-build13

Fud AI 3.5 — faster packaged-food logging and cleaner Plus access.

NEW
• Added barcode logging for packaged foods using Open Food Facts.
• Added a weekly Fud AI Plus plan alongside monthly and yearly.
• Fud AI Plus voice now uses Deepgram through the secure proxy.
• Added a 60-second cap for Plus voice recordings.
• Added a one-time update popup for barcode + Plus changes.
• Added direct App Store subscription management.
• Added image attachments in Coach chat.

BYOK mode remains available, and existing calorie/macro goal calculations are unchanged.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v3.5-build13) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v3.5-build13)


## android-v1.2

• Barcode logging for packaged foods with Open Food Facts.
• Copy meals from another date.
• Edit a food's logged date and time.
• Attach camera or photo-library images in Coach.
• Gemini Flash Lite moved to the GA model.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v1.2) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v1.2)


## v3.4.1-build12

Fud AI 3.4.1 — more ways to log and track.

NEW
• Added From Photos + Note, so existing meal photos can include extra context before AI analysis.
• Added customizable Home nutrient cards beyond protein, carbs, and fat.
• Added optional nutrient goals for fiber, sugar, saturated fat, cholesterol, sodium, and potassium.
• Added AI estimation for those optional nutrient goals based on your profile.
• Added Ko-fi support link in About.

These goals are separate from the calorie, protein, carb, and fat calculator, so macro recalculation stays unchanged.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v3.4.1-build12) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v3.4.1-build12)


## android-v1.1.1

• Add notes to photo-library meals.
• Customize Home nutrient cards and set optional nutrient goals.
• AI can estimate fiber, sugar, sodium, potassium, and other goals.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v1.1.1) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v1.1.1)


## v3.4.0-build11

Fud AI 3.4.0 — Fud AI Plus.

NEW
• Added optional Fud AI Plus for no-key food scans, voice logging, and Coach.
• Bring Your Own Key remains available as the free default mode.
• Added daily Plus usage limits in Settings.
• Added speech language selection for Plus voice logging.

Also includes theme colors with matching app icons, Instagram in About, smarter serving units like slices/pieces/ml, optional food log sorting, smoother quantity editing, update checks, and richer Coach food context.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v3.4.0-build11) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v3.4.0-build11)


## android-v1.1.0

• New food log sort option for latest meal order.
• Easier serving unit edits, Gemini speech-to-text, and GPT-5/OpenAI fixes.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v1.1.0) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v1.1.0)


## android-v1.0.10

• Theme color launcher switching is more reliable after changing colors.
• Cold start splash better matches the selected launcher color.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v1.0.10) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v1.0.10)


## v3.3.2-build10

Fud AI 3.3.2 — personalization polish.

NEW
• Added theme color selection in Settings.
• The home screen app icon now changes to match your selected theme color.

Also includes recent improvements: Instagram link in About, per-provider speech language selection, smoother quantity editing with Done keyboard controls, About update checks, and richer Coach food context.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v3.3.2-build10) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v3.3.2-build10)


## android-v1.0.9

• New Theme Color setting: pick pink/red, red, orange, green, mint, teal, blue, or purple.
• Android launcher icon now follows your selected theme color.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v1.0.9) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v1.0.9)


## v3.3.1-build9

Fud AI 3.3.1 — small About and contact polish.

NEW
• Added a Follow on Instagram link in About.
• Updated contact links so users can find Fud AI updates more easily.

Also includes the v3.3 improvements: per-provider speech language selection, smoother quantity editing with Done keyboard controls, About update checks, and richer Coach food context.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v3.3.1-build9) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v3.3.1-build9)


## android-v1.0.8

• About now includes Follow on Instagram for Fud AI updates and support.
• Keeps the v1.0.7 improvements: STT language controls, richer Coach context, update badge, and keyboard/nav polish.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v1.0.8) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v1.0.8)


## v3.3-build8

Fud AI 3.3 — better voice language control, smoother food edits, and in-app update checking.

NEW
• Speech-to-text language selection — each STT provider now has its own language setting. Native iOS defaults to Use iPhone Language; AI providers keep Provider Auto unless a specific language is selected.
• Provider-specific voice hints — OpenAI Whisper, Groq Whisper, Deepgram, and AssemblyAI receive the selected language where their API supports it, helping non-English meal dictation land closer to what you said.
• About update check — About now shows your installed version, checks the App Store version, shows a dot when an update is available, and opens the App Store update page from the app.

Polish
• Faster quantity correction in Review Food — the cursor starts at the end of the amount, the clear button keeps the field focused, and the numeric keyboard gets a Done button.
• The Edit Food screen gets the same quantity keyboard polish as Review Food.
• Tapping outside the food quantity field dismisses the keyboard without closing the food card.

Bug fixes
• Reduces accidental card dismissals while correcting serving size or quantity.
• Coach gets richer food context for common meal questions.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v3.3-build8) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v3.3-build8)


## android-v1.0.7

• Pick a speech language per STT provider: Provider Auto, Use Device Language, or a fixed language.
• Coach now has today/timezone plus richer meal details for better answers.
• About checks Play Store updates and shows a tab dot when one is available.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v1.0.7) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v1.0.7)


## v3.2

Fud AI 3.2 — body fat tracking, Coach reaches your full history, and smart daily reminders.

NEW
• Body fat tracking — log readings over time, set a goal %, see your composition trend on the Progress chart alongside weight. Optional: only shown if you opt in during onboarding or set a value in Settings → Profile.
• Apple Health body fat sync — readings flow both ways with Apple Health. Smart-scale data (Withings, Renpho, Eufy, etc.) auto-imports into Fud AI. First time you enable HK sync, years of historical scale data backfills into the chart.
• Unified Weight / Body Fat chart — segmented toggle on the Progress card lets you flip between metrics. Swipe horizontally on the chart to switch.
• Coach gets your full history — instead of seeing only the last 10 weights or 14 days of food, Coach can now fetch any date range on demand. Ask "what was my weight in March?" or "show me my body fat trend over the last 6 months" and it pulls exactly what it needs.
• Use Body Fat for BMR toggle — non-destructive escape hatch in Settings → Profile. When your body fat reading is stale, flip off to fall back to Mifflin-St Jeor without losing the value.
• Log Weight + Log Body Fat reminders — two new smart daily nudges (Settings → Notifications). Skip firing on days you've already logged. Body fat default off (most people don't measure daily).
• Search saved meals — search bar in the Saved Meals sheet filters Recents / Frequent / Favorites separately.
• Decimal weight pickers — pick 72.4 kg or 158.3 lbs without typing in onboarding's Height & Weight + Goal Weight steps.

Polish
• Onboarding loader is now a single brand-pink gradient (was pink → blue).
• Restacked Onboarding Height & Weight imperial layout so the lbs wheel stops collapsing on narrow columns.
• OpenRouter now defaults to a free vision model so you can test the integration without loading credits.

Bug fixes
• Favorites no longer lose their image when the source food log entry is deleted.
• Gender no longer flips to "Other" for users without a HealthKit biological sex value.
• Photo + text analysis is more reliable — better tolerance for AI responses with prose or markdown around the JSON, fewer "Could not understand the AI response" errors.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v3.2) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v3.2)


## v3.2-build7

Fud AI 3.2 — body fat tracking, Coach reaches your full history, and smart daily reminders.

NEW
• Body fat tracking — log readings over time, set a goal %, see your composition trend on the Progress chart alongside weight. Optional: only shown if you opt in during onboarding or set a value in Settings → Profile.
• Apple Health body fat sync — readings flow both ways with Apple Health. Smart-scale data (Withings, Renpho, Eufy, etc.) auto-imports into Fud AI. First time you enable HK sync, years of historical scale data backfills into the chart.
• Unified Weight / Body Fat chart — segmented toggle on the Progress card lets you flip between metrics. Swipe horizontally on the chart to switch.
• Coach gets your full history — instead of seeing only the last 10 weights or 14 days of food, Coach can now fetch any date range on demand. Ask "what was my weight in March?" or "show me my body fat trend over the last 6 months" and it pulls exactly what it needs.
• Use Body Fat for BMR toggle — non-destructive escape hatch in Settings → Profile. When your body fat reading is stale, flip off to fall back to Mifflin-St Jeor without losing the value.
• Log Weight + Log Body Fat reminders — two new smart daily nudges (Settings → Notifications). Skip firing on days you've already logged. Body fat default off (most people don't measure daily).
• Search saved meals — search bar in the Saved Meals sheet filters Recents / Frequent / Favorites separately.
• Decimal weight pickers — pick 72.4 kg or 158.3 lbs without typing in onboarding's Height & Weight + Goal Weight steps.
• Custom AI Instructions — optional text box in Settings → AI Provider. Anything you put there (region, dietary preferences, athletic goals, brand preferences) is sent with every AI request, so you don't have to repeat context for every meal.
• Fallback AI Provider — opt-in toggle in Settings → AI Provider. If your primary provider fails (overload, rate limit, network error), the app auto-retries with a second provider you configure. Pair a paid model as primary with a free model as fallback for cheap reliability.
• Calculation Methods — every formula behind your calorie target, BMR, TDEE, and macro split is now documented in-app with peer-reviewed citations (Mifflin-St Jeor, Katch-McArdle, FAO/WHO/UNU activity multipliers, Hall 2011 energy balance, Morton 2018 protein meta-analysis). Reachable from the Plan onboarding step or Settings → Goals & Nutrition.
• AI Analysis Notice — clear in-app prompt before any food photo, voice transcript, or text description is sent to your selected AI provider. Names the provider, lists what's sent, and gives an explicit Allow / Not Now choice.

Polish
• Onboarding loader is now a single brand-pink gradient (was pink → blue).
• Restacked Onboarding Height & Weight imperial layout so the lbs wheel stops collapsing on narrow columns.
• OpenRouter now defaults to a free vision model so you can test the integration without loading credits.

Bug fixes
• Favorites no longer lose their image when the source food log entry is deleted.
• Gender no longer flips to "Other" for users without a HealthKit biological sex value.
• Photo + text analysis is more reliable — better tolerance for AI responses with prose or markdown around the JSON, fewer "Could not understand the AI response" errors.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v3.2-build7) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v3.2-build7)


## v3.2-build6

Fud AI 3.2 — body fat tracking, Coach reaches your full history, and smart daily reminders.

NEW
• Body fat tracking — log readings over time, set a goal %, see your composition trend on the Progress chart alongside weight. Optional: only shown if you opt in during onboarding or set a value in Settings → Profile.
• Apple Health body fat sync — readings flow both ways with Apple Health. Smart-scale data (Withings, Renpho, Eufy, etc.) auto-imports into Fud AI. First time you enable HK sync, years of historical scale data backfills into the chart.
• Unified Weight / Body Fat chart — segmented toggle on the Progress card lets you flip between metrics. Swipe horizontally on the chart to switch.
• Coach gets your full history — instead of seeing only the last 10 weights or 14 days of food, Coach can now fetch any date range on demand. Ask "what was my weight in March?" or "show me my body fat trend over the last 6 months" and it pulls exactly what it needs.
• Use Body Fat for BMR toggle — non-destructive escape hatch in Settings → Profile. When your body fat reading is stale, flip off to fall back to Mifflin-St Jeor without losing the value.
• Log Weight + Log Body Fat reminders — two new smart daily nudges (Settings → Notifications). Skip firing on days you've already logged. Body fat default off (most people don't measure daily).
• Search saved meals — search bar in the Saved Meals sheet filters Recents / Frequent / Favorites separately.
• Decimal weight pickers — pick 72.4 kg or 158.3 lbs without typing in onboarding's Height & Weight + Goal Weight steps.
• Custom AI Instructions — optional text box in Settings → AI Provider. Anything you put there (region, dietary preferences, athletic goals, brand preferences) is sent with every AI request, so you don't have to repeat context for every meal.
• Fallback AI Provider — opt-in toggle in Settings → AI Provider. If your primary provider fails (overload, rate limit, network error), the app auto-retries with a second provider you configure. Pair a paid model as primary with a free model as fallback for cheap reliability.
• Calculation Methods — every formula behind your calorie target, BMR, TDEE, and macro split is now documented in-app with peer-reviewed citations (Mifflin-St Jeor, Katch-McArdle, FAO/WHO/UNU activity multipliers, Hall 2011 energy balance, Morton 2018 protein meta-analysis). Reachable from the Plan onboarding step or Settings → Goals & Nutrition.
• AI Analysis Notice — clear in-app prompt before any food photo, voice transcript, or text description is sent to your selected AI provider. Names the provider, lists what's sent, and gives an explicit Allow / Not Now choice.

Polish
• Onboarding loader is now a single brand-pink gradient (was pink → blue).
• Restacked Onboarding Height & Weight imperial layout so the lbs wheel stops collapsing on narrow columns.
• OpenRouter now defaults to a free vision model so you can test the integration without loading credits.

Bug fixes
• Favorites no longer lose their image when the source food log entry is deleted.
• Gender no longer flips to "Other" for users without a HealthKit biological sex value.
• Photo + text analysis is more reliable — better tolerance for AI responses with prose or markdown around the JSON, fewer "Could not understand the AI response" errors.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v3.2-build6) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v3.2-build6)


## v3.2-build5

Fud AI 3.2 — body fat tracking, Coach reaches your full history, and smart daily reminders.

NEW
• Body fat tracking — log readings over time, set a goal %, see your composition trend on the Progress chart alongside weight. Optional: only shown if you opt in during onboarding or set a value in Settings → Profile.
• Apple Health body fat sync — readings flow both ways with Apple Health. Smart-scale data (Withings, Renpho, Eufy, etc.) auto-imports into Fud AI. First time you enable HK sync, years of historical scale data backfills into the chart.
• Unified Weight / Body Fat chart — segmented toggle on the Progress card lets you flip between metrics. Swipe horizontally on the chart to switch.
• Coach gets your full history — instead of seeing only the last 10 weights or 14 days of food, Coach can now fetch any date range on demand. Ask "what was my weight in March?" or "show me my body fat trend over the last 6 months" and it pulls exactly what it needs.
• Use Body Fat for BMR toggle — non-destructive escape hatch in Settings → Profile. When your body fat reading is stale, flip off to fall back to Mifflin-St Jeor without losing the value.
• Log Weight + Log Body Fat reminders — two new smart daily nudges (Settings → Notifications). Skip firing on days you've already logged. Body fat default off (most people don't measure daily).
• Search saved meals — search bar in the Saved Meals sheet filters Recents / Frequent / Favorites separately.
• Decimal weight pickers — pick 72.4 kg or 158.3 lbs without typing in onboarding's Height & Weight + Goal Weight steps.
• Custom AI Instructions — optional text box in Settings → AI Provider. Anything you put there (region, dietary preferences, athletic goals, brand preferences) is sent with every AI request, so you don't have to repeat context for every meal.
• Fallback AI Provider — opt-in toggle in Settings → AI Provider. If your primary provider fails (overload, rate limit, network error), the app auto-retries with a second provider you configure. Pair a paid model as primary with a free model as fallback for cheap reliability.

Polish
• Onboarding loader is now a single brand-pink gradient (was pink → blue).
• Restacked Onboarding Height & Weight imperial layout so the lbs wheel stops collapsing on narrow columns.
• OpenRouter now defaults to a free vision model so you can test the integration without loading credits.

Bug fixes
• Favorites no longer lose their image when the source food log entry is deleted.
• Gender no longer flips to "Other" for users without a HealthKit biological sex value.
• Photo + text analysis is more reliable — better tolerance for AI responses with prose or markdown around the JSON, fewer "Could not understand the AI response" errors.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v3.2-build5) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v3.2-build5)


## android-v1.0.6

• OpenRouter now defaults to a free vision model so you can test the integration without loading credits.
• Fewer "Could not understand the AI response" errors — better tolerance for AI responses with prose or markdown around the JSON.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v1.0.6) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v1.0.6)


## android-v1.0.5

Made the free OpenRouter model the default preset and improved parsing of AI responses containing prose or Markdown around JSON. This reduces failed food analysis on supported providers.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v1.0.5) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v1.0.5)


## android-v1.0.4

Added body-fat tracking, Coach tool calling, smarter reminders and saved-meal search. Body-fat charts now include grid and axis labels.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v1.0.4) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v1.0.4)


## android-v1.0.3

Added a daily weight-log reminder and decimal weight pickers for onboarding and weight logging.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v1.0.3) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v1.0.3)


## v3.1

Fud AI 3.1 — manual entry, a dedicated Protein widget, and Gemini 3.

NEW
• Manual Entry — type a meal directly when you don't need AI: name, calories, protein, carbs, fat. Tag it Breakfast / Lunch / Dinner / Snack / Other from the same picker the AI flow uses. Defaults to the meal type for the time of day.
• Protein widget — track protein progress on its own. 5 sizes (Small, Medium, Circular, Rectangular, Inline) — same families as the Calorie widget. Add both for at-a-glance daily protein + calories without opening the app.
• Gemini 3 models — Gemini 3.1 Flash Lite, Gemini 3.1 Pro, and Gemini 3 Flash now available in the AI Provider picker. Pick the one that matches your speed/quality preference.

Polish
• Active tab in the bottom tab bar now tints pink to match the brand.
• Manual Entry's meal type picker matches the AI review sheet's style for a consistent feel.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v3.1) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v3.1)


## android-v1.0.2

Fixed the Home add-food button being invisible in light mode.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v1.0.2) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v1.0.2)


## android-v1.0.1

Replaced exact-alarm reminders with inexact reminders and removed the exact-alarm permissions. Reminder delivery may occur a few minutes after the chosen time.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v1.0.1) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v1.0.1)


## android-v1.0.0

Initial Android release: photo, text and voice food logging, a nutrition coach, saved meals, local tracking and configurable AI providers.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/android-v1.0.0) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/android-v1.0.0)


## v3.0

Security: removed the unused legacy authentication manager and moved Gemini API
credentials from URL query parameters to request headers. This addresses the
cleartext storage/transmission issues detected in April 2026.
[Fix details](https://github.com/apoorvdarshan/fud-ai/commit/c0d6c750a).

Fud AI 3.0 — your AI nutrition coach, now in 15 languages.

NEW
• Coach tab — multi-turn AI chat that sees your profile, weight trend, and food log. Ask "expected weight in 30 days?", "how's my protein this week?", "what should I eat tonight?" — it answers in plain English.
• Saved Meals — log a past meal in one tap. Recents, Frequent, and Favorites, with drag-to-reorder and swipe-to-delete.
• Home Screen + Lock Screen widgets — 5 sizes (Small, Medium, Circular, Rectangular, Inline). Update the moment you log a meal — no need to open the app.
• Camera + Note — add a short description to a food photo for sharper AI accuracy.
• Share the App — send Fud AI to a friend in one tap, with a personalized message.
• 15 languages — auto-selected by your iPhone's language setting.

AI + Voice
• 5 new AI providers: Hugging Face, Fireworks AI, DeepInfra, Mistral (Pixtral), and a Custom OpenAI-compatible endpoint. 13 providers total.
• 5 speech-to-text engines: Native iOS, OpenAI Whisper, Groq, Deepgram, AssemblyAI.
• Anthropic refreshed — Claude Sonnet 4.6 default, Opus 4.7, Haiku 4.5.
• Transient provider overloads (503/429/529) retry automatically with exponential backoff — short spikes resolve invisibly.

Apple Health
• Now writes macros AND 9 micronutrients per logged meal (fiber, sugar, saturated fat, cholesterol, sodium, potassium, and more).
• External weight samples (Apple Watch, scales, Health app) auto-import in the background.
• Your edits and deletes sync back — no orphan samples.

Goals & Progress
• Recalculate Goals button — snap back to formula defaults anytime.
• Per-macro pin / auto-balance — lock what you care about, let the rest balance.
• Protein targets aligned with ISSN 2017 research, with a +0.2 g/kg bump during cutting.
• Compact weight history with full-screen detail view.

Polish
• Fixed a silent save failure that could lose newly logged meals on certain accounts.
• Picker sheets open at your current value — no more flash-to-default.
• Onboarding now includes a friendly AI-provider setup step.
• Delete All Data is local-only — your Apple Health data is yours and never touched.
• Tons of UI polish across Home, Progress, Coach, and Saved Meals.

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v3.0) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v3.0)


## v2.0

Fud AI is now free, open source, and privacy-first.

- Bring your own AI — supports Gemini, OpenAI, Claude, xAI Grok, Groq, OpenRouter, Together AI, and Ollama
- API keys stored securely in iOS Keychain
- No account required — no sign-in, no cloud sync
- All data stays on your device
- Voice input — speak your meals hands-free
- Scrollable week calendar — swipe to browse past weeks
- Configurable week start day (Sunday or Monday)
- Progress charts expanded: 1W, 1M, 3M, 6M, 1Y, All Time
- Now supports iOS 17.6+

[Release](https://github.com/apoorvdarshan/fud-ai/releases/tag/v2.0) · [Tagged source](https://github.com/apoorvdarshan/fud-ai/tree/v2.0)
