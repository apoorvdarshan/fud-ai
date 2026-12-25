//! Packaged foods from Open Food Facts, a free database anyone can add to. No key.
use fud_types::{fail, ok, t};
use reqwest::Client;
use serde_json::{Map, Value, json};

use crate::{
    error::Kind,
    food::tenth,
    http,
    nutrients::{number, rounded},
};

const FIELDS: &str = "product_name,generic_name,brands,quantity,product_quantity,product_quantity_unit,serving_size,serving_quantity,\
    nutriments,ingredients_text,allergens_tags,traces_tags,nutriscore_grade,nova_group,image_front_url";

pub async fn look_up(client: &Client, base_url: &str, code: &str) -> Value {
    let code: String = code
        .chars()
        .filter(|c| !c.is_whitespace() && *c != '-')
        .collect();
    if code.len() < 6 || code.len() > 24 || !code.bytes().all(|byte| byte.is_ascii_digit()) {
        return fail(
            "bad_barcode",
            t!("That isn't a barcode number. It has 8 to 14 digits."),
        );
    }
    let request = client
        .get(format!("{base_url}/api/v2/product/{code}.json"))
        .query(&[("fields", FIELDS)])
        .timeout(std::time::Duration::from_secs(20));
    let response = match request.send().await {
        Ok(response) => response,
        Err(error) => {
            return match http::network(&error).kind {
                Kind::Timeout => fail(
                    "timeout",
                    t!("Open Food Facts took too long to answer. Try again."),
                ),
                Kind::Offline => fail(
                    "offline",
                    t!("You seem to be offline. Check your connection and try again."),
                ),
                _ => fail(
                    "connection",
                    t!("Couldn't reach Open Food Facts. Try again."),
                ),
            };
        }
    };
    let missing = || {
        fail(
            "not_found",
            t!(
                "This product isn't in Open Food Facts. Take a photo of the nutrition label instead."
            ),
        )
    };
    match response.status().as_u16() {
        404 => return missing(),
        429 => {
            return fail(
                "rate_limit",
                t!("Too many barcode lookups. Wait a moment and try again."),
            );
        }
        200..300 => {}
        _ => {
            return fail(
                "unavailable",
                t!("Open Food Facts isn't available right now. Try again later."),
            );
        }
    }
    let Ok(answer) = http::read_json(response).await else {
        return fail(
            "unavailable",
            t!("Open Food Facts isn't available right now. Try again later."),
        );
    };
    if answer["status"] == 0 || !answer["product"].is_object() {
        return missing();
    }
    match food(&answer["product"], &code) {
        Some(food) => ok(json!({ "food": food })),
        None => fail(
            "no_nutrition",
            t!(
                "This product has no nutrition values yet. Take a photo of the nutrition label instead."
            ),
        ),
    }
}

/// `(key of the food, Open Food Facts' name, from grams to the unit)`
const NUTRIENTS: [(&str, &str, f64); 43] = [
    ("sugar", "sugars", 1.0),
    ("addedSugar", "added-sugars", 1.0),
    ("fiber", "fiber", 1.0),
    ("saturatedFat", "saturated-fat", 1.0),
    ("monounsaturatedFat", "monounsaturated-fat", 1.0),
    ("polyunsaturatedFat", "polyunsaturated-fat", 1.0),
    ("transFat", "trans-fat", 1.0),
    ("omega3", "omega-3-fat", 1.0),
    ("cholesterol", "cholesterol", 1e3),
    ("caffeine", "caffeine", 1e3),
    ("sodium", "sodium", 1e3),
    ("potassium", "potassium", 1e3),
    ("calcium", "calcium", 1e3),
    ("iron", "iron", 1e3),
    ("magnesium", "magnesium", 1e3),
    ("zinc", "zinc", 1e3),
    ("vitaminA", "vitamin-a", 1e6),
    ("vitaminC", "vitamin-c", 1e3),
    ("vitaminD", "vitamin-d", 1e6),
    ("vitaminB12", "vitamin-b12", 1e6),
    ("vitaminE", "vitamin-e", 1e3),
    ("vitaminK", "vitamin-k", 1e6),
    ("folate", "folates", 1e6),
    ("thiamin", "vitamin-b1", 1e3),
    ("riboflavin", "vitamin-b2", 1e3),
    ("niacin", "vitamin-pp", 1e3),
    ("pantothenicAcid", "pantothenic-acid", 1e3),
    ("vitaminB6", "vitamin-b6", 1e3),
    ("biotin", "biotin", 1e6),
    ("choline", "choline", 1e3),
    ("phosphorus", "phosphorus", 1e3),
    ("selenium", "selenium", 1e6),
    ("copper", "copper", 1e3),
    ("manganese", "manganese", 1e3),
    ("iodine", "iodine", 1e6),
    ("creatine", "creatine", 1.0),
    ("betaAlanine", "beta-alanine", 1.0),
    ("lCitrulline", "l-citrulline", 1.0),
    ("lCarnitine", "l-carnitine", 1.0),
    ("lArginine", "l-arginine", 1.0),
    ("taurine", "taurine", 1.0),
    ("betaine", "betaine", 1.0),
    ("hmb", "hmb", 1.0),
];

fn food(product: &Value, code: &str) -> Option<Value> {
    let serving = number(&product["serving_quantity"])
        .or_else(|| grams_in(product["serving_size"].as_str()?))
        .unwrap_or(100.0)
        .max(1.0);
    let values = &product["nutriments"];
    let value = |name: &str| {
        number(&values[format!("{name}_serving")])
            .or_else(|| Some(number(&values[format!("{name}_100g")])? * serving / 100.0))
            .filter(|amount| *amount >= 0.0)
    };
    let calories = value("energy-kcal").or_else(|| Some(value("energy")? * 0.239_005_736_14));
    let (protein, carbs, fat) = (value("proteins"), value("carbohydrates"), value("fat"));
    if [calories, protein, carbs, fat].iter().all(Option::is_none) {
        return None;
    }
    let nutrients: Map<String, Value> = NUTRIENTS
        .iter()
        .filter_map(|(key, name, unit)| {
            Some(((*key).to_owned(), rounded(key, value(name)? * unit).into()))
        })
        .collect();

    let text = |key: &str| {
        product[key]
            .as_str()
            .map(str::trim)
            .filter(|text| !text.is_empty())
    };
    let brand = text("brands")
        .and_then(|brands| brands.split(',').next())
        .map(str::trim)
        .filter(|brand| !brand.is_empty());
    let name = text("product_name")
        .or_else(|| text("generic_name"))
        .or(brand)
        .map_or_else(|| t!("Barcode {code}"), str::to_owned);
    let mut options = vec![json!({ "unit": "serving", "grams": serving })];
    if let Some(package) = package_grams(product).filter(|package| (package - serving).abs() > 0.01)
    {
        options.push(json!({ "unit": "package", "grams": package }));
    }
    let tags = |key: &str| -> Vec<String> {
        let list = product[key]
            .as_array()
            .into_iter()
            .flatten()
            .filter_map(Value::as_str);
        list.map(|tag| {
            tag.split_once(':')
                .map_or(tag, |(_, name)| name)
                .replace(['-', '_'], " ")
        })
        .take(16)
        .collect()
    };
    Some(json!({
        "name": name,
        "brand": brand,
        "emoji": "🏷️",
        "grams": serving,
        "serving": { "amount": 1, "unit": "serving", "options": options },
        "calories": calories.unwrap_or(0.0).round() as i64,
        "protein": tenth(protein.unwrap_or(0.0)),
        "carbs": tenth(carbs.unwrap_or(0.0)),
        "fat": tenth(fat.unwrap_or(0.0)),
        "nutrients": nutrients,
        "ingredients": [],
        "allergens": tags("allergens_tags"),
        "traces": tags("traces_tags"),
        "ingredientsText": text("ingredients_text"),
        "imageUrl": text("image_front_url").filter(|url| url.starts_with("https://images.openfoodfacts.org/")),
        "barcode": code,
        "confidence": "label",
    }))
}

fn package_grams(product: &Value) -> Option<f64> {
    let known = number(&product["product_quantity"]).zip(product["product_quantity_unit"].as_str());
    if let Some(grams) = known.and_then(|(amount, unit)| to_grams(amount, unit)) {
        return Some(grams);
    }
    // "6 x 30 g" would be one of the six.
    let quantity = product["quantity"].as_str()?.trim();
    let plain = quantity
        .trim_end_matches(|c: char| c.is_ascii_alphabetic())
        .trim();
    plain
        .chars()
        .all(|c| c.is_ascii_digit() || ".,".contains(c))
        .then(|| grams_in(quantity))
        .flatten()
}

fn to_grams(amount: f64, unit: &str) -> Option<f64> {
    let factor = match unit.to_lowercase().as_str() {
        "g" | "ml" => 1.0,
        "kg" | "l" => 1000.0,
        "mg" => 0.001,
        "oz" => 28.3495,
        "fl oz" => 29.5735,
        _ => return None,
    };
    Some(amount * factor).filter(|grams| *grams > 0.0)
}

/// "30 g (1 cup)" → 30
fn grams_in(text: &str) -> Option<f64> {
    let text = text
        .to_lowercase()
        .replace(',', ".")
        .replace("fl. oz", "fl oz");
    let mut rest = text.as_str();
    while let Some(start) = rest.find(|c: char| c.is_ascii_digit()) {
        rest = &rest[start..];
        let end = rest
            .find(|c: char| !c.is_ascii_digit() && c != '.')
            .unwrap_or(rest.len());
        let (amount, after) = rest.split_at(end);
        let after = after.trim_start();
        let unit = ["fl oz", "kg", "mg", "ml", "oz", "g", "l"]
            .into_iter()
            .find(|unit| after.starts_with(unit));
        if let (Ok(amount), Some(unit)) = (amount.trim_end_matches('.').parse(), unit) {
            return to_grams(amount, unit);
        }
        rest = after;
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn servings() {
        for (text, grams) in [
            ("30 g (1 cup)", Some(30.0)),
            ("1 bar (45g)", Some(45.0)),
            ("0,33 l", Some(330.0)),
            ("2 cookies", None),
        ] {
            assert_eq!(grams_in(text), grams, "{text}");
        }
    }

    #[test]
    fn a_product() {
        let product = json!({ "product_name": "Oat Bar", "brands": "Acme, Other", "serving_size": "40 g", "product_quantity": "200", "product_quantity_unit": "g",
            "nutriments": { "energy-kcal_100g": 400, "proteins_100g": "10", "carbohydrates_100g": 60, "fat_100g": 12.5, "sodium_100g": 0.2, "fiber_serving": 3 },
            "allergens_tags": ["en:gluten"], "image_front_url": "http://evil.example/a.jpg" });
        let food = food(&product, "123").unwrap();
        assert_eq!(
            (&food["calories"], &food["protein"], &food["fat"]),
            (&json!(160), &json!(4.0), &json!(5.0))
        );
        assert_eq!(food["nutrients"], json!({ "fiber": 3.0, "sodium": 80.0 }));
        assert_eq!(
            (&food["brand"], &food["allergens"], &food["imageUrl"]),
            (&json!("Acme"), &json!(["gluten"]), &Value::Null)
        );
        assert_eq!(
            food["serving"]["options"][1],
            json!({ "unit": "package", "grams": 200.0 })
        );
    }
}
