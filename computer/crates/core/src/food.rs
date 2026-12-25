//! Logging, changing and finding food.
use std::collections::{HashMap, HashSet};

use chrono::NaiveDate;
use fud_types::{Value, json, ok, t};
use unicode_segmentation::UnicodeSegmentation;

use crate::{
    days::{self, Now},
    diary::{DAYS_AHEAD, Totals, beyond_planning, food_answer, invalid, not_found, unsupported},
    model::{Favorite, Food, Saved, new_id},
    nutrients::{self, Amounts},
    parse::{self, num, tenth},
    store::{Data, Stop, Tx},
};

pub type Answer = Result<Value, Stop>;

fn bad_date() -> Stop {
    invalid(t!("date must be yyyy-MM-dd and time HH:mm (24-hour)."))
}

/// The moment `date` and `time` name; without a date it is `usual`.
fn moment(args: &Value, usual: NaiveDate, now: &Now) -> Result<i64, Stop> {
    let day = parse::day(&args["date"], now)
        .map_err(|_| bad_date())?
        .unwrap_or(usual);
    let time = parse::time(&args["time"]).map_err(|_| bad_date())?;
    let at = parse::log_time(day, time, now);
    if days::between(now.date_naive(), days::day_of(at)) > DAYS_AHEAD {
        Err(beyond_planning())
    } else {
        Ok(at)
    }
}

fn meal(args: &Value) -> Result<Option<&'static str>, Stop> {
    if args["meal"].is_null() {
        return Ok(None);
    }
    parse::meal(&args["meal"])
        .map(Some)
        .ok_or_else(|| invalid(t!("meal must be breakfast, lunch, dinner or snack.")))
}

/// Food can be planned during a fast, but not eaten.
pub fn check_fast(data: &Data, day: NaiveDate, now: &Now) -> Result<(), Stop> {
    if day <= now.date_naive() && data.active_fast().is_some() {
        return Err(unsupported(t!(
            "A fast is running. End the fast before logging food."
        )));
    }
    Ok(())
}

pub fn read_nutrients(value: &Value) -> Result<Amounts, String> {
    let mut amounts = Amounts::new();
    for (key, value) in value.as_object().into_iter().flatten() {
        if value.is_null() {
            continue;
        }
        let Some(nutrient) = nutrients::find(key).or_else(|| nutrients::find_json(key)) else {
            if nutrients::is_known(key) {
                if let Some(amount) = parse::number(value).filter(|amount| *amount >= 0.0) {
                    amounts.insert(key.clone(), amount);
                }
                continue;
            }
            return Err(t!("{key} isn't a nutrient Fud AI keeps."));
        };
        match parse::number(value) {
            Some(amount) if (0.0..=100_000.0).contains(&amount) => {
                amounts.insert(nutrient.key.into(), amount)
            }
            _ => return Err(t!("{key} must be a number from 0 to 100,000.")),
        };
    }
    Ok(amounts)
}

pub fn read_emoji(value: &Value) -> Option<String> {
    parse::string(value).filter(|emoji| emoji.graphemes(true).count() == 1)
}

fn read_meal_food(food: &Value) -> Result<Food, String> {
    let name = parse::string(&food["name"]).ok_or_else(|| t!("name is required."))?;
    let calories = parse::number(&food["calories"])
        .filter(|calories| (0.0..=10_000.0).contains(calories))
        .ok_or_else(|| t!("calories must be between 0 and 10,000."))?;
    let gram = |key: &str| {
        let grams = parse::number(&food[key]).filter(|grams| (0.0..=1000.0).contains(grams));
        grams.ok_or_else(|| t!("{key} must be between 0 and 1,000."))
    };
    let grams = match &food["grams"] {
        Value::Null => None,
        value => Some(
            parse::number(value)
                .filter(|grams| *grams > 0.0 && *grams <= 10_000.0)
                .ok_or_else(|| t!("grams must be between 0 and 10,000."))?,
        ),
    };
    Ok(Food {
        id: new_id(),
        name: parse::first_chars(&name, 120),
        calories: calories.round() as i64,
        protein: gram("protein_g")?,
        carbs: gram("carbs_g")?,
        fat: gram("fat_g")?,
        grams,
        emoji: read_emoji(&food["emoji"]),
        nutrients: read_nutrients(&food["nutrients"])?,
        source: "textInput".into(),
        ..Food::default()
    })
}

pub fn log_meal(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    let foods = args["foods"]
        .as_array()
        .filter(|foods| (1..=20).contains(&foods.len()));
    let foods = foods.ok_or_else(|| invalid(t!("Give 1 to 20 foods.")))?;
    let meal = meal(args)?;
    let at = moment(args, now.date_naive(), now)?;
    let day = days::day_of(at);
    check_fast(tx.data, day, now)?;
    let meal = meal.unwrap_or_else(|| tx.data.meal_at(days::minute_of_day(at)));
    // Every food is checked before the first one is saved.
    let mut entries = Vec::new();
    for (index, food) in foods.iter().enumerate() {
        let food =
            read_meal_food(food).map_err(|problem| invalid(t!("Food {}: {problem}", index + 1)))?;
        entries.push(Food {
            at,
            meal: meal.into(),
            day,
            ..food
        });
    }
    for entry in &entries {
        tx.put(entry)?;
    }
    tx.label(match entries.as_slice() {
        [one] => t!("Logged {}", one.name),
        many => t!("Logged {} foods", many.len()),
    });
    let totals = Totals::of(tx.data.foods_on(day));
    let ids: Vec<&str> = entries.iter().map(|entry| entry.id.as_str()).collect();
    Ok(ok(json!({
        "entry_ids": ids, "meal": meal, "date": days::iso(day),
        "day_totals": {
            "calories": totals.calories, "protein_g": num(tenth(totals.protein)), "carbs_g": num(tenth(totals.carbs)),
            "fat_g": num(tenth(totals.fat)), "calorie_goal": tx.data.profile().calories(now.date_naive()),
        },
    })))
}

/// A favorite, saved meal, reference food or logged food by its library id.
pub fn saved_food(data: &Data, id: &str) -> Option<Food> {
    if let Some(id) = id.strip_prefix("favorite-") {
        return data
            .find::<Favorite>(id)
            .map(|favorite| favorite.0.food.clone());
    }
    if let Some(id) = id.strip_prefix("meal-") {
        return data.find::<Saved>(id).map(|saved| saved.food.clone());
    }
    if let Some(id) = id.strip_prefix("reference-") {
        return crate::reference::food(id);
    }
    data.find::<Food>(id.strip_prefix("food-").unwrap_or(id))
        .cloned()
}

pub fn log_saved_food(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    let servings = parse::number(&args["servings"]).unwrap_or(1.0);
    if !(servings > 0.0 && servings <= 20.0) {
        return Err(invalid(t!("servings must be between 0 and 20.")));
    }
    let at = moment(args, now.date_naive(), now)?;
    let meal = meal(args)?.unwrap_or_else(|| tx.data.meal_at(days::minute_of_day(at)));
    let id = parse::string(&args["saved_food_id"]).unwrap_or_default();
    let saved = saved_food(tx.data, &id)
        .ok_or_else(|| not_found(t!("No saved food has that saved_food_id.")))?;
    let day = days::day_of(at);
    check_fast(tx.data, day, now)?;
    let mut entry = saved.logged_again(at, meal);
    entry.scale(servings);
    tx.put(&entry)?;
    tx.label(t!("Logged {}", entry.name));
    Ok(ok(json!({
        "entry_ids": [entry.id], "entry": food_answer(&entry), "day_totals": tx.data.totals_answer(day, now),
        "summary": t!("Log {} ({} kcal) as {meal} on {} at {}", entry.name, entry.calories, days::iso(day), days::clock(at)),
    })))
}

pub fn logged(data: &Data, id: &Value) -> Result<Food, Stop> {
    let found = parse::string(id).and_then(|id| {
        data.find::<Food>(id.strip_prefix("food-").unwrap_or(&id))
            .cloned()
    });
    found.ok_or_else(|| not_found(t!("No logged food has that entry_id.")))
}

pub fn update(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    const FIELDS: [&str; 9] = [
        "name",
        "calories",
        "protein_g",
        "carbs_g",
        "fat_g",
        "servings",
        "meal",
        "date",
        "time",
    ];
    let old = logged(tx.data, &args["entry_id"])?;
    let amounts = read_nutrients(&args["nutrients"]).map_err(invalid)?;
    let others = FIELDS.iter().any(|field| !args[*field].is_null());
    if !others && amounts.is_empty() {
        return Err(invalid(t!("Give at least one field to change.")));
    }
    let servings = parse::number(&args["servings"]).unwrap_or(1.0);
    if !(servings > 0.0 && servings <= 20.0) {
        return Err(invalid(t!("servings must be between 0 and 20.")));
    }
    let mut food = old.clone();
    food.scale(servings);
    if let Some(meal) = meal(args)? {
        food.meal = meal.into();
    }
    if let Some(name) = parse::string(&args["name"]) {
        food.name = parse::first_chars(&name, 120);
    }
    let day = parse::day(&args["date"], now).map_err(|_| bad_date())?;
    let time = parse::time(&args["time"]).map_err(|_| bad_date())?;
    if day.is_some() || time.is_some() {
        let day = day.unwrap_or(old.day);
        // An imported food can already lie further ahead: only a move to another day is limited.
        if day != old.day && days::between(now.date_naive(), day) > DAYS_AHEAD {
            return Err(beyond_planning());
        }
        food.at = days::at(day, time.unwrap_or_else(|| days::local(old.at).time()));
        food.day = day;
    }
    if let Some(calories) = parse::number(&args["calories"]) {
        if !(0.0..=10_000.0).contains(&calories) {
            return Err(invalid(t!("calories must be between 0 and 10,000.")));
        }
        food.calories = calories.round() as i64;
    }
    for (key, field) in [
        ("protein_g", &mut food.protein),
        ("carbs_g", &mut food.carbs),
        ("fat_g", &mut food.fat),
    ] {
        if let Some(grams) = parse::number(&args[key]) {
            if !(0.0..=1000.0).contains(&grams) {
                return Err(invalid(t!("{key} must be between 0 and 1,000.")));
            }
            *field = grams;
        }
    }
    set_nutrients(&mut food, &amounts);
    tx.put(&food)?;
    tx.label(t!("Changed {}", food.name));
    let mut answer = json!({ "entry": food_answer(&food) });
    if !amounts.is_empty() {
        answer["updated_nutrients"] = json!(amounts.keys().collect::<Vec<_>>());
    }
    if others {
        answer["summary"] = t!(
            "Update {} ({} kcal) to {}, {} kcal, {}, {} {}",
            old.name,
            old.calories,
            food.name,
            food.calories,
            food.meal,
            days::iso(food.day),
            days::clock(food.at)
        )
        .into();
    }
    Ok(ok(answer))
}

/// A given amount is no longer an estimate.
pub fn set_nutrients(food: &mut Food, amounts: &Amounts) {
    for (key, amount) in amounts {
        if let Some(nutrient) = nutrients::find(key) {
            food.nutrients.remove(&nutrients::estimate_mark(nutrient));
        }
        food.nutrients.insert(key.clone(), *amount);
    }
}

pub fn delete(tx: &mut Tx, args: &Value) -> Answer {
    let food = logged(tx.data, &args["entry_id"])?;
    tx.delete::<Food>(&food.id)?;
    tx.label(t!("Deleted {}", food.name));
    Ok(ok(json!({
        "deleted_entry_id": food.id,
        "summary": t!("Delete {} ({} kcal) logged on {} at {}", food.name, food.calories, days::iso(food.day), days::clock(food.at)),
    })))
}

pub fn favorite(tx: &mut Tx, args: &Value, now: &Now) -> Answer {
    let id = parse::string(&args["entry_id"]).unwrap_or_default();
    let food = saved_food(tx.data, &id)
        .ok_or_else(|| not_found(t!("No logged food has that entry_id.")))?;
    let wanted = parse::boolean(&args["favorite"]).unwrap_or(true);
    let key = food.key();
    let known: Vec<String> = tx
        .data
        .favorites
        .iter()
        .filter(|favorite| favorite.0.food.key() == key)
        .map(|favorite| favorite.0.id.clone())
        .collect();
    if wanted && known.is_empty() {
        let food = Food {
            repeating: None,
            ..food.clone()
        };
        let id = if food.id.is_empty() {
            new_id()
        } else {
            food.id.clone()
        };
        tx.put(&Favorite(Saved {
            id,
            added: now.timestamp_millis(),
            food,
        }))?;
        tx.label(t!(
            "Added {} to favorites",
            tx.data
                .favorites
                .last()
                .map_or("", |last| &last.0.food.name)
        ));
    } else if !wanted {
        for id in known {
            tx.delete::<Favorite>(&id)?;
        }
        tx.label(t!("Removed {} from favorites", food.name));
    }
    Ok(ok(json!({ "name": food.name, "favorite": wanted })))
}

/// The foods logged most in the last 90 days, each with how often.
pub fn frequent(data: &Data, today: NaiveDate) -> Vec<(&Food, usize)> {
    let mut groups: HashMap<String, (&Food, usize)> = HashMap::new();
    for food in recent(data, today, 90) {
        // Newest first, so the first one seen is the one to log again.
        groups.entry(food.key()).or_insert((food, 0)).1 += 1;
    }
    let mut groups: Vec<_> = groups.into_values().collect();
    groups.sort_by_cached_key(|(food, count)| {
        (
            std::cmp::Reverse(*count),
            food.name.to_lowercase(),
            food.calories,
        )
    });
    groups
}

/// Newest first.
pub fn recent(data: &Data, today: NaiveDate, count: i64) -> impl Iterator<Item = &Food> {
    let from = days::add(today, -count);
    data.eaten(today)
        .iter()
        .rev()
        .take_while(move |food| food.day >= from)
}

pub fn matches(name: &str, terms: &[String]) -> bool {
    let name = parse::fold(name);
    terms.iter().all(|term| name.contains(term))
}

pub fn search(data: &Data, args: &Value, now: &Now) -> Answer {
    let query = parse::string(&args["query"]).ok_or_else(|| invalid(t!("query is required.")))?;
    let limit = parse::number(&args["limit"]).map_or(8, |limit| limit.clamp(1.0, 20.0) as usize);
    let terms = parse::words(&query);
    let today = now.date_naive();
    let mut seen = HashSet::new();
    let mut found = Vec::new();
    let mut add = |food: &Food, id: String, source: &str, count: Option<usize>| {
        if found.len() >= limit || !matches(&food.name, &terms) || !seen.insert(id.clone()) {
            return;
        }
        let mut row = json!({
            "saved_food_id": id, "name": food.name, "serving": food.serving_text(), "calories": food.calories,
            "protein_g": num(tenth(food.protein)), "carbs_g": num(tenth(food.carbs)), "fat_g": num(tenth(food.fat)),
            "source": source, "last_logged": days::iso(food.day),
        });
        if let Some(count) = count {
            row["times_logged"] = count.into();
        }
        found.push(row);
    };
    for favorite in &data.favorites {
        add(
            &favorite.0.food,
            format!("favorite-{}", favorite.0.id),
            "favorite",
            None,
        );
    }
    for (food, count) in frequent(data, today) {
        add(food, format!("food-{}", food.id), "frequent", Some(count));
    }
    for food in recent(data, today, 90) {
        add(food, format!("food-{}", food.id), "recent", None);
    }
    Ok(ok(
        json!({ "query": query, "count": found.len(), "foods": found }),
    ))
}
