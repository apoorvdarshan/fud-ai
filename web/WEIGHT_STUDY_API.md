# Weight study

People who opt in share simple daily numbers so we can try to build and publish a formula for how much of a scale
jump is probably water. **It is closed.** Nothing is collected before an ethics board approves it (App Store
guideline 5.1.3).

## To open it

1. Ethics approval covers the consent text, past logs and future logs.
2. The privacy policy, the App Store privacy answers and Google Play's Data safety form describe it.
3. Set `WeightStudy.isOpen` to `true` in both apps (`WeightStudy.swift`, `WeightStudy.kt`) and release them.
4. Set `WEIGHT_STUDY_OPEN = "true"` in `wrangler.toml` and deploy.

Both switches must be on. Until then release builds show nothing about the study, and debug builds show it as a
preview that sends nothing.

## What is stored

Once per person: consent version, month joined, past logs or not, age range, sex, height and activity level.
Per day: weight and time of the weigh-in, calories, protein, carbs, fat, fiber, sodium, water, workout minutes, how
many foods were logged and how many of those were AI estimates. Which days were fully logged is worked out from these.

- Days are numbered from the first one shared. No calendar date is sent. A value that wasn't logged is missing, never 0.
- Never sent: name, email, photos, food names, notes, location, or anything read from Apple Health or Health Connect.
- Unknown fields are refused, so an app can't send more by mistake.
- The database (`fud-ai-weight-study`) holds nothing else. The phone keeps the token; the server keeps its SHA-256 hash.
- iPhone versions before the source mark (`WeightEntry.healthSource`) imported Apple Health weights without marking
  them. If Apple Health was ever on, unmarked weights from before the mark are left out. On Android the entry's id
  tells them apart.

## Routes

Base path `/api/study/v1`, JSON. Errors are `{"error":{"code":"..."}}`.

| Route | What it does |
|---|---|
| `GET /status` | `{"open":false,"people":0}`. `people` is who is sharing now and was in touch in the last 1 to 2 months |
| `POST /participants` | Join. Returns `{"token":"..."}` once |
| `PUT /days` | Up to 200 numbered days; a day sent again replaces the old one |
| `PATCH /participants/me` | `{"sharing":false}` stops, `true` starts again. What was shared stays |
| `DELETE /participants/me` | Deletes the person and all their days. Works when closed, and can be repeated |

The apps send at most once a week, and send the last 14 days again so corrections arrive.
