#!/usr/bin/env python3
"""Rebuild the bundled USDA reference foods and check the shared matching examples.

The apps replace an AI estimate with USDA values only when the model's "usda"
name matches one generic food without ambiguity (#762). This script is the
reference for that matching: shared/reference-foods/README.md describes the
rules, and both apps are tested against shared/reference-foods/examples.json.
"""

import argparse
import csv
import hashlib
import io
import json
import math
import re
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CATALOG = ROOT / "ios/calorietracker/Resources/ReferenceFoods/reference_foods.tsv"
EXAMPLES = ROOT / "shared/reference-foods/examples.json"
ARCHIVE_SHA = "b80817294b8850530aaedf2e515c02593b1824f763a0ff356e5c2081643e6fd0"
ARCHIVE_ROOT = "FoodData_Central_sr_legacy_food_csv_2018-04"

# Baby foods are not what an adult diary logs and only add near-duplicate names.
EXCLUDED_CATEGORIES = {"3"}

# Column name -> USDA nutrient id. Every amount is per 100 g edible portion, in the
# unit the apps already store: kcal, grams, then mg and µg as listed in the README.
MACROS = [("kcal", 1008), ("protein", 1003), ("fat", 1004), ("carbs", 1005)]
NUTRIENTS = [
    ("fiber", 1079),
    ("sugar", 2000),
    ("saturated_fat", 1258),
    ("monounsaturated_fat", 1292),
    ("polyunsaturated_fat", 1293),
    ("trans_fat", 1257),
    ("cholesterol", 1253),
    ("caffeine", 1057),
    ("potassium", 1092),
    ("calcium", 1087),
    ("iron", 1089),
    ("magnesium", 1090),
    ("zinc", 1095),
    ("vitamin_a", 1106),
    ("vitamin_c", 1162),
    ("vitamin_d", 1114),
    ("vitamin_b12", 1178),
    ("vitamin_e", 1109),
    ("vitamin_k", 1185),
    ("folate", 1177),
]
# The apps keep these in `supplementalNutrients` rather than a field of their own, and
# round them to three decimals: one food often has only hundredths of a milligram.
MICRONUTRIENTS = [
    ("thiamin", 1165),
    ("riboflavin", 1166),
    ("niacin", 1167),
    ("pantothenic_acid", 1170),
    ("vitamin_b6", 1175),
    ("choline", 1180),
    ("phosphorus", 1091),
    ("selenium", 1103),
    ("copper", 1098),
    ("manganese", 1101),
]
# omega_3 = ALA + EPA + DHA (+ DPA when listed). SR Legacy lists ALA for a quarter
# of its foods, so undifferentiated 18:3 stands in for it elsewhere.
ALA, ALA_FALLBACK, EPA, DHA, DPA = 1404, 1270, 1278, 1272, 1280
NUTRIENT_COLUMNS = [n for n, _ in NUTRIENTS + MICRONUTRIENTS] + ["omega_3"]
COLUMNS = ["fdc_id", "description"] + [n for n, _ in MACROS] + NUTRIENT_COLUMNS

STOPWORDS = {"and", "or", "of", "the", "a"}
MAX_ENERGY_RATIO = 1.25
LOW_ENERGY = 20.0
LOW_ENERGY_SPREAD = 5.0
MACRO_SPREAD_GRAMS = 2.0
MACRO_SPREAD_SHARE = 0.25
DENSITY_SLACK = 15.0
DENSITY_MIN_RATIO = 0.5
DENSITY_MAX_RATIO = 2.0


# --- Matching rules (mirrored by ReferenceFoodCatalog on iOS and Android) ---


def stem(token):
    if len(token) > 3 and token.endswith("ies"):
        return token[:-3] + "y"
    if len(token) > 3 and token.endswith("oes"):
        return token[:-2]
    if len(token) > 3 and token.endswith("s") and not token.endswith("ss") and not token.endswith("us"):
        return token[:-1]
    return token


def tokens(text):
    """Lowercase ASCII letters and digits, split on everything else, stemmed, in order."""
    lowered = "".join(chr(ord(c) + 32) if "A" <= c <= "Z" else c for c in text)
    return [stem(t) for t in re.split(r"[^a-z0-9]+", lowered) if t and t not in STOPWORDS]


def without_parentheses(text):
    """Drops each "(...)" group; an unclosed "(" drops the rest of the text."""
    out, depth = [], 0
    for c in text:
        if c == "(":
            depth += 1
        elif c == ")":
            depth = max(0, depth - 1)
        elif depth == 0:
            out.append(c)
    return "".join(out)


class Food:
    def __init__(self, fdc_id, description, values):
        self.fdc_id = fdc_id
        self.description = description
        self.values = values
        plain = without_parentheses(description)
        self.core = tokens(plain)
        self.core_set = set(self.core)
        self.all_set = set(tokens(description))
        self.head = set(tokens(plain.split(",")[0]))


def consistent(foods):
    """True when every candidate would give about the same calories and macros."""
    energies = [f.values["kcal"] for f in foods]
    low, high = min(energies), max(energies)
    if low < LOW_ENERGY:
        if high - low > LOW_ENERGY_SPREAD:
            return False
    elif high / low > MAX_ENERGY_RATIO:
        return False
    for macro in ("protein", "fat", "carbs"):
        amounts = [f.values[macro] for f in foods]
        if max(amounts) - min(amounts) > max(MACRO_SPREAD_GRAMS, MACRO_SPREAD_SHARE * max(amounts)):
            return False
    return True


def match(foods, query):
    wanted = set(tokens(query))
    if not wanted:
        return None
    covering = [f for f in foods if wanted <= f.all_set]
    candidates = [f for f in covering if f.head and f.head <= wanted] or covering
    if not candidates:
        return None

    def rank(food):
        extras = food.core_set - wanted
        positions = sum(
            food.core.index(token) if token in food.core_set else len(food.core) for token in wanted
        )
        return (len(extras), 1 if "with" in extras else 0, positions, food.fdc_id)

    best = min(candidates, key=rank)
    if not (best.core_set - wanted) or consistent(candidates):
        return best
    return None


def density_plausible(ai_per_100g, reference_per_100g):
    if abs(reference_per_100g - ai_per_100g) <= DENSITY_SLACK:
        return True
    if ai_per_100g <= 0:
        return False
    return DENSITY_MIN_RATIO <= reference_per_100g / ai_per_100g <= DENSITY_MAX_RATIO


def round_tenth(value):
    return math.floor(value * 10 + 0.5) / 10


def round_thousandth(value):
    return math.floor(value * 1000 + 0.5) / 1000


def round_whole(value):
    return int(math.floor(value + 0.5))


def sequential_sum(values):
    """Left-to-right addition, like the apps' `+=` loops. Python 3.12+ `sum()` compensates
    float rounding, which can move a total across a rounding boundary (688.4 vs 688.5)."""
    total = 0
    for value in values:
        total += value
    return total


def matched_food(foods, query, grams, calories):
    if not isinstance(query, str) or not query.strip() or not grams or grams <= 0:
        return None
    food = match(foods, query)
    if food and density_plausible(calories / grams * 100, food.values["kcal"]):
        return food
    return None


def apply_reference(foods, response):
    """What the apps must return for a well-formed model response."""
    fine = {n for n, _ in MICRONUTRIENTS}
    result = {"referenceFood": None, "ingredients": []}
    nutrients = {n: response.get(n) for n in NUTRIENT_COLUMNS}
    portions = []
    ingredients = response.get("ingredients") or []
    if ingredients:
        for item in ingredients:
            grams = item["grams"]
            food = matched_food(foods, item.get("usda"), grams, item["calories"])
            if food:
                portions.append((food, grams))
                row = {
                    "calories": round_whole(food.values["kcal"] * grams / 100),
                    "protein": round_tenth(food.values["protein"] * grams / 100),
                    "carbs": round_tenth(food.values["carbs"] * grams / 100),
                    "fat": round_tenth(food.values["fat"] * grams / 100),
                    "referenceFood": food.description,
                }
            else:
                row = {k: item[k] for k in ("calories", "protein", "carbs", "fat")}
                row["calories"] = round_whole(row["calories"])
                row["referenceFood"] = None
            result["ingredients"].append(row)
        for key in ("calories", "protein", "carbs", "fat"):
            result[key] = sequential_sum(row[key] for row in result["ingredients"])
        complete = len(portions) == len(ingredients)
    else:
        grams = response.get("serving_size_grams")
        food = matched_food(foods, response.get("usda"), grams, response["calories"])
        for key in ("calories", "protein", "carbs", "fat"):
            result[key] = response[key]
        complete = food is not None
        if food:
            portions.append((food, grams))
            result["referenceFood"] = food.description
            result["calories"] = round_whole(food.values["kcal"] * grams / 100)
            for key in ("protein", "carbs", "fat"):
                result[key] = round_tenth(food.values[key] * grams / 100)
    if complete:
        for name in NUTRIENT_COLUMNS:
            if all(food.values.get(name) is not None for food, _ in portions):
                total = sequential_sum(food.values[name] * grams / 100 for food, grams in portions)
                nutrients[name] = round_thousandth(total) if name in fine else round_tenth(total)
    result["nutrients"] = nutrients
    return result


# --- Building the catalog ---


def read_table(archive, name):
    with archive.open(f"{ARCHIVE_ROOT}/{name}.csv") as file:
        yield from csv.DictReader(io.TextIOWrapper(file, encoding="utf-8-sig"))


def number(value):
    """The shortest text that parses back to the same double on every platform."""
    return repr(float(value)).removesuffix(".0")


def build_rows(archive_path):
    if hashlib.sha256(archive_path.read_bytes()).hexdigest() != ARCHIVE_SHA:
        raise ValueError("Not the pinned USDA SR Legacy April 2018 ZIP")
    wanted = {i for _, i in MACROS + NUTRIENTS + MICRONUTRIENTS} | {ALA, ALA_FALLBACK, EPA, DHA, DPA}
    amounts = {}
    with zipfile.ZipFile(archive_path) as archive:
        for row in read_table(archive, "food_nutrient"):
            nutrient = int(row["nutrient_id"])
            if nutrient in wanted and row["amount"] != "":
                amounts.setdefault(row["fdc_id"], {})[nutrient] = float(row["amount"])
        foods = [
            row for row in read_table(archive, "food") if row["food_category_id"] not in EXCLUDED_CATEGORIES
        ]
    rows = []
    for food in sorted(foods, key=lambda f: int(f["fdc_id"])):
        found = amounts.get(food["fdc_id"], {})
        if any(i not in found for _, i in MACROS):
            continue
        description = " ".join(food["description"].split())
        if "\t" in description or not tokens(description):
            raise ValueError(f"Unusable description for {food['fdc_id']}")
        values = [number(found[i]) for _, i in MACROS]
        values += [number(found[i]) if i in found else "" for _, i in NUTRIENTS + MICRONUTRIENTS]
        ala = found.get(ALA, found.get(ALA_FALLBACK))
        if ala is not None and EPA in found and DHA in found:
            values.append(number(round(ala + found[EPA] + found[DHA] + found.get(DPA, 0.0), 4)))
        else:
            values.append("")
        rows.append([food["fdc_id"], description] + values)
    return rows


def catalog_text(rows):
    lines = ["\t".join(COLUMNS)] + ["\t".join(row) for row in rows]
    return "\n".join(lines) + "\n"


def load_catalog(text):
    lines = text.split("\n")
    if lines[0].split("\t") != COLUMNS:
        raise ValueError("Unexpected catalog columns")
    foods = []
    for line in lines[1:]:
        if not line:
            continue
        cells = line.split("\t")
        values = {name: (float(cell) if cell else None) for name, cell in zip(COLUMNS[2:], cells[2:])}
        foods.append(Food(int(cells[0]), cells[1], values))
    return foods


def expected_examples(foods, examples):
    by_id = {f.fdc_id: f for f in foods}
    for case in examples["tokens"]:
        case["tokens"] = tokens(case["text"])
    for case in examples["matches"]:
        food = match(foods, case["query"])
        case["fdcId"] = food.fdc_id if food else None
        case["description"] = food.description if food else None
    for case in examples["density"]:
        case["plausible"] = density_plausible(case["ai"], case["reference"])
    for case in examples["responses"]:
        case["expected"] = apply_reference(foods, case["response"])
    assert all(f.fdc_id in by_id for f in foods)
    return examples


def dump(examples):
    return json.dumps(examples, indent=2, ensure_ascii=False) + "\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path, nargs="?", help="Pinned USDA SR Legacy CSV ZIP")
    parser.add_argument("--check", action="store_true", help="Fail when committed files are out of date")
    args = parser.parse_args()

    stale = []
    if args.archive:
        text = catalog_text(build_rows(args.archive))
        if args.check:
            if not CATALOG.exists() or CATALOG.read_text(encoding="utf-8") != text:
                stale.append(str(CATALOG.relative_to(ROOT)))
        else:
            CATALOG.parent.mkdir(parents=True, exist_ok=True)
            CATALOG.write_text(text, encoding="utf-8")
    foods = load_catalog(CATALOG.read_text(encoding="utf-8"))
    committed = EXAMPLES.read_text(encoding="utf-8")
    examples = dump(expected_examples(foods, json.loads(committed)))
    if args.check:
        if examples != committed:
            stale.append(str(EXAMPLES.relative_to(ROOT)))
    else:
        EXAMPLES.write_text(examples, encoding="utf-8")
    if stale:
        print("Out of date: " + ", ".join(stale), file=sys.stderr)
        return 1
    print(f"{len(foods)} reference foods; examples {'match' if args.check else 'written'}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
