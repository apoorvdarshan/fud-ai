# Calculation Methods

The texts of the Calculation Methods screen (Settings → Goals & Nutrition), which explains every calculation Fud AI
makes and names its sources. Apple requires sources for health calculations (guideline 1.4.1).

- `text/<language>.json` holds the texts. Keys are the same in every language. A text that names Apple Health or
  Health Connect is written once per platform, as `key.ios` and `key.android`.
- `python3 scripts/build_calculation_methods.py` writes `ios/calorietracker/CalculationMethods.xcstrings` and
  `android/app/src/main/res/values*/calculation_methods.xml`. Don't edit those by hand. It fails when a language misses
  a text or a formula has other numbers than the English one; `--check` also fails when a written file is out of date.
- The order of the cards and their sources are in each app: `CalculationMethodsView.swift` and
  `CalculationMethodsScreen.kt`. Keep the two the same.

When a formula, limit or data source changes in the apps, change its card here in the same commit. Only describe what
the code does, and only cite a source for what it says; a value we chose ourselves is called our own.
