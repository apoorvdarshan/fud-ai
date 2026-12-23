# Vitamins, minerals and what a label prints

The rules both apps follow for the nutrients beyond calories and macros. Their tests
read `examples.json`.

## Where a food keeps them

`FoodEntry` has a field of its own for the older nutrients, such as `vitaminK`. Every
other nutrient is in its map, `supplementalNutrients`, so it is saved, scaled, shared
and backed up with the food. The keys of the map are:

| Key | Value |
| --- | --- |
| `creatine` … `hmb`, `leucine` … | grams (supplements and amino acids) |
| `thiamin`, `riboflavin`, … (`nutrients`) | the amount in the nutrient's own `unit` |
| `label.<unit>.<name>`, like `label.mcg.Chromium` | something else the label prints, in that unit |
| `estimated.<jsonKey>`, like `estimated.vitamin_k` | always `1`: the AI filled this one in later |

1. A missing key means nobody knows; `0` means there is none. Neither is ever turned
   into the other.
2. The amounts scale with the food. The new vitamins and minerals and `label.` amounts
   round to 0.001, like amino acids. `estimated.` marks don't scale or round, and when
   one is there matters, not its value.
3. Anything that lists or adds up the map has to know the key: a `label.` or
   `estimated.` key is never shown as it is, and never called grams.

## The nutrients (`nutrients`)

`jsonKey` is the key in the AI's answer (`<jsonKey>_per_100g` for a label) and
`exportKey` the one in a diary file. The default goals are the US Daily Values.

Biotin and iodine have `estimated: false`: guesses for them are poor, so the AI only
reports them from a label or a description. The lists show them only when a food has
them.

## Goals (`goals`)

Goals are saved as whole numbers. Five nutrients need tenths, so theirs are saved times
`goalScale`: `[nutrient, saved, goal]`. Everything outside the saved goals uses the real
amount, 1.2 mg. The AI isn't asked for goals for the new nutrients.

## Unknown and none

- A day's amount is unknown, "—", when foods were logged and none of them has the
  nutrient. Otherwise it is the sum, and none is "0". An empty day is 0.
- The averages in Progress leave out a nutrient that no food in the range has.
- Supplements are only listed when a food of that day has more than 0, or when the
  supplement has a goal.

## Amounts (`amounts`)

The new vitamins and minerals, and `label.` amounts, show two decimals below 1 and one
from there, halves up, without trailing zeros. The review and edit pages of a food show
every nutrient this way. Elsewhere the other nutrients keep their format.

## What else a label prints (`labelNutrients`)

`other_nutrients` in the AI's answer (`other_nutrients_per_100g` for a label) becomes
`label.` keys, times `factor`.

1. The unit is `g`, `mg`, `mcg` or `IU`. `µg`, `μg` and `ug` are `mcg`, in any case and
   with spaces around it. Anything else is left out.
2. The amount is a number above 0, or text that is one.
3. Line breaks and repeated spaces in a name become one space. A name is 1 to 60
   characters. When a name comes twice, in any case, the first is kept.
4. A nutrient that has its own field is left out (`knownNames`, not `otherNames`).
   Compare the name in lowercase with only `a`–`z` and `0`–`9` kept, after dropping
   anything in parentheses.
   Amino acids are kept, because the app only estimates them when that is switched on.
5. A food keeps the first 20.

They are listed by name under "Also on the Label", on the food and for the day, where
the same name and unit add up.

## Estimating what is missing (`estimable`, `estimatePrompt`, `estimates`)

"Estimate Missing Nutrients" is offered when a food lacks any `estimable` nutrient. It
sends `food.missing_nutrients`, without a photo, and costs what any AI request does.

1. The app asks for the missing ones only, in the order of `estimable`. `known` lists
   the ones the food has in that order. Numbers have up to 3 decimals and no trailing
   zeros.
2. Only the keys asked for are read. An answer has to be a number of 0 or more, or text
   that is one. Known values never change.
3. With the weight known, an amount heavier than the food is left out.
4. Saturated, mono-, polyunsaturated and trans fat and omega-3 are at most the fat,
   sugar at most the carbs, and added sugar at most the sugar (then the carbs).
5. Each value filled in gets its `estimated.` mark. Changing the value by hand removes
   the mark.

Diary files list the marks as `estimated_nutrients` and the label's extras as
`label_nutrients`; see `shared/diary-files/README.md`.
