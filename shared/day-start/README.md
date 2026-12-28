# Day Starts At

The food and water diary can start its day later than midnight, for people who are
still up then (#860). Both apps work it out with these rules, and their tests read
`examples.json`. The code is `DiaryDay` on both.

1. The setting is minutes after midnight, from 0 (midnight, the default) to 720
   (noon) in steps of 30. Any other value counts as midnight. At midnight every rule
   below gives the calendar's own answer.
2. The day starts at the first moment whose clock shows the setting or later. The
   clocks can skip that time, and the day then starts right after the gap, or show it
   twice, and the first one counts.
3. Before that moment the diary's today is still the calendar day before.
4. Food and water logged then is dated in the last minute of that day. The whole wait,
   from midnight to the start, is squeezed into the minute, so what is logged later
   always comes later. An automatic meal still goes by the real clock.
5. A day or time the user or the AI gives is kept. On the diary's today, a time that
   has already passed since midnight is part of the wait and is dated as in 4.
6. Food on a day after the diary's today is planned, unless its time has passed.
7. Entries are never moved when the setting changes.

Weight, body measurements, workouts, fasting, steps, burned energy, Progress, Adaptive
Goals, exports, the Weekly Challenge and the hosted limits keep calendar days.

In `examples.json`, `now` is a moment and `time_zone` the phone's. `today` is the day
the diary is on, `logged` the local time something logged now is dated, cut to whole
seconds, and `next_start` when the diary moves on.
