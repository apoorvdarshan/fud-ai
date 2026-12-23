---
name: fud-ai
description: Log meals in the Fud AI calorie tracker app. Use when someone says what they ate, or shares a food photo or nutrition label, and wants it logged, tracked or added in Fud AI. Works out the nutrition and gives a link that opens the meal in the app on iPhone or Android.
license: MIT
---

# Log a meal in Fud AI

Fud AI is a free, open source calorie tracker for iPhone and Android. You work out the meal. The person opens your link and confirms it in the app.

## Steps

1. List the foods they ate. Keep a mixed dish, such as a burrito bowl, as one food.
2. Work out the portion in grams, then the calories, protein, carbs and fat **for that portion**, not per 100 g. Use a label's numbers exactly when you have them. Ask a question only when the answer would change the calories a lot. Otherwise make a sensible guess and say what you assumed.
3. Make the link:
   - If the Fud AI tools are connected, use `search_foods` for plain foods and `create_meal_link` for the link.
   - If not, write the link yourself as shown below.
4. Reply with the link, the total calories and protein, and anything you assumed. Don't say the meal is logged. It is saved only after they confirm it in the app.

## Writing the link yourself

```
https://mcp.fud-ai.app/add?f=White+rice,200g,260kcal,4.8P,57.2C,0.4F&f=Boiled+egg,50g,78kcal,6.3P,0.6C,5.3F&meal=lunch
```

- One `f=` for each food, up to 20, joined with `&`.
- In each `f=`: the name first, then amounts separated by commas. Write `+` for a space in the name, and URL-encode other symbols.
- Required: `kcal`, `P` (protein), `C` (carbs), `F` (fat). The last three are in grams.
- Optional: `g` (portion weight), `fiber`, `sugar` and `satfat` in grams, `sodium` in milligrams. Example: `3.1fiber`.
- Optional at the end: `&meal=` with `breakfast`, `lunch`, `dinner`, `snack` or `other`. Add it only when they said which meal it was.
- Numbers use a dot for decimals and no thousands separator.

On a phone the link opens Fud AI. On a computer it shows a code to scan with the phone.

## Limits

- You can't see their diary, goals or past meals, so don't guess at what they have left today.
- Your numbers are estimates. Don't present them as medical advice.
