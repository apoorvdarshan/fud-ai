# Gym stats

How strength training gets stats over time (#881). Both apps follow this and test against `cases.json`.

## What counts

- The source is the same one as an exercise's past lifts: for each diary day, the one saved workout that the lift history uses. Nothing new is stored.
- A **set** counts when its reps are a whole number above 0. Cardio exercises never count.
- A **weight** counts when it is a number above 0, turned into kg (1 kg = 2.2046226218 lb). A set without one still counts as a set, with no volume.
- **Volume** is weight × reps, added up.
- An exercise logged twice in a day counts with all its sets. Days after today are left out.
- **Workouts** are days with at least one counted set.
- **Estimated one-rep max** is Epley: weight × (1 + reps ÷ 30), and the weight itself for 1 rep. Only sets of 1 to 12 reps with a weight have one, because above that it is a poor guess. It is always called estimated.
- An exercise is the same one when the lift history says so (its id, or its name when it has none).
- **Muscles** are the exercise's main (primary) ones. A set counts once for each of them; secondary muscles don't count. Exercises without one are left out.

## Records of an exercise

Over everything logged, whatever the time range:

- `heaviest`: the highest weight, then the most reps with it.
- `bestEstimated`: the highest estimated one-rep max.
- `mostReps`: the most reps in one set, then the highest weight.
- `bestVolume`: the day with the most volume.

On a tie the earliest day keeps the record. A record that nothing qualifies for is left out.

## Where it is shown

**Progress → Strength**, hidden until there is a counted set in the last year:

- this week's workouts, sets and volume, each compared with the average of the four weeks before (weeks without a workout count as 0, and nothing is compared when all four are empty),
- a bar for each week from the first one with a workout, with a choice of Workouts, Sets or Volume,
- sets for each muscle per week, most first: the sets in the time range ÷ its weeks. The weeks are its days ÷ 7, at least 1, counted from the first day with a counted set when that is later than the start of the range, up to today,
- the exercises trained in the time range, latest first. Each opens its own screen.

Weeks follow the app's first day of the week, and the section follows Progress's own time range.

**An exercise's screen** is the existing history of its past lifts, with a chart and its records above the list. The chart has one point for each day: the best estimated one-rep max, or the most reps in a set when the exercise was never logged with a weight. The points are joined by straight lines. There is no chart when an exercise has weights but only sets above 12 reps. The workout diary opens the same screen. There the list keeps showing only the lifts before the selected day; the chart and the records cover everything.

Weights are shown in the unit chosen in the app, with at most 1 decimal; volume without decimals.

With "I work out outside Fud AI" on, the section is hidden. The workouts stay saved, so it comes back when that is turned off.
