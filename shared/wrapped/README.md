# Fud AI Wrapped 2026

A year-in-review that opens by itself when the app opens, story style (as Spotify Wrapped, Instagram and
Snapchat year recaps, Duolingo's Year in Review do it): full screen, one card at a time, bold type, moving
gradients, numbers that count up, and a summary card at the end. Built from the person's own diary, on the
phone; nothing leaves the device unless they save or share a card. iOS and Android show the same cards from the
same rules below.

## When it shows

- Season: 2026-12-01 through 2027-01-31, local time. Year counted: 2026-01-01 00:00 to the moment it is
  opened (or 2026-12-31 23:59:59, whichever is earlier), local time.
- Only for someone who has finished onboarding and has at least 7 distinct days with food logged in 2026.
- Opens by itself on app launch, once: it comes before every other launch introduction (one pop-up chain per
  launch), and not while the voice assistant or a shortcut launch has the screen. Marked done
  (`wrapped.2026.completed` / the Android equivalent) only when Close is tapped on the last card, so a killed
  app shows it again next launch.
- It can be opened again any time in the season from a banner at the top of Progress › Progress
  ("Your 2026 Wrapped", mascot, gradient), which disappears after the season.

## How it behaves

- Full screen, cannot be dismissed: no swipe-down, no close button, Android back goes to the previous card
  (and does nothing on the first). The only way out is **Close** on the last (summary) card.
- Previous and Next: tap the right third / left third of the card, swipe left/right, and visible
  Previous / Next buttons at the bottom. Previous works on every card after the first.
- Segmented progress bars across the top (one per card, filled up to the current one), like stories. No
  auto-advance timer (people read at their own pace).
- Every card has **Save** (saves that card as a 1080x1920 image to Photos / the gallery: iOS add-only photo
  permission, Android MediaStore, no extra permission on API 29+) and **Share** (system share sheet with the
  image). The saved image is the card itself without the buttons and progress bars, with a small
  "Fud AI Wrapped 2026 · fud-ai.app" footer.
- Animation: each card has its own animated gradient / shapes, its headline number counts up, lines come in
  staggered, the mascot (existing app art) bounces in on the intro and summary, confetti on the summary.
  Light haptic on card change (iOS). With Reduce Motion / animations off: no movement, values shown at once.
- Dark, vivid, high contrast, large rounded type. Each card has a distinct colour pair from the app's palette.

## The cards

A card whose data is missing is skipped (marked "if" below). The order is fixed.

1. **Intro**: "Your 2026 on Fud AI", the mascot, "Let's look back at your year".
2. **Days logged**: number of distinct days with at least one food entry; "and N meals" (food entries).
   Line: "That's P% of the days so far this year." (P = days / days elapsed in 2026, rounded).
3. **Energy**: total calories logged, in the user's energy unit (kcal or kJ). Fun line: "About N pizzas' worth"
   where one pizza = 2,000 kcal, rounded to whole pizzas (at least 1).
4. **Top foods**: the 5 most logged foods. Key: name trimmed and lowercased; shown with the most recent
   spelling; ties broken by most recent log. Each with "×N". Needs at least 3 distinct foods (if).
5. **Your rhythm**: favourite meal (meal type with most entries; Other/snack names as the app shows them) and the
   most common hour of the first log of the day (mode of each day's first entry hour, ties: earlier hour),
   shown as a time ("Your day usually starts at 8 AM"). Badge: before 9:00 "Early bird", 9:00 to 11:59 "On
   time", from 12:00 "Late starter".
6. **Protein**: total protein (g, whole number) and the best day (date and grams). Line "Your average day:
   N g".
7. **Streak**: longest run of consecutive days with food logged in 2026 (and its date range). Needs ≥ 2 (if).
8. **Busiest month**: month with the most food entries (ties: later month), and busiest weekday (most entries,
   ties: earlier weekday Mon..Sun).
9. **Water** (if water tracking is on and there is water logged in 2026): total litres (one decimal; fl oz
   / cups when the user's water unit is imperial, follow the app's water unit) and days the daily goal was
   reached.
10. **Weight** (if at least 2 weigh-ins in 2026): first and last weigh-in of the year and the change, in the
    user's weight unit. Wording is never negative: towards the goal "You moved X towards your goal";
    otherwise "N weigh-ins logged this year. Every one counts." (no number shown going the wrong way).
11. **Workouts** (if at least 1 in-app workout session or imported workout in 2026): sessions and total minutes.
12. **Your food personality**: the first rule that matches:
    - "The Streak Master": longest streak ≥ 30.
    - "The Protein Pro": average protein per logged day ≥ the user's protein goal.
    - "The Hydration Hero": water goal reached on ≥ 50% of days with water logged.
    - "The Early Bird": first-log hour badge is Early bird.
    - "The Explorer": ≥ 100 distinct foods.
    - otherwise "The Curious Foodie".
    Each with one cheerful sentence.
13. **Summary**: one card with the year: days logged, meals, energy, top food, longest streak, personality,
    plus the mascot and confetti. Save / Share, and **Close**.

All numbers use the person's locale formatting. All texts in the app's 19 languages (new per-feature string
catalogs, as the app already does), with plurals.

## After Wrapped: four short pop-ups, one after another

Shown right after Close on the summary card (only after the automatic first showing, not when reopened from
the banner), each in the same visual style as Wrapped but simpler, each with its own button to go on, and
"Not now" except where noted:

1. **Follow Fud AI**: X, Instagram, Discord (existing FudAILinks / about links), with the handles. Button
   "Continue".
2. **Support Fud AI**: the existing tip jar (donation IAPs) with its real localized prices.
3. **Plus and Pro**: the paid plans' benefits and a button to the existing paywall. Skipped when the person
   already has Plus/Pro or the plans are not purchasable (existing checks).
4. **Rate Fud AI**: "Enjoying Fud AI?" with Rate (iOS: system review prompt, falling back to the App Store
   review page; Android: the Play listing / in-app review if the app already has it) and Not now. No
   "do you like the app" gate and no reward.

Each of these is marked done for 2026 when the person moves past it, so it is not repeated.

## Data and privacy

Read from the app's own stores (food diary, water, weight, workouts, profile goals and units). Nothing is
sent anywhere. Saving needs only add-to-photos permission on iOS, asked when Save is first tapped.