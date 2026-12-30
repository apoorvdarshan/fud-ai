//! Copies the computer's own entries to the phone: only those it doesn't have, and never twice.
//! The computer's diary stays as it is.
use std::{collections::HashMap, path::Path};

use chrono::{Days, NaiveDate};
use fud_types::{Diary, Value, json, t};

use crate::{
    acts::{for_phone, is_past_or_today},
    copy::day as day_of,
    ledger::Ledger,
    phone::PhoneLink,
    phone_diary::{at, today},
    ranges::Range,
    secure::LinkError,
    views::list,
};

/// How far ahead the phone lets food be planned.
const DAYS_AHEAD: u64 = 14;

/// One entry of the computer's diary.
#[derive(Clone, Debug)]
pub struct Entry {
    pub id: String,
    pub what: What,
    pub day: NaiveDate,
    /// What makes two entries of one day the same.
    same: String,
    row: Value,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash, PartialOrd, Ord)]
pub enum What {
    Food,
    Water,
    Weight,
    BodyFat,
    Measurement,
    Workout,
}

impl What {
    const ALL: [Self; 6] = [
        Self::Food,
        Self::Water,
        Self::Weight,
        Self::BodyFat,
        Self::Measurement,
        Self::Workout,
    ];

    pub fn key(self) -> &'static str {
        match self {
            Self::Food => "food",
            Self::Water => "water",
            Self::Weight => "weight",
            Self::BodyFat => "bodyFat",
            Self::Measurement => "measurements",
            Self::Workout => "workouts",
        }
    }

    /// As `list_entries` names it.
    fn kind(self) -> &'static str {
        match self {
            Self::Food => "food",
            Self::Water => "water",
            Self::Weight => "weight",
            Self::BodyFat => "body_fat",
            Self::Measurement => "measurement",
            Self::Workout => "workout_exercise",
        }
    }
}

/// Who answers: the computer's diary or the phone.
enum Source<'a> {
    Computer(&'a dyn Diary),
    Phone(&'a PhoneLink),
}

impl Source<'_> {
    async fn ask(&self, name: &str, args: Value) -> Result<Value, LinkError> {
        let answer = match self {
            Self::Computer(diary) => diary.call(name, args).await,
            Self::Phone(link) => link.call(name, args).await?,
        };
        // Such as workouts that are turned off: there is nothing to copy or compare then.
        if ["cancelled", "failed"]
            .iter()
            .any(|code| answer["error"] == *code)
        {
            return Err(LinkError::because(
                "failed",
                answer["message"].as_str().unwrap_or("No answer"),
            ));
        }
        Ok(answer)
    }

    /// Everything between two days. Long lists are cut off, so those ranges are read in halves.
    async fn rows(
        &self,
        what: What,
        from: NaiveDate,
        to: NaiveDate,
    ) -> Result<Vec<Value>, LinkError> {
        let mut rows = Vec::new();
        let mut ranges = vec![Range { from, to }];
        while let Some(range) = ranges.pop() {
            let (name, args, field) = match what {
                What::Food => {
                    let mut args = range.args();
                    args["limit"] = 200.into();
                    ("get_food_entries", args, "foods")
                }
                _ => ("list_entries", range.with("kind", what.kind()), "entries"),
            };
            let answer = self.ask(name, args).await?;
            let found = list(&answer, field);
            let is_cut = answer["truncated"] == true
                || found.len() >= 200
                || answer["count"]
                    .as_u64()
                    .is_some_and(|count| count > found.len() as u64);
            if is_cut && range.from < range.to {
                let middle = range.from + Days::new((range.to - range.from).num_days() as u64 / 2);
                ranges.push(Range {
                    from: range.from,
                    to: middle,
                });
                ranges.push(Range {
                    from: middle + Days::new(1),
                    to: range.to,
                });
            } else {
                rows.extend(found.iter().cloned());
            }
        }
        Ok(rows)
    }

    async fn entries(
        &self,
        what: What,
        from: NaiveDate,
        to: NaiveDate,
    ) -> Result<Vec<Entry>, LinkError> {
        let mut entries = Vec::new();
        for row in self.rows(what, from, to).await? {
            let (Some(id), Some(day)) = (row["entry_id"].as_str(), day_of(&row["date"])) else {
                continue;
            };
            let entry = |id: String, same: String, row: Value| Entry {
                id,
                what,
                day,
                same,
                row,
            };
            let rounded = |key: &str, steps: f64| {
                ((row[key].as_f64().unwrap_or(0.0) * steps).round() as i64).to_string()
            };
            let name = || {
                row["name"]
                    .as_str()
                    .unwrap_or_default()
                    .trim()
                    .to_lowercase()
            };
            match what {
                What::Food => entries.push(entry(
                    id.into(),
                    format!("{} {}", name(), rounded("kcal", 1.0)),
                    row.clone(),
                )),
                What::Water => entries.push(entry(id.into(), rounded("ml", 0.2), row.clone())),
                What::Weight => entries.push(entry(id.into(), rounded("kg", 5.0), row.clone())),
                What::BodyFat => {
                    entries.push(entry(id.into(), rounded("percent", 5.0), row.clone()))
                }
                What::Workout => entries.push(entry(id.into(), name(), row.clone())),
                What::Measurement => {
                    for (field, cm) in row.as_object().into_iter().flatten() {
                        if let (Some(site), Some(cm)) = (field.strip_suffix("_cm"), cm.as_f64()) {
                            let site = site_of(site);
                            entries.push(entry(
                                format!("{id} {site}"),
                                format!("{site} {}", (cm * 2.0).round()),
                                json!({ "site": site, "cm": cm }),
                            ));
                        }
                    }
                }
            }
        }
        Ok(entries)
    }
}

/// `upper_arm` → `upperArm`, as `log_measurement` names it.
fn site_of(name: &str) -> &str {
    if name == "upper_arm" {
        "upperArm"
    } else {
        name
    }
}

fn beginning() -> NaiveDate {
    NaiveDate::from_ymd_opt(2000, 1, 1).unwrap_or_default()
}

/// The computer's entries this phone didn't get yet, as far as the computer knows. Quick, and
/// without asking the phone.
pub async fn candidates(computer: &dyn Diary, ledger: &Ledger) -> Result<Vec<Entry>, LinkError> {
    let mut all = everything(computer).await?;
    all.retain(|entry| !ledger.has(&entry.id));
    Ok(all)
}

async fn everything(computer: &dyn Diary) -> Result<Vec<Entry>, LinkError> {
    let source = Source::Computer(computer);
    let mut all = Vec::new();
    for what in What::ALL {
        let to = if what == What::Food {
            today() + Days::new(DAYS_AHEAD)
        } else {
            today()
        };
        all.extend(source.entries(what, beginning(), to).await?);
        if what == What::Food {
            all.extend(planned(computer).await);
        }
    }
    let mut seen = std::collections::HashSet::new();
    all.retain(|entry| seen.insert(entry.id.clone()));
    all.sort_by_key(|entry| (entry.day, entry.what));
    Ok(all)
}

/// `get_food_entries` leaves planned food out.
async fn planned(computer: &dyn Diary) -> Vec<Entry> {
    let mut entries = Vec::new();
    for day in (1..=DAYS_AHEAD).map(|ahead| today() + Days::new(ahead)) {
        let home = computer
            .view("home", json!({ "date": day.to_string() }))
            .await;
        for item in list(&home, "meals")
            .iter()
            .flat_map(|meal| list(meal, "items"))
            .filter(|item| item["type"] == "food")
        {
            if let Some(id) = item["id"].as_str() {
                let same = planned_same(item);
                entries.push(Entry {
                    id: id.into(),
                    what: What::Food,
                    day,
                    same,
                    row: json!({ "entry_id": id, "name": item["name"] }),
                });
            }
        }
    }
    entries
}

fn planned_same(food: &Value) -> String {
    let name = food["name"]
        .as_str()
        .unwrap_or_default()
        .trim()
        .to_lowercase();
    format!(
        "{name} {}",
        food["calories"].as_f64().unwrap_or(0.0).round() as i64
    )
}

pub struct Plan {
    pub to_add: Vec<Entry>,
    /// On the phone already.
    pub known: Vec<Entry>,
}

/// Compares day by day. Two equal foods on one day are two foods.
pub async fn plan(
    computer: &dyn Diary,
    link: &PhoneLink,
    folder: &Path,
    phone: &str,
) -> Result<Plan, LinkError> {
    let mut plan = Plan {
        to_add: Vec::new(),
        known: Vec::new(),
    };
    let ledger = Ledger::open(folder, phone);
    let (done, candidates): (Vec<Entry>, Vec<Entry>) = everything(computer)
        .await?
        .into_iter()
        .partition(|entry| ledger.has(&entry.id));
    let source = Source::Phone(link);
    for what in What::ALL {
        let ours: Vec<&Entry> = candidates
            .iter()
            .filter(|entry| entry.what == what)
            .collect();
        let (Some(first), Some(last)) = (ours.first(), ours.last()) else {
            continue;
        };
        let mut theirs: HashMap<(NaiveDate, String), usize> = HashMap::new();
        if first.day <= today() {
            for entry in source
                .entries(what, first.day, last.day.min(today()))
                .await?
            {
                *theirs.entry((entry.day, entry.same)).or_default() += 1;
            }
        }
        if what == What::Food && last.day > today() {
            for food in list(&source.ask("get_saved_foods", json!({})).await?, "planned") {
                if let Some(day) = day_of(&food["date"]) {
                    *theirs.entry((day, planned_same(food))).or_default() += 1;
                }
            }
        }
        // One that is there already stands for its own entry, not for another equal one.
        for entry in done.iter().filter(|entry| entry.what == what) {
            if let Some(count) = theirs.get_mut(&(entry.day, entry.same.clone())) {
                *count = count.saturating_sub(1);
            }
        }
        for entry in ours {
            match theirs
                .get_mut(&(entry.day, entry.same.clone()))
                .filter(|count| **count > 0)
            {
                Some(count) => {
                    *count -= 1;
                    plan.known.push(entry.clone());
                }
                None => plan.to_add.push(entry.clone()),
            }
        }
    }
    Ok(plan)
}

pub fn counts<'a>(entries: impl IntoIterator<Item = &'a Entry>) -> Value {
    let mut counts: HashMap<What, usize> = HashMap::new();
    let mut days = std::collections::HashSet::new();
    for entry in entries {
        *counts.entry(entry.what).or_default() += 1;
        days.insert(entry.day);
    }
    let mut answer = json!({ "total": counts.values().sum::<usize>(), "days": days.len() });
    for what in What::ALL {
        answer[what.key()] = counts.get(&what).copied().unwrap_or(0).into();
    }
    answer
}

/// What stays behind whatever happens, in words.
pub async fn stays(computer: &dyn Diary) -> Vec<String> {
    let mut stays = vec![t!(
        "Photos, notes, brands, ingredients and favorites stay on this computer."
    )];
    let fasts = computer
        .call(
            "list_entries",
            Range {
                from: beginning(),
                to: today(),
            }
            .with("kind", "fast"),
        )
        .await;
    let count = fasts["count"]
        .as_u64()
        .unwrap_or(list(&fasts, "entries").len() as u64);
    if count > 0 {
        stays.push(t!(
            "Fasts can't be added to the phone afterwards. {count} stay on this computer."
        ));
    }
    stays.push(t!("Your phone keeps its own profile, goals and settings."));
    stays
}

pub enum Sent {
    Added,
    /// The phone said no to this one, and why.
    Refused(String),
}

/// Adds one entry. The key is the same each time, so the phone also notices a repeated one.
pub async fn send(
    computer: &dyn Diary,
    link: &PhoneLink,
    entry: &Entry,
) -> Result<Sent, LinkError> {
    let date = entry.day.to_string();
    if entry.what != What::Food && !is_past_or_today(&json!(date)) {
        return Ok(Sent::Refused(t!("It is planned for a later day.")));
    }
    let (name, args) = match entry.what {
        What::Food => {
            let food = computer.view("food", json!({ "id": entry.id })).await;
            if food["ok"] == false {
                return Ok(Sent::Refused(
                    food["message"].as_str().unwrap_or_default().into(),
                ));
            }
            let mut args = json!({ "foods": [for_phone(&food)], "date": date });
            if food["meal"].is_string() {
                args["meal"] = food["meal"].clone();
            }
            if let Some(time) = food["time"]
                .as_str()
                .map(String::from)
                .or_else(|| local_time(&food["at"]))
                .filter(|time| at(entry.day, time).is_some())
            {
                args["time"] = time.into();
            }
            ("log_meal", args)
        }
        What::Water => (
            "log_water",
            json!({ "amount": entry.row["ml"], "unit": "ml", "date": date }),
        ),
        What::Weight => (
            "log_weight",
            json!({ "value": entry.row["kg"], "unit": "kg", "date": date }),
        ),
        What::BodyFat => (
            "log_body_fat",
            json!({ "percent": entry.row["percent"], "date": date }),
        ),
        What::Measurement => (
            "log_measurement",
            json!({ "site": entry.row["site"], "value": entry.row["cm"], "unit": "cm", "date": date }),
        ),
        What::Workout => match exercise(computer, entry).await {
            Some(exercise) => (
                "log_workout",
                json!({ "date": date, "exercises": [exercise] }),
            ),
            None => return Ok(Sent::Refused(t!("Nothing was done in this exercise yet."))),
        },
    };
    let answer = link
        .call_once(&format!("move-{}", entry.id), name, args)
        .await?;
    if answer["ok"] != false {
        return Ok(Sent::Added);
    }
    let reason = answer["message"]
        .as_str()
        .or(answer["error"].as_str())
        .unwrap_or_default()
        .to_owned();
    // Nothing more can be saved then, so asking for each entry would only repeat it.
    if answer["error"] == "cancelled" {
        Err(LinkError::because("failed", reason))
    } else {
        Ok(Sent::Refused(reason))
    }
}

fn local_time(moment: &Value) -> Option<String> {
    let moment = chrono::DateTime::parse_from_rfc3339(moment.as_str()?).ok()?;
    Some(
        moment
            .with_timezone(&chrono::Local)
            .format("%H:%M")
            .to_string(),
    )
}

async fn exercise(computer: &dyn Diary, entry: &Entry) -> Option<Value> {
    let view = computer
        .view("workouts", json!({ "date": entry.day.to_string() }))
        .await;
    let exercise = list(&view["session"], "exercises")
        .iter()
        .find(|exercise| exercise["id"] == entry.id.as_str())?;
    let done = list(exercise, "sets")
        .iter()
        .filter(|set| set["done"] != false && set["reps"].as_f64().is_some_and(|reps| reps > 0.0));
    let sets: Vec<Value> = done
        .take(12)
        .map(|set| {
            let mut sent = json!({ "reps": set["reps"] });
            for (ours, theirs) in [("weightKg", "weight"), ("effort", "rpe")] {
                if set[ours].is_number() {
                    sent[theirs] = set[ours].clone();
                }
            }
            sent
        })
        .collect();
    let minutes = exercise["minutes"]
        .as_f64()
        .filter(|minutes| *minutes > 0.0);
    if sets.is_empty() && minutes.is_none() {
        return None;
    }
    let mut sent = json!({ "name": exercise["name"], "unit": "kg" });
    if exercise["catalogId"].is_string() {
        sent["catalog_id"] = exercise["catalogId"].clone();
    }
    if !sets.is_empty() {
        sent["sets"] = sets.into();
    }
    if let Some(minutes) = minutes {
        sent["minutes"] = minutes.into();
    }
    if exercise["distanceKm"].is_number() {
        sent["distance_km"] = exercise["distanceKm"].clone();
    }
    Some(sent)
}
