//! The web app with a made-up diary and AI, for working on the pages:
//! `cargo run -p fud-web --example mock [-- --new] [--no-ai] [--phone] [--port 4990]`, then open the link it prints.
//! `--new` starts at onboarding, `--phone` uses a linked phone's diary that is away. Nothing is saved.
use std::{
    collections::BTreeMap,
    path::Path,
    sync::{Arc, Mutex},
    time::Duration,
};

use async_trait::async_trait;
use chrono::{Datelike, Days, Local, NaiveDate, TimeDelta};
use fud_types::{
    AiEvent, Assistant, Diary, DiaryKind, Events, FoodRequest, Photo, Value, fail, json, ok,
};
use tokio::{sync::broadcast, time::sleep};

const LABELS: [(&str, &str, &str, f64, &str, &str); 19] = [
    ("fiber", "Fiber", "g", 30.0, "goal", "Detailed Nutrition"),
    ("sugar", "Sugar", "g", 50.0, "limit", "Detailed Nutrition"),
    (
        "addedSugar",
        "Added Sugar",
        "g",
        25.0,
        "limit",
        "Detailed Nutrition",
    ),
    (
        "saturatedFat",
        "Saturated Fat",
        "g",
        20.0,
        "limit",
        "Detailed Nutrition",
    ),
    ("omega3", "Omega-3", "g", 1.6, "goal", "Detailed Nutrition"),
    (
        "cholesterol",
        "Cholesterol",
        "mg",
        300.0,
        "limit",
        "Detailed Nutrition",
    ),
    (
        "caffeine",
        "Caffeine",
        "mg",
        400.0,
        "limit",
        "Detailed Nutrition",
    ),
    ("sodium", "Sodium", "mg", 2300.0, "limit", "Minerals"),
    ("potassium", "Potassium", "mg", 3400.0, "goal", "Minerals"),
    ("calcium", "Calcium", "mg", 1000.0, "goal", "Minerals"),
    ("iron", "Iron", "mg", 18.0, "goal", "Minerals"),
    ("magnesium", "Magnesium", "mg", 400.0, "goal", "Minerals"),
    ("zinc", "Zinc", "mg", 11.0, "goal", "Minerals"),
    ("vitaminC", "Vitamin C", "mg", 90.0, "goal", "Vitamins"),
    ("vitaminD", "Vitamin D", "mcg", 20.0, "goal", "Vitamins"),
    ("vitaminE", "Vitamin E", "mg", 15.0, "goal", "Vitamins"),
    ("vitaminK", "Vitamin K", "mcg", 120.0, "goal", "Vitamins"),
    ("vitaminB12", "Vitamin B12", "mcg", 2.4, "goal", "Vitamins"),
    ("folate", "Folate", "mcg", 400.0, "goal", "Vitamins"),
];
const GOALS: [(&str, f64); 4] = [
    ("protein", 141.0),
    ("carbs", 234.0),
    ("fat", 47.0),
    ("fiber", 30.0),
];
const MEALS: [(&str, &str); 4] = [
    ("breakfast", "Breakfast"),
    ("lunch", "Lunch"),
    ("dinner", "Dinner"),
    ("snack", "Snack"),
];

fn today() -> NaiveDate {
    Local::now().date_naive()
}
fn ago(days: i64) -> NaiveDate {
    today() - TimeDelta::days(days)
}
fn at(day: NaiveDate, time: &str) -> String {
    let time = chrono::NaiveTime::parse_from_str(time, "%H:%M").unwrap();
    day.and_time(time)
        .and_local_timezone(Local)
        .earliest()
        .unwrap()
        .to_rfc3339()
}
fn num(value: &Value) -> f64 {
    value.as_f64().unwrap_or(0.0)
}

/// `"@-3"` is three days ago and `"@-3T08:20"` a time on that day.
fn dated(value: &mut Value) {
    match value {
        Value::String(text) => {
            let Some(rest) = text.strip_prefix('@') else {
                return;
            };
            let (days, time) = rest
                .split_once('T')
                .map_or((rest, None), |(days, time)| (days, Some(time)));
            let day = ago(-days.parse::<i64>().unwrap());
            *text = time.map_or_else(|| day.to_string(), |time| at(day, time));
        }
        Value::Array(list) => list.iter_mut().for_each(dated),
        Value::Object(map) => map.values_mut().for_each(dated),
        _ => {}
    }
}

fn fixture(name: &str) -> Value {
    let file = Path::new(env!("CARGO_MANIFEST_DIR"))
        .join("examples/fixtures")
        .join(name);
    let mut value = serde_json::from_str(&std::fs::read_to_string(file).unwrap()).unwrap();
    dated(&mut value);
    value
}

#[derive(Clone)]
struct Data {
    entries: Vec<Value>,
    weights: BTreeMap<NaiveDate, f64>,
    settings: Value,
    onboarded: bool,
    ai: bool,
    fast: Option<String>,
    phone: Option<Value>,
    diary: &'static str,
    next: u64,
}

struct Mock {
    data: Mutex<Data>,
    before: Mutex<Option<Data>>,
    foods: Vec<Value>,
    views: Value,
    photos: Mutex<BTreeMap<String, Photo>>,
    changes: broadcast::Sender<()>,
}

fn entry(food: &Value, id: String, day: NaiveDate, time: &str, meal: &str) -> Value {
    let mut out = food.clone();
    out["id"] = json!(id);
    out["type"] = json!("food");
    out["meal"] = json!(meal);
    out["date"] = json!(day.to_string());
    out["at"] = json!(at(day, time));
    out["time"] = json!(time);
    out["planned"] = json!(day > today());
    out["favorite"] = json!(matches!(
        food["id"].as_str(),
        Some("yogurt" | "ramen" | "shake")
    ));
    if let Some(photo) = food["photo"].as_str() {
        out["photo"] = json!(format!("/api/photo/{photo}"));
    }
    let quantity = food["quantity"].as_f64().unwrap_or(1.0);
    out["serving"] = json!({ "amount": quantity, "unit": food["unit"], "options": [{ "unit": food["unit"], "grams": food["unitGrams"] }, { "unit": "oz", "grams": 28.35 }] });
    out["source"] = json!(if food["photo"].is_string() {
        "snapFood"
    } else {
        "textInput"
    });
    out
}

impl Mock {
    fn link_status(&self) -> Value {
        let data = self.data.lock().unwrap();
        json!({ "diary": data.diary, "phone": data.phone, "name": "Sam's iPhone", "needsChoice": true, "move": { "total": if data.onboarded { 412 } else { 0 }, "asked": false },
            "getApp": { "ios": "https://apps.apple.com/app/id6758935726", "android": "https://play.google.com/store/apps/details?id=com.apoorvdarshan.calorietracker" } })
    }

    fn new(args: &[String]) -> Self {
        let has = |name: &str| args.iter().any(|arg| arg == name);
        let foods = fixture("foods.json").as_array().unwrap().clone();
        let find = |id: &str| foods.iter().find(|food| food["id"] == id).unwrap();
        let mut entries = Vec::new();
        let mut weights = BTreeMap::new();
        let pick = |meal: &str, seed: i64| {
            let all: Vec<&Value> = foods
                .iter()
                .filter(|food| food["meal"] == meal && food["id"] != "latte")
                .collect();
            all[seed as usize % all.len()]
        };
        for back in (-2..90_i64).rev() {
            let day = ago(back);
            let seed = i64::from(day.num_days_from_ce());
            let mut add = |food: &Value, time: &str, meal: &str| {
                entries.push(entry(
                    food,
                    format!("d{seed}-{}", time.replace(':', "")),
                    day,
                    time,
                    meal,
                ))
            };
            if back < 0 {
                add(pick("dinner", seed * 3), "19:00", "dinner");
                continue;
            }
            if back == 0 {
                add(find("latte"), "08:20", "breakfast");
                add(find("yogurt"), "08:12", "breakfast");
                add(find("burrito"), "12:40", "lunch");
                continue;
            }
            // A few days without a diary, as in real life.
            if seed % 17 == 3 {
                continue;
            }
            add(find("latte"), "08:05", "breakfast");
            add(pick("breakfast", seed), "08:15", "breakfast");
            add(pick("lunch", seed * 5 + 1), "12:50", "lunch");
            add(pick("dinner", seed * 3), "19:10", "dinner");
            if seed % 3 != 0 {
                add(pick("snack", seed), "16:20", "snack");
            }
            if seed % 5 == 0 {
                add(find("chocolate"), "23:05", "snack");
            }
        }
        for back in 0..90_i64 {
            let day = ago(back);
            let seed = i64::from(day.num_days_from_ce());
            let mut drink = |id: &str, time: &str, ml: i64| {
                entries.push(json!({ "type": "water", "id": format!("w{seed}{id}"), "date": day.to_string(), "at": at(day, time), "time": time, "name": "Water", "ml": ml, "meal": if time < "12:00" { "breakfast" } else { "lunch" } }));
            };
            drink("a", "08:00", 500);
            drink("b", "11:30", 500);
            if back > 0 {
                drink("c", "15:10", 500 + 250 * (seed % 4));
                drink("d", "17:40", 250 + 250 * (seed % 3));
            } else {
                drink("c", "12:45", 750);
            }
            if seed % 3 != 1 || back < 3 {
                let wobble = ((seed * 7919) % 11 - 5) as f64 * 0.07;
                weights.insert(
                    day,
                    ((78.4 + back as f64 * 0.047 + wobble) * 10.0).round() / 10.0,
                );
            }
        }
        entries.push(json!({ "type": "fast", "id": "fast0", "date": today().to_string(), "at": at(today(), "08:05"), "time": "08:05", "name": "Fast", "minutes": 725, "goalHours": 12, "startedAt": at(ago(1), "20:00"), "meal": "breakfast" }));
        let phone = has("--phone").then(|| json!({ "name": "Sam's iPhone", "connected": false, "updatedAt": at(today(), "14:30") }));
        if phone.is_some() {
            let mut waiting = entry(find("apple"), "waiting1".into(), today(), "15:20", "lunch");
            waiting["waiting"] = json!(true);
            entries.push(waiting);
        }
        let data = Data {
            entries,
            weights,
            settings: fixture("settings.json"),
            onboarded: !has("--new"),
            ai: !has("--no-ai") && !has("--new"),
            fast: None,
            diary: if phone.is_some() { "phone" } else { "computer" },
            phone,
            next: 0,
        };
        Self {
            data: Mutex::new(data),
            before: Mutex::default(),
            foods,
            views: fixture("views.json"),
            photos: Mutex::default(),
            changes: broadcast::channel(16).0,
        }
    }

    /// Changes the data, keeps the old for undo, and tells the pages.
    fn change<T>(&self, change: impl FnOnce(&mut Data) -> T) -> T {
        let mut data = self.data.lock().unwrap();
        *self.before.lock().unwrap() = Some(data.clone());
        let out = change(&mut data);
        let _ = self.changes.send(());
        out
    }
}

impl Data {
    fn setting(&self, key: &str) -> Value {
        let groups = self.settings["groups"].as_array().unwrap();
        groups
            .iter()
            .flat_map(|group| group["settings"].as_array().unwrap())
            .find(|s| s["key"] == key)
            .map_or(Value::Null, |s| s["value"].clone())
    }
    fn set(&mut self, key: &str, value: &Value) -> bool {
        let groups = self.settings["groups"].as_array_mut().unwrap();
        let found = groups
            .iter_mut()
            .flat_map(|group| group["settings"].as_array_mut().unwrap())
            .find(|s| s["key"] == key);
        found
            .map(|setting| setting["value"] = value.clone())
            .is_some()
    }
    fn on(&self, day: NaiveDate, kind: &str) -> impl Iterator<Item = &Value> {
        let (day, kind) = (day.to_string(), kind.to_owned());
        self.entries
            .iter()
            .filter(move |entry| entry["date"] == day.as_str() && entry["type"] == kind.as_str())
    }
    fn sum(&self, day: NaiveDate, key: &str) -> f64 {
        self.on(day, "food")
            .map(|food| {
                food.get(key)
                    .filter(|v| v.is_number())
                    .map_or_else(|| num(&food["nutrients"][key]), num)
            })
            .sum()
    }
    fn water(&self, day: NaiveDate) -> f64 {
        self.on(day, "water").map(|entry| num(&entry["ml"])).sum()
    }
    fn id(&mut self) -> String {
        self.next += 1;
        format!("new{}", self.next)
    }

    fn home(&self, day: NaiveDate) -> Value {
        let round = |value: f64| (value * 10.0).round() / 10.0;
        let (eaten, goal) = (self.sum(day, "calories"), 1924.0);
        let monday = day - Days::new(u64::from(day.weekday().num_days_from_monday()));
        let week: Vec<Value> = (0..7).map(|n| monday + Days::new(n)).map(|day| {
            let calories = self.sum(day, "calories");
            json!({ "date": day.to_string(), "weekday": day.format("%a").to_string(), "day": day.day(), "logged": calories > 0.0, "calories": calories, "goal": goal })
        }).collect();
        let macros: serde_json::Map<String, Value> = GOALS
            .iter()
            .map(|(key, goal)| {
                let eaten = self.sum(day, key);
                (
                    (*key).into(),
                    json!({ "eaten": round(eaten), "goal": goal, "left": round(goal - eaten) }),
                )
            })
            .collect();
        let meals: Vec<Value> = MEALS.iter().map(|(key, title)| {
            let mut items: Vec<Value> = self.entries.iter().filter(|entry| entry["date"] == day.to_string().as_str() && entry["meal"] == *key).cloned().collect();
            items.sort_by(|a, b| b["at"].as_str().cmp(&a["at"].as_str()));
            let total = |name: &str| round(items.iter().map(|item| num(&item[name])).sum());
            json!({ "key": key, "title": title, "totals": { "calories": total("calories"), "protein": total("protein"), "carbs": total("carbs"), "fat": total("fat") }, "items": items })
        }).collect();
        let balance = (2170.0 - eaten).abs();
        let elapsed = self
            .fast
            .as_deref()
            .and_then(|start| chrono::DateTime::parse_from_rfc3339(start).ok())
            .map(|start| (Local::now() - start.with_timezone(&Local)).num_minutes());
        json!({
            "date": day.to_string(), "isToday": day == today(), "isFuture": day > today(), "week": week,
            "calories": { "eaten": eaten, "goal": goal, "left": goal - eaten, "maintenance": 2170, "balance": balance, "balanceKind": if eaten == 0.0 { Value::Null } else if eaten < 2170.0 { json!("deficit") } else { json!("surplus") } },
            "weight": self.weights.range(..=day).next_back().map(|(date, kg)| json!({ "kg": kg, "date": date.to_string() })),
            "macros": macros,
            "water": (self.setting("water_tracking") == true).then(|| { let ml = self.water(day); json!({ "ml": ml, "goal": 2500, "left": 2500.0 - ml }) }),
            "fast": self.fast.as_ref().map(|start| json!({ "active": true, "startedAt": start, "goalHours": 16, "elapsedMinutes": elapsed })),
            "streak": 12, "meals": meals,
        })
    }

    fn progress(&self, from: NaiveDate, to: NaiveDate) -> Value {
        let days: Vec<NaiveDate> = from.iter_days().take_while(|day| *day <= to).collect();
        let points: Vec<Value> = self
            .weights
            .range(from..=to)
            .map(|(date, kg)| json!({ "date": date.to_string(), "kg": kg }))
            .collect();
        let trend: Vec<Value> = days.iter().filter(|day| self.weights.contains_key(day)).map(|day| {
            let near: Vec<f64> = self.weights.range(*day - Days::new(9)..=*day).map(|(_, kg)| *kg).collect();
            json!({ "date": day.to_string(), "kg": (near.iter().sum::<f64>() / near.len() as f64 * 100.0).round() / 100.0 })
        }).collect();
        let eaten: Vec<Value> = days.iter().map(|day| { let kcal = self.sum(*day, "calories"); json!({ "date": day.to_string(), "eaten": if kcal > 0.0 { json!(kcal) } else { Value::Null }, "goal": 1924, "maintenance": 2170 }) }).collect();
        let logged: Vec<NaiveDate> = days
            .iter()
            .copied()
            .filter(|day| self.sum(*day, "calories") > 0.0 && *day < today())
            .collect();
        let average = |key: &str| {
            (logged.iter().map(|day| self.sum(*day, key)).sum::<f64>() / logged.len().max(1) as f64)
                .round()
        };
        let tape = |now: f64, per_week: f64| -> Vec<Value> {
            (0..12).rev().map(|week| json!({ "date": ago(week * 7).to_string(), "cm": ((now + per_week * week as f64) * 10.0).round() / 10.0 })).collect()
        };
        let fat: Vec<Value> = (0..12).rev().map(|week| json!({ "date": ago(week * 7).to_string(), "percent": ((18.9 + 0.17 * week as f64) * 10.0).round() / 10.0 })).collect();
        let total: f64 = logged
            .iter()
            .map(|day| self.sum(*day, "calories") - 2170.0)
            .sum();
        json!({
            "from": from.to_string(), "to": to.to_string(),
            "weight": { "points": points, "trend": trend, "goalKg": 72, "startKg": 82.6, "latestKg": 78.4, "changeKg": points.first().map_or(0.0, |first| ((78.4 - num(&first["kg"])) * 10.0).round() / 10.0), "perWeekKg": -0.33 },
            "bodyFat": { "points": fat, "goal": 15 },
            "calories": { "days": eaten, "average": average("calories"), "averageGoal": 1924 },
            "macros": { "averages": { "protein": average("protein"), "carbs": average("carbs"), "fat": average("fat"), "fiber": average("fiber") }, "goals": { "protein": 141, "carbs": 234, "fat": 47, "fiber": 30 } },
            "water": { "goal": 2500, "days": days.iter().map(|day| json!({ "date": day.to_string(), "ml": self.water(*day), "goal": 2500 })).collect::<Vec<_>>() },
            "measurements": { "waist": tape(84.5, 0.35), "hips": tape(97.0, 0.2), "chest": tape(101.5, 0.05), "upperArm": tape(34.5, -0.04) },
            "energyBalance": { "total": total.round(), "days": logged.len(), "kg": (total / 7700.0 * 100.0).round() / 100.0 },
            "maintenance": { "kcal": 2170, "margin": 110, "source": "diary", "daysNeeded": 0 },
            "forecast": { "status": "ready", "startKg": 78.4, "todayKg": 78.4, "dailyBalance": -246, "todayBalance": -246, "margin": 110, "levelOffKg": 62.5, "direction": -1, "plan": 1924, "maintenance": 2170, "activityFactor": 1.55, "habitIntake": 1810,
                "next": { "kg": 77, "isGoal": false, "days": 45, "earliest": 31, "latest": 81 }, "goal": { "status": "onTrack", "days": 256, "earliest": 164, "latest": 560, "kg": 72 },
                "habit": { "dailyBalance": -360, "levelOffKg": 55.2, "worse": false, "nextDays": 31, "goal": { "status": "onTrack", "days": 158 } } },
            "suddenChange": null, "streak": 12, "recap": { "from": ago(7).to_string(), "to": ago(1).to_string(), "days": 7, "calories": 1846, "protein": 124, "weightChangeKg": -0.4, "bestDay": ago(3).to_string() },
        })
    }
}

fn split(food: &Value) -> Value {
    json!(LABELS.iter().filter(|label| !food["nutrients"][label.0].is_null())
        .map(|(key, label, unit, _, _, group)| json!({ "key": key, "label": label, "unit": unit, "value": food["nutrients"][*key], "estimated": food["source"] == "snapFood", "group": group })).collect::<Vec<_>>())
}

fn day_of(args: &Value, key: &str) -> NaiveDate {
    args[key]
        .as_str()
        .and_then(|text| text.parse().ok())
        .unwrap_or_else(today)
}

#[async_trait]
impl Diary for Mock {
    fn kind(&self) -> DiaryKind {
        DiaryKind::Computer
    }

    async fn view(&self, name: &str, args: Value) -> Value {
        let data = self.data.lock().unwrap().clone();
        ok(match name {
            "state" => json!({
                "onboarded": data.onboarded, "today": today().to_string(), "name": "Sam",
                "units": { "weight": data.setting("weight_unit"), "height": data.setting("height_unit"), "water": data.setting("water_unit"), "energy": data.setting("energy_unit") },
                "theme": { "color": data.setting("theme_color"), "appearance": data.setting("appearance") },
                "features": { "water": data.setting("water_tracking"), "fasting": data.setting("fasting_tracking"), "workouts": data.setting("workout_diary") },
                "diary": data.diary, "phone": data.phone, "weekStartsOn": 1,
                "ai": { "ready": data.ai, "provider": data.ai.then_some("Claude Code"), "model": data.ai.then_some("Its usual model") },
            }),
            "home" => data.home(day_of(&args, "date")),
            "progress" => data.progress(
                args["from"]
                    .as_str()
                    .and_then(|t| t.parse().ok())
                    .unwrap_or(ago(89)),
                day_of(&args, "to"),
            ),
            "food" => match data.entries.iter().find(|entry| entry["id"] == args["id"]) {
                Some(found) => {
                    let mut food = found.clone();
                    food["nutrients"] = split(found);
                    food
                }
                None => return fail("not_found", "That food isn't in the diary any more."),
            },
            "nutrition" => {
                let day = day_of(&args, "date");
                let mut macros: Vec<Value> = vec![
                    json!({ "key": "calories", "label": "Calories", "unit": "kcal", "value": data.sum(day, "calories"), "goal": 1924, "kind": "goal" }),
                ];
                macros.extend([("protein", "Protein"), ("carbs", "Carbs"), ("fat", "Fat")].iter().zip(GOALS).map(|((key, label), goal)| json!({ "key": key, "label": label, "unit": "g", "value": data.sum(day, key), "goal": goal.1, "kind": "goal" })));
                let mut groups = vec![json!({ "title": "Macros", "rows": macros })];
                for name in ["Detailed Nutrition", "Vitamins", "Minerals"] {
                    let rows: Vec<Value> = LABELS.iter().filter(|label| label.5 == name).map(|(key, label, unit, goal, kind, _)| {
                        let known = data.on(day, "food").any(|food| !food["nutrients"][*key].is_null());
                        json!({ "key": key, "label": label, "unit": unit, "value": if known { json!(data.sum(day, key)) } else { Value::Null }, "goal": goal, "kind": kind })
                    }).collect();
                    groups.push(json!({ "title": name, "rows": rows }));
                }
                let key = args["nutrient"].as_str().unwrap_or("");
                let mut foods: Vec<Value> = data.on(day, "food").map(|food| json!({ "id": food["id"], "name": food["name"], "emoji": food["emoji"], "photo": food["photo"], "value": food.get(key).filter(|v| v.is_number()).unwrap_or(&food["nutrients"][key]) })).filter(|food| num(&food["value"]) > 0.0).collect();
                foods.sort_by(|a, b| num(&b["value"]).total_cmp(&num(&a["value"])));
                json!({ "date": day.to_string(), "groups": groups, "foods": foods })
            }
            "library" => {
                let query = args["query"].as_str().unwrap_or("").to_lowercase();
                let keep = |food: &&Value| match args["tab"].as_str() {
                    Some("favorites") => {
                        matches!(food["id"].as_str(), Some("yogurt" | "ramen" | "shake"))
                    }
                    Some("saved") => food["ingredients"].is_array(),
                    _ => true,
                };
                let list: Vec<Value> = self
                    .foods
                    .iter()
                    .filter(keep)
                    .filter(|food| {
                        food["name"]
                            .as_str()
                            .unwrap()
                            .to_lowercase()
                            .contains(&query)
                    })
                    .map(|food| {
                        let mut out = food.clone();
                        out["serving"] = json!({ "amount": 1, "unit": food["unit"] });
                        out["photo"] = food["photo"]
                            .as_str()
                            .map_or(Value::Null, |photo| json!(format!("/api/photo/{photo}")));
                        out
                    })
                    .collect();
                json!({ "items": list })
            }
            "settings" => data.settings.clone(),
            "health" | "goals" | "fasting" | "coach" | "workouts" | "exercises" | "exercise" => {
                let mut view = self.views[name].clone();
                if name == "exercises" {
                    let query = args["query"].as_str().unwrap_or("").to_lowercase();
                    view["items"].as_array_mut().unwrap().retain(|item| {
                        item["name"]
                            .as_str()
                            .unwrap()
                            .to_lowercase()
                            .contains(&query)
                    });
                }
                if name == "coach" && !args["thread"].is_null() && args["thread"] != "t1" {
                    view["messages"] = json!([]);
                }
                view
            }
            _ => return fail("unknown_view", format!("The mock has no view {name}.")),
        })
    }

    async fn call(&self, name: &str, args: Value) -> Value {
        match name {
            "log_water" => self.change(|data| {
                let ml = num(&args["amount"]) * match args["unit"].as_str() { Some("oz") => 29.5735, Some("l") => 1000.0, _ => 1.0 };
                let (id, now) = (data.id(), Local::now());
                data.entries.push(json!({ "type": "water", "id": id, "date": day_of(&args, "date").to_string(), "at": now.to_rfc3339(), "time": now.format("%H:%M").to_string(), "name": "Water", "ml": ml.round(), "meal": "lunch" }));
            }),
            "log_weight" => self.change(|data| { data.weights.insert(day_of(&args, "date"), num(&args["value"]) * if args["unit"] == "lb" { 0.45359237 } else { 1.0 }); }),
            "start_fast" => self.change(|data| data.fast = Some(Local::now().to_rfc3339())),
            "end_fast" => self.change(|data| data.fast = None),
            "delete_food_entry" | "delete_entry" => self.change(|data| data.entries.retain(|entry| entry["id"] != args["entry_id"])),
            "favorite_food" => self.change(|data| for entry in &mut data.entries { if entry["id"] == args["entry_id"] { entry["favorite"] = json!(args["favorite"] != false); } }),
            _ => {}
        }
        ok(json!({}))
    }

    async fn act(&self, name: &str, args: Value) -> Value {
        match name {
            "undo" => {
                let Some(before) = self.before.lock().unwrap().take() else {
                    return fail("nothing", "There is nothing to undo.");
                };
                *self.data.lock().unwrap() = before;
                let _ = self.changes.send(());
            }
            "set" => {
                if !self.change(|data| data.set(args["key"].as_str().unwrap_or(""), &args["value"]))
                {
                    return fail("bad_setting", "There is no such setting.");
                }
            }
            "onboard" => self.change(|data| data.onboarded = true),
            "log_foods" | "plan_food" => {
                let day = args["at"]
                    .as_str()
                    .and_then(|at| at.get(..10))
                    .or(args["date"].as_str())
                    .and_then(|text| text.parse().ok())
                    .unwrap_or_else(today);
                let time = args["at"]
                    .as_str()
                    .and_then(|at| at.get(11..16))
                    .map_or_else(|| Local::now().format("%H:%M").to_string(), Into::into);
                let ids = self.change(|data| {
                    let foods = args["foods"].as_array().cloned().unwrap_or_default();
                    foods
                        .iter()
                        .map(|food| {
                            let id = data.id();
                            let mut new = entry(
                                food,
                                id.clone(),
                                day,
                                &time,
                                args["meal"].as_str().unwrap_or("lunch"),
                            );
                            if let Some(photo) = args["photo"].as_str() {
                                new["photo"] = json!(photo);
                            }
                            data.entries.push(new);
                            id
                        })
                        .collect::<Vec<_>>()
                });
                return ok(json!({ "ids": ids }));
            }
            "edit_food" => self.change(|data| {
                for entry in &mut data.entries {
                    if entry["id"] == args["id"] {
                        for (key, value) in args.as_object().unwrap() {
                            if key != "id" {
                                entry[key] = value.clone();
                            }
                        }
                    }
                }
            }),
            "move_food" | "copy_foods" => self.change(|data| {
                let ids: Vec<Value> = args["ids"]
                    .as_array()
                    .cloned()
                    .unwrap_or_else(|| vec![args["id"].clone()]);
                for index in 0..data.entries.len() {
                    if !ids.contains(&data.entries[index]["id"]) {
                        continue;
                    }
                    let mut new = data.entries[index].clone();
                    if let Some(day) = args["date"].as_str() {
                        new["at"] = json!(at(day.parse().unwrap(), new["time"].as_str().unwrap()));
                        new["date"] = json!(day);
                        new["planned"] = json!(day_of(&args, "date") > today());
                    }
                    if args["meal"].is_string() {
                        new["meal"] = args["meal"].clone();
                    }
                    if name == "copy_foods" {
                        new["id"] = json!(data.id());
                        data.entries.push(new);
                    } else {
                        data.entries[index] = new;
                    }
                }
            }),
            "link_status" => return ok(self.link_status()),
            "link_start" => {
                sleep(Duration::from_millis(900)).await;
                return ok(json!({ "code": "482913" }));
            }
            "link_finish" => {
                sleep(Duration::from_secs(3)).await;
                self.change(|data| { data.phone = Some(json!({ "id": "p1", "name": "Sam's iPhone", "connected": true, "updatedAt": Local::now().to_rfc3339() })); });
                return ok(self.link_status());
            }
            "link_move" => {
                return ok(if args["confirm"] == true {
                    sleep(Duration::from_secs(2)).await;
                    json!({ "finished": true, "message": "412 entries were added to your phone." })
                } else {
                    json!({ "preview": true, "add": { "total": 412 }, "stays": ["Photos, notes, brands, ingredients and favorites stay on this computer.", "Your phone keeps its own profile, goals and settings."] })
                });
            }
            "link_use" => self.change(|data| {
                data.diary = if args["diary"] == "phone" {
                    "phone"
                } else {
                    "computer"
                };
                if data.diary == "phone" {
                    data.onboarded = true;
                }
            }),
            "link_forget" => self.change(|data| {
                data.phone = None;
                data.diary = "computer";
            }),
            _ => {}
        }
        ok(json!({}))
    }

    async fn add_photo(&self, photo: Photo) -> Value {
        let id = self.data.lock().unwrap().id();
        self.photos.lock().unwrap().insert(id.clone(), photo);
        ok(json!({ "id": id, "url": format!("/api/photo/{id}") }))
    }

    async fn photo(&self, id: &str) -> Option<Photo> {
        if let Some(photo) = self.photos.lock().unwrap().get(id) {
            return Some(photo.clone());
        }
        let own = Path::new(env!("CARGO_MANIFEST_DIR")).join("../../../web/assets/food");
        let file = std::env::var("FUD_MOCK_PHOTOS")
            .map_or(own, Into::into)
            .join(format!("{id}.webp"));
        std::fs::read(file).ok().map(|data| Photo {
            data,
            mime: "image/webp".into(),
        })
    }

    fn changes(&self) -> broadcast::Receiver<()> {
        self.changes.subscribe()
    }
}

#[async_trait]
impl Assistant for Mock {
    async fn providers(&self) -> Value {
        ok(json!({ "providers": self.views["providers"] }))
    }
    async fn status(&self) -> Value {
        let ready = self.data.lock().unwrap().ai;
        ok(
            json!({ "ready": ready, "provider": ready.then_some("claude-code"), "model": "default", "vision": true, "backups": [] }),
        )
    }
    async fn connect(&self, args: Value) -> Value {
        sleep(Duration::from_millis(1200)).await;
        if args["key"] == "bad" {
            return fail(
                "bad_key",
                "Google Gemini didn't accept this key. Copy it again.",
            );
        }
        self.change(|data| data.ai = true);
        ok(json!({}))
    }
    async fn disconnect(&self, _: &str) -> Value {
        self.change(|data| data.ai = false);
        ok(json!({}))
    }
    async fn choose(&self, _: Value) -> Value {
        ok(json!({}))
    }
    async fn analyze_food(&self, request: FoodRequest, events: Option<Events>) -> Value {
        if let Some(events) = events {
            let steps: &[&str] = if request.photos.is_empty() {
                &["Reading what you ate", "Working out the portions"]
            } else {
                &[
                    "Looking at your photo",
                    "Working out the portions",
                    "Adding up the nutrition",
                ]
            };
            for text in steps {
                let _ = events
                    .send(AiEvent::Progress {
                        text: (*text).into(),
                    })
                    .await;
                sleep(Duration::from_millis(800)).await;
            }
        }
        let text = request.text.unwrap_or_default().to_lowercase();
        let ids: &[&str] = if text.contains("latte") {
            &["eggtoast", "latte"]
        } else {
            &["eggtoast"]
        };
        let foods: Vec<Value> = ids
            .iter()
            .map(|id| {
                let mut food = self
                    .foods
                    .iter()
                    .find(|food| food["id"] == *id)
                    .unwrap()
                    .clone();
                food["serving"] = json!({ "amount": 1, "unit": food["unit"] });
                food["confidence"] = json!("medium");
                food.as_object_mut()
                    .unwrap()
                    .retain(|key, _| !["id", "photo", "meal"].contains(&key.as_str()));
                food
            })
            .collect();
        ok(json!({ "foods": foods, "provider": "claude-code", "model": "default" }))
    }
    async fn refine_food(&self, food: Value, instruction: &str) -> Value {
        sleep(Duration::from_millis(1200)).await;
        let mut food = food;
        for key in ["calories", "protein", "carbs", "fat", "grams"] {
            food[key] = json!((num(&food[key]) * 1.25).round());
        }
        food["note"] = json!(instruction);
        ok(json!({ "food": food }))
    }
    async fn lookup_barcode(&self, code: &str) -> Value {
        sleep(Duration::from_millis(500)).await;
        if code.len() < 8 {
            return fail("not_found", "Open Food Facts doesn't know this barcode.");
        }
        ok(
            json!({ "food": { "name": "Oat Drink Barista", "brand": "Oatly", "emoji": "🥛", "grams": 250, "serving": { "amount": 1, "unit": "glass" }, "calories": 148, "protein": 2.5, "carbs": 16.3, "fat": 7.5, "nutrients": { "fiber": 2, "sugar": 8.5, "sodium": 100, "calcium": 300 }, "ingredients": [] } }),
        )
    }
    async fn coach(&self, _: Arc<dyn Diary>, _: Value, events: Events) -> Value {
        let _ = events
            .send(AiEvent::Tool {
                name: "get_nutrition_totals".into(),
                label: "Looking at your last 7 days".into(),
            })
            .await;
        sleep(Duration::from_millis(900)).await;
        let answer = "Over the last 7 days you averaged **1,846 kcal** and **124 g of protein**.\n\nThat is 78 kcal under your goal, so your weight should keep going down slowly. Protein is the one thing to raise: a whey shake with breakfast would close most of the gap.\n\nShall I log a glass of water too?";
        for word in answer.split_inclusive(' ') {
            let _ = events.send(AiEvent::Text { delta: word.into() }).await;
            sleep(Duration::from_millis(25)).await;
        }
        let _ = events
            .send(AiEvent::Proposal {
                id: "p1".into(),
                name: "log_water".into(),
                args: json!({ "amount": 250, "unit": "ml" }),
                summary: "Log 250 ml of water".into(),
            })
            .await;
        ok(json!({ "text": answer }))
    }
    async fn transcribe(&self, _: Vec<u8>, _: &str, _: Option<&str>) -> Value {
        sleep(Duration::from_millis(700)).await;
        ok(json!({ "text": "Two eggs on toast and a latte" }))
    }
    async fn estimate_workout(&self, _: Value, _: Value) -> Value {
        ok(json!({ "calories": 312 }))
    }
}

#[tokio::main]
async fn main() -> anyhow::Result<()> {
    let args: Vec<String> = std::env::args().collect();
    let port = args
        .iter()
        .position(|arg| arg == "--port")
        .and_then(|at| args.get(at + 1))
        .and_then(|port| port.parse().ok());
    let mock = Arc::new(Mock::new(&args));
    let sessions = std::env::temp_dir().join("fud-web-mock/sessions.json");
    let mut diary: Arc<dyn Diary> = mock.clone();
    // The real diary, new or with 90 made-up days, in a folder that goes away; only the AI is made up.
    let folder = tempfile::tempdir()?;
    let kept = args
        .iter()
        .position(|arg| arg == "--folder")
        .and_then(|at| args.get(at + 1))
        .map(std::path::PathBuf::from);
    if args.iter().any(|arg| arg == "--real") {
        diary = fud_core::open(kept.as_deref().unwrap_or(folder.path()))?;
        if !args.iter().any(|arg| arg == "--new") {
            fud_core::demo::fill(diary.as_ref()).await?;
        }
        // Three years of meals, to measure with.
        if args.iter().any(|arg| arg == "--years") {
            for days in 90..1095 {
                let date = (today() - chrono::Duration::days(days)).to_string();
                for (meal, time) in [
                    ("breakfast", "08:10"),
                    ("lunch", "12:40"),
                    ("dinner", "19:20"),
                    ("snack", "16:00"),
                ] {
                    let food = json!({ "name": format!("Meal {}", days % 40), "calories": 480, "protein": 25, "carbs": 50, "fat": 18, "grams": 350 });
                    let answer = diary
                        .act(
                            "log_foods",
                            json!({ "foods": [food], "meal": meal, "date": date, "time": time }),
                        )
                        .await;
                    anyhow::ensure!(answer["ok"] == true, "{answer}");
                }
                diary
                    .call(
                        "log_weight",
                        json!({ "value": 80.0 - days as f64 / 200.0, "unit": "kg", "date": date }),
                    )
                    .await;
            }
        }
    }
    let running = fud_web::start(diary, mock, port, Some(sessions)).await?;
    println!("{}", running.link);
    running.task.await?
}
