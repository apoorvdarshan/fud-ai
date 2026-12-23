# Daily calorie and macro targets

Both native `UserProfile` implementations use these rules. Their tests read the
same `examples.json` directly. Update the examples and both implementations
together when a rule changes. The extreme inputs test arithmetic limits.

Use kilograms, centimetres, completed years and body fat as a fraction.
Keep decimal precision through expenditure. Truncate toward zero wherever
the result below is a whole number.

1. Basal metabolic rate (BMR): if body fat is known, use
   `370 + 21.6 × (1 − bodyFatPercentage) × weightKg`. Otherwise use
   `10 × weightKg + 6.25 × heightCm − 5 × age`, adding 5 for male
   or subtracting 161 for female or other.
2. Total daily energy expenditure (TDEE) is BMR times the activity factor.
   For loss or gain, truncate `weeklyChangeKg × 7700 / 7` (default 0.5 kg/week)
   and subtract or add it to **truncated TDEE**. Maintenance ignores the rate.
3. Protein grams are body weight times the protein rate, with 0.2 added to
   the rate during loss. Fat grams are `0.6 × weightKg`. Truncate both.
   Carbs use the remaining calories at 4 kcal/g, floored at zero. Count
   protein at 4 kcal/g and fat at 9 kcal/g.
4. For effective targets, start with the custom calorie budget if present.
   Keep pinned grams unchanged. Subtract their calories, clamping the balance
   at zero. Split the balance in proportion to the unpinned macros' formula
   calories, then truncate to whole grams. A single free macro takes the
   whole balance. If multiple free macros have zero total formula calories,
   keep their formula grams.

| Activity | TDEE factor | Protein (g/kg) |
| --- | ---: | ---: |
| Sedentary | 1.2 | 0.8 |
| Light | 1.375 | 1.2 |
| Moderate | 1.465 | 1.6 |
| Active | 1.55 | 1.8 |
| Very active | 1.725 | 2.0 |
| Extra active | 1.9 | 2.2 |

For example, at 80 kg, 20% body fat and sedentary activity, BMR is 1752.4
and TDEE is 2102.88. Maintenance yields 2102 kcal, 64 g protein, 48 g fat
and 353 g carbs. The first fixture checks this calculation. The tests allow
a tolerance of 0.000001 for BMR and TDEE and require exact integer targets.

How far AI may move these targets is in [shared/maintenance](../maintenance/README.md#an-ai-answer).
