#!/usr/bin/env python3
"""Writes examples.json, the worked Weekly Challenge days both apps and the server are tested against."""
import json
from pathlib import Path


def calories(eaten, goal):
    if goal <= 0 or eaten <= 0:
        return 0
    return max(0, min(25, (127 * goal - 500 * abs(eaten - goal)) // (4 * goal)))


def share(amount, goal, full):
    if goal <= 0 or amount <= 0:
        return 0
    return min(full, (2 * full * amount + goal) // (2 * goal))


def day(name, foods, kcal, kcal_goal, protein, protein_goal, workout, water, water_goal):
    logged = foods > 0
    points = {
        "consistency": 20 if logged else 0,
        "nutrition": calories(kcal, kcal_goal) + share(protein, protein_goal, 15) if logged else 0,
        "activity": 25 if workout else 0,
        "hydration": share(water, water_goal, 15),
    }
    return {
        "name": name, "foodsLogged": foods, "calories": kcal, "calorieGoal": kcal_goal, "protein": protein,
        "proteinGoal": protein_goal, "workout": workout, "waterMl": water, "waterGoalMl": water_goal,
        "points": points, "total": sum(points.values()),
    }


days = [
    day("perfect day", 4, 2000, 2000, 130, 130, True, 2500, 2500),
    day("nothing logged", 0, 0, 2000, 0, 130, False, 0, 2500),
    day("only water", 0, 0, 2000, 0, 130, False, 1250, 2500),
    day("only a workout", 0, 0, 2000, 0, 130, True, 0, 0),
    day("5% under still gets full calorie points", 3, 1900, 2000, 0, 130, False, 0, 0),
    day("just past 5%", 3, 1880, 2000, 0, 130, False, 0, 0),
    day("15% under", 3, 1700, 2000, 65, 130, False, 0, 0),
    day("15% over", 3, 2300, 2000, 130, 130, False, 0, 0),
    day("24% over", 3, 2480, 2000, 200, 130, False, 0, 0),
    day("25% under", 2, 1500, 2000, 40, 130, False, 0, 0),
    day("breakfast only so far", 1, 420, 2150, 22, 118, False, 300, 2000),
    day("water beyond the goal is capped", 2, 1000, 2000, 50, 130, False, 6000, 2500),
    day("water tracking off", 3, 2050, 2000, 101, 130, True, 1800, 0),
    day("a drink with 0 kcal", 1, 0, 2000, 0, 130, False, 330, 2000),
    day("odd goals round half up", 3, 1733, 1977, 87, 141, False, 1111, 2350),
    day("no protein goal", 3, 2000, 2000, 80, 0, False, 0, 0),
]
Path(__file__).with_name("examples.json").write_text(json.dumps({"days": days}, indent=2) + "\n")
