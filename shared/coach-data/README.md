# Coach data

What Coach and Live Voice can look up beyond the food, weight, body fat, fasting
and workout logs: nutrition against goals, water, steps, watch workouts, body
measurements, saved foods, insights and where things are in the app.

- `ios/calorietracker/Resources/SharedAI/coach_app_tools.json` has each lookup's
  name and description, and the app guide. iOS bundles it, Android reads the same
  file as an asset.
- `CoachAppData.swift` and `CoachAppData.kt` turn plain values into the answers.
- `CoachAppDataSource.swift` and `CoachAppDataSource.kt` read the app's stores.
- `examples.json` has the answers both apps must give. Both test suites follow it.

## Rules

- Read-only. Saving anything goes through the voice tools or a Coach card.
- Dates are the user's local days, `yyyy-MM-dd`. A range never goes past today and
  is a year at most. Food planned for later days is only in `get_saved_foods`.
- Averages leave out today, which is not over, unless it is the only day.
- The logging streak runs up to yesterday until today's first food, and the answer
  says whether today has food yet.
- Nutrients are only named when a food had them: missing is unknown, not zero.
- No new permission is asked for. Steps and watch workouts need the Apple Health or
  Health Connect access the user already gave, and say so when it is off.
- Never part of an answer: API keys, server addresses, names or points of other
  Challenge participants.

## Distance

Cardio has a distance ([`shared/cardio`](../cardio/README.md)). To the AI it is always
`distance_km`, rounded to 2 decimals, and left out when there is none.

- Read: each exercise of `get_workout_history` and `get_workout_plans`, each exercise of
  `get_training_summary` (the total) and each workout of `get_health_workouts`.
- Written: `workout.draft` (the text workout logger), `log_cardio`, a computer's
  `log_workout`, and `propose_add_exercise_to_day`, which takes it for today or earlier only,
  like `duration_minutes`.
- One that is not a number above 0 and at most 1,000, or that is given for an exercise that
  isn't in `activities.json`, is ignored; the rest is still saved.

## The guide

Each topic in `guide` says how to do one thing. `ios` and `android` replace `how`
where the apps differ. When a screen or setting moves or gets a new name, change it
here too: both assistants read directions out from it.
