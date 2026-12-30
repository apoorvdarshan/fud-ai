//! What Coach and AI apps look up in the diary (shared/coach-data). The first part turns plain values
//! into the answers, the second reads the diary.
use std::collections::BTreeMap;

use chrono::NaiveDate;
use fud_types::{Value, json, ok, t};
use serde_json::Map;

use crate::{
    days::{self, Now},
    diary::{Totals, invalid, span, unsupported},
    food::Answer,
    goals::Macro,
    health, maintenance,
    model::{DayPlan, Exercise, Food, SITES, Set, Thread, new_id, quantity_text},
    nutrients,
    parse::{self, POUNDS, num, tenth},
    person,
    store::{Data, Tx},
    workouts,
};

const MOST_DAYS: i64 = 366;
const USUAL_DAYS: i64 = 30;
/// Longer ranges give the averages and leave out each day's other nutrients.
const DAYS_WITH_NUTRIENTS: i64 = 31;
const ROWS: usize = 200;
const SAVED: usize = 60;

/// The days asked for, both included. Never past today, and a year at most.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Days {
    pub from: NaiveDate,
    pub to: NaiveDate,
    pub today: NaiveDate,
}

fn day(value: &Value) -> Option<NaiveDate> {
    days::parse(&parse::first_chars(value.as_str()?.trim(), 10))
}

impl Days {
    pub fn new(args: &Value, today: NaiveDate) -> Days {
        let last = day(&args["to"]).unwrap_or(today);
        let first =
            day(&args["from"]).unwrap_or_else(|| days::add(last.min(today), 1 - USUAL_DAYS));
        let to = first.max(last).min(today);
        let from = first.min(last).min(to).max(days::add(to, 1 - MOST_DAYS));
        Days { from, to, today }
    }

    fn has(&self, day: &Value) -> bool {
        day.as_str()
            .and_then(days::parse)
            .is_some_and(|day| day >= self.from && day <= self.to)
    }

    fn bounds(&self) -> Value {
        json!({ "from": days::iso(self.from), "to": days::iso(self.to) })
    }

    fn rows<'a>(&self, list: &'a Value) -> Vec<&'a Value> {
        let mut rows: Vec<&Value> = list
            .as_array()
            .into_iter()
            .flatten()
            .filter(|row| self.has(&row["day"]))
            .collect();
        rows.sort_by_key(|row| row["day"].as_str());
        rows
    }

    /// Today is not over, so averages leave it out unless it is all there is.
    fn finished<'a>(&self, rows: &[&'a Value]) -> Vec<&'a Value> {
        let today = days::iso(self.today);
        let past: Vec<&Value> = rows
            .iter()
            .filter(|row| row["day"] != today.as_str())
            .copied()
            .collect();
        if past.is_empty() { rows.to_vec() } else { past }
    }

    fn average(&self, rows: &[&Value], key: &str, answer: &mut Value) {
        let averaged = self.finished(rows);
        if !averaged.is_empty() {
            let sum: f64 = averaged.iter().map(|row| float(&row["amount"])).sum();
            answer[key] = num((sum / averaged.len() as f64).round());
            answer["average_leaves_out_today"] = (averaged.len() < rows.len()).into();
        }
    }
}

fn float(value: &Value) -> f64 {
    value.as_f64().unwrap_or(0.0)
}

/// Foods often have only thousandths of a B vitamin or an amino acid, so those keep three decimals.
fn rounded(export: &str, value: f64) -> Value {
    let tenths = nutrients::ALL
        .iter()
        .any(|one| !nutrients::is_mapped(one.key) && one.export_key() == export);
    num(if tenths {
        tenth(value)
    } else {
        (value * 1000.0).round() / 1000.0
    })
}

pub fn nutrition(input: &Value, range: &Days) -> Value {
    let rows = range.rows(&input["days"]);
    let mut goals = Map::new();
    for goal in input["goals"].as_array().into_iter().flatten() {
        let limit = goal["isLimit"] == true;
        if limit || float(&goal["amount"]) > 0.0 {
            let kind = if limit { "limit" } else { "target" };
            goals.insert(
                goal["key"].as_str().unwrap_or_default().into(),
                json!({ "amount": goal["amount"], "type": kind }),
            );
        }
    }
    let mut answer = range.bounds();
    answer["current_goals"] = json!({
        "calories": input["calories"], "protein_g": input["protein"], "carbs_g": input["carbs"], "fat_g": input["fat"], "nutrients": goals,
    });
    answer["days_with_food"] = rows.len().into();
    const MACROS: [(&str, &str); 3] = [
        ("protein", "protein_g"),
        ("carbs", "carbs_g"),
        ("fat", "fat_g"),
    ];
    let averaged = range.finished(&rows);
    if !averaged.is_empty() {
        let count = averaged.len() as f64;
        let average = |read: &dyn Fn(&Value) -> f64| {
            averaged.iter().map(|row| read(row)).sum::<f64>() / count
        };
        let mut row = json!({ "calories": num(average(&|day| float(&day["calories"])).round()) });
        for (key, name) in MACROS {
            row[name] = num(tenth(average(&|day| float(&day[key]))));
        }
        let mut sums = BTreeMap::<&str, f64>::new();
        for (key, amount) in averaged
            .iter()
            .filter_map(|day| day["nutrients"].as_object())
            .flatten()
        {
            *sums.entry(key).or_default() += float(amount);
        }
        for (key, sum) in sums {
            row[key] = rounded(key, sum / count);
        }
        answer["average_per_day_with_food"] = row;
        answer["average_leaves_out_today"] = (averaged.len() < rows.len()).into();
    }
    let detailed = days::between(range.from, range.to) < DAYS_WITH_NUTRIENTS;
    let row = |day: &&Value| {
        let mut row = json!({ "date": day["day"], "calories": day["calories"] });
        for (key, name) in MACROS {
            row[name] = num(tenth(float(&day[key])));
        }
        for (key, amount) in day["nutrients"]
            .as_object()
            .into_iter()
            .flatten()
            .filter(|_| detailed)
        {
            if row.get(key).is_none() {
                row[key] = rounded(key, float(amount));
            }
        }
        row
    };
    answer["days"] = rows.iter().map(row).collect();
    answer
}

pub fn water(input: &Value, range: &Days) -> Value {
    let rows: Vec<&Value> = range
        .rows(&input["days"])
        .into_iter()
        .filter(|row| float(&row["amount"]) > 0.0)
        .collect();
    let reached = |row: &Value| float(&row["amount"]) >= float(&input["goalMl"]);
    let mut answer = range.bounds();
    answer["tracking_on"] = input["isTracked"].clone();
    answer["goal_ml"] = input["goalMl"].clone();
    answer["days_with_water"] = rows.len().into();
    answer["days_goal_reached"] = rows.iter().filter(|row| reached(row)).count().into();
    range.average(&rows, "average_ml", &mut answer);
    answer["days"] = rows
        .iter()
        .map(|row| json!({ "date": row["day"], "ml": row["amount"], "goal_reached": reached(row) }))
        .collect();
    answer
}

/// `range` is `None` for every measurement.
pub fn measurements(input: &Value, range: Option<&Days>) -> Value {
    let mut rows: Vec<&Value> = input
        .as_array()
        .into_iter()
        .flatten()
        .filter(|row| range.is_none_or(|range| range.has(&row["day"])))
        .collect();
    rows.sort_by_key(|row| row["day"].as_str());
    let mut answer = range.map_or_else(|| json!({}), Days::bounds);
    answer["count"] = rows.len().into();
    let row = |entry: &&Value| {
        let mut row = json!({ "date": entry["day"] });
        for (key, value) in entry["values"].as_object().into_iter().flatten() {
            row[key] = num((float(value) * 100.0).round() / 100.0);
        }
        if !entry["frame"].is_null() {
            row["frame"] = entry["frame"].clone();
        }
        row
    };
    answer["measurements"] = rows[rows.len().saturating_sub(ROWS)..]
        .iter()
        .map(row)
        .collect();
    answer
}

fn weekday_names(weekdays: &Value) -> String {
    let on: Vec<i64> = weekdays
        .as_array()
        .into_iter()
        .flatten()
        .filter_map(Value::as_i64)
        .collect();
    let names = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];
    let found: Vec<&str> = (1..)
        .zip(names)
        .filter(|(day, _)| on.contains(day))
        .map(|(_, name)| name)
        .collect();
    if found.len() == names.len() {
        "every day".into()
    } else {
        found.join(", ")
    }
}

pub fn saved_foods(input: &Value) -> Value {
    let list = |key: &str| input[key].as_array().cloned().unwrap_or_default();
    let row = |food: &Value, more: Value| {
        let mut row = json!({
            "name": food["name"], "calories": food["calories"], "protein_g": num(tenth(float(&food["protein"]))),
            "carbs_g": num(tenth(float(&food["carbs"]))), "fat_g": num(tenth(float(&food["fat"]))),
        });
        if !food["serving"].is_null() {
            row["serving"] = food["serving"].clone();
        }
        for (key, value) in more.as_object().into_iter().flatten() {
            row[key] = value.clone();
        }
        row
    };
    let favorites = list("favorites");
    let repeating = list("repeating");
    let repeating = repeating.iter().map(|one| {
        let time = days::minutes_text(one["minuteOfDay"].as_i64().unwrap_or(0));
        row(&one["food"], json!({ "meal": one["meal"], "days": weekday_names(&one["weekdays"]), "time": time, "paused": one["isPaused"] }))
    });
    let mut planned = list("planned");
    planned.sort_by(|a, b| a["day"].as_str().cmp(&b["day"].as_str()));
    let planned = planned.iter().take(ROWS).map(|one| {
        row(
            &one["food"],
            json!({ "meal": one["meal"], "date": one["day"] }),
        )
    });
    json!({
        "favorites_count": favorites.len(), "favorites": favorites.iter().take(SAVED).map(|food| row(food, json!({}))).collect::<Vec<_>>(),
        "repeating": repeating.collect::<Vec<_>>(), "planned": planned.collect::<Vec<_>>(),
    })
}

pub fn insights(input: &Value) -> Value {
    let off = || json!({ "turned_off_in_settings": true });
    let unknown = || json!({ "not_enough_data": true });
    let diet = |found: &Value| {
        if found.is_null() {
            return unknown();
        }
        let mut row = json!({ "score_of_100": found["score"], "grade": found["grade"], "days_scored": found["scoredDays"] });
        if !found["weakest"].is_null() {
            row["weakest_part"] = found["weakest"].clone();
        }
        row
    };
    let age = &input["healthAge"];
    let factors = || age["factors"].as_array().into_iter().flatten();
    let name = |factor: &Value| factor["name"].as_str().unwrap_or_default().to_string();
    let years: Map<String, Value> = factors()
        .filter(|one| one["isKnown"] == true)
        .map(|one| (name(one), num(tenth(float(&one["years"])))))
        .collect();
    let health_age = match (input["isHealthAgeShown"] == true, age.is_null()) {
        (false, _) => off(),
        (_, true) => unknown(),
        _ => json!({
            "health_age": age["years"], "real_age": age["age"], "years_added_by": years,
            "not_enough_data_for": factors().filter(|one| one["isKnown"] != true).map(name).collect::<Vec<_>>(),
        }),
    };
    json!({
        "logging_streak_days": input["streakDays"], "food_logged_today": input["hasLoggedToday"],
        "energy": {
            "estimated_maintenance_calories": input["maintenance"],
            "based_on": if input["maintenanceFromLogs"] == true { "food and weight logs" } else { "profile details" },
            "calorie_goal": input["calorieGoal"], "goal_minus_maintenance": num(float(&input["calorieGoal"]) - float(&input["maintenance"])),
        },
        "diet_quality": if input["isDietShown"] == true {
            json!({ "last_7_days": diet(&input["dietLast7Days"]), "last_28_days": diet(&input["dietLast28Days"]) })
        } else {
            off()
        },
        "health_age": health_age,
    })
}

// Reading the diary

pub fn read(data: &Data, name: &str, args: &Value, now: &Now) -> Option<Answer> {
    let today = now.date_naive();
    let days = Days::new(args, today);
    Some(Ok(ok(match name {
        "get_data_summary" => summary(data, today),
        "get_nutrition_totals" => nutrition(&nutrition_input(data, &days), &days),
        "get_water_history" => water(&water_input(data, &days), &days),
        "get_steps" => {
            let mut answer = days.bounds();
            (answer["connected"], answer["note"]) = (false.into(), only_phone(t!("Steps")).into());
            (answer["days_with_steps"], answer["days"]) = (0.into(), json!([]));
            answer
        }
        "get_health_workouts" => {
            let mut answer = days.bounds();
            (answer["connected"], answer["note"]) = (
                false.into(),
                only_phone(t!("Workouts from a watch or other apps")).into(),
            );
            (answer["count"], answer["total_minutes"], answer["workouts"]) =
                (0.into(), 0.into(), json!([]));
            answer
        }
        "get_body_measurements" => {
            let all = ["from", "to"]
                .iter()
                .all(|key| args[*key].as_str().is_none_or(str::is_empty));
            measurements(&measurement_input(data), (!all).then_some(&days))
        }
        "get_saved_foods" => saved_foods(&saved_input(data, today)),
        "get_insights" => insight_answer(data, today),
        "get_app_guide" => guide(data),
        "get_food_entries" => food_entries(data, &Logs::new(args, today, 200, 365)),
        "get_calorie_totals" => calorie_totals(data, &Logs::new(args, today, 0, 0)),
        "get_weight_history" => {
            let logs = Logs::new(args, today, 365, 365);
            let row = |it: &crate::model::Weight| json!({ "date": days::iso(it.day), "kg": num(tenth(it.kg)), "lbs": num(tenth(it.kg * POUNDS)) });
            logs.answer(
                "weights",
                span(&data.weights, logs.from, logs.to).iter().map(row),
            )
        }
        "get_body_fat_history" => {
            let logs = Logs::new(args, today, 365, 365);
            let row = |it: &crate::model::BodyFat| json!({ "date": days::iso(it.day), "percent": (it.fraction * 100.0).round() as i64 });
            logs.answer(
                "body_fats",
                span(&data.body_fat, logs.from, logs.to).iter().map(row),
            )
        }
        "get_fasting_history" => fasting(data, &Logs::new(args, today, 200, 365), now),
        "get_workout_history" => {
            let logs = Logs::new(args, today, 100, 200);
            logs.answer(
                "workouts",
                done_plans(data, &logs).map(|plan| session(data, plan)),
            )
        }
        "get_workout_plans" => plans(data, args, now),
        "get_workout_preferences" => preferences(data),
        "get_training_summary" => training(data, &Logs::new(args, today, 0, 0)),
        "get_exercise_lift_history" => return Some(lift_history(data, args, today)),
        "open_screen" | "set_diary_date" | "open_food_entry" => {
            return Some(Err(unsupported(t!(
                "This only works on the phone. On the computer, open the Fud AI app, or use fud-ai web or fud-ai tui."
            ))));
        }
        _ => return None,
    })))
}

fn only_phone(what: String) -> String {
    t!("{what} are only in Fud AI on the phone. The diary of this computer doesn't have them.")
}

/// The range of the plain logs: 30 days before `to` unless given, and as long as asked for.
struct Logs {
    from: NaiveDate,
    to: NaiveDate,
    limit: usize,
}

fn limit(args: &Value, usual: usize, most: usize) -> usize {
    parse::number(&args["limit"])
        .map_or(usual, |limit| limit.clamp(1.0, most.max(1) as f64) as usize)
}

impl Logs {
    fn new(args: &Value, today: NaiveDate, usual: usize, most: usize) -> Logs {
        let to = day(&args["to"]).unwrap_or(today);
        let from = day(&args["from"]).unwrap_or_else(|| days::add(to, -30));
        Logs {
            from: from.min(to),
            to: to.max(from),
            limit: limit(args, usual, most),
        }
    }

    fn answer(&self, name: &str, rows: impl Iterator<Item = Value>) -> Value {
        let mut rows = rows.peekable();
        let found: Vec<Value> = rows.by_ref().take(self.limit).collect();
        let mut answer = json!({ "from": days::iso(self.from), "to": days::iso(self.to), "count": found.len(), name: found });
        if rows.peek().is_some() {
            answer["truncated"] = true.into();
        }
        answer
    }
}

fn done_plans<'a>(data: &'a Data, logs: &Logs) -> impl Iterator<Item = &'a DayPlan> + use<'a> {
    let (from, to) = (days::iso(logs.from), days::iso(logs.to));
    data.workouts
        .iter()
        .filter(move |plan| plan.id >= from && plan.id <= to && workouts::done(plan))
}

fn summary(data: &Data, today: NaiveDate) -> Value {
    let row = |days: Vec<NaiveDate>| json!({ "count": days.len(), "first_date": days.first().map(|day| days::iso(*day)), "last_date": days.last().map(|day| days::iso(*day)) });
    let mut answer = json!({
        "weights": row(data.weights.iter().map(|it| it.day).collect()), "body_fats": row(data.body_fat.iter().map(|it| it.day).collect()),
        "foods": row(data.eaten(today).iter().map(|it| it.day).collect()),
        "fasting": { "count": data.fasts.len(), "active": data.active_fast().is_some() },
    });
    if data.on("workout_diary") {
        answer["workouts"] = row(data
            .workouts
            .iter()
            .filter(|plan| workouts::done(plan))
            .filter_map(|plan| days::parse(&plan.id))
            .collect());
        answer["workout_plans"] = json!({ "count": data.workouts.len() });
    }
    answer
}

fn nutrition_input(data: &Data, range: &Days) -> Value {
    let profile = data.profile();
    let goals = nutrients::ALL.iter().filter_map(|one| {
        let limit = one.goal.as_ref()?.limit;
        Some(json!({ "key": one.export_key(), "amount": num(person::nutrient_goal(data, one)?), "isLimit": limit }))
    });
    let day = |foods: &[Food]| {
        let totals = Totals::of(foods);
        let mut amounts = BTreeMap::<String, f64>::new();
        for (key, amount) in foods
            .iter()
            .flat_map(|food| nutrients::exported(&food.nutrients))
        {
            *amounts.entry(key).or_default() += amount;
        }
        json!({
            "day": days::iso(foods[0].day), "calories": totals.calories, "protein": totals.protein, "carbs": totals.carbs, "fat": totals.fat,
            "nutrients": amounts,
        })
    };
    let grams = |one: Macro| profile.grams(one, range.today);
    json!({
        "calories": profile.calories(range.today), "protein": grams(Macro::Protein), "carbs": grams(Macro::Carbs), "fat": grams(Macro::Fat),
        "goals": goals.collect::<Vec<_>>(),
        "days": span(&data.foods, range.from, range.to).chunk_by(|a, b| a.day == b.day).map(day).collect::<Vec<_>>(),
    })
}

fn water_input(data: &Data, range: &Days) -> Value {
    let logs = span(&data.water, range.from, range.to).chunk_by(|a, b| a.day == b.day);
    let rows = logs.map(|day| json!({ "day": days::iso(day[0].day), "amount": day.iter().map(|log| log.ml).sum::<i64>() }));
    json!({ "isTracked": data.on("water_tracking"), "goalMl": data.int("water_goal_ml"), "days": rows.collect::<Vec<_>>() })
}

fn measurement_input(data: &Data) -> Value {
    let profile = data.profile();
    let (female, height) = (profile.sex == "female", profile.height_cm);
    let rows = data.measurements.iter().filter(|entry| !entry.sites.is_empty()).map(|entry| {
        let mut values = Map::new();
        for (site, _) in SITES {
            if let Some(cm) = entry.cm(site) {
                let name = if site == "upperArm" { "upper_arm" } else { site };
                values.insert(format!("{name}_cm"), cm.into());
            }
        }
        let worked_out = [
            ("waist_to_hip", entry.waist_to_hip()),
            ("waist_to_height", entry.waist_to_height(height)),
            ("navy_body_fat_percent", entry.navy_body_fat(female, height)),
        ];
        values.extend(worked_out.into_iter().filter_map(|(key, value)| Some((key.to_string(), value?.into()))));
        json!({ "day": days::iso(entry.day), "values": values, "frame": entry.frame(female, height) })
    });
    rows.collect()
}

fn saved_input(data: &Data, today: NaiveDate) -> Value {
    let saved = |food: &Food| json!({ "name": food.name, "calories": food.calories, "protein": food.protein, "carbs": food.carbs, "fat": food.fat, "serving": food.serving_text() });
    let repeating = data.repeating.iter().map(|one| {
        json!({ "food": saved(&one.food), "meal": one.food.meal, "weekdays": one.weekdays, "minuteOfDay": one.minute, "isPaused": one.paused })
    });
    let planned = data.foods[data.eaten(today).len()..].iter();
    json!({
        "favorites": data.favorites.iter().map(|favorite| saved(&favorite.0.food)).collect::<Vec<_>>(), "repeating": repeating.collect::<Vec<_>>(),
        "planned": planned.map(|food| json!({ "food": saved(food), "meal": food.meal, "day": days::iso(food.day) })).collect::<Vec<_>>(),
    })
}

fn insight_answer(data: &Data, today: NaiveDate) -> Value {
    let profile = data.profile();
    let (maintenance, _, from_logs) = maintenance::shown(data, today);
    let (streak, logged) = data.streak(today);
    let adult = profile.age(today) >= 18;
    let diet = |count: i64| {
        let found = health::diet(data, today, count, 3);
        found.rounded().filter(|_| adult).map(|score| {
            let grade = found.grade().map(|grade| if grade == "needsWork" { "needs work" } else { grade });
            json!({ "score": score, "grade": grade, "scoredDays": found.scored, "weakest": found.lowest.map(|index| health::PARTS[index].1) })
        })
    };
    let (body, _) = health::body(data, today);
    let age = health::health_age(&body).ok().map(|age| {
        let factors = health::factors(data, &body, &age);
        let factors = factors.iter().map(|(name, years, known, _)| json!({ "name": name, "years": years, "isKnown": known }));
        json!({ "years": age["wholeYears"], "age": body.age, "factors": factors.collect::<Vec<_>>() })
    });
    let mut answer = insights(&json!({
        "streakDays": streak, "hasLoggedToday": logged, "maintenance": maintenance, "maintenanceFromLogs": from_logs,
        "calorieGoal": profile.calories(today), "isDietShown": data.on("show_diet_quality"), "dietLast7Days": diet(7), "dietLast28Days": diet(28),
        "isHealthAgeShown": data.on("show_health_age"), "healthAge": age,
    }));
    if !adult {
        let adults = json!({ "available": false, "note": t!("Only for people of 18 and older.") });
        (answer["diet_quality"], answer["health_age"]) = (adults.clone(), adults);
    }
    answer["challenge"] = json!({ "available": false, "note": t!("The weekly challenge is only in Fud AI on the phone.") });
    answer
}

fn guide(data: &Data) -> Value {
    let topics: Vec<(String, String)> =
        serde_json::from_str(include_str!("../data/guide.json")).unwrap_or_default();
    let starts = data.meal_starts().map(days::minutes_text);
    json!({
        "settings_now": {
            "meals_start_at": { "breakfast": starts[0], "lunch": starts[1], "dinner": starts[2], "snack": starts[3] },
            "weight_unit": data.word("weight_unit"), "height_unit": data.word("height_unit"), "water_unit": data.word("water_unit"),
            "energy_unit": data.word("energy_unit"), "week_starts_on": if data.on("week_starts_monday") { "Monday" } else { "Sunday" },
            "water_tracking": data.on("water_tracking"), "water_goal_ml": data.int("water_goal_ml"), "fasting_tracking": data.on("fasting_tracking"),
            "workouts": data.on("workout_diary"), "adaptive_goals": data.on("adaptive_goals"),
            "works_out_outside_app": data.profile().trains_elsewhere, "health_data_connected": false,
            "allergen_sensitivities": data.profile().allergens,
        },
        "guide": topics.iter().map(|(topic, how)| json!({ "topic": topic, "how": how })).collect::<Vec<_>>(),
    })
}

fn food_entries(data: &Data, logs: &Logs) -> Value {
    let today = days::day_of(chrono::Local::now().timestamp_millis());
    let foods = span(data.eaten(today), logs.from, logs.to).iter().map(|food| {
        let mut row = json!({
            "entry_id": food.id, "date": days::iso(food.day), "time": days::clock(food.at), "name": food.name, "kcal": food.calories,
            "protein_g": num(food.protein), "carbs_g": num(food.carbs), "fat_g": num(food.fat), "meal_type": food.meal, "source": food.source,
            "has_photo": !food.photos.is_empty(),
        });
        if let Some(grams) = food.grams {
            row["serving_size_g"] = num(grams);
        }
        for (key, amount) in nutrients::exported(&food.nutrients) {
            if row.get(&key).is_none() {
                row[key] = num(amount);
            }
        }
        row
    });
    logs.answer("foods", foods)
}

fn calorie_totals(data: &Data, logs: &Logs) -> Value {
    let today = days::day_of(chrono::Local::now().timestamp_millis());
    let days = span(data.eaten(today), logs.from, logs.to).chunk_by(|a, b| a.day == b.day);
    let totals: Vec<Value> = days
        .map(|day| json!({ "date": days::iso(day[0].day), "kcal": Totals::of(day).calories }))
        .collect();
    json!({ "from": days::iso(logs.from), "to": days::iso(logs.to), "days_with_data": totals.len(), "totals": totals })
}

fn fasting(data: &Data, logs: &Logs, now: &Now) -> Value {
    let now = now.timestamp_millis();
    let (from, to) = (days::start(logs.from), days::start(days::add(logs.to, 1)));
    let fasts = data.fasts.iter().filter(|fast| fast.end.unwrap_or(now) >= from && fast.start < to).map(|fast| {
        let minutes = fast.minutes(now);
        json!({
            "status": if fast.end.is_none() { "active" } else { "completed" }, "started_at": days::iso_time(fast.start),
            "ended_at": fast.end.map(days::iso_time), "duration_minutes": minutes, "goal_minutes": fast.goal, "goal_reached": minutes >= fast.goal,
        })
    });
    logs.answer("sessions", fasts)
}

fn unit(data: &Data, set: &Set) -> String {
    set.unit
        .clone()
        .unwrap_or_else(|| if data.metric() { "kg" } else { "lbs" }.into())
}

fn scale(data: &Data, set: &Set) -> &'static str {
    workouts::scale_title(set.scale.as_deref().unwrap_or(&data.word("rpe_scale")))
}

fn intensity(data: &Data, exercise: &Exercise) -> &'static str {
    match workouts::intensity(exercise, &data.word("rpe_scale")) {
        "light" => "Light",
        "vigorous" => "Vigorous",
        _ => "Moderate",
    }
}

fn set_row(data: &Data, index: usize, set: &Set) -> Value {
    let mut row = json!({ "set": index + 1, "weight_unit": unit(data, set) });
    if let Some(reps) = set.reps {
        row["reps"] = reps.into();
    }
    if let Some(rpe) = set.rpe {
        row["rpe"] = num(rpe);
        row["rpe_scale"] = scale(data, set).into();
    }
    row
}

fn exercise_row(exercise: &Exercise, sets: Vec<Value>) -> Value {
    let mut row = json!({
        "catalog_id": exercise.catalog, "name": exercise.name, "target_muscles": exercise.muscles, "equipment": exercise.equipment,
        "performed": exercise.has_work(), "sets": sets,
    });
    if let Some(km) = exercise.distance_km() {
        row["distance_km"] = num(km);
    }
    row
}

fn session(data: &Data, plan: &DayPlan) -> Value {
    let exercises = plan.exercises.iter().map(|exercise| {
        let sets = exercise.sets.iter().enumerate().map(|(index, set)| {
            let mut row = set_row(data, index, set);
            row["performed"] = set.performed().into();
            if let (Some(weight), Some(kg)) = (set.weight, set.kg()) {
                (row["weight"], row["weight_kg"]) =
                    (num(weight), num((kg * 100.0).round() / 100.0));
            }
            row
        });
        let mut row = exercise_row(exercise, sets.collect());
        if exercise.saved_seconds() > 0.0 {
            row["duration_seconds"] = num(exercise.saved_seconds());
            row["intensity"] = intensity(data, exercise).into();
        }
        row
    });
    let mut answer = json!({
        "id": plan.id, "date": plan.id, "started_at": days::iso_time(plan.started), "completed_at": days::iso_time(plan.updated),
        "duration_seconds": num(plan.exercises.iter().map(Exercise::saved_seconds).sum()), "exercises": exercises.collect::<Vec<_>>(),
    });
    if let Some(burned) = data.plan_burn(plan) {
        answer["calories_burned"] = burned.into();
    }
    answer
}

/// From two weeks ago to three months ahead unless days are given.
fn plans(data: &Data, args: &Value, now: &Now) -> Value {
    let today = now.date_naive();
    let from = day(&args["from"]).unwrap_or_else(|| days::add(today, -14));
    let to = day(&args["to"]).unwrap_or_else(|| days::add(today, 90));
    let logs = Logs {
        from,
        to,
        limit: limit(args, 120, 120),
    };
    let (from, to) = (days::iso(from), days::iso(to));
    let ms = now.timestamp_millis();
    let found = data
        .workouts
        .iter()
        .filter(|plan| plan.id >= from && plan.id <= to && !plan.exercises.is_empty())
        .map(|plan| {
            let exercises = plan.exercises.iter().map(|exercise| {
                let sets = exercise.sets.iter().enumerate().map(|(index, set)| {
                    let mut row = set_row(data, index, set);
                    if let Some(weight) = set.weight {
                        row["weight"] = quantity_text(weight).into();
                    }
                    row
                });
                let mut row = exercise_row(exercise, sets.collect());
                let elapsed = exercise.elapsed_seconds(ms).max(exercise.saved_seconds());
                if elapsed > 0.0 || exercise.running.is_some() || exercise.is_cardio() {
                    let state = match exercise {
                        it if it.running.is_some() => "running",
                        it if it.saved_seconds() > 0.0 => "saved",
                        _ if elapsed > 0.0 => "paused",
                        _ => "idle",
                    };
                    row["timer"] =
                        json!({ "state": state, "elapsed_seconds": num(elapsed.floor()) });
                    if let Some(since) = exercise.running {
                        row["timer"]["running_since"] = days::iso_time(since).into();
                    }
                    row["intensity"] = intensity(data, exercise).into();
                }
                if exercise.saved_seconds() > 0.0 {
                    row["duration_seconds"] = num(exercise.saved_seconds());
                }
                row
            });
            json!({ "date": plan.id, "exercises": exercises.collect::<Vec<_>>() })
        });
    logs.answer("plans", found)
}

fn preferences(data: &Data) -> Value {
    const KEYS: [&str; 8] = [
        "workout_split",
        "workout_days",
        "workout_minutes",
        "workout_muscles",
        "workout_equipment",
        "workout_issues",
        "workout_strength",
        "rpe_scale",
    ];
    if !KEYS.iter().any(|key| data.settings.contains_key(*key)) {
        return json!({ "configured": false });
    }
    let strength = data.setting("workout_strength");
    let kg = |name: &str| strength[name].clone();
    let split = crate::settings::find("workout_split")
        .map(|setting| setting.shown(&data.setting("workout_split")));
    json!({
        "configured": true, "target_muscles": data.setting("workout_muscles"), "issues_or_injuries": data.setting("workout_issues"),
        "frequency_days_per_week": data.int("workout_days"), "duration_minutes": data.int("workout_minutes"), "split": split,
        "equipment": data.setting("workout_equipment"), "rpe_scale": workouts::scale_title(&data.word("rpe_scale")),
        "strength_kg": {
            "bench_press": kg("bench_press"), "squat": kg("squat"), "deadlift": kg("deadlift"), "overhead_press": kg("overhead_press"),
        },
    })
}

fn training(data: &Data, logs: &Logs) -> Value {
    #[derive(Default)]
    struct Sum {
        sessions: usize,
        seconds: f64,
        distance: f64,
        sets: i64,
        reps: i64,
        volume: f64,
        best: Option<f64>,
        rpe: BTreeMap<&'static str, (f64, f64)>,
    }
    let mut all = BTreeMap::<&str, Sum>::new();
    let (mut sessions, mut calories) = (0, 0);
    for plan in done_plans(data, logs) {
        sessions += 1;
        calories += data.plan_burn(plan).unwrap_or(0);
        let mut seen = std::collections::HashSet::new();
        for exercise in &plan.exercises {
            let sum = all.entry(&exercise.name).or_default();
            sum.sessions += usize::from(seen.insert(&exercise.name));
            sum.seconds += exercise.saved_seconds();
            sum.distance += exercise.distance.unwrap_or(0.0);
            for set in exercise.sets.iter().filter(|set| set.performed()) {
                let reps = set.reps.unwrap_or(0);
                sum.sets += 1;
                sum.reps += reps;
                if let Some(kg) = set.kg() {
                    sum.volume += kg * reps as f64;
                    sum.best = Some(sum.best.unwrap_or(kg).max(kg));
                }
                if let Some(rpe) = set.rpe {
                    let rated = sum.rpe.entry(scale(data, set)).or_default();
                    *rated = (rated.0 + rpe, rated.1 + 1.0);
                }
            }
        }
    }
    let rows = all.iter().map(|(name, sum)| {
        let mut row = json!({
            "name": name, "sessions": sum.sessions, "duration_seconds": num(sum.seconds), "sets": sum.sets, "reps": sum.reps,
            "external_load_volume_kg": num(tenth(sum.volume)),
        });
        if sum.distance > 0.0 {
            row["distance_km"] = num((sum.distance / 10.0).round() / 100.0);
        }
        if let Some(best) = sum.best {
            row["best_load_kg"] = num(tenth(best));
        }
        for (scale, (total, count)) in &sum.rpe {
            row["average_rpe_by_scale"][*scale] = num(tenth(total / count));
            if sum.rpe.len() == 1 {
                (row["average_rpe"], row["rpe_scale"]) = (num(tenth(total / count)), json!(scale));
            }
        }
        row
    });
    let seconds: f64 = all.values().map(|sum| sum.seconds).sum();
    json!({
        "from": days::iso(logs.from), "to": days::iso(logs.to), "sessions": sessions, "sets": all.values().map(|sum| sum.sets).sum::<i64>(),
        "reps": all.values().map(|sum| sum.reps).sum::<i64>(), "calories_burned": calories, "minutes": num((seconds / 60.0).round()),
        "timed_exercise_seconds": num(seconds), "by_exercise": rows.collect::<Vec<_>>(),
    })
}

fn lift_history(data: &Data, args: &Value, today: NaiveDate) -> Answer {
    let name =
        parse::string(&args["exercise"]).ok_or_else(|| invalid(t!("exercise is required.")))?;
    let id = parse::string(&args["catalog_id"]).unwrap_or_default();
    let to = day(&args["to"]).unwrap_or(today);
    let from = days::iso(day(&args["from"]).unwrap_or_else(|| days::add(to, -365)));
    let to = days::iso(to);
    let mut best: Option<f64> = None;
    let lifts = workouts::lifts(data, &id, &name)
        .filter(|(plan, _)| plan.id >= from && plan.id <= to)
        .take(limit(args, 60, 120));
    let sessions = lifts.map(|(plan, sets)| {
        let sets = sets.into_iter().map(|set| {
            let mut row = json!({ "reps": set.reps });
            if let (Some(weight), Some(kg)) = (set.weight, set.kg()) {
                (row["weight"], row["weight_unit"], row["weight_kg"]) = (
                    quantity_text(weight).into(),
                    unit(data, set).into(),
                    num(tenth(kg)),
                );
                best = Some(best.unwrap_or(kg).max(kg));
            }
            row
        });
        json!({ "date": plan.id, "sets": sets.collect::<Vec<_>>() })
    });
    let sessions: Vec<Value> = sessions.collect();
    let mut answer = json!({ "exercise": name, "from": from, "to": to, "count": sessions.len(), "sessions": sessions });
    if !id.is_empty() {
        answer["catalog_id"] = id.into();
    }
    if let Some(best) = best {
        answer["best_load_kg"] = num(tenth(best));
    }
    if let Some(last) = answer["sessions"].get(0).cloned() {
        answer["last_session"] = last;
    }
    Ok(ok(answer))
}

// Conversations

const THREADS: usize = 200;
const LONGEST: usize = 4 * 1024 * 1024;

/// `{thread:{id?,title,at?}, messages:[…]}`; the same id saves over the earlier one.
pub fn save(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    let given = &args["thread"];
    let messages = args["messages"]
        .as_array()
        .ok_or_else(|| invalid(t!("messages is required.")))?;
    if args["messages"].to_string().len() > LONGEST {
        return Err(invalid(t!("This conversation is too long to save.")));
    }
    let id = parse::string(&given["id"])
        .or_else(|| parse::string(given))
        .filter(|id| id.len() <= 100)
        .unwrap_or_else(new_id);
    let old = tx.data.find::<Thread>(&id);
    let title = parse::string(&given["title"])
        .or_else(|| old.map(|old| old.title.clone()))
        .unwrap_or_else(|| t!("Conversation"));
    let at = match &given["at"] {
        Value::String(text) => {
            crate::planning::moment(text).unwrap_or_else(|_| now.timestamp_millis())
        }
        _ => now.timestamp_millis(),
    };
    let thread = Thread {
        id: old.map_or(id, |old| old.id.clone()),
        title: parse::first_chars(&title, 200),
        at,
        messages: messages.clone(),
    };
    tx.quiet();
    tx.put(&thread)?;
    let extra = tx.data.threads.len().saturating_sub(THREADS);
    let oldest: Vec<String> = tx
        .data
        .threads
        .iter()
        .take(extra)
        .map(|thread| thread.id.clone())
        .collect();
    for id in oldest {
        tx.delete::<Thread>(&id)?;
    }
    Ok(ok(json!({ "id": thread.id })))
}

pub fn delete(tx: &mut Tx, args: &Value) -> Answer {
    let given = if args["thread"].is_null() {
        args
    } else {
        &args["thread"]
    };
    let id = parse::string(given)
        .or_else(|| parse::string(&given["id"]))
        .unwrap_or_default();
    let id = tx.data.find::<Thread>(&id).map(|thread| thread.id.clone());
    let id =
        id.ok_or_else(|| crate::diary::not_found(t!("That conversation isn't there any more.")))?;
    tx.delete::<Thread>(&id)?;
    tx.label(t!("Deleted a conversation"));
    Ok(ok(json!({ "id": id })))
}
