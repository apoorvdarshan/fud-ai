//! The computer's own actions, done with the phone's 43 as far as those go.
use std::path::PathBuf;

use fud_types::{Value, fail, json, ok, t};

use crate::{
    copy::{Copy, day as day_of},
    files::{read_json, write_privately},
    later::Item,
    nutrients,
    phone_diary::PhoneDiary,
    views::list,
};

/// What `undo` takes back.
#[derive(Clone, Debug)]
pub enum Undo {
    Foods(Vec<String>),
    Waiting(String),
}

pub fn unsupported() -> Value {
    fail(
        "unsupported",
        t!("Your phone's diary can't do this from the computer. Do it in Fud AI on your phone."),
    )
}

fn as_text(value: &Value) -> String {
    value
        .as_str()
        .map_or_else(|| value.to_string(), String::from)
}

/// The first of these that is given.
fn one_of<'a>(args: &'a Value, keys: &[&str]) -> &'a Value {
    keys.iter()
        .map(|key| &args[*key])
        .find(|value| !value.is_null())
        .unwrap_or(&Value::Null)
}

fn copy_when_given(from: &Value, to: &mut Value, keys: &[&str]) {
    for key in keys {
        if !from[*key].is_null() {
            to[*key] = from[*key].clone();
        }
    }
}

pub async fn act(diary: &PhoneDiary, name: &str, args: Value) -> Value {
    match name {
        // The phone has the profile already.
        "onboard" => ok(json!({})),
        "log_foods" | "plan_food" => log_foods(diary, &args).await,
        "edit_food" => edit_food(diary, &args).await,
        "move_food" => {
            let mut change = json!({ "entry_id": one_of(&args, &["id", "entry_id"]) });
            copy_when_given(&args, &mut change, &["date", "meal", "time"]);
            diary.run("update_food_entry", change).await
        }
        "copy_foods" => {
            let mut last = fail("invalid_arguments", t!("Choose what to copy."));
            for id in list(&args, "ids") {
                let mut again = json!({ "saved_food_id": format!("food-{}", as_text(id)) });
                copy_when_given(&args, &mut again, &["date", "meal", "time"]);
                last = diary.run("log_saved_food", again).await;
                if last["ok"] == false {
                    break;
                }
            }
            last
        }
        "edit_entry" => edit_entry(diary, &args).await,
        "set" => set(diary, &as_text(&args["key"]), &args["value"]).await,
        "set_goals" => set_goals(diary, &args).await,
        "undo" => undo(diary).await,
        "coach_save" => coach_save(diary, &args),
        "coach_delete" => coach_delete(diary, &args),
        "export" | "import" | "backup" | "restore" | "erase_all" => fail(
            "unsupported",
            t!(
                "Your phone keeps this diary. Export, import or delete it in Fud AI on your phone, under Settings → Data."
            ),
        ),
        _ => unsupported(),
    }
}

/// A food of the contract as `log_meal` takes it.
pub fn for_phone(food: &Value) -> Value {
    let amount = |key: &str| food[key].as_f64().unwrap_or(0.0);
    let mut meal = json!({
        "name": food["name"], "calories": amount("calories").round(), "protein_g": amount("protein"),
        "carbs_g": amount("carbs"), "fat_g": amount("fat"),
    });
    if let Some(grams) = food["grams"].as_f64().filter(|grams| *grams > 0.0) {
        meal["grams"] = grams.into();
    }
    if food["emoji"]
        .as_str()
        .is_some_and(|emoji| !emoji.is_empty())
    {
        meal["emoji"] = food["emoji"].clone();
    }
    let known = known_nutrients(food);
    if known.as_object().is_some_and(|known| !known.is_empty()) {
        meal["nutrients"] = known;
    }
    meal
}

/// `{key: value}` of a food from an AI, or the rows of a `food` view. Only those the phone takes.
fn known_nutrients(food: &Value) -> Value {
    let rows = list(food, "nutrients")
        .iter()
        .map(|row| (row["key"].as_str().unwrap_or_default(), &row["value"]));
    let pairs = food["nutrients"]
        .as_object()
        .into_iter()
        .flatten()
        .map(|(key, value)| (key.as_str(), value));
    let known = rows
        .chain(pairs)
        .filter(|(key, value)| value.is_number() && nutrients::by_key(key).is_some());
    Value::Object(
        known
            .map(|(key, value)| (key.to_owned(), value.clone()))
            .collect(),
    )
}

async fn log_foods(diary: &PhoneDiary, args: &Value) -> Value {
    let foods: Vec<Value> = if args["food"].is_object() {
        vec![args["food"].clone()]
    } else {
        list(args, "foods").to_vec()
    };
    let mut meal = json!({ "foods": foods.iter().map(for_phone).collect::<Vec<_>>() });
    copy_when_given(args, &mut meal, &["meal", "date", "time"]);
    if let Some(at) = args["at"]
        .as_str()
        .and_then(|at| chrono::DateTime::parse_from_rfc3339(at).ok())
    {
        let at = at.with_timezone(&chrono::Local);
        for (key, text) in [
            ("date", at.format("%Y-%m-%d")),
            ("time", at.format("%H:%M")),
        ] {
            if meal[key].is_null() {
                meal[key] = text.to_string().into();
            }
        }
    }
    diary.run("log_meal", meal).await
}

/// Sends only what changed. Without a time or brand on the phone's side, those aren't compared.
async fn edit_food(diary: &PhoneDiary, args: &Value) -> Value {
    let id = one_of(args, &["id", "entry_id"]).clone();
    let old = crate::views::view(diary, "food", &json!({ "id": id, "date": args["was_on"] })).await;
    if old["ok"] == false {
        return old;
    }
    if old["waiting"] == true {
        return still_waiting();
    }
    let mut change = json!({ "entry_id": id });
    let mut times = 1.0;
    if let (Some(new), Some(old)) = (args["grams"].as_f64(), old["grams"].as_f64())
        && old > 0.0
        && (new / old - 1.0).abs() > 0.001
    {
        times = new / old;
        change["servings"] = times.into();
    }
    let differs = |new: &Value, old: &Value, slack: f64| {
        new.as_f64()
            .is_some_and(|new| (new - old.as_f64().unwrap_or(0.0) * times).abs() > slack)
    };
    for (key, name, slack) in [
        ("calories", "calories", 1.0),
        ("protein", "protein_g", 0.11),
        ("carbs", "carbs_g", 0.11),
        ("fat", "fat_g", 0.11),
    ] {
        if differs(&args[key], &old[key], slack) {
            change[name] = args[key].clone();
        }
    }
    let (new_ones, old_ones) = (known_nutrients(args), known_nutrients(&old));
    for (key, value) in new_ones.as_object().into_iter().flatten() {
        if differs(
            value,
            &old_ones[key],
            0.011 * value.as_f64().unwrap_or(0.0).max(1.0),
        ) {
            change["nutrients"][key] = value.clone();
        }
    }
    for key in ["name", "meal", "date", "time"] {
        if !args[key].is_null() && args[key] != old[key] {
            change[key] = args[key].clone();
        }
    }
    let left_out: Vec<&str> = ["brand", "note"]
        .into_iter()
        .filter(|key| args[*key].as_str().is_some_and(|text| !text.is_empty()))
        .collect();
    if change.as_object().is_some_and(|change| change.len() == 1) {
        return if left_out.is_empty() {
            ok(json!({}))
        } else {
            fail(
                "unsupported",
                t!("Brands and notes can only be changed in Fud AI on your phone."),
            )
        };
    }
    let mut answer = diary.run("update_food_entry", change).await;
    if !left_out.is_empty() && answer["ok"] != false {
        answer["notSaved"] = json!(left_out);
    }
    answer
}

pub fn still_waiting() -> Value {
    fail(
        "waiting",
        t!(
            "This waits for your phone. Change it once it has been added, or delete it and log it again."
        ),
    )
}

/// The phone can only add and delete these. It asks before deleting, so that comes first: saying
/// no there changes nothing.
async fn edit_entry(diary: &PhoneDiary, args: &Value) -> Value {
    let id = one_of(args, &["entry_id", "id"]).clone();
    let kind = args["kind"].as_str().unwrap_or_default();
    let mut new = match kind {
        "weight" => json!({ "value": args["value"], "unit": "kg" }),
        "body_fat" => json!({ "percent": args["value"] }),
        "water" => json!({ "amount": args["value"], "unit": "ml" }),
        // One entry can hold several places, so deleting it could lose the others.
        _ => return unsupported(),
    };
    if !args["value"].is_number() {
        return fail("invalid_arguments", t!("Write a number."));
    }
    copy_when_given(args, &mut new, &["date"]);
    let deleted = diary
        .run("delete_entry", json!({ "kind": kind, "entry_id": id }))
        .await;
    if deleted["ok"] == false {
        return deleted;
    }
    let saved = diary.run(&format!("log_{kind}"), new).await;
    if saved["ok"] == false {
        let reason = saved["message"].as_str().unwrap_or_default();
        return fail(
            "half_done",
            t!("The old entry was deleted, but the new one wasn't saved. Log it again. {reason}"),
        );
    }
    saved
}

const SETTINGS: [&str; 11] = [
    "calorie_goal",
    "protein_goal_g",
    "carbs_goal_g",
    "fat_goal_g",
    "water_goal_ml",
    "water_tracking",
    "fasting_tracking",
    "units",
    "energy_unit",
    "theme_color",
    "appearance",
];
const PROFILE: [(&str, &str); 9] = [
    ("name", "name"),
    ("goal", "goal"),
    ("goalWeightKg", "goal_weight_kg"),
    ("weeklyChangeKg", "weekly_change_kg"),
    ("activity", "activity_level"),
    ("heightCm", "height_cm"),
    ("birthday", "birthday"),
    ("sex", "sex"),
    ("goalBodyFat", "goal_body_fat_percent"),
];
const GOALS: [(&str, &str); 5] = [
    ("calories", "calorie_goal"),
    ("protein", "protein_goal_g"),
    ("carbs", "carbs_goal_g"),
    ("fat", "fat_goal_g"),
    ("water", "water_goal_ml"),
];

async fn set(diary: &PhoneDiary, key: &str, value: &Value) -> Value {
    if SETTINGS.contains(&key) {
        return diary
            .run(
                "update_setting",
                json!({ "key": key, "value": as_text(value) }),
            )
            .await;
    }
    match PROFILE
        .iter()
        .find(|(ours, theirs)| [*ours, *theirs].contains(&key))
    {
        Some((_, field)) => {
            diary
                .run(
                    "update_profile",
                    json!({ "field": field, "value": as_text(value) }),
                )
                .await
        }
        None => fail(
            "unsupported",
            t!("This setting can only be changed in Fud AI on your phone."),
        ),
    }
}

/// Each change is asked for on the phone, so only those that differ are sent.
async fn set_goals(diary: &PhoneDiary, args: &Value) -> Value {
    let now = crate::views::view(diary, "goals", &json!({})).await;
    let mut last = ok(json!({}));
    for (names, now) in [
        (&PROFILE[..], &now["profile"]),
        (&GOALS[..], &now["current"]),
    ] {
        for (ours, theirs) in names {
            let wanted = [
                &args[*ours],
                &args[*theirs],
                &args["profile"][*ours],
                &args["goals"][*ours],
            ];
            let Some(wanted) = wanted.into_iter().find(|value| !value.is_null()) else {
                continue;
            };
            let is_same = wanted == &now[*ours]
                || wanted
                    .as_f64()
                    .zip(now[*ours].as_f64())
                    .is_some_and(|(one, other)| (one - other).abs() < 1e-6);
            if !is_same {
                last = set(diary, theirs, wanted).await;
                if last["ok"] == false {
                    return last;
                }
            }
        }
    }
    last
}

async fn undo(diary: &PhoneDiary) -> Value {
    let undo = diary.last.lock().unwrap().take();
    match undo {
        Some(Undo::Waiting(key)) => match diary
            .link
            .later
            .waiting_for(&diary.phone)
            .iter()
            .find(|item| item.text("key") == key)
        {
            Some(item) => {
                diary.link.later.remove(item);
                diary.changed();
                ok(json!({}))
            }
            None => fail(
                "not_found",
                t!("This has been added to your diary. Delete it there."),
            ),
        },
        Some(Undo::Foods(ids)) => {
            let mut last = ok(json!({}));
            for id in ids {
                last = diary
                    .run("delete_food_entry", json!({ "entry_id": id }))
                    .await;
                if last["ok"] == false {
                    break;
                }
            }
            last
        }
        None => fail(
            "nothing_to_undo",
            t!("This can't be undone from the computer. Change it in Fud AI on your phone."),
        ),
    }
}

/// `waiting-<key>` or `waiting-<key>-<number of the food>`.
fn waiting_item(diary: &PhoneDiary, id: &str) -> Option<(Item, Option<usize>)> {
    let rest = id.strip_prefix("waiting-")?;
    let items = diary.link.later.waiting_for(&diary.phone);
    items.into_iter().find_map(|item| {
        let number = rest.strip_prefix(item.text("key"))?;
        let number = number
            .strip_prefix('-')
            .and_then(|number| number.parse().ok());
        Some((item, number))
    })
}

/// Deletes something that never reached the phone.
pub fn delete_waiting(diary: &PhoneDiary, id: &str) -> Value {
    let Some((item, number)) = waiting_item(diary, id) else {
        return fail(
            "not_found",
            t!("This has been added to your diary. Delete it there."),
        );
    };
    let mut saved = item.saved.clone();
    match (saved["arguments"]["foods"].as_array_mut(), number) {
        (Some(foods), Some(number)) if foods.len() > 1 && number < foods.len() => {
            foods.remove(number);
            diary.link.later.replace(&item, &saved);
        }
        _ => diary.link.later.remove(&item),
    }
    diary.changed();
    ok(json!({ "deleted_entry_id": id }))
}

// The conversations with the person's own AI stay on this computer, next to the phone's copy.

fn coach_file(diary: &PhoneDiary) -> PathBuf {
    Copy::coach_file(&diary.folder, &diary.phone)
}

pub fn coach(diary: &PhoneDiary, args: &Value) -> Value {
    let saved = read_json(&coach_file(diary));
    let mut threads = list(&saved, "threads").to_vec();
    threads.sort_by(|one, other| other["at"].as_str().cmp(&one["at"].as_str()));
    let messages = threads
        .iter()
        .find(|thread| thread["id"] == args["thread"])
        .map(|thread| thread["messages"].clone());
    for thread in &mut threads {
        if let Some(thread) = thread.as_object_mut() {
            thread.shift_remove("messages");
        }
    }
    json!({ "threads": threads, "messages": messages.unwrap_or_else(|| json!([])) })
}

fn change_threads(diary: &PhoneDiary, change: impl FnOnce(&mut Vec<Value>)) -> Value {
    let file = coach_file(diary);
    let mut threads = list(&read_json(&file), "threads").to_vec();
    change(&mut threads);
    match write_privately(&file, &json!({ "threads": threads }).to_string()) {
        Ok(()) => {
            diary.changed();
            ok(json!({}))
        }
        Err(error) => fail(
            "no_folder",
            t!("The conversation couldn't be saved: {error}"),
        ),
    }
}

fn coach_save(diary: &PhoneDiary, args: &Value) -> Value {
    let mut thread = args["thread"].clone();
    if !thread.is_object() || thread["id"].is_null() {
        return fail("invalid_arguments", t!("The conversation has no id."));
    }
    thread["messages"] = args["messages"].clone();
    change_threads(diary, |threads| {
        threads.retain(|known| known["id"] != thread["id"]);
        threads.push(thread);
    })
}

fn coach_delete(diary: &PhoneDiary, args: &Value) -> Value {
    let id = if args["thread"].is_object() {
        &args["thread"]["id"]
    } else {
        &args["thread"]
    };
    change_threads(diary, |threads| {
        threads.retain(|thread| &thread["id"] != id)
    })
}

impl PhoneDiary {
    /// Actions whose ids only mean something here.
    pub(crate) async fn intercept(&self, name: &str, args: &Value) -> Option<Value> {
        let id = one_of(args, &["entry_id", "saved_food_id"]).as_str()?;
        if id.starts_with("waiting-") {
            return Some(if ["delete_food_entry", "delete_entry"].contains(&name) {
                delete_waiting(self, id)
            } else {
                still_waiting()
            });
        }
        let named = id
            .strip_prefix("named-")
            .filter(|_| name == "log_saved_food")?;
        let found = self
            .link
            .call_quickly("search_foods", json!({ "query": named, "limit": 20 }))
            .await
            .unwrap_or_default();
        let found = list(&found, "foods")
            .iter()
            .find(|food| food["name"] == named)
            .map(|food| food["saved_food_id"].clone());
        if let Some(found) = found {
            let mut args = args.clone();
            args["saved_food_id"] = found;
            return Some(self.send(name, args).await);
        }
        // Without the phone its numbers are still known.
        let (saved, _) = self
            .copy
            .get(&crate::copy::key("get_saved_foods", &json!({})))?;
        let favorite = list(&saved.value, "favorites")
            .iter()
            .find(|food| food["name"] == named)?;
        let times = args["servings"].as_f64().unwrap_or(1.0);
        let amount = |key: &str| json!(favorite[key].as_f64().unwrap_or(0.0) * times);
        let food = json!({ "name": named, "calories": amount("calories"), "protein_g": amount("protein_g"), "carbs_g": amount("carbs_g"), "fat_g": amount("fat_g") });
        let mut meal = json!({ "foods": [food] });
        copy_when_given(args, &mut meal, &["meal", "date", "time"]);
        Some(self.send("log_meal", meal).await)
    }

    /// Remembers how to take back what was just logged.
    pub(crate) fn remember(&self, name: &str, answer: &Value) {
        let undo = if answer["saved_for_later"] == true {
            self.link
                .later
                .waiting_for(&self.phone)
                .last()
                .map(|item| Undo::Waiting(item.text("key").into()))
        } else if ["log_meal", "log_saved_food"].contains(&name) {
            let ids: Vec<String> = list(answer, "entry_ids")
                .iter()
                .filter_map(Value::as_str)
                .map(String::from)
                .collect();
            (!ids.is_empty()).then_some(Undo::Foods(ids))
        } else {
            None
        };
        *self.last.lock().unwrap() = undo;
    }
}

/// Whether a day lies in what the phone takes for new entries other than food.
pub fn is_past_or_today(date: &Value) -> bool {
    day_of(date).is_some_and(|day| day <= crate::phone_diary::today())
}
