//! What the screens show.
use std::collections::{BTreeMap, HashSet};

use chrono::{Datelike, NaiveDate};
use fud_types::{Value, fail, json, ok, t};

use crate::{
    days::{self, Now},
    diary::{Totals, not_found, span},
    food::{self, Answer},
    forecast,
    goals::{MACROS, Macro},
    health, maintenance,
    model::{Fast, Food, MEALS, SITES, Thread},
    nutrients,
    parse::{self, num, opt, tenth},
    person, reference,
    settings::{self, Kind},
    store::{Data, Stop},
    trend, workouts,
};

const LISTED: usize = 100;

pub fn view(data: &Data, name: &str, args: &Value, now: &Now) -> Value {
    let today = now.date_naive();
    let day = parse::day(&args["date"], now)
        .ok()
        .flatten()
        .unwrap_or(today);
    let answer = match name {
        "state" => Ok(state(data, today)),
        "home" => Ok(home(data, day, now)),
        "food" => food_view(data, args, today),
        "nutrition" => Ok(nutrition(data, day, args["nutrient"].as_str())),
        "library" => Ok(library(data, args, today)),
        "progress" => Ok(progress(data, args, now)),
        "health" => Ok(health::view(data, today)),
        "workouts" => Ok(workouts::view(data, args, now)),
        "exercises" => Ok(workouts::library_view(data, args)),
        "exercise" => workouts::exercise_view(data, args),
        "fasting" => Ok(fasting(data, now)),
        "settings" => Ok(settings_view(data)),
        "goals" => Ok(goals(data, today)),
        "coach" => Ok(coach(data, args)),
        _ => {
            return fail(
                "unsupported",
                t!("Fud AI doesn't have a screen named {name}."),
            );
        }
    };
    match answer {
        Ok(answer) => ok(answer),
        Err(Stop::Answer(answer)) => answer,
        Err(Stop::Fault(error)) => fail("failed", t!("This screen couldn't be read: {error}")),
    }
}

/// The first day of the week `day` is in, by the person's setting.
pub fn week_start(data: &Data, day: NaiveDate) -> NaiveDate {
    let weekday = days::weekday(day);
    let back = if data.on("week_starts_monday") {
        weekday - 1
    } else {
        weekday % 7
    };
    days::add(day, -back)
}

fn state(data: &Data, today: NaiveDate) -> Value {
    let theme = data.theme();
    json!({
        "onboarded": data.settings.get("onboarded") == Some(&Value::Bool(true)), "today": days::iso(today), "name": data.profile().name,
        "units": {
            "weight": data.word("weight_unit"), "height": data.word("height_unit"), "water": data.word("water_unit"),
            "energy": data.word("energy_unit"),
        },
        "theme": { "color": theme.key, "name": theme.name, "start": theme.start, "end": theme.end, "appearance": data.word("appearance") },
        "features": { "water": data.on("water_tracking"), "fasting": data.on("fasting_tracking"), "workouts": data.on("workout_diary") },
        "diary": "computer", "phone": null, "ai": null, "weekStartsOn": if data.on("week_starts_monday") { 1 } else { 7 },
        "restSeconds": data.int("rest_seconds"), "waterPresets": data.setting("water_presets"), "unreadable": data.unreadable,
    })
}

fn photo_url(food: &Food) -> Value {
    food.photos
        .first()
        .map_or(Value::Null, |id| json!(format!("/api/photo/{id}")))
}

fn meal_title(meal: &str) -> String {
    match meal {
        "breakfast" => t!("Breakfast"),
        "lunch" => t!("Lunch"),
        "dinner" => t!("Dinner"),
        "snack" => t!("Snack"),
        _ => t!("Other"),
    }
}

fn food_item(food: &Food, favorite: bool, today: NaiveDate) -> Value {
    json!({
        "type": "food", "id": food.id, "at": days::iso_time(food.at), "time": days::clock(food.at), "name": food.name, "emoji": food.emoji,
        "photo": photo_url(food), "calories": food.calories, "protein": num(tenth(food.protein)), "carbs": num(tenth(food.carbs)),
        "fat": num(tenth(food.fat)), "grams": opt(food.grams.map(tenth)), "serving": food.serving_text(), "favorite": favorite,
        "planned": food.day > today, "repeating": food.repeating.is_some(), "ml": null, "minutes": null,
    })
}

fn other_item(kind: &str, id: &str, at: i64, name: String) -> Value {
    json!({
        "type": kind, "id": id, "at": days::iso_time(at), "time": days::clock(at), "name": name, "emoji": null, "photo": null,
        "calories": null, "protein": null, "carbs": null, "fat": null, "grams": null, "serving": null, "favorite": null,
        "planned": false, "ml": null, "minutes": null,
    })
}

fn totals_json(totals: &Totals) -> Value {
    json!({
        "calories": totals.calories, "protein": num(tenth(totals.protein)), "carbs": num(tenth(totals.carbs)),
        "fat": num(tenth(totals.fat)),
    })
}

/// The sum of a nutrient, or `None` when no food says how much it has.
fn known_sum<'a>(foods: impl Iterator<Item = &'a Food>, key: &str) -> Option<f64> {
    foods
        .filter_map(|food| food.amount(key))
        .fold(None, |sum, amount| Some(sum.unwrap_or(0.0) + amount))
}

fn fiber_goal(data: &Data) -> Option<f64> {
    nutrients::find("fiber").and_then(|fiber| person::nutrient_goal(data, fiber))
}

fn home(data: &Data, day: NaiveDate, now: &Now) -> Value {
    let today = now.date_naive();
    let profile = data.profile();
    let foods = data.foods_on(day);
    let totals = Totals::of(foods);
    let goal = profile.calories(today);
    let favorites: HashSet<String> = data
        .favorites
        .iter()
        .map(|favorite| favorite.0.food.key())
        .collect();

    let mut items: Vec<(String, i64, Value)> = foods
        .iter()
        .map(|food| {
            (
                food.meal.clone(),
                food.at,
                food_item(food, favorites.contains(&food.key()), today),
            )
        })
        .collect();
    let mut at_time =
        |at: i64, item: Value| items.push((data.meal_at(days::minute_of_day(at)).into(), at, item));
    for water in span(&data.water, day, day) {
        let mut item = other_item("water", &water.id, water.at, t!("Water"));
        item["ml"] = water.ml.into();
        at_time(water.at, item);
    }
    for fast in span(&data.fasts, day, day)
        .iter()
        .filter(|fast| fast.end.is_some())
    {
        let mut item = other_item("fast", &fast.id, fast.start, t!("Fast"));
        item["minutes"] = fast.minutes(now.timestamp_millis()).into();
        item["goalHours"] = num(fast.goal as f64 / 60.0);
        at_time(fast.start, item);
    }
    items.sort_by_key(|item| item.1);
    let mut names = MEALS.to_vec();
    if foods
        .iter()
        .any(|food| !MEALS.contains(&food.meal.as_str()))
    {
        names.push("other");
    }
    let meals = names.iter().map(|name| {
        let is_here = |meal: &str| meal == *name || (*name == "other" && !MEALS.contains(&meal));
        let mut sum = Totals::default();
        foods.iter().filter(|food| is_here(&food.meal)).for_each(|food| sum.add(food));
        let items: Vec<&Value> = items.iter().filter(|item| is_here(&item.0)).map(|item| &item.2).collect();
        json!({ "key": name, "title": meal_title(name), "totals": totals_json(&sum), "items": items })
    });

    let first = week_start(data, day);
    let week = (0..7).map(|index| {
        let date = days::add(first, index);
        let foods = data.foods_on(date);
        json!({
            "date": days::iso(date), "weekday": date.format("%a").to_string(), "day": date.day(), "logged": !foods.is_empty(),
            "calories": if foods.is_empty() { Value::Null } else { Totals::of(foods).calories.into() }, "goal": goal,
        })
    });
    let (maintenance, _, _) = maintenance::shown(data, today);
    let balance = maintenance - totals.calories;
    let part = |eaten: Option<f64>, goal: Option<f64>| json!({ "eaten": opt(eaten.map(tenth)), "goal": opt(goal), "left": opt(eaten.zip(goal).map(|(eaten, goal)| tenth(goal - eaten))) });
    let of = |one: Macro| Some(profile.grams(one, today) as f64);
    let fiber = if foods.is_empty() {
        Some(0.0)
    } else {
        known_sum(foods.iter(), "fiber")
    };
    let weight = data.weights.iter().rev().find(|weight| weight.day <= day);
    let water = data.on("water_tracking").then(|| {
        let (ml, goal) = (data.water_on(day), data.int("water_goal_ml"));
        json!({ "ml": ml, "goal": goal, "left": (goal - ml).max(0) })
    });
    json!({
        "date": days::iso(day), "isToday": day == today, "isFuture": day > today, "week": week.collect::<Vec<_>>(),
        "calories": {
            "eaten": totals.calories, "goal": goal, "left": goal - totals.calories, "maintenance": maintenance, "balance": balance.abs(),
            "balanceKind": if balance >= 0 { "deficit" } else { "surplus" },
        },
        "weight": weight.map(|weight| json!({ "kg": num(tenth(weight.kg)), "date": days::iso(weight.day) })),
        "macros": {
            "protein": part(Some(totals.protein), of(Macro::Protein)), "carbs": part(Some(totals.carbs), of(Macro::Carbs)),
            "fat": part(Some(totals.fat), of(Macro::Fat)), "fiber": part(fiber, fiber_goal(data)),
        },
        "water": water, "fast": data.active_fast().filter(|_| day == today).map(|fast| running(fast, now)), "burned": data.burned_on(day),
        "streak": data.streak(today).0, "meals": meals.collect::<Vec<_>>(),
    })
}

fn running(fast: &Fast, now: &Now) -> Value {
    json!({
        "active": true, "id": fast.id, "startedAt": days::iso_time(fast.start), "goalHours": num(fast.goal as f64 / 60.0),
        "elapsedMinutes": fast.minutes(now.timestamp_millis()),
    })
}

/// Everything about one food: a logged one, or one of the library by its library id.
fn food_view(data: &Data, args: &Value, today: NaiveDate) -> Answer {
    let id = parse::string(&args["id"]).unwrap_or_default();
    let food = food::saved_food(data, &id)
        .ok_or_else(|| not_found(t!("That food isn't in the diary any more.")))?;
    let is_logged = food.at != 0
        && !["favorite-", "meal-", "reference-"]
            .iter()
            .any(|kind| id.starts_with(kind));
    let mut rows = Vec::new();
    for nutrient in &nutrients::ALL {
        if let Some(amount) = food.amount(nutrient.key) {
            rows.push(json!({
                "key": nutrient.key, "label": nutrient.label, "unit": nutrient.unit, "value": num(nutrients::rounded(nutrient.key, amount)),
                "estimated": food.nutrients.contains_key(&nutrients::estimate_mark(nutrient)), "group": nutrient.group,
            }));
        }
    }
    for (key, amount) in &food.nutrients {
        let (label, unit, group) = if nutrients::AMINO_ACIDS.contains(&key.as_str()) {
            (key[..1].to_uppercase() + &key[1..], "g", t!("Amino Acids"))
        } else if let Some((unit, name)) = nutrients::label_parts(key) {
            (name.to_string(), unit, t!("Other"))
        } else {
            continue;
        };
        rows.push(json!({ "key": key, "label": label, "unit": unit, "value": num(nutrients::rounded(key, *amount)), "estimated": false, "group": group }));
    }
    let serving = match (&food.unit, food.quantity, food.grams) {
        (Some(unit), Some(quantity), _) => Some((quantity, unit.clone())),
        (_, _, Some(grams)) => Some((grams, "g".into())),
        _ => None,
    };
    let serving = serving.map(|(amount, unit)| {
        let mut options: Vec<Value> = food
            .units
            .iter()
            .map(|one| json!({ "unit": one.unit, "grams": num(one.grams) }))
            .collect();
        if food.grams.is_some() && !food.units.iter().any(|one| one.unit == "g") {
            options.push(json!({ "unit": "g", "grams": 1 }));
        }
        json!({ "amount": num(amount), "unit": unit, "options": options })
    });
    let repeats = data
        .repeating
        .iter()
        .find(|it| Some(&it.id) == food.repeating.as_ref() || it.source.as_ref() == Some(&food.id));
    Ok(json!({
        "id": id, "name": food.name, "brand": food.brand, "emoji": food.emoji, "photo": photo_url(&food),
        "photos": food.photos.iter().map(|id| format!("/api/photo/{id}")).collect::<Vec<_>>(), "meal": food.meal,
        "date": is_logged.then(|| days::iso(food.day)), "at": is_logged.then(|| days::iso_time(food.at)),
        "time": is_logged.then(|| days::clock(food.at)), "grams": opt(food.grams.map(tenth)), "serving": serving, "servingText": food.serving_text(),
        "calories": food.calories, "protein": num(tenth(food.protein)), "carbs": num(tenth(food.carbs)), "fat": num(tenth(food.fat)),
        "nutrients": rows,
        "ingredients": food.ingredients.iter().map(|item| json!({
            "name": item.name, "grams": num(tenth(item.grams)), "calories": item.calories, "protein": num(tenth(item.protein)),
            "carbs": num(tenth(item.carbs)), "fat": num(tenth(item.fat)), "emoji": item.emoji,
        })).collect::<Vec<_>>(),
        "note": food.note, "source": food.source, "barcode": food.barcode, "allergens": food.allergens, "favorite": data.is_favorite(&food),
        "planned": is_logged && food.day > today, "logged": is_logged,
        "repeat": repeats.map(crate::planning::row),
    }))
}

fn nutrition(data: &Data, day: NaiveDate, wanted: Option<&str>) -> Value {
    let foods = data.foods_on(day);
    let totals = Totals::of(foods);
    let current = person::goal_answer(data, day);
    let macros = [
        ("calories", t!("Calories"), "kcal", totals.calories as f64),
        ("protein", t!("Protein"), "g", totals.protein),
        ("carbs", t!("Carbs"), "g", totals.carbs),
        ("fat", t!("Fat"), "g", totals.fat),
    ];
    let rows: Vec<Value> = macros
        .iter()
        .map(|(key, label, unit, value)| json!({ "key": key, "label": label, "unit": unit, "value": num(tenth(*value)), "goal": current[*key], "kind": "goal" }))
        .collect();
    let mut groups = vec![json!({ "title": t!("Macros"), "rows": rows })];
    for group in nutrients::ALL.chunk_by(|a, b| a.group == b.group) {
        let rows: Vec<Value> = group
            .iter()
            .filter_map(|nutrient| {
                let value = known_sum(foods.iter(), nutrient.key);
                // A supplement nobody takes or aims for is only in the way.
                let goal = person::nutrient_goal(data, nutrient);
                if nutrient.is_supplement() && value.unwrap_or(0.0) == 0.0 && goal.unwrap_or(0.0) == 0.0 {
                    return None;
                }
                let kind = if nutrient.goal.as_ref().is_some_and(|goal| goal.limit) { "limit" } else { "goal" };
                Some(json!({
                    "key": nutrient.key, "label": nutrient.label, "unit": nutrient.unit,
                    "value": opt(value.map(|value| nutrients::rounded(nutrient.key, value))), "goal": opt(goal), "kind": kind,
                }))
            })
            .collect();
        if !rows.is_empty() {
            groups.push(json!({ "title": group[0].group, "rows": rows }));
        }
    }
    let mut top: Vec<(f64, &Food)> = Vec::new();
    if let Some(key) = wanted {
        let amount = |food: &Food| match key {
            "calories" => Some(food.calories as f64),
            "protein" => Some(food.protein),
            "carbs" => Some(food.carbs),
            "fat" => Some(food.fat),
            _ => food.amount(key),
        };
        top = foods
            .iter()
            .filter_map(|food| Some((amount(food).filter(|amount| *amount > 0.0)?, food)))
            .collect();
        top.sort_by(|a, b| b.0.total_cmp(&a.0));
    }
    let top = top.into_iter().map(|(value, food)| json!({ "id": food.id, "name": food.name, "emoji": food.emoji, "value": num((value * 1000.0).round() / 1000.0) }));
    json!({ "date": days::iso(day), "groups": groups, "foods": top.collect::<Vec<_>>() })
}

fn library(data: &Data, args: &Value, today: NaiveDate) -> Value {
    let query = args["query"].as_str().unwrap_or_default().trim();
    let terms = parse::words(query);
    let row = |id: String, food: &Food| {
        json!({
            "id": id, "name": food.name, "brand": food.brand, "emoji": food.emoji, "photo": photo_url(food), "calories": food.calories,
            "protein": num(tenth(food.protein)), "carbs": num(tenth(food.carbs)), "fat": num(tenth(food.fat)),
            "grams": opt(food.grams.map(tenth)), "serving": food.serving_text(), "favorite": data.is_favorite(food),
        })
    };
    let fits = |food: &Food| food::matches(&food.name, &terms);
    let limit =
        parse::number(&args["limit"]).map_or(LISTED, |limit| limit.clamp(1.0, 500.0) as usize);
    let rows: Vec<Value> = match args["tab"].as_str().unwrap_or("recent") {
        "frequent" => {
            let foods = food::frequent(data, today)
                .into_iter()
                .filter(|(food, _)| fits(food))
                .take(limit);
            foods
                .map(|(food, count)| {
                    let mut row = row(format!("food-{}", food.id), food);
                    row["times"] = count.into();
                    row
                })
                .collect()
        }
        "favorites" => {
            let foods = data
                .favorites
                .iter()
                .rev()
                .filter(|saved| fits(&saved.0.food))
                .take(limit);
            foods
                .map(|saved| row(format!("favorite-{}", saved.0.id), &saved.0.food))
                .collect()
        }
        "saved" => {
            let foods = data
                .meals
                .iter()
                .rev()
                .filter(|saved| fits(&saved.food))
                .take(limit);
            foods
                .map(|saved| row(format!("meal-{}", saved.id), &saved.food))
                .collect()
        }
        "reference" if terms.is_empty() => Vec::new(),
        "reference" => reference::search(query, limit)
            .into_iter()
            .map(|found| row(format!("reference-{}", found.id), &found.food))
            .collect(),
        _ => {
            let mut seen = HashSet::new();
            let foods = food::recent(data, today, 365)
                .filter(|food| fits(food) && seen.insert(food.key()))
                .take(limit);
            foods
                .map(|food| row(format!("food-{}", food.id), food))
                .collect()
        }
    };
    rows.into()
}

/// The average of each day's readings.
fn readings(list: impl Iterator<Item = (NaiveDate, f64)>) -> BTreeMap<NaiveDate, (f64, f64)> {
    let mut result = BTreeMap::<NaiveDate, (f64, f64)>::new();
    for (day, value) in list {
        let sum = result.entry(day).or_default();
        *sum = (sum.0 + value, sum.1 + 1.0);
    }
    result
}

fn hundredth(value: f64) -> Value {
    num((value * 100.0).round() / 100.0)
}

fn progress(data: &Data, args: &Value, now: &Now) -> Value {
    let today = now.date_naive();
    let read = |key: &str| parse::day(&args[key], now).ok().flatten();
    let to = read("to").unwrap_or(today).min(today);
    let from = read("from").unwrap_or_else(|| days::add(to, -29)).min(to);
    let profile = data.profile();
    let in_range = |day: &NaiveDate| (from..=to).contains(day);
    let points = |readings: BTreeMap<NaiveDate, (f64, f64)>, key: &str| -> Vec<Value> {
        readings.iter().map(|(day, (sum, count))| json!({ "date": days::iso(*day), key: hundredth(sum / count) })).collect()
    };

    let basis = forecast::basis(data, today);
    let shown: Vec<_> = data
        .weights
        .iter()
        .filter(|weight| in_range(&weight.day))
        .collect();
    let trend = trend::smooth(&basis.weights)
        .into_iter()
        .map(|(ago, kg)| (days::add(today, -ago), kg))
        .filter(|(day, _)| in_range(day));
    let trend: Vec<Value> = trend
        .map(|(day, kg)| json!({ "date": days::iso(day), "kg": hundredth(kg) }))
        .collect();
    let latest = data
        .weights
        .iter()
        .rev()
        .find(|weight| weight.day <= to)
        .or(data.weights.last());

    let foods = span(&data.foods, from, to);
    let goal = profile.calories(today);
    let (maintenance, margin, from_logs) = maintenance::shown(data, today);
    let logged: BTreeMap<NaiveDate, Totals> = foods
        .chunk_by(|a, b| a.day == b.day)
        .map(|day| (day[0].day, Totals::of(day)))
        .collect();
    let mut calorie_days = Vec::new();
    if let Some(first) = logged.keys().next() {
        for index in 0..=days::between(*first, to) {
            let day = days::add(*first, index);
            let eaten = logged.get(&day).map(|totals| totals.calories);
            calorie_days.push(json!({ "date": days::iso(day), "eaten": eaten, "goal": goal, "maintenance": maintenance }));
        }
    }
    // Today isn't over, so averages leave it out unless there is nothing else.
    let finished: Vec<NaiveDate> = logged
        .keys()
        .copied()
        .filter(|day| *day != today || logged.len() == 1)
        .collect();
    let average = |read: &dyn Fn(&Totals) -> f64| {
        (!finished.is_empty()).then(|| {
            finished.iter().map(|day| read(&logged[day])).sum::<f64>() / finished.len() as f64
        })
    };
    let fiber_days: Vec<f64> = foods
        .chunk_by(|a, b| a.day == b.day)
        .filter(|day| finished.contains(&day[0].day))
        .filter_map(|day| known_sum(day.iter(), "fiber"))
        .collect();
    let fiber = (!fiber_days.is_empty())
        .then(|| tenth(fiber_days.iter().sum::<f64>() / fiber_days.len() as f64));

    let past: Vec<(NaiveDate, i64)> = logged
        .iter()
        .filter(|(day, _)| **day != today)
        .map(|(day, totals)| (*day, totals.calories))
        .collect();
    let balance = maintenance::balance(
        &past,
        maintenance,
        |_| None,
        &profile.goal,
        Some(data.body_weight()),
        profile.goal_weight_kg,
    );
    let has_balance = !balance.points.is_empty();

    let water = span(&data.water, from, to).chunk_by(|a, b| a.day == b.day);
    let water: Vec<Value> = water.map(|day| json!({ "date": days::iso(day[0].day), "ml": day.iter().map(|log| log.ml).sum::<i64>() })).collect();
    let measurements: BTreeMap<&str, Vec<Value>> = SITES
        .iter()
        .map(|(site, _)| {
            let entries = data
                .measurements
                .iter()
                .filter(|entry| in_range(&entry.day));
            (
                *site,
                points(
                    readings(entries.filter_map(|entry| Some((entry.day, entry.cm(site)?)))),
                    "cm",
                ),
            )
        })
        .collect();

    let mut ahead = forecast::answer(data, &basis, today);
    ahead["plan"] = goal.into();
    let whole = |value: Option<f64>| opt(value.map(f64::round));
    json!({
        "from": days::iso(from), "to": days::iso(to),
        "weight": {
            "points": points(readings(shown.iter().map(|weight| (weight.day, weight.kg))), "kg"), "trend": trend,
            "goalKg": opt(profile.goal_weight_kg), "startKg": shown.first().map(|weight| num(tenth(weight.kg))),
            "latestKg": latest.map(|weight| num(tenth(weight.kg))),
            "changeKg": shown.first().zip(shown.last()).map(|(first, last)| num(tenth(last.kg - first.kg))),
            "perWeekKg": trend::weekly(&basis.weights).map(hundredth),
        },
        "bodyFat": {
            "points": points(readings(data.body_fat.iter().filter(|fat| in_range(&fat.day)).map(|fat| (fat.day, fat.fraction * 100.0))), "percent"),
            "goal": opt(profile.goal_body_fat.map(|fraction| tenth(fraction * 100.0))),
        },
        "calories": { "days": calorie_days, "average": whole(average(&|day| day.calories as f64)), "averageGoal": goal },
        "macros": {
            "averages": {
                "protein": opt(average(&|day| day.protein).map(tenth)), "carbs": opt(average(&|day| day.carbs).map(tenth)),
                "fat": opt(average(&|day| day.fat).map(tenth)), "fiber": opt(fiber),
            },
            "goals": {
                "protein": profile.grams(Macro::Protein, today), "carbs": profile.grams(Macro::Carbs, today),
                "fat": profile.grams(Macro::Fat, today), "fiber": opt(fiber_goal(data)),
            },
        },
        "water": { "days": water, "goal": data.int("water_goal_ml") }, "measurements": measurements,
        // Negative is a deficit, as weight goes down with it.
        "energyBalance": {
            "total": has_balance.then_some(-balance.total), "days": balance.points.len(), "kg": has_balance.then(|| hundredth(-balance.kg)),
            "remaining": balance.remaining, "maintenance": balance.maintenance,
        },
        "maintenance": {
            "kcal": maintenance, "margin": margin, "source": if from_logs { "diary" } else { "formula" },
            "daysNeeded": if from_logs { 0 } else { maintenance::days_needed(data, today) },
        },
        "forecast": ahead, "suddenChange": trend::jump_today(data, &basis, today).map(|jump| sudden_change(data, &jump)),
        "streak": data.streak(today).0, "recap": crate::recap::view(data, today),
    })
}

fn sudden_change(data: &Data, jump: &trend::Jump) -> Value {
    let change = crate::body::weight_text(data, jump.kg.abs());
    let title = match (jump.kg > 0.0, jump.days) {
        (true, 1) => t!("Up {change} since yesterday"),
        (false, 1) => t!("Down {change} since yesterday"),
        (true, _) => t!("Up {change} since your last weigh-in"),
        (false, _) => t!("Down {change} since your last weigh-in"),
    };
    let text = if jump.food_opposes {
        t!("This is probably water. The food you logged points the other way.")
    } else {
        t!("This is probably mostly water. The food you logged explains at most half of it.")
    };
    json!({ "title": title, "text": text, "kg": hundredth(jump.kg), "days": jump.days })
}

fn fasting(data: &Data, now: &Now) -> Value {
    let history = data.fasts.iter().rev().filter_map(|fast| {
        let end = fast.end?;
        let minutes = fast.minutes(end);
        Some(json!({
            "id": fast.id, "startedAt": days::iso_time(fast.start), "endedAt": days::iso_time(end), "minutes": minutes,
            "goalHours": num(fast.goal as f64 / 60.0), "reached": minutes >= fast.goal,
        }))
    });
    // Days in a row, up to today or yesterday, on which a fast reached its goal.
    let reached: HashSet<NaiveDate> = data
        .fasts
        .iter()
        .filter_map(|fast| {
            fast.end
                .filter(|end| fast.minutes(*end) >= fast.goal)
                .map(days::day_of)
        })
        .collect();
    let today = now.date_naive();
    let first = if reached.contains(&today) {
        today
    } else {
        days::add(today, -1)
    };
    let streak = (0_i64..)
        .take_while(|back| reached.contains(&days::add(first, -back)))
        .count();
    let lengths: Vec<i64> = data
        .fasts
        .iter()
        .filter_map(|fast| fast.end.map(|end| fast.minutes(end)))
        .collect();
    let average =
        (!lengths.is_empty()).then(|| lengths.iter().sum::<i64>() / lengths.len().max(1) as i64);
    json!({
        "streak": streak, "average": average.map(|minutes| json!({ "minutes": minutes })),
        "longest": lengths.iter().max().map(|minutes| json!({ "minutes": minutes })), "total": lengths.len(),
        "enabled": data.on("fasting_tracking"), "goalHours": num(data.int("fasting_goal_minutes") as f64 / 60.0),
        "active": data.active_fast().map(|fast| running(fast, now)), "history": history.take(400).collect::<Vec<_>>(),
    })
}

fn settings_view(data: &Data) -> Value {
    let groups = settings::ALL.chunk_by(|a, b| a.group == b.group).map(|group| {
        let items = group.iter().map(|setting| {
            let mut item = json!({ "key": setting.key, "label": setting.label, "value": data.setting(setting.key), "usual": setting.usual() });
            match &setting.kind {
                Kind::Toggle(_) => item["type"] = "toggle".into(),
                Kind::Choice(_, choices) => {
                    item["type"] = "choice".into();
                    item["choices"] = choices.iter().map(|(value, label)| json!({ "value": value, "label": label })).collect();
                }
                Kind::Number(_, least, most, unit) => {
                    item["type"] = "number".into();
                    (item["min"], item["max"], item["unit"]) = (json!(least), json!(most), json!(unit));
                }
                Kind::Time(_) => {
                    item["type"] = "time".into();
                    item["text"] = days::minutes_text(data.int(setting.key)).into();
                }
                Kind::Json(_) => item["type"] = "list".into(),
            }
            item
        });
        let items: Vec<Value> = items.collect();
        json!({ "title": group[0].group, "items": items, "settings": items })
    });
    let groups: Vec<Value> = groups.collect();
    json!({ "groups": groups })
}

fn goals(data: &Data, today: NaiveDate) -> Value {
    let profile = data.profile();
    let of = |read: &dyn Fn(Macro) -> Value| -> Value {
        MACROS
            .iter()
            .map(|one| (one.name().to_string(), read(*one)))
            .collect()
    };
    let mut formula = of(&|one| profile.formula_grams(one, today).into());
    formula["calories"] = profile.daily_calories(today).into();
    let mut custom = of(&|one| json!(profile.custom(one)));
    custom["calories"] = json!(profile.custom_calories);
    let mut current = person::goal_answer(data, today);
    current["water"] = current["water_ml"].clone();
    let mut pinned = profile.locked.clone();
    if profile.calories_locked {
        pinned.insert(0, "calories".into());
    }
    let (maintenance, margin, from_logs) = maintenance::shown(data, today);
    let nutrients = nutrients::ALL.iter().filter_map(|nutrient| {
        let goal = nutrient.goal.as_ref()?;
        Some(json!({
            "key": nutrient.key, "label": nutrient.label, "unit": nutrient.unit, "group": nutrient.group,
            "goal": opt(person::nutrient_goal(data, nutrient)), "kind": if goal.limit { "limit" } else { "goal" }, "default": num(goal.default),
            "min": num(goal.low), "max": num(goal.high), "step": num(goal.step),
        }))
    });
    json!({
        "profile": {
            "name": profile.name, "sex": profile.sex, "birthday": profile.birthday, "age": profile.age(today), "heightCm": num(profile.height_cm),
            "weightKg": num(tenth(data.body_weight())), "bodyFat": opt(profile.body_fat.map(|fat| tenth(fat * 100.0))), "goal": profile.goal,
            "goalWeightKg": opt(profile.goal_weight_kg), "weeklyChangeKg": opt(profile.weekly_change_kg), "activity": profile.activity,
            "goalBodyFat": opt(profile.goal_body_fat.map(|fat| tenth(fat * 100.0))), "allergens": profile.allergens,
        },
        "activities": crate::goals::ACTIVITIES.iter().map(|level| json!({ "value": level.0, "label": level.1, "text": level.2 })).collect::<Vec<_>>(),
        "formula": formula, "custom": custom, "pinned": pinned, "adaptive": data.on("adaptive_goals"), "current": current,
        "maintenance": maintenance, "maintenanceMargin": margin, "maintenanceSource": if from_logs { "diary" } else { "formula" },
        "nutrients": nutrients.collect::<Vec<_>>(),
    })
}

fn coach(data: &Data, args: &Value) -> Value {
    let threads = data.threads.iter().rev().map(
        |thread| json!({ "id": thread.id, "title": thread.title, "at": days::iso_time(thread.at) }),
    );
    let open = args["thread"]
        .as_str()
        .and_then(|id| data.find::<Thread>(id));
    json!({ "threads": threads.collect::<Vec<_>>(), "messages": open.map_or_else(Vec::new, |thread| thread.messages.clone()) })
}
