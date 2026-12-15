#!/usr/bin/env python3
"""Reference implementation of Fud AI's diet quality score and health age estimate.

The iOS and Android apps implement the rules in shared/health-insights/README.md. This script is the
executable form of those rules: it writes the shared test vectors, and both apps' unit tests read a copy.

    python3 scripts/health_insights_reference.py            rewrite the vectors and both copies
    python3 scripts/health_insights_reference.py --check    fail when a file differs from what the rules give
"""
import json
import math
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CANONICAL = ROOT / "shared/health-insights/vectors.json"
COPIES = [ROOT / "ios/calorietrackerTests/HealthInsightsVectors.json",
          ROOT / "android/app/src/test/resources/health_insights_vectors.json"]

# ---------------------------------------------------------------- diet quality
MIN_DAY_KCAL = 500           # a day with less logged energy is not scored
MIN_COVERAGE = 0.6           # share of the day's energy that must carry a nutrient before it is used
MIN_AVAILABLE_POINTS = 50    # points that must be scoreable before a day gets a score
MIN_SCORED_DAYS = 3          # scored days a period needs
POINTS = {"fiber": 15, "fatQuality": 15, "micronutrients": 20, "protein": 10, "omega3": 5,
          "addedSugar": 15, "saturatedFat": 10, "sodium": 10}
# FDA Daily Values for adults (21 CFR 101.9), per 2,000 kcal.
DAILY_VALUES = {"potassium": 4700.0, "calcium": 1300.0, "iron": 18.0, "magnesium": 420.0, "zinc": 11.0,
                "vitaminA": 900.0, "vitaminC": 90.0, "vitaminD": 20.0, "vitaminE": 15.0, "vitaminK": 120.0,
                "vitaminB12": 2.4, "folate": 400.0}
MIN_MICRONUTRIENTS = 4
NUTRIENTS = ["fiber", "addedSugar", "saturatedFat", "monounsaturatedFat", "polyunsaturatedFat", "transFat",
             "sodium", "omega3"] + list(DAILY_VALUES)
GRADES = [(80, "excellent"), (60, "good"), (40, "fair"), (0, "needsWork")]


def add_up(values):
    """Plain left-to-right addition, as both apps do. (Python 3.12's sum() compensates rounding, which changes the last digit.)"""
    result = 0.0
    for value in values:
        result += value
    return result


def clamp01(x):
    return max(0.0, min(1.0, x))


def ramp(x, zero, full):
    """0 at `zero`, 1 at `full`, linear between; works whichever of the two is larger."""
    return clamp01((x - zero) / (full - zero))


def round_half_up(x):
    return int(math.floor(x + 0.5))


def amount(x):
    """A logged amount: missing, negative or not a number counts as nothing."""
    return x if x is not None and math.isfinite(x) and x > 0 else 0.0


def carried(entry, nutrient):
    """The entry's amount of a nutrient; None when it does not carry it or the value is negative or not a number."""
    x = entry.get(nutrient)
    return x if x is not None and math.isfinite(x) and x >= 0 else None


def round1(x):
    """One decimal, halves away from zero; never returns -0.0."""
    value = math.floor(abs(x) * 10 + 0.5) / 10
    return -value if x < 0 and value != 0 else value


def score_day(entries):
    kcal = float(add_up(amount(e["calories"]) for e in entries))
    if kcal < MIN_DAY_KCAL:
        return {"scored": False, "reason": "tooFewCalories"}
    protein = add_up(amount(e["protein"]) for e in entries)
    carbs = add_up(amount(e["carbs"]) for e in entries)
    fat = add_up(amount(e["fat"]) for e in entries)
    known = {n: 0.0 for n in NUTRIENTS}
    total = {n: 0.0 for n in NUTRIENTS}
    for e in entries:
        for n in NUTRIENTS:
            if carried(e, n) is not None:
                known[n] += amount(e["calories"])
                total[n] += carried(e, n)

    def usable(n):
        return known[n] / kcal >= MIN_COVERAGE

    def per1000(n):
        return total[n] / known[n] * 1000

    parts = {}
    if usable("fiber"):
        parts["fiber"] = clamp01(per1000("fiber") / 14.0)
    if usable("saturatedFat"):
        if usable("monounsaturatedFat") and usable("polyunsaturatedFat"):
            saturated = per1000("saturatedFat")
            unsaturated = per1000("monounsaturatedFat") + per1000("polyunsaturatedFat")
        else:   # estimate unsaturated fat as what is left of total fat, over the entries that carry saturated fat
            carrying = [e for e in entries if carried(e, "saturatedFat") is not None]
            saturated = add_up(carried(e, "saturatedFat") for e in carrying)
            unsaturated = add_up(max(0.0, amount(e["fat"]) - carried(e, "saturatedFat") - (carried(e, "transFat") or 0.0))
                                 for e in carrying)
        if saturated > 0:
            parts["fatQuality"] = ramp(unsaturated / saturated, 1.2, 2.5)
        elif unsaturated > 0:
            parts["fatQuality"] = 1.0
        parts["saturatedFat"] = ramp(per1000("saturatedFat") * 9 / 1000, 0.16, 0.08)
    adequacy = []
    for n, value in DAILY_VALUES.items():
        if total[n] >= value:      # the full Daily Value is already reached, whatever the rest of the day holds
            adequacy.append(1.0)   # (this is how a supplement counts)
        elif usable(n):
            adequacy.append(min(1.0, per1000(n) * 2 / value))
    if len(adequacy) >= MIN_MICRONUTRIENTS:
        parts["micronutrients"] = add_up(adequacy) / len(adequacy)
    energy = 4 * protein + 4 * carbs + 9 * fat
    if energy <= 0:
        energy = kcal
    parts["protein"] = clamp01((4 * protein / energy) / 0.15)
    if usable("omega3"):
        parts["omega3"] = clamp01(per1000("omega3") / 0.8)
    if usable("addedSugar"):
        parts["addedSugar"] = ramp(per1000("addedSugar") * 4 / 1000, 0.26, 0.065)
    if usable("sodium"):
        parts["sodium"] = ramp(per1000("sodium"), 2000.0, 1100.0)
    available = add_up(POINTS[c] for c in parts)
    if available < MIN_AVAILABLE_POINTS:
        return {"scored": False, "reason": "notEnoughDetail"}
    score = 100.0 * add_up(POINTS[c] * parts[c] for c in POINTS if c in parts) / available
    return {"scored": True, "score": score, "rounded": round_half_up(score),
            "components": {c: parts[c] for c in POINTS if c in parts}}


def grade(rounded):
    return next(name for floor, name in GRADES if rounded >= floor)


def score_period(days, minimum=MIN_SCORED_DAYS):
    """`days` is a list of days, each a list of entries."""
    scored = [d for d in map(score_day, days) if d["scored"]]
    if len(scored) < minimum:
        return {"available": False, "scoredDays": len(scored)}
    score = add_up(d["score"] for d in scored) / len(scored)
    components = {}
    for c in POINTS:
        values = [d["components"][c] for d in scored if c in d["components"]]
        if values:
            components[c] = add_up(values) / len(values)
    lowest, gap = None, 1e-9
    for c in POINTS:   # the component costing the most points; the first one wins a tie
        if c in components and POINTS[c] * (1 - components[c]) > gap:
            lowest, gap = c, POINTS[c] * (1 - components[c])
    rounded = round_half_up(score)
    return {"available": True, "scoredDays": len(scored), "score": score, "rounded": rounded, "grade": grade(rounded),
            "components": components, "lowest": lowest}


# ---------------------------------------------------------------- health age
MIN_ADULT_AGE = 18
TOTAL_RANGE = (-8.0, 12.0)
BMI = [(15, 4.0), (17, 2.0), (18.5, 0.5), (20, 0.0), (25, 0.0), (27.5, 1.0), (30, 2.5), (35, 5.0), (40, 8.0), (45, 10.0)]
BODY_FAT_MALE = [(5, 0.0), (20, 0.0), (25, 1.0), (30, 2.5), (35, 5.0), (40, 8.0)]
BODY_FAT_FEMALE = [(12, 0.0), (30, 0.0), (35, 1.0), (40, 2.5), (45, 5.0), (50, 8.0)]
WORKOUT_MINUTES = [(0, 2.0), (60, 0.5), (150, -1.5), (300, -3.0), (450, -3.5)]
STEPS = [(2000, 2.0), (4000, 0.5), (7000, -1.5), (10000, -3.0), (12500, -3.5)]
ACTIVITY_LEVEL = {"sedentary": 1.5, "light": 0.0, "moderate": -1.0, "active": -2.0, "veryActive": -2.5, "extraActive": -2.5}
ACTIVITY_LEVEL_CREDIT = 1.0   # a logged signal can be at most this much worse than the stated activity level
DIET_YEARS_PER_POINT = 0.06
WATER = [(0.25, 0.5), (0.5, 0.0), (1.0, -0.5)]


GUARD_ROUNDING = False   # set while building vectors: no vector may sit on a rounding boundary


def off_boundary(value, scale):
    """Vectors must not sit on a rounding boundary, where two platforms could disagree in the last bit."""
    fraction = (abs(value) * scale + 0.5) % 1
    assert 1e-6 < fraction < 1 - 1e-6, value


def known(value):
    """A logged signal: None when missing, negative or not a number."""
    return value if value is not None and math.isfinite(value) and value >= 0 else None


def interpolate(x, anchors):
    if x <= anchors[0][0]:
        return anchors[0][1]
    for (x0, y0), (x1, y1) in zip(anchors, anchors[1:]):
        if x <= x1:
            return y0 + (y1 - y0) * (x - x0) / (x1 - x0)
    return anchors[-1][1]


def health_age(p):
    age = float(p["ageYears"])
    if age < MIN_ADULT_AGE:
        return {"available": False, "reason": "under18"}
    height, weight = p["heightCm"], p["weightKg"]
    if not (height > 0 and weight > 0):
        return {"available": False, "reason": "missingBody"}
    bmi = weight / (height / 100.0) ** 2
    weight_years, weight_source = interpolate(bmi, BMI), "bmi"
    fat = p.get("bodyFatFraction")
    if fat is not None and bmi >= 25 and 0.02 <= fat <= 0.70:   # a lean build lifts the penalty a high BMI would give
        male, female = interpolate(fat * 100, BODY_FAT_MALE), interpolate(fat * 100, BODY_FAT_FEMALE)
        fat_years = {"male": male, "female": female}.get(p["sex"], (male + female) / 2)
        if fat_years < weight_years:
            weight_years, weight_source = fat_years, "bodyFat"

    stated = ACTIVITY_LEVEL[p["activityLevel"]]
    activity_years, activity_source = stated, "activityLevel"
    logged = []
    workouts, steps = known(p.get("workoutMinutesPerWeek")), known(p.get("stepsPerDay"))
    if workouts is not None:
        logged.append((interpolate(workouts, WORKOUT_MINUTES), "workouts"))
    if steps is not None:
        logged.append((interpolate(steps, STEPS), "steps"))
    if logged:
        best = min(logged, key=lambda pair: pair[0])   # the better signal; workouts win a tie
        if best[0] <= stated + ACTIVITY_LEVEL_CREDIT:
            activity_years, activity_source = best
        else:
            activity_years = stated + ACTIVITY_LEVEL_CREDIT

    diet = known(p.get("dietQualityScore"))
    diet_years = (50.0 - diet) * DIET_YEARS_PER_POINT if diet is not None else 0.0
    water = known(p.get("waterGoalRatio"))
    water_years = interpolate(water, WATER) if water is not None else 0.0

    total = max(TOTAL_RANGE[0], min(TOTAL_RANGE[1], weight_years + activity_years + diet_years + water_years))
    value = max(float(MIN_ADULT_AGE), age + total)
    if GUARD_ROUNDING:
        for number in (weight_years, activity_years, diet_years, water_years, total, value, value - age, bmi):
            off_boundary(number, 10)
    start = p.get("startWeightKg")
    since_start = None
    if start is not None and start > 0:
        since_start = round1(interpolate(bmi, BMI) - interpolate(start / (height / 100.0) ** 2, BMI))
    return {"available": True, "healthAge": round1(value), "wholeYears": round_half_up(value), "difference": round1(value - age),
            "bmi": round1(bmi), "totalYears": round1(total),
            "factors": {"weight": {"years": round1(weight_years), "source": weight_source},
                        "activity": {"years": round1(activity_years), "source": activity_source},
                        "diet": {"years": round1(diet_years), "used": diet is not None},
                        "water": {"years": round1(water_years), "used": water is not None}},
            "sinceStartYears": since_start}


# ---------------------------------------------------------------- vectors
def food(calories, protein, carbs, fat, **nutrients):
    return {"calories": calories, "protein": protein, "carbs": carbs, "fat": fat, **nutrients}


OATS = food(380, 14, 62, 8, fiber=10, addedSugar=0, saturatedFat=1.4, monounsaturatedFat=2.6, polyunsaturatedFat=2.9, sodium=6,
            potassium=400, calcium=55, iron=4.5, magnesium=140, zinc=3.6, omega3=0.1)
SALMON = food(520, 42, 30, 25, fiber=6, addedSugar=0, saturatedFat=4.5, monounsaturatedFat=9, polyunsaturatedFat=8, sodium=480,
              potassium=1100, calcium=90, iron=2.2, magnesium=110, zinc=1.4, vitaminD=14, vitaminB12=4.9, omega3=2.6)
LENTILS = food(460, 26, 70, 7, fiber=19, addedSugar=1, saturatedFat=1.0, monounsaturatedFat=3.2, polyunsaturatedFat=1.6, sodium=520,
               potassium=980, calcium=70, iron=7.4, magnesium=95, zinc=3.1, vitaminC=22, folate=380, vitaminK=30)
YOGURT_FRUIT = food(260, 16, 34, 6, fiber=5, addedSugar=4, saturatedFat=3.1, sodium=85, potassium=520, calcium=310, vitaminC=48)
BURGER = food(850, 38, 60, 50, fiber=3, addedSugar=9, saturatedFat=19, transFat=1.5, sodium=1450, potassium=520, calcium=220, iron=5.1)
FRIES = food(480, 5, 60, 24, fiber=5, addedSugar=0, saturatedFat=4, sodium=420, potassium=800)
SODA = food(210, 0, 54, 0, fiber=0, addedSugar=54, saturatedFat=0, sodium=25)
DOUGHNUT = food(420, 5, 50, 23, fiber=1, addedSugar=24, saturatedFat=10, transFat=0.5, sodium=380)
PIZZA = food(900, 36, 100, 38, fiber=6, addedSugar=8, saturatedFat=16, sodium=2100, calcium=520, iron=5.5)
MANUAL = food(600, 30, 60, 25)                       # typed in with macros only
VITAMIN = food(0, 0, 0, 0, vitaminC=90, vitaminD=20, vitaminB12=2.4, zinc=11, folate=400, vitaminE=15, iron=18, calcium=200)
CHICKEN_RICE = food(640, 48, 72, 14, fiber=3, addedSugar=0, saturatedFat=3.2, sodium=610, potassium=720, iron=2.4, zinc=2.6)
AVOCADO_TOAST = food(410, 11, 38, 25, fiber=11, addedSugar=2, saturatedFat=3.6, monounsaturatedFat=15, polyunsaturatedFat=3.4,
                     sodium=390, potassium=760, magnesium=60, vitaminE=3.2, vitaminK=28, folate=120)
NO_FAT = food(520, 4, 126, 0, fiber=2, addedSugar=60, saturatedFat=0, sodium=40)

DAYS = {
    "whole foods day": [OATS, SALMON, LENTILS, YOGURT_FRUIT],
    "fast food day": [BURGER, FRIES, SODA, DOUGHNUT],
    "mixed day": [OATS, PIZZA, YOGURT_FRUIT],
    "macros only, no detail": [MANUAL, MANUAL, MANUAL],
    "too little logged": [YOGURT_FRUIT, VITAMIN],
    "half the energy has no detail": [OATS, YOGURT_FRUIT, MANUAL],
    "most energy has detail (above the 60% line)": [OATS, SALMON, LENTILS, MANUAL],
    "multivitamin lifts micronutrients": [CHICKEN_RICE, FRIES, YOGURT_FRUIT, VITAMIN],
    "the same day without the multivitamin": [CHICKEN_RICE, FRIES, YOGURT_FRUIT],
    "saturated fat known, split of the rest estimated": [CHICKEN_RICE, FRIES, BURGER],
    "mono and poly known": [AVOCADO_TOAST, SALMON, OATS],
    "no fat at all": [NO_FAT, SODA],
    "negative values count as nothing": [CHICKEN_RICE, FRIES, BURGER,
                                         food(-300, -10, 25, 8, fiber=-4, saturatedFat=-3, sodium=-50, potassium=-200)],
    "a negative entry does not pull the day under 500 kcal": [CHICKEN_RICE, food(-200, 0, 0, 0)],
    "exactly 500 kcal": [food(500, 25, 50, 22, fiber=7, addedSugar=5, saturatedFat=6, sodium=700)],
    "just under 500 kcal": [food(499, 25, 50, 22, fiber=7, addedSugar=5, saturatedFat=6, sodium=700)],
    "empty day": [],
}
PERIODS = {
    "a good week": ["whole foods day", "mixed day", "mono and poly known", "whole foods day", "multivitamin lifts micronutrients"],
    "a poor week": ["fast food day", "fast food day", "mixed day", "no fat at all"],
    "two scored days are not enough": ["whole foods day", "fast food day", "macros only, no detail", "empty day"],
    "unscored days are ignored": ["whole foods day", "macros only, no detail", "fast food day", "too little logged", "mixed day"],
    "nothing logged": [],
}
BASE = {"ageYears": 34, "sex": "male", "heightCm": 178.0, "weightKg": 76.0, "activityLevel": "moderate"}
PEOPLE = {
    "healthy weight, nothing else logged": {},
    "overweight and sedentary": {"weightKg": 92.0, "activityLevel": "sedentary"},
    "obese with a poor diet": {"weightKg": 118.0, "activityLevel": "sedentary", "dietQualityScore": 31.0, "workoutMinutesPerWeek": 0.0},
    "underweight": {"sex": "female", "heightCm": 165.0, "weightKg": 46.0, "activityLevel": "light"},
    "active with a good diet": {"workoutMinutesPerWeek": 240.0, "stepsPerDay": 9400.0, "dietQualityScore": 82.0, "waterGoalRatio": 1.1},
    "steps beat a sparse workout log": {"workoutMinutesPerWeek": 20.0, "stepsPerDay": 11000.0},
    "sparse workout log, stated level gives part credit": {"workoutMinutesPerWeek": 15.0, "activityLevel": "active"},
    "muscular: body fat lifts the BMI penalty": {"weightKg": 92.0, "bodyFatFraction": 0.14, "workoutMinutesPerWeek": 320.0},
    "body fat is ignored below BMI 25": {"bodyFatFraction": 0.31},
    "body fat that is worse than BMI is ignored": {"weightKg": 84.0, "bodyFatFraction": 0.36},
    "other gender uses the mean body fat curve": {"sex": "other", "weightKg": 90.0, "bodyFatFraction": 0.27},
    "lost weight since starting": {"weightKg": 88.0, "startWeightKg": 104.0, "dietQualityScore": 64.0},
    "gained weight since starting": {"weightKg": 97.0, "startWeightKg": 86.0},
    "low water": {"waterGoalRatio": 0.3},
    "negative signals count as unknown": {"workoutMinutesPerWeek": -30.0, "stepsPerDay": -500.0, "dietQualityScore": -10.0,
                                          "waterGoalRatio": -0.5},
    "everything bad hits the upper limit": {"weightKg": 150.0, "activityLevel": "sedentary", "workoutMinutesPerWeek": 0.0, "stepsPerDay": 1500.0,
                                           "dietQualityScore": 5.0, "waterGoalRatio": 0.1},
    "everything good": {"ageYears": 52, "sex": "female", "heightCm": 168.0, "weightKg": 62.0, "activityLevel": "veryActive",
                        "workoutMinutesPerWeek": 500.0, "stepsPerDay": 14000.0, "dietQualityScore": 96.0, "waterGoalRatio": 1.3},
    "a young adult cannot go below 18": {"ageYears": 19, "workoutMinutesPerWeek": 400.0, "dietQualityScore": 90.0},
    "under 18 gets no estimate": {"ageYears": 17},
    "missing height": {"heightCm": 0.0},
}


def build():
    global GUARD_ROUNDING
    GUARD_ROUNDING = True
    days = []
    for name, entries in DAYS.items():
        result = score_day(entries)
        if result["scored"]:
            off_boundary(result["score"], 1)
        days.append({"name": name, "entries": entries, "expected": result})
    periods = []
    for name, day_names in PERIODS.items():
        result = score_period([DAYS[d] for d in day_names])
        if result["available"]:
            off_boundary(result["score"], 1)
        periods.append({"name": name, "days": [DAYS[d] for d in day_names], "expected": result})
    people = []
    for name, changes in PEOPLE.items():
        profile = {**BASE, **changes}
        result = health_age(profile)
        if result["available"]:
            for factor in result["factors"].values():
                assert factor["years"] == round1(factor["years"])
        people.append({"name": name, "input": profile, "expected": result})
    return {"comment": "Written by scripts/health_insights_reference.py from the rules in shared/health-insights/README.md. "
                       "Do not edit by hand. Compare unrounded numbers (score, components) within 1e-6.",
            "dietQualityDays": days, "dietQualityPeriods": periods, "healthAge": people}


if __name__ == "__main__":
    text = json.dumps(build(), indent=1, ensure_ascii=False) + "\n"
    if "--check" in sys.argv:
        stale = [str(p.relative_to(ROOT)) for p in [CANONICAL, *COPIES] if not p.exists() or p.read_text() != text]
        if stale:
            sys.exit("Out of date (run scripts/health_insights_reference.py): " + ", ".join(stale))
        print("health insights vectors are current")
    else:
        for path in [CANONICAL, *COPIES]:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
        print("wrote", CANONICAL.relative_to(ROOT), "and", len(COPIES), "copies")