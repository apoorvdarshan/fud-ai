# Weekly recap

Progress shows a recap of one completed week next to the week before it. Both
apps compute it with these rules, and their tests read `examples.json`.

1. Weeks start on the app's "Week Starts On" setting (Monday or Sunday), whatever
   the phone's region says. Offset 0 is the last week that has fully passed, 1 the
   one before. A negative offset counts as 0.
2. A week is seven local calendar days, from midnight to midnight, also when the
   clocks change.
3. A day is logged when it has at least one food entry, even one of 0 kcal.
4. A logged day is on target when its calories are within 10% of the calorie goal,
   both ends included. It reaches the protein goal when its protein, rounded to
   whole grams with halves up, is at least the goal. A goal of 0 is never met.
5. Average calories are over the logged days, rounded with halves up. There is
   none without a logged day.
6. Workouts counts days, not sessions. A day listed twice counts once, with its
   highest burn. Active burn adds up the days' burns, and burns of 0 or less are
   ignored.
7. The weight change is the last weigh-in minus the first, by time, and needs two.
8. The logging streak is the longest run of logged days inside the week.
9. Highlights are only good news, the first three that apply, in this order: food
   logged every day, or else a streak of 3 days or more; more workout days than the
   week before; more days on the calorie target; more days at the protein goal; an
   average on the calorie target, from at least 3 logged days; more logged days,
   unless all 7 were logged.
10. For someone using kilojoules (1 kcal = 4.184 kJ), each burn is rounded to whole
    kJ first, and the change is the difference of the two shown values.
