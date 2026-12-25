//! Food with every field, copying and moving it, saved meals and foods that repeat.
use chrono::{DateTime, Local, NaiveDate, NaiveDateTime, NaiveTime};
use fud_types::{Value, json, ok, t};

use crate::{
    days::{self, Now},
    diary::{DAYS_AHEAD, beyond_planning, invalid, not_found},
    food::{self, Answer},
    model::{
        Favorite, Food, Ingredient, MEALS, Repeating, SOURCES, Saved, ServingUnit, is_gram, new_id,
    },
    nutrients,
    parse::{self, num},
    store::{Data, Stop, Tx},
};

const CATCH_UP: i64 = 30;
const PLANNABLE: std::ops::RangeInclusive<i64> = -36_500..=DAYS_AHEAD;

fn bad_date() -> Stop {
    invalid(t!("That day or time can't be read."))
}

/// The moment `date` and `time`, or `at` with its offset, name.
fn when(args: &Value, now: &Now) -> Result<Option<i64>, Stop> {
    let day = parse::day(&args["date"], now).map_err(|_| bad_date())?;
    let time = parse::time(&args["time"]).map_err(|_| bad_date())?;
    let at = match (day, time, parse::string(&args["at"])) {
        (Some(day), Some(time), _) => days::at(day, time),
        (day, time, Some(at)) => {
            let at = moment(&at)?;
            let time = time.unwrap_or_else(|| days::local(at).time());
            if day.is_none() && args["time"].is_null() {
                at
            } else {
                days::at(day.unwrap_or_else(|| days::day_of(at)), time)
            }
        }
        (None, None, None) => return Ok(None),
        (day, time, None) => parse::log_time(day.unwrap_or_else(|| now.date_naive()), time, now),
    };
    check_day(days::day_of(at), now)?;
    Ok(Some(at))
}

pub fn moment(text: &str) -> Result<i64, Stop> {
    if let Ok(at) = DateTime::parse_from_rfc3339(text) {
        return Ok(at.with_timezone(&Local).timestamp_millis());
    }
    let local = ["%Y-%m-%dT%H:%M:%S", "%Y-%m-%dT%H:%M"]
        .iter()
        .find_map(|form| NaiveDateTime::parse_from_str(text, form).ok());
    local
        .map(|at| days::at(at.date(), at.time()))
        .ok_or_else(bad_date)
}

fn check_day(day: NaiveDate, now: &Now) -> Result<(), Stop> {
    let ahead = days::between(now.date_naive(), day);
    if PLANNABLE.contains(&ahead) {
        Ok(())
    } else if ahead > 0 {
        Err(beyond_planning())
    } else {
        Err(bad_date())
    }
}

fn meal(args: &Value) -> Result<Option<&'static str>, Stop> {
    match &args["meal"] {
        Value::Null => Ok(None),
        value => parse::meal(value)
            .map(Some)
            .ok_or_else(|| invalid(t!("meal must be breakfast, lunch, dinner or snack."))),
    }
}

fn photo_id(value: &Value) -> Option<String> {
    let id = parse::string(value)?.rsplit('/').next()?.to_string();
    (!id.is_empty()).then_some(id)
}

/// A new amount, unless it is the old one as a screen shows it.
fn updated(old: f64, new: f64, slack: f64) -> f64 {
    if (old - new).abs() <= slack { old } else { new }
}

/// Puts the fields of a full food (see CONTRACT.md) that are given into `food`.
pub fn read_into(food: &mut Food, given: &Value) -> Result<(), String> {
    let has = |key: &str| given.get(key).is_some();
    let amount = |value: &Value, label: &str, most: f64| match parse::number(value) {
        Some(amount) if (0.0..=most).contains(&amount) => Ok(amount),
        None if value.is_null() || value == "" => Ok(0.0),
        _ => Err(t!("{label} must be between 0 and {most}.")),
    };
    if has("name") {
        food.name = parse::first_chars(
            &parse::string(&given["name"]).ok_or_else(|| t!("Give the food a name."))?,
            120,
        );
    }
    if food.name.is_empty() {
        return Err(t!("Give the food a name."));
    }
    if has("calories") {
        food.calories = amount(&given["calories"], "Calories", 20_000.0)?.round() as i64;
    }
    for (key, label, field) in [
        ("protein", "Protein", &mut food.protein),
        ("carbs", "Carbs", &mut food.carbs),
        ("fat", "Fat", &mut food.fat),
    ] {
        if has(key) {
            *field = updated(*field, amount(&given[key], label, 2000.0)?, 0.0501);
        }
    }
    if has("brand") {
        food.brand = parse::string(&given["brand"]).map(|brand| parse::first_chars(&brand, 120));
    }
    if has("note") {
        food.note = parse::string(&given["note"]).map(|note| parse::first_chars(&note, 2000));
    }
    if has("barcode") {
        food.barcode = parse::string(&given["barcode"]);
    }
    if has("emoji") {
        food.emoji = food::read_emoji(&given["emoji"]);
    }
    if has("grams") {
        let grams = amount(&given["grams"], "Grams", 100_000.0)?;
        food.grams = (grams > 0.0).then(|| updated(food.grams.unwrap_or(0.0), grams, 0.0501));
    }
    if let Some(serving) = given.get("serving").filter(|serving| serving.is_object()) {
        let unit = parse::string(&serving["unit"]).map(|unit| parse::first_chars(&unit, 60));
        let quantity = parse::number(&serving["amount"])
            .filter(|amount| *amount > 0.0 && *amount <= 100_000.0);
        if let (Some(unit), Some(quantity)) = (unit, quantity) {
            if is_gram(&unit) && food.grams.is_none() {
                food.grams = Some(quantity);
            }
            food.unit = Some(unit);
            food.quantity = Some(quantity);
        }
        if let Some(options) = serving["options"].as_array() {
            let option = |one: &Value| {
                Some(ServingUnit {
                    unit: parse::string(&one["unit"])?,
                    grams: parse::number(&one["grams"]).filter(|grams| *grams > 0.0)?,
                })
            };
            food.units = options.iter().filter_map(option).take(30).collect();
        }
    }
    if has("nutrients") {
        let rows = given["nutrients"]
            .as_array()
            .into_iter()
            .flatten()
            .map(|row| (row["key"].as_str().unwrap_or_default(), &row["value"]));
        let pairs = given["nutrients"]
            .as_object()
            .into_iter()
            .flatten()
            .map(|(key, value)| (key.as_str(), value));
        let map: serde_json::Map<String, Value> = rows
            .chain(pairs)
            .map(|(key, value)| (key.into(), value.clone()))
            .collect();
        let mut amounts = food::read_nutrients(&map.into())?;
        let known = amounts.clone();
        for (key, amount) in &mut amounts {
            let Some(old) = food.nutrients.get(key) else {
                continue;
            };
            let shown = if *old < 1.0 { 0.000_501 } else { 0.0501 };
            *amount = updated(*old, *amount, shown);
        }
        // An estimate stays marked as one until it is changed.
        for nutrient in &nutrients::ALL {
            let mark = nutrients::estimate_mark(nutrient);
            if known.contains_key(nutrient.key)
                && food.nutrients.get(nutrient.key) == amounts.get(nutrient.key)
                && let Some(value) = food.nutrients.get(&mark)
            {
                amounts.insert(mark, *value);
            }
        }
        for key in given["estimated"]
            .as_array()
            .into_iter()
            .flatten()
            .filter_map(Value::as_str)
        {
            if let Some(nutrient) =
                nutrients::find(key).filter(|nutrient| amounts.contains_key(nutrient.key))
            {
                amounts.insert(nutrients::estimate_mark(nutrient), 1.0);
            }
        }
        food.nutrients = amounts;
    }
    if let Some(items) = given["ingredients"].as_array() {
        let item = |item: &Value| {
            let name = parse::string(&item["name"])?;
            let read = |key: &str| {
                parse::number(&item[key])
                    .filter(|amount| (0.0..=100_000.0).contains(amount))
                    .unwrap_or(0.0)
            };
            Some(Ingredient {
                name: parse::first_chars(&name, 120),
                grams: read("grams"),
                calories: read("calories").round() as i64,
                protein: read("protein"),
                carbs: read("carbs"),
                fat: read("fat"),
                emoji: food::read_emoji(&item["emoji"]),
            })
        };
        food.ingredients = items.iter().filter_map(item).take(100).collect();
    }
    if let Some(list) = given["allergens"].as_array() {
        food.allergens = list.iter().filter_map(parse::string).take(40).collect();
    }
    if has("photo") {
        food.photos = photo_id(&given["photo"])
            .into_iter()
            .chain(food.photos.iter().skip(1).cloned())
            .collect();
    }
    if let Some(list) = given["photos"].as_array() {
        food.photos = list.iter().filter_map(photo_id).take(8).collect();
    }
    if let Some(source) =
        parse::string(&given["source"]).filter(|source| SOURCES.contains(&source.as_str()))
    {
        food.source = source;
    }
    Ok(())
}

fn read_foods(args: &Value) -> Result<Vec<Food>, Stop> {
    let one = args["food"]
        .is_object()
        .then(|| std::slice::from_ref(&args["food"]));
    let list = one
        .or_else(|| args["foods"].as_array().map(Vec::as_slice))
        .filter(|list| (1..=50).contains(&list.len()));
    let list = list.ok_or_else(|| invalid(t!("Give 1 to 50 foods.")))?;
    let source = parse::string(&args["source"])
        .filter(|source| SOURCES.contains(&source.as_str()))
        .unwrap_or_else(|| "manual".into());
    let photo = photo_id(&args["photo"]);
    let read = |given: &Value| {
        let mut food = Food {
            id: new_id(),
            source: source.clone(),
            photos: photo.clone().into_iter().collect(),
            ..Food::default()
        };
        read_into(&mut food, given).map(|()| food).map_err(invalid)
    };
    list.iter().map(read).collect()
}

fn logged_answer(tx: &mut Tx, foods: &[Food], now: &Now) -> Answer {
    let (first, planned) = (&foods[0], foods[0].day > now.date_naive());
    tx.label(match (foods.len(), planned) {
        (1, false) => t!("Logged {}", first.name),
        (1, true) => t!("Planned {}", first.name),
        (count, false) => t!("Logged {count} foods"),
        (count, true) => t!("Planned {count} foods"),
    });
    let ids: Vec<&str> = foods.iter().map(|food| food.id.as_str()).collect();
    Ok(ok(json!({
        "ids": ids, "entry_ids": ids, "meal": first.meal, "date": days::iso(first.day), "planned": planned,
        "day_totals": tx.data.totals_answer(first.day, now),
    })))
}

pub fn log_foods(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    let foods = read_foods(args)?;
    let at = when(args, now)?.unwrap_or_else(|| now.timestamp_millis());
    let day = days::day_of(at);
    food::check_fast(tx.data, day, now)?;
    let meal = meal(args)?.unwrap_or_else(|| tx.data.meal_at(days::minute_of_day(at)));
    let foods: Vec<Food> = foods
        .into_iter()
        .map(|food| Food {
            at,
            day,
            meal: meal.into(),
            ..food
        })
        .collect();
    for food in &foods {
        tx.put(food)?;
    }
    logged_answer(tx, &foods, now)
}

/// Moves a food to another day, meal or time when those are given.
fn put_at(food: &mut Food, args: &Value, now: &Now) -> Result<(), Stop> {
    if let Some(meal) = meal(args)? {
        food.meal = meal.into();
    }
    let mut args = args.clone();
    if args["at"].is_null() && args["time"].is_null() && !args["date"].is_null() {
        args["time"] = days::clock(food.at).into();
    }
    if args["date"].is_null() && args["at"].is_null() && !args["time"].is_null() {
        args["date"] = days::iso(food.day).into();
    }
    let day = parse::day(&args["date"], now).map_err(|_| bad_date())?;
    let time = parse::time(&args["time"]).map_err(|_| bad_date())?;
    // The same minute as before keeps its seconds, and an imported food may lie further ahead.
    if day == Some(food.day)
        && time.is_some_and(|time| time.format("%H:%M").to_string() == days::clock(food.at))
    {
        return Ok(());
    }
    if let Some(at) = when(&args, now)? {
        food.at = at;
        food.day = days::day_of(at);
    }
    Ok(())
}

fn id_of(args: &Value) -> Value {
    ["id", "entry_id"]
        .iter()
        .map(|key| &args[*key])
        .find(|value| !value.is_null())
        .cloned()
        .unwrap_or(Value::Null)
}

pub fn edit_food(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    let old = food::logged(tx.data, &id_of(args))?;
    let mut food = old.clone();
    read_into(&mut food, args).map_err(invalid)?;
    put_at(&mut food, args, now)?;
    if food.day != old.day {
        food::check_fast(tx.data, food.day, now)?;
    }
    tx.put(&food)?;
    tx.label(t!("Changed {}", food.name));
    Ok(ok(
        json!({ "id": food.id, "entry": crate::diary::food_answer(&food) }),
    ))
}

pub fn move_food(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    let old = food::logged(tx.data, &id_of(args))?;
    let mut food = old.clone();
    put_at(&mut food, args, now)?;
    if food.day != old.day {
        food::check_fast(tx.data, food.day, now)?;
    }
    tx.put(&food)?;
    tx.label(t!("Moved {}", food.name));
    Ok(ok(
        json!({ "id": food.id, "entry": crate::diary::food_answer(&food) }),
    ))
}

/// A copy to today is eaten now. On other days it keeps its time, and its meal unless one is given.
pub fn copy_foods(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    let ids = args["ids"]
        .as_array()
        .filter(|ids| (1..=200).contains(&ids.len()));
    let ids = ids.ok_or_else(|| invalid(t!("Choose what to copy.")))?;
    let today = now.date_naive();
    let day = parse::day(&args["date"], now)
        .map_err(|_| bad_date())?
        .unwrap_or(today);
    check_day(day, now)?;
    food::check_fast(tx.data, day, now)?;
    let time = parse::time(&args["time"]).map_err(|_| bad_date())?;
    let meal = meal(args)?;
    let mut copies = Vec::new();
    for id in ids {
        let id = parse::string(id).unwrap_or_default();
        let source = food::saved_food(tx.data, &id)
            .ok_or_else(|| not_found(t!("That food isn't in the diary any more.")))?;
        let at = match time {
            Some(time) => days::at(day, time),
            None if day == today || source.at == 0 => parse::log_time(day, None, now),
            None => days::at(day, days::local(source.at).time()),
        };
        let own = MEALS.into_iter().find(|meal| *meal == source.meal);
        let meal = meal
            .or(own)
            .unwrap_or_else(|| tx.data.meal_at(days::minute_of_day(at)));
        copies.push(source.logged_again(at, meal));
    }
    for copy in &copies {
        tx.put(copy)?;
    }
    logged_answer(tx, &copies, now)
}

/// Several foods as one, each an ingredient of it.
fn together(foods: &[Food], name: Option<String>) -> Food {
    let mut meal = foods[0].clone();
    if let [_, others @ ..] = foods
        && !others.is_empty()
    {
        let sum = |read: fn(&Food) -> f64| foods.iter().map(read).sum::<f64>();
        meal.name = foods
            .iter()
            .map(|food| food.name.as_str())
            .collect::<Vec<_>>()
            .join(", ");
        meal.calories = foods.iter().map(|food| food.calories).sum();
        (meal.protein, meal.carbs, meal.fat) = (
            sum(|food| food.protein),
            sum(|food| food.carbs),
            sum(|food| food.fat),
        );
        meal.grams = foods.iter().map(|food| food.grams).sum();
        meal.unit = Some(t!("serving"));
        meal.quantity = Some(1.0);
        (meal.brand, meal.barcode, meal.note) = (None, None, None);
        for food in others {
            for (key, amount) in &food.nutrients {
                let sum = meal.nutrients.entry(key.clone()).or_insert(0.0);
                *sum = if nutrients::is_estimate_mark(key) {
                    *amount
                } else {
                    *sum + amount
                };
            }
            meal.photos.extend(
                food.photos
                    .iter()
                    .filter(|photo| !foods[0].photos.contains(photo))
                    .cloned(),
            );
            meal.allergens.extend(
                food.allergens
                    .iter()
                    .filter(|one| !foods[0].allergens.contains(one))
                    .cloned(),
            );
        }
        meal.ingredients = foods
            .iter()
            .map(|food| Ingredient {
                name: food.name.clone(),
                grams: food.grams.unwrap_or(0.0),
                calories: food.calories,
                protein: food.protein,
                carbs: food.carbs,
                fat: food.fat,
                emoji: food.emoji.clone(),
            })
            .collect();
    }
    if let Some(name) = name {
        meal.name = parse::first_chars(&name, 120);
    }
    meal
}

/// `{name, foods}` or `{name, ids}`; an `id` of a saved meal changes that one.
pub fn save_meal(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    let id = parse::string(&args["id"]);
    let known = id
        .as_deref()
        .and_then(|id| id.strip_prefix("meal-"))
        .and_then(|id| tx.data.find::<Saved>(id))
        .cloned();
    let ids: Vec<String> = args["ids"]
        .as_array()
        .into_iter()
        .flatten()
        .filter_map(parse::string)
        .collect();
    let mut foods = if args["foods"].is_array() || args["food"].is_object() {
        read_foods(args)?
    } else {
        let ids = if ids.is_empty() {
            id.clone().into_iter().collect()
        } else {
            ids
        };
        ids.iter()
            .filter_map(|id| food::saved_food(tx.data, id))
            .collect()
    };
    if foods.is_empty() {
        return Err(invalid(t!("Choose what the meal is made of.")));
    }
    // The picture and barcode aren't sent back by the food screen.
    if let ([food], Some(source)) = (
        foods.as_mut_slice(),
        id.as_deref().and_then(|id| food::saved_food(tx.data, id)),
    ) && food.photos.is_empty()
    {
        food.photos = source.photos;
    }
    let food = Food {
        id: new_id(),
        at: 0,
        repeating: None,
        day: days::day_of(0),
        ..together(&foods, parse::string(&args["name"]))
    };
    let saved = Saved {
        id: known.as_ref().map_or_else(new_id, |known| known.id.clone()),
        added: known.map_or_else(|| now.timestamp_millis(), |known| known.added),
        food,
    };
    tx.put(&saved)?;
    tx.label(t!("Saved {}", saved.food.name));
    Ok(ok(
        json!({ "id": format!("meal-{}", saved.id), "name": saved.food.name }),
    ))
}

pub fn delete_saved(tx: &mut Tx, args: &Value) -> Answer {
    let id = parse::string(&id_of(args)).unwrap_or_default();
    let food = food::saved_food(tx.data, &id)
        .ok_or_else(|| not_found(t!("That food isn't saved any more.")))?;
    if let Some(id) = id.strip_prefix("meal-") {
        let id = tx
            .data
            .find::<Saved>(id)
            .map(|saved| saved.id.clone())
            .unwrap_or_default();
        tx.delete::<Saved>(&id)?;
    } else if let Some(id) = id.strip_prefix("favorite-") {
        let id = tx
            .data
            .find::<Favorite>(id)
            .map(|saved| saved.0.id.clone())
            .unwrap_or_default();
        tx.delete::<Favorite>(&id)?;
    } else {
        return Err(invalid(t!(
            "Only favorites and saved meals can be removed here."
        )));
    }
    tx.label(t!("Removed {}", food.name));
    Ok(ok(json!({ "id": id })))
}

// Foods that log themselves

pub fn row(it: &Repeating) -> Value {
    json!({
        "id": it.id, "name": it.food.name, "emoji": it.food.emoji, "calories": it.food.calories, "meal": it.food.meal,
        "weekdays": it.weekdays, "minute": it.minute, "time": days::minutes_text(it.minute), "paused": it.paused, "skipped": it.skipped,
    })
}

fn before_first(minute: i64, now: &Now) -> NaiveDate {
    let today = now.date_naive();
    if days::minute_of_day(now.timestamp_millis()) >= minute {
        today
    } else {
        days::add(today, -1)
    }
}

fn restart(it: &mut Repeating, now: &Now) {
    let start = days::iso(before_first(it.minute, now));
    it.last = it.last.clone().max(start);
    it.skipped.retain(|day| {
        *day > it.last
            && days::parse(day).is_some_and(|day| it.weekdays.contains(&days::weekday(day)))
    });
}

pub fn next_day(it: &Repeating, now: &Now) -> Option<NaiveDate> {
    let today = now.date_naive();
    let after = days::parse(&it.last).map_or(today, |last| days::add(last, 1));
    let mut day = after.max(today);
    if day == today && days::minute_of_day(now.timestamp_millis()) >= it.minute {
        day = days::add(today, 1);
    }
    (0..366).map(|ahead| days::add(day, ahead)).find(|day| {
        it.weekdays.contains(&days::weekday(*day)) && !it.skipped.contains(&days::iso(*day))
    })
}

/// `{id, weekdays, minute|time, meal?}` with a logged food or a repeating one, or one of `{id, paused}`,
/// `{id, skip:true}`, `{id, unskip:"yyyy-MM-dd"}`, `{id, delete:true}`.
pub fn repeat_food(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    let id = parse::string(&id_of(args)).unwrap_or_default();
    let food = food::saved_food(tx.data, &id);
    let is_it = |it: &&Repeating| {
        it.id.eq_ignore_ascii_case(&id)
            || food
                .as_ref()
                .filter(|food| food.at != 0)
                .is_some_and(|food| {
                    food.repeating.as_ref() == Some(&it.id) || it.source.as_ref() == Some(&food.id)
                })
    };
    let known = tx.data.repeating.iter().find(is_it).cloned();
    let gone = || not_found(t!("That food doesn't repeat any more."));
    if args["delete"] == true || args["remove"] == true {
        let it = known.ok_or_else(gone)?;
        tx.delete::<Repeating>(&it.id)?;
        tx.label(t!("{} doesn't repeat any more", it.food.name));
        return Ok(ok(json!({ "id": it.id })));
    }
    let mut skipped_day = None;
    let mut it = if let Some(paused) = parse::boolean(&args["paused"]) {
        let mut it = known.ok_or_else(gone)?;
        if it.paused && !paused {
            restart(&mut it, now);
        }
        it.paused = paused;
        it
    } else if args["skip"] == true {
        let mut it = known.ok_or_else(gone)?;
        let day = next_day(&it, now)
            .filter(|_| !it.paused)
            .ok_or_else(|| invalid(t!("There is no next time to skip.")))?;
        it.skipped.push(days::iso(day));
        skipped_day = Some(days::iso(day));
        it
    } else if let Some(day) = parse::string(&args["unskip"]) {
        let mut it = known.ok_or_else(gone)?;
        it.skipped.retain(|skipped| *skipped != day);
        it
    } else {
        let weekdays = match args["weekdays"].as_array() {
            Some(list) => {
                let mut list: Vec<i64> = list
                    .iter()
                    .filter_map(Value::as_i64)
                    .filter(|day| (1..=7).contains(day))
                    .collect();
                list.sort_unstable();
                list.dedup();
                list
            }
            None => known
                .as_ref()
                .map_or_else(|| (1..=7).collect(), |it| it.weekdays.clone()),
        };
        if weekdays.is_empty() {
            return Err(invalid(t!("Choose at least one day.")));
        }
        let minute = match parse::time(&args["time"]) {
            Ok(Some(time)) => Some(i64::from(
                chrono::Timelike::num_seconds_from_midnight(&time) / 60,
            )),
            _ => parse::number(&args["minute"]).map(|minute| (minute as i64).clamp(0, 1439)),
        };
        let usual = known.as_ref().map(|it| it.minute).or_else(|| {
            food.as_ref()
                .filter(|food| food.at != 0)
                .map(|food| days::minute_of_day(food.at))
        });
        let minute = minute.or(usual).unwrap_or(480);
        let mut it = match known {
            Some(mut it) => {
                if it.weekdays != weekdays || it.minute != minute {
                    (it.weekdays, it.minute) = (weekdays, minute);
                    restart(&mut it, now);
                }
                it
            }
            None => {
                let food =
                    food.ok_or_else(|| not_found(t!("That food isn't in the diary any more.")))?;
                Repeating {
                    id: new_id(),
                    source: (food.at != 0).then(|| food.id.clone()),
                    food: Food {
                        repeating: None,
                        ..food
                    },
                    weekdays,
                    minute,
                    paused: false,
                    skipped: Vec::new(),
                    last: days::iso(before_first(minute, now)),
                }
            }
        };
        if let Some(meal) = meal(args)? {
            it.food.meal = meal.into();
        }
        it
    };
    it.skipped.sort();
    tx.put(&it)?;
    log_due(tx, now)?;
    tx.label(t!("Changed how {} repeats", it.food.name));
    let next = next_day(&it, now).filter(|_| !it.paused).map(days::iso);
    Ok(ok(
        json!({ "repeat": row(&it), "next": next, "skipped": skipped_day }),
    ))
}

fn due(it: &Repeating, now: &Now) -> Vec<NaiveDate> {
    let today = now.date_naive();
    let last = days::parse(&it.last)
        .unwrap_or(today)
        .max(days::add(today, -CATCH_UP - 1));
    if it.paused || last >= today {
        return Vec::new();
    }
    let minute = days::minute_of_day(now.timestamp_millis());
    (1..=days::between(last, today))
        .map(|ahead| days::add(last, ahead))
        .filter(|day| {
            it.weekdays.contains(&days::weekday(*day))
                && !it.skipped.contains(&days::iso(*day))
                && (*day < today || minute >= it.minute)
        })
        .collect()
}

pub fn is_due(data: &Data, now: &Now) -> bool {
    data.repeating.iter().any(|it| !due(it, now).is_empty())
}

/// Logs what repeats, also for up to 30 days the app wasn't open. Never twice on one day.
pub fn log_due(tx: &mut Tx, now: &Now) -> Result<usize, Stop> {
    let mut added = 0;
    for mut it in tx.data.repeating.clone() {
        let days = due(&it, now);
        let Some(last) = days.last() else { continue };
        for day in &days {
            if tx
                .data
                .foods_on(*day)
                .iter()
                .any(|food| food.repeating.as_ref() == Some(&it.id))
            {
                continue;
            }
            let time = NaiveTime::from_num_seconds_from_midnight_opt(
                it.minute.clamp(0, 1439) as u32 * 60,
                0,
            )
            .unwrap_or_default();
            let mut entry = it.food.logged_again(days::at(*day, time), &it.food.meal);
            entry.repeating = Some(it.id.clone());
            tx.put(&entry)?;
            added += 1;
        }
        it.last = days::iso(*last);
        it.skipped.retain(|day| *day > it.last);
        tx.put(&it)?;
    }
    Ok(added)
}

pub fn water_presets(tx: &mut Tx, args: &Value) -> Answer {
    let list = ["presets", "amounts", "value"]
        .iter()
        .map(|key| &args[*key])
        .find(|value| value.is_array())
        .unwrap_or(&Value::Null);
    let list: Value = list
        .as_array()
        .into_iter()
        .flatten()
        .map(|one| {
            if one.is_object() {
                one["ml"].clone()
            } else {
                one.clone()
            }
        })
        .collect();
    let saved = crate::person::set(tx, "water_presets", &list)?;
    Ok(ok(json!({ "presets": saved })))
}

/// Changes one weight, body fat, measurement, water or fast: `{kind, entry_id, value, date?, time?, site?}`,
/// for a fast `{startedAt, endedAt, goalHours}`. Values are kg, percent, cm and ml.
pub fn edit_entry(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    use crate::model::{BodyFat, Fast, Measurement, SITES, Water, Weight};
    let id = parse::string(&args["entry_id"])
        .or_else(|| parse::string(&args["id"]))
        .unwrap_or_default();
    let kind = args["kind"].as_str().unwrap_or_default();
    let gone = || not_found(t!("That entry isn't in the diary any more."));
    let value = |least: f64, most: f64| match &args["value"] {
        Value::Null => Ok(None),
        value => match parse::number(value) {
            Some(value) if (least..=most).contains(&value) => Ok(Some(value)),
            _ => Err(invalid(t!("The value must be between {least} and {most}."))),
        },
    };
    let at = |old: i64| -> Result<i64, Stop> {
        let day = parse::day(&args["date"], now)
            .map_err(|_| bad_date())?
            .unwrap_or_else(|| days::day_of(old));
        let time = parse::time(&args["time"]).map_err(|_| bad_date())?;
        if day == days::day_of(old) && time.is_none() {
            return Ok(old);
        }
        let at = days::at(day, time.unwrap_or_else(|| days::local(old).time()));
        // A later clock time on today is only the old entry's, so it counts as now.
        let at = if time.is_none() && day == now.date_naive() {
            at.min(now.timestamp_millis())
        } else {
            at
        };
        if at > now.timestamp_millis() + 60_000 {
            Err(invalid(t!("That time hasn't come yet.")))
        } else {
            Ok(at)
        }
    };
    match kind {
        "weight" => {
            let mut it = tx.data.find::<Weight>(&id).cloned().ok_or_else(gone)?;
            it.kg = value(20.0, 500.0)?.unwrap_or(it.kg);
            it.at = at(it.at)?;
            tx.put(&it)?;
        }
        "body_fat" => {
            let mut it = tx.data.find::<BodyFat>(&id).cloned().ok_or_else(gone)?;
            it.fraction = value(2.0, 75.0)?.map_or(it.fraction, |percent| percent / 100.0);
            it.at = at(it.at)?;
            tx.put(&it)?;
        }
        "water" => {
            let mut it = tx.data.find::<Water>(&id).cloned().ok_or_else(gone)?;
            it.ml = value(1.0, 10_000.0)?.map_or(it.ml, |ml| ml.round() as i64);
            it.at = at(it.at)?;
            tx.put(&it)?;
        }
        "measurement" => {
            let (id, named) = crate::body::site_id(&id);
            let mut it = tx.data.find::<Measurement>(id).cloned().ok_or_else(gone)?;
            let site = parse::string(&args["site"])
                .or_else(|| named.map(String::from))
                .or_else(|| it.sites.keys().next().cloned())
                .unwrap_or_default();
            if !SITES.iter().any(|known| known.0 == site) {
                return Err(invalid(t!("Unknown site.")));
            }
            let old = named.unwrap_or(&site).to_string();
            let cm = value(10.0, 250.0)?
                .or_else(|| it.cm(&old))
                .ok_or_else(|| invalid(t!("Write a number.")))?;
            let at = at(it.at)?;
            if at != it.at && it.sites.len() > 1 {
                // The others were measured on the old day.
                it.sites.remove(&old);
                tx.put(&it)?;
                tx.put(&Measurement {
                    id: new_id(),
                    at,
                    day: days::day_of(at),
                    sites: [(site, cm)].into(),
                })?;
            } else {
                it.sites.remove(&old);
                it.sites.insert(site, cm);
                it.at = at;
                tx.put(&it)?;
            }
        }
        "fast" => {
            let mut it = tx.data.find::<Fast>(&id).cloned().ok_or_else(gone)?;
            if let Some(start) = parse::string(&args["startedAt"]) {
                it.start = moment(&start)?;
            }
            if let Some(end) = parse::string(&args["endedAt"]) {
                it.end = Some(moment(&end)?);
            }
            if let Some(hours) =
                parse::number(&args["goalHours"]).filter(|hours| (1.0..=168.0).contains(hours))
            {
                it.goal = (hours * 60.0).round() as i64;
            }
            let latest = now.timestamp_millis() + 60_000;
            if it.start > latest || it.end.is_some_and(|end| end > latest || end <= it.start) {
                return Err(invalid(t!(
                    "A fast has to end after it started, and not later than now."
                )));
            }
            if tx
                .data
                .fasts
                .iter()
                .any(|other| other.id != it.id && other.overlaps(&it))
            {
                return Err(invalid(t!("Another fast is in that time already.")));
            }
            tx.put(&it)?;
        }
        _ => return Err(invalid(t!("Unknown kind."))),
    }
    if ["weight", "body_fat"].contains(&kind) {
        crate::body::sync_profile(tx)?;
    }
    tx.label(t!("Changed an entry"));
    Ok(ok(
        json!({ "entry_id": id, "value": args["value"].as_f64().map(num) }),
    ))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::store::Store;

    #[test]
    fn a_repeating_food_catches_up_once() {
        let folder = tempfile::tempdir().unwrap();
        let mut store = Store::open(folder.path()).unwrap();
        let start = Local::now();
        let today = start.date_naive();
        let later = |ahead: i64| {
            days::local(days::at(
                days::add(today, ahead),
                NaiveTime::from_hms_opt(12, 0, 0).unwrap(),
            ))
        };
        let saved = store.change("", |tx| {
            let food = json!({ "name": "Oatmeal", "calories": 300 });
            let logged = log_foods(tx, &json!({ "foods": [food], "meal": "breakfast" }), &start)?;
            repeat_food(tx, &json!({ "id": logged["ids"][0], "time": "08:00", "weekdays": [1, 2, 3, 4, 5, 6, 7] }), &later(0))
        });
        let Ok((answer, ..)) = saved else {
            panic!("not saved")
        };
        let id = answer["repeat"]["id"].clone();
        let count = |store: &Store| {
            store
                .data
                .foods
                .iter()
                .filter(|food| food.repeating.is_some())
                .count()
        };
        let log = |store: &mut Store, now: Now| {
            store
                .change("", |tx| log_due(tx, &now))
                .ok()
                .map(|done| done.0)
        };
        let before = count(&store);
        assert_eq!(log(&mut store, later(3)), Some(3));
        assert_eq!(log(&mut store, later(3)), Some(0));
        assert_eq!(count(&store), before + 3);
        let skipped = store.change("", |tx| {
            repeat_food(tx, &json!({ "id": id, "skip": true }), &later(3))
        });
        assert_eq!(
            skipped.ok().unwrap().0["skipped"],
            days::iso(days::add(today, 4))
        );
        assert_eq!(log(&mut store, later(5)), Some(1));
        // At most a month is caught up, and nothing while it is paused.
        assert_eq!(log(&mut store, later(100)), Some(31));
        let paused = store.change("", |tx| {
            repeat_food(tx, &json!({ "id": id, "paused": true }), &later(100))
        });
        assert!(paused.is_ok());
        assert_eq!(log(&mut store, later(110)), Some(0));
        let on = store.change("", |tx| {
            repeat_food(tx, &json!({ "id": id, "paused": false }), &later(110))
        });
        assert!(on.is_ok());
        assert_eq!(
            log(&mut store, later(111)),
            Some(1),
            "paused days are not made up"
        );
    }
}
