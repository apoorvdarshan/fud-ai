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


class Curve:
    """Weight from the last weigh-in: each day's balance (intake minus maintenance at w0)
    pulls weight toward its level-off weight w0 + balance / s."""

    def __init__(self, w0, s, past):
        self.w0, self.s = w0, s
        self.today = w0
        for balance in past:
            self.today = self.step(self.today, balance, 1)

    def step(self, w, balance, days):
        level = self.w0 + balance / self.s
        return level + (w - level) * math.exp(-self.s * days / KCAL_PER_KG)

    def crossing(self, target, today_balance, balance):
        """Days from today (today is day 1) until weight first reaches target, or None.
        Today has its own balance; every later day has `balance`."""
        w_today, w1 = self.today, self.step(self.today, today_balance, 1)
        if (target - w_today) * (w1 - w_today) > 0 and abs(target - w_today) <= abs(w1 - w_today):
            return 1
        gap, reach = target - w1, self.w0 + balance / self.s - w1
        if reach == 0 or gap * reach <= 0 or abs(gap) >= abs(reach):
            return None
        day = 1 + math.ceil(-(KCAL_PER_KG / self.s) * math.log(1 - gap / reach) - 1e-9)
        return day if day <= HORIZON_DAYS else None


def goal_status(curve, goal_kind, goal_kg, today_balance, balance, margin, w_today):
    """Goal status when every day from tomorrow has `balance`, with a range `balance ± margin`."""
    if goal_kg is None or goal_kind not in ("lose", "gain"):
        return {"status": "none"}
    if (goal_kind == "lose" and w_today <= goal_kg) or (goal_kind == "gain" and w_today >= goal_kg):
        return {"status": "reached"}
    direction = 0 if abs(balance) < STEADY_KCAL else (1 if balance > 0 else -1)
    if direction != (-1 if goal_kind == "lose" else 1):
        return {"status": "away"}
    central = curve.crossing(goal_kg, today_balance, balance)
    if central is not None:
        early = curve.crossing(goal_kg, today_balance + direction * margin, balance + direction * margin)
        slow = balance - direction * margin
        late = curve.crossing(goal_kg, today_balance - direction * margin, slow) if slow * direction > 0 else None
        return {"status": "onTrack", "days": central, "earliest": early, "latest": late}
    if (goal_kg - (curve.w0 + balance / curve.s)) * direction >= 0:
        return {"status": "levelsOff"}
    return {"status": "beyondHorizon"}


def forecast(case):
    # Day offsets are days before "today": 1 is yesterday.
    logged = {i + 1: c for i, c in enumerate(reversed(case["intake"])) if c is not None}
    intake = [c for ago, c in logged.items() if ago <= INTAKE_WINDOW]
    weigh_by_day = {}
    for ago, kg in case["weighIns"]:
        if 0 <= ago <= WEIGHT_WINDOW:
            weigh_by_day.setdefault(ago, []).append(kg)
    points = sorted(((-ago, sum(v) / len(v)) for ago, v in weigh_by_day.items()))
    out = {"completeDays": len(intake), "weighInDays": len(points)}
    if len(intake) < MIN_INTAKE_DAYS or len(points) < MIN_WEIGH_IN_DAYS:
        out["status"] = "locked"
        return out

    habit = sum(intake) / len(intake)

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
    maintenance, plan, eaten = case["maintenance"], case["plan"], case["today"]
    today_offset = -last_x
    # Days from the weigh-in to yesterday: what was logged on complete days, the recent
    # average on the rest (but never less than a partial log).
    past = []
    for ago in range(today_offset, 0, -1):
        day = logged.get(ago)
        past.append((day if day is not None else max(habit, case.get("partial", {}).get(str(ago), 0))) - maintenance)
    curve = Curve(w0, s, past)
    w_today = curve.today
    # The plan from tomorrow; today is the plan unless more has already been eaten.
    balance = plan - maintenance
    today_balance = max(eaten, plan) - maintenance
    sigma = case["margin"]
    out.update(status="ready", startKg=round(w0, 6), todayKg=round(w_today, 6),
               dailyBalance=round(balance, 6), todayBalance=round(today_balance, 6),
               margin=round(sigma, 6), levelOffKg=round(w0 + balance / s, 6))

    direction = 0 if abs(balance) < STEADY_KCAL else (1 if balance > 0 else -1)
    out["direction"] = direction

    def dates(target, first=today_balance):
        central = curve.crossing(target, first, balance)
        early = curve.crossing(target, first + direction * sigma, balance + direction * sigma)
        slow = balance - direction * sigma
        late = curve.crossing(target, first - direction * sigma, slow) if slow * direction > 0 else None
        return central, early, late

    goal_kind, goal_kg = case.get("goal"), case.get("goalKg")

    def next_target(way):
        """The next whole number in the display unit that way, or the goal if it comes first."""
        factor = LB_PER_KG if case["unit"] == "lb" else 1.0
        target = (math.floor(w_today * factor + 0.5) + way) / factor
        toward_goal = goal_kg is not None and (
            (goal_kind == "lose" and way < 0 and goal_kg < w_today)
            or (goal_kind == "gain" and way > 0 and goal_kg > w_today))
        if toward_goal and (target - goal_kg) * way > 0:
            return goal_kg, True
        return target, False

    if direction == 0:
        out["next"] = None
    else:
        target, is_goal = next_target(direction)
        central, early, late = dates(target)
        out["next"] = {"kg": round(target, 6), "isGoal": is_goal, "days": central, "earliest": early, "latest": late}

    out["goal"] = goal_status(curve, goal_kind, goal_kg, today_balance, balance, sigma, w_today)

    # Eating past the plan today: how many days it moves the goal (or the next weight) back.
    out["todayExtra"] = None
    if eaten > plan:
        if out["goal"]["status"] == "onTrack":
            target, days, is_goal = goal_kg, out["goal"]["days"], True
        elif out["next"] and out["next"]["days"] is not None:
            target, days, is_goal = out["next"]["kg"], out["next"]["days"], out["next"]["isGoal"]
        else:
            target = None
        if target is not None:
            without = curve.crossing(target, balance, balance)
            if without is not None and days > without:
                out["todayExtra"] = {"kcal": round(eaten - plan, 6), "days": days - without, "isGoal": is_goal}

    # The same forecast at the recent average instead of the plan (today: whichever is more),
    # without a range. `worse` marks an average that is behind the plan for the goal.
    habit_balance = habit - maintenance
    habit_today = max(eaten, habit) - maintenance
    habit_direction = 0 if abs(habit_balance) < STEADY_KCAL else (1 if habit_balance > 0 else -1)
    worse = ((goal_kind == "lose" and habit - plan >= STEADY_KCAL)
             or (goal_kind == "gain" and plan - habit >= STEADY_KCAL)
             or (goal_kind == "maintain" and habit_direction != 0 and abs(habit - plan) >= STEADY_KCAL))
    goal = goal_status(curve, goal_kind, goal_kg, habit_today, habit_balance, 0, w_today)
    if goal["status"] == "onTrack":
        goal = {"status": "onTrack", "days": goal["days"]}
    next_days = curve.crossing(out["next"]["kg"], habit_today, habit_balance) if out["next"] else None
    out["habit"] = {"intake": round(habit, 6), "balance": round(habit_balance, 6), "todayBalance": round(habit_today, 6),
                    "levelOffKg": round(w0 + habit_balance / s, 6), "worse": worse, "nextDays": next_days, "goal": goal, "next": None}
    if habit_direction != 0:
        target, is_goal = next_target(habit_direction)
        out["habit"]["next"] = {"kg": round(target, 6), "isGoal": is_goal,
                                "days": curve.crossing(target, habit_today, habit_balance)}

    # Home's one line: the plan's next weight, else where the recent average leads, else steady.
    if out["next"] and out["next"]["days"] is not None:
        out["home"] = "plan"
    elif out["habit"]["next"] and out["habit"]["next"]["days"] is not None:
        out["home"] = "habit"
    else:
        out["home"] = "steady"
    return out


def daily(values, missing=()):
    return [None if i in missing else v for i, v in enumerate(values)]


CASES = [
    {
        "name": "steady loss in kilograms",
        "intake": daily([1880, 1950, 1820, 1900, 2010, 1870, 1930, 1890, 1960, 1840, 1910, 1880, 1990, 1850], missing={3}),
        "weighIns": [[20, 83.1], [16, 82.8], [12, 82.6], [9, 82.2], [5, 82.0], [2, 81.7], [0, 81.6]],
        "maintenance": 2450, "margin": 110, "activityFactor": 1.375,
        "plan": 1900, "today": 1200,
        "goal": "lose", "goalKg": 75, "unit": "kg",
    },
    {
        "name": "gain in pounds",
        "intake": [2900, 3050, 2980, 3100, 2950, 3020, 2990, 3060, 2970, 3010],
        "weighIns": [[14, 68.0], [10, 68.3], [6, 68.4], [1, 68.7]],
        "maintenance": 2600, "margin": 150, "activityFactor": 1.55,
        "plan": 3000, "today": 900,
        "goal": "gain", "goalKg": 72, "unit": "lb",
    },
    {
        "name": "not enough food logs yet",
        "intake": daily([2000, 2100, 1900, 2050, 1950, 2000], missing={2}),
        "weighIns": [[6, 80.0], [1, 79.6]],
        "maintenance": 2300, "margin": 120, "activityFactor": 1.2,
        "plan": 1800, "today": 0,
        "goal": "lose", "goalKg": 70, "unit": "kg",
    },
    {
        "name": "one weigh-in is not enough",
        "intake": [2000] * 10,
        "weighIns": [[3, 80.0], [3, 80.4]],
        "maintenance": 2300, "margin": 120, "activityFactor": 1.2,
        "plan": 1800, "today": 0,
        "goal": "lose", "goalKg": 70, "unit": "kg",
    },
    {
        "name": "small deficit levels off above the goal",
        "intake": [2280, 2320, 2300, 2290, 2310, 2300, 2305, 2295],
        "weighIns": [[7, 90.2], [0, 90.0]],
        "maintenance": 2400, "margin": 140, "activityFactor": 1.2,
        "plan": 2300, "today": 1500,
        "goal": "lose", "goalKg": 80, "unit": "kg",
    },
    {
        "name": "eating well over the goal while trying to lose",
        "intake": [2700, 2650, 2800, 2750, 2700, 2720, 2680],
        "weighIns": [[10, 70.0], [0, 70.4]],
        "maintenance": 2300, "margin": 100, "activityFactor": 1.375,
        "plan": 1900, "today": 2500,
        "goal": "lose", "goalKg": 65, "unit": "kg",
    },
    {
        "name": "holding steady at maintenance",
        "intake": [2310, 2290, 2330, 2300, 2280, 2320, 2310],
        "weighIns": [[9, 72.0], [4, 72.1], [0, 72.0]],
        "maintenance": 2290, "margin": 120, "activityFactor": 1.375,
        "plan": 2300, "today": 1000,
        "goal": "maintain", "goalKg": None, "unit": "kg",
    },
    {
        "name": "next whole number is past the goal",
        "intake": [1700, 1750, 1720, 1690, 1710, 1730, 1700, 1740],
        "weighIns": [[8, 75.9], [0, 75.5]],
        "maintenance": 2200, "margin": 90, "activityFactor": 1.465,
        "plan": 1720, "today": 600,
        "goal": "lose", "goalKg": 75.2, "unit": "kg",
    },
    {
        "name": "goal already reached",
        "intake": [1800] * 8,
        "weighIns": [[5, 65.4], [0, 64.8]],
        "maintenance": 2100, "margin": 100, "activityFactor": 1.2,
        "plan": 1800, "today": 0,
        "goal": "lose", "goalKg": 65, "unit": "kg",
    },
    {
        "name": "last weigh-in weeks ago",
        "intake": [1900, 1950, 1880, 1920, 1910, 1940, 1890, 1930, 1900],
        "weighIns": [[45, 88.0], [30, 87.0]],
        "maintenance": 2500, "margin": 130, "activityFactor": 1.375,
        "plan": 1900, "today": 1900,
        "goal": "lose", "goalKg": 80, "unit": "lb",
    },
    {
        "name": "recent eating is above the goal",
        "intake": [2100, 2200, 2150, 2250, 2100, 2180, 2120, 2160, 2140, 2200],
        "weighIns": [[14, 86.0], [9, 85.6], [4, 85.3], [0, 85.1]],
        "maintenance": 2500, "margin": 120, "activityFactor": 1.375,
        "plan": 1900, "today": 2600,
        "goal": "lose", "goalKg": 80, "unit": "kg",
    },
    {
        "name": "a big partial day since the weigh-in counts",
        "intake": daily([1900, 1950, 1880, 1920, 1910, 1940, 1890, 1930, 1900], missing={7}),
        "partial": {"2": 3400},
        "weighIns": [[12, 81.0], [3, 80.4]],
        "maintenance": 2400, "margin": 110, "activityFactor": 1.2,
        "plan": 1900, "today": 400,
        "goal": "lose", "goalKg": 76, "unit": "kg",
    },
    {
        "name": "eating under the goal while trying to gain",
        "intake": [2650, 2700, 2720, 2680, 2700, 2690, 2710, 2700],
        "weighIns": [[10, 62.0], [0, 62.2]],
        "maintenance": 2600, "margin": 130, "activityFactor": 1.55,
        "plan": 3000, "today": 1200,
        "goal": "gain", "goalKg": 66, "unit": "kg",
    },
    {
        "name": "overeating on a maintenance goal",
        "intake": [2800, 2750, 2900, 2850, 2700, 2820, 2780, 2860],
        "weighIns": [[9, 71.8], [4, 72.1], [0, 72.3]],
        "maintenance": 2290, "margin": 120, "activityFactor": 1.375,
        "plan": 2300, "today": 1000,
        "goal": "maintain", "goalKg": None, "unit": "kg",
    },
    {
        "name": "undereating on a maintenance goal in pounds",
        "intake": [1700, 1750, 1800, 1650, 1720, 1780, 1690],
        "weighIns": [[8, 70.4], [3, 70.0]],
        "maintenance": 2290, "margin": 120, "activityFactor": 1.375,
        "plan": 2300, "today": 0,
        "goal": "maintain", "goalKg": None, "unit": "lb",
    },
]

if __name__ == "__main__":
    examples = [dict(case, expected=forecast(case)) for case in CASES]
    path = Path(__file__).with_name("examples.json")
    path.write_text(json.dumps(examples, indent=2) + "\n")
    for example in examples:
        print(example["name"], json.dumps(example["expected"]))
