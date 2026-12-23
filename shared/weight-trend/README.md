# Weight trend and sudden changes

Both apps draw a smooth trend line over the weigh-ins in Progress, and say so
when a sudden change on the scale is probably water. Their tests read
`examples.json`. To change a rule, change `generate_examples.py`, run it from the
repository root, and update both apps.

Days are local calendar days, energy is in kcal, weight in kg, and 1 kg of body
weight is 7,700 kcal.

## The trend line

1. Several weigh-ins on a day are one point, their average.
2. There is a line from 5 such days on, when the first and last are at least 14
   days apart. All weigh-ins count, also those outside the range on screen.
3. Its value on a day is that of a least-squares line through the points within 21
   days, each weighted by `e^(−½ (days away ÷ 7)²)`. With no other point that near,
   it is the day's own weight. A straight loss stays straight: the line doesn't
   lag behind it, as a running average would.

The change per week Coach is told is the slope of a plain least-squares line
through the points of the last 21 days, today included, times 7. It needs 3 points
that are at least 7 days apart.

## A sudden change

The note is about today's weigh-in, compared with the one on the last day before
it that has any. Each day's latest reading counts, as that is the weight shown.

1. The day before it is at most 7 days ago, and every day from it to yesterday has
   a complete diary.
2. The change is at least 0.5 kg and at most 3% of the earlier weight. A bigger one
   is more likely another scale or a typo, and fast gain can be a health problem,
   so the app doesn't explain it away.
3. It goes away from the goal: up when losing, down when gaining, either way when
   maintaining.
4. The food since then, `Σ (eaten − maintenance) ÷ 7,700`, explains at most half
   of it, even with maintenance off by its margin each day in the change's favour.
   Maintenance and its margin are those of the weight forecast.
5. `foodOpposes` marks food that points the other way: at or under maintenance
   when the weight went up, at or over it when it went down.
