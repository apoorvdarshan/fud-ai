# AI prompts

Both apps send the same wording to the AI. It lives in one file,
`ios/calorietracker/Resources/SharedAI/ai_prompts.json`, which iOS bundles and
Android reads as an asset. There is no second copy.

The apps gather the data (profile, meals, evidence) and decide which optional
parts apply. The file holds every sentence the AI reads around that data.

## Format

`templates` maps a name to its lines, joined with `\n`. Inside a line:

| Slot | Meaning |
| --- | --- |
| `{{description}}` | A value the app passes in. |
| `{{> food.nutrients}}` | Another template, filled with the same values. |

Values are inserted as they are and never searched for slots, so a meal note
that contains `{{name}}` stays exactly that.

A rule that several prompts need is its own template, included where it
applies. Write each rule once. An optional part (a meal note, the USDA names)
is also its own template: the app renders it and joins the parts with a blank
line.

A food request is, in this order:

1. `food.text`, `food.photo`, `food.photo_or_label`, `food.photos`,
   `food.photos_progressive` or `label.per_100g`
2. `food.note`, when the user added one to their photos
3. The AR camera's measurements (iOS only, written in `PortionScale.swift`)
4. `food.language`, then `food.allergens`
5. `food.usda_names`, only with USDA Reference Values on, never for a label
6. `food.amino_acids` or `label.amino_acids`, only with that setting on

The on-device models have small context windows, and Gemma gets these same
prompts within 4,096 tokens for the prompt, photos and answer together. Keep
additions short. Apple Intelligence has its own instructions in
`OnDeviceFoodService.swift`.

JSON keys and shapes are a contract with both parsers: `GeminiService.swift`
and `FoodAnalysis.kt`. Change those together.

## Loading

`AIPrompts.swift` and `AiPrompts.kt` are small and behave alike. A missing
template, a slot without a value, or a value no slot uses stops a debug build
and every test. A release build logs it and leaves that part out.

## Changing a prompt

Edit the JSON, then run:

```bash
python3 scripts/build_ai_prompt_examples.py
```

It rewrites the expected texts in `examples.json`, and says when a slot has no
sample or a template is no longer used. Add new samples to `samples` by hand.
`AIPromptsTests` on iOS and `AiPromptsTest` on Android render every template and
compare it with that file.
