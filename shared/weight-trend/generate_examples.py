"""Reference trend line and sudden changes. Writes examples.json, which both apps' tests read.

Run from the repository root: python3 shared/weight-trend/generate_examples.py
README.md describes the rules; keep it, this script and both apps in step.
"""
import json
import math
import random
from pathlib import Path

KCAL_PER_KG = 7700.0
SMOOTHING_DAYS = 7.0
REACH_DAYS = 21
MIN_POINTS = 5
MIN_SPAN = 14
WEEKLY_WINDOW = 21
WEEKLY_MIN_POINTS = 3
WEEKLY_MIN_SPAN = 7
MAX_GAP = 7
MIN_CHANGE = 0.5
MAX_CHANGE_SHARE = 0.03


def points_of(weigh_ins):
    """(day, average) per day; a day is minus the days ago."""
    by_day = {}
    for ago, kg in weigh_ins:
        by_day.setdefault(-ago, []).append(kg)
    return sorted((day, sum(values) / len(values)) for day, values in by_day.items())


def fit(points, weight, at):
    """Value at `at` and slope of the weighted least-squares line."""
    total = sum(weight(x) for x, _ in points)
    mean_x = sum(weight(x) * x for x, _ in points) / total
    mean_y = sum(weight(x) * y for x, y in points) / total
    spread = sum(weight(x) * (x - mean_x) ** 2 for x, _ in points)
    if spread < 1e-9:
        return mean_y, 0.0
    slope = sum(weight(x) * (x - mean_x) * (y - mean_y) for x, y in points) / spread
    return mean_y + slope * (at - mean_x), slope


def trend(weigh_ins):
    points = points_of(weigh_ins)
    if len(points) < MIN_POINTS or points[-1][0] - points[0][0] < MIN_SPAN:
        return []
    line = []
    for at, _ in points:
        near = [p for p in points if abs(p[0] - at) <= REACH_DAYS]
        value, _ = fit(near, lambda x: math.exp(-0.5 * ((x - at) / SMOOTHING_DAYS) ** 2), at)
        line.append([-at, round(value, 6)])
    return line


def weekly_change(weigh_ins):
    points = [p for p in points_of(weigh_ins) if p[0] >= -WEEKLY_WINDOW]
    if len(points) < WEEKLY_MIN_POINTS or points[-1][0] - points[0][0] < WEEKLY_MIN_SPAN:
        return None
    return round(fit(points, lambda x: 1.0, 0)[1] * 7, 6)


def jump(case):
    """Weigh-ins are oldest first; `intake` ends yesterday, None where the diary is not complete."""
    today = [kg for ago, kg in case["weighIns"] if ago == 0]
    before = [(ago, kg) for ago, kg in case["weighIns"] if ago > 0]
    if not today or not before:
        return None
    ago = min(a for a, _ in before)
    earlier = [kg for a, kg in before if a == ago][-1]
    eaten = case["intake"][-ago:]
    if ago > MAX_GAP or len(eaten) < ago or None in eaten:
        return None
    change = today[-1] - earlier
    size, way = abs(change), 1 if change > 0 else -1
    if size < MIN_CHANGE - 1e-9 or size > earlier * MAX_CHANGE_SHARE + 1e-9:
        return None
    if (case["goal"] == "lose" and way < 0) or (case["goal"] == "gain" and way > 0):
        return None
    food = way * sum(kcal - case["maintenance"] for kcal in eaten) / KCAL_PER_KG
    if food + case["margin"] * ago / KCAL_PER_KG > size / 2:
        return None
    return {"changeKg": round(change, 6), "days": ago, "foodOpposes": food <= 0}


def noisy(start, per_day, days, every=1, seed=1):
    rng = random.Random(seed)
    return [[ago, round(start + per_day * (days - ago) + rng.gauss(0, 0.45), 1)] for ago in range(days, -1, -every)]


TRENDS = [
    {"name": "daily weigh-ins on a steady loss", "weighIns": noisy(84.0, -0.07, 40)},
    {"name": "a straight loss stays straight", "weighIns": [[ago, round(80 + ago * 0.1, 1)] for ago in range(30, -1, -2)]},
    {"name": "weekly weigh-ins", "weighIns": noisy(70.0, 0.03, 63, every=7, seed=2)},
    {"name": "two readings on one day and a long gap",
     "weighIns": [[75, 90.0], [74, 89.6], [30, 86.0], [9, 84.9], [9, 85.5], [3, 84.4], [0, 84.6]]},
    {"name": "four days are not enough", "weighIns": [[20, 80.0], [12, 79.5], [6, 79.2], [0, 79.0]]},
    {"name": "twelve days are not enough", "weighIns": [[12, 80.0], [9, 79.8], [6, 79.7], [3, 79.4], [0, 79.3]]},
]

BASE = {"maintenance": 2400, "margin": 120, "goal": "lose"}
JUMPS = [
    dict(BASE, name="up overnight in a deficit", weighIns=[[1, 80.2], [0, 81.0]], intake=[1900, 1850]),
    dict(BASE, name="up overnight after a little too much", weighIns=[[1, 80.2], [0, 81.0]], intake=[1900, 2900]),
    dict(BASE, name="the food explains it", weighIns=[[3, 80.0], [0, 80.9]], intake=[4200, 4500, 4300]),
    dict(BASE, name="up over four days", weighIns=[[9, 80.6], [4, 80.0], [0, 80.7]], intake=[1900, 2000, 1800, 1950, 1900]),
    dict(BASE, name="half a kilo is enough", weighIns=[[1, 80.0], [0, 80.5]], intake=[2000]),
    dict(BASE, name="under half a kilo is not", weighIns=[[1, 80.0], [0, 80.4]], intake=[2000]),
    dict(BASE, name="too much for water", weighIns=[[1, 80.0], [0, 82.5]], intake=[2000]),
    dict(BASE, name="a day is not fully logged", weighIns=[[2, 80.0], [0, 80.9]], intake=[2000, None]),
    dict(BASE, name="no weigh-in today", weighIns=[[2, 80.0], [1, 80.9]], intake=[2000, 2000]),
    dict(BASE, name="the last weigh-in is too long ago", weighIns=[[8, 80.0], [0, 80.9]], intake=[1900] * 8),
    dict(BASE, name="down while losing needs no comfort", weighIns=[[1, 80.0], [0, 79.1]], intake=[2000]),
    dict(BASE, name="down while gaining", goal="gain", weighIns=[[1, 62.0], [0, 61.2]], intake=[2900]),
    dict(BASE, name="down while gaining after eating a little less", goal="gain", weighIns=[[1, 62.0], [0, 61.2]], intake=[2100]),
    dict(BASE, name="either way while maintaining", goal="maintain", weighIns=[[2, 70.0], [0, 69.3]], intake=[2450, 2500]),
    dict(BASE, name="the latest reading of each day counts", weighIns=[[1, 81.0], [1, 80.0], [0, 80.1], [0, 80.8]], intake=[2000]),
]

if __name__ == "__main__":
    examples = {
        "trends": [dict(case, line=trend(case["weighIns"]), weeklyChangeKg=weekly_change(case["weighIns"])) for case in TRENDS],
        "jumps": [dict(case, expected=jump(case)) for case in JUMPS],
    }
    path = Path(__file__).with_name("examples.json")
    path.write_text(json.dumps(examples, indent=1) + "\n")
    for example in examples["trends"]:
        print(example["name"], example["weeklyChangeKg"], example["weighIns"][-4:], example["line"][-4:])
    for example in examples["jumps"]:
        print(example["name"], json.dumps(example["expected"]))
