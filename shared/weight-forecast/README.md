# Weight forecast

Both apps predict when the next whole kilogram or pound comes off (or goes on),
and when the goal weight is reached, from logged food, weigh-ins and
maintenance. Their tests read `examples.json`. To change a rule, change
`generate_examples.py`, run it from the repository root, and update both apps.

## Inputs

- **Plan**: the calorie goal. The forecast assumes it is eaten every day from
  tomorrow on.
- **Today**: calories logged today so far. Today counts as the plan, or as what
  has been eaten if that is already more.
- **Intake**: diary days in the 21 days before today. Complete days (the same
  "likely complete" days as goal evidence) give the recent average, and at least
  7 are needed. Today is left out, because its diary is still being written.
- **Weigh-ins**: one point per day (the average of that day's readings) for the
  60 days up to and including today. At least 2 days are needed.
- **Maintenance** at the current weight, with its margin: the estimate from
  food and weigh-ins when there is one, otherwise the plan's maintenance or the
  profile formula, with a margin of 12% of it.
- The activity factor, the goal (lose, gain or maintain), the goal weight and
  the display unit.

With too little data the forecast is `locked`, and the app shows what is missing.

## Rules

1. The recent average `H` is the mean of the complete days.
2. The start weight `w0` is on the day of the last weigh-in. With at least 3
   weigh-in days in the last 21 days, spanning at least 7 days, it is the value
   of a least-squares line through them at that day. Otherwise it is the last
   day's reading.
3. Maintenance falls as weight falls: `M(w) = M0 + s(w − w0)` with
   `s = 10 × activity factor` kcal per kg (the weight term of Mifflin–St Jeor).
   A day with balance `B = intake − M0` moves weight toward `w0 + B / s`, with
   7,700 kcal per kg:

       w(t) = L + (w(0) − L) × e^(−s t / 7700),  L = w0 + B / s

4. Weight today follows each day from the weigh-in day to yesterday: what was
   logged on a complete day, otherwise `H` or the day's partial log, whichever is
   more. So eating over the plan since the last weigh-in is already counted.
5. From today the plan balance `P − M0` applies (the daily balance), except that
   today uses `max(today's calories, P) − M0`. Weight levels off at
   `w0 + (P − M0) / s`.
6. A target is reached on the first day (today is day 1) the curve gets to it,
   counted as whole days and rounded up. A target behind today's weight, at or
   past the level-off weight, or more than 730 days out has no date.
7. With `|P − M0| < 50` kcal weight is holding steady and there is no next
   target. Otherwise the next target is the whole number in the display unit one
   step past today's weight, rounded half up. For example, 81.6 kg gives 81 kg on
   a loss. If that target passes a goal being moved toward, the goal is the
   target.
8. The range uses the maintenance margin `σ`. The earliest date moves today's
   and the plan balance `σ` further from zero, the latest `σ` toward zero. If the
   plan balance then crosses zero, there is no latest date.
9. Goal status is one of the following:
   - `none`: maintain, or no goal weight.
   - `reached`: today's weight is at or past the goal.
   - `away`: the plan moves weight the other way, or holds it steady.
   - `onTrack`: there is a date, with its range.
   - `levelsOff`: the goal is at or past the level-off weight.
   - `beyondHorizon`: the date is more than 730 days out.
10. **Today's extra**: when today's calories are over the plan, the goal date
    (or the next target's, without a goal date) is worked out again with today
    at the plan. If the difference is at least a day, it is reported with the
    extra calories.
11. **Recent habit**: the same forecast is worked out again with `H` in place
    of the plan (today: `max(today's calories, H)`), without a range: its daily
    and today's balance, level-off weight, the day it reaches the same next
    target, and its goal status. The apps draw it beside the plan's curve and show
    its dates under the plan's. It is `worse` on a lose goal with `H` at least 50
    kcal over the plan, a gain goal with `H` at least 50 kcal under it, or a
    maintain goal with `H` at least 50 kcal from both the plan and `M0`; the apps
    then warn. It also has its own next target, by rule 7 with `H` in place of
    `P`. The apps show it where the plan's next target is not reached at `H`, so a
    steady or opposite plan still shows where the recent eating leads.
12. **Home** has room for one line: the plan's next target if it has a date,
    otherwise the recent habit's if it has one, otherwise holding steady.

The apps also compare the goal date with the forecast made 7 days earlier from
the data available then, and show how many days it moved.
