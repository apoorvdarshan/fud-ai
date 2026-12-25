//! A small diary that answers like the apps, for the fake phone and for the computer's side.
use std::sync::{Arc, Mutex};

use async_trait::async_trait;
use chrono::{Days, Local, NaiveDate};
use fud_types::{Diary, DiaryKind, Photo, Value, fail, json, ok};
use tokio::sync::broadcast;

#[derive(Default)]
pub struct Data {
    /// `get_food_entries` rows, planned ones included.
    pub foods: Vec<Value>,
    /// `list_entries` rows with their `kind`.
    pub entries: Vec<Value>,
    pub is_fasting: bool,
    pub count: usize,
}

pub fn day(ago: u64) -> String {
    (today() - Days::new(ago)).to_string()
}

pub fn today() -> NaiveDate {
    Local::now().date_naive()
}

pub fn food(name: &str, kcal: i64, ago: u64) -> Value {
    json!({ "date": day(ago), "name": name, "kcal": kcal, "protein_g": 10, "carbs_g": 20, "fat_g": 5, "fiber_g": 3, "meal_type": "lunch", "has_photo": false, "serving_size_g": 100 })
}

pub fn entry(kind: &str, key: &str, value: f64, ago: u64) -> Value {
    json!({ "kind": kind, key: value, "date": day(ago), "time": "08:00" })
}

impl Data {
    pub fn with(foods: Vec<Value>, entries: Vec<Value>) -> Self {
        let mut data = Self::default();
        foods.into_iter().for_each(|food| data.add_food(food));
        entries.into_iter().for_each(|entry| data.add_entry(entry));
        data
    }

    fn id(&mut self) -> String {
        self.count += 1;
        format!("id-{}", self.count)
    }

    pub fn add_food(&mut self, mut food: Value) {
        food["entry_id"] = self.id().into();
        self.foods.push(food);
    }

    pub fn add_entry(&mut self, mut entry: Value) {
        entry["entry_id"] = self.id().into();
        self.entries.push(entry);
    }

    pub fn call(&mut self, name: &str, args: &Value) -> Value {
        let in_range = |row: &&Value| {
            let date = row["date"].as_str().unwrap();
            args["from"].as_str().is_none_or(|from| date >= from)
                && args["to"].as_str().is_none_or(|to| date <= to)
                && date <= day(0).as_str()
        };
        let date = args["date"].as_str().map_or_else(|| day(0), String::from);
        let goals = json!({ "calories": 2000, "protein_g": 120, "carbs_g": 200, "fat_g": 60, "nutrients": { "fiber_g": { "amount": 30, "type": "goal" } } });
        match name {
            "get_app_state" => ok(json!({
                "today_totals": {}, "goals": { "calories": 2000, "protein_g": 120, "carbs_g": 200, "fat_g": 60, "water_ml": 2500 }, "water_tracking": true,
                "weight_unit": "kg", "water_unit": "ml", "workout_diary": true, "fasting": { "tracking": true, "active": self.is_fasting },
            })),
            "get_settings" => ok(json!({
                "profile": { "name": "Sam", "goal": "lose", "goal_weight_kg": 70 }, "theme_colors": ["fudPink", "babyPink"],
                "settings": { "units": "metric", "energy_unit": "kcal", "appearance": "dark", "theme_color": "teal", "calorie_goal": 2000, "water_tracking": true },
            })),
            "get_insights" => ok(
                json!({ "logging_streak_days": 4, "energy": { "estimated_maintenance_calories": 2400, "based_on": "logged food and weight" } }),
            ),
            "get_saved_foods" => {
                let planned: Vec<Value> = self
                    .foods
                    .iter()
                    .filter(|food| food["date"].as_str().unwrap() > day(0).as_str())
                    .cloned()
                    .collect();
                let favorite = json!({ "name": "Oats", "calories": 300, "protein_g": 10, "carbs_g": 20, "fat_g": 5 });
                ok(
                    json!({ "favorites": [favorite], "favorites_count": 1, "planned": planned.iter().map(|food| json!({
                    "name": food["name"], "calories": food["kcal"], "protein_g": food["protein_g"], "carbs_g": food["carbs_g"], "fat_g": food["fat_g"], "date": food["date"], "meal": food["meal_type"],
                })).collect::<Vec<_>>() }),
                )
            }
            "get_food_entries" => {
                ok(json!({ "foods": self.foods.iter().filter(in_range).collect::<Vec<_>>() }))
            }
            "get_nutrition_totals" => {
                let mut days = std::collections::BTreeMap::<String, [f64; 4]>::new();
                for food in self.foods.iter().filter(in_range) {
                    let sum = days
                        .entry(food["date"].as_str().unwrap().into())
                        .or_default();
                    for (at, key) in ["kcal", "protein_g", "carbs_g", "fat_g"].iter().enumerate() {
                        sum[at] += food[*key].as_f64().unwrap();
                    }
                }
                let days = days.iter().map(|(date, sum)| json!({ "date": date, "calories": sum[0], "protein_g": sum[1], "carbs_g": sum[2], "fat_g": sum[3] }));
                ok(json!({ "current_goals": goals, "days": days.collect::<Vec<_>>() }))
            }
            "list_entries" => {
                let mut rows: Vec<&Value> = self
                    .entries
                    .iter()
                    .filter(|row| row["kind"] == args["kind"])
                    .filter(in_range)
                    .collect();
                rows.sort_by(|one, other| other["date"].as_str().cmp(&one["date"].as_str()));
                ok(
                    json!({ "count": rows.len(), "entries": rows.iter().take(200).collect::<Vec<_>>() }),
                )
            }
            "get_water_history" => {
                let days = self
                    .entries
                    .iter()
                    .filter(|row| row["kind"] == "water")
                    .filter(in_range)
                    .map(|row| json!({ "date": row["date"], "ml": row["ml"] }));
                ok(json!({ "days": days.collect::<Vec<_>>() }))
            }
            "log_meal" if self.is_fasting => fail("unsupported", "A fast is running."),
            "log_meal" => {
                let mut ids = Vec::new();
                for food in args["foods"].as_array().unwrap() {
                    self.add_food(json!({
                        "date": date, "name": food["name"], "kcal": food["calories"], "protein_g": food["protein_g"], "carbs_g": food["carbs_g"], "fat_g": food["fat_g"],
                        "meal_type": args["meal"].as_str().unwrap_or("snack"), "serving_size_g": food["grams"], "sent": food, "time": args["time"],
                    }));
                    ids.push(self.foods.last().unwrap()["entry_id"].clone());
                }
                ok(json!({ "entry_ids": ids }))
            }
            "log_water" => {
                self.add_entry(json!({ "kind": "water", "ml": args["amount"].as_f64().unwrap() * if args["unit"] == "glass" { 250.0 } else { 1.0 }, "date": date, "time": "08:00" }));
                ok(json!({}))
            }
            "log_weight" if args["value"].as_f64().unwrap() > 500.0 => {
                fail("invalid_arguments", "Too heavy.")
            }
            "log_weight" => {
                self.add_entry(
                    json!({ "kind": "weight", "kg": args["value"], "date": date, "time": "08:00" }),
                );
                ok(json!({}))
            }
            "update_food_entry" => {
                let food = self
                    .foods
                    .iter_mut()
                    .find(|food| food["entry_id"] == args["entry_id"])
                    .unwrap();
                food["change"] = args.clone();
                if args["name"].is_string() {
                    food["name"] = args["name"].clone();
                }
                ok(json!({}))
            }
            "delete_food_entry" => {
                self.foods
                    .retain(|food| food["entry_id"] != args["entry_id"]);
                ok(json!({}))
            }
            "delete_entry" => fail("cancelled", "The user said no on the phone."),
            _ => ok(json!({})),
        }
    }
}

/// The computer's own diary, as far as it is asked for here.
pub struct Computer {
    pub data: Mutex<Data>,
    changes: broadcast::Sender<()>,
}

impl Computer {
    pub fn new(data: Data) -> Arc<Self> {
        Arc::new(Self {
            data: Mutex::new(data),
            changes: broadcast::channel(8).0,
        })
    }
}

#[async_trait]
impl Diary for Computer {
    fn kind(&self) -> DiaryKind {
        DiaryKind::Computer
    }

    async fn call(&self, name: &str, args: Value) -> Value {
        let answer = self.data.lock().unwrap().call(name, &args);
        let _ = self.changes.send(());
        answer
    }

    async fn view(&self, name: &str, args: Value) -> Value {
        let data = self.data.lock().unwrap();
        match name {
            "state" => ok(json!({ "onboarded": true, "diary": "computer", "phone": null })),
            "home" => {
                let items = data
                    .foods
                    .iter()
                    .filter(|food| food["date"] == args["date"]);
                let items: Vec<Value> = items.map(|food| json!({ "type": "food", "id": food["entry_id"], "name": food["name"], "calories": food["kcal"] })).collect();
                ok(json!({ "date": args["date"], "meals": [{ "items": items }] }))
            }
            "food" => {
                let food = data
                    .foods
                    .iter()
                    .find(|food| food["entry_id"] == args["id"])
                    .unwrap();
                ok(json!({
                    "id": args["id"], "name": food["name"], "emoji": "🥣", "calories": food["kcal"], "protein": 10, "carbs": 20, "fat": 5, "grams": 100, "meal": "breakfast",
                    "time": "07:30", "nutrients": [{ "key": "fiber", "value": 3 }, { "key": "leucine", "value": 1 }],
                }))
            }
            _ => ok(json!({})),
        }
    }

    async fn act(&self, _: &str, _: Value) -> Value {
        ok(json!({}))
    }

    async fn add_photo(&self, _: Photo) -> Value {
        ok(json!({}))
    }

    async fn photo(&self, _: &str) -> Option<Photo> {
        None
    }

    fn changes(&self) -> broadcast::Receiver<()> {
        self.changes.subscribe()
    }
}
