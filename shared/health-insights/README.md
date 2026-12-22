# Diet quality score and health age

Two estimates shown in Progress, computed on the device from what the user has logged. No AI call, no network,
nothing leaves the phone. Both can be switched off in Settings; both are on by default.

This folder is the contract shared by the iOS and Android apps. Change the rules here first, then
`scripts/health_insights_reference.py` (the executable form of these rules), then both apps.

- `vectors.json`: inputs and expected results, written by the reference script. Each app's unit tests read an identical
  copy (`ios/calorietrackerTests/HealthInsightsVectors.json`,
  `android/app/src/test/resources/health_insights_vectors.json`).
  `python3 scripts/health_insights_reference.py --check` fails when any of the three files is out of date.

Neither number is a medical assessment, and the apps say so next to them. The standards below are general
dietary guidelines and rounded readings of population studies, not a clinical risk model.

## Diet quality score (0 to 100)

Scores the nutrients in a day's logged food against general dietary guidelines. It works on densities (amounts per
1,000 kcal, or shares of energy), so a day that is only partly logged is not punished for the missing food.

**A day is scored when** it has at least 500 logged kcal and at least 50 of the 100 points below can be judged.

**Invalid values.** Calories or macros that are negative or not a number count as 0; a nutrient value that is negative
or not a number counts as not carried (a carried 0 stays a known 0). This holds everywhere below, the fat quality
estimate included.

**Using a nutrient.** Entries may or may not carry a nutrient (a manual entry has macros only). For each nutrient,
`known kcal` is the energy of the entries that carry it and `total` is their sum. A nutrient is usable when
`known kcal / day kcal >= 0.6`. Its density is `total / known kcal * 1000` (per 1,000 kcal of the food that carries it).

| Component | Points | Score (0 to 1), linear between the two ends | Needs |
|---|---|---|---|
| Fiber | 15 | 0 at 0 g, 1 at 14 g per 1,000 kcal | fiber |
| Fat quality | 15 | unsaturated / saturated fat: 0 at 1.2 or less, 1 at 2.5 or more | saturated fat |
| Vitamins and minerals | 20 | mean adequacy of the usable ones (see below) | 4 or more of them |
| Protein | 10 | share of energy from protein: 0 at 0%, 1 at 15% or more | always available |
| Omega-3 | 5 | 0 at 0 g, 1 at 0.8 g per 1,000 kcal | omega-3 |
| Added sugar | 15 | share of energy: 1 at 6.5% or less, 0 at 26% or more | added sugar |
| Saturated fat | 10 | share of energy: 1 at 8% or less, 0 at 16% or more | saturated fat |
| Sodium | 10 | 1 at 1,100 mg or less, 0 at 2,000 mg or more per 1,000 kcal | sodium |

- **Fat quality.** When monounsaturated and polyunsaturated fat are both usable, the ratio is
  `(mono density + poly density) / saturated density`. Otherwise unsaturated fat is estimated over the entries that
  carry saturated fat as `max(0, fat - saturated - trans)` summed, divided by their summed saturated fat. With no
  saturated fat and some unsaturated fat the score is 1; with no fat at all the component is left out.
- **Vitamins and minerals.** Potassium 4,700 mg, calcium 1,300 mg, iron 18 mg, magnesium 420 mg, zinc 11 mg,
  vitamin A 900 µg, vitamin C 90 mg, vitamin D 20 µg, vitamin E 15 mg, vitamin K 120 µg, vitamin B12 2.4 µg,
  folate 400 µg (FDA Daily Values for adults, per 2,000 kcal). One whose day total already reaches its Daily Value
  counts as fully met whatever else is unknown; this is how a supplement counts. Otherwise, when usable, its adequacy
  is `min(1, density * 2 / Daily Value)`. The component needs at least four.
- **Protein** uses `4 * protein / (4 * protein + 4 * carbs + 9 * fat)`; if that energy is 0, the day's kcal.
- Energy shares: added sugar `density * 4 / 1000`, saturated fat `density * 9 / 1000`.

**Day score** = `100 * sum(points * score) / sum(points)` over the components that could be judged. It is shown rounded
to a whole number (halves round up).

**Period score** (a week, a month, …) = the mean of the unrounded day scores of the scored days. It needs at least
3 scored days. Each component's bar is the mean of its day scores over the days that had it. "Furthest from its
guideline" is the component with the largest `points * (1 - mean score)`; the table's order breaks a tie.
Labels: 80 and above Excellent, 60 to 79 Good, 40 to 59 Fair, below 40 Needs work.

Standards: the Healthy Eating Index 2015/2020 scoring standards for fatty acids, added sugars, saturated fats and
sodium (USDA and NCI); 14 g of fiber per 1,000 kcal from the Dietary Guidelines for Americans; FDA Daily Values
(21 CFR 101.9). The 15% protein line and the omega-3 line (about 1.6 g of ALA at 2,000 kcal) are this app's choices.
The score is not the Healthy Eating Index, PREDIMED or MedDiet: those count servings of food groups, which a
nutrient diary does not record.

## Health age

`health age = age + weight + activity + diet + water`, each term in years (negative is younger). The sum of the four
terms is limited to between -8 and +12, and the result is never below 18. People under 18, or with no height or
weight, get no estimate. `age` is the whole number of years the apps already use.

Every curve is piecewise linear through its anchor points and flat beyond its ends.

- **Weight.** BMI (`kg / m²`) anchors: 15 → +4.0, 17 → +2.0, 18.5 → +0.5, 20 → 0, 25 → 0, 27.5 → +1.0, 30 → +2.5,
  35 → +5.0, 40 → +8.0, 45 → +10.0. When BMI is 25 or more and a body fat value between 2% and 70% is known, the body
  fat curve is used instead if it gives fewer years, so a muscular build is not counted as overweight.
  Body fat % anchors, men: 5 → 0, 20 → 0, 25 → +1.0, 30 → +2.5, 35 → +5.0, 40 → +8.0; women: 12 → 0, 30 → 0,
  35 → +1.0, 40 → +2.5, 45 → +5.0, 50 → +8.0; other: the mean of the two.
- **Activity.** Logged workout minutes per week: 0 → +2.0, 60 → +0.5, 150 → -1.5, 300 → -3.0, 450 → -3.5.
  Steps per day: 2,000 → +2.0, 4,000 → +0.5, 7,000 → -1.5, 10,000 → -3.0, 12,500 → -3.5. The profile's activity
  level: sedentary +1.5, light 0, moderate -1.0, active -2.0, very active -2.5, extra active -2.5.
  With no logged signal the activity level is used. Otherwise the better (lower) of the logged signals is used
  (workouts win a tie), but never more than 1.0 year worse than the activity level, because few people log every
  bit of movement. With the profile's "I work out outside Fud AI" on, that 1.0 is 0: logs that show less than the
  activity level add nothing. The reference script and vectors cover only the setting being off; each app tests it on.
- **Diet.** `(50 - diet quality score) * 0.06` years (score 100 → -3.0, 0 → +3.0); 0 when there is no score.
- **Water.** Average intake on logged days divided by the daily goal: 0.25 → +0.5, 0.5 → 0, 1.0 → -0.5; 0 when unknown.

Displayed values are rounded to one decimal (halves away from zero); the headline is the whole year (halves up).

**Since you started** (shown when a starting weight is known) is the BMI curve at the current weight minus the BMI
curve at the starting weight: the part of the estimate that the user's weight change explains.

### What the apps feed in

All windows are the last 28 days, today included.

| Input | Source |
|---|---|
| age, sex, height, activity level | the profile |
| weight | the latest weight entry, else the profile weight |
| starting weight | the earliest weight entry, when there are at least two entries and it is at least 14 days older than the latest |
| body fat | the latest body fat entry, else the profile value |
| workout minutes per week | minutes of completed workouts (logged in the app and imported from Health) in the window, divided by 4; unknown when the user has never logged or imported a workout |
| steps per day | mean of the days with steps in the window, when Health access is on and at least 7 days have steps |
| diet quality score | the period score of the window, when at least 5 days are scored |
| water ratio | mean intake of the days with water logged, divided by the daily goal, when water tracking is on and at least 7 days have water |

Details both apps follow:

- Days are local calendar days. "At least 14 days older" compares the two weigh-ins' calendar days, not hours.
- Workout minutes are exact durations (seconds / 60), not rounded per session. A user who has ever logged or imported
  a workout has a known value, so a window with none counts as 0 minutes; one who never has is unknown.
- An in-app diary day counts its completed sessions. A calculated-burn record is the burn calculator's snapshot of the
  day, not another workout: it counts only on a day without a completed session, and then only the newest one (highest
  sync version, then the latest saved). A session's time is its duration, or, when that is 0, the sum of its saved
  exercise timers (a burn snapshot has no duration of its own).
- In-app and imported workouts are added together. Neither app imports its own records back from Health, and in-app
  logs have no start or end time to match against a watch recording, so an activity logged in both places counts twice.
- A day with water is a day whose water entries add up to more than 0 ml.
- Missing, negative or non-finite values count as unknown, in the estimate itself as well as in its inputs.
- The Diet quality switch only hides its card; the health age still uses the diet score.

Sources for the directions and rough sizes: Prospective Studies Collaboration, *Lancet* 2009, and the Global BMI
Mortality Collaboration, *Lancet* 2016 (BMI and mortality); Moore et al., *PLoS Medicine* 2012 (leisure-time activity
and life expectancy); Paluch et al., *Lancet Public Health* 2022 (daily steps and mortality); Shan et al., *JAMA
Internal Medicine* 2023 (dietary patterns and mortality). The water term is deliberately small: the evidence is weak.