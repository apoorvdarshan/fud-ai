//! The exercise library, the workout diary and what it burned.
use std::sync::LazyLock;

use chrono::NaiveDate;
use fud_types::{Value, json, ok, t};

use crate::{
    days::{self, Now},
    diary::{invalid, not_found, unsupported},
    food::Answer,
    model::{DayPlan, Exercise, LibraryItem, Record, Set, new_id},
    parse::{self, num, tenth},
    store::{Data, Stop, Tx},
};

const PHOTOS: &str = "https://raw.githubusercontent.com/yuhonas/free-exercise-db/main/exercises";
const MAX_CALORIES: f64 = 5000.0;

type Row = (
    String,
    String,
    String,
    String,
    String,
    String,
    String,
    Vec<String>,
    Vec<String>,
    Vec<String>,
    usize,
);

pub static LIBRARY: LazyLock<Vec<LibraryItem>> = LazyLock::new(|| {
    let text = crate::reference::unpack(include_bytes!("../data/exercises.json.gz"));
    let rows: Vec<Row> = serde_json::from_str(&text).unwrap_or_default();
    let item = |(
        id,
        name,
        category,
        equipment,
        level,
        force,
        mechanic,
        muscles,
        secondary,
        instructions,
        images,
    ): Row| LibraryItem {
        images: (0..images)
            .map(|index| format!("{PHOTOS}/{id}/{index}.jpg"))
            .collect(),
        id,
        name,
        category,
        equipment,
        level,
        force,
        mechanic,
        muscles,
        secondary,
        instructions,
    };
    rows.into_iter().map(item).collect()
});

pub fn scale_title(scale: &str) -> &'static str {
    match scale {
        "cr10" => "CR10 0–10",
        "borg" => "Borg 6–20",
        _ => "Strength 1–10",
    }
}

fn effort(rpe: f64, scale: &str) -> f64 {
    let share = match scale {
        "cr10" => rpe / 10.0,
        "borg" => (rpe - 6.0) / 14.0,
        _ => (rpe - 1.0) / 9.0,
    };
    share.clamp(0.0, 1.0)
}

/// Energy above rest, which the body burns anyway.
fn active(met: f64, kg: f64, minutes: f64) -> f64 {
    (met - 1.0).max(0.0) * 3.5 * kg / 200.0 * minutes
}

/// Light, moderate or vigorous: from the RPE when there is one.
pub fn intensity(exercise: &Exercise, usual_scale: &str) -> &'static str {
    let efforts: Vec<f64> = exercise
        .sets
        .iter()
        .filter_map(|set| {
            Some(effort(
                set.rpe?,
                set.scale.as_deref().unwrap_or(usual_scale),
            ))
        })
        .collect();
    if efforts.is_empty() {
        return match exercise.intensity.as_deref() {
            Some("light") => "light",
            Some("vigorous") => "vigorous",
            _ => "moderate",
        };
    }
    match efforts.iter().sum::<f64>() / efforts.len() as f64 {
        mean if mean < 0.4 => "light",
        mean if mean >= 0.75 => "vigorous",
        _ => "moderate",
    }
}

/// Gross values of the 2024 Adult Compendium.
fn timed_met(exercise: &Exercise, intensity: &str) -> f64 {
    let (light, moderate, vigorous) = if exercise.is_cardio() {
        match exercise.catalog.as_str() {
            "Bicycling" => (4.3, 7.0, 9.0),
            "Bicycling_Stationary" | "Recumbent_Bike" => (3.5, 6.0, 10.8),
            "Elliptical_Trainer" => (5.0, 5.0, 9.0),
            "Walking_Treadmill" | "Walking_Outdoor" => (2.8, 3.8, 4.8),
            "Jogging_Treadmill" | "Running_Treadmill" | "Running_Outdoor" => (6.5, 8.5, 10.5),
            "Rope_Jumping" => (8.3, 11.8, 12.3),
            "Rowing_Stationary" => (5.0, 7.3, 11.0),
            "Skating" => (7.5, 9.8, 12.3),
            "Stairmaster" | "Step_Mill" => (4.5, 6.8, 9.3),
            "Trail_Running_Walking" => (3.8, 6.0, 9.3),
            "Hiking" => (3.8, 5.3, 7.8),
            "Swimming" => (4.8, 5.8, 9.8),
            _ => (3.5, 5.0, 7.5),
        }
    } else if exercise.catalog == "Diaphragmatic_Breathing" {
        (2.0, 2.0, 2.0)
    } else if exercise.category.eq_ignore_ascii_case("stretching") {
        (2.3, 2.3, 2.3)
    } else if exercise.category.eq_ignore_ascii_case("plyometrics") {
        (3.5, 5.0, 7.5)
    } else {
        (3.5, 5.0, 6.0)
    };
    match intensity {
        "light" => light,
        "vigorous" => vigorous,
        _ => moderate,
    }
}

/// kcal of what was done, or `None` when nothing was.
pub fn estimate<'a>(
    exercises: impl Iterator<Item = &'a Exercise>,
    body_kg: f64,
    scale: &str,
) -> Option<i64> {
    let kg = if body_kg.is_finite() {
        body_kg.clamp(35.0, 300.0)
    } else {
        70.0
    };
    let (mut moving, mut resting, mut efforts, mut loads, mut timed) = (0.0, 0.0, 0.0, 0.0, 0.0);
    let (mut sets, mut with_work) = (0.0, 0.0);
    for exercise in exercises {
        let seconds = exercise.saved_seconds();
        if seconds > 0.0 {
            timed += active(
                timed_met(exercise, intensity(exercise, scale)),
                kg,
                seconds / 60.0,
            );
            continue;
        }
        if exercise.is_cardio() {
            continue;
        }
        let mut worked = false;
        for set in exercise.sets.iter().filter(|set| set.performed()) {
            worked = true;
            sets += 1.0;
            moving += (set.reps.unwrap_or(0).min(100) as f64 * 2.75 / 60.0).clamp(0.30, 1.50);
            resting += 1.60;
            efforts += set.rpe.map_or(0.60, |rpe| {
                effort(rpe, set.scale.as_deref().unwrap_or(scale))
            });
            loads += set
                .kg()
                .filter(|load| *load > 0.0)
                .map_or(0.0, |load| (load / kg).min(2.0));
        }
        with_work += f64::from(u8::from(worked));
    }
    if sets == 0.0 && timed <= 0.0 {
        return None;
    }
    let strength = if sets > 0.0 {
        let minutes = (moving + (resting - 1.60_f64).max(0.0) + with_work * 0.75).max(4.0);
        active(
            (3.8 + 2.4 * efforts / sets + 0.5 * loads / sets).clamp(3.5, 8.0),
            kg,
            minutes,
        )
    } else {
        0.0
    };
    Some((strength + timed).min(MAX_CALORIES).round().max(1.0) as i64)
}

pub fn burned(plan: &DayPlan, body_kg: f64, scale: &str) -> Option<i64> {
    let given: i64 = plan
        .exercises
        .iter()
        .filter(|it| it.has_work())
        .filter_map(|it| it.calories)
        .sum();
    let estimated = estimate(
        plan.exercises.iter().filter(|it| it.calories.is_none()),
        body_kg,
        scale,
    );
    let total = given + estimated.unwrap_or(0);
    (total > 0).then_some(total.min(MAX_CALORIES as i64))
}

impl Data {
    /// What the day's workout burned, with the weight at that time.
    pub fn burned_on(&self, day: NaiveDate) -> Option<i64> {
        self.plan_burn(self.find::<DayPlan>(&days::iso(day))?)
    }

    pub fn plan_burn(&self, plan: &DayPlan) -> Option<i64> {
        burned(plan, self.body_weight(), &self.word("rpe_scale"))
    }

    pub fn library(&self) -> impl Iterator<Item = &LibraryItem> {
        self.exercises.iter().chain(LIBRARY.iter())
    }

    pub fn exercise(&self, id: &str) -> Option<&LibraryItem> {
        self.library().find(|item| item.id == id)
    }
}

/// A day without exercises isn't kept.
pub fn save_plan(tx: &mut Tx, mut plan: DayPlan, now: &Now) -> Result<(), Stop> {
    if plan.exercises.is_empty() {
        return Ok(tx.delete::<DayPlan>(&plan.id)?);
    }
    plan.updated = now.timestamp_millis();
    if plan.started == 0 {
        plan.started = plan.updated;
    }
    Ok(tx.put(&plan)?)
}

pub fn plan_of(data: &Data, day: NaiveDate) -> DayPlan {
    let id = days::iso(day);
    data.find::<DayPlan>(&id).cloned().unwrap_or(DayPlan {
        id,
        ..DayPlan::default()
    })
}

pub fn from_library(item: &LibraryItem) -> Exercise {
    Exercise {
        id: new_id(),
        catalog: item.id.clone(),
        name: item.name.clone(),
        category: item.category.clone(),
        equipment: item.equipment.clone(),
        muscles: item.muscles.clone(),
        ..Exercise::default()
    }
}

// Reading what was asked

fn is_cardio(item: &LibraryItem) -> bool {
    item.category.eq_ignore_ascii_case("cardio")
}

fn missing_details(name: &str, item: Option<&LibraryItem>) -> Stop {
    invalid(if item.is_some_and(is_cardio) {
        t!("How many minutes of {name} did you do?")
    } else {
        t!("How many sets and reps of {name} did you do?")
    })
}

fn within(
    value: &Value,
    least: f64,
    most: f64,
    problem: impl Fn() -> String,
) -> Result<Option<f64>, Stop> {
    if value.is_null() || value.as_str().is_some_and(|text| text.trim().is_empty()) {
        return Ok(None);
    }
    let number = parse::number(value).filter(|number| (least..=most).contains(number));
    number.map(Some).ok_or_else(|| invalid(problem()))
}

fn bad_date() -> Stop {
    invalid(t!("date must be yyyy-MM-dd, today or earlier."))
}

pub fn past_day(args: &Value, now: &Now) -> Result<NaiveDate, Stop> {
    let day = parse::day(&args["date"], now)
        .map_err(|_| bad_date())?
        .unwrap_or_else(|| now.date_naive());
    if day > now.date_naive() {
        Err(bad_date())
    } else {
        Ok(day)
    }
}

fn done_exercise(data: &Data, row: &Value) -> Result<Exercise, Stop> {
    let id = parse::string(&row["catalog_id"]);
    let item = id.as_ref().and_then(|id| data.exercise(id));
    if id.is_some() && item.is_none() {
        return Err(invalid(t!(
            "Exercise not found. Describe the exercise again."
        )));
    }
    let name = item
        .map(|item| item.name.clone())
        .or_else(|| parse::string(&row["name"]))
        .filter(|name| name.chars().count() <= 120);
    let name = name.ok_or_else(|| invalid(t!("Enter an activity name.")))?;
    let minutes = within(&row["minutes"], f64::MIN_POSITIVE, 1440.0, || {
        t!("Duration must be between 0 and 1,440 minutes.")
    })?;
    let unit = parse::string(&row["unit"]).unwrap_or_else(|| "kg".into());
    let empty = Vec::new();
    let rows = row["sets"].as_array().unwrap_or(&empty);
    if rows.len() > 12 || !["kg", "lbs"].contains(&unit.as_str()) {
        return Err(invalid(t!(
            "Use at most 12 sets per exercise and choose kg or lbs."
        )));
    }
    let intensity = parse::string(&row["intensity"]).unwrap_or_else(|| "moderate".into());
    if !["light", "moderate", "vigorous"].contains(&intensity.as_str()) {
        return Err(invalid(t!("Choose light, moderate, or vigorous effort.")));
    }
    let mut sets = Vec::new();
    for set in rows {
        let reps = parse::number(&set["reps"])
            .filter(|reps| reps.fract() == 0.0)
            .ok_or_else(|| missing_details(&name, item))?;
        if !(1.0..=999.0).contains(&reps) {
            return Err(invalid(t!("Enter 1–999 reps for each set.")));
        }
        let weight = within(&set["weight"], 0.0, 1500.0, || {
            t!("Enter a valid weight between 0 and 1,500.")
        })?;
        let rpe = within(&set["rpe"], 1.0, 10.0, || t!("Enter an RPE from 1 to 10."))?;
        sets.push(Set {
            id: new_id(),
            weight,
            unit: Some(unit.clone()),
            reps: Some(reps as i64),
            rpe,
            scale: rpe.map(|_| "strength".into()),
            done: None,
        });
    }
    if minutes.is_none() && sets.is_empty() {
        return Err(missing_details(&name, item));
    }
    if item.is_none() && (minutes.is_none() || !sets.is_empty()) {
        return Err(invalid(t!("Which variation of {name} did you do?")));
    }
    if item.is_some_and(is_cardio) && minutes.is_none() {
        return Err(missing_details(&name, item));
    }
    let base = match item {
        Some(item) => from_library(item),
        None => {
            let id = new_id();
            Exercise {
                catalog: format!("custom_activity_{id}"),
                id,
                name,
                category: "Cardio".into(),
                ..Exercise::default()
            }
        }
    };
    Ok(Exercise {
        sets,
        seconds: minutes.map(|minutes| minutes * 60.0),
        intensity: minutes.map(|_| intensity),
        distance: distance(row, &base.catalog),
        ..base
    })
}

/// The exercises of shared/cardio/activities.json.
const WITH_DISTANCE: [&str; 14] = [
    "Running_Outdoor",
    "Running_Treadmill",
    "Jogging_Treadmill",
    "Trail_Running_Walking",
    "Walking_Outdoor",
    "Walking_Treadmill",
    "Hiking",
    "Bicycling",
    "Bicycling_Stationary",
    "Recumbent_Bike",
    "Swimming",
    "Rowing_Stationary",
    "Elliptical_Trainer",
    "Skating",
];

/// `distance_km` in metres. One that can't be a distance is left out and the rest is still saved.
fn distance(row: &Value, catalog: &str) -> Option<f64> {
    parse::number(&row["distance_km"])
        .map(|km| km * 1000.0)
        .filter(|metres| {
            *metres > 0.0 && *metres <= 1_000_000.0 && WITH_DISTANCE.contains(&catalog)
        })
}

fn check_on(data: &Data) -> Result<(), Stop> {
    if data.on("workout_diary") {
        Ok(())
    } else {
        Err(unsupported(t!("Workouts are turned off in Settings.")))
    }
}

pub fn log_workout(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    check_on(tx.data)?;
    let rows = args["exercises"].as_array().filter(|rows| !rows.is_empty());
    let rows = rows.ok_or_else(|| invalid(t!("Give at least one exercise.")))?;
    let day = past_day(args, now)?;
    if rows.len() > 30 {
        return Err(invalid(t!("Add between 1 and 30 exercises.")));
    }
    let added = rows
        .iter()
        .map(|row| done_exercise(tx.data, row))
        .collect::<Result<Vec<_>, _>>()?;
    let names: Vec<String> = added.iter().map(|exercise| exercise.name.clone()).collect();
    let mut plan = plan_of(tx.data, day);
    plan.exercises.extend(added);
    save_plan(tx, plan, now)?;
    tx.label(t!("Logged {}", names.join(", ")));
    Ok(ok(json!({ "date": days::iso(day), "exercises": names })))
}

const CARDIO: [(&str, &str); 28] = [
    ("run", "Running_Outdoor"),
    ("running", "Running_Outdoor"),
    ("jog", "Running_Outdoor"),
    ("jogging", "Running_Outdoor"),
    ("walk", "Walking_Outdoor"),
    ("walking", "Walking_Outdoor"),
    ("hike", "Hiking"),
    ("hiking", "Hiking"),
    ("swim", "Swimming"),
    ("swimming", "Swimming"),
    ("cycling", "Bicycling"),
    ("cycle", "Bicycling"),
    ("biking", "Bicycling"),
    ("bike", "Bicycling"),
    ("bicycling", "Bicycling"),
    ("spinning", "Bicycling_Stationary"),
    ("stationary bike", "Bicycling_Stationary"),
    ("elliptical", "Elliptical_Trainer"),
    ("rowing", "Rowing_Stationary"),
    ("row", "Rowing_Stationary"),
    ("jump rope", "Rope_Jumping"),
    ("skipping", "Rope_Jumping"),
    ("rope jumping", "Rope_Jumping"),
    ("stairs", "Stairmaster"),
    ("stair climbing", "Stairmaster"),
    ("stairmaster", "Stairmaster"),
    ("skating", "Skating"),
    ("treadmill", "Running_Treadmill"),
];

fn cardio_item<'a>(data: &'a Data, activity: &str) -> Option<&'a LibraryItem> {
    let key = parse::fold(activity.trim());
    if let Some(item) = CARDIO
        .iter()
        .find(|alias| alias.0 == key)
        .and_then(|alias| data.exercise(alias.1))
    {
        return Some(item);
    }
    let cardio = || data.library().filter(|item| is_cardio(item));
    cardio()
        .find(|item| parse::fold(&item.name) == key)
        .or_else(|| cardio().find(|item| parse::fold(&item.name).contains(&key)))
}

fn capitalized(text: &str) -> String {
    let word = |word: &str| {
        let mut chars = word.chars();
        chars.next().map_or_else(String::new, |first| {
            first
                .to_uppercase()
                .chain(chars.flat_map(char::to_lowercase))
                .collect()
        })
    };
    text.split(' ').map(word).collect::<Vec<_>>().join(" ")
}

pub fn log_cardio(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    check_on(tx.data)?;
    let activity =
        parse::string(&args["activity"]).ok_or_else(|| invalid(t!("activity is required.")))?;
    let activity = parse::first_chars(&activity, 80);
    let minutes = parse::number(&args["minutes"]).filter(|minutes| (1.0..=600.0).contains(minutes));
    let minutes = minutes
        .ok_or_else(|| invalid(t!("minutes must be between 1 and 600.")))?
        .round();
    let calories = parse::number(&args["calories"]);
    if calories.is_some_and(|calories| !(0.0..=MAX_CALORIES).contains(&calories)) {
        return Err(invalid(t!("calories must be between 0 and 5,000.")));
    }
    let day = past_day(args, now)?;
    let base = match cardio_item(tx.data, &activity) {
        Some(item) => from_library(item),
        None => {
            let id = new_id();
            let name = capitalized(&activity);
            Exercise {
                catalog: format!("custom_activity_{id}"),
                id,
                name,
                category: "Cardio".into(),
                ..Exercise::default()
            }
        }
    };
    let exercise = Exercise {
        seconds: Some(minutes * 60.0),
        intensity: Some("moderate".into()),
        distance: distance(args, &base.catalog),
        calories: calories.map(|calories| calories.round() as i64),
        ..base
    };
    let (name, id) = (exercise.name.clone(), exercise.id.clone());
    let distance_km = exercise.distance_km();
    let mut plan = plan_of(tx.data, day);
    plan.exercises.push(exercise);
    save_plan(tx, plan, now)?;
    tx.label(t!("Logged {name}"));
    let mut answer = json!({
        "entry_id": id, "activity": name, "minutes": minutes as i64, "date": days::iso(day),
        "summary": t!("Log {minutes} minutes of {name} on {}", days::iso(day)),
    });
    if let Some(km) = distance_km {
        answer["distance_km"] = num(km);
    }
    if let Some(burned) = tx.data.burned_on(day) {
        answer["day_calories_burned"] = burned.into();
    }
    Ok(ok(answer))
}

// Searching the library, as Coach does on the phone

const MUSCLES: &[(&str, &[&str])] = &[
    ("ab", &["abdominals"]),
    ("abs", &["abdominals"]),
    ("core", &["abdominals"]),
    ("oblique", &["abdominals"]),
    ("stomach", &["abdominals"]),
    ("pec", &["chest"]),
    ("pectoral", &["chest"]),
    ("delt", &["shoulders"]),
    ("deltoid", &["shoulders"]),
    ("calf", &["calves"]),
    ("trapezius", &["traps"]),
    ("latissimus", &["lats"]),
    ("latissimus dorsi", &["lats"]),
    ("back", &["back", "lats", "traps"]),
    ("upper back", &["middle back", "lats", "traps"]),
    (
        "leg",
        &[
            "quadriceps",
            "hamstrings",
            "glutes",
            "calves",
            "adductors",
            "abductors",
        ],
    ),
    (
        "thigh",
        &["quadriceps", "hamstrings", "adductors", "abductors"],
    ),
    ("inner thigh", &["adductors"]),
    ("outer thigh", &["abductors"]),
    ("hip", &["glutes", "adductors", "abductors"]),
    ("arm", &["biceps", "triceps", "forearms"]),
];
const EQUIPMENT: &[(&str, &[&str])] = &[
    ("bodyweight", &["body only"]),
    ("body weight", &["body only"]),
    ("no equipment", &["body only"]),
    ("smith", &["machine"]),
    ("machine", &["machine", "cable"]),
    ("pulley", &["cable"]),
    ("ez", &["e-z curl bar"]),
    ("ezbar", &["e-z curl bar"]),
    ("resistance", &["bands"]),
    ("stability", &["exercise ball"]),
    ("swiss", &["exercise ball"]),
    ("roller", &["foam roll"]),
    ("free weight", &["barbell", "dumbbell", "kettlebells"]),
];

type Aliases = &'static [(&'static str, &'static [&'static str])];

fn search_words(text: &str) -> Vec<String> {
    text.to_lowercase()
        .split(|c: char| !c.is_alphanumeric())
        .filter(|word| !word.is_empty())
        .map(String::from)
        .collect()
}

fn significant(words: Vec<String>) -> Vec<String> {
    let long: Vec<String> = words
        .iter()
        .filter(|word| word.chars().count() > 2)
        .cloned()
        .collect();
    if long.is_empty() { words } else { long }
}

fn variants(term: &str) -> Vec<&str> {
    let mut all = vec![term];
    if term.chars().count() > 3 {
        all.extend(term.strip_suffix("es"));
        all.extend(term.strip_suffix('s'));
    }
    all
}

fn hits(term: &str, words: &[String]) -> bool {
    let variants = variants(term);
    words
        .iter()
        .any(|word| variants.iter().any(|variant| word.starts_with(variant)))
}

fn alias(key: &str, aliases: Aliases) -> Option<Vec<Vec<String>>> {
    let found = variants(key)
        .into_iter()
        .find_map(|key| aliases.iter().find(|alias| alias.0 == key))?;
    Some(found.1.iter().map(|phrase| search_words(phrase)).collect())
}

fn filter_groups(text: &str, aliases: Aliases) -> Vec<Vec<Vec<String>>> {
    let words = search_words(text);
    if words.len() > 1
        && let Some(phrases) = alias(&words.join(" "), aliases)
    {
        return vec![phrases];
    }
    words
        .into_iter()
        .map(|word| alias(&word, aliases).unwrap_or_else(|| vec![vec![word]]))
        .collect()
}

fn passes(groups: &[Vec<Vec<String>>], words: &[String]) -> bool {
    groups.iter().all(|phrases| {
        phrases
            .iter()
            .any(|phrase| phrase.iter().all(|word| hits(word, words)))
    })
}

pub struct Filter {
    muscle: Vec<Vec<Vec<String>>>,
    equipment: Vec<Vec<Vec<String>>>,
}

impl Filter {
    pub fn new(muscle: &str, equipment: &str) -> Filter {
        Filter {
            muscle: filter_groups(muscle, MUSCLES),
            equipment: filter_groups(equipment, EQUIPMENT),
        }
    }

    pub fn takes(&self, item: &LibraryItem) -> bool {
        let muscles =
            || search_words(&[item.muscles.join(" "), item.secondary.join(" ")].join(" "));
        (self.muscle.is_empty() || passes(&self.muscle, &muscles()))
            && (self.equipment.is_empty()
                || passes(&self.equipment, &search_words(&item.equipment)))
    }
}

pub fn ranked<'a>(
    items: impl Iterator<Item = &'a LibraryItem>,
    query: &str,
    filter: &Filter,
) -> Vec<&'a LibraryItem> {
    let terms = significant(search_words(query));
    if terms.is_empty() {
        return Vec::new();
    }
    let mut scored = Vec::new();
    for item in items.filter(|item| filter.takes(item)) {
        let names = search_words(&item.name);
        let more = search_words(
            &[
                &item.muscles.join(" "),
                &item.secondary.join(" "),
                &item.category,
                &item.equipment,
            ]
            .map(String::as_str)
            .join(" "),
        );
        let in_name = terms.iter().filter(|term| hits(term, &names)).count();
        let elsewhere = terms
            .iter()
            .filter(|term| !hits(term, &names) && hits(term, &more))
            .count();
        let all = in_name + elsewhere == terms.len();
        if in_name == 0 && !all {
            continue;
        }
        let mut score = in_name * 10 + elsewhere * 3;
        score += if all { 20 } else { 0 };
        score += if in_name == terms.len() { 30 } else { 0 };
        score += if significant(names) == terms { 100 } else { 0 };
        scored.push((all, score, item.name.to_lowercase(), item));
    }
    if scored.iter().any(|row| row.0) {
        scored.retain(|row| row.0);
    }
    scored.sort_by(|a, b| b.1.cmp(&a.1).then_with(|| a.2.cmp(&b.2)));
    scored.into_iter().map(|row| row.3).collect()
}

pub fn is_custom(id: &str) -> bool {
    id.starts_with("user_exercise_") || id.starts_with("custom_activity_")
}

pub fn search_library(data: &Data, args: &Value) -> Answer {
    let query = parse::string(&args["query"]).ok_or_else(|| invalid(t!("query is required.")))?;
    let word = |key: &str| parse::string(&args[key]).unwrap_or_default();
    let (muscle, equipment) = (word("muscle"), word("equipment"));
    let limit = parse::number(&args["limit"]).map_or(10, |limit| limit.clamp(1.0, 20.0) as usize);
    let everything = ranked(data.library(), &query, &Filter::new("", ""));
    let filter = Filter::new(&muscle, &equipment);
    let filtered = ranked(data.library(), &query, &filter);
    // A filter word the library never uses must not hide every match.
    let ignored = filtered.is_empty() && !everything.is_empty();
    let excluded = everything.iter().filter(|item| !filter.takes(item)).count();
    let matches = if ignored { everything } else { filtered };
    let rows: Vec<Value> = matches
        .iter()
        .take(limit)
        .map(|item| {
            let mut row = json!({
                "catalog_id": item.id, "name": item.name, "is_custom": is_custom(&item.id), "primary_muscles": item.muscles,
                "secondary_muscles": item.secondary,
            });
            for (key, value) in [("category", &item.category), ("equipment", &item.equipment)] {
                if !value.is_empty() {
                    row[key] = json!(value);
                }
            }
            row
        })
        .collect();
    let mut answer = json!({ "query": query, "count": rows.len(), "total_matches": matches.len(), "exercises": rows });
    for (key, value) in [("muscle", muscle), ("equipment", equipment)] {
        if !value.is_empty() {
            answer[key] = value.into();
        }
    }
    if ignored {
        answer["filters_ignored"] = true.into();
        answer["note"] =
            t!("No exercise matched both the query and the muscle/equipment filters, so these results ignore the filters.").into();
    } else if excluded > 0 {
        answer["excluded_by_filters"] = excluded.into();
    }
    Ok(ok(answer))
}

// What the person did, for Coach and the screens

pub fn done(plan: &DayPlan) -> bool {
    plan.exercises.iter().any(Exercise::has_work)
}

fn same_exercise(exercise: &Exercise, id: &str, name: &str) -> bool {
    if id.is_empty() {
        search_words(&exercise.name) == search_words(name)
    } else {
        exercise.catalog == id
    }
}

pub fn lifts<'a>(
    data: &'a Data,
    id: &'a str,
    name: &'a str,
) -> impl Iterator<Item = (&'a DayPlan, Vec<&'a Set>)> {
    data.workouts.iter().rev().filter_map(move |plan| {
        let exercises = plan
            .exercises
            .iter()
            .filter(|exercise| same_exercise(exercise, id, name));
        let sets: Vec<&Set> = exercises
            .flat_map(|exercise| exercise.sets.iter().filter(|set| set.performed()))
            .collect();
        (!sets.is_empty()).then_some((plan, sets))
    })
}

/// The heaviest set done, the most reps first when equal.
pub fn best_set(data: &Data, id: &str) -> Value {
    let mut best: Option<(f64, i64, &str)> = None;
    for (plan, sets) in lifts(data, id, "") {
        for set in sets {
            let found = (set.kg().unwrap_or(0.0), set.reps.unwrap_or(0));
            if best.is_none_or(|best| found > (best.0, best.1)) {
                best = Some((found.0, found.1, &plan.id));
            }
        }
    }
    best.map_or(Value::Null, |(kg, reps, date)| json!({ "weightKg": if kg > 0.0 { num(tenth(kg)) } else { Value::Null }, "reps": reps, "date": date }))
}

pub fn exercise_row(exercise: &Exercise, now: &Now) -> Value {
    let seconds = exercise.saved_seconds();
    let sets = exercise.sets.iter().map(|set| {
        json!({
            "id": set.id, "reps": set.reps, "weightKg": parse::opt(set.kg()), "weight": parse::opt(set.weight), "unit": set.unit,
            "effort": parse::opt(set.rpe), "scale": set.scale, "done": set.performed(),
        })
    });
    json!({
        "id": exercise.id, "name": exercise.name, "catalogId": exercise.catalog, "category": exercise.category,
        "equipment": exercise.equipment, "muscles": exercise.muscles, "cardio": exercise.is_cardio(), "sets": sets.collect::<Vec<_>>(),
        "minutes": if seconds > 0.0 { num(tenth(seconds / 60.0)) } else { Value::Null }, "intensity": exercise.intensity,
        "distanceKm": parse::opt(exercise.distance_km()), "calories": exercise.calories, "note": exercise.note, "done": exercise.has_work(),
        "timer": { "running": exercise.running.is_some(), "seconds": exercise.elapsed_seconds(now.timestamp_millis()).floor() as i64 },
    })
}

pub fn day_summary(data: &Data, plan: &DayPlan) -> Value {
    let sets: Vec<&Set> = plan
        .exercises
        .iter()
        .flat_map(|exercise| &exercise.sets)
        .filter(|set| set.performed())
        .collect();
    let volume: f64 = sets
        .iter()
        .map(|set| set.kg().unwrap_or(0.0) * set.reps.unwrap_or(0) as f64)
        .sum();
    let seconds: f64 = plan.exercises.iter().map(Exercise::saved_seconds).sum();
    json!({
        "date": plan.id, "names": plan.exercises.iter().map(|exercise| &exercise.name).collect::<Vec<_>>(), "exercises": plan.exercises.len(),
        "sets": sets.len(), "reps": sets.iter().filter_map(|set| set.reps).sum::<i64>(), "volumeKg": num(tenth(volume)),
        "minutes": num(tenth(seconds / 60.0)), "calories": data.plan_burn(plan), "done": done(plan),
    })
}

pub fn view(data: &Data, args: &Value, now: &Now) -> Value {
    let today = now.date_naive();
    let day = parse::day(&args["date"], now)
        .ok()
        .flatten()
        .unwrap_or(today);
    let plan = plan_of(data, day);
    let first = crate::views::week_start(data, day);
    let week: Vec<Value> = (0..7)
        .map(|index| {
            let day = days::add(first, index);
            let plan = data.find::<DayPlan>(&days::iso(day));
            json!({
                "date": days::iso(day), "weekday": days::weekday(day), "exercises": plan.map_or(0, |plan| plan.exercises.len()),
                "done": plan.is_some_and(done), "calories": plan.and_then(|plan| data.plan_burn(plan)),
            })
        })
        .collect();
    let today_id = days::iso(today);
    let summaries = |wanted: &dyn Fn(&&DayPlan) -> bool, count: usize| -> Vec<Value> {
        data.workouts
            .iter()
            .rev()
            .filter(wanted)
            .take(count)
            .map(|plan| day_summary(data, plan))
            .collect()
    };
    let mut plans = summaries(&|plan| plan.id > today_id, 60);
    plans.reverse();
    let history = summaries(&|plan| plan.id <= today_id && done(plan), 60);
    let from = days::iso(days::add(today, -27));
    let recent: Vec<&DayPlan> = data
        .workouts
        .iter()
        .filter(|plan| plan.id >= from && plan.id <= today_id && done(plan))
        .collect();
    let week_ids: Vec<&str> = week
        .iter()
        .filter(|day| day["done"] == true)
        .filter_map(|day| day["date"].as_str())
        .collect();
    let routines = data.routines.iter().map(|routine| {
        json!({ "id": routine.id, "name": routine.name, "exercises": routine.exercises.iter().map(|it| exercise_row(it, now)).collect::<Vec<_>>() })
    });
    json!({
        "date": days::iso(day), "week": week,
        "session": {
            "exercises": plan.exercises.iter().map(|exercise| exercise_row(exercise, now)).collect::<Vec<_>>(),
            "calories": data.plan_burn(&plan),
        },
        "plans": plans, "history": history, "routines": routines.collect::<Vec<_>>(),
        "stats": {
            "thisWeek": week_ids.len(), "goalPerWeek": data.int("workout_days"), "last28Days": recent.len(),
            "calories28Days": recent.iter().filter_map(|plan| data.plan_burn(plan)).sum::<i64>(),
            "total": data.workouts.iter().filter(|plan| done(plan)).count(),
        },
    })
}

pub fn library_view(data: &Data, args: &Value) -> Value {
    let word = |key: &str| parse::string(&args[key]).unwrap_or_default();
    let filter = Filter::new(&word("muscle"), &word("equipment"));
    let query = word("query");
    let items: Vec<&LibraryItem> = if query.is_empty() {
        let mut items: Vec<_> = data.library().filter(|item| filter.takes(item)).collect();
        items.sort_by_cached_key(|item| item.name.to_lowercase());
        items
    } else {
        ranked(data.library(), &query, &filter)
    };
    let offset = parse::number(&args["offset"]).map_or(0, |offset| offset.max(0.0) as usize);
    let limit = parse::number(&args["limit"]).map_or(50, |limit| limit.clamp(1.0, 1000.0) as usize);
    let rows = items.iter().skip(offset).take(limit).map(|item| {
        json!({
            "id": item.id, "name": item.name, "muscles": item.muscles, "equipment": item.equipment, "level": item.level,
            "category": item.category, "photo": item.images.first(), "custom": is_custom(&item.id),
        })
    });
    json!({ "total": items.len(), "items": rows.collect::<Vec<_>>() })
}

pub fn exercise_view(data: &Data, args: &Value) -> Answer {
    let id = parse::string(&args["id"]).unwrap_or_default();
    let item = data
        .exercise(&id)
        .ok_or_else(|| not_found(t!("No exercise has that id.")))?;
    let history = lifts(data, &id, "").take(30).map(|(plan, sets)| {
        let sets = sets.iter().map(|set| json!({ "reps": set.reps, "weightKg": parse::opt(set.kg()), "effort": parse::opt(set.rpe) }));
        json!({ "date": plan.id, "sets": sets.collect::<Vec<_>>() })
    });
    let timed = data
        .workouts
        .iter()
        .rev()
        .flat_map(|plan| plan.exercises.iter().map(move |it| (plan, it)));
    let timed = timed
        .filter(|(_, it)| it.catalog == id && it.saved_seconds() > 0.0)
        .take(30);
    let best = best_set(data, &id);
    Ok(json!({
        "id": item.id, "name": item.name, "category": item.category, "equipment": item.equipment, "level": item.level,
        "force": item.force, "mechanic": item.mechanic, "muscles": item.muscles, "secondaryMuscles": item.secondary,
        "instructions": item.instructions, "photos": if item.images.is_empty() { Value::Null } else { json!(item.images) },
        "custom": is_custom(&item.id), "history": history.collect::<Vec<_>>(), "personalBest": best, "best": best,
        "timed": timed.map(|(plan, it)| json!({ "date": plan.id, "minutes": num(tenth(it.saved_seconds() / 60.0)) })).collect::<Vec<_>>(),
    }))
}

// Changing the workout diary from the screens

fn any_day(args: &Value, key: &str, now: &Now) -> Result<NaiveDate, Stop> {
    let day = parse::day(&args[key], now).map_err(|_| invalid(t!("{key} must be yyyy-MM-dd.")))?;
    let day = day.unwrap_or_else(|| now.date_naive());
    if days::between(now.date_naive(), day).abs() > 36_500 {
        Err(invalid(t!("That day is too far away.")))
    } else {
        Ok(day)
    }
}

fn read_set(set: &mut Set, args: &Value, data: &Data) -> Result<(), Stop> {
    let number =
        |keys: &[&str], least: f64, most: f64, label: &str| -> Result<Option<Option<f64>>, Stop> {
            let Some(value) = keys.iter().find_map(|key| args.get(*key)) else {
                return Ok(None);
            };
            within(value, least, most, || {
                t!("{label} must be between {least} and {most}.")
            })
            .map(Some)
        };
    if let Some(reps) = number(&["reps"], 0.0, 999.0, "Reps")? {
        set.reps = reps.map(|reps| reps.round() as i64);
    }
    if let Some(kg) = number(&["weightKg", "weight_kg"], 0.0, 1500.0, "Weight")? {
        let metric = data.metric();
        set.weight = kg.map(|kg| {
            if metric {
                kg
            } else {
                tenth(kg * parse::POUNDS)
            }
        });
        set.unit = Some(if metric { "kg" } else { "lbs" }.into());
    } else if let Some(weight) = number(&["weight"], 0.0, 3500.0, "Weight")? {
        set.weight = weight;
        let unit = parse::string(&args["unit"]).or_else(|| set.unit.clone());
        let pounds = unit.map_or(!data.metric(), |unit| unit.starts_with("lb"));
        set.unit = Some(if pounds { "lbs" } else { "kg" }.into());
    }
    let scale = parse::string(&args["scale"])
        .or_else(|| set.scale.clone())
        .unwrap_or_else(|| data.word("rpe_scale"));
    let (least, most) = match scale.as_str() {
        "borg" => (6.0, 20.0),
        "cr10" => (0.0, 10.0),
        _ => (1.0, 10.0),
    };
    if let Some(rpe) = number(&["effort", "rpe"], least, most, "Effort")? {
        set.rpe = rpe;
        set.scale = rpe.map(|_| scale);
    }
    if let Some(done) = args.get("done") {
        set.done = parse::boolean(done);
    }
    Ok(())
}

fn change_exercise(
    exercise: &mut Exercise,
    args: &Value,
    data: &Data,
    now: &Now,
) -> Result<(), Stop> {
    if let Some(sets) = args["sets"].as_array() {
        if sets.len() > 50 {
            return Err(invalid(t!("Use at most 50 sets.")));
        }
        exercise.sets = sets
            .iter()
            .map(|row| {
                let known = row["id"]
                    .as_str()
                    .and_then(|id| exercise.sets.iter().find(|set| set.id == id))
                    .cloned();
                let mut set = known.unwrap_or_else(|| Set {
                    id: new_id(),
                    ..Set::default()
                });
                read_set(&mut set, row, data)?;
                Ok(set)
            })
            .collect::<Result<_, Stop>>()?;
    }
    if let Some(minutes) = args.get("minutes") {
        let minutes = within(minutes, 0.0, 1440.0, || {
            t!("Duration must be between 0 and 1,440 minutes.")
        })?;
        exercise.seconds = minutes
            .filter(|minutes| *minutes > 0.0)
            .map(|minutes| minutes * 60.0);
        exercise.running = None;
        exercise.elapsed = exercise.seconds.unwrap_or(0.0);
    }
    if let Some(calories) = args.get("calories") {
        exercise.calories = within(calories, 0.0, MAX_CALORIES, || {
            t!("Calories must be between 0 and 5,000.")
        })?
        .map(|kcal| kcal.round() as i64);
    }
    if let Some(intensity) = parse::string(&args["intensity"]) {
        if !["light", "moderate", "vigorous"].contains(&intensity.as_str()) {
            return Err(invalid(t!("Choose light, moderate, or vigorous effort.")));
        }
        exercise.intensity = Some(intensity);
    }
    if let Some(note) = args.get("note") {
        exercise.note = parse::string(note).map(|note| parse::first_chars(&note, 1000));
    }
    match args["timer"].as_str() {
        Some("start") if exercise.running.is_none() => {
            exercise.elapsed = exercise.elapsed.max(exercise.seconds.unwrap_or(0.0));
            exercise.seconds = None;
            exercise.running = Some(now.timestamp_millis());
        }
        Some(state @ ("pause" | "save")) => {
            exercise.elapsed = exercise.elapsed_seconds(now.timestamp_millis());
            exercise.running = None;
            if state == "save" && exercise.elapsed > 0.0 {
                exercise.seconds = Some(exercise.elapsed);
            }
        }
        Some("reset") => (exercise.elapsed, exercise.running, exercise.seconds) = (0.0, None, None),
        _ => {}
    }
    Ok(())
}

/// The same exercises as targets for another day: nothing in them counts as done.
fn as_plan(exercises: &[Exercise], fresh_day: bool) -> Vec<Exercise> {
    let copy = |exercise: &Exercise| Exercise {
        id: new_id(),
        sets: exercise
            .sets
            .iter()
            .map(|set| Set {
                id: new_id(),
                done: fresh_day.then_some(false),
                ..set.clone()
            })
            .collect(),
        seconds: None,
        distance: None,
        elapsed: 0.0,
        running: None,
        calories: None,
        ..exercise.clone()
    };
    exercises.iter().map(copy).collect()
}

fn find_exercise(data: &Data, args: &Value) -> Result<(DayPlan, usize), Stop> {
    let id = parse::string(&args["exercise_id"])
        .or_else(|| parse::string(&args["id"]))
        .unwrap_or_default();
    let mut plans = data.workouts.iter().rev();
    let found = plans.find_map(|plan| {
        plan.exercises
            .iter()
            .position(|it| it.id == id)
            .map(|index| (plan.clone(), index))
    });
    found.ok_or_else(|| not_found(t!("That exercise isn't in the workout diary any more.")))
}

pub fn act(tx: &mut Tx, name: &str, args: &Value, now: &Now) -> Answer {
    check_on(tx.data)?;
    match name {
        "workout_add" => {
            let day = any_day(args, "date", now)?;
            let id = ["catalog_id", "catalogId"]
                .iter()
                .find_map(|key| parse::string(&args[*key]));
            let mut exercise = match (&id, parse::string(&args["name"])) {
                (Some(id), _) => from_library(
                    tx.data
                        .exercise(id)
                        .ok_or_else(|| not_found(t!("No exercise has that id.")))?,
                ),
                (None, Some(name)) => {
                    let id = new_id();
                    let category =
                        parse::string(&args["category"]).unwrap_or_else(|| "Cardio".into());
                    Exercise {
                        catalog: format!("custom_activity_{id}"),
                        id,
                        name: parse::first_chars(&name, 120),
                        category,
                        ..Exercise::default()
                    }
                }
                _ => return Err(invalid(t!("Choose an exercise."))),
            };
            change_exercise(&mut exercise, args, tx.data, now)?;
            let (id, name) = (exercise.id.clone(), exercise.name.clone());
            let mut plan = plan_of(tx.data, day);
            plan.exercises.push(exercise);
            save_plan(tx, plan, now)?;
            tx.label(t!("Added {name}"));
            Ok(ok(
                json!({ "id": id, "name": name, "date": days::iso(day) }),
            ))
        }
        "workout_edit" | "workout_note" | "workout_timer" => {
            let (mut plan, index) = find_exercise(tx.data, args)?;
            let exercise = &mut plan.exercises[index];
            if name == "workout_timer" {
                let state = args["state"]
                    .as_str()
                    .or(args["timer"].as_str())
                    .unwrap_or("start");
                change_exercise(exercise, &json!({ "timer": state }), tx.data, now)?;
            } else {
                change_exercise(exercise, args, tx.data, now)?;
            }
            let row = exercise_row(exercise, now);
            tx.label(t!("Changed {}", exercise.name));
            save_plan(tx, plan, now)?;
            Ok(ok(json!({ "exercise": row })))
        }
        "workout_remove" => {
            let (mut plan, index) = find_exercise(tx.data, args)?;
            let gone = plan.exercises.remove(index);
            save_plan(tx, plan, now)?;
            tx.label(t!("Removed {}", gone.name));
            Ok(ok(json!({ "id": gone.id })))
        }
        "workout_move" => {
            let (mut plan, index) = find_exercise(tx.data, args)?;
            let to = parse::number(&args["to"]).unwrap_or(0.0).max(0.0) as usize;
            let moved = plan.exercises.remove(index);
            plan.exercises.insert(to.min(plan.exercises.len()), moved);
            save_plan(tx, plan, now)?;
            tx.label(t!("Changed the order"));
            Ok(ok(json!({})))
        }
        "workout_set" => {
            let (mut plan, index) = find_exercise(tx.data, &json!({ "id": args["exercise_id"] }))?;
            let exercise = &mut plan.exercises[index];
            let id = ["set_id", "id"]
                .iter()
                .find_map(|key| parse::string(&args[*key]));
            let place = match &id {
                Some(id) => exercise
                    .sets
                    .iter()
                    .position(|set| set.id == *id)
                    .ok_or_else(|| not_found(t!("That set isn't there any more.")))?,
                None => {
                    if exercise.sets.len() >= 50 {
                        return Err(invalid(t!("Use at most 50 sets.")));
                    }
                    // A new set starts as the one before it.
                    let last = exercise.sets.last().cloned().unwrap_or_default();
                    exercise.sets.push(Set {
                        id: new_id(),
                        done: Some(false),
                        ..last
                    });
                    exercise.sets.len() - 1
                }
            };
            if args["remove"] == true || args["delete"] == true {
                exercise.sets.remove(place);
            } else {
                read_set(&mut exercise.sets[place], args, tx.data)?;
            }
            let row = exercise_row(exercise, now);
            tx.label(t!("Changed {}", exercise.name));
            save_plan(tx, plan, now)?;
            Ok(ok(json!({ "exercise": row })))
        }
        "workout_copy_day" => {
            let from = plan_of(tx.data, any_day(args, "from", now)?);
            let to = any_day(args, "to", now)?;
            if from.exercises.is_empty() {
                return Err(not_found(t!("That day has no workout.")));
            }
            let mut plan = plan_of(tx.data, to);
            plan.exercises.extend(as_plan(&from.exercises, true));
            save_plan(tx, plan, now)?;
            tx.label(t!("Copied a workout"));
            Ok(ok(json!({ "date": days::iso(to) })))
        }
        "workout_plan" => plan_act(tx, args, now),
        "add_exercise" => add_exercise(tx, args),
        _ => Err(unsupported(t!("Fud AI doesn't know {name}."))),
    }
}

/// `{name, date}` keeps a day as a named plan, `{name, exercises:[{catalog_id,sets}]}` makes one,
/// `{id, date}` puts one on a day and `{id, delete:true}` removes it.
fn plan_act(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    use crate::model::Routine;
    let day = any_day(args, "date", now)?;
    if let Some(id) = parse::string(&args["id"]) {
        let routine = tx
            .data
            .find::<Routine>(&id)
            .cloned()
            .ok_or_else(|| not_found(t!("That plan isn't there any more.")))?;
        if args["delete"] == true || args["remove"] == true {
            tx.delete::<Routine>(routine.id())?;
            tx.label(t!("Deleted {}", routine.name));
            return Ok(ok(json!({ "id": id })));
        }
        let mut plan = plan_of(tx.data, day);
        plan.exercises.extend(as_plan(&routine.exercises, true));
        save_plan(tx, plan, now)?;
        tx.label(t!("Added {}", routine.name));
        return Ok(ok(json!({ "id": id, "date": days::iso(day) })));
    }
    let name = parse::string(&args["name"]).ok_or_else(|| invalid(t!("Give the plan a name.")))?;
    let exercises = match args["exercises"].as_array() {
        Some(rows) => rows
            .iter()
            .map(|row| {
                let id = ["catalog_id", "catalogId", "id"]
                    .iter()
                    .find_map(|key| parse::string(&row[*key]))
                    .or_else(|| parse::string(row));
                let item = id
                    .and_then(|id| tx.data.exercise(&id))
                    .ok_or_else(|| not_found(t!("No exercise has that id.")))?;
                let mut exercise = from_library(item);
                change_exercise(&mut exercise, row, tx.data, now)?;
                Ok(exercise)
            })
            .collect::<Result<Vec<_>, Stop>>()?,
        None => plan_of(tx.data, day).exercises,
    };
    if exercises.is_empty() {
        return Err(invalid(t!("Add an exercise first.")));
    }
    let routine = Routine {
        id: new_id(),
        name: parse::first_chars(&name, 80),
        exercises: as_plan(&exercises, true),
        created: now.timestamp_millis(),
    };
    tx.put(&routine)?;
    tx.label(t!("Saved {}", routine.name));
    Ok(ok(json!({ "id": routine.id })))
}

fn add_exercise(tx: &mut Tx, args: &Value) -> Answer {
    let word = |key: &str| parse::string(&args[key]).unwrap_or_default();
    let list = |keys: &[&str]| -> Vec<String> {
        let value = keys
            .iter()
            .map(|key| &args[*key])
            .find(|value| !value.is_null())
            .unwrap_or(&Value::Null);
        let words = value
            .as_array()
            .into_iter()
            .flatten()
            .filter_map(parse::string);
        words.map(|word| capitalized(&word)).collect()
    };
    if let Some(id) = parse::string(&args["id"]).filter(|_| args["delete"] == true) {
        tx.delete::<LibraryItem>(&id)?;
        tx.label(t!("Deleted an exercise"));
        return Ok(ok(json!({ "id": id })));
    }
    let name = word("name");
    if name.is_empty() || name.chars().count() > 80 {
        return Err(invalid(t!(
            "Give the exercise a name of up to 80 characters."
        )));
    }
    let id = parse::string(&args["id"]).filter(|id| id.starts_with("user_exercise_"));
    if tx
        .data
        .library()
        .any(|item| item.name.eq_ignore_ascii_case(&name) && Some(&item.id) != id.as_ref())
    {
        return Err(invalid(t!("{name} is already in the exercise library.")));
    }
    let muscles = list(&["muscles", "primary_muscles"]);
    let category = parse::string(&args["category"])
        .map_or_else(|| "Strength".into(), |category| capitalized(&category));
    let instructions = match &args["instructions"] {
        Value::String(text) => text
            .lines()
            .map(str::trim)
            .filter(|line| !line.is_empty())
            .map(String::from)
            .collect(),
        value => value
            .as_array()
            .into_iter()
            .flatten()
            .filter_map(parse::string)
            .collect(),
    };
    let item = LibraryItem {
        id: id.unwrap_or_else(|| format!("user_exercise_{}", new_id())),
        name: name.clone(),
        category,
        equipment: capitalized(&word("equipment")),
        level: capitalized(&word("level")),
        muscles,
        secondary: list(&["secondary", "secondary_muscles"]),
        instructions,
        ..LibraryItem::default()
    };
    tx.put(&item)?;
    tx.label(t!("Added {name}"));
    Ok(ok(json!({ "id": item.id, "name": name })))
}
