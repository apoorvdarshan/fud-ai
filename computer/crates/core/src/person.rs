//! The person: profile, goals and settings.
use chrono::NaiveDate;
use fud_types::{Value, json, ok, t};

use crate::{
    days::{self, Now},
    diary::{invalid, unsupported},
    food::Answer,
    goals::{ACTIVITIES, Macro},
    model::Profile,
    nutrients,
    parse::{self, num, tenth},
    settings::{self, THEMES},
    store::{Data, Stop, Tx},
};

pub const NOTE: &str = "Calorie and macro goals update when the user taps Recalculate in Settings, or by themselves when Adaptive Goals is on.";

const FIELDS: [&str; 9] = [
    "name",
    "goal",
    "goal_weight_kg",
    "weekly_change_kg",
    "activity_level",
    "height_cm",
    "birthday",
    "sex",
    "goal_body_fat_percent",
];

fn macro_of(key: &str) -> Option<Macro> {
    match key {
        "protein_goal_g" => Some(Macro::Protein),
        "carbs_goal_g" => Some(Macro::Carbs),
        "fat_goal_g" => Some(Macro::Fat),
        _ => None,
    }
}

fn units(data: &Data) -> &'static str {
    match (data.word("height_unit").as_str(), data.metric()) {
        ("cm", true) => "metric",
        ("ftin", false) => "imperial",
        _ => "mixed",
    }
}

pub fn app_state(data: &Data, now: &Now) -> Value {
    let today = now.date_naive();
    let profile = data.profile();
    let mut goals = json!({
        "calories": profile.calories(today), "protein_g": profile.grams(Macro::Protein, today),
        "carbs_g": profile.grams(Macro::Carbs, today), "fat_g": profile.grams(Macro::Fat, today),
    });
    let water = data.on("water_tracking");
    if water {
        goals["water_ml"] = data.int("water_goal_ml").into();
    }
    let mut fasting = json!({ "tracking": data.on("fasting_tracking"), "active": false });
    if let Some(fast) = data.active_fast() {
        fasting["active"] = true.into();
        fasting["started_at"] = days::iso_time(fast.start).into();
        fasting["goal_hours"] = num(fast.goal as f64 / 60.0);
        fasting["elapsed_minutes"] = fast.minutes(now.timestamp_millis()).into();
    }
    ok(json!({
        "screen": null, "diary": "computer", "diary_date": days::iso(today), "today": days::iso(today),
        "time": now.format("%H:%M").to_string(), "units": units(data), "weight_unit": data.word("weight_unit"),
        "water_unit": if data.word("water_unit") == "oz" { "fl oz" } else { "ml" },
        "today_totals": data.totals_answer(today, now), "goals": goals, "water_tracking": water, "fasting": fasting,
        "workout_diary": data.on("workout_diary"), "workout_diary_date": days::iso(today),
    }))
}

pub fn profile_answer(profile: &Profile) -> Value {
    let mut person = json!({
        "goal": profile.goal, "activity_level": profile.activity, "height_cm": num(tenth(profile.height_cm)),
        "weight_kg": num(tenth(profile.weight_kg)), "birthday": profile.birthday, "sex": profile.sex,
    });
    let mut put = |key: &str, value: Option<Value>| {
        if let Some(value) = value {
            person[key] = value;
        }
    };
    put("name", profile.name.clone().map(Value::from));
    put(
        "goal_weight_kg",
        profile.goal_weight_kg.map(|kg| num(tenth(kg))),
    );
    put("weekly_change_kg", profile.weekly_change_kg.map(num));
    put(
        "goal_body_fat_percent",
        profile
            .goal_body_fat
            .map(|fraction| num(tenth(fraction * 100.0))),
    );
    person
}

pub fn get_settings(data: &Data, now: &Now) -> Value {
    let today = now.date_naive();
    let profile = data.profile();
    ok(json!({
        "settings": {
            "theme_color": data.word("theme_color"), "appearance": data.word("appearance"), "units": units(data),
            "calorie_goal": profile.calories(today), "protein_goal_g": profile.grams(Macro::Protein, today),
            "carbs_goal_g": profile.grams(Macro::Carbs, today), "fat_goal_g": profile.grams(Macro::Fat, today),
            "water_goal_ml": data.int("water_goal_ml"), "water_tracking": data.on("water_tracking"),
            "fasting_tracking": data.on("fasting_tracking"), "energy_unit": data.word("energy_unit").to_lowercase(),
        },
        "theme_colors": THEMES.iter().map(|theme| theme.key).collect::<Vec<_>>(),
        "adaptive_goals": data.on("adaptive_goals"),
        "profile": profile_answer(&profile),
    }))
}

/// Saves one setting, as `set` and `update_setting` do.
pub fn set(tx: &mut Tx, key: &str, value: &Value) -> Result<Value, Stop> {
    let setting =
        settings::find(key).ok_or_else(|| unsupported(t!("There is no setting named {key}.")))?;
    let value = if value.is_null() {
        setting.usual()
    } else {
        setting.read(value).map_err(invalid)?
    };
    if setting.key.ends_with("_start") {
        let mut starts = [
            "breakfast_start",
            "lunch_start",
            "dinner_start",
            "snack_start",
        ]
        .map(|one| tx.data.int(one));
        let index = [
            "breakfast_start",
            "lunch_start",
            "dinner_start",
            "snack_start",
        ]
        .iter()
        .position(|one| *one == key);
        starts[index.unwrap_or(0)] = value.as_i64().unwrap_or(0);
        if starts.windows(2).any(|pair| pair[0] >= pair[1]) {
            return Err(invalid(t!(
                "Meals must start in order: breakfast, lunch, dinner, then snack."
            )));
        }
    }
    let was_adaptive = tx.data.on("adaptive_goals");
    tx.set(key, value.clone())?;
    if key == "adaptive_goals" && value.as_bool() != Some(was_adaptive) {
        switch_adaptive(tx, value == true)?;
    }
    tx.label(t!("Changed {}", setting.label));
    Ok(value)
}

/// `set` also takes what `update_setting` and `update_profile` know, and nutrient goals.
pub fn set_any(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    let key = parse::string(&args["key"]).unwrap_or_default();
    if settings::find(&key).is_some() {
        let saved = set(tx, &key, &args["value"])?;
        return Ok(ok(json!({ "key": key, "value": saved })));
    }
    if key == "units" || macro_of(&key).is_some() || key == "calorie_goal" {
        return update_setting(tx, args, now);
    }
    if key == "trains_elsewhere" || key == "allergens" {
        let mut profile = tx.data.profile();
        if key == "allergens" {
            profile.allergens = args["value"]
                .as_array()
                .into_iter()
                .flatten()
                .filter_map(parse::string)
                .collect();
        } else {
            profile.trains_elsewhere = parse::boolean(&args["value"])
                .ok_or_else(|| invalid(t!("{key} needs true or false.")))?;
        }
        tx.save_profile(&profile)?;
        tx.label(t!("Changed your profile"));
        return Ok(ok(json!({ "key": key, "value": args["value"] })));
    }
    if FIELDS.contains(&key.as_str()) {
        return update_profile(tx, &json!({ "field": key, "value": args["value"] }), now);
    }
    Err(unsupported(t!("There is no setting named {key}.")))
}

// Adaptive Goals: the phone asks its AI each week; here the formula and the diary do it.

const PREVIOUS: &str = "adaptive_previous";
const CHECKED: &str = "adaptive_checked";

fn switch_adaptive(tx: &mut Tx, on: bool) -> Result<(), Stop> {
    if on {
        return adapt(tx, chrono::Local::now().date_naive());
    }
    let before = tx.data.settings.get(PREVIOUS).cloned();
    if let Some(before) = before.and_then(|before| serde_json::from_value::<Profile>(before).ok()) {
        let profile = Profile {
            custom_calories: before.custom_calories,
            custom_protein: before.custom_protein,
            custom_carbs: before.custom_carbs,
            custom_fat: before.custom_fat,
            calories_locked: before.calories_locked,
            locked: before.locked,
            plan_maintenance: before.plan_maintenance,
            plan_from_logs: before.plan_from_logs,
            ..tx.data.profile()
        };
        tx.save_profile(&profile)?;
    }
    tx.set(PREVIOUS, Value::Null)?;
    Ok(tx.set(CHECKED, Value::Null)?)
}

pub fn adapt_is_due(data: &Data, today: NaiveDate) -> bool {
    let checked = data
        .settings
        .get(CHECKED)
        .and_then(Value::as_str)
        .and_then(days::parse);
    data.on("adaptive_goals") && checked.is_none_or(|day| days::between(day, today) >= 7)
}

pub fn adapt(tx: &mut Tx, today: NaiveDate) -> Result<(), Stop> {
    let mut profile = tx.data.profile();
    if profile.birthday.is_empty() {
        return Ok(());
    }
    if !tx.data.settings.contains_key(PREVIOUS) {
        tx.set(PREVIOUS, serde_json::to_value(&profile)?)?;
    }
    profile.recalculate(
        crate::maintenance::learned(tx.data, today).map(|found| found.calories),
        today,
    );
    tx.save_profile(&profile)?;
    Ok(tx.set(CHECKED, days::iso(today).into())?)
}

pub fn update_setting(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    let key = parse::string(&args["key"]).unwrap_or_default();
    let value = &args["value"];
    if value.is_null() {
        return Err(invalid(t!("value is required.")));
    }
    let today = now.date_naive();
    let summary = |shown: &str| t!("Change {key} to {shown}");
    match key.as_str() {
        "units" => {
            let metric = match parse::string(value)
                .unwrap_or_default()
                .to_lowercase()
                .as_str()
            {
                "metric" => true,
                "imperial" => false,
                _ => return Err(invalid(t!("units must be metric or imperial."))),
            };
            set_units(tx, metric)?;
            let system = if metric { "metric" } else { "imperial" };
            Ok(ok(
                json!({ "key": key, "value": system, "summary": summary(system) }),
            ))
        }
        "calorie_goal" | "protein_goal_g" | "carbs_goal_g" | "fat_goal_g" => {
            let number = parse::number(value)
                .ok_or_else(|| invalid(t!("{key} needs a number.")))?
                .round();
            let (least, most) = if key == "calorie_goal" {
                (800.0, 10_000.0)
            } else {
                (0.0, 1000.0)
            };
            if !(least..=most).contains(&number) {
                return Err(invalid(t!("{key} must be between {least} and {most}.")));
            }
            if tx.data.on("adaptive_goals") {
                return Err(unsupported(t!(
                    "Adaptive Goals is on and sets the targets each week. The user can turn it off in Settings → Goals to set their own."
                )));
            }
            let mut profile = tx.data.profile();
            edit_goal(&mut profile, macro_of(&key), number as i64, today)?;
            tx.save_profile(&profile)?;
            tx.label(t!("Changed a goal"));
            Ok(ok(json!({
                "key": key, "calorie_goal": profile.calories(today), "protein_goal_g": profile.grams(Macro::Protein, today),
                "carbs_goal_g": profile.grams(Macro::Carbs, today), "fat_goal_g": profile.grams(Macro::Fat, today),
                "summary": summary(&number.to_string()),
            })))
        }
        "water_goal_ml" | "water_tracking" | "fasting_tracking" | "energy_unit" | "theme_color"
        | "appearance" => {
            let saved = set(tx, &key, value)?;
            let shown = if key == "energy_unit" {
                json!(saved.as_str().unwrap_or_default().to_lowercase())
            } else {
                saved
            };
            let text = shown
                .as_str()
                .map_or_else(|| shown.to_string(), String::from);
            Ok(ok(
                json!({ "key": key, "value": shown, "summary": summary(&text) }),
            ))
        }
        _ => Err(unsupported(t!("That setting can't be changed here."))),
    }
}

/// An edit locks its target, so later edits leave it alone.
fn edit_goal(
    profile: &mut Profile,
    one: Option<Macro>,
    value: i64,
    today: NaiveDate,
) -> Result<(), Stop> {
    let Some(one) = one else {
        profile.edit_calories(value, today);
        profile.calories_locked = true;
        return Ok(());
    };
    if !profile.edit_macro(one, value, today) {
        return Err(invalid(t!(
            "The calorie goal and the other macros are locked, so this macro can't change. Unlock them in Settings → Goals."
        )));
    }
    profile.set_locked(one, true);
    Ok(())
}

pub fn set_units(tx: &mut Tx, metric: bool) -> Result<(), Stop> {
    for (key, value) in if metric {
        [
            ("weight_unit", "kg"),
            ("height_unit", "cm"),
            ("water_unit", "ml"),
        ]
    } else {
        [
            ("weight_unit", "lb"),
            ("height_unit", "ftin"),
            ("water_unit", "oz"),
        ]
    } {
        tx.set(key, value.into())?;
    }
    tx.label(t!("Changed Units"));
    Ok(())
}

fn fits(target: f64, goal: &str, weight: f64) -> bool {
    if goal == "lose" {
        target < weight
    } else {
        target > weight
    }
}

/// The same rules as the phone's Settings: an impossible goal weight is refused, and one that no
/// longer fits a new goal is cleared.
pub fn change_profile(
    profile: &mut Profile,
    field: &str,
    value: &Value,
    now: &Now,
) -> Result<(), Stop> {
    let text = parse::string(value).unwrap_or_default();
    let number = parse::number(value);
    let within = |least: f64, most: f64| number.filter(|number| (least..=most).contains(number));
    let changes_weight = |profile: &Profile| {
        if profile.goal == "maintain" {
            Err(unsupported(t!(
                "The goal is to maintain. Change goal to lose or gain first."
            )))
        } else {
            Ok(())
        }
    };
    match field {
        "name" => {
            if text.is_empty() || text.chars().count() > 60 {
                return Err(invalid(t!("name must have 1 to 60 characters.")));
            }
            profile.name = Some(text);
        }
        "goal" => {
            let goal = text.to_lowercase();
            if !["lose", "maintain", "gain"].contains(&goal.as_str()) {
                return Err(invalid(t!("goal must be lose, maintain or gain.")));
            }
            if goal == "maintain" {
                profile.weekly_change_kg = None;
                profile.goal_weight_kg = None;
            } else {
                profile.weekly_change_kg = profile.weekly_change_kg.or(Some(0.5));
                profile.goal_weight_kg = profile
                    .goal_weight_kg
                    .filter(|target| fits(*target, &goal, profile.weight_kg));
            }
            profile.goal = goal;
        }
        "goal_weight_kg" => {
            changes_weight(profile)?;
            let target = within(20.0, 500.0)
                .filter(|target| fits(*target, &profile.goal, profile.weight_kg));
            let side = if profile.goal == "lose" {
                "below"
            } else {
                "above"
            };
            profile.goal_weight_kg = Some(target.ok_or_else(|| {
                invalid(t!(
                    "goal_weight_kg must be {side} the current weight of {:.1} kg.",
                    profile.weight_kg
                ))
            })?);
        }
        "weekly_change_kg" => {
            changes_weight(profile)?;
            let change = number.filter(|number| [0.25, 0.5, 1.0].contains(number));
            profile.weekly_change_kg = Some(
                change.ok_or_else(|| invalid(t!("weekly_change_kg must be 0.25, 0.5 or 1.")))?,
            );
        }
        "activity_level" => {
            let level = ACTIVITIES
                .iter()
                .find(|level| level.0.eq_ignore_ascii_case(&text));
            let names = ACTIVITIES.map(|level| level.0).join(", ");
            profile.activity = level
                .ok_or_else(|| invalid(t!("activity_level must be one of {names}.")))?
                .0
                .into();
        }
        "height_cm" => {
            profile.height_cm = within(100.0, 250.0)
                .ok_or_else(|| invalid(t!("height_cm must be between 100 and 250.")))?;
        }
        "birthday" => {
            let day = days::parse(&text)
                .filter(|day| (1..=120).contains(&days::age(*day, now.date_naive())));
            profile.birthday =
                days::iso(day.ok_or_else(|| invalid(t!("birthday must be yyyy-MM-dd.")))?);
        }
        "sex" => {
            let sex = text.to_lowercase();
            if !["male", "female"].contains(&sex.as_str()) {
                return Err(invalid(t!("sex must be male or female.")));
            }
            profile.sex = sex;
        }
        "goal_body_fat_percent" => {
            if profile.body_fat.is_none() {
                return Err(unsupported(t!("Log a body fat percentage first.")));
            }
            let percent = within(2.0, 75.0)
                .ok_or_else(|| invalid(t!("goal_body_fat_percent must be between 2 and 75.")))?;
            profile.goal_body_fat = Some(percent / 100.0);
        }
        _ => return Err(invalid(t!("Unknown field."))),
    }
    Ok(())
}

pub fn update_profile(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    let field = parse::string(&args["field"]).unwrap_or_default();
    let mut profile = tx.data.profile();
    change_profile(&mut profile, &field, &args["value"], now)?;
    tx.save_profile(&profile)?;
    tx.label(t!("Changed your profile"));
    Ok(ok(
        json!({ "field": field, "calorie_goal": profile.calories(now.date_naive()), "note": NOTE }),
    ))
}

/// Several goals at once: `{calories, protein, carbs, fat, locked, water_ml}`, `{unlock}`,
/// `{reset:"calories"|macro}` or `{recalculate:true}`.
pub fn set_goals(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    let today = now.date_naive();
    let mut profile = tx.data.profile();
    let any = ["calories", "protein", "carbs", "fat"]
        .iter()
        .any(|key| !args[*key].is_null());
    if args["recalculate"] == true {
        let learned = crate::maintenance::learned(tx.data, today).map(|found| found.calories);
        profile.recalculate(learned, today);
    } else if any && tx.data.on("adaptive_goals") {
        return Err(unsupported(t!(
            "Adaptive Goals is on and sets the targets each week. Turn it off to set your own."
        )));
    }
    if !args["water_ml"].is_null() {
        set(tx, "water_goal_ml", &args["water_ml"])?;
    }
    let read = |key: &str, least: f64, most: f64| match &args[key] {
        Value::Null => Ok(None),
        value => match parse::number(value).map(f64::round) {
            Some(number) if (least..=most).contains(&number) => Ok(Some(number as i64)),
            _ => Err(invalid(t!("{key} must be between {least} and {most}."))),
        },
    };
    let calories = read("calories", 800.0, 10_000.0)?;
    let grams = [
        read("protein", 0.0, 1000.0)?,
        read("carbs", 0.0, 1000.0)?,
        read("fat", 0.0, 1000.0)?,
    ];
    if let Some(name) = args["reset"].as_str() {
        match Macro::from_name(name) {
            Some(one) => profile.reset_macro(one, today),
            None => profile.reset_calories(today),
        }
    }
    let lock = args["lock"].as_bool().unwrap_or(true);
    if let [Some(protein), Some(carbs), Some(fat)] = grams {
        // All three given: they are the person's own, whatever they add up to.
        (
            profile.custom_protein,
            profile.custom_carbs,
            profile.custom_fat,
        ) = (Some(protein), Some(carbs), Some(fat));
        profile.custom_calories = Some(calories.unwrap_or(protein * 4 + carbs * 4 + fat * 9));
        profile.calories_locked = lock && calories.is_some();
    } else {
        if let Some(calories) = calories {
            profile.edit_calories(calories, today);
            profile.calories_locked = lock;
        }
        for (one, grams) in crate::goals::MACROS.into_iter().zip(grams) {
            if let Some(grams) = grams {
                if !profile.edit_macro(one, grams, today) {
                    return Err(invalid(t!(
                        "The other goals are pinned, so this one can't change. Unpin one first."
                    )));
                }
                profile.set_locked(one, lock);
            }
        }
    }
    for (key, on) in [("pin", true), ("unpin", false)] {
        for name in args[key]
            .as_array()
            .into_iter()
            .flatten()
            .chain(args[key].is_string().then_some(&args[key]))
        {
            match name.as_str().map(|name| (name, Macro::from_name(name))) {
                Some(("calories", _)) => {
                    profile.custom_calories = Some(profile.calories(today));
                    profile.calories_locked = on;
                }
                Some((_, Some(one))) if profile.set_locked(one, on) => {}
                Some((_, Some(_))) => return Err(invalid(t!("At most two macros can be pinned."))),
                _ => return Err(invalid(t!("Pin calories, protein, carbs or fat."))),
            }
        }
    }
    tx.save_profile(&profile)?;
    tx.label(t!("Changed your goals"));
    Ok(ok(json!({ "goals": goal_answer(tx.data, today) })))
}

pub fn goal_answer(data: &Data, today: NaiveDate) -> Value {
    let profile = data.profile();
    json!({
        "calories": profile.calories(today), "protein": profile.grams(Macro::Protein, today),
        "carbs": profile.grams(Macro::Carbs, today), "fat": profile.grams(Macro::Fat, today),
        "water_ml": data.int("water_goal_ml"),
    })
}

/// The person's goal for a nutrient, or the usual one. `None` for the two without a goal.
pub fn nutrient_goal(data: &Data, nutrient: &nutrients::Nutrient) -> Option<f64> {
    let usual = nutrient.goal.as_ref()?.default;
    Some(
        data.settings
            .get("nutrient_goals")
            .and_then(|goals| goals[nutrient.key].as_f64())
            .unwrap_or(usual),
    )
}

/// `{key, value}`; a null value goes back to the usual goal.
pub fn set_nutrient_goal(tx: &mut Tx, args: &Value) -> Answer {
    let key = args["key"].as_str().unwrap_or_default();
    let nutrient = nutrients::find(key).or_else(|| nutrients::find_json(key));
    let (nutrient, goal) = nutrient
        .and_then(|one| one.goal.as_ref().map(|goal| (one, goal)))
        .ok_or_else(|| invalid(t!("{key} has no goal.")))?;
    let mut goals = tx
        .data
        .settings
        .get("nutrient_goals")
        .cloned()
        .unwrap_or_else(|| json!({}));
    if args["value"].is_null() {
        goals
            .as_object_mut()
            .map(|goals| goals.remove(nutrient.key));
    } else {
        let amount = parse::number(&args["value"])
            .filter(|amount| *amount == 0.0 || (goal.low..=goal.high).contains(amount));
        let amount = amount.ok_or_else(|| {
            invalid(t!(
                "{} must be between {} and {} {}.",
                nutrient.label,
                goal.low,
                goal.high,
                nutrient.unit
            ))
        })?;
        goals[nutrient.key] = num((amount * goal.scale).round() / goal.scale);
    }
    tx.set("nutrient_goals", goals)?;
    tx.label(t!("Changed the {} goal", nutrient.label));
    Ok(ok(
        json!({ "key": nutrient.key, "value": nutrient_goal(tx.data, nutrient).map(num) }),
    ))
}

/// `{profile:{name,sex,birthday,height_cm,weight_kg,activity_level,goal,goal_weight_kg,weekly_change_kg,
/// body_fat_percent,goal_body_fat_percent,allergens}, goals:{calories,protein,carbs,fat}, units}`
pub fn onboard(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    let given = &args["profile"];
    let get = |names: &[&str]| {
        names
            .iter()
            .map(|name| &given[*name])
            .find(|value| !value.is_null())
            .cloned()
            .unwrap_or(Value::Null)
    };
    let today = now.date_naive();
    let mut profile = tx.data.profile();
    let weight = parse::number(&get(&["weight_kg", "weightKg"]));
    if let Some(weight) = weight {
        if !(20.0..=500.0).contains(&weight) {
            return Err(invalid(t!("Weight must be between 20 and 500 kg.")));
        }
        profile.weight_kg = weight;
    }
    let fat = parse::number(&get(&["body_fat_percent", "bodyFatPercent"]));
    if let Some(percent) = fat {
        if !(2.0..=75.0).contains(&percent) {
            return Err(invalid(t!("Body fat must be between 2 and 75%.")));
        }
        profile.body_fat = Some(percent / 100.0);
    }
    let fields: [(&str, &[&str]); 9] = [
        ("name", &["name"]),
        ("sex", &["sex"]),
        ("birthday", &["birthday"]),
        ("height_cm", &["height_cm", "heightCm"]),
        (
            "activity_level",
            &["activity_level", "activityLevel", "activity"],
        ),
        ("goal", &["goal"]),
        ("goal_weight_kg", &["goal_weight_kg", "goalWeightKg"]),
        ("weekly_change_kg", &["weekly_change_kg", "weeklyChangeKg"]),
        (
            "goal_body_fat_percent",
            &["goal_body_fat_percent", "goalBodyFatPercent"],
        ),
    ];
    for (field, names) in fields {
        let value = get(names);
        let skip = value.is_null()
            || value == ""
            || (profile.goal == "maintain"
                && ["goal_weight_kg", "weekly_change_kg"].contains(&field));
        if !skip {
            change_profile(&mut profile, field, &value, now)?;
        }
    }
    if let Some(list) = get(&["allergens"]).as_array() {
        profile.allergens = list.iter().filter_map(parse::string).collect();
    }
    if profile.birthday.is_empty() {
        return Err(invalid(t!("birthday is required.")));
    }
    profile.recalculate(None, today);
    tx.save_profile(&profile)?;
    match &args["units"] {
        Value::String(system) => set_units(tx, system != "imperial")?,
        Value::Object(units) => {
            for (name, value) in units {
                set(tx, &format!("{name}_unit"), value)?;
            }
        }
        _ => {}
    }
    if args["goals"].is_object() {
        set_goals(tx, &args["goals"], now)?;
    }
    if let Some(weight) =
        weight.filter(|_| tx.data.weights.last().is_none_or(|last| last.day != today))
    {
        crate::body::log_weight(tx, &json!({ "value": weight, "unit": "kg" }), now)?;
    }
    if let Some(percent) =
        fat.filter(|_| tx.data.body_fat.last().is_none_or(|last| last.day != today))
    {
        crate::body::log_body_fat(tx, &json!({ "percent": percent }), now)?;
    }
    tx.set("onboarded", true.into())?;
    tx.label(t!("Set up Fud AI"));
    Ok(ok(json!({ "goals": goal_answer(tx.data, today) })))
}
