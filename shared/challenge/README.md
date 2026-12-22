# Weekly Challenge points

Each day is worth up to 100 points, a week up to 700. Both apps work the points out on the device and send only the
week's totals. `examples.json` holds worked days that the iOS and Android tests both check; `generate_examples.py` writes it.

| Habit (API name) | Points a day | Rule |
|---|---|---|
| Food logged (`consistency`) | 20 | At least one food logged that day |
| Calories and protein (`nutrition`) | 40 | Calories: 25 within 5% of the goal, falling evenly to 0 at 25% away. Protein: 15 at the goal, less in proportion below it |
| Workout (`activity`) | 25 | A workout with calories burned in Fud AI, or one from Apple Health / Health Connect if the person turned that on |
| Water (`hydration`) | 15 | 15 at the water goal, less in proportion below it. Needs water tracking |

Whole numbers only, so both apps agree (`//` is floor division; protein is the day's sum rounded half up to whole grams):

- calories: `clamp((127 * goal - 500 * abs(eaten - goal)) // (4 * goal), 0, 25)`, and 0 when no calories were eaten
- protein: `min(15, (30 * eaten + goal) // (2 * goal))`
- water: `min(15, (30 * ml + goal) // (2 * goal))`

A missing or zero goal gives 0 for that part. Goals are the ones Home shows now. Only days from Monday to today count.

Places: most points first, then more days with food logged, then whoever reached the total first. People with 0 points
aren't ranked. App versions before this one send only day counts; the server turns those into points
(20 a logged day, 28 a day on the calorie goal, 25 a workout day, 15 a day on the water goal).
