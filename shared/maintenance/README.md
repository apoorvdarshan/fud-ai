# Maintenance from food and weigh-ins

Both apps work out maintenance calories from what was eaten and what the scale
did over the same weeks, add up the deficit or surplus of a period day by day,
and keep an AI answer close to the maintenance they know. Their tests read
`examples.json`. To change a rule, change `generate_examples.py`, run it from the
repository root, and update both apps.

Days are local calendar days, counted as whole days even when the clocks change.
Energy is in kcal, weight in kg, and 1 kg of body weight is 7,700 kcal.

## The estimate

1. Try the last 28, 42, 56 and 90 days before today. Food counts up to
   yesterday, weigh-ins up to and including today. Later ones are ignored.
2. A window needs at least 14 complete diary days. A day with nothing logged, or
   too little to be the whole day, is not complete.
3. Several weigh-ins on a day are one point, their average. A window needs at
   least 5 such days, the last at least 14 days and 70% of the window after the
   first.
4. Only complete days from the first weigh-in to the last count. There must be at
   least 14, and at least 60% of the days in that stretch, both ends included.
5. Weight change per day is the slope of a least-squares line through the points.
   Maintenance is the average intake minus slope × 7,700.
6. Its error combines two standard errors, as the root of the sum of squares:
   - intake: `√(sample variance ÷ days)`
   - slope × 7,700: `√(scatter ÷ Σ(x − mean x)²)`, where scatter is the squared
     distance from the line ÷ (points − 2), and at least 0.15².
7. Older weeks say less about today: someone may have started or stopped training.
   So a window pays 1 kcal for each of its days, and the one with the smallest
   `√(error² + days²)` is used, the shorter one on a tie. There is no estimate when
   its error is over 300 kcal, or when the result is outside 0.6 to 1.7 times the
   profile formula (BMR × activity).
8. The result is averaged with the profile formula, each weighted by 1 ÷ error²,
   with 12% of the formula as its error. The margin is `√(1 ÷ sum of the weights)`.
9. Calories and the margin are rounded to tens, the margin to at least 10, and the
   weekly change (slope × 7) to 0.01 kg.

## The running balance

1. Only days with more than 0 kcal logged count, in date order.
2. Each adds maintenance minus intake to the total, so a deficit is positive. A
   day with its own saved maintenance uses that instead.
3. The maintenance shown is the average over the counted days, with any fraction
   dropped, or the given one when no day counts.
4. What is left to the goal is the kilograms still to lose (or gain) × 7,700,
   rounded. There is none without a goal weight or current weight, when
   maintaining, or once the goal is reached.
5. A date reads the nearest counted day, the earlier one when it is exactly
   between two.

## An AI answer

AI may refine the daily goals, but it can't move them far.

1. The app's own maintenance is the estimate from the logs, then Energy Burn, then
   the truncated profile formula: the first of them within 800 to 6,000. Energy
   Burn under the formula is skipped for someone who trains outside the app. If
   none is in range, it is the formula clamped to it.
2. An answer is refused when its maintenance is outside 800 to 6,000 or 0.5 to 2
   times the formula, when its calories are over 10 from that maintenance plus the
   person's daily adjustment, or when its macros or nutrients are missing, don't
   add up or are out of range. The next model is asked, and after the last one the
   app's own calculation is used.
3. The maintenance of an accepted answer is pulled into the margin around the logs,
   or without enough logs to within 12% of the app's own, rounded to whole kcal. Both
   ends are allowed.
4. Calories are that maintenance plus the adjustment, clamped to 800 to 6,000. Fat
   and carbs are fitted so that 4/4/9 adds up exactly. When the result no longer
   suits the profile, as with an Energy Burn very far from the formula, the answer
   is refused too.
5. The reason the AI gave is dropped when its maintenance was pulled: it may name a
   number that is no longer the goal.
