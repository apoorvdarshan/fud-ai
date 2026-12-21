# Weight forecast

Both apps predict when the next whole kilogram or pound comes off (or goes on),
and when the goal weight is reached, from logged food, weigh-ins and
maintenance. Their tests read `examples.json`. To change a rule, change
`generate_examples.py`, run it from the repository root, and update both apps.

## Inputs

- **Intake**: complete diary days (the same "likely complete" days as goal
  evidence) in the 21 days before today. Today is left out, because its diary is
  still being written. At least 7 days are needed.
- **Weigh-ins**: one point per day (the average of that day's readings) for the
  60 days up to and including today. At least 2 days are needed.
- **Maintenance** at the current weight, with its margin: the estimate from
  food and weigh-ins when there is one, otherwise the plan's maintenance or the
  profile formula, with a margin of 12% of it.
- The activity factor, the goal (lose, gain or maintain), the goal weight and
  the display unit.

With too little data the forecast is `locked`, and the app shows what is missing.

## Rules

1. Intake `I` is the mean of the complete days. Its error is the sample
   standard deviation divided by √n.
2. The start weight `w0` is on the day of the last weigh-in. With at least 3
   weigh-in days in the last 21 days, spanning at least 7 days, it is the value
   of a least-squares line through them at that day. Otherwise it is the last
   day's reading.
3. Maintenance falls as weight falls: `M(w) = M0 + s(w − w0)` with
   `s = 10 × activity factor` kcal per kg (the weight term of Mifflin–St Jeor).
   With a daily balance `B = I − M0`, and 7,700 kcal per kg:

       w(t) = w0 + (B / s) × (1 − e^(−s t / 7700))

   Weight levels off at `w0 + B / s`. Weight today is `w(days since the last weigh-in)`.
4. A target is reached on day `t = −(7700 / s) × ln(1 − (target − w0) × s / B)`,
   rounded up. The app reports it as days after today, at least 1. A target
   behind `w0`, at or past the level-off weight, or more than 730 days out has no
   date.
5. With `|B| < 50` kcal weight is holding steady and there is no next target.
   Otherwise the next target is the whole number in the display unit one step
   past today's weight, rounded half up. For example, 81.6 kg gives 81 kg on a
   loss. If that target passes a goal being moved toward, the goal is the target.
6. The range uses `σ = √(intake error² + margin²)`. The earliest date uses
   `B` moved `σ` further from zero. The latest uses it moved `σ` toward zero. If
   that crosses zero, there is no latest date.
7. Goal status is one of the following:
   - `none`: maintain, or no goal weight.
   - `reached`: today's weight is at or past the goal.
   - `away`: weight is moving the other way, or holding steady.
   - `onTrack`: there is a date, with its range.
   - `levelsOff`: the goal is at or past the level-off weight.
   - `beyondHorizon`: the date is more than 730 days out.

The apps also compare the goal date with the forecast made 7 days earlier from
the data available then, and show how many days it moved.
