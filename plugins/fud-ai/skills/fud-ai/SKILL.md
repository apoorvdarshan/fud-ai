---
name: fud-ai
description: Use the Fud AI calorie tracker on the user's phone. Use when someone says what they ate or drank, shares a food photo or label, or mentions their weight, a workout, a fast, their diary, calories left, or their nutrition goals and Fud AI settings, and wants it logged, checked, corrected or changed.
license: MIT
---

# Use Fud AI on the user's phone

The Fud AI tools work in the real app on the user's phone, over their own Wi-Fi or Tailscale. Fud AI has to be open on the phone's screen. On Android it also works while the app is closed, if they turned on Work in the Background.

## First time

1. Ask the user to open Fud AI → Settings → Connect to Computer, turn it on and keep that page open.
2. Call `connect_phone`. If the phone isn't found, ask for the address on that page and pass it as `address`.
3. Tell the user the code. They tap Allow only if the phone shows the same one.
4. Call `finish_connecting`.

This is needed once for each phone.

## Logging food

1. List the foods. Keep a mixed dish, such as a burrito bowl, as one food.
2. Work out the grams, then calories, protein, carbs and fat **for the portion eaten**, not per 100 g. Copy a label's numbers exactly. Ask a question only when the answer would change the calories a lot. Otherwise make a sensible guess.
3. If they may have eaten it before, look with `search_foods`. When the food and portion match, log it with `log_saved_food` and its `saved_food_id`.
4. Otherwise use one `log_meal` for the whole meal. Add nutrients such as fiber and sodium when you can estimate them.
5. Say what was logged, what you assumed, and what is left today from `day_totals`.

To correct something, find it with `get_food_entries` and use `update_food_entry`. Don't log it again.

## Everything else

- Read before you answer: use the `get_` tools for questions about their diary, weight, workouts or goals. Don't guess.
- For workouts, find exercises with `search_exercise_library` and pass their `catalog_id` to `log_workout`.
- For water, weight, body fat, tape measurements, fasts and workouts, `list_entries` gives the IDs that `delete_entry` needs.
- Deletes and changes to settings, goals or the profile show a question on the phone, or a notification while Fud AI is closed. Tell the user to look at it. If they decline, stop there.
- Say something is saved only after the tool says `ok`.
- `saved_for_later` in an answer means Fud AI wasn't open, and this computer keeps the entry until it is. Say so, and don't log it again. The `saved_for_later` tool lists what still waits and can drop it. To correct an entry that waits, drop it and log it again.
- Your numbers are estimates. Don't give medical advice.
