# Distance, pace and speed

How cardio in the workout diary gets a distance (#879). Both apps follow this and test against `activities.json`.

## What is stored

- `distanceMeters`: an optional number on a planned exercise, on the completed exercise in a session and on an imported health workout. Metres, above 0 and at most 1,000,000; anything else counts as none. Old records without it still load.
- The time is the exercise's saved timer. It can also be typed in (hours, minutes, seconds), which saves the timer with that time.
- Pace and speed are never stored. They are worked out from distance and time, and shown only when both are there.
- Distance doesn't change the calories: those still come from time and effort.

## How it is shown

`activities.json` gives each exercise its `sport` and `rate`:

| `rate` | Metric | Imperial |
|---|---|---|
| `pace` | min:s per km | min:s per mile |
| `speed` | km/h, 1 decimal | mph, 1 decimal |
| `pace100` | min:s per 100 m | min:s per 100 yd |
| `pace500` | min:s per 500 m | min:s per 500 m |

Exercises that aren't in the file have no distance box. Distance is typed and shown in km or miles, following the app's unit setting, with up to 2 decimals; swimming and rowing use metres (swimming yards in imperial). 1 mile = 1609.344 m, 1 yd = 0.9144 m. A pace is rounded to the nearest second, half up.

## Imported workouts

Workouts from Apple Health and Health Connect take the distance the source wrote, and show the same rate for their sport. A distance that isn't there, or that the person hasn't allowed reading, is left out: never guessed and never asked for again on every start.

## Progress

Progress has a **Distance** section once there is at least one workout with a distance in the last year, hidden otherwise. One sport at a time, the most used first:

- a bar for each week (following the app's first day of the week) with that week's distance,
- a line with the average pace or speed of each week: total time ÷ total distance of the workouts that have both,
- this week's distance and how it compares with the average of the four weeks before, counting weeks without a workout as 0.

It follows Progress's own time range. A workout logged by hand and an imported one count the same way. When an imported workout of the same sport overlaps a hand-logged one on the same day with a distance within 10%, only the imported one counts.
