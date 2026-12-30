# How a day's calories are worked out

Tapping Home's calorie dial opens a sheet with the sums behind the numbers. Both apps work it out
in one type, `CalorieBreakdown`, and their tests read `examples.json`. It only explains: it never
changes a goal, maintenance, Adaptive Goals or what counts as left. An example's `input` lists only
what differs from `defaults`.

1. **Goal.** A saved plan starts from its own maintenance. Without a plan the goal starts from the
   profile formula. Add the plan's daily change (weekly pace × 7,700 ÷ 7).
   - Is that the goal? Then those are the lines.
   - Is the goal 800 or 6,000 because the sum was outside those limits? One more line for the limit.
   - Is it at most 10 kcal off? One more line for rounding.
   - Otherwise the goal wasn't worked out from that sum: it was set by hand, or the profile changed
     later. Show maintenance and one line for the whole difference. Without a plan, maintenance is
     then the one Home shows today.
2. **Activity is never added to the goal.** Maintenance already includes it on average: through the
   activity level, the logs, or the measured average of Energy Burn.
3. **Left** is goal minus eaten, as on the dial.
4. **Burned** is the day's measured energy, resting plus active.
   - Active energy alone has no total, unless Home counts its deficit from burned calories. Home then
     uses the profile's resting energy for a full day, so the sheet does too and says so.
   - A total without usable active energy is shown without its parts.
   - Logged workouts are shown only when nothing was measured, as a watch may have counted them too.
   - The difference is burned minus eaten.
5. **Home's deficit** is the day's maintenance minus eaten, shown when Home counts from maintenance.
6. No difference is shown when Home's deficit is hidden or nothing is eaten yet.
7. Amounts are rounded to the unit on screen. The last line of a sum takes what rounding leaves, so
   every sum adds up in kilojoules too.

A past day uses the maintenance and energy of that day. Old goals aren't stored, so the goal is
today's, as on Home, and the sheet says so.
