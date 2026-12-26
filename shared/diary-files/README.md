# Diary files

The diary someone exports from one app can be imported in either. Both apps follow
these rules, and their tests read `examples.json`.

## Exporting (`foods`, `water`, `weights`, `goals`, `range`, `exports`)

1. A file covers whole local days, both ends included, and lists the days that have
   something logged, with the meals in the diary's order, and the foods of a meal
   and water by time, earliest first. "This week" starts on the day chosen in Settings.
2. Amounts are rounded to 0.1, halves up; amino acids, the B vitamins and minerals from
   `thiamin_mg` to `iodine_mcg`, and `label_nutrients` to 0.001. Unrounded amounts are
   added up first. What remains of a goal is never below 0.
3. `exports.ios` and `exports.android` are the files each app writes for this diary.
   They differ in two ways: iOS leaves out what isn't known where Android writes
   `null`, and writes ids in capitals. Body weight is always in kg, rounded to 0.01.
4. `supplemental_nutrients_g` has only amounts in grams. `label_nutrients` are sorted by
   name and `estimated_nutrients` by key (see `shared/nutrients`); both are `[]` without
   any, and neither is in the CSV or Markdown file.
5. Water counted from another app has a `source`, that app's name. Fud AI's own has none,
   and neither app writes `null` there. An import keeps it, so such water is never written
   to Apple Health or Health Connect again.
6. `csvRows` and `markdownRows` are the rows of the first three foods. A CSV field with
   a comma, a quote or a line break is quoted. In Markdown, `|` becomes `/`.
7. Importing either file and exporting it again gives the same entries. The totals are
   then those of the rounded amounts, so they can differ by a little. Body weight is
   not imported.

## Importing (`file`, `imports`)

Each case is `file`, with `edits` (`[text, replacement]`) made to it. Both are written
with `'` for `"` to be readable. Without `expected` the whole file is refused, and
nothing is imported.

1. The app has to be "Fud AI", in any case, and the format 1.x. Unknown fields are
   ignored, and `null` is the same as leaving an optional field out.
2. Dates are Gregorian (`2026-08-05`) and times are the phone's (`12:30`), in its
   `zone`. A month, a day or an hour may have one digit (`2026-8-5`), and a time may
   have seconds. A day outside the file's range, or a date or time that doesn't exist, is an
   error. A time the clocks skipped moves on by as much as they did, and one that came
   twice is the first.
3. A food needs a name, calories, macros, a time and a source. Nothing may be negative.
   A food id that isn't a UUID is replaced by a new one; water has to have a real one.
   Calories and millilitres are whole numbers, however they are written.
4. `entries` are `[name, kcal, meal, instant, edited by hand]`, `water` is
   `[ml, instant]`, null when the file has none at all.

## Into the diary (`merges`, `waterMerges`)

1. Replacing removes everything in the file's range. An imported entry that was in the
   diary keeps that one's id, photo and product details. It is matched by id, or else
   by day, minute, meal and name, whatever the name's case. Each entry matches once.
2. An id that is already taken is replaced by a new one (`new`).
3. Adding keeps everything and gives each imported entry a new id.
4. Water is replaced the same way, but only by a file that has water in it, so an old
   file doesn't delete it.
5. Rows are `[id, name, time, meal]`, results `[id, name, entry whose photo it has]`.
   For water they are `[id, time, ml]` and `[id, ml]`.
