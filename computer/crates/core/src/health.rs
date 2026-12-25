//! Diet quality and health age (shared/health-insights).
use chrono::NaiveDate;
use fud_types::{Value, json, t};

use crate::{
    days,
    diary::span,
    model::{Exercise, Food},
    store::Data,
};

fn ramp(x: f64, zero: f64, full: f64) -> f64 {
    ((x - zero) / (full - zero)).clamp(0.0, 1.0)
}

fn half_up(x: f64) -> i64 {
    (x + 0.5).floor() as i64
}

pub fn round1(x: f64) -> f64 {
    let value = (x.abs() * 10.0 + 0.5).floor() / 10.0;
    if x < 0.0 && value != 0.0 {
        -value
    } else {
        value
    }
}

fn through(x: f64, anchors: &[(f64, f64)]) -> f64 {
    let (first, last) = (anchors[0], anchors[anchors.len() - 1]);
    if x <= first.0 {
        return first.1;
    }
    let pair = anchors.windows(2).find(|pair| x <= pair[1].0);
    pair.map_or(last.1, |pair| {
        pair[0].1 + (pair[1].1 - pair[0].1) * (x - pair[0].0) / (pair[1].0 - pair[0].0)
    })
}

/// Key, name and the points it is worth.
pub const PARTS: [(&str, &str, f64); 8] = [
    ("fiber", "fiber", 15.0),
    ("fatQuality", "fat quality", 15.0),
    ("micronutrients", "vitamins and minerals", 20.0),
    ("protein", "protein", 10.0),
    ("omega3", "omega-3", 5.0),
    ("addedSugar", "added sugar", 15.0),
    ("saturatedFat", "saturated fat", 10.0),
    ("sodium", "sodium", 10.0),
];
const FIBER: usize = 0;
const FAT_QUALITY: usize = 1;
const MICRO: usize = 2;
const PROTEIN: usize = 3;
const OMEGA: usize = 4;
const SUGAR: usize = 5;
const SATURATED: usize = 6;
const SODIUM: usize = 7;

const DAILY: [(&str, f64); 12] = [
    ("potassium", 4700.0),
    ("calcium", 1300.0),
    ("iron", 18.0),
    ("magnesium", 420.0),
    ("zinc", 11.0),
    ("vitaminA", 900.0),
    ("vitaminC", 90.0),
    ("vitaminD", 20.0),
    ("vitaminE", 15.0),
    ("vitaminK", 120.0),
    ("vitaminB12", 2.4),
    ("folate", 400.0),
];

pub type Parts = [Option<f64>; 8];

pub fn score_day(foods: &[Food]) -> Result<(f64, Parts), &'static str> {
    let positive = |value: f64| {
        if value.is_finite() && value > 0.0 {
            value
        } else {
            0.0
        }
    };
    let amount = |food: &Food, key: &str| {
        food.amount(key)
            .filter(|value| value.is_finite() && *value >= 0.0)
    };
    let kcal: f64 = foods
        .iter()
        .map(|food| positive(food.calories as f64))
        .sum();
    if kcal < 500.0 {
        return Err("tooFewCalories");
    }
    // The energy of the foods that carry a nutrient, and how much they carry.
    let sums = |key: &str| {
        foods
            .iter()
            .filter_map(|food| Some((positive(food.calories as f64), amount(food, key)?)))
            .fold((0.0, 0.0), |sum, one| (sum.0 + one.0, sum.1 + one.1))
    };
    // Per 1,000 kcal, when at least 60% of the day's energy carries it.
    let density = |key: &str| {
        let (known, total) = sums(key);
        (known / kcal >= 0.6).then_some(total / known * 1000.0)
    };
    let mut parts: Parts = [None; 8];
    parts[FIBER] = density("fiber").map(|fiber| (fiber / 14.0).clamp(0.0, 1.0));
    if let Some(saturated) = density("saturatedFat") {
        let (low, high) = match (density("monounsaturatedFat"), density("polyunsaturatedFat")) {
            (Some(mono), Some(poly)) => (saturated, mono + poly),
            _ => foods
                .iter()
                .filter_map(|food| Some((food, amount(food, "saturatedFat")?)))
                .fold((0.0, 0.0), |sum, (food, saturated)| {
                    let rest =
                        positive(food.fat) - saturated - amount(food, "transFat").unwrap_or(0.0);
                    (sum.0 + saturated, sum.1 + rest.max(0.0))
                }),
        };
        if low > 0.0 {
            parts[FAT_QUALITY] = Some(ramp(high / low, 1.2, 2.5));
        } else if high > 0.0 {
            parts[FAT_QUALITY] = Some(1.0);
        }
        parts[SATURATED] = Some(ramp(saturated * 9.0 / 1000.0, 0.16, 0.08));
    }
    let adequate = |(key, daily): &(&str, f64)| {
        if sums(key).1 >= *daily {
            Some(1.0)
        } else {
            density(key).map(|density| (density * 2.0 / daily).min(1.0))
        }
    };
    let micro: Vec<f64> = DAILY.iter().filter_map(adequate).collect();
    if micro.len() >= 4 {
        parts[MICRO] = Some(micro.iter().sum::<f64>() / micro.len() as f64);
    }
    let grams = |read: fn(&Food) -> f64| foods.iter().map(|food| positive(read(food))).sum::<f64>();
    let protein = grams(|food| food.protein);
    let energy = 4.0 * protein + 4.0 * grams(|food| food.carbs) + 9.0 * grams(|food| food.fat);
    let energy = if energy > 0.0 { energy } else { kcal };
    parts[PROTEIN] = Some((4.0 * protein / energy / 0.15).clamp(0.0, 1.0));
    parts[OMEGA] = density("omega3").map(|omega| (omega / 0.8).clamp(0.0, 1.0));
    parts[SUGAR] = density("addedSugar").map(|sugar| ramp(sugar * 4.0 / 1000.0, 0.26, 0.065));
    parts[SODIUM] = density("sodium").map(|sodium| ramp(sodium, 2000.0, 1100.0));
    let (mut available, mut weighted) = (0.0, 0.0);
    for (part, score) in PARTS.iter().zip(parts) {
        if let Some(score) = score {
            available += part.2;
            weighted += part.2 * score;
        }
    }
    if available < 50.0 {
        Err("notEnoughDetail")
    } else {
        Ok((100.0 * weighted / available, parts))
    }
}

#[derive(Debug, Default)]
pub struct Period {
    pub scored: usize,
    pub score: Option<f64>,
    pub parts: Parts,
    pub lowest: Option<usize>,
}

impl Period {
    pub fn rounded(&self) -> Option<i64> {
        self.score.map(half_up)
    }

    pub fn grade(&self) -> Option<&'static str> {
        self.rounded().map(|score| match score {
            80.. => "excellent",
            60.. => "good",
            40.. => "fair",
            _ => "needsWork",
        })
    }
}

pub fn score_period(days: &[(f64, Parts)], least: usize) -> Period {
    if days.is_empty() || days.len() < least {
        return Period {
            scored: days.len(),
            ..Period::default()
        };
    }
    let mut parts: Parts = [None; 8];
    let mut lowest = None;
    let mut gap = 1e-9;
    for (index, part) in PARTS.iter().enumerate() {
        let known: Vec<f64> = days.iter().filter_map(|day| day.1[index]).collect();
        if known.is_empty() {
            continue;
        }
        let mean = known.iter().sum::<f64>() / known.len() as f64;
        parts[index] = Some(mean);
        if part.2 * (1.0 - mean) > gap {
            gap = part.2 * (1.0 - mean);
            lowest = Some(index);
        }
    }
    let score = days.iter().map(|day| day.0).sum::<f64>() / days.len() as f64;
    Period {
        scored: days.len(),
        score: Some(score),
        parts,
        lowest,
    }
}

/// Scores the last `count` days up to `day`, today included.
pub fn diet(data: &Data, day: NaiveDate, count: i64, least: usize) -> Period {
    let foods = span(&data.foods, days::add(day, 1 - count), day);
    let scores: Vec<_> = foods
        .chunk_by(|a, b| a.day == b.day)
        .filter_map(|day| score_day(day).ok())
        .collect();
    score_period(&scores, least)
}

#[derive(Clone, Debug, Default)]
pub struct Body {
    pub age: i64,
    pub sex: String,
    pub height_cm: f64,
    pub weight_kg: f64,
    pub activity: String,
    pub body_fat: Option<f64>,
    pub workout_minutes: Option<f64>,
    pub steps: Option<f64>,
    pub diet: Option<f64>,
    pub water: Option<f64>,
    pub start_kg: Option<f64>,
    pub trains_elsewhere: bool,
}

const BMI: [(f64, f64); 10] = [
    (15.0, 4.0),
    (17.0, 2.0),
    (18.5, 0.5),
    (20.0, 0.0),
    (25.0, 0.0),
    (27.5, 1.0),
    (30.0, 2.5),
    (35.0, 5.0),
    (40.0, 8.0),
    (45.0, 10.0),
];
const FAT_MALE: [(f64, f64); 6] = [
    (5.0, 0.0),
    (20.0, 0.0),
    (25.0, 1.0),
    (30.0, 2.5),
    (35.0, 5.0),
    (40.0, 8.0),
];
const FAT_FEMALE: [(f64, f64); 6] = [
    (12.0, 0.0),
    (30.0, 0.0),
    (35.0, 1.0),
    (40.0, 2.5),
    (45.0, 5.0),
    (50.0, 8.0),
];
const MINUTES: [(f64, f64); 5] = [
    (0.0, 2.0),
    (60.0, 0.5),
    (150.0, -1.5),
    (300.0, -3.0),
    (450.0, -3.5),
];
const STEPS: [(f64, f64); 5] = [
    (2000.0, 2.0),
    (4000.0, 0.5),
    (7000.0, -1.5),
    (10_000.0, -3.0),
    (12_500.0, -3.5),
];
const WATER: [(f64, f64); 3] = [(0.25, 0.5), (0.5, 0.0), (1.0, -0.5)];

/// In the shape of `shared/health-insights/vectors.json`.
pub fn health_age(body: &Body) -> Result<Value, &'static str> {
    if body.age < 18 {
        return Err("under18");
    }
    if !(body.height_cm.is_finite()
        && body.weight_kg.is_finite()
        && body.height_cm > 0.0
        && body.weight_kg > 0.0)
    {
        return Err("missingBody");
    }
    let known = |value: Option<f64>| value.filter(|value| value.is_finite() && *value >= 0.0);
    let squared = (body.height_cm / 100.0).powi(2);
    let bmi = body.weight_kg / squared;
    let (mut weight, mut weight_source) = (through(bmi, &BMI), "bmi");
    if let Some(fat) = body
        .body_fat
        .filter(|fat| bmi >= 25.0 && (0.02..=0.70).contains(fat))
    {
        let (male, female) = (
            through(fat * 100.0, &FAT_MALE),
            through(fat * 100.0, &FAT_FEMALE),
        );
        let years = match body.sex.as_str() {
            "male" => male,
            "female" => female,
            _ => (male + female) / 2.0,
        };
        if years < weight {
            (weight, weight_source) = (years, "bodyFat");
        }
    }
    let stated = match body.activity.as_str() {
        "sedentary" => 1.5,
        "light" => 0.0,
        "active" => -2.0,
        "veryActive" | "extraActive" => -2.5,
        _ => -1.0,
    };
    let (mut activity, mut activity_source) = (stated, "activityLevel");
    let workouts =
        known(body.workout_minutes).map(|minutes| (through(minutes, &MINUTES), "workouts"));
    let steps = known(body.steps).map(|steps| (through(steps, &STEPS), "steps"));
    // The better signal; workouts win a tie.
    let best = match (workouts, steps) {
        (Some(workouts), Some(steps)) if steps.0 < workouts.0 => Some(steps),
        (workouts, steps) => workouts.or(steps),
    };
    if let Some((years, source)) = best {
        let most = stated + if body.trains_elsewhere { 0.0 } else { 1.0 };
        if years <= most {
            (activity, activity_source) = (years, source);
        } else {
            activity = most;
        }
    }
    let diet = known(body.diet);
    let diet_years = diet.map_or(0.0, |score| (50.0 - score.min(100.0)) * 0.06);
    let water = known(body.water);
    let water_years = water.map_or(0.0, |ratio| through(ratio, &WATER));
    let total = (weight + activity + diet_years + water_years).clamp(-8.0, 12.0);
    let age = body.age as f64;
    let value = (age + total).max(18.0);
    let start = body.start_kg.filter(|kg| kg.is_finite() && *kg > 0.0);
    Ok(json!({
        "healthAge": round1(value), "wholeYears": half_up(value), "difference": round1(value - age), "bmi": round1(bmi),
        "totalYears": round1(total), "weightYears": round1(weight), "weightSource": weight_source, "activityYears": round1(activity),
        "activitySource": activity_source, "dietYears": round1(diet_years), "dietUsed": diet.is_some(), "waterYears": round1(water_years),
        "waterUsed": water.is_some(), "sinceStartYears": start.map(|kg| round1(through(bmi, &BMI) - through(kg / squared, &BMI))),
    }))
}

const WINDOW: i64 = 28;

pub fn body(data: &Data, today: NaiveDate) -> (Body, Period) {
    let profile = data.profile();
    let from = days::add(today, 1 - WINDOW);
    let diet = diet(data, today, WINDOW, 5);
    let (from_id, to_id) = (days::iso(from), days::iso(today));
    let done: Vec<_> = data
        .workouts
        .iter()
        .filter(|plan| plan.id <= to_id && crate::workouts::done(plan))
        .collect();
    let seconds: f64 = done
        .iter()
        .filter(|plan| plan.id >= from_id)
        .flat_map(|plan| &plan.exercises)
        .map(Exercise::saved_seconds)
        .sum();
    let water = data.on("water_tracking").then(|| {
        let logs = span(&data.water, from, today);
        let days = logs.chunk_by(|a, b| a.day == b.day).count();
        let goal = data.int("water_goal_ml") as f64;
        (days >= 7 && goal > 0.0)
            .then(|| logs.iter().map(|log| log.ml as f64).sum::<f64>() / days as f64 / goal)
    });
    let start = data
        .weights
        .first()
        .zip(data.weights.last())
        .filter(|(first, last)| days::between(first.day, last.day) >= 14);
    let body = Body {
        age: profile.age(today),
        sex: profile.sex.clone(),
        height_cm: profile.height_cm,
        weight_kg: data.body_weight(),
        activity: profile.activity.clone(),
        body_fat: data
            .body_fat
            .last()
            .map(|fat| fat.fraction)
            .or(profile.body_fat),
        workout_minutes: (!done.is_empty()).then_some(seconds / 60.0 / (WINDOW / 7) as f64),
        steps: None,
        diet: diet.score,
        water: water.flatten(),
        start_kg: start.map(|(first, _)| first.kg),
        trains_elsewhere: profile.trains_elsewhere,
    };
    (body, diet)
}

fn part_label(key: &str) -> String {
    match key {
        "fiber" => t!("Fiber"),
        "fatQuality" => t!("Fat Quality"),
        "micronutrients" => t!("Vitamins & Minerals"),
        "protein" => t!("Protein"),
        "omega3" => t!("Omega-3"),
        "addedSugar" => t!("Added Sugar"),
        "saturatedFat" => t!("Saturated Fat"),
        _ => t!("Sodium"),
    }
}

/// What moves the health age: key, years, whether enough is known, and why in a few words.
pub fn factors(data: &Data, body: &Body, age: &Value) -> Vec<(&'static str, f64, bool, String)> {
    let years = |key: &str| age[key].as_f64().unwrap_or(0.0);
    let weight = match body.body_fat.filter(|_| age["weightSource"] == "bodyFat") {
        Some(fat) => t!("Body fat {:.1}%", fat * 100.0),
        None => t!("BMI {:.1}", age["bmi"].as_f64().unwrap_or(0.0)),
    };
    let activity = if age["activitySource"] == "workouts" {
        t!(
            "{} workout minutes a week",
            half_up(body.workout_minutes.unwrap_or(0.0))
        )
    } else {
        t!("From your Activity Level")
    };
    let diet = body.diet.map_or_else(
        || t!("Log more food with nutrition details"),
        |score| t!("Diet quality score {}", half_up(score)),
    );
    let water = match body.water {
        Some(ratio) => t!("{}% of your water goal", half_up(ratio * 100.0)),
        None if data.on("water_tracking") => t!("Log water on at least 7 days"),
        None => t!("Water tracking is off"),
    };
    vec![
        ("weight", years("weightYears"), true, weight),
        ("activity", years("activityYears"), true, activity),
        ("diet", years("dietYears"), body.diet.is_some(), diet),
        ("water", years("waterYears"), body.water.is_some(), water),
    ]
}

pub fn view(data: &Data, today: NaiveDate) -> Value {
    let profile = data.profile();
    if profile.age(today) < 18 {
        return json!({
            "available": false, "reason": "under18", "message": t!("Health age and the diet quality score are for people of 18 and older."),
            "healthAge": null, "dietQuality": null, "trends": [],
        });
    }
    let (body, _) = body(data, today);
    let mut age_answer = Value::Null;
    if data.on("show_health_age")
        && let Ok(age) = health_age(&body)
    {
        let label = |key: &str| match key {
            "weight" => t!("Weight"),
            "activity" => t!("Activity"),
            "diet" => t!("Diet"),
            _ => t!("Water"),
        };
        let rows = factors(data, &body, &age);
        age_answer = json!({
            "years": age["wholeYears"], "exact": age["healthAge"], "realAge": body.age, "delta": age["difference"], "bmi": age["bmi"],
            "sinceStart": age["sinceStartYears"],
            "factors": rows.iter().map(|(key, years, known, reason)| {
                json!({ "key": key, "label": label(key), "years": years, "known": known, "reason": reason })
            }).collect::<Vec<_>>(),
        });
    }
    let period = |count: i64, least: usize| {
        let found = diet(data, today, count, least);
        let parts = PARTS.iter().zip(found.parts).map(|(part, score)| {
            json!({ "key": part.0, "label": part_label(part.0), "score": score.map(|score| half_up(score * 100.0)), "points": part.2 })
        });
        json!({
            "score": found.rounded(), "grade": found.grade(), "scoredDays": found.scored, "daysNeeded": (least as i64 - found.scored as i64).max(0),
            "weakest": found.lowest.map(|index| PARTS[index].0), "parts": parts.collect::<Vec<_>>(),
        })
    };
    let diet_answer = if data.on("show_diet_quality") {
        let (week, month) = (period(7, 3), period(28, 3));
        let mut main = if week["score"].is_null() {
            month.clone()
        } else {
            week.clone()
        };
        main["days"] = json!(if week["score"].is_null() { 28 } else { 7 });
        main["week"] = week;
        main["month"] = month;
        main
    } else {
        Value::Null
    };
    // The score of each of the last 8 weeks, oldest first.
    let trends: Vec<Value> = (0..8)
        .rev()
        .map(|week| {
            let end = days::add(today, -7 * week);
            json!({ "date": days::iso(end), "dietQuality": diet(data, end, 7, 3).rounded() })
        })
        .collect();
    json!({ "available": true, "reason": null, "healthAge": age_answer, "dietQuality": diet_answer, "trends": trends })
}
