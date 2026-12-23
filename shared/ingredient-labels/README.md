# Ingredient labels and allergens

Rules for showing a scanned product's ingredient label as a list, and for telling
whether a food fits the allergens someone listed. Both apps implement them, and
their tests read `examples.json`. An allergen that isn't found is never shown as
safe.

## The label as a list (`labels`)

1. A heading in one of the app's languages ("Ingredients:", "原材料：") is dropped.
2. The first sentence is the list, split at commas and semicolons of any script. A
   comma inside brackets or between two digits (`8,7%`) does not split. Entries lose
   extra spaces and a full stop at the end, and empty ones are left out.
3. A sentence ends at a full stop outside brackets, followed by a space and a
   capitalised word, a line break, or a statement such as "may contain" in any
   language the app knows, whatever its case. "vit. C" and "8.7%" are no ends.
4. Later sentences are notes, kept whole.
5. With fewer than 2 or more than 60 entries the label stays one paragraph, exactly
   as it was. A blank label shows nothing.
6. An underscore pair marks an allergen, as in Open Food Facts' `_milk_`. A stray
   underscore is dropped. In the examples the marks are kept to show what is bold.
7. `flagged` are the entries, notes or paragraph that mention one of `sensitivities`.

## Allergen marks from Open Food Facts (`markings`)

`[plain label, label with <span class="allergen"> tags, result]`. The tags become
underscore pairs around the word, without the spaces and punctuation at its ends.
When the two labels don't say the same, or there is none with tags, the plain label
is used.

## Allergen names (`names`, `fromModel`)

1. `[name, allergen]`: a whole name in any of the app's languages stands for one of 15
   allergens. Case, accents, vowel marks and a language prefix (`en:milk`) don't
   matter, and `ß` is `ss`. A name with more words in it is not a match.
2. From the AI model only the 15 English names count, once each.

## Does this food contain it? (`checks`)

Evidence is tried in this order, and the first that matches is the answer:

1. the product's declared allergens: `declared`
2. its trace warnings: `mayContain`
3. a category in either ("tree nuts") for someone who listed one of its foods
   ("almond"): `possible`
4. the label's text, the model's allergens, the ingredients' names, the food's name:
   `possible`

Otherwise it is `unknown`. Words match whole, with or without a final "s": "egg" is
not in "eggplant". Another food of the same category is no match: cashews say nothing
about almonds. Someone who listed gluten also matches wheat, rye, barley and oats.
