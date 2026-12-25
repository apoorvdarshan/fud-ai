//! What the screens show of the phone's diary, built from its answers. What the phone doesn't
//! tell is null.
use std::collections::{BTreeMap, HashSet};

use chrono::{Datelike, Days, NaiveDate, Timelike};
use fud_types::{Value, fail, json, ok, t};

use crate::{
    copy::{day as day_of, key},
    later::Item,
    nutrients,
    phone::name_of,
    phone_diary::{Age, PhoneDiary, at, iso, today},
    ranges::{Range, half, halves, month, months, week},
    secure::LinkError,
};

type Answer = Result<Value, LinkError>;

/// The app's usual hours. The phone doesn't tell its own.
fn meal_at(minute: u32) -> &'static str {
    match minute {
        300..720 => "breakfast",
        720..1080 => "lunch",
        1080..1380 => "dinner",
        _ => "snack",
    }
}

fn meal_at_time(time: &str) -> &'static str {
    let parsed = chrono::NaiveTime::parse_from_str(time, "%H:%M").ok();
    parsed.map_or("snack", |time| meal_at(time.hour() * 60 + time.minute()))
}

/// Rounded to `digits`, and a whole number when it is one.
pub fn number(value: f64, digits: i32) -> Value {
    let steps = 10f64.powi(digits);
    let rounded = (value * steps).round() / steps;
    if rounded.fract() == 0.0 && rounded.abs() < 1e15 {
        json!(rounded as i64)
    } else {
        json!(rounded)
    }
}

fn tenth(value: f64) -> Value {
    number(value, 1)
}

fn or_null(value: Option<f64>, digits: i32) -> Value {
    value.map_or(Value::Null, |value| number(value, digits))
}

pub fn list<'a>(value: &'a Value, field: &str) -> &'a [Value] {
    value[field].as_array().map_or(&[], Vec::as_slice)
}

pub async fn view(diary: &PhoneDiary, name: &str, args: &Value) -> Value {
    let day = day_of(&args["date"]).unwrap_or_else(today);
    let reader = Reader {
        diary,
        age: Age::default(),
    };
    let answer = match name {
        "state" => Ok(reader.state().await),
        "home" => reader.home(day).await,
        "food" => reader.food(args).await,
        "nutrition" => reader.nutrition(day, args["nutrient"].as_str()).await,
        "library" => reader.library(args).await,
        "progress" => reader.progress(args).await,
        "health" => reader.health().await,
        "workouts" => reader.workouts(day).await,
        "exercises" => reader.exercises(args).await,
        "exercise" => reader.exercise(args).await,
        "fasting" => reader.fasting().await,
        "settings" => reader.settings().await,
        "goals" => reader.goals().await,
        "coach" => Ok(crate::acts::coach(diary, args)),
        _ => {
            return fail(
                "unsupported",
                t!(
                    "Your phone's diary doesn't have this screen here. Look at Fud AI on your phone."
                ),
            );
        }
    };
    match answer {
        Ok(mut answer) => {
            if let (Some(updated_at), Some(view)) =
                (reader.age.updated_at(), answer.as_object_mut())
            {
                view.insert("updatedAt".into(), updated_at.into());
            }
            ok(answer)
        }
        Err(error) => diary.failure(&error, false),
    }
}

struct Reader<'a> {
    diary: &'a PhoneDiary,
    age: Age,
}

/// Calories, protein, carbs and fat added up.
#[derive(Clone, Copy, Default)]
struct Sum {
    calories: f64,
    protein: f64,
    carbs: f64,
    fat: f64,
}

impl Sum {
    fn add(&mut self, item: &Value) {
        let amount = |key: &str| item[key].as_f64().unwrap_or(0.0);
        self.calories += amount("calories");
        self.protein += amount("protein");
        self.carbs += amount("carbs");
        self.fat += amount("fat");
    }

    fn json(self) -> Value {
        json!({ "calories": number(self.calories, 0), "protein": tenth(self.protein), "carbs": tenth(self.carbs), "fat": tenth(self.fat) })
    }
}

fn empty_item() -> Value {
    json!({
        "type": "food", "id": null, "at": null, "time": null, "name": null, "emoji": null, "photo": null, "calories": null,
        "protein": null, "carbs": null, "fat": null, "grams": null, "serving": null, "favorite": null, "planned": false,
        "ml": null, "minutes": null,
    })
}

fn item(fields: Value) -> Value {
    let mut item = empty_item();
    for (key, value) in fields.as_object().into_iter().flatten() {
        item[key] = value.clone();
    }
    item
}

fn ml(args: &Value) -> Option<f64> {
    let factor = match args["unit"].as_str()? {
        "ml" => 1.0,
        "l" => 1000.0,
        "oz" => 29.5735,
        "cup" => 240.0,
        "glass" => 250.0,
        _ => return None,
    };
    Some((args["amount"].as_f64()? * factor).round())
}

fn kg(args: &Value) -> Option<f64> {
    let factor = if args["unit"] == "lb" {
        1.0 / 2.204_62
    } else {
        1.0
    };
    Some(args["value"].as_f64()? * factor)
}

fn food_goals(goals: &Value) -> [Option<f64>; 4] {
    ["calories", "protein_g", "carbs_g", "fat_g"].map(|key| goals[key].as_f64())
}

fn nutrient_amount(goals: &Value, answer: &str) -> (Option<f64>, &'static str) {
    let goal = &goals["nutrients"][answer];
    (
        goal["amount"].as_f64(),
        if goal["type"] == "limit" {
            "limit"
        } else {
            "goal"
        },
    )
}

fn weekday(day: NaiveDate) -> String {
    day.format("%a").to_string()
}

/// A straight line through the points: its value at `at`, and its slope per day.
fn line(points: &[(f64, f64, f64)], at: f64) -> (f64, f64) {
    let sum = |of: &dyn Fn(&(f64, f64, f64)) -> f64| points.iter().map(of).sum::<f64>();
    let weight = sum(&|point| point.2);
    let (x, y) = (
        sum(&|point| point.2 * point.0) / weight,
        sum(&|point| point.2 * point.1) / weight,
    );
    let spread = sum(&|point| point.2 * (point.0 - x).powi(2));
    let slope = if spread > 1e-9 {
        sum(&|point| point.2 * (point.0 - x) * (point.1 - y)) / spread
    } else {
        0.0
    };
    (y + slope * (at - x), slope)
}

/// `shared/weight-trend/README.md`: one value for each day with a weigh-in.
pub fn trend(points: &[(NaiveDate, f64)]) -> Vec<(NaiveDate, f64)> {
    let is_enough =
        points.len() >= 5 && (points[points.len() - 1].0 - points[0].0).num_days() >= 14;
    if !is_enough {
        return Vec::new();
    }
    let value = |day: NaiveDate, own: f64| {
        let near = points
            .iter()
            .map(|(other, kg)| ((*other - day).num_days() as f64, *kg))
            .filter(|(away, _)| away.abs() <= 21.0);
        let near: Vec<_> = near
            .map(|(away, kg)| (away, kg, (-0.5 * (away / 7.0).powi(2)).exp()))
            .collect();
        if near.len() < 2 {
            own
        } else {
            line(&near, 0.0).0
        }
    };
    points
        .iter()
        .map(|(day, kg)| (*day, value(*day, *kg)))
        .collect()
}

/// Kilograms per week over the last 21 days, today included.
pub fn per_week(points: &[(NaiveDate, f64)], today: NaiveDate) -> Option<f64> {
    let recent: Vec<_> = points
        .iter()
        .filter(|(day, _)| (0..21).contains(&(today - *day).num_days()))
        .collect();
    let (first, last) = (recent.first()?.0, recent.last()?.0);
    let points: Vec<_> = recent
        .iter()
        .map(|(day, kg)| ((*day - first).num_days() as f64, *kg, 1.0))
        .collect();
    (points.len() >= 3 && (last - first).num_days() >= 7).then(|| line(&points, 0.0).1 * 7.0)
}

impl Reader<'_> {
    /// Null when the phone can't tell or isn't there.
    async fn get(&self, name: &str, args: Value) -> Value {
        let answer = self
            .diary
            .read(&self.age, name, args)
            .await
            .unwrap_or_default();
        if answer["ok"] == false {
            Value::Null
        } else {
            answer
        }
    }

    async fn plain(&self, name: &str) -> Value {
        self.get(name, json!({})).await
    }

    fn has(&self, name: &str) -> bool {
        self.diary.link.tools.has(name)
    }

    /// The first thing a screen needs: without it there is nothing to show.
    async fn need(&self, name: &str, args: Value) -> Answer {
        let answer = self.diary.read(&self.age, name, args).await?;
        if answer["ok"] == false {
            let code = answer["error"].as_str().unwrap_or("unsupported");
            return Err(LinkError::because(
                code,
                answer["message"].as_str().unwrap_or(code),
            ));
        }
        Ok(answer)
    }

    /// What waits for the phone. Always read after the phone's answers: what was added meanwhile
    /// is in neither, for a moment, but never in both.
    fn waiting(&self) -> Vec<Item> {
        self.diary.link.later.waiting_for(&self.diary.phone)
    }

    /// Food that waits, as items with their day and meal.
    fn waiting_foods(&self) -> Vec<(NaiveDate, String, Value)> {
        let mut foods = Vec::new();
        for waiting in self.waiting() {
            let args = &waiting.saved["arguments"];
            let Some(day) = day_of(&args["date"]) else {
                continue;
            };
            let time = args["time"].as_str();
            let meal = args["meal"]
                .as_str()
                .map_or_else(|| time.map_or("snack", meal_at_time), |meal| meal)
                .to_owned();
            let mut add = |number: usize, fields: Value| {
                let mut food = item(fields);
                food["id"] = format!("waiting-{}-{number}", waiting.text("key")).into();
                food["time"] = time.into();
                food["at"] = time
                    .and_then(|time| at(day, time))
                    .map(|at| at.to_rfc3339())
                    .into();
                food["planned"] = (day > today()).into();
                food["waiting"] = true.into();
                foods.push((day, meal.clone(), food));
            };
            match waiting.text("name") {
                "log_meal" => {
                    for (number, food) in list(args, "foods").iter().enumerate() {
                        let amount = |key: &str| food[key].as_f64().map_or(Value::Null, tenth);
                        add(
                            number,
                            json!({
                                "name": food["name"], "emoji": food["emoji"], "calories": or_null(food["calories"].as_f64(), 0),
                                "protein": amount("protein_g"), "carbs": amount("carbs_g"), "fat": amount("fat_g"), "grams": amount("grams"),
                            }),
                        );
                    }
                }
                "log_saved_food" => {
                    let saved = self.saved_food(&args["saved_food_id"]).unwrap_or_default();
                    let servings = args["servings"].as_f64().unwrap_or(1.0);
                    let amount = |key: &str| {
                        saved[key]
                            .as_f64()
                            .map_or(Value::Null, |amount| tenth(amount * servings))
                    };
                    let name = if saved["name"].is_null() {
                        t!("Saved food").into()
                    } else {
                        saved["name"].clone()
                    };
                    add(
                        0,
                        json!({
                            "name": name, "calories": or_null(saved["calories"].as_f64().map(|kcal| kcal * servings), 0),
                            "protein": amount("protein"), "carbs": amount("carbs"), "fat": amount("fat"), "grams": amount("grams"),
                        }),
                    );
                }
                _ => {}
            }
        }
        foods
    }

    /// A food by the id `log_saved_food` takes, as far as it was read before.
    fn saved_food(&self, id: &Value) -> Option<Value> {
        let id = id.as_str()?;
        if let Some(entry) = id.strip_prefix("food-")
            && let Some(food) = self.known_food(entry)
        {
            return Some(food_item(&food));
        }
        let found = self.diary.copy.find("search_foods", id, |answer| {
            list(&answer, "foods")
                .iter()
                .find(|food| food["saved_food_id"] == id)
                .cloned()
        })?;
        Some(
            json!({ "name": found["name"], "calories": found["calories"], "protein": found["protein_g"], "carbs": found["carbs_g"], "fat": found["fat_g"] }),
        )
    }

    /// A logged food that was read before, as the phone sent it.
    fn known_food(&self, id: &str) -> Option<Value> {
        self.diary.copy.find("get_food_entries", id, |answer| {
            let mut foods = list(&answer, "foods").iter();
            foods.find(|food| food["entry_id"] == id).cloned()
        })
    }

    async fn state(&self) -> Value {
        let app = self.plain("get_app_state").await;
        let all = self.plain("get_settings").await;
        let settings = &all["settings"];
        let is_pounds =
            app["weight_unit"] == "lb" || (app.is_null() && settings["units"] == "imperial");
        // Mixed means that one of the two is metric and the other isn't.
        let is_feet =
            settings["units"] == "imperial" || (settings["units"] == "mixed" && !is_pounds);
        let color = settings["theme_color"].as_str().unwrap_or("fudPink");
        let (start, end) = theme(color);
        let is_on = |value: &Value| value == &Value::Bool(true);
        json!({
            "onboarded": true, "today": today().to_string(), "name": all["profile"]["name"],
            "units": {
                "weight": if is_pounds { "lb" } else { "kg" }, "height": if is_feet { "ftin" } else { "cm" },
                "water": if app["water_unit"] == "fl oz" { "oz" } else { "ml" },
                "energy": if settings["energy_unit"].as_str().is_some_and(|unit| unit.eq_ignore_ascii_case("kj")) { "kJ" } else { "kcal" },
            },
            "theme": { "color": color, "start": start, "end": end, "appearance": settings["appearance"].as_str().unwrap_or("system") },
            "features": {
                "water": is_on(&app["water_tracking"]), "fasting": is_on(&app["fasting"]["tracking"]),
                "workouts": self.has("get_workout_history"),
            },
            "diary": "phone", "phone": self.diary.about_phone(), "ai": null, "weekStartsOn": 1,
        })
    }

    async fn nutrition_days(
        &self,
        from: NaiveDate,
        to: NaiveDate,
    ) -> (Value, BTreeMap<NaiveDate, Value>) {
        let mut goals = Value::Null;
        let mut days = BTreeMap::new();
        for month in months(from, to) {
            // The phone knows nothing of later days, and would answer for today instead.
            if month.from > today() && month.from > from {
                break;
            }
            let answer = self.get("get_nutrition_totals", month.args()).await;
            if !answer["current_goals"].is_null() {
                goals = answer["current_goals"].clone();
            }
            for day in list(&answer, "days") {
                if let Some(date) = day_of(&day["date"]).filter(|date| (from..=to).contains(date)) {
                    days.insert(date, day.clone());
                }
            }
        }
        (goals, days)
    }

    /// The food of one day, with what waits: `(meal, item)`.
    async fn foods(&self, day: NaiveDate) -> Result<Vec<(String, Value)>, LinkError> {
        let mut foods = Vec::new();
        if day > today() {
            for food in list(&self.need("get_saved_foods", json!({})).await?, "planned") {
                if day_of(&food["date"]) == Some(day) {
                    let mut planned = food_item(food);
                    planned["planned"] = true.into();
                    foods.push((food["meal"].as_str().unwrap_or("snack").into(), planned));
                }
            }
        } else {
            let answer = match self.need("get_food_entries", Range::day(day).args()).await {
                Ok(answer) => answer,
                Err(error) => {
                    // A day without food was read as part of its month. What waits is worth showing alone.
                    let known = self
                        .diary
                        .copy
                        .get(&key("get_nutrition_totals", &month(day).args()));
                    let has_food = |kept: &Value| {
                        list(kept, "days")
                            .iter()
                            .any(|row| day_of(&row["date"]) == Some(day))
                    };
                    let is_empty = known.is_some_and(|(kept, _)| !has_food(&kept.value));
                    if !is_empty
                        && !self
                            .waiting_foods()
                            .iter()
                            .any(|(waiting, ..)| *waiting == day)
                    {
                        return Err(error);
                    }
                    Value::Null
                }
            };
            let saved = self.plain("get_saved_foods").await;
            let favorites = list(&saved, "favorites");
            // The phone lists 60 favorites at most.
            let knows_all = !saved.is_null() && saved["favorites_count"] == favorites.len();
            for food in list(&answer, "foods") {
                let mut item = food_item(food);
                let is_favorite = favorites.iter().any(|favorite| {
                    favorite["name"] == food["name"]
                        && favorite["calories"] == food["kcal"]
                        && ["protein_g", "carbs_g", "fat_g"]
                            .iter()
                            .all(|key| same_tenth(&favorite[*key], &food[*key]))
                });
                item["favorite"] = if is_favorite || knows_all {
                    is_favorite.into()
                } else {
                    Value::Null
                };
                foods.push((
                    food["meal_type"]
                        .as_str()
                        .or(food["meal"].as_str())
                        .unwrap_or("snack")
                        .into(),
                    item,
                ));
            }
        }
        foods.extend(
            self.waiting_foods()
                .into_iter()
                .filter(|(waiting, ..)| *waiting == day)
                .map(|(_, meal, item)| (meal, item)),
        );
        Ok(foods)
    }

    async fn water_on(&self, day: NaiveDate) -> (f64, Vec<(String, Value)>) {
        let answer = self
            .get("list_entries", week(day).with("kind", "water"))
            .await;
        let of_day = list(&answer, "entries")
            .iter()
            .filter(|entry| day_of(&entry["date"]) == Some(day));
        let mut items: Vec<(String, Value)> = of_day
            .map(|entry| {
                (
                    entry["time"].as_str().unwrap_or("00:00").to_owned(),
                    json!({ "id": entry["entry_id"], "ml": entry["ml"] }),
                )
            })
            .collect();
        for waiting in self
            .waiting()
            .iter()
            .filter(|waiting| waiting.text("name") == "log_water")
        {
            let args = &waiting.saved["arguments"];
            if day_of(&args["date"]) == Some(day) {
                // The phone takes no time for water, so the moment it was said is the best there is.
                let time = waiting.saved["savedAt"]
                    .as_i64()
                    .map(iso)
                    .and_then(|at| at.get(11..16).map(String::from))
                    .unwrap_or_default();
                items.push((time, json!({ "id": format!("waiting-{}", waiting.text("key")), "ml": or_null(ml(args), 0), "waiting": true })));
            }
        }
        let total = items
            .iter()
            .filter_map(|(_, entry)| entry["ml"].as_f64())
            .sum();
        items.sort_by(|(one, _), (other, _)| one.cmp(other));
        let items = items.into_iter().map(|(time, fields)| {
            let mut water = item(fields);
            water["type"] = "water".into();
            water["name"] = t!("Water").into();
            water["at"] = at(day, &time).map(|at| at.to_rfc3339()).into();
            water["time"] = time.as_str().into();
            (meal_at_time(&time).to_owned(), water)
        });
        (total, items.collect())
    }

    async fn latest_weight(&self, day: NaiveDate) -> Value {
        for waiting in self
            .waiting()
            .iter()
            .rev()
            .filter(|waiting| waiting.text("name") == "log_weight")
        {
            let args = &waiting.saved["arguments"];
            if let (Some(date), Some(kg)) = (day_of(&args["date"]), kg(args))
                && date <= day
            {
                return json!({ "kg": tenth(kg), "date": date.to_string(), "waiting": true });
            }
        }
        let mut range = half(day.min(today()));
        for _ in 0..3 {
            let answer = self.get("list_entries", range.with("kind", "weight")).await;
            // Newest first.
            if let Some(entry) = list(&answer, "entries")
                .iter()
                .find(|entry| day_of(&entry["date"]).is_some_and(|date| date <= day))
            {
                return json!({ "kg": entry["kg"], "date": entry["date"] });
            }
            range = half(range.from - Days::new(1));
        }
        Value::Null
    }

    async fn home(&self, day: NaiveDate) -> Answer {
        let today = today();
        let app = self.plain("get_app_state").await;
        let foods = self.foods(day).await?;
        let days = week(day);
        let (goals, nutrition) = self.nutrition_days(days.from, days.to).await;
        let goals = if goals.is_null() {
            app["goals"].clone()
        } else {
            goals
        };
        let insights = self.plain("get_insights").await;
        let [goal, protein, carbs, fat] = food_goals(&goals);

        let mut waiting: BTreeMap<NaiveDate, Sum> = BTreeMap::new();
        for (date, _, item) in self.waiting_foods() {
            waiting.entry(date).or_default().add(&item);
        }
        let mut sum = Sum::default();
        foods.iter().for_each(|(_, item)| sum.add(item));
        let fibers: Vec<f64> = foods
            .iter()
            .filter_map(|(_, item)| item["fiber"].as_f64())
            .collect();
        let fiber = (!fibers.is_empty() || foods.is_empty()).then(|| fibers.iter().sum::<f64>());

        let mut water = Value::Null;
        let mut entries: Vec<(String, Value)> = Vec::new();
        if day <= today {
            let (total, items) = self.water_on(day).await;
            entries.extend(items);
            if app["water_tracking"] == true {
                let goal = app["goals"]["water_ml"].as_f64();
                water = json!({ "ml": total, "goal": goal, "left": or_null(goal.map(|goal| (goal - total).max(0.0)), 0) });
                water["ml"] = number(total, 0);
            }
            entries.extend(self.fasts_on(day).await);
        }
        let mut foods_and_entries = foods;
        for (_, item) in &mut foods_and_entries {
            if let Some(item) = item.as_object_mut() {
                item.remove("fiber");
            }
        }
        foods_and_entries.extend(entries);
        let titles = [
            ("breakfast", t!("Breakfast")),
            ("lunch", t!("Lunch")),
            ("dinner", t!("Dinner")),
            ("snack", t!("Snack")),
        ];
        let meals = titles.map(|(key, title)| {
            let items: Vec<&Value> = foods_and_entries
                .iter()
                .filter(|(meal, _)| meal == key)
                .map(|(_, item)| item)
                .collect();
            let mut totals = Sum::default();
            items
                .iter()
                .filter(|item| item["type"] == "food")
                .for_each(|item| totals.add(item));
            json!({ "key": key, "title": title, "totals": totals.json(), "items": items })
        });

        let maintenance = insights["energy"]["estimated_maintenance_calories"].as_f64();
        let balance = maintenance.map(|maintenance| maintenance - sum.calories);
        let part = |eaten: Option<f64>, goal: Option<f64>| {
            let left = eaten.zip(goal).map(|(eaten, goal)| goal - eaten);
            json!({ "eaten": or_null(eaten, 1), "goal": or_null(goal, 1), "left": or_null(left, 1) })
        };
        let fast = &app["fasting"];
        let fast = if fast["active"] == true && day == today {
            json!({ "active": true, "startedAt": fast["started_at"], "goalHours": fast["goal_hours"], "elapsedMinutes": minutes_since(&fast["started_at"]).map_or(fast["elapsed_minutes"].clone(), Value::from) })
        } else {
            Value::Null
        };
        let week_days = days.from.iter_days().take(7).map(|date| {
            let kept = nutrition.get(&date).and_then(|day| day["calories"].as_f64());
            let more = waiting.get(&date).map(|sum| sum.calories);
            let calories = if date == day { Some(sum.calories) } else { kept.map(|kcal| kcal + more.unwrap_or(0.0)).or(more) };
            let is_logged = calories.is_some_and(|_| kept.is_some() || more.is_some() || (date == day && !foods_and_entries.is_empty()));
            json!({ "date": date.to_string(), "weekday": weekday(date), "day": date.day(), "logged": is_logged, "calories": or_null(calories, 0), "goal": goal })
        });
        Ok(json!({
            "date": day.to_string(), "isToday": day == today, "isFuture": day > today, "week": week_days.collect::<Vec<_>>(),
            "calories": {
                "eaten": number(sum.calories, 0), "goal": or_null(goal, 0), "left": or_null(goal.map(|goal| goal - sum.calories), 0),
                "maintenance": or_null(maintenance, 0), "balance": or_null(balance.map(f64::abs), 0),
                "balanceKind": balance.map(|balance| if balance >= 0.0 { "deficit" } else { "surplus" }),
            },
            "weight": self.latest_weight(day).await,
            "macros": {
                "protein": part(Some(sum.protein), protein), "carbs": part(Some(sum.carbs), carbs), "fat": part(Some(sum.fat), fat),
                "fiber": part(fiber, nutrient_amount(&goals, "fiber_g").0),
            },
            "water": water, "fast": fast, "streak": insights["logging_streak_days"], "meals": meals,
        }))
    }

    async fn fasts_on(&self, day: NaiveDate) -> Vec<(String, Value)> {
        let answer = self
            .get("list_entries", half(day).with("kind", "fast"))
            .await;
        let ended = list(&answer, "entries")
            .iter()
            .filter(|fast| day_of(&fast["date"]) == Some(day) && fast["running"] != true);
        ended
            .map(|fast| {
                let time = fast["time"].as_str().unwrap_or("00:00");
                let minutes = fast["hours"].as_f64().map(|hours| hours * 60.0);
                let start = at(day, time).map(|at| at.to_rfc3339());
                let fields = json!({ "type": "fast", "id": fast["entry_id"], "at": start, "time": time, "name": t!("Fast"), "minutes": or_null(minutes, 0) });
                (meal_at_time(time).to_owned(), item(fields))
            })
            .collect()
    }

    async fn food(&self, args: &Value) -> Answer {
        let id = args["id"].as_str().unwrap_or_default();
        if id.starts_with("waiting-") {
            let found = self
                .waiting_foods()
                .into_iter()
                .find(|(_, _, item)| item["id"] == id);
            let (day, meal, item) =
                found.ok_or_else(|| missing(&t!("This has been added to your diary.")))?;
            return Ok(food_details(&item, day, &meal, Vec::new()));
        }
        let mut found = self.known_food(id);
        // Today's food may have changed since; an older one is looked up in recent days.
        let day = found
            .as_ref()
            .and_then(|food| day_of(&food["date"]))
            .or_else(|| day_of(&args["date"]));
        for day in day.map_or_else(
            || {
                today()
                    .iter_days()
                    .take(1)
                    .chain((1..=31).map(|back| today() - Days::new(back)))
                    .collect()
            },
            |day| vec![day],
        ) {
            let answer = self.get("get_food_entries", Range::day(day).args()).await;
            if let Some(food) = list(&answer, "foods")
                .iter()
                .find(|food| food["entry_id"] == id)
            {
                found = Some(food.clone());
                break;
            }
            if found.is_some() && !answer.is_null() {
                found = None;
                break;
            }
        }
        let food = found.ok_or_else(|| missing(&t!("That food isn't in the diary any more.")))?;
        let day = day_of(&food["date"]).unwrap_or_else(today);
        let known = food.as_object().into_iter().flatten();
        let mut nutrients: Vec<Value> = nutrients::ALL
            .iter()
            .filter(|nutrient| !food[nutrient.answer].is_null())
            .map(|nutrient| nutrient_row(nutrient, food[nutrient.answer].clone()))
            .collect();
        for (key, value) in known.filter(|(key, value)| {
            value.is_number()
                && !BASICS.contains(&key.as_str())
                && nutrients::by_answer(key).is_none()
        }) {
            // Amino acids and anything else a label had: "chromium_mcg".
            let Some((name, unit)) = key.rsplit_once('_') else {
                continue;
            };
            nutrients.push(json!({ "key": key, "label": crate::tools::titled(name), "unit": unit, "value": value, "estimated": null, "group": t!("Other") }));
        }
        Ok(food_details(
            &food_item(&food),
            day,
            food["meal_type"].as_str().unwrap_or("snack"),
            nutrients,
        )
        .pipe(|mut details| {
            details["source"] = food["source"].clone();
            details["hasPhoto"] = food["has_photo"].clone();
            details
        }))
    }

    async fn nutrition(&self, day: NaiveDate, nutrient: Option<&str>) -> Answer {
        let month = self
            .need("get_nutrition_totals", month(day.min(today())).args())
            .await?;
        let goals = &month["current_goals"];
        let empty = json!({});
        let eaten = list(&month, "days")
            .iter()
            .find(|row| day_of(&row["date"]) == Some(day))
            .unwrap_or(&empty);
        let macros = [
            ("calories", t!("Calories"), "kcal"),
            ("protein_g", t!("Protein"), "g"),
            ("carbs_g", t!("Carbs"), "g"),
            ("fat_g", t!("Fat"), "g"),
        ];
        let mut waiting = Sum::default();
        self.waiting_foods()
            .iter()
            .filter(|(date, ..)| *date == day)
            .for_each(|(_, _, item)| waiting.add(item));
        let waiting = [
            waiting.calories,
            waiting.protein,
            waiting.carbs,
            waiting.fat,
        ];
        let rows: Vec<Value> = macros
            .iter()
            .zip(waiting)
            .map(|((answer, label, unit), waiting)| {
                let value = eaten[*answer].as_f64().unwrap_or(0.0) + waiting;
                json!({ "key": answer.trim_end_matches("_g"), "label": label, "unit": unit, "value": tenth(value), "goal": goals[*answer], "kind": "goal" })
            })
            .collect();
        let mut groups = vec![json!({ "title": t!("Macros"), "rows": rows })];
        for group in nutrients::GROUPS {
            let of_group = nutrients::ALL
                .iter()
                .filter(|nutrient| nutrient.group == group);
            let rows: Vec<Value> = of_group
                .filter_map(|nutrient| {
                    let (goal, kind) = nutrient_amount(goals, nutrient.answer);
                    let value = &eaten[nutrient.answer];
                    let is_shown = goal.is_some() || !value.is_null();
                    is_shown.then(|| json!({ "key": nutrient.key, "label": nutrient.label, "unit": nutrient.unit, "value": value, "goal": goal, "kind": kind }))
                })
                .collect();
            if !rows.is_empty() {
                groups.push(json!({ "title": group, "rows": rows }));
            }
        }
        let mut foods = Vec::new();
        if let Some(nutrient) = nutrient {
            let answer = nutrients::by_key(nutrient).map_or_else(
                || {
                    if nutrient == "calories" {
                        "kcal".into()
                    } else {
                        format!("{nutrient}_g")
                    }
                },
                |known| known.answer.into(),
            );
            let logged = self.get("get_food_entries", Range::day(day).args()).await;
            for food in list(&logged, "foods") {
                if let Some(value) = food[&answer].as_f64().filter(|value| *value > 0.0) {
                    foods.push((value, json!({ "id": food["entry_id"], "name": food["name"], "emoji": null, "value": number(value, 3) })));
                }
            }
            foods.sort_by(|(one, _), (other, _)| other.total_cmp(one));
        }
        Ok(
            json!({ "date": day.to_string(), "groups": groups, "foods": foods.into_iter().map(|(_, food)| food).collect::<Vec<_>>() }),
        )
    }

    async fn library(&self, args: &Value) -> Answer {
        let query = args["query"].as_str().unwrap_or_default().trim().to_owned();
        let matches = |name: &Value| {
            let name = name.as_str().unwrap_or_default().to_lowercase();
            query
                .to_lowercase()
                .split_whitespace()
                .all(|word| name.contains(word))
        };
        let row = |id: Value, food: &Value| {
            let of = |one: &str, other: &str| {
                if food[one].is_null() {
                    food[other].clone()
                } else {
                    food[one].clone()
                }
            };
            json!({
                "id": id, "name": food["name"], "emoji": null, "calories": of("calories", "kcal"), "protein": food["protein_g"],
                "carbs": food["carbs_g"], "fat": food["fat_g"], "grams": food["serving_size_g"], "serving": food["serving"],
            })
        };
        let tab = args["tab"].as_str().unwrap_or("recent");
        if tab == "favorites" {
            let saved = self.need("get_saved_foods", json!({})).await?;
            // The phone names favorites without their ids; `log_saved_food` looks the id up.
            let found = list(&saved, "favorites")
                .iter()
                .filter(|food| matches(&food["name"]));
            return Ok(found
                .map(|food| {
                    row(
                        format!("named-{}", food["name"].as_str().unwrap_or_default()).into(),
                        food,
                    )
                })
                .collect());
        }
        if !["recent", "frequent"].contains(&tab) {
            return Ok(json!([]));
        }
        if !query.is_empty() && self.diary.is_away().is_none() {
            let found = self
                .get("search_foods", json!({ "query": query, "limit": 20 }))
                .await;
            if !found.is_null() {
                return Ok(list(&found, "foods")
                    .iter()
                    .map(|food| row(food["saved_food_id"].clone(), food))
                    .collect());
            }
        }
        // The last weeks, as far as they were read. The two newest days are asked for.
        for back in 0..2 {
            let day = Range::day(today() - Days::new(back)).args();
            if back == 0 {
                self.need("get_food_entries", day).await?
            } else {
                self.get("get_food_entries", day).await
            };
        }
        let mut recent = Vec::new();
        self.diary.copy.find("get_food_entries", "", |mut answer| {
            if let Value::Array(foods) = answer["foods"].take() {
                recent.extend(foods);
            }
            None::<()>
        });
        recent.sort_by(|one, other| other["date"].as_str().cmp(&one["date"].as_str()));
        let mut times: BTreeMap<(String, String), (usize, usize, Value)> = BTreeMap::new();
        for (place, food) in recent
            .into_iter()
            .enumerate()
            .filter(|(_, food)| matches(&food["name"]))
        {
            let same = (
                food["name"].to_string().to_lowercase(),
                food["kcal"].to_string(),
            );
            times
                .entry(same)
                .and_modify(|(count, ..)| *count += 1)
                .or_insert((1, place, food));
        }
        let mut foods: Vec<_> = times.into_values().collect();
        foods.sort_by_key(|(count, place, _)| {
            if tab == "frequent" {
                (usize::MAX - count, *place)
            } else {
                (0, *place)
            }
        });
        Ok(foods
            .iter()
            .take(60)
            .map(|(_, _, food)| {
                row(
                    format!("food-{}", food["entry_id"].as_str().unwrap_or_default()).into(),
                    food,
                )
            })
            .collect())
    }

    /// One value a day, the average of that day's readings, with what waits.
    async fn readings(
        &self,
        kind: &str,
        field: &str,
        tool: &str,
        value: fn(&Value) -> Option<f64>,
        from: NaiveDate,
        to: NaiveDate,
    ) -> Vec<(NaiveDate, f64)> {
        let mut days: BTreeMap<NaiveDate, Vec<f64>> = BTreeMap::new();
        for range in halves(from, to) {
            let answer = self.get("list_entries", range.with("kind", kind)).await;
            for entry in list(&answer, "entries") {
                if let (Some(day), Some(value)) = (day_of(&entry["date"]), entry[field].as_f64()) {
                    days.entry(day).or_default().push(value);
                }
            }
        }
        for waiting in self
            .waiting()
            .iter()
            .filter(|waiting| waiting.text("name") == tool)
        {
            let args = &waiting.saved["arguments"];
            if let (Some(day), Some(value)) = (day_of(&args["date"]), value(args)) {
                days.entry(day).or_default().push(value);
            }
        }
        let average = |values: &[f64]| values.iter().sum::<f64>() / values.len() as f64;
        days.iter()
            .filter(|(day, _)| (from..=to).contains(*day))
            .map(|(day, values)| (*day, average(values)))
            .collect()
    }

    async fn progress(&self, args: &Value) -> Answer {
        let today = today();
        let to = day_of(&args["to"]).unwrap_or(today).min(today);
        let from = day_of(&args["from"]).unwrap_or(to - Days::new(29)).min(to);
        self.need("get_nutrition_totals", month(to).args()).await?;
        let (goals, nutrition) = self.nutrition_days(from, to).await;
        let insights = self.plain("get_insights").await;
        let all = self.plain("get_settings").await;
        let profile = &all["profile"];
        let [goal, ..] = food_goals(&goals);
        let maintenance = insights["energy"]["estimated_maintenance_calories"].as_f64();

        // The line needs the weeks before the first day too.
        let weights = self
            .readings("weight", "kg", "log_weight", kg, from - Days::new(42), to)
            .await;
        let shown = |points: &[(NaiveDate, f64)], field: &str| -> Vec<Value> {
            let shown = points.iter().filter(|(day, _)| *day >= from);
            shown
                .map(|(day, value)| json!({ "date": day.to_string(), field: number(*value, 2) }))
                .collect()
        };
        let in_range: Vec<f64> = weights
            .iter()
            .filter(|(day, _)| *day >= from)
            .map(|(_, kg)| *kg)
            .collect();
        let (start, latest) = (in_range.first().copied(), in_range.last().copied());
        let body_fat = self
            .readings(
                "body_fat",
                "percent",
                "log_body_fat",
                |args| args["percent"].as_f64(),
                from,
                to,
            )
            .await;

        let mut waiting: BTreeMap<NaiveDate, Sum> = BTreeMap::new();
        for (date, _, item) in self.waiting_foods() {
            waiting.entry(date).or_default().add(&item);
        }
        let mut days = Vec::new();
        let (mut finished, mut balance) = (Vec::new(), 0.0);
        let dates: HashSet<NaiveDate> = nutrition
            .keys()
            .chain(waiting.keys())
            .copied()
            .filter(|day| (from..=to).contains(day))
            .collect();
        let mut dates: Vec<NaiveDate> = dates.into_iter().collect();
        dates.sort_unstable();
        for date in dates {
            let of = |field: &str| {
                nutrition
                    .get(&date)
                    .and_then(|day| day[field].as_f64())
                    .unwrap_or(0.0)
            };
            let more = waiting.get(&date).copied().unwrap_or_default();
            let sum = [
                of("calories") + more.calories,
                of("protein_g") + more.protein,
                of("carbs_g") + more.carbs,
                of("fat_g") + more.fat,
            ];
            // Today isn't over, so the averages leave it out.
            if date != today {
                finished.push(sum);
                balance += maintenance.map_or(0.0, |maintenance| sum[0] - maintenance);
            }
            days.push(json!({ "date": date.to_string(), "eaten": number(sum[0], 0), "goal": or_null(goal, 0), "maintenance": or_null(maintenance, 0) }));
        }
        let average = |at: usize| {
            (!finished.is_empty())
                .then(|| finished.iter().map(|sum| sum[at]).sum::<f64>() / finished.len() as f64)
        };

        let mut water: BTreeMap<NaiveDate, f64> = BTreeMap::new();
        for range in halves(from, to) {
            let answer = self.get("get_water_history", range.args()).await;
            for day in list(&answer, "days") {
                if let (Some(date), Some(ml)) = (day_of(&day["date"]), day["ml"].as_f64()) {
                    water.insert(date, ml);
                }
            }
        }
        for item in self
            .waiting()
            .iter()
            .filter(|item| item.text("name") == "log_water")
        {
            let args = &item.saved["arguments"];
            if let (Some(date), Some(ml)) = (day_of(&args["date"]), ml(args)) {
                *water.entry(date).or_default() += ml;
            }
        }
        let water: Vec<Value> = water
            .iter()
            .filter(|(day, _)| (from..=to).contains(*day))
            .map(|(day, ml)| json!({ "date": day.to_string(), "ml": number(*ml, 0) }))
            .collect();

        let mut measurements: BTreeMap<&str, Vec<Value>> =
            SITES.iter().map(|(site, _)| (*site, Vec::new())).collect();
        for row in list(&self.plain("get_body_measurements").await, "measurements") {
            let Some(date) = day_of(&row["date"]).filter(|date| (from..=to).contains(date)) else {
                continue;
            };
            for (site, field) in SITES {
                if let Some(cm) = row[field].as_f64() {
                    measurements
                        .entry(site)
                        .or_default()
                        .push(json!({ "date": date.to_string(), "cm": number(cm, 1) }));
                }
            }
        }
        for item in self
            .waiting()
            .iter()
            .filter(|item| item.text("name") == "log_measurement")
        {
            let args = &item.saved["arguments"];
            let cm = args["value"].as_f64().map(|value| {
                if args["unit"] == "in" {
                    value * 2.54
                } else {
                    value
                }
            });
            let points = SITES
                .iter()
                .find(|(site, _)| args["site"] == *site)
                .and_then(|(site, _)| measurements.get_mut(site));
            if let (Some(date), Some(cm), Some(points)) = (
                day_of(&args["date"]).filter(|date| (from..=to).contains(date)),
                cm,
                points,
            ) {
                points.push(
                    json!({ "date": date.to_string(), "cm": number(cm, 1), "waiting": true }),
                );
            }
        }
        let known_balance = maintenance.filter(|_| !finished.is_empty());
        Ok(json!({
            "from": from.to_string(), "to": to.to_string(),
            "weight": {
                "points": shown(&weights, "kg"), "trend": shown(&trend(&weights), "kg"), "goalKg": profile["goal_weight_kg"],
                "startKg": or_null(start, 1), "latestKg": or_null(latest, 1),
                "changeKg": or_null(start.zip(latest).map(|(start, latest)| latest - start), 1), "perWeekKg": or_null(per_week(&weights, today), 2),
            },
            "bodyFat": { "points": shown(&body_fat, "percent"), "goal": profile["goal_body_fat_percent"] },
            "calories": { "days": days, "average": or_null(average(0), 0), "averageGoal": or_null(goal, 0) },
            "macros": { "averages": { "protein": or_null(average(1), 1), "carbs": or_null(average(2), 1), "fat": or_null(average(3), 1) } },
            "water": { "days": water, "goal": self.plain("get_app_state").await["goals"]["water_ml"] },
            "measurements": measurements,
            "energyBalance": {
                "total": or_null(known_balance.map(|_| balance), 0), "days": finished.len(), "kg": or_null(known_balance.map(|_| balance / 7700.0), 2),
            },
            "maintenance": {
                "kcal": or_null(maintenance, 0), "margin": null, "daysNeeded": null,
                "source": insights["energy"]["based_on"].as_str().map(|based_on| if based_on.contains("log") { "diary" } else { "formula" }),
            },
            "forecast": { "locked": true, "missing": [], "reason": t!("The forecast is in Fud AI on your phone, under Progress.") },
            "suddenChange": null, "streak": insights["logging_streak_days"], "recap": null,
        }))
    }

    async fn health(&self) -> Answer {
        let insights = self.need("get_insights", json!({})).await?;
        let (age, diet) = (&insights["health_age"], &insights["diet_quality"]);
        let health_age = match (age["health_age"].as_f64(), age["real_age"].as_f64()) {
            (Some(years), Some(real)) => {
                let factors = age["years_added_by"].as_object().into_iter().flatten();
                json!({
                    "years": number(years, 0), "realAge": number(real, 0), "delta": number(years - real, 1), "missing": age["not_enough_data_for"],
                    "factors": factors.map(|(name, years)| json!({ "name": name, "label": name, "years": years })).collect::<Vec<_>>(),
                })
            }
            _ => Value::Null,
        };
        let score = |period: &Value| {
            let is_known = period["score_of_100"].is_number();
            is_known.then(|| json!({ "score": period["score_of_100"], "grade": period["grade"], "days": period["days_scored"], "weakest": period["weakest_part"], "parts": [] }))
        };
        let (last_week, last_month) = (score(&diet["last_7_days"]), score(&diet["last_28_days"]));
        let is_off =
            age["turned_off_in_settings"] == true && diet["turned_off_in_settings"] == true;
        Ok(json!({
            "available": !is_off,
            "reason": is_off.then(|| t!("Health Age and Diet Quality are turned off in Fud AI on your phone.")),
            "healthAge": health_age, "dietQuality": last_week.clone().or(last_month.clone()), "dietQuality28": last_month, "trends": [],
        }))
    }

    async fn workouts(&self, day: NaiveDate) -> Answer {
        if !self.has("get_workout_history") {
            return Err(LinkError::new("workout_diary_off"));
        }
        let plans = self.need("get_workout_plans", month(day).args()).await?;
        let days = week(day);
        let mut done: BTreeMap<NaiveDate, Value> = BTreeMap::new();
        for month in months(
            days.from.min(today() - Days::new(31)),
            days.to.min(today()).max(days.from),
        ) {
            for session in list(
                &self.get("get_workout_history", month.args()).await,
                "workouts",
            ) {
                if let Some(date) = day_of(&session["date"]) {
                    done.insert(date, session.clone());
                }
            }
        }
        let ids = self
            .get("list_entries", month(day).with("kind", "workout_exercise"))
            .await;
        let mut ids: Vec<&Value> = list(&ids, "entries")
            .iter()
            .filter(|entry| day_of(&entry["date"]) == Some(day))
            .collect();
        let plan = list(&plans, "plans")
            .iter()
            .find(|plan| day_of(&plan["date"]) == Some(day));
        // The plan holds what is in the diary that day. An older session may have no plan any more.
        let exercises = plan
            .or_else(|| done.get(&day))
            .map_or(&[][..], |plan| list(plan, "exercises"));
        let mut rows: Vec<Value> = exercises
            .iter()
            .map(|exercise| {
                let known = ids
                    .iter()
                    .position(|entry| entry["name"] == exercise["name"])
                    .map(|place| ids.remove(place)["entry_id"].clone());
                exercise_row(exercise, known.unwrap_or_default())
            })
            .collect();
        for waiting in self.waiting() {
            let args = &waiting.saved["arguments"];
            if day_of(&args["date"]) != Some(day) {
                continue;
            }
            let id = format!("waiting-{}", waiting.text("key"));
            if waiting.text("name") == "log_cardio" {
                rows.push(json!({ "id": id, "name": args["activity"], "catalogId": null, "sets": [], "minutes": args["minutes"], "note": null, "waiting": true }));
            }
            for exercise in list(args, "exercises") {
                let mut row = exercise_row(exercise, id.as_str().into());
                row["minutes"] = exercise["minutes"].clone();
                row["waiting"] = true.into();
                rows.push(row);
            }
        }
        let session = done.get(&day);
        let summary = |(date, session): (&NaiveDate, &Value)| {
            let names: Vec<&Value> = list(session, "exercises")
                .iter()
                .map(|exercise| &exercise["name"])
                .collect();
            let sets: usize = list(session, "exercises")
                .iter()
                .map(|exercise| list(exercise, "sets").len())
                .sum();
            json!({ "date": date.to_string(), "exercises": names, "sets": sets, "minutes": minutes(&session["duration_seconds"]), "calories": session["calories_burned"] })
        };
        let later = list(&plans, "plans")
            .iter()
            .filter(|plan| day_of(&plan["date"]).is_some_and(|date| date > today()));
        let later: Vec<Value> = later
            .map(|plan| json!({ "date": plan["date"], "exercises": list(plan, "exercises").iter().map(|exercise| &exercise["name"]).collect::<Vec<_>>() }))
            .collect();
        let stats = self.get("get_training_summary", days.args()).await;
        Ok(json!({
            "date": day.to_string(),
            "week": days.from.iter_days().take(7).map(|date| json!({ "date": date.to_string(), "weekday": weekday(date), "day": date.day(), "logged": done.contains_key(&date) })).collect::<Vec<_>>(),
            "session": { "exercises": rows, "calories": session.map(|session| &session["calories_burned"]), "minutes": session.map(|session| minutes(&session["duration_seconds"])) },
            "plans": later, "history": done.iter().rev().map(summary).collect::<Vec<_>>(),
            "stats": { "sessions": stats["sessions"], "sets": stats["sets"], "reps": stats["reps"], "calories": stats["calories_burned"], "minutes": stats["minutes"] },
        }))
    }

    async fn exercises(&self, args: &Value) -> Answer {
        let text = |field: &str| {
            args[field]
                .as_str()
                .map(str::trim)
                .filter(|text| !text.is_empty())
        };
        let (muscle, equipment) = (text("muscle"), text("equipment"));
        // The phone always wants words. A muscle or kind of equipment finds its exercises too.
        let Some(query) = text("query").or(muscle).or(equipment) else {
            return Ok(
                json!({ "total": null, "items": [], "note": t!("Type a name to search your phone's exercise library.") }),
            );
        };
        if args["offset"].as_u64().unwrap_or(0) > 0 {
            return Ok(json!({ "total": null, "items": [] }));
        }
        let mut asked = json!({ "query": query, "limit": 20 });
        for (field, value) in [("muscle", muscle), ("equipment", equipment)] {
            if let Some(value) = value {
                asked[field] = value.into();
            }
        }
        let found = self.need("search_exercise_library", asked).await?;
        let items = list(&found, "exercises").iter().map(|exercise| {
            json!({
                "id": exercise["catalog_id"], "name": exercise["name"], "muscles": exercise["primary_muscles"], "equipment": exercise["equipment"],
                "level": null, "category": exercise["category"], "custom": exercise["is_custom"],
            })
        });
        // More than 20 can't be asked for.
        Ok(
            json!({ "total": found["total_matches"], "items": items.collect::<Vec<_>>(), "isPartial": found["total_matches"].as_u64() > Some(20) }),
        )
    }

    async fn exercise(&self, args: &Value) -> Answer {
        let id = args["id"].as_str().unwrap_or_default();
        let words = id.replace(['_', '-'], " ");
        let found = self
            .need(
                "search_exercise_library",
                json!({ "query": words, "limit": 20 }),
            )
            .await?;
        let details = list(&found, "exercises")
            .iter()
            .find(|exercise| exercise["catalog_id"] == id)
            .cloned()
            .unwrap_or_default();
        let name = details["name"]
            .as_str()
            .or(args["name"].as_str())
            .unwrap_or(&words)
            .to_owned();
        let history = self
            .get(
                "get_exercise_lift_history",
                json!({ "exercise": name, "catalog_id": id }),
            )
            .await;
        let sessions = list(&history, "sessions").iter().map(|session| {
            let sets = list(session, "sets")
                .iter()
                .map(|set| json!({ "reps": set["reps"], "weightKg": set["weight_kg"] }));
            json!({ "date": session["date"], "sets": sets.collect::<Vec<_>>() })
        });
        Ok(json!({
            "id": id, "name": name, "muscles": details["primary_muscles"], "secondaryMuscles": details["secondary_muscles"],
            "equipment": details["equipment"], "category": details["category"], "level": null, "instructions": null, "photos": null,
            "history": sessions.collect::<Vec<_>>(), "best": { "weightKg": history["best_load_kg"] },
        }))
    }

    async fn fasting(&self) -> Answer {
        let app = self.need("get_app_state", json!({})).await?;
        let mut entries = Vec::new();
        for range in halves(today() - Days::new(180), today()).into_iter().rev() {
            entries.extend(
                list(
                    &self.get("list_entries", range.with("kind", "fast")).await,
                    "entries",
                )
                .iter()
                .cloned(),
            );
        }
        let fast = &app["fasting"];
        let is_running = fast["active"] == true;
        let ended = entries.iter().filter(|fast| fast["running"] != true).map(|fast| {
            let started = day_of(&fast["date"]).and_then(|day| at(day, fast["time"].as_str()?));
            let minutes = fast["hours"].as_f64().map(|hours| (hours * 60.0).round());
            let end = started.zip(minutes).map(|(start, minutes)| (start + chrono::Duration::minutes(minutes as i64)).to_rfc3339());
            let reached = fast["hours"].as_f64().zip(fast["goal_hours"].as_f64()).map(|(hours, goal)| hours >= goal);
            json!({
                "id": fast["entry_id"], "startedAt": started.map(|at| at.to_rfc3339()), "endedAt": end, "minutes": or_null(minutes, 0),
                "goalHours": fast["goal_hours"], "reached": reached,
            })
        });
        let active = json!({
            "id": entries.iter().find(|fast| fast["running"] == true).map(|fast| &fast["entry_id"]), "startedAt": fast["started_at"], "goalHours": fast["goal_hours"],
            "elapsedMinutes": minutes_since(&fast["started_at"]),
        });
        Ok(
            json!({ "enabled": fast["tracking"], "active": is_running.then_some(active), "history": ended.collect::<Vec<_>>() }),
        )
    }

    async fn settings(&self) -> Answer {
        let all = self.need("get_settings", json!({})).await?;
        let values = &all["settings"];
        let choice = |key: &str, label: String, choices: &[(&str, String)]| {
            let choices: Vec<Value> = choices
                .iter()
                .map(|(value, label)| json!({ "value": value, "label": label }))
                .collect();
            json!({ "key": key, "label": label, "type": "choice", "value": values[key], "choices": choices })
        };
        let toggle = |key: &str, label: String| json!({ "key": key, "label": label, "type": "toggle", "value": values[key] });
        let amount = |key: &str, label: String, unit: &str, min: i64, max: i64| json!({ "key": key, "label": label, "type": "number", "value": values[key], "unit": unit, "min": min, "max": max });
        let colors: Vec<(&str, String)> = list(&all, "theme_colors")
            .iter()
            .filter_map(Value::as_str)
            .map(|color| (color, crate::tools::titled(&spaced(color))))
            .collect();
        let groups = json!([
            { "title": t!("App"), "items": [
                choice("appearance", t!("Appearance"), &[("system", t!("System")), ("light", t!("Light")), ("dark", t!("Dark"))]),
                choice("theme_color", t!("Theme Color"), &colors),
            ] },
            { "title": t!("Units"), "items": [
                choice("units", t!("Units"), &[("metric", t!("Metric")), ("imperial", t!("Imperial"))]),
                choice("energy_unit", t!("Energy Unit"), &[("kcal", t!("Calories")), ("kj", t!("Kilojoules"))]),
            ] },
            { "title": t!("Tracking"), "items": [
                toggle("water_tracking", t!("Water Tracking")), amount("water_goal_ml", t!("Daily Water Goal"), "ml", 250, 10_000),
                toggle("fasting_tracking", t!("Fasting Tracking")),
            ] },
            { "title": t!("Goals"), "items": [
                amount("calorie_goal", t!("Calories"), "kcal", 800, 10_000), amount("protein_goal_g", t!("Protein"), "g", 0, 1000),
                amount("carbs_goal_g", t!("Carbs"), "g", 0, 1000), amount("fat_goal_g", t!("Fat"), "g", 0, 1000),
            ] },
        ]);
        Ok(
            json!({ "groups": groups, "asksOnPhone": true, "note": t!("Changes are made on your phone, which asks first. Its other settings are in Fud AI there.") }),
        )
    }

    async fn goals(&self) -> Answer {
        let all = self.need("get_settings", json!({})).await?;
        let goals = self
            .get("get_nutrition_totals", month(today()).args())
            .await["current_goals"]
            .clone();
        let settings = &all["settings"];
        let of = |key: &str| settings[key].clone();
        let profile = &all["profile"];
        let nutrients = nutrients::ALL.iter().map(|nutrient| {
            let (amount, kind) = nutrient_amount(&goals, nutrient.answer);
            json!({ "key": nutrient.key, "label": nutrient.label, "unit": nutrient.unit, "group": nutrient.group, "goal": amount, "kind": kind })
        });
        Ok(json!({
            "profile": {
                "name": profile["name"], "sex": profile["sex"], "birthday": profile["birthday"], "heightCm": profile["height_cm"],
                "weightKg": profile["weight_kg"], "goal": profile["goal"], "goalWeightKg": profile["goal_weight_kg"],
                "weeklyChangeKg": profile["weekly_change_kg"], "activity": profile["activity_level"], "goalBodyFat": profile["goal_body_fat_percent"],
            },
            "formula": null, "custom": null, "pinned": null, "adaptive": all["adaptive_goals"],
            "current": { "calories": of("calorie_goal"), "protein": of("protein_goal_g"), "carbs": of("carbs_goal_g"), "fat": of("fat_goal_g"), "water": of("water_goal_ml") },
            "nutrients": nutrients.collect::<Vec<_>>(), "asksOnPhone": true,
        }))
    }
}

const SITES: [(&str, &str); 8] = [
    ("neck", "neck_cm"),
    ("waist", "waist_cm"),
    ("hips", "hips_cm"),
    ("chest", "chest_cm"),
    ("upperArm", "upper_arm_cm"),
    ("thigh", "thigh_cm"),
    ("calf", "calf_cm"),
    ("wrist", "wrist_cm"),
];

/// What isn't a nutrient in a food the phone sends.
const BASICS: [&str; 5] = ["kcal", "protein_g", "carbs_g", "fat_g", "serving_size_g"];

trait Pipe: Sized {
    fn pipe<T>(self, then: impl FnOnce(Self) -> T) -> T {
        then(self)
    }
}

impl Pipe for Value {}

fn missing(message: &str) -> LinkError {
    LinkError::because("not_found", message)
}

fn minutes(seconds: &Value) -> Value {
    or_null(seconds.as_f64().map(|seconds| seconds / 60.0), 0)
}

fn minutes_since(start: &Value) -> Option<i64> {
    let start = chrono::DateTime::parse_from_rfc3339(start.as_str()?).ok()?;
    Some((chrono::Utc::now() - start.to_utc()).num_minutes().max(0))
}

fn same_tenth(one: &Value, other: &Value) -> bool {
    one.as_f64()
        .zip(other.as_f64())
        .is_some_and(|(one, other)| (one - other).abs() < 0.0501)
}

/// "babyPink" → "baby Pink"
fn spaced(name: &str) -> String {
    name.chars()
        .flat_map(|letter| {
            letter
                .is_uppercase()
                .then_some(' ')
                .into_iter()
                .chain([letter])
        })
        .collect()
}

/// A food of `get_food_entries` or `get_saved_foods` as an item. `fiber` is taken off again.
fn food_item(food: &Value) -> Value {
    let calories = if food["kcal"].is_null() {
        &food["calories"]
    } else {
        &food["kcal"]
    };
    let amount = |key: &str| or_null(food[key].as_f64(), 1);
    item(json!({
        "id": food["entry_id"], "name": food["name"], "calories": calories, "protein": amount("protein_g"), "carbs": amount("carbs_g"),
        "fat": amount("fat_g"), "grams": amount("serving_size_g"), "serving": food["serving"], "hasPhoto": food["has_photo"], "fiber": food["fiber_g"],
    }))
}

fn nutrient_row(nutrient: &nutrients::Nutrient, value: Value) -> Value {
    json!({ "key": nutrient.key, "label": nutrient.label, "unit": nutrient.unit, "value": value, "estimated": null, "group": nutrient.group })
}

fn food_details(item: &Value, day: NaiveDate, meal: &str, nutrients: Vec<Value>) -> Value {
    let grams = &item["grams"];
    json!({
        "id": item["id"], "name": item["name"], "brand": null, "emoji": item["emoji"], "photo": null, "meal": meal, "date": day.to_string(),
        "at": item["at"], "time": item["time"], "grams": grams,
        "serving": (!grams.is_null()).then(|| json!({ "amount": grams, "unit": "g", "options": [{ "unit": "g", "grams": 1 }] })),
        "calories": item["calories"], "protein": item["protein"], "carbs": item["carbs"], "fat": item["fat"], "nutrients": nutrients,
        "ingredients": null, "note": null, "source": null, "allergens": null, "favorite": item["favorite"], "waiting": item["waiting"] == true,
    })
}

fn exercise_row(exercise: &Value, id: Value) -> Value {
    let sets = list(exercise, "sets").iter().map(|set| {
        let weight = set["weight"].as_f64().or_else(|| set["weight"].as_str().and_then(|weight| weight.replace(',', ".").parse().ok()));
        let is_pounds = set["weight_unit"].as_str().or(exercise["unit"].as_str()).is_some_and(|unit| unit.starts_with("lb"));
        let kilograms = set["weight_kg"].as_f64().or(weight.map(|weight| if is_pounds { weight / 2.204_62 } else { weight }));
        json!({ "id": null, "reps": set["reps"], "weightKg": or_null(kilograms, 2), "effort": set["rpe"], "done": set["reps"].as_f64().is_some_and(|reps| reps > 0.0) })
    });
    json!({
        "id": id, "name": exercise["name"], "catalogId": exercise["catalog_id"], "sets": sets.collect::<Vec<_>>(),
        "minutes": minutes(&exercise["duration_seconds"]), "note": null,
    })
}

/// The app's theme colors.
fn theme(color: &str) -> (&'static str, &'static str) {
    match color {
        "red" => ("#FF3B30", "#FF6961"),
        "orange" => ("#FF9500", "#FFB340"),
        "green" => ("#34C759", "#62D46F"),
        "mint" => ("#00C7BE", "#66D4CF"),
        "teal" => ("#30B0C7", "#64D2FF"),
        "blue" => ("#0A84FF", "#5EAEFF"),
        "purple" => ("#AF52DE", "#BF5AF2"),
        "yellow" => ("#FFCC00", "#FFD60A"),
        "coral" => ("#FF7F50", "#FFA382"),
        "roseGold" => ("#C9807C", "#E8B4B0"),
        "mochaBrown" => ("#A2845E", "#C9A57E"),
        "indigo" => ("#5856D6", "#7D7AFF"),
        "lavender" => ("#B57EDC", "#D0A9F5"),
        "skyCyan" => ("#32ADE6", "#70CFFF"),
        "graphite" => ("#8E8E93", "#B8B8BE"),
        "babyPink" => ("#FF8FAB", "#FFB3C6"),
        "lime" => ("#A0D911", "#C3E956"),
        _ => ("#FF375F", "#FF6B8A"),
    }
}

impl PhoneDiary {
    /// The name of the phone, for messages.
    pub fn phone_name(&self) -> String {
        name_of(&self.saved_phone()).to_owned()
    }
}
