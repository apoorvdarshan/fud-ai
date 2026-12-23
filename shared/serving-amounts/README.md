# Serving amounts

Rules for typing how much was eaten, splitting a recipe into servings and changing
an ingredient's weight. Both apps implement them, and their tests read
`examples.json`.

## Typed amounts (`amounts`, `operators`, `operations`)

1. An amount is a sum: `+`, `-` (or `−`), `*` (or `×`) and `/` (or `÷`), with `*`
   and `/` before `+` and `-`, left to right. Numbers may have a sign. Spaces are
   ignored between numbers, not inside them.
2. The decimal separator is `.` or the one of the user's language. There is no
   thousands separator, so `1,234` is not an amount in English.
3. Anything else, including an unfinished sum or division by zero, is no amount.
4. Tapping an operator adds it, replacing one already at the end. It does nothing
   to an empty field.
5. A leading sign is not an operation.

## Asking the model again for units (`repairs`)

A second request for serving units is only made when the first answer had no usable
ones, the weight is known, and calories and macros are all zero (water, black
coffee). Otherwise it would keep the user waiting for nothing.

## A recipe that makes N servings (`splitAvailable`, `loggedPortions`, `splits`, `splitEdits`)

1. The control needs at least 2 ingredients and a known weight above zero. An entry
   that already has a "serving" unit is a portion, not a recipe.
2. Servings go from 1 to 50. One serving is the total weight ÷ servings. It becomes
   the first unit, replaces any other "serving" unit, whatever its case or spacing,
   and one of it is selected.
3. Editing the ingredients of a portion that is `scale` of the recipe scales them
   back up by `1 / scale` and splits the new recipe into the same servings. The
   selected unit stays, and falls back to grams if it is gone. The amount is
   recalculated to the portion on screen.
4. Without a split (1 serving), a valid scale or a weight, nothing is kept.

An amount is shown with up to 2 decimals below 10 and 1 from there on, halves up,
without trailing zeros (`shown`).

## A new weight for an ingredient (`portions`)

Calories and macros scale with the weight and are not rounded. Weights must be
above zero, and results finite, not negative and below 2,147,483,647.
