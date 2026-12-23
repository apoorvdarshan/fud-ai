# Fud AI Wrapped 2026

A year-in-review that opens by itself when the app opens, story style (as Spotify Wrapped, Instagram and
Snapchat year recaps, Duolingo's Year in Review do it): full screen, one card at a time, bold type, moving
gradients, numbers that count up, and a summary card at the end. Built from the person's own diary, on the
phone; nothing leaves the device unless they save or share a card. iOS and Android show the same cards from the
same rules below.

## When it shows

- Season: 2026-12-01 through 2027-01-31, local time. Year counted: 2026-01-01 00:00 to the moment it is
  opened (or 2026-12-31 23:59:59, whichever is earlier), local time. All of Wrapped's dates (season, year,
  months, logged days, streaks, the notification time) are Gregorian in the person's time zone, whatever
  calendar the phone shows (Buddhist, Islamic, Japanese, Persian and so on).
- Only for someone who has finished onboarding and has at least 7 distinct days with food logged in 2026.
- Opens by itself on app launch, once: it comes before every other launch introduction (one pop-up chain per
  launch), and not while the voice assistant or a shortcut launch has the screen. Marked done
  (`wrapped.2026.completed` / the Android equivalent) only when Close is tapped on the last card of this
  automatic showing, so a killed app shows it again next launch. Closing a replay from the banner never
  marks it done.
- It can be opened again any time in the season from a banner at the top of Progress › Progress
  ("Your 2026 Wrapped", mascot, gradient), which disappears after the season.

## How it behaves

- Full screen, cannot be dismissed: no swipe-down, no close button, Android back goes to the previous card
  (and does nothing on the first). The only way out is **Close** on the last (summary) card.
- Previous and Next: a tap on the leading third of the card (the left third, or the right third in
  right-to-left languages) goes to the previous card and a tap anywhere else to the next, so "Tap to begin"
  in the middle of the intro works; swipe left/right; and visible Previous / Next buttons at the bottom.
  Previous works on every card after the first.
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

At most 8 cards, so it stays short. A card or a line whose data is missing, or whose feature the person
doesn't use, is left out: no zeros, no "you didn't log". The order is fixed.

1. **Intro**: "Your 2026 on Fud AI", the mascot, "Let's look back at your year".
2. **Your year in logs**: distinct days with at least one food entry (big number), meals logged (food
   entries), "P% of the days so far this year" (days / days elapsed in 2026, rounded), and the longest streak
   of consecutive logged days with its date range (that line only when the streak is ≥ 2).
3. **What you ate**: total energy in the user's unit (kcal or kJ) with "About N pizzas' worth" (1 pizza =
   2,000 kcal, whole pizzas, at least 1), total protein in g and the average per logged day. Energy and the
   pizzas only when energy was logged, protein only when protein was logged; the card is left out when
   neither was (the poster follows the same rules).
4. **Top foods**: the 5 most logged foods. Key: name trimmed and lowercased; shown with the most recent
   spelling; ties broken by most recent log. Each with "×N". Card only with at least 3 distinct foods.
5. **Your rhythm**: favourite meal (meal type with most entries), usual start of the day (mode of each day's
   first entry hour, ties: earlier hour) with a badge (before 9:00 "Early bird", 9:00 to 11:59 "On time",
   from 12:00 "Late starter"), and busiest month (most entries, ties: later month).
6. **Beyond food**: only the parts the person actually uses, each a small tile:
   - Water: only when water tracking is on now AND water was logged in 2026: total (the app's water unit) and
     days the daily goal was reached.
   - Weight: only with at least 2 weigh-ins above 0 kg in 2026: change towards the goal ("You moved X towards your
     goal", X = the difference between the first and last weigh-in) when it went that way, otherwise just
     "N weigh-ins logged" (never a number going the wrong way). Towards the goal means: with a goal weight
     at least 0.05 kg from the first weigh-in, the last weigh-in is at least 0.05 kg closer to it than the
     first (so overshooting and ending farther away doesn't count); otherwise a lose goal needs a drop of at
     least 0.05 kg, a gain goal a rise of at least 0.05 kg, and a maintain goal never counts.
   - Workouts: only with at least 1 in-app session or imported workout in 2026 (counted by its diary day):
     sessions and total minutes.
   The whole card is skipped when none of the three applies.
7. **Your food personality**: the first rule that matches (a rule needing a feature the person doesn't use is
   skipped):
    - "The Streak Master": longest streak ≥ 30.
    - "The Protein Pro": average protein per logged day ≥ the user's protein goal.
    - "The Hydration Hero": water tracking on and water goal reached on ≥ 50% of days with water logged.
    - "The Early Bird": rhythm badge is Early bird.
    - "The Explorer": ≥ 100 distinct foods.
    - otherwise "The Curious Foodie".
    Each with one cheerful sentence.
8. **Your 2026, all in one (the share card)**: the last card, after all the others and before the
   follow-up pop-ups. A poster built to be shared, holding as much of the year as fits beautifully: days
   logged, meals, longest streak (if ≥ 2), energy with pizzas, protein total, top 3 foods, favourite meal,
   start-of-day badge, busiest month, the Beyond-food tiles the person uses (water / weight / workouts, same
   rules as card 6), and the personality as the headline; mascot and confetti, "Fud AI Wrapped 2026 ·
   fud-ai.app" footer. Laid out as a dense grid of tiles that still reads well at phone size and as the
   saved 1080x1920 image. A big **Share** button (primary), Save, and **Close** (the only way out).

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
   already has Plus/Pro or the plans are not purchasable (existing checks). When that can't be checked
   (offline, or the store doesn't answer within a few seconds), it isn't shown now and isn't marked done,
   so a later launch offers it.
4. **Rate Fud AI**: "Enjoying Fud AI?" with Rate (iOS: system review prompt, falling back to the App Store
   review page; Android: the Play listing / in-app review if the app already has it) and Not now. No
   "do you like the app" gate and no reward.

Each of these is marked done for 2026 when the person moves past it, so it is not repeated.

Following and supporting are each asked once across all update pop-ups (Mascot Café, Wrapped, Home shortcuts,
What's new, Plus, Meet the developer), by whichever shows them first (`updateIntro.followAsked`,
`updateIntro.supportAsked`). So 1 and 2 are left out when another pop-up had already asked before Wrapped
opened; Plus and Pro and the rating are not affected. The links in Settings and About don't count.

## Notification: "Your Wrapped is ready"

A local notification (no server), only if the person already allows notifications from Fud AI: the
system permission and the app's own Notifications switch (it never asks for permission). Title "Your 2026 Wrapped is ready 🎉", body "See your year on Fud AI: your top foods,
streaks and food personality." (19 languages). Tapping it opens the app straight into Wrapped (the full
first showing, with the follow-up pop-ups after Close, unless Wrapped was already completed, in which case
it opens the replay without pop-ups).

- Who: in season, eligible (onboarded, 7+ logged days in 2026), Wrapped not completed and not hidden.
- When: the next 19:00 local time that is at least 1 hour away and inside the season. At most one pending
  at a time (fixed identifier, rescheduling replaces it) and at most 2 delivered in total per person
  (count stored; one that already fired is counted even when it is cancelled later), the second no earlier
  than 3 days after the first.
- A reminder already scheduled is kept while it is still allowed, so the app running in the hour before
  19:00 doesn't push it to tomorrow: the 1-hour lead applies only when choosing a new time. (Android also
  keeps one up to an hour past its time, as its inexact alarm can fire a little late.)
- Scheduled whenever the app runs (launch, and going to the background), and cancelled the moment Wrapped
  is completed or hidden, the app's Notifications switch is turned off, or the season ends.
- Android also checks from the existing periodic background worker (WorkManager), so people who haven't
  opened the app since the update still get it. Own channel "Announcements" (19 languages), default
  importance; respects POST_NOTIFICATIONS (API 33+) and a disabled channel.
- iOS has no background task in the app, so it is scheduled only when the app runs (e.g. opened from a
  widget, Shortcut or the voice assistant, where Wrapped does not open by itself, or closed mid-way).

## Hiding Wrapped

People can hide Wrapped for good:

- The Progress banner has a small close (x) button. Tapping it asks "Hide your 2026 Wrapped?" with
  "Hide" and "Cancel". Hide removes the banner and turns off the automatic showing and the
  notification (and cancels a pending one).
- Settings has a switch "Fud AI Wrapped" (on by default, shown only in the season), in the section where
  the other optional features live. Turning it off does the same as Hide; turning it back on brings back
  the banner (not the automatic showing if Wrapped was already completed).
- Hidden is stored once (`wrapped.2026.hidden` / the Android equivalent). All texts in 19 languages.
- The story itself stays non-dismissable while it is open, as before.

## Data and privacy

Read from the app's own stores (food diary, water, weight, workouts, profile goals and units). Nothing is
sent anywhere. Saving needs only add-to-photos permission on iOS, asked when Save is first tapped.