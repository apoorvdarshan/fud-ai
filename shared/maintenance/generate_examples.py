#!/usr/bin/env python3
"""Works out examples.json from the rules in README.md. Run from the repository root."""

import json
import math
from datetime import date
from pathlib import Path

KCAL_PER_KG = 7700.0
WINDOWS = [28, 42, 56, 90]
DRIFT_PER_DAY = 1.0
OUTPUT = Path("shared/maintenance/examples.json")


def rounded(value):
    """Half away from zero, refusing values too close to a half to be a fair example."""
    assert abs(abs(value) % 1 - 0.5) > 1e-4, f"{value} is on a rounding boundary"
    return int(math.copysign(math.floor(abs(value) + 0.5), value))


def fit(window, intake, weigh_ins):
    """(maintenance, error, complete days, weigh-in days, slope) for one window, or None."""
    complete = {ago: kcal for ago, kcal in intake if 1 <= ago <= window and kcal is not None}
    if len(complete) < 14:
        return None
    by_day = {}
    for ago, kg in weigh_ins:
        if 0 <= ago <= window:
            by_day.setdefault(ago, []).append(kg)
    points = sorted((window - ago, sum(kg) / len(kg)) for ago, kg in by_day.items())
    if len(points) < 5:
        return None
    first, last = points[0][0], points[-1][0]
    # 70% of the window in tenths, so that 63 of 90 days is exactly enough.
    if last - first < 14 or (last - first) * 10 < window * 7:
        return None
    eaten = [kcal for ago, kcal in complete.items() if first <= window - ago <= last]
    if len(eaten) < 14 or len(eaten) * 10 < (last - first + 1) * 6:
        return None
    n = len(points)
    mean_x, mean_y = sum(x for x, _ in points) / n, sum(y for _, y in points) / n
    spread = sum((x - mean_x) ** 2 for x, _ in points)
    slope = sum((x - mean_x) * (y - mean_y) for x, y in points) / spread
    residual = sum((y - mean_y - slope * (x - mean_x)) ** 2 for x, y in points)
    slope_error = math.sqrt(max(residual / (n - 2), 0.15**2) / spread)
    mean = sum(eaten) / len(eaten)
    intake_error = math.sqrt(sum((kcal - mean) ** 2 for kcal in eaten) / (len(eaten) - 1) / len(eaten))
    error = math.hypot(intake_error, slope_error * KCAL_PER_KG)
    return mean - slope * KCAL_PER_KG, error, len(eaten), n, slope


def estimate(intake, weigh_ins, formula):
    if formula <= 0:
        return None
    fits = [(window, found) for window in WINDOWS if (found := fit(window, intake, weigh_ins))]
    if not fits:
        return None
    # Older weeks say less about today, so a window also pays for its length.
    window, (data, error, complete, weighed, slope) = min(fits, key=lambda item: math.hypot(item[1][1], item[0] * DRIFT_PER_DAY))
    if error > 300 or not 0.6 <= data / formula <= 1.7:
        return None
    data_weight, formula_weight = 1 / error**2, 1 / (formula * 0.12) ** 2
    combined = (data * data_weight + formula * formula_weight) / (data_weight + formula_weight)
    return {
        "calories": rounded(combined / 10) * 10,
        "fromDataAlone": rounded(data / 10) * 10,
        "margin": max(10, rounded(math.sqrt(1 / (data_weight + formula_weight)) / 10) * 10),
        "windowDays": window,
        "completeDays": complete,
        "weighInDays": weighed,
        "weeklyChangeKg": rounded(slope * 700) / 100,
    }


def days(first, last, pattern, skip=()):
    """Intake from `first` days ago to `last` days ago, repeating `pattern`."""
    return [[ago, pattern[i % len(pattern)]] for i, ago in enumerate(range(first, last - 1, -1)) if ago not in skip]


def scale(agos, start, per_day, wobble=(0,)):
    """Weigh-ins on a line from the first day, each off it by the next `wobble`."""
    return [[ago, round(start + (agos[0] - ago) * per_day + wobble[i % len(wobble)], 2)] for i, ago in enumerate(agos)]


EATEN = [1900, 2050, 1850, 2100, 1950, 2000, 2200]
WOBBLE = (0.1, -0.2, 0.15, -0.05, 0.2, -0.1)
WEEKLY = [28, 24, 20, 16, 12, 8, 4, 0]
# Steady for eight weeks, then the same food with 400 kcal a day more burned.
STARTED_TRAINING = scale(list(range(90, 35, -3)), 80, 0, WOBBLE) + scale(list(range(33, -1, -3)), 79.9, -0.052, WOBBLE)

ESTIMATES = [
    ("losing over four weeks", days(28, 1, EATEN), scale(WEEKLY, 82, -0.06, WOBBLE), 2350),
    ("gaining over four weeks", days(28, 1, [2900, 3100, 3000]), scale(WEEKLY, 70, 0.04, WOBBLE), 2500),
    ("weight holding steady", days(28, 1, EATEN), scale(WEEKLY, 75, 0, WOBBLE), 2100),
    ("six weeks are enough when the scale is steady", days(90, 1, EATEN), scale(list(range(90, -1, -3)), 88, -0.05, WOBBLE), 2400),
    ("a jumpier scale needs a longer window", days(90, 1, EATEN), scale(list(range(90, -1, -3)), 88, -0.05, (0.6, -0.8, 0.7, -0.4, 0.5, -0.6)), 2400),
    ("training started five weeks ago and shows", days(90, 1, EATEN), STARTED_TRAINING, 2100),
    ("a day or two missed each week still counts", days(28, 1, EATEN, skip=(26, 20, 19, 13, 6, 5)), scale(WEEKLY, 82, -0.06, WOBBLE), 2350),
    ("a data figure far below the formula is pulled toward it", days(28, 1, [1500, 1700, 1600]), scale(WEEKLY, 82, 0, (0.6, -0.6, 0.5, -0.4)), 2500),
    ("weigh-ins 63 days apart are just enough for the 90 day window", days(70, 7, EATEN), scale([70, 60, 50, 40, 7], 84, -0.05, WOBBLE), 2350),
    ("weigh-ins 62 days apart are not", days(69, 7, EATEN), scale([69, 60, 50, 40, 7], 84, -0.05, WOBBLE), 2350),
    ("weigh-ins 20 days apart are enough for 28 days", days(28, 1, EATEN), scale([20, 15, 10, 5, 0], 82, -0.06), 2350),
    ("weigh-ins 19 days apart are not", days(28, 1, EATEN), scale([19, 15, 10, 5, 0], 82, -0.06), 2350),
    ("several weigh-ins on a day are averaged", days(28, 1, EATEN), sorted(scale(WEEKLY, 82, -0.06) + [[12, 82.4], [12, 81.9]], reverse=True), 2350),
    ("five weigh-ins on four days are too few", days(28, 1, EATEN), [[28, 82], [28, 82.2], [18, 81.4], [8, 80.9], [0, 80.3]], 2350),
    ("today's diary and a weigh-in dated tomorrow are ignored", days(28, 1, EATEN) + [[0, 9000]], scale(WEEKLY, 82, -0.06, WOBBLE) + [[-1, 60]], 2350),
    ("fourteen complete days are enough", days(28, 1, EATEN, skip=range(1, 15)), scale([28, 22, 18, 13, 8], 82, -0.06), 2350),
    ("thirteen are not", days(28, 1, EATEN, skip=range(1, 16)), scale([28, 22, 18, 13, 8], 82, -0.06), 2350),
    ("incomplete days are left out", days(28, 1, [1900, None, 2050, 2000, 1950]), scale(WEEKLY, 82, -0.06, WOBBLE), 2350),
    ("a gap leaves less than 60% of the days covered", days(28, 1, EATEN, skip=range(8, 21)), scale(WEEKLY, 82, -0.06, WOBBLE), 2350),
    ("diary days outside the weigh-ins do not count", days(28, 1, [1000] * 4 + [2000, 2100] * 12), scale([24, 20, 16, 12, 8, 4], 82, -0.06, WOBBLE), 2350),
    ("a scale this jumpy says too little", days(28, 1, EATEN), scale(WEEKLY, 82, 0, (2.5, -2.5, 2, -3)), 2350),
    ("more than 1.7 times the formula means the diary or scale is off", days(28, 1, [3000, 3100]), scale(WEEKLY, 82, -0.15, WOBBLE), 2300),
    ("less than 0.6 times the formula too", days(28, 1, [900, 1000]), scale(WEEKLY, 82, 0, WOBBLE), 2300),
    ("no profile formula", days(28, 1, EATEN), scale(WEEKLY, 82, -0.06, WOBBLE), 0),
    ("no weigh-ins", days(28, 1, EATEN), [], 2350),
    ("nothing logged", [], scale(WEEKLY, 82, -0.06, WOBBLE), 2350),
]


def balance(logged, maintenance, by_day, goal, current, target):
    points, total, sum_maintenance = [], 0, 0
    for day, kcal in sorted(logged):
        if kcal <= 0:
            continue
        burned = by_day.get(day, maintenance)
        total += burned - kcal
        sum_maintenance += burned
        points.append([day, total])
    remaining = None
    if current is not None and target is not None and goal != "maintain":
        to_go = current - target if goal == "lose" else target - current
        if to_go > 0:
            remaining = rounded(to_go * KCAL_PER_KG)
    return {
        "points": points,
        "total": total,
        "equivalentKg": round(total / KCAL_PER_KG, 6),
        "maintenance": sum_maintenance // len(points) if points else maintenance,
        "remainingToGoal": remaining,
    }


def nearest(points, day):
    asked = date.fromisoformat(day)
    return min((abs((date.fromisoformat(d) - asked).days), d) for d, _ in points)[1] if points else None


WEEK = [["2026-03-05", 1800], ["2026-03-06", 2500], ["2026-03-07", 0], ["2026-03-10", 1500]]
BALANCES = [
    ("a deficit, with an unlogged day left out", WEEK, 2200, {}, "lose", 80.4, 75.0, ["2026-03-01", "2026-03-08", "2026-03-09", "2026-04-01"]),
    ("days out of order", WEEK[::-1], 2200, {}, "lose", 80.4, 75.0, []),
    ("a surplus while gaining", [["2026-03-05", 3000], ["2026-03-06", 2900]], 2500, {}, "gain", 68.5, 72.0, []),
    ("days with their own maintenance", WEEK, 2200, {"2026-03-06": 2301, "2026-03-07": 9999}, "lose", 80.4, 75.0, []),
    ("exactly between two days reads the earlier", [["2026-06-01", 2000], ["2026-06-05", 2100]], 2200, {}, "maintain", 80.0, 75.0, ["2026-06-03", "2026-06-04"]),
    ("past the goal", WEEK, 2200, {}, "lose", 74.0, 75.0, []),
    ("at the goal", WEEK, 2200, {}, "gain", 75.0, 75.0, []),
    ("no goal weight", WEEK, 2200, {}, "lose", 80.4, None, []),
    ("no weight", WEEK, 2200, {}, "lose", None, 75.0, []),
    ("nothing logged", [["2026-03-07", 0]], 2200, {}, "lose", 80.0, 75.0, ["2026-03-07"]),
]


FACTORS = {"sedentary": (1.2, 0.8), "moderate": (1.465, 1.6)}


def person(gender, age, height, weight, activity, goal="maintain", weekly_change=None, trains_outside=False):
    return {"gender": gender, "age": age, "heightCm": height, "weightKg": weight, "activityLevel": activity,
            "goal": goal, "weeklyChangeKg": weekly_change, "trainsOutsideApp": trains_outside}


def targets(who):
    """(formula maintenance, daily adjustment, protein, fat), by the rules in shared/nutrition-goals."""
    factor, protein = FACTORS[who["activityLevel"]]
    bmr = 10 * who["weightKg"] + 6.25 * who["heightCm"] - 5 * who["age"] + (5 if who["gender"] == "male" else -161)
    gap = int((who["weeklyChangeKg"] or 0) * KCAL_PER_KG / 7)
    adjustment = {"maintain": 0, "lose": -gap, "gain": gap}[who["goal"]]
    protein += 0.2 if who["goal"] == "lose" else 0
    return bmr * factor, adjustment, int(protein * who["weightKg"]), int(0.6 * who["weightKg"])


def clamp(value, low=800, high=6000):
    return max(low, min(high, value))


def app_maintenance(who, burn, logs):
    formula = int(targets(who)[0])
    if burn is not None and who["trainsOutsideApp"] and burn < formula:
        burn = None
    return next((kcal for kcal in (logs and logs["calories"], burn, formula) if kcal and 800 <= kcal <= 6000), clamp(formula))


def settle(who, burn, logs, answer):
    """The plan an AI answer ends up as, or None when it is refused."""
    formula, adjustment, protein_goal, fat_goal = targets(who)
    stated, kcal, protein, carbs, fat = (answer[key] for key in ("maintenance", "calories", "protein", "carbs", "fat"))
    if not 800 <= stated <= 6000 or not 0.5 <= stated / formula <= 2 or abs(clamp(stated + adjustment) - kcal) > 10:
        return None
    if abs(protein * 4 + carbs * 4 + fat * 9 - kcal) > max(100, kcal * 0.15):
        return None
    own = app_maintenance(who, burn, logs)
    margin = logs["margin"] if logs else rounded(own * 0.12)
    maintenance = clamp(stated, own - margin, own + margin)
    calories = clamp(maintenance + adjustment)
    # Fat takes the grams nearest the answer's that leave carbs a whole number.
    fat = min(range(calories % 4, (calories - protein * 4) // 9 + 1, 4), key=lambda grams: (abs(grams - fat), grams))
    usual = clamp(int(formula) + adjustment)
    if not (0.7 <= protein / protein_goal <= 1.3 and 0.5 <= fat / fat_goal <= 1.5 and 0.5 <= calories / usual <= 2):
        return None
    return {"maintenance": maintenance, "calories": calories, "protein": protein, "carbs": (calories - protein * 4 - fat * 9) // 4,
            "fat": fat, "keepsReason": maintenance == stated}


def ai_answer(who, maintenance, **wrong):
    _, adjustment, protein, fat = targets(who)
    kcal = clamp(maintenance + adjustment)
    return {"maintenance": maintenance, "calories": kcal, "protein": protein, "carbs": (kcal - protein * 4 - fat * 9) // 4, "fat": fat, **wrong}


# The formula gives KEEP 2,500, so 12% is 300.
KEEP = person("male", 30, 176, 75.2, "moderate")
LOSE = {**KEEP, "goal": "lose", "weeklyChangeKg": 0.5}
GAIN = {**KEEP, "goal": "gain", "weeklyChangeKg": 0.5}
TRAINS = {**KEEP, "trainsOutsideApp": True}
SMALL = person("female", 60, 150, 45, "sedentary", "lose", 0.5)
TINY = person("female", 90, 140, 30, "sedentary")
LOGS = {"calories": 2400, "margin": 100}
# name, person, Energy Burn, logs, the AI's answer
AI_ANSWERS = [
    ("formula, inside 12%", KEEP, None, None, ai_answer(KEEP, 2600)),
    ("formula, far below", KEEP, None, None, ai_answer(KEEP, 1300)),
    ("formula, far above", KEEP, None, None, ai_answer(KEEP, 4200)),
    ("formula, on the lower edge", KEEP, None, None, ai_answer(KEEP, 2200)),
    ("formula, on the upper edge", KEEP, None, None, ai_answer(KEEP, 2800)),
    ("formula, one past the edge", KEEP, None, None, ai_answer(KEEP, 2801)),
    ("losing, far below", LOSE, None, None, ai_answer(LOSE, 1500)),
    ("gaining, far above", GAIN, None, None, ai_answer(GAIN, 4200)),
    ("Energy Burn, far above", KEEP, 2100, None, ai_answer(KEEP, 2600)),
    ("Energy Burn, inside its 12% but not the formula's", KEEP, 2100, None, ai_answer(KEEP, 1900)),
    ("a low Energy Burn of someone who trains outside the app", TRAINS, 2100, None, ai_answer(TRAINS, 1900)),
    ("a high Energy Burn of someone who trains outside the app", TRAINS, 3000, None, ai_answer(TRAINS, 2500)),
    ("Energy Burn under 800", KEEP, 700, None, ai_answer(KEEP, 1500)),
    ("Energy Burn far under the formula", KEEP, 1200, None, ai_answer(KEEP, 2400)),
    ("Energy Burn too far under the formula for any answer", KEEP, 1000, None, ai_answer(KEEP, 2400)),
    ("Energy Burn far over the formula", KEEP, 4000, None, ai_answer(KEEP, 2600)),
    ("Energy Burn too far over the formula for this answer", KEEP, 6000, None, ai_answer(KEEP, 2600)),
    ("a low goal, pulled down to 800", SMALL, None, None, ai_answer(SMALL, 1700)),
    ("a low goal, 800 before and after", SMALL, None, None, ai_answer(SMALL, 1300)),
    ("a formula under 800", TINY, None, None, ai_answer(TINY, 1300)),
    ("logs, inside their margin", KEEP, 1500, LOGS, ai_answer(KEEP, 2450)),
    ("logs, outside their margin", KEEP, 1500, LOGS, ai_answer(KEEP, 2600)),
    ("logs far from the formula", KEEP, None, {"calories": 1900, "margin": 60}, ai_answer(KEEP, 1900)),
    ("under half the formula", KEEP, None, None, ai_answer(KEEP, 1200)),
    ("over twice the formula", KEEP, None, None, ai_answer(KEEP, 5100)),
    ("calories that don't follow from the maintenance", KEEP, None, None, ai_answer(KEEP, 1300, calories=2500)),
    ("a goal that forgets the adjustment", LOSE, None, None, ai_answer(LOSE, 2500, calories=2500)),
    ("macros that don't add up", KEEP, None, None, ai_answer(KEEP, 1300, carbs=400)),
    ("far too much protein", KEEP, None, None, ai_answer(KEEP, 1300, protein=200, carbs=23)),
]


def main():
    estimates = [
        {"name": name, "formula": formula, "intake": intake, "weighIns": weigh_ins, "expected": estimate(intake, weigh_ins, formula)}
        for name, intake, weigh_ins, formula in ESTIMATES
    ]
    balances = []
    for name, logged, maintenance, by_day, goal, current, target, asked in BALANCES:
        expected = balance(logged, maintenance, by_day, goal, current, target)
        balances.append({
            "name": name, "logged": logged, "maintenance": maintenance, "maintenanceByDay": by_day,
            "goal": goal, "currentKg": current, "goalKg": target, "expected": expected,
            "nearest": [[day, nearest(expected["points"], day)] for day in asked],
        })
    ai_answers = [
        {"name": name, "person": who, "energyBurn": burn, "logs": logs, "answer": answer,
         "appMaintenance": app_maintenance(who, burn, logs), "expected": settle(who, burn, logs, answer)}
        for name, who, burn, logs, answer in AI_ANSWERS
    ]
    # One value per line, so a changed rule shows up as a readable diff.
    lines = lambda items: ",\n".join(
        "    {\n" + ",\n".join(f"      {json.dumps(key)}: {json.dumps(value)}" for key, value in item.items()) + "\n    }" for item in items
    )
    OUTPUT.write_text('{\n  "estimates": [\n' + lines(estimates) + '\n  ],\n  "balances": [\n' + lines(balances) + '\n  ],\n  "aiAnswers": [\n' + lines(ai_answers) + "\n  ]\n}\n")


if __name__ == "__main__":
    main()
