//! Diary files, which every Fud AI app reads (shared/diary-files), and whole backups.
use std::collections::{HashMap, HashSet};

use base64::{Engine, engine::general_purpose::STANDARD as BASE64};
use chrono::{NaiveDate, NaiveTime, TimeZone};
use fud_types::{Value, json, ok, t};

use crate::{
    days::{self, Now},
    diary::{Totals, invalid, no, span},
    food::Answer,
    goals::Macro,
    model::{Food, Ingredient, MEALS, Water, new_id},
    nutrients::{self, AMINO_ACIDS, Amounts, rounded},
    parse,
    store::{Data, Stop, Store, Tx, VERSION},
};

const MOST: usize = 20 * 1024 * 1024;
const MOST_BACKUP: usize = 2 * 1024 * 1024 * 1024;

/// Name in the file, key in the diary, heading.
const COLUMNS: [(&str, &str, &str); 35] = [
    ("sugar_g", "sugar", "Sugar (g)"),
    ("added_sugar_g", "addedSugar", "Added sugar (g)"),
    ("fiber_g", "fiber", "Fiber (g)"),
    ("saturated_fat_g", "saturatedFat", "Saturated fat (g)"),
    (
        "monounsaturated_fat_g",
        "monounsaturatedFat",
        "Monounsaturated fat (g)",
    ),
    (
        "polyunsaturated_fat_g",
        "polyunsaturatedFat",
        "Polyunsaturated fat (g)",
    ),
    ("cholesterol_mg", "cholesterol", "Cholesterol (mg)"),
    ("caffeine_mg", "caffeine", "Caffeine (mg)"),
    ("sodium_mg", "sodium", "Sodium (mg)"),
    ("potassium_mg", "potassium", "Potassium (mg)"),
    ("trans_fat_g", "transFat", "Trans fat (g)"),
    ("calcium_mg", "calcium", "Calcium (mg)"),
    ("iron_mg", "iron", "Iron (mg)"),
    ("magnesium_mg", "magnesium", "Magnesium (mg)"),
    ("zinc_mg", "zinc", "Zinc (mg)"),
    ("vitamin_a_mcg", "vitaminA", "Vitamin A (mcg)"),
    ("vitamin_c_mg", "vitaminC", "Vitamin C (mg)"),
    ("vitamin_d_mcg", "vitaminD", "Vitamin D (mcg)"),
    ("vitamin_b12_mcg", "vitaminB12", "Vitamin B12 (mcg)"),
    ("vitamin_e_mg", "vitaminE", "Vitamin E (mg)"),
    ("vitamin_k_mcg", "vitaminK", "Vitamin K (mcg)"),
    ("folate_mcg", "folate", "Folate (mcg)"),
    ("omega3_g", "omega3", "Omega-3 (g)"),
    ("thiamin_mg", "thiamin", "Vitamin B1 (mg)"),
    ("riboflavin_mg", "riboflavin", "Vitamin B2 (mg)"),
    ("niacin_mg", "niacin", "Vitamin B3 (mg)"),
    ("pantothenic_acid_mg", "pantothenicAcid", "Vitamin B5 (mg)"),
    ("vitamin_b6_mg", "vitaminB6", "Vitamin B6 (mg)"),
    ("biotin_mcg", "biotin", "Biotin (mcg)"),
    ("choline_mg", "choline", "Choline (mg)"),
    ("phosphorus_mg", "phosphorus", "Phosphorus (mg)"),
    ("selenium_mcg", "selenium", "Selenium (mcg)"),
    ("copper_mg", "copper", "Copper (mg)"),
    ("manganese_mg", "manganese", "Manganese (mg)"),
    ("iodine_mcg", "iodine", "Iodine (mcg)"),
];
#[cfg(test)]
pub fn key_of(name: &str) -> Option<&'static str> {
    COLUMNS
        .iter()
        .find(|column| column.0 == name)
        .map(|column| column.1)
}

/// The file has the supplements after this column.
const BEFORE_SUPPLEMENTS: &str = "potassium_mg";
const MEAL_ORDER: [(&str, &str); 5] = [
    ("breakfast", "Breakfast"),
    ("lunch", "Lunch"),
    ("dinner", "Dinner"),
    ("snack", "Snack"),
    ("other", "Other"),
];

fn r1(value: f64) -> f64 {
    (value * 10.0).round() / 10.0
}

fn r2(value: f64) -> f64 {
    (value * 100.0).round() / 100.0
}

/// 20.0 rather than 20, as the phones write it.
fn text(value: f64) -> String {
    format!("{value:?}")
}

fn source(food: &Food) -> &'static str {
    if food.source == "manual" {
        "manually_edited"
    } else {
        "ai_estimated"
    }
}

fn meal_name(food: &Food) -> &str {
    if MEALS.contains(&food.meal.as_str()) {
        &food.meal
    } else {
        "other"
    }
}

struct Targets {
    calories: i64,
    grams: [i64; 3],
}

pub struct Range {
    pub from: NaiveDate,
    pub to: NaiveDate,
}

fn logged_days(data: &Data, range: &Range) -> Vec<NaiveDate> {
    let foods = span(&data.foods, range.from, range.to)
        .iter()
        .map(|food| food.day);
    let water = span(&data.water, range.from, range.to)
        .iter()
        .map(|water| water.day);
    let weights = span(&data.weights, range.from, range.to)
        .iter()
        .map(|weight| weight.day);
    foods
        .chain(water)
        .chain(weights)
        .collect::<std::collections::BTreeSet<_>>()
        .into_iter()
        .collect()
}

fn item(food: &Food) -> Value {
    let mut item = json!({ "entry_id": food.id, "name": food.name });
    if let Some(grams) = food.grams {
        item["quantity_g"] = r1(grams).into();
    }
    item["calories"] = food.calories.into();
    for (key, grams) in [
        ("protein_g", food.protein),
        ("carbs_g", food.carbs),
        ("fat_g", food.fat),
    ] {
        item[key] = r1(grams).into();
    }
    for (name, key, _) in COLUMNS {
        if let Some(amount) = food.amount(key) {
            item[name] = rounded(key, amount).into();
        }
        if name == BEFORE_SUPPLEMENTS {
            let in_grams = |key: &str| {
                AMINO_ACIDS.contains(&key)
                    || nutrients::find(key).is_some_and(nutrients::Nutrient::is_supplement)
            };
            let supplements = food.nutrients.iter().filter(|(key, _)| in_grams(key));
            item["supplemental_nutrients_g"] = supplements
                .map(|(key, amount)| (key.clone(), Value::from(rounded(key, *amount))))
                .collect();
        }
    }
    let mut labels: Vec<(&str, &str, f64)> = food
        .nutrients
        .iter()
        .filter_map(|(key, amount)| {
            nutrients::label_parts(key).map(|(unit, name)| (name, unit, rounded(key, *amount)))
        })
        .collect();
    labels.sort_by(|a, b| (a.0.to_lowercase(), a.1).cmp(&(b.0.to_lowercase(), b.1)));
    item["label_nutrients"] = labels
        .iter()
        .map(|(name, unit, amount)| json!({ "name": name, "amount": amount, "unit": unit }))
        .collect();
    item["estimated_nutrients"] = food
        .nutrients
        .keys()
        .filter_map(|key| key.strip_prefix(nutrients::ESTIMATED))
        .collect();
    item["time"] = days::clock(food.at).into();
    item["source"] = source(food).into();
    if let Some(note) = food.note.as_ref().filter(|note| !note.is_empty()) {
        item["note"] = json!(note);
    }
    let ingredients = food.ingredients.iter().map(|one| {
        json!({
            "name": one.name, "quantity_g": r1(one.grams), "calories": one.calories, "protein_g": r1(one.protein), "carbs_g": r1(one.carbs),
            "fat_g": r1(one.fat),
        })
    });
    item["ingredients"] = ingredients.collect();
    item
}

fn day_json(data: &Data, day: NaiveDate, targets: &Targets) -> Value {
    let foods = data.foods_on(day);
    let totals = Totals::of(foods);
    let macros = |calories: i64, grams: [f64; 3]| json!({ "calories": calories, "protein_g": grams[0], "carbs_g": grams[1], "fat_g": grams[2] });
    let eaten = [totals.protein, totals.carbs, totals.fat];
    let mut left = [0.0; 3];
    for ((left, goal), eaten) in left.iter_mut().zip(targets.grams).zip(eaten) {
        *left = r1((goal as f64 - eaten).max(0.0));
    }
    let meals = MEAL_ORDER.iter().filter_map(|(meal, _)| {
        let items: Vec<Value> = foods
            .iter()
            .filter(|food| meal_name(food) == *meal)
            .map(item)
            .collect();
        (!items.is_empty()).then(|| json!({ "type": meal, "items": items }))
    });
    let water = span(&data.water, day, day).iter();
    let weights = span(&data.weights, day, day).iter();
    json!({
        "date": days::iso(day), "totals": macros(totals.calories, eaten.map(r1)), "targets": macros(targets.calories, targets.grams.map(|grams| grams as f64)),
        "remaining": macros((targets.calories - totals.calories).max(0), left), "meals": meals.collect::<Vec<_>>(),
        "water_entries": water.map(|one| json!({ "entry_id": one.id, "time": days::clock(one.at), "milliliters": one.ml })).collect::<Vec<_>>(),
        "water_total_ml": data.water_on(day),
        "weight_entries": weights.map(|one| json!({ "entry_id": one.id, "time": days::clock(one.at), "weight_kg": r2(one.kg) })).collect::<Vec<_>>(),
    })
}

fn to_json(data: &Data, range: &Range, targets: &Targets) -> Value {
    json!({
        "export": { "app": "Fud AI", "format_version": "1.7", "date_range": { "start": days::iso(range.from), "end": days::iso(range.to) } },
        "days": logged_days(data, range).into_iter().map(|day| day_json(data, day, targets)).collect::<Vec<_>>(),
    })
}

/// The cells from the time to the nutrients, which both tables share.
fn cells(food: &Food, missing: &str) -> Vec<String> {
    let mut cells = vec![
        food.calories.to_string(),
        text(r1(food.protein)),
        text(r1(food.carbs)),
        text(r1(food.fat)),
    ];
    cells.extend(COLUMNS.iter().map(|(_, key, _)| {
        food.amount(key)
            .map_or_else(|| missing.into(), |amount| text(rounded(key, amount)))
    }));
    cells
}

fn ingredients_text(food: &Food) -> String {
    let one = |it: &Ingredient| {
        let [grams, protein, carbs, fat] =
            [it.grams, it.protein, it.carbs, it.fat].map(|value| text(r1(value)));
        format!(
            "{} ({grams}g · {} kcal · P {protein}g · C {carbs}g · F {fat}g)",
            it.name, it.calories
        )
    };
    food.ingredients
        .iter()
        .map(one)
        .collect::<Vec<_>>()
        .join("; ")
        .replace('|', "/")
}

fn markdown_row(food: &Food) -> String {
    let mut row = vec![
        days::clock(food.at),
        food.name.replace('|', "/"),
        food.grams
            .map_or_else(|| "-".into(), |grams| format!("{} g", grams as i64)),
    ];
    row.extend(cells(food, "-"));
    row.extend([source(food).into(), ingredients_text(food)]);
    format!("| {} |", row.join(" | "))
}

fn to_markdown(data: &Data, range: &Range, targets: &Targets) -> String {
    use std::fmt::Write;
    let mut file = format!(
        "# Food diary export\nDate range: {} to {}\nGenerated by Fud AI\n",
        days::iso(range.from),
        days::iso(range.to)
    );
    if data.word("energy_unit") == "kJ" {
        file += "Energy values are in kcal (1 kcal = 4.184 kJ).\n";
    }
    let headings: Vec<&str> = COLUMNS.iter().map(|column| column.2).collect();
    let head = format!(
        "| Time | Food | Weight | Calories | Protein (g) | Carbs (g) | Fat (g) | {} | Source | Ingredients |\n|---|---|{}---|---|\n",
        headings.join(" | "),
        "---:|".repeat(COLUMNS.len() + 5)
    );
    for day in logged_days(data, range) {
        let foods = data.foods_on(day);
        let totals = Totals::of(foods);
        let _ = write!(
            file,
            "\n## {}\nTotals:\n- Calories: {} / {} kcal\n",
            days::iso(day),
            totals.calories,
            targets.calories
        );
        for (name, eaten, goal) in [
            ("Protein", totals.protein, targets.grams[0]),
            ("Carbs", totals.carbs, targets.grams[1]),
            ("Fat", totals.fat, targets.grams[2]),
        ] {
            let _ = writeln!(file, "- {name}: {} / {goal} g", text(r1(eaten)));
        }
        let _ = writeln!(file, "- Water: {} ml", data.water_on(day));
        let water = span(&data.water, day, day);
        if !water.is_empty() {
            file += "### Water\n| Time | Amount (ml) |\n|---|---:|\n";
            water
                .iter()
                .for_each(|one| file += &format!("| {} | {} |\n", days::clock(one.at), one.ml));
        }
        let weights = span(&data.weights, day, day);
        if !weights.is_empty() {
            file += "### Body weight\n| Time | Weight (kg) |\n|---|---:|\n";
            weights.iter().for_each(|one| {
                file += &format!("| {} | {} |\n", days::clock(one.at), text(r2(one.kg)))
            });
        }
        for (meal, title) in MEAL_ORDER {
            let foods: Vec<&Food> = foods
                .iter()
                .filter(|food| meal_name(food) == meal)
                .collect();
            if !foods.is_empty() {
                file += &format!("### {title}\n{head}");
                foods
                    .iter()
                    .for_each(|food| file += &(markdown_row(food) + "\n"));
            }
        }
    }
    file
}

fn escaped(field: &str) -> String {
    if field.contains([',', '"', '\n']) {
        format!("\"{}\"", field.replace('"', "\"\""))
    } else {
        field.into()
    }
}

fn csv_line(fields: &[String]) -> String {
    fields
        .iter()
        .map(|field| escaped(field))
        .collect::<Vec<_>>()
        .join(",")
}

fn csv_row(food: &Food) -> String {
    let weight = food
        .grams
        .map_or_else(String::new, |grams| (grams as i64).to_string());
    let mut row = vec![
        days::iso(food.day),
        meal_name(food).into(),
        days::clock(food.at),
        food.name.clone(),
        weight,
    ];
    row.extend(cells(food, ""));
    row.extend([
        source(food).into(),
        food.note.clone().unwrap_or_default(),
        ingredients_text(food),
        "food".into(),
    ]);
    row.extend(["", "", ""].map(String::from));
    csv_line(&row)
}

fn to_csv(data: &Data, range: &Range) -> String {
    let calories = if data.word("energy_unit") == "kJ" {
        "calories_kcal"
    } else {
        "calories"
    };
    let names: Vec<&str> = COLUMNS.iter().map(|column| column.0).collect();
    let mut file = format!(
        "date,meal,time,food,weight_g,{calories},protein_g,carbs_g,fat_g,{},source,note,ingredients,entry_type,water_ml,water_total_ml,body_weight_kg\n",
        names.join(",")
    );
    let width = COLUMNS.len() + 16;
    let kind = width - 4;
    for day in logged_days(data, range) {
        let blank = |time: String, name: &str| {
            let mut row = vec![String::new(); width];
            (row[0], row[2], row[3]) = (days::iso(day), time, name.into());
            row
        };
        let foods = data.foods_on(day);
        for (meal, _) in MEAL_ORDER {
            foods
                .iter()
                .filter(|food| meal_name(food) == meal)
                .for_each(|food| file += &(csv_row(food) + "\n"));
        }
        for one in span(&data.weights, day, day) {
            let mut row = blank(days::clock(one.at), "Body weight");
            (row[kind], row[kind + 3]) = ("weight".into(), text(r2(one.kg)));
            file += &(csv_line(&row) + "\n");
        }
        for one in span(&data.water, day, day) {
            let mut row = blank(days::clock(one.at), "Water");
            (row[kind], row[kind + 1]) = ("water".into(), one.ml.to_string());
            file += &(csv_line(&row) + "\n");
        }
        let mut row = blank(String::new(), "");
        (row[kind], row[kind + 2]) = ("water_total".into(), data.water_on(day).to_string());
        file += &(csv_line(&row) + "\n");
    }
    file
}

/// `{format, from, to}` → `{name, mime, text}`. Without days, everything up to today.
pub fn export(data: &Data, args: &Value, now: &Now) -> Answer {
    let today = now.date_naive();
    let read = |key: &str| {
        parse::day(&args[key], now).map_err(|_| invalid(t!("{key} must be yyyy-MM-dd.")))
    };
    let first = [
        data.foods.first().map(|it| it.day),
        data.water.first().map(|it| it.day),
        data.weights.first().map(|it| it.day),
    ];
    let from = read("from")?
        .or(first.into_iter().flatten().min())
        .unwrap_or(today);
    let to = read("to")?.unwrap_or_else(|| today.max(from));
    let range = Range {
        from: from.min(to),
        to: from.max(to),
    };
    if logged_days(data, &range).is_empty() {
        return Err(no(
            "nothing_to_export",
            t!("Nothing was logged on those days."),
        ));
    }
    let profile = data.profile();
    let targets = Targets {
        calories: profile.calories(today),
        grams: crate::goals::MACROS.map(|one: Macro| profile.grams(one, today)),
    };
    let format = parse::string(&args["format"])
        .unwrap_or_else(|| "json".into())
        .to_lowercase();
    let (mime, ending, text) = match format.as_str() {
        "json" => (
            "application/json",
            "json",
            serde_json::to_string_pretty(&to_json(data, &range, &targets))?,
        ),
        "csv" => ("text/csv", "csv", to_csv(data, &range)),
        "md" | "markdown" => ("text/markdown", "md", to_markdown(data, &range, &targets)),
        _ => return Err(invalid(t!("format must be json, csv or md."))),
    };
    let name = format!(
        "Fud-Food-Diary-{}_to_{}.{ending}",
        days::iso(range.from),
        days::iso(range.to)
    );
    Ok(ok(
        json!({ "name": name, "mime": mime, "format": ending, "text": text }),
    ))
}

// Importing

#[derive(Debug)]
pub struct File {
    pub range: Range,
    pub foods: Vec<Food>,
    /// `None` when the file says nothing about water.
    pub water: Option<Vec<Water>>,
}

impl std::fmt::Debug for Range {
    fn fmt(&self, out: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        write!(out, "{}..={}", self.from, self.to)
    }
}

fn not_a_diary() -> String {
    t!("This is not a valid Fud AI food diary JSON file.")
}

fn file_time(text: &str) -> Option<NaiveTime> {
    let mut parts = text.split(':');
    let (hour, minute, second) = (parts.next()?, parts.next()?, parts.next().unwrap_or("00"));
    let (second, fraction) = second.split_once('.').unwrap_or((second, "0"));
    let digits = |text: &str, least: usize, most: usize| {
        (least..=most).contains(&text.len()) && text.bytes().all(|byte| byte.is_ascii_digit())
    };
    let fits = digits(hour, 1, 2)
        && digits(minute, 2, 2)
        && digits(second, 2, 2)
        && digits(fraction, 1, 20)
        && parts.next().is_none();
    fits.then(|| {
        NaiveTime::from_hms_opt(
            hour.parse().ok()?,
            minute.parse().ok()?,
            second.parse().ok()?,
        )
    })
    .flatten()
}

fn whole(value: &Value) -> Option<i64> {
    let number = value
        .as_f64()
        .filter(|number| number.fract() == 0.0 && number.abs() < 9e15)?;
    Some(number as i64)
}

/// A number that may be left out, but not be anything else.
fn amount(value: &Value) -> Result<Option<f64>, ()> {
    if value.is_null() {
        return Ok(None);
    }
    value
        .as_f64()
        .filter(|number| number.is_finite() && *number >= 0.0)
        .map(Some)
        .ok_or(())
}

fn uuid(value: &Value) -> Option<String> {
    let id = value.as_str().filter(|id| id.len() == 36)?;
    Some(uuid::Uuid::parse_str(id).ok()?.to_string().to_uppercase())
}

fn read_item(
    given: &Value,
    meal: &str,
    at: impl Fn(&str) -> Result<i64, String>,
) -> Result<Food, String> {
    let name = given["name"]
        .as_str()
        .ok_or_else(not_a_diary)?
        .trim()
        .to_string();
    let label = if name.is_empty() {
        t!("Unnamed food")
    } else {
        name.clone()
    };
    let bad = || t!("The diary contains an invalid food entry: {label}.");
    if name.is_empty() {
        return Err(bad());
    }
    let calories = whole(&given["calories"])
        .filter(|kcal| *kcal >= 0)
        .ok_or_else(bad)?;
    let needed = |key: &str| amount(&given[key]).ok().flatten().ok_or_else(bad);
    let (protein, carbs, fat) = (needed("protein_g")?, needed("carbs_g")?, needed("fat_g")?);
    let time = given["time"].as_str().ok_or_else(not_a_diary)?;
    let source = given["source"].as_str().ok_or_else(not_a_diary)?;
    let mut amounts = Amounts::new();
    for (name, key, _) in COLUMNS {
        if let Some(value) = amount(&given[name]).map_err(|()| bad())? {
            amounts.insert(key.into(), value);
        }
    }
    for (key, value) in given["supplemental_nutrients_g"]
        .as_object()
        .into_iter()
        .flatten()
    {
        let value = amount(value).map_err(|()| bad())?;
        if let Some(value) = value.filter(|_| nutrients::is_known(key)) {
            amounts.insert(key.clone(), value);
        }
    }
    for label in given["label_nutrients"].as_array().into_iter().flatten() {
        let value = amount(&label["amount"]).map_err(|()| bad())?;
        let (name, unit) = (
            label["name"].as_str().unwrap_or_default().trim(),
            label["unit"].as_str().unwrap_or_default(),
        );
        let key = format!("{}{unit}.{name}", nutrients::LABEL);
        if let Some(value) = value.filter(|_| nutrients::label_parts(&key).is_some()) {
            amounts.insert(key, value);
        }
    }
    for json in given["estimated_nutrients"]
        .as_array()
        .into_iter()
        .flatten()
        .filter_map(Value::as_str)
    {
        if let Some(nutrient) = nutrients::find_json(json) {
            amounts.insert(nutrients::estimate_mark(nutrient), 1.0);
        }
    }
    let ingredient = |one: &Value| {
        let name = one["name"]
            .as_str()
            .filter(|name| !name.trim().is_empty())
            .ok_or_else(bad)?;
        let needed = |key: &str| amount(&one[key]).ok().flatten().ok_or_else(bad);
        Ok::<_, String>(Ingredient {
            name: name.into(),
            grams: needed("quantity_g")?,
            calories: whole(&one["calories"])
                .filter(|kcal| *kcal >= 0)
                .ok_or_else(bad)?,
            protein: needed("protein_g")?,
            carbs: needed("carbs_g")?,
            fat: needed("fat_g")?,
            emoji: None,
        })
    };
    let at = at(time)?;
    Ok(Food {
        id: uuid(&given["entry_id"]).unwrap_or_else(new_id),
        at,
        name,
        calories,
        protein,
        carbs,
        fat,
        meal: meal.into(),
        source: if source == "manually_edited" {
            "manual"
        } else {
            "textInput"
        }
        .into(),
        nutrients: amounts,
        grams: amount(&given["quantity_g"]).map_err(|()| bad())?,
        ingredients: given["ingredients"]
            .as_array()
            .into_iter()
            .flatten()
            .map(ingredient)
            .collect::<Result<_, _>>()?,
        note: given["note"].as_str().map(String::from),
        ..Food::default()
    })
}

pub fn read<Zone: TimeZone>(text: &str, zone: &Zone) -> Result<File, String> {
    if text.len() > MOST {
        return Err(t!("This file is too large to import."));
    }
    let file: Value =
        serde_json::from_str(text.trim_start_matches('\u{feff}')).map_err(|_| not_a_diary())?;
    let about = &file["export"];
    if !about["app"]
        .as_str()
        .is_some_and(|app| app.eq_ignore_ascii_case("Fud AI"))
    {
        return Err(not_a_diary());
    }
    let version = about["format_version"].as_str().ok_or_else(not_a_diary)?;
    if version.split('.').next() != Some("1") {
        return Err(t!("This food diary format is not supported."));
    }
    let bad_date = |text: &str| t!("The diary contains an invalid date or time: {text}.");
    let day = |value: &Value| {
        let text = value.as_str().ok_or_else(not_a_diary)?;
        days::parse(text).ok_or_else(|| bad_date(text))
    };
    let (start, end) = (
        day(&about["date_range"]["start"])?,
        day(&about["date_range"]["end"])?,
    );
    let range = Range {
        from: start.min(end),
        to: start.max(end),
    };
    let (mut foods, mut water, mut has_water) = (Vec::new(), Vec::new(), false);
    for one in file["days"].as_array().ok_or_else(not_a_diary)? {
        let date = day(&one["date"])?;
        if date < range.from || date > range.to {
            return Err(bad_date(&days::iso(date)));
        }
        let at = |time: &str| {
            let clock = file_time(time).ok_or_else(|| bad_date(&format!("{date} {time}")))?;
            Ok::<_, String>(days::at_in(zone, date, clock))
        };
        if let Some(list) = one["water_entries"].as_array() {
            has_water = true;
            for glass in list {
                let bad = || t!("The diary contains an invalid water entry.");
                let ml = whole(&glass["milliliters"])
                    .filter(|ml| (1..=i64::from(i32::MAX)).contains(ml))
                    .ok_or_else(bad)?;
                let id = uuid(&glass["entry_id"]).ok_or_else(bad)?;
                water.push(Water {
                    id,
                    at: at(glass["time"].as_str().ok_or_else(bad)?)?,
                    ml,
                    day: date,
                });
            }
        }
        for group in one["meals"].as_array().ok_or_else(not_a_diary)? {
            let name = group["type"].as_str().ok_or_else(not_a_diary)?;
            let meal = MEAL_ORDER.iter().find(|meal| meal.0 == name.to_lowercase());
            let meal = meal
                .ok_or_else(|| t!("The diary contains an unknown meal type: {name}."))?
                .0;
            for given in group["items"].as_array().ok_or_else(not_a_diary)? {
                foods.push(Food {
                    day: date,
                    ..read_item(given, meal, at)?
                });
            }
        }
    }
    if foods.is_empty() && water.is_empty() {
        return Err(t!(
            "The selected diary does not contain any food or water entries."
        ));
    }
    Ok(File {
        range,
        foods,
        water: has_water.then_some(water),
    })
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Mode {
    /// Adds what the diary doesn't have yet and leaves the rest alone.
    Merge,
    /// The file's days become what the file says.
    Replace,
    /// Everything in the file as new entries, also what is there already.
    Add,
}

/// What to remove and what to write.
#[derive(Debug, Default)]
pub struct Plan<T> {
    pub remove: Vec<String>,
    pub put: Vec<T>,
}

fn match_key(food: &Food) -> String {
    format!(
        "{} {}|{}|{}",
        days::iso(food.day),
        days::clock(food.at),
        food.meal,
        food.name.trim().to_lowercase()
    )
}

/// The imported food with what only the diary knows of it.
fn preserving(food: Food, old: &Food) -> Food {
    Food {
        id: old.id.clone(),
        photos: old.photos.clone(),
        emoji: old.emoji.clone(),
        units: old.units.clone(),
        unit: old.unit.clone(),
        quantity: old.quantity,
        brand: old.brand.clone(),
        barcode: old.barcode.clone(),
        allergens: old.allergens.clone(),
        repeating: old.repeating.clone(),
        ..food
    }
}

pub fn plan_foods(existing: &[Food], imported: Vec<Food>, range: &Range, mode: Mode) -> Plan<Food> {
    if mode == Mode::Add {
        return Plan {
            remove: Vec::new(),
            put: imported
                .into_iter()
                .map(|food| Food {
                    id: new_id(),
                    ..food
                })
                .collect(),
        };
    }
    let (inside, outside): (Vec<&Food>, Vec<&Food>) = existing
        .iter()
        .partition(|food| food.day >= range.from && food.day <= range.to);
    let by_id: HashMap<&str, &Food> = inside
        .iter()
        .map(|food| (food.id.as_str(), *food))
        .collect();
    let mut by_key: HashMap<String, Vec<&Food>> = HashMap::new();
    for food in inside.iter().rev() {
        by_key.entry(match_key(food)).or_default().push(food);
    }
    let mut used: HashSet<String> = HashSet::new();
    let mut taken: HashSet<String> = outside.iter().map(|food| food.id.clone()).collect();
    if mode == Mode::Merge {
        taken.extend(inside.iter().map(|food| food.id.clone()));
    }
    let mut put = Vec::new();
    for food in imported {
        let same_id = by_id
            .get(food.id.as_str())
            .filter(|old| !used.contains(&old.id))
            .copied();
        let found = same_id.or_else(|| {
            let list = by_key.get_mut(&match_key(&food))?;
            std::iter::from_fn(|| list.pop()).find(|old| !used.contains(&old.id))
        });
        if let Some(old) = found {
            used.insert(old.id.clone());
            taken.insert(old.id.clone());
            if mode == Mode::Replace {
                put.push(preserving(food, old));
            }
            continue;
        }
        let id = if taken.contains(&food.id) {
            new_id()
        } else {
            food.id.clone()
        };
        taken.insert(id.clone());
        put.push(Food { id, ..food });
    }
    let kept: HashSet<&str> = put.iter().map(|food| food.id.as_str()).collect();
    let remove = if mode == Mode::Replace {
        inside
            .iter()
            .filter(|food| !kept.contains(food.id.as_str()))
            .map(|food| food.id.clone())
            .collect()
    } else {
        Vec::new()
    };
    Plan { remove, put }
}

pub fn plan_water(
    existing: &[Water],
    imported: Option<Vec<Water>>,
    range: &Range,
    mode: Mode,
) -> Plan<Water> {
    let Some(imported) = imported else {
        return Plan::default();
    };
    let inside: Vec<&Water> = existing
        .iter()
        .filter(|one| one.day >= range.from && one.day <= range.to)
        .collect();
    let mut taken: HashSet<String> = existing.iter().map(|one| one.id.clone()).collect();
    if mode == Mode::Replace {
        inside.iter().for_each(|one| {
            taken.remove(&one.id);
        });
    }
    let mut there: Vec<(&str, i64, i64)> = inside
        .iter()
        .map(|one| (one.id.as_str(), one.at / 60_000, one.ml))
        .collect();
    let mut put = Vec::new();
    for one in imported {
        if mode == Mode::Merge
            && let Some(index) = there
                .iter()
                .position(|old| old.0 == one.id || (old.1, old.2) == (one.at / 60_000, one.ml))
        {
            there.swap_remove(index);
            continue;
        }
        let id = if mode == Mode::Add || taken.contains(&one.id) {
            new_id()
        } else {
            one.id.clone()
        };
        taken.insert(id.clone());
        put.push(Water { id, ..one });
    }
    let kept: HashSet<&str> = put.iter().map(|one| one.id.as_str()).collect();
    let remove = if mode == Mode::Replace {
        inside
            .iter()
            .filter(|one| !kept.contains(one.id.as_str()))
            .map(|one| one.id.clone())
            .collect()
    } else {
        Vec::new()
    };
    Plan { remove, put }
}

/// `{text, mode?}`: `merge` (the default), `replace` or `add`.
pub fn import(tx: &mut Tx, args: &Value) -> Answer {
    let text = args["text"]
        .as_str()
        .ok_or_else(|| invalid(t!("Choose a file to import.")))?;
    let mode = match args["mode"].as_str() {
        None | Some("merge") => Mode::Merge,
        Some("replace") => Mode::Replace,
        Some("add") => Mode::Add,
        _ => return Err(invalid(t!("mode must be merge, replace or add."))),
    };
    let file = read(text, &chrono::Local).map_err(|problem| no("invalid_file", problem))?;
    let found = file.foods.len() + file.water.as_ref().map_or(0, Vec::len);
    let foods = plan_foods(&tx.data.foods, file.foods, &file.range, mode);
    let water = plan_water(&tx.data.water, file.water, &file.range, mode);
    for id in &foods.remove {
        tx.delete::<Food>(id)?;
    }
    for id in &water.remove {
        tx.delete::<Water>(id)?;
    }
    for food in &foods.put {
        tx.put(food)?;
    }
    for one in &water.put {
        tx.put(one)?;
    }
    let added = foods.put.len() + water.put.len();
    tx.label(t!("Imported a diary file"));
    Ok(ok(json!({
        "added": added, "foods": foods.put.len(), "water": water.put.len(), "skipped": found - added,
        "removed": foods.remove.len() + water.remove.len(), "from": days::iso(file.range.from), "to": days::iso(file.range.to),
    })))
}

// Backups

const KIND: &str = "computer-backup";

/// Everything in the diary and its photos, as one JSON text. There are no secrets in the diary to leave out.
pub fn backup(store: &Store, photos: &HashSet<String>, now: &Now) -> Answer {
    let rows: Vec<Value> = store
        .rows()?
        .into_iter()
        .map(|(kind, id, data)| json!([kind, id, data]))
        .collect();
    let mut pictures = serde_json::Map::new();
    let mut ids: Vec<&String> = photos.iter().collect();
    ids.sort();
    for id in ids {
        if let Some(bytes) = store
            .photo_path(id)
            .and_then(|path| crate::store::read_file(path).ok())
        {
            pictures.insert(id.clone(), BASE64.encode(bytes).into());
        }
    }
    let count = rows.len();
    let file = json!({
        "app": "Fud AI", "kind": KIND, "version": VERSION, "created": now.to_rfc3339_opts(chrono::SecondsFormat::Secs, true), "rows": rows,
        "photos": pictures,
    });
    let name = format!("fud-ai-backup-{}.json", days::iso(now.date_naive()));
    Ok(ok(
        json!({ "name": name, "mime": "application/json", "entries": count, "text": file.to_string() }),
    ))
}

pub struct Backup {
    pub rows: Vec<(String, String, Value)>,
    pub photos: Vec<(String, Vec<u8>)>,
}

/// Reads and checks a whole backup before anything changes.
pub fn read_backup(args: &Value) -> Result<Backup, Stop> {
    let bad = || {
        no(
            "invalid_file",
            t!("This is not a Fud AI backup of a computer, or it is damaged. Nothing was changed."),
        )
    };
    let text = args["text"]
        .as_str()
        .ok_or_else(|| invalid(t!("Choose a backup file.")))?;
    if text.len() > MOST_BACKUP {
        return Err(bad());
    }
    let file: Value =
        serde_json::from_str(text.trim_start_matches('\u{feff}')).map_err(|_| bad())?;
    if file["app"] != "Fud AI" || file["kind"] != KIND {
        return Err(bad());
    }
    if file["version"].as_i64().ok_or_else(bad)? > VERSION {
        return Err(no(
            "invalid_file",
            t!("This backup was made by a newer Fud AI. Update Fud AI to restore it."),
        ));
    }
    let mut seen = HashSet::new();
    let mut rows = Vec::new();
    for row in file["rows"].as_array().ok_or_else(bad)? {
        let (kind, id) = (
            row[0].as_str().ok_or_else(bad)?,
            row[1].as_str().ok_or_else(bad)?,
        );
        if row[2].is_null()
            || !seen.insert((kind, id))
            || !crate::store::is_readable(kind, id, &row[2])
        {
            return Err(bad());
        }
        rows.push((kind.to_string(), id.to_string(), row[2].clone()));
    }
    if rows.is_empty() {
        return Err(bad());
    }
    let mut photos = Vec::new();
    for (id, data) in file["photos"].as_object().into_iter().flatten() {
        photos.push((
            id.clone(),
            data.as_str()
                .and_then(|text| BASE64.decode(text).ok())
                .ok_or_else(bad)?,
        ));
    }
    Ok(Backup { rows, photos })
}

pub fn restore(tx: &mut Tx, rows: &[(String, String, Value)]) -> Answer {
    tx.bulk();
    let wanted: HashSet<(&str, &str)> = rows
        .iter()
        .map(|row| (row.0.as_str(), row.1.as_str()))
        .collect();
    for (kind, id) in tx.rows()? {
        if !wanted.contains(&(kind.as_str(), id.as_str())) {
            tx.erase_row(&kind, &id)?;
        }
    }
    for (kind, id, data) in rows {
        tx.restore(kind, id, data)?;
    }
    tx.label(t!("Restored a backup"));
    Ok(ok(json!({ "entries": rows.len() })))
}
