# USDA reference values for AI estimates

An optional setting (off by default) lets both apps replace an AI estimate's
calories and macros with values from USDA FoodData Central, calculated from the
weight the model estimated (#762). The data ships inside the app: no key, no
network request, and nothing more is sent to the AI provider than before.

The model still decides what the food is and how much of it there is. The
database only supplies the nutrition per 100 g, and only when the food the
model named matches one USDA food without ambiguity. Anything else keeps the
model's own numbers.

## Data

`ios/calorietracker/Resources/ReferenceFoods/reference_foods.tsv` is bundled by
both apps (Android reads the same file as an asset). It holds 7,448 foods from
[USDA FoodData Central SR Legacy, April 2018](https://fdc.nal.usda.gov/download-datasets/),
which is in the public domain ([licensing and attribution](https://fdc.nal.usda.gov/faq/)).
Baby foods are left out.

The file is UTF-8 with `\n` line ends and tab-separated columns. The first line
names the columns. Every amount is per 100 g edible portion; an empty cell means
USDA lists no value.

| Column | Unit | USDA nutrient |
| --- | --- | --- |
| `fdc_id`, `description` | | The FoodData Central id and USDA's own description |
| `kcal` | kcal | 1008 |
| `protein`, `fat`, `carbs` | g | 1003, 1004, 1005 |
| `fiber`, `sugar` | g | 1079, 2000 |
| `saturated_fat`, `monounsaturated_fat`, `polyunsaturated_fat`, `trans_fat` | g | 1258, 1292, 1293, 1257 |
| `cholesterol`, `caffeine` | mg | 1253, 1057 |
| `potassium`, `calcium`, `iron`, `magnesium`, `zinc` | mg | 1092, 1087, 1089, 1090, 1095 |
| `vitamin_a`, `vitamin_d`, `vitamin_b12`, `vitamin_k`, `folate` | µg | 1106, 1114, 1178, 1185, 1177 |
| `vitamin_c`, `vitamin_e` | mg | 1162, 1109 |
| `thiamin`, `riboflavin`, `niacin`, `pantothenic_acid`, `vitamin_b6` | mg | 1165, 1166, 1167, 1170, 1175 |
| `choline`, `phosphorus`, `copper`, `manganese` | mg | 1180, 1091, 1098, 1101 |
| `selenium` | µg | 1103 |
| `omega_3` | g | ALA (1404, or undifferentiated 18:3, 1270, where ALA is not listed) + EPA 1278 + DHA 1272 + DPA 1280 |

Sodium and added sugar are deliberately not taken from the database. Cooking
salt is not something a database entry can know, and SR Legacy has no added
sugar values, so both stay the model's estimate. Biotin and iodine have no
column because SR Legacy lists them for no food.

Rebuild or verify with the pinned USDA ZIP (6 MB), without any API key:

```sh
curl --fail --location -o /tmp/fud-usda-sr-legacy.zip \
  https://fdc.nal.usda.gov/fdc-datasets/FoodData_Central_sr_legacy_food_csv_2018-04.zip
python3 scripts/build_reference_foods.py /tmp/fud-usda-sr-legacy.zip --check
```

Omit `--check` to rewrite the catalog and the expected values in
`examples.json`. Without the ZIP the script only rechecks or rewrites the
examples against the committed catalog.

## What the model is asked for

While the setting is on, the food-analysis prompts also ask for a `"usda"`
string on the whole food and on each ingredient: the closest generic SR Legacy
description, in English, with its preparation state. The model is told to
return `""` for branded or packaged products, mixed or restaurant dishes,
values it read from a label, menu or screen, and whenever it is unsure. With
the setting off the prompts are unchanged.

## Matching a name

`scripts/build_reference_foods.py` is the reference implementation. Both apps
implement the same rules and their tests read `examples.json`.

**Tokens.** Lowercase the ASCII letters A to Z and leave every other character
as it is. Split on every character that is not `a`–`z` or `0`–`9`. Drop empty
pieces and the words `and`, `or`, `of`, `the`, `a`. Then stem each token, using
the first rule that applies to a token longer than three characters:

1. ends in `ies`: replace that with `y` (`berries` → `berry`)
2. ends in `oes`: drop `es` (`tomatoes` → `tomato`)
3. ends in `s` but not `ss` or `us`: drop the `s` (`beans` → `bean`)

**Each food** has three token sets, taken from its description:

- *all*: the tokens of the whole description.
- *core*: the tokens after removing every `(...)` group (an unclosed `(`
  removes the rest). Its order matters for ranking.
- *head*: the tokens of the core text before its first comma, such as `oil`
  for "Oil, olive, salad or cooking".

**Candidates.** Take the token set of the name. An empty set matches nothing.
The foods whose *all* set contains every name token *cover* the name. Use the
covering foods whose *head* is a non-empty subset of the name tokens; if there
are none, use every covering food. No candidates means no match.

**Best candidate.** The smallest of this tuple wins:

1. the number of *extras*: core tokens that are not in the name
2. `1` if `with` is one of the extras, otherwise `0` (plain beats "with salt")
3. the sum, over the name tokens, of the token's first position in the core
   list, counting a token that is only inside parentheses as the core length
4. the `fdc_id`

**Accepting it.** The best candidate is accepted when it has no extras. It is
also accepted when the candidates agree with each other, meaning all of these
hold across every candidate:

- energy: if the lowest is under 20 kcal, highest − lowest ≤ 5 kcal; otherwise
  highest ÷ lowest ≤ 1.25
- protein, fat and carbs, each on its own: highest − lowest ≤
  max(2 g, 25% of the highest)

Otherwise the name is ambiguous ("Chicken, cooked" covers 134 to 502 kcal) and
there is no match.

## Applying a match

A match is used only when the model's own energy density is plausible for that
food. With `ai = calories ÷ grams × 100`, from the model's own calories before
any rounding, and `reference` the food's kcal, the
match is kept when `|reference − ai| ≤ 15`, or when `ai > 0` and
`0.5 ≤ reference ÷ ai ≤ 2`. This is what stops raw rice (365 kcal) from being
applied to a cooked portion (130 kcal).

Amounts are `per100g × grams ÷ 100`. Calories are rounded to a whole number
with `floor(x + 0.5)`; grams and nutrients to one decimal with
`floor(x × 10 + 0.5) ÷ 10`. The ten nutrients kept in `supplementalNutrients` (below)
round to three decimals with `floor(x × 1000 + 0.5) ÷ 1000`, because one food often
has only hundredths of a milligram of them.

- **A meal with ingredients.** Each ingredient with a non-blank `usda` name and
  a weight above zero is matched on its own. The weight must be one the model
  listed: a weight the parser had to estimate from the calories is not used. A
  matched ingredient takes its
  calories, protein, carbs and fat from the database and remembers the USDA
  description. The meal totals are the sum of the ingredients, as before. The
  meal-level `usda` name is ignored.
- **A single food** (the response lists no ingredients) is matched on the
  meal-level name and the response's `serving_size_grams`, which must be
  present and above zero. A meal whose ingredient list was dropped as
  unreliable is not a single food and keeps the model's numbers.
- **Other nutrients** are replaced only when everything was matched: every
  ingredient, or the single food. Each nutrient in the table above is then the
  sum of `per100g × grams ÷ 100` over the matched foods, rounded once at the
  end, and only if every one of those foods lists that nutrient. Otherwise it
  stays the model's value.
- **Thiamin to manganese** (`thiamin`, `riboflavin`, `niacin`, `pantothenic_acid`,
  `vitamin_b6`, `choline`, `phosphorus`, `selenium`, `copper`, `manganese`) follow the
  same rule. The apps have no field for them: they go in the food's
  `supplementalNutrients` map in the unit of the table, under the column's name, except
  `pantothenicAcid` and `vitaminB6`. No other key of that map is touched.

Sums add plain doubles from left to right, in the order of the ingredients,
with no compensated summation, so a total that lands near a rounding boundary
rounds the same way in the apps and in the generator.

The stored USDA description on an ingredient is what the review and edit
screens use to show the "USDA" mark. Editing an ingredient's name, calories or
macros by hand removes it; changing only the weight keeps it. A matched single
food that is added to a meal as an ingredient carries its description along.

## Examples

`examples.json` has four lists. The apps' tests check all of them against the
bundled catalog:

- `tokens`: `text` → `tokens`
- `matches`: `query` → `fdcId` and `description`, or `null` for no match
- `density`: `ai` and `reference` kcal per 100 g → `plausible`
- `responses`: a model `response` → the `expected` meal calories and macros,
  each ingredient's values and `referenceFood`, the meal-level `referenceFood`
  for a single food, and the `nutrients` by column name (`null` when neither the
  model nor USDA gives one). Compare numbers with a tolerance of 0.000001.
