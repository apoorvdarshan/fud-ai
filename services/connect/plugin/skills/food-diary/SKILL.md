---
name: food-diary
description: Read and change the user's Fud AI food diary. Use when the user asks about food, nutrition or water they logged in Fud AI, or wants to log, correct or delete food or water there.
license: MIT
---

# The user's Fud AI diary

The diary is on the user's phone. These tools use a copy of its last 90 days, and changes reach the phone when Fud AI next syncs.

## Answer questions

- One meal or one day: `get_food_entries`. Totals, averages and goals: `get_nutrition_totals`. Water: `get_water_history`.
- Count days from `today` in the answer. It can differ from the calendar just after midnight.
- An amount that is missing isn't known. Don't take it for zero.
- If the answer has `phone_last_synced`, say that newer entries are missing until Fud AI is opened on the phone.

## Log food

1. List the foods. Keep a mixed dish, such as a burrito bowl, as one food.
2. Estimate the calories, protein, carbs and fat for the portion eaten, not per 100 g. Copy a label's numbers exactly. Ask only when the answer would change the calories a lot.
3. Log the whole meal with one `log_meal`. Set `date` only for another day than today.
4. Say what was logged and what you assumed.

## Correct or delete

Find the food with `get_food_entries`, then use its `entry_id` with `update_food_entry` or `delete_food_entry`. For another portion, use `servings`: 0.5 is half. If more than one food could be meant, ask which one.

## What isn't there

Weight, body data, workouts, fasts, photos and notes aren't shared, and goals and settings can only be changed in the app. Say so instead of guessing. Don't give medical advice.
