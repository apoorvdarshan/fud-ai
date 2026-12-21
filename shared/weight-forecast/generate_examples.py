"""Reference weight forecast. Writes examples.json, which both apps' tests read.

Run from the repository root: python3 shared/weight-forecast/generate_examples.py
README.md describes the rules; keep it, this script and both apps in step.
"""
import json
import math
from pathlib import Path

KCAL_PER_KG = 7700.0
LB_PER_KG = 2.20462
INTAKE_WINDOW = 21
MIN_INTAKE_DAYS = 7
WEIGHT_WINDOW = 60
MIN_WEIGH_IN_DAYS = 2
TREND_WINDOW = 21
TREND_MIN_POINTS = 3
TREND_MIN_SPAN = 7
STEADY_KCAL = 50.0
HORIZON_DAYS = 730


def crossing(target, w0, balance, s, today_offset):
    """Days from today until the curve first reaches target, or None."""
    reach = balance / s
    gap = target - w0
    if balance == 0 or gap * balance <= 0 or abs(gap) >= abs(reach):
        return None
    t = -(KCAL_PER_KG / s) * math.log(1 - gap / reach)
    day = math.ceil(t - 1e-9)
    if day - today_offset > HORIZON_DAYS:
        return None
    return max(1, day - today_offset)


def forecast(case):
    # Day offsets are days before "today": 1 is yesterday.
    intake = [(i + 1, c) for i, c in enumerate(reversed(case["intake"])) if c is not None]
    intake = [c for ago, c in intake if ago <= INTAKE_WINDOW]
    weigh_by_day = {}
    for ago, kg in case["weighIns"]:
        if 0 <= ago <= WEIGHT_WINDOW:
            weigh_by_day.setdefault(ago, []).append(kg)
    points = sorted(((-ago, sum(v) / len(v)) for ago, v in weigh_by_day.items()))
    out = {"completeDays": len(intake), "weighInDays": len(points)}
    if len(intake) < MIN_INTAKE_DAYS or len(points) < MIN_WEIGH_IN_DAYS:
        out["status"] = "locked"
        return out

    n = len(intake)
    mean = sum(intake) / n
    sd2 = sum((c - mean) ** 2 for c in intake) / (n - 1)
    intake_error = math.sqrt(sd2 / n)

    last_x = points[-1][0]
    trend = [p for p in points if p[0] >= -TREND_WINDOW]
    if len(trend) >= TREND_MIN_POINTS and trend[-1][0] - trend[0][0] >= TREND_MIN_SPAN:
        mx = sum(p[0] for p in trend) / len(trend)
        my = sum(p[1] for p in trend) / len(trend)
        slope = sum((p[0] - mx) * (p[1] - my) for p in trend) / sum((p[0] - mx) ** 2 for p in trend)
        w0 = my + slope * (last_x - mx)
    else:
        w0 = points[-1][1]

    s = 10.0 * case["activityFactor"]
    balance = mean - case["maintenance"]
    sigma = math.sqrt(intake_error ** 2 + case["margin"] ** 2)
    today_offset = -last_x
    w_today = w0 + (balance / s) * (1 - math.exp(-s * today_offset / KCAL_PER_KG))
    out.update(status="ready", startKg=round(w0, 6), todayKg=round(w_today, 6),
               dailyBalance=round(balance, 6), margin=round(sigma, 6), levelOffKg=round(w0 + balance / s, 6))

    direction = 0 if abs(balance) < STEADY_KCAL else (1 if balance > 0 else -1)
    out["direction"] = direction

    def dates(target):
        central = crossing(target, w0, balance, s, today_offset)
        early = crossing(target, w0, balance + direction * sigma, s, today_offset)
        slow = balance - direction * sigma
        late = crossing(target, w0, slow, s, today_offset) if slow * direction > 0 else None
        return central, early, late

    goal_kind, goal_kg = case.get("goal"), case.get("goalKg")
    toward_goal = goal_kg is not None and goal_kind in ("lose", "gain") and (
        (goal_kind == "lose" and direction < 0 and goal_kg < w_today)
        or (goal_kind == "gain" and direction > 0 and goal_kg > w_today))

    if direction == 0:
        out["next"] = None
    else:
        factor = LB_PER_KG if case["unit"] == "lb" else 1.0
        shown = math.floor(w_today * factor + 0.5) + direction
        target = shown / factor
        is_goal = False
        if toward_goal and (target - goal_kg) * direction > 0:
            target, is_goal = goal_kg, True
        central, early, late = dates(target)
        out["next"] = {"kg": round(target, 6), "isGoal": is_goal, "days": central, "earliest": early, "latest": late}

    if goal_kg is None or goal_kind not in ("lose", "gain"):
        out["goal"] = {"status": "none"}
    elif (goal_kind == "lose" and w_today <= goal_kg) or (goal_kind == "gain" and w_today >= goal_kg):
        out["goal"] = {"status": "reached"}
    elif not toward_goal:
        out["goal"] = {"status": "away"}
    else:
        central, early, late = dates(goal_kg)
        if central is not None:
            out["goal"] = {"status": "onTrack", "days": central, "earliest": early, "latest": late}
        elif abs(goal_kg - w0) >= abs(balance / s):
            out["goal"] = {"status": "levelsOff"}
        else:
            out["goal"] = {"status": "beyondHorizon"}
    return out


def daily(values, missing=()):
    return [None if i in missing else v for i, v in enumerate(values)]


CASES = [
    {
        "name": "steady loss in kilograms",
        "intake": daily([1880, 1950, 1820, 1900, 2010, 1870, 1930, 1890, 1960, 1840, 1910, 1880, 1990, 1850], missing={3}),
        "weighIns": [[20, 83.1], [16, 82.8], [12, 82.6], [9, 82.2], [5, 82.0], [2, 81.7], [0, 81.6]],
        "maintenance": 2450, "margin": 110, "activityFactor": 1.375,
        "goal": "lose", "goalKg": 75, "unit": "kg",
    },
    {
        "name": "gain in pounds",
        "intake": [2900, 3050, 2980, 3100, 2950, 3020, 2990, 3060, 2970, 3010],
        "weighIns": [[14, 68.0], [10, 68.3], [6, 68.4], [1, 68.7]],
        "maintenance": 2600, "margin": 150, "activityFactor": 1.55,
        "goal": "gain", "goalKg": 72, "unit": "lb",
    },
    {
        "name": "not enough food logs yet",
        "intake": daily([2000, 2100, 1900, 2050, 1950, 2000], missing={2}),
        "weighIns": [[6, 80.0], [1, 79.6]],
        "maintenance": 2300, "margin": 120, "activityFactor": 1.2,
        "goal": "lose", "goalKg": 70, "unit": "kg",
    },
    {
        "name": "one weigh-in is not enough",
        "intake": [2000] * 10,
        "weighIns": [[3, 80.0], [3, 80.4]],
        "maintenance": 2300, "margin": 120, "activityFactor": 1.2,
        "goal": "lose", "goalKg": 70, "unit": "kg",
    },
    {
        "name": "small deficit levels off above the goal",
        "intake": [2280, 2320, 2300, 2290, 2310, 2300, 2305, 2295],
        "weighIns": [[7, 90.2], [0, 90.0]],
        "maintenance": 2400, "margin": 140, "activityFactor": 1.2,
        "goal": "lose", "goalKg": 80, "unit": "kg",
    },
    {
        "name": "surplus while trying to lose",
        "intake": [2700, 2650, 2800, 2750, 2700, 2720, 2680],
        "weighIns": [[10, 70.0], [0, 70.4]],
        "maintenance": 2300, "margin": 100, "activityFactor": 1.375,
        "goal": "lose", "goalKg": 65, "unit": "kg",
    },
    {
        "name": "holding steady at maintenance",
        "intake": [2310, 2290, 2330, 2300, 2280, 2320, 2310],
        "weighIns": [[9, 72.0], [4, 72.1], [0, 72.0]],
        "maintenance": 2290, "margin": 120, "activityFactor": 1.375,
        "goal": "maintain", "goalKg": None, "unit": "kg",
    },
    {
        "name": "next whole number is past the goal",
        "intake": [1700, 1750, 1720, 1690, 1710, 1730, 1700, 1740],
        "weighIns": [[8, 75.9], [0, 75.5]],
        "maintenance": 2200, "margin": 90, "activityFactor": 1.465,
        "goal": "lose", "goalKg": 75.2, "unit": "kg",
    },
    {
        "name": "goal already reached",
        "intake": [1800] * 8,
        "weighIns": [[5, 65.4], [0, 64.8]],
        "maintenance": 2100, "margin": 100, "activityFactor": 1.2,
        "goal": "lose", "goalKg": 65, "unit": "kg",
    },
    {
        "name": "last weigh-in weeks ago",
        "intake": [1900, 1950, 1880, 1920, 1910, 1940, 1890, 1930, 1900],
        "weighIns": [[45, 88.0], [30, 87.0]],
        "maintenance": 2500, "margin": 130, "activityFactor": 1.375,
        "goal": "lose", "goalKg": 80, "unit": "lb",
    },
]

if __name__ == "__main__":
    examples = [dict(case, expected=forecast(case)) for case in CASES]
    path = Path(__file__).with_name("examples.json")
    path.write_text(json.dumps(examples, indent=2) + "\n")
    for example in examples:
        print(example["name"], json.dumps(example["expected"]))
