//! Water, fasting, weight, body fat, measurements, and lists of what was logged.
use chrono::NaiveDate;
use fud_types::{Value, json, ok, t};

use crate::{
    days::{self, Now},
    diary::{invalid, no, not_found, unsupported},
    food::Answer,
    model::{BodyFat, DayPlan, Fast, Measurement, Record, SITES, Water, Weight, new_id},
    parse::{self, POUNDS, num, tenth},
    store::{Data, Stop, Tx},
};

const LISTED: usize = 200;

/// Today or an earlier day, at the time it is now.
pub fn past_moment(args: &Value, now: &Now) -> Result<i64, Stop> {
    let bad = || invalid(t!("date must be yyyy-MM-dd, today or earlier."));
    let day = parse::day(&args["date"], now)
        .map_err(|_| bad())?
        .unwrap_or_else(|| now.date_naive());
    if day > now.date_naive() {
        return Err(bad());
    }
    let time =
        parse::time(&args["time"]).map_err(|_| invalid(t!("time must be HH:mm (24-hour).")))?;
    let at = parse::log_time(day, time, now);
    if at > now.timestamp_millis() + 60_000 {
        Err(invalid(t!("That time hasn't come yet.")))
    } else {
        Ok(at)
    }
}

pub fn water_text(data: &Data, ml: i64) -> String {
    if data.word("water_unit") == "oz" {
        t!(
            "{} fl oz",
            parse::amount_text(ml as f64 / parse::FLUID_OUNCE)
        )
    } else {
        t!("{ml} ml")
    }
}

pub fn weight_text(data: &Data, kg: f64) -> String {
    if data.metric() {
        t!("{kg:.1} kg")
    } else {
        t!("{:.1} lb", kg * POUNDS)
    }
}

pub fn log_water(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    let ml = parse::number(&args["amount"])
        .zip(parse::string(&args["unit"]))
        .and_then(|(amount, unit)| parse::milliliters(amount, &unit));
    let ml = ml.filter(|ml| *ml <= 10_000).ok_or_else(|| {
        invalid(t!(
            "Give a positive amount with unit ml, l, oz, cup or glass (up to 10 liters)."
        ))
    })?;
    let at = past_moment(args, now)?;
    let day = days::day_of(at);
    let water = Water {
        id: new_id(),
        at,
        ml,
        day,
    };
    tx.put(&water)?;
    tx.label(t!("Logged {} of water", water_text(tx.data, ml)));
    let mut answer = json!({
        "entry_id": water.id, "milliliters": ml, "day_total_ml": tx.data.water_on(day), "goal_ml": tx.data.int("water_goal_ml"),
        "summary": t!("Log {ml} ml of water on {}", days::iso(day)),
    });
    if !tx.data.on("water_tracking") {
        answer["note"] = t!("Water tracking is off in Settings, so Home doesn't show the water bar. The log is kept.").into();
    }
    Ok(ok(answer))
}

pub fn start_fast(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    let hours = parse::number(&args["goal_hours"]).filter(|hours| (1.0..=168.0).contains(hours));
    let hours = hours.ok_or_else(|| invalid(t!("goal_hours must be between 1 and 168.")))?;
    if !tx.data.on("fasting_tracking") {
        return Err(unsupported(t!(
            "Fasting tracking is off. Turn it on in Settings."
        )));
    }
    if let Some(fast) = tx.data.active_fast() {
        let mut answer = fud_types::fail("invalid_arguments", t!("A fast is already running."));
        answer["started_at"] = days::iso_time(fast.start).into();
        return Err(Stop::Answer(answer));
    }
    let fast = Fast {
        id: new_id(),
        start: now.timestamp_millis(),
        end: None,
        goal: (hours * 60.0).round() as i64,
    };
    tx.put(&fast)?;
    tx.label(t!("Started a fast"));
    Ok(ok(json!({
        "entry_id": fast.id, "started_at": days::iso_time(fast.start), "goal_hours": num(fast.goal as f64 / 60.0),
        "ends_at": days::iso_time(fast.start + fast.goal * 60_000),
        "summary": t!("Start a {}-hour fast now", parse::amount_text(hours)),
    })))
}

pub fn duration_text(minutes: i64) -> String {
    match (minutes / 60, minutes % 60) {
        (0, minutes) => t!("{minutes}m"),
        (hours, 0) => t!("{hours}h"),
        (hours, minutes) => t!("{hours}h {minutes}m"),
    }
}

pub fn end_fast(tx: &mut Tx, now: &Now) -> Answer {
    let mut fast = tx
        .data
        .active_fast()
        .cloned()
        .ok_or_else(|| not_found(t!("No fast is running.")))?;
    let end = now.timestamp_millis().max(fast.start);
    fast.end = Some(end);
    tx.put(&fast)?;
    tx.label(t!("Ended the fast"));
    let minutes = fast.minutes(end);
    Ok(ok(json!({
        "duration_minutes": minutes, "goal_reached": minutes >= fast.goal,
        "summary": t!("End the fast that started {} after {}", days::iso_time(fast.start), duration_text(minutes)),
    })))
}

/// The profile holds the newest reading. An empty list leaves it alone.
pub fn sync_profile(tx: &mut Tx) -> Result<(), Stop> {
    let mut profile = tx.data.profile();
    let before = profile.clone();
    if let Some(weight) = tx.data.weights.last() {
        profile.weight_kg = weight.kg;
    }
    if let Some(fat) = tx.data.body_fat.last() {
        profile.body_fat = Some(fat.fraction);
    }
    if profile != before {
        tx.save_profile(&profile)?;
    }
    Ok(())
}

pub fn log_weight(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    let kg = parse::number(&args["value"])
        .zip(parse::string(&args["unit"]))
        .and_then(|(value, unit)| parse::kilograms(value, &unit));
    let kg = kg
        .filter(|kg| (20.0..=500.0).contains(kg))
        .ok_or_else(|| invalid(t!("Give a weight with unit kg or lb (20 to 500 kg).")))?;
    let at = past_moment(args, now)?;
    let weight = Weight {
        id: new_id(),
        at,
        kg,
        day: days::day_of(at),
    };
    tx.put(&weight)?;
    sync_profile(tx)?;
    let text = weight_text(tx.data, kg);
    tx.label(t!("Logged {text}"));
    Ok(ok(json!({
        "entry_id": weight.id, "kg": num(tenth(kg)), "lb": num(tenth(kg * POUNDS)),
        "summary": t!("Log a weight of {text} on {}", days::iso(weight.day)),
    })))
}

pub fn log_body_fat(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    let percent = parse::number(&args["percent"]).filter(|percent| (2.0..=75.0).contains(percent));
    let percent = percent.ok_or_else(|| invalid(t!("percent must be between 2 and 75.")))?;
    let at = past_moment(args, now)?;
    let fat = BodyFat {
        id: new_id(),
        at,
        fraction: percent / 100.0,
        day: days::day_of(at),
    };
    tx.put(&fat)?;
    sync_profile(tx)?;
    let text = parse::amount_text(tenth(percent));
    tx.label(t!("Logged body fat of {text}%"));
    Ok(ok(json!({
        "entry_id": fat.id, "percent": num(tenth(percent)), "summary": t!("Log body fat of {text}% on {}", days::iso(fat.day)),
    })))
}

pub fn log_measurement(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    let site =
        parse::string(&args["site"]).and_then(|name| SITES.iter().find(|site| site.0 == name));
    let (site, label) = *site.ok_or_else(|| invalid(t!("Unknown site.")))?;
    let cm = match (parse::number(&args["value"]), args["unit"].as_str()) {
        (Some(value), Some("cm")) => Some(value),
        (Some(value), Some("in")) => Some(value * 2.54),
        _ => None,
    };
    let cm = cm
        .filter(|cm| (10.0..=250.0).contains(cm))
        .ok_or_else(|| invalid(t!("Give a value from 10 to 250 cm with unit cm or in.")))?;
    let at = past_moment(args, now)?;
    let day = days::day_of(at);
    // One entry a day holds every site measured on it.
    let same_day = tx
        .data
        .measurements
        .iter()
        .rev()
        .find(|it| it.day == day)
        .cloned();
    let mut entry = same_day.unwrap_or_else(|| Measurement {
        id: new_id(),
        at,
        sites: Default::default(),
        day,
    });
    entry.sites.insert(site.into(), cm);
    tx.put(&entry)?;
    tx.label(t!("Logged {label}"));
    Ok(ok(
        json!({ "entry_id": entry.id, "site": site, "cm": num(tenth(cm)), "date": days::iso(day) }),
    ))
}

struct Listed {
    id: String,
    day: NaiveDate,
    at: Option<i64>,
    values: Value,
    title: String,
}

fn entries(data: &Data, kind: &str, now: &Now) -> Option<Vec<Listed>> {
    let row = |id: &str, at: i64, values: Value, title: String| Listed {
        id: id.into(),
        day: days::day_of(at),
        at: Some(at),
        values,
        title,
    };
    Some(match kind {
        "water" => data
            .water
            .iter()
            .map(|it| {
                row(
                    &it.id,
                    it.at,
                    json!({ "ml": it.ml }),
                    t!("{} of water", water_text(data, it.ml)),
                )
            })
            .collect(),
        "weight" => data
            .weights
            .iter()
            .map(|it| {
                row(
                    &it.id,
                    it.at,
                    json!({ "kg": num(tenth(it.kg)) }),
                    weight_text(data, it.kg),
                )
            })
            .collect(),
        "body_fat" => {
            let percent = |it: &BodyFat| tenth(it.fraction * 100.0);
            let list = data.body_fat.iter();
            list.map(|it| {
                row(
                    &it.id,
                    it.at,
                    json!({ "percent": num(percent(it)) }),
                    t!("body fat of {}%", percent(it)),
                )
            })
            .collect()
        }
        "measurement" => {
            // A row for each site, so one can be changed or deleted without the others.
            let mut list = Vec::new();
            for it in &data.measurements {
                for (site, cm) in &it.sites {
                    let id = if it.sites.len() == 1 {
                        it.id.clone()
                    } else {
                        format!("{}.{site}", it.id)
                    };
                    let mut values = json!({ "site": site, "cm": num(tenth(*cm)) });
                    values[format!("{site}_cm")] = num(tenth(*cm));
                    list.push(row(&id, it.at, values, t!("a measurement")));
                }
            }
            list
        }
        "fast" => {
            let list = data.fasts.iter();
            list.map(|it| {
                let minutes = it.minutes(now.timestamp_millis());
                let values = json!({
                    "hours": num(tenth(minutes as f64 / 60.0)), "goal_hours": num(it.goal as f64 / 60.0), "running": it.end.is_none(),
                });
                row(&it.id, it.start, values, t!("a fast of {}", duration_text(minutes)))
            })
            .collect()
        }
        "workout_exercise" if data.on("workout_diary") => {
            let mut list = Vec::new();
            for plan in &data.workouts {
                let Some(day) = days::parse(&plan.id) else {
                    continue;
                };
                list.extend(plan.exercises.iter().map(|it| Listed {
                    id: it.id.clone(),
                    day,
                    at: None,
                    values: json!({ "name": it.name, "sets": it.sets.len() }),
                    title: it.name.clone(),
                }));
            }
            list
        }
        _ => return None,
    })
}

fn listed(data: &Data, args: &Value, now: &Now) -> Result<(String, Vec<Listed>), Stop> {
    let kind = args["kind"].as_str().unwrap_or_default();
    entries(data, kind, now)
        .map(|list| (kind.to_string(), list))
        .ok_or_else(|| invalid(t!("Unknown kind.")))
}

pub fn list_entries(data: &Data, args: &Value, now: &Now) -> Answer {
    let (kind, all) = listed(data, args, now)?;
    let range = parse::day(&args["from"], now)
        .ok()
        .flatten()
        .zip(parse::day(&args["to"], now).ok().flatten());
    let (from, to) = range
        .filter(|(from, to)| from <= to)
        .ok_or_else(|| invalid(t!("from and to must be yyyy-MM-dd, with from first.")))?;
    let mut found: Vec<Listed> = all
        .into_iter()
        .filter(|it| it.day >= from && it.day <= to)
        .collect();
    found.sort_by_key(|it| std::cmp::Reverse((it.day, it.at)));
    let count = found.len();
    let rows: Vec<Value> = found
        .into_iter()
        .take(LISTED)
        .map(|it| {
            let mut row = it.values;
            row["entry_id"] = it.id.into();
            row["date"] = days::iso(it.day).into();
            if let Some(at) = it.at {
                row["time"] = days::clock(at).into();
            }
            row
        })
        .collect();
    Ok(ok(json!({ "kind": kind, "count": count, "entries": rows })))
}

/// `<entry>.<site>` names one site of an entry that has several.
pub fn site_id(id: &str) -> (&str, Option<&str>) {
    id.split_once('.')
        .map_or((id, None), |(id, site)| (id, Some(site)))
}

fn delete<T: Record>(tx: &mut Tx, id: &str) -> Result<(), Stop> {
    Ok(tx.delete::<T>(id)?)
}

pub fn delete_entry(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    let (kind, all) = listed(tx.data, args, now)?;
    let id = parse::string(&args["entry_id"]).unwrap_or_default();
    let found = all.into_iter().find(|it| it.id.eq_ignore_ascii_case(&id));
    let entry = found.ok_or_else(|| not_found(t!("No {kind} entry has that entry_id.")))?;
    match kind.as_str() {
        "water" => delete::<Water>(tx, &entry.id)?,
        "weight" => delete::<Weight>(tx, &entry.id)?,
        "body_fat" => delete::<BodyFat>(tx, &entry.id)?,
        "measurement" => {
            let (id, site) = site_id(&entry.id);
            let mut it = tx.data.find::<Measurement>(id).cloned().unwrap_or_default();
            it.sites
                .retain(|name, _| site.is_some_and(|site| site != name));
            if it.sites.is_empty() {
                delete::<Measurement>(tx, id)?
            } else {
                tx.put(&it)?
            }
        }
        "fast" => delete::<Fast>(tx, &entry.id)?,
        _ => {
            let day = days::iso(entry.day);
            let mut plan = tx
                .data
                .find::<DayPlan>(&day)
                .cloned()
                .ok_or_else(|| no("not_found", t!("That day has no workout.")))?;
            plan.exercises.retain(|exercise| exercise.id != entry.id);
            crate::workouts::save_plan(tx, plan, now)?;
        }
    }
    if kind == "weight" || kind == "body_fat" {
        sync_profile(tx)?;
    }
    tx.label(t!("Deleted {}", entry.title));
    Ok(ok(json!({ "deleted_entry_id": entry.id })))
}
