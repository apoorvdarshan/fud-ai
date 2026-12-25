//! From an AI answer to a food, with the checks of the phone's parsers.
use fud_types::t;
use serde_json::{Map, Value, json};

use crate::{
    error::{Kind, Result},
    nutrients::{self, number},
    prompts, reference,
};

/// The same IDs as `CanonicalFoodAllergens` on the phone.
const ALLERGENS: [&str; 15] = [
    "milk",
    "egg",
    "peanut",
    "tree nut",
    "wheat",
    "gluten",
    "soy",
    "fish",
    "shellfish",
    "sesame",
    "celery",
    "mustard",
    "lupin",
    "sulphite",
    "mollusc",
];

pub struct Wanted<'a> {
    pub text: Option<&'a str>,
    pub photos: usize,
    /// `food`, `label` or `auto`.
    pub kind: &'a str,
    pub language: (&'a str, &'a str),
    pub reference: bool,
}

impl Wanted<'_> {
    pub fn is_label(&self) -> bool {
        self.kind == "label" && self.photos > 0
    }

    /// In the order of `shared/ai-prompts`.
    pub fn prompt(&self) -> String {
        let text = self.text.unwrap_or_default().trim();
        let main = match self.photos {
            0 => prompts::text("food.text", &[("description", text)]),
            _ if self.is_label() => prompts::text("label.per_100g", &[]),
            1 if self.kind == "food" => prompts::text("food.photo", &[]),
            1 => prompts::text("food.photo_or_label", &[]),
            _ => prompts::text("food.photos", &[]),
        };
        let mut parts = vec![main];
        if self.photos > 0 && !text.is_empty() {
            parts.push(prompts::text("food.note", &[("description", text)]));
        }
        parts.push(self.closing());
        parts.join("\n\n")
    }

    fn closing(&self) -> String {
        let mut parts = vec![
            prompts::text(
                "food.language",
                &[
                    ("language", self.language.1),
                    ("language_code", self.language.0),
                ],
            ),
            prompts::text("food.allergens", &[("allergen_ids", &ALLERGENS.join(", "))]),
        ];
        if self.reference && !self.is_label() {
            parts.push(prompts::text("food.usda_names", &[]));
        }
        parts.join("\n\n")
    }

    /// Asks for the same food with a correction.
    pub fn refine_prompt(&self, food: &Value, instruction: &str) -> String {
        let keep = [
            "name",
            "brand",
            "grams",
            "serving",
            "calories",
            "protein",
            "carbs",
            "fat",
            "nutrients",
            "ingredients",
        ];
        let known: Map<String, Value> = keep
            .iter()
            .filter(|key| !food[**key].is_null())
            .map(|key| ((*key).to_owned(), food[*key].clone()))
            .collect();
        [
            "Correct this food analysis with what the user says about it. Change only what follows from their words, and keep every other value as it is. When the amount changes, scale all values. When a food is added or taken out, update the ingredients and the totals.".into(),
            format!("Current analysis:\n{}", Value::Object(known)),
            format!("The user says: {}", instruction.trim()),
            format!("{}\n{{\"name\":\"...\",\"emoji\":\"<single specific food emoji>\",{}", prompts::text("json_only", &[]), prompts::text("food.fields", &[])),
            prompts::text("food.rules", &[]),
            self.closing(),
        ]
        .join("\n\n")
    }

    pub fn read(&self, answer: &str) -> Result<Vec<Value>> {
        let json = extract_json(answer).ok_or(Kind::Unreadable)?;
        let list = json
            .as_array()
            .or_else(|| json["foods"].as_array())
            .cloned()
            .unwrap_or_else(|| vec![json]);
        let foods: Vec<Value> = list
            .iter()
            .filter_map(|item| {
                if self.is_label() {
                    label(item)
                } else {
                    food(item, self.reference)
                }
            })
            .collect();
        if foods.is_empty() || foods.len() < list.len() {
            Err(Kind::Unreadable.into())
        } else {
            Ok(foods)
        }
    }
}

/// The first JSON value in a text, with or without a code fence or words around it.
pub fn extract_json(text: &str) -> Option<Value> {
    let mut text = text.trim();
    let lower = text.to_ascii_lowercase();
    if let Some(start) = lower
        .find("```json")
        .map(|at| at + 7)
        .or_else(|| lower.find("```").map(|at| at + 3))
    {
        text = &text[start..];
        text = text.rfind("```").map_or(text, |end| &text[..end]);
    }
    let start = text.find('{')?;
    let start = text
        .find('[')
        .filter(|at| *at < start && text[at + 1..start].trim().is_empty())
        .unwrap_or(start);
    let parse = |text: &str| {
        serde_json::Deserializer::from_str(text)
            .into_iter::<Value>()
            .next()?
            .ok()
    };
    parse(&text[start..]).or_else(|| parse(&without_trailing_commas(&text[start..])))
}

fn without_trailing_commas(text: &str) -> String {
    let mut result = String::with_capacity(text.len());
    let (mut inside, mut escaped) = (false, false);
    for (at, c) in text.char_indices() {
        if inside {
            (inside, escaped) = (escaped || c != '"', !escaped && c == '\\');
        } else if c == '"' {
            inside = true;
        } else if c == ',' && text[at + 1..].trim_start().starts_with(['}', ']']) {
            continue;
        }
        result.push(c);
    }
    result
}

/// No food comes near this; a larger number is a mistake.
const MOST: f64 = 100_000.0;

fn amount(value: &Value) -> Option<f64> {
    number(value).filter(|amount| (0.0..=MOST).contains(amount))
}

pub fn tenth(value: f64) -> f64 {
    (value * 10.0 + 0.5).floor() / 10.0
}

fn whole(value: f64) -> i64 {
    (value + 0.5).floor() as i64
}

fn food(json: &Value, use_reference: bool) -> Option<Value> {
    let name = text(&json["name"])?;
    let calories = amount(&json["calories"])?;
    let macros = [
        amount(&json["protein"])?,
        amount(&json["carbs"])?,
        amount(&json["fat"])?,
    ];
    let grams = amount(&json["serving_size_grams"]).filter(|grams| *grams > 0.0);
    let mut result = json!({
        "name": name,
        "brand": text(&json["brand"]),
        "emoji": text(&json["emoji"]),
        "grams": grams,
        "serving": serving(json, grams),
        "calories": whole(calories),
        "protein": tenth(macros[0]),
        "carbs": tenth(macros[1]),
        "fat": tenth(macros[2]),
        "nutrients": nutrients::read(json, "", 1.0),
        "ingredients": [],
        "allergens": allergens(&json["allergens"]),
        "confidence": "estimate",
    });
    let mut items = ingredients(&json["ingredients"], calories, grams);
    if use_reference {
        apply_reference(json, &mut result, &mut items, calories, grams);
    }
    if !items.is_empty() {
        // The parts are what the person sees and changes, so the total has to be their sum.
        let sum = |key: &str| {
            items
                .iter()
                .filter_map(|item| item[key].as_f64())
                .fold(0.0, |sum, value| sum + value)
        };
        result["calories"] = whole(sum("calories")).into();
        for key in ["protein", "carbs", "fat"] {
            result[key] = tenth(sum(key)).into();
        }
        for item in &mut items {
            if let Some(item) = item.as_object_mut() {
                item.shift_remove("usda");
                item.shift_remove("listed");
            }
        }
        result["ingredients"] = items.into();
    }
    Some(result)
}

fn text(value: &Value) -> Option<&str> {
    value
        .as_str()
        .map(str::trim)
        .filter(|text| !text.is_empty())
}

fn allergens(value: &Value) -> Vec<&'static str> {
    let named = |id: &&str| {
        value
            .as_array()
            .into_iter()
            .flatten()
            .filter_map(Value::as_str)
            .any(|name| name.trim().eq_ignore_ascii_case(id))
    };
    ALLERGENS.into_iter().filter(named).collect()
}

/// How much it is, in the best unit, and the other units to choose from.
fn serving(json: &Value, grams: Option<f64>) -> Value {
    let units = units(json, grams).unwrap_or_default();
    let options: Vec<Value> = units
        .iter()
        .map(|(unit, _, grams)| json!({ "unit": unit, "grams": grams }))
        .collect();
    match (units.first(), grams) {
        (Some((unit, amount, _)), Some(_)) => {
            json!({ "amount": amount, "unit": unit, "options": options })
        }
        (_, Some(grams)) => json!({ "amount": grams, "unit": "g", "options": options }),
        _ => json!({ "amount": 1, "unit": "serving", "options": [] }),
    }
}

/// `(unit, quantity, grams of one)`; one that doesn't fit the weight makes the whole list doubtful.
fn units(json: &Value, total: Option<f64>) -> Option<Vec<(String, f64, f64)>> {
    let mut found: Vec<(String, f64, f64)> = Vec::new();
    for option in json["unit_options"].as_array()? {
        let unit = text(&option["unit"])?;
        let quantity = option["quantity"]
            .as_f64()
            .filter(|quantity| *quantity > 0.0)?;
        let grams = option["grams_per_unit"]
            .as_f64()
            .filter(|grams| *grams > 0.0)?;
        let is_grams = matches!(unit.to_lowercase().as_str(), "g" | "gram" | "grams");
        let fits = total
            .is_none_or(|total| (quantity * grams - total).abs() <= f64::max(5.0, total * 0.15));
        if is_grams || !fits {
            return None;
        }
        if !found
            .iter()
            .any(|(known, ..)| known.eq_ignore_ascii_case(unit))
        {
            found.push((unit.to_owned(), quantity, grams));
        }
    }
    found.truncate(4);
    Some(found)
}

/// The breakdown replaces the totals, so it is complete or absent (`parseIngredientBreakdown`).
fn ingredients(value: &Value, meal_calories: f64, meal_grams: Option<f64>) -> Vec<Value> {
    let list = value.as_array().map(Vec::as_slice).unwrap_or_default();
    if list.len() > 20 {
        return Vec::new();
    }
    let read = |item: &Value| {
        let grams = match number(&item["grams"]) {
            Some(grams) if !(0.0..=MOST).contains(&grams) => return None,
            grams => grams.filter(|grams| *grams > 0.0),
        };
        let calories = amount(&item["calories"])?;
        // Nothing to work the weight out from.
        if grams.is_none() && calories <= 0.0 {
            return None;
        }
        let mut result = json!({
            "name": text(&item["name"])?, "grams": grams, "calories": calories, "protein": amount(&item["protein"])?,
            "carbs": amount(&item["carbs"])?, "fat": amount(&item["fat"])?, "usda": item["usda"], "listed": grams.is_some(),
        });
        let allergens = allergens(&item["allergens"]);
        if !allergens.is_empty() {
            result["allergens"] = allergens.into();
        }
        Some(result)
    };
    let Some(mut items) = list.iter().map(read).collect::<Option<Vec<Value>>>() else {
        return Vec::new();
    };

    let missing: f64 = items
        .iter()
        .filter(|item| item["grams"].is_null())
        .filter_map(|item| item["calories"].as_f64())
        .sum();
    if missing > 0.0 {
        let listed: f64 = items.iter().filter_map(|item| item["grams"].as_f64()).sum();
        let left = meal_grams.unwrap_or(0.0) - listed;
        // Pure fat has 9 kcal per gram; more isn't a real food.
        if left <= 0.0 || missing / left > 9.0 {
            return Vec::new();
        }
        for item in items.iter_mut().filter(|item| item["grams"].is_null()) {
            item["grams"] = tenth(item["calories"].as_f64().unwrap_or(0.0) * left / missing).into();
        }
    }
    for item in &mut items {
        item["calories"] = whole(item["calories"].as_f64().unwrap_or(0.0)).into();
    }
    let sum: f64 = items
        .iter()
        .filter_map(|item| item["calories"].as_f64())
        .sum();
    if meal_calories > 0.0 && !(0.5..=1.5).contains(&(sum / meal_calories)) {
        return Vec::new();
    }
    items
}

/// USDA's values where the names are clear (`shared/reference-foods`).
fn apply_reference(
    json: &Value,
    result: &mut Value,
    items: &mut [Value],
    calories: f64,
    grams: Option<f64>,
) {
    let look_up = |name: &Value, calories: f64, grams: f64| {
        let food = reference::find(text(name)?)?;
        reference::plausible(calories / grams * 100.0, food.value("kcal")?).then_some(food)
    };
    let mut matched = Vec::new();
    let mut every_one = true;
    let fill = |target: &mut Value, food: &reference::Food, grams: f64| {
        target["calories"] = whole(food.value("kcal").unwrap_or(0.0) * grams / 100.0).into();
        for key in ["protein", "carbs", "fat"] {
            target[key] = tenth(food.value(key).unwrap_or(0.0) * grams / 100.0).into();
        }
        target["reference"] = food.name.clone().into();
    };
    if items.is_empty() {
        // A breakdown that was dropped doesn't make it a single food.
        if json["ingredients"]
            .as_array()
            .is_some_and(|list| !list.is_empty())
        {
            return;
        }
        let Some(grams) = grams else { return };
        let Some(food) = look_up(&json["usda"], calories, grams) else {
            return;
        };
        fill(result, &food, grams);
        result["confidence"] = "reference".into();
        matched.push((food, grams));
    } else {
        for (item, answer) in items
            .iter_mut()
            .zip(json["ingredients"].as_array().into_iter().flatten())
        {
            let grams = item["grams"].as_f64().filter(|_| item["listed"] == true);
            // The energy check uses the model's own number, before rounding.
            let food = grams
                .zip(number(&answer["calories"]))
                .and_then(|(grams, calories)| {
                    Some((look_up(&item["usda"], calories, grams)?, grams))
                });
            match food {
                Some((food, grams)) => {
                    fill(item, &food, grams);
                    matched.push((food, grams));
                }
                None => every_one = false,
            }
        }
    }
    if !every_one {
        return;
    }
    for (key, column) in nutrients::ALL {
        let amounts: Option<Vec<f64>> = matched
            .iter()
            .map(|(food, grams)| Some(food.value(column)? * grams / 100.0))
            .collect();
        if let Some(amounts) = amounts.filter(|amounts| !amounts.is_empty()) {
            let sum = amounts.into_iter().fold(0.0, |sum, amount| sum + amount);
            result["nutrients"][key] = nutrients::rounded(key, sum).into();
        }
    }
}

/// A nutrition label, for one serving or 100 g.
fn label(json: &Value) -> Option<Value> {
    let per_100 = |key: &str| amount(&json[format!("{key}_per_100g")]);
    let grams = amount(&json["serving_size_grams"]).filter(|grams| *grams > 0.0);
    let factor = grams.unwrap_or(100.0) / 100.0;
    let scaled = |key: &str| Some(tenth(per_100(key)? * factor));
    Some(json!({
        "name": text(&json["name"])?,
        "brand": text(&json["brand"]),
        "emoji": "🏷️",
        "grams": grams.unwrap_or(100.0),
        "serving": serving(json, Some(grams.unwrap_or(100.0))),
        "calories": whole(per_100("calories")? * factor),
        "protein": scaled("protein")?,
        "carbs": scaled("carbs")?,
        "fat": scaled("fat")?,
        "nutrients": nutrients::read(json, "_per_100g", factor),
        "ingredients": [],
        "allergens": allergens(&json["allergens"]),
        "confidence": "label",
    }))
}

/// Keeps what a correction can't know, such as the photo or the barcode.
pub fn merge(old: &Value, new: Value) -> Value {
    let (Some(old), Value::Object(new)) = (old.as_object(), new) else {
        return old.clone();
    };
    let mut result = old.clone();
    for (key, value) in new {
        if !value.is_null() || !result.contains_key(&key) {
            result.insert(key, value);
        }
    }
    result.into()
}

pub fn progress(wanted: &Wanted) -> String {
    match wanted.photos {
        _ if wanted.is_label() => t!("Reading the label"),
        0 => t!("Working out the nutrition"),
        1 => t!("Looking at your photo"),
        _ => t!("Looking at your photos"),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn wanted(kind: &str, photos: usize, reference: bool) -> Wanted<'_> {
        Wanted {
            text: None,
            photos,
            kind,
            language: ("en", "English"),
            reference,
        }
    }

    #[test]
    fn reference_values_follow_the_shared_examples() {
        let file = std::fs::read(concat!(
            env!("CARGO_MANIFEST_DIR"),
            "/../../../shared/reference-foods/examples.json"
        ))
        .unwrap();
        let examples: Value = serde_json::from_slice(&file).unwrap();
        let near = |a: &Value, b: &Value, what: &str| {
            assert!(
                (a.as_f64().unwrap() - b.as_f64().unwrap()).abs() < 1e-6,
                "{what}: {a} is not {b}"
            );
        };
        for case in examples["responses"].as_array().unwrap() {
            let name = case["name"].as_str().unwrap();
            let foods = wanted("food", 1, true)
                .read(&case["response"].to_string())
                .unwrap();
            let (food, expected) = (&foods[0], &case["expected"]);
            for key in ["calories", "protein", "carbs", "fat"] {
                near(&food[key], &expected[key], &format!("{name}, {key}"));
            }
            assert_eq!(food["reference"], expected["referenceFood"], "{name}");
            for (at, ingredient) in expected["ingredients"]
                .as_array()
                .unwrap()
                .iter()
                .enumerate()
            {
                assert_eq!(
                    food["ingredients"][at]["reference"], ingredient["referenceFood"],
                    "{name}"
                );
                for key in ["calories", "protein", "carbs", "fat"] {
                    near(
                        &food["ingredients"][at][key],
                        &ingredient[key],
                        &format!("{name}, {at} {key}"),
                    );
                }
            }
            for (key, column) in nutrients::ALL {
                match &expected["nutrients"][column] {
                    Value::Null => {}
                    amount => near(
                        &food["nutrients"][key],
                        amount,
                        &format!("{name}, {column}"),
                    ),
                }
            }
        }
    }

    #[test]
    fn untidy_answers_are_read() {
        let answer = "Sure! ```json\n{\"name\":\"Toast \",\"calories\":\"156\",\"protein\":5,\"carbs\":28,\"fat\":2,\"serving_size_grams\":60,\
            \"unit_options\":[{\"unit\":\"slice\",\"quantity\":2,\"grams_per_unit\":30}],\"fiber\":null,\"allergens\":[\"Gluten\",\"magic\"],}\n``` Enjoy";
        let food = &wanted("food", 0, false).read(answer).unwrap()[0];
        assert_eq!(food["name"], "Toast");
        assert_eq!(food["calories"], 156);
        assert_eq!(food["serving"]["amount"], 2.0);
        assert_eq!(food["allergens"], json!(["gluten"]));
        assert!(food["nutrients"].get("fiber").is_none());
        for bad in [
            "",
            "I can't help with that.",
            "{\"name\":\"x\"}",
            "{\"name\":\"x\",\"calories\":-5,\"protein\":1,\"carbs\":1,\"fat\":1}",
        ] {
            assert!(wanted("food", 0, false).read(bad).is_err(), "{bad}");
        }
    }

    #[test]
    fn a_breakdown_is_complete_or_absent() {
        let base = |ingredients: Value| json!({ "name": "Meal", "calories": 500, "protein": 1, "carbs": 1, "fat": 1, "serving_size_grams": 400, "ingredients": ingredients });
        let part = |grams: f64, calories: f64| json!({ "name": "a", "grams": grams, "calories": calories, "protein": 10, "carbs": 10, "fat": 10 });
        let read = |ingredients: Value| {
            wanted("food", 1, false)
                .read(&base(ingredients).to_string())
                .unwrap()
                .remove(0)
        };

        let repaired = read(json!([part(200.0, 260.0), part(0.0, 240.0)]));
        assert_eq!(repaired["ingredients"][1]["grams"], 200.0);
        assert_eq!(repaired["protein"], 20.0);
        // Too little of the meal, or a weight that can't be real.
        assert_eq!(read(json!([part(100.0, 100.0)]))["ingredients"], json!([]));
        assert_eq!(
            read(json!([part(390.0, 260.0), part(0.0, 240.0)]))["ingredients"],
            json!([])
        );
    }

    #[test]
    fn labels_are_for_one_serving() {
        let answer = json!({ "name": "Bar", "calories_per_100g": 400, "protein_per_100g": 20, "carbs_per_100g": 50, "fat_per_100g": 10,
            "serving_size_grams": 40, "sodium_per_100g": 200, "other_nutrients_per_100g": [{ "name": "Chromium", "amount": 35, "unit": "mcg" }] });
        let food = &wanted("label", 1, false).read(&answer.to_string()).unwrap()[0];
        assert_eq!(
            (&food["calories"], &food["protein"]),
            (&json!(160), &json!(8.0))
        );
        assert_eq!(
            food["nutrients"],
            json!({ "sodium": 80.0, "label.mcg.Chromium": 14.0 })
        );
    }
}
