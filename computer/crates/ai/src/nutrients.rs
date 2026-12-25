//! The nutrients of a food besides calories and macros, by the key a food keeps them under and
//! the one in an AI answer (`shared/nutrients`).
use std::{collections::HashSet, sync::LazyLock};

use serde_json::{Map, Value};

/// `(key of the food, key in an answer)`
pub const ALL: [(&str, &str); 43] = [
    ("sugar", "sugar"),
    ("addedSugar", "added_sugar"),
    ("fiber", "fiber"),
    ("saturatedFat", "saturated_fat"),
    ("monounsaturatedFat", "monounsaturated_fat"),
    ("polyunsaturatedFat", "polyunsaturated_fat"),
    ("transFat", "trans_fat"),
    ("omega3", "omega_3"),
    ("cholesterol", "cholesterol"),
    ("caffeine", "caffeine"),
    ("vitaminA", "vitamin_a"),
    ("thiamin", "thiamin"),
    ("riboflavin", "riboflavin"),
    ("niacin", "niacin"),
    ("pantothenicAcid", "pantothenic_acid"),
    ("vitaminB6", "vitamin_b6"),
    ("vitaminB12", "vitamin_b12"),
    ("vitaminC", "vitamin_c"),
    ("vitaminD", "vitamin_d"),
    ("vitaminE", "vitamin_e"),
    ("vitaminK", "vitamin_k"),
    ("folate", "folate"),
    ("biotin", "biotin"),
    ("choline", "choline"),
    ("sodium", "sodium"),
    ("potassium", "potassium"),
    ("calcium", "calcium"),
    ("iron", "iron"),
    ("magnesium", "magnesium"),
    ("zinc", "zinc"),
    ("phosphorus", "phosphorus"),
    ("selenium", "selenium"),
    ("copper", "copper"),
    ("manganese", "manganese"),
    ("iodine", "iodine"),
    ("creatine", "creatine"),
    ("betaAlanine", "beta_alanine"),
    ("lCitrulline", "l_citrulline"),
    ("lCarnitine", "l_carnitine"),
    ("lArginine", "l_arginine"),
    ("taurine", "taurine"),
    ("betaine", "betaine"),
    ("hmb", "hmb"),
];

/// Kept to a thousandth, because a food often has only hundredths.
const FINE: [&str; 12] = [
    "thiamin",
    "riboflavin",
    "niacin",
    "pantothenicAcid",
    "vitaminB6",
    "biotin",
    "choline",
    "phosphorus",
    "selenium",
    "copper",
    "manganese",
    "iodine",
];

pub fn rounded(key: &str, amount: f64) -> f64 {
    let steps = if FINE.contains(&key) || key.starts_with("label.") {
        1000.0
    } else {
        10.0
    };
    (amount * steps + 0.5).floor() / steps
}

/// JSON numbers or numeric text.
pub fn number(value: &Value) -> Option<f64> {
    match value {
        Value::Number(number) => number.as_f64(),
        Value::String(text) => text.trim().parse().ok(),
        _ => None,
    }
    .filter(|number| number.is_finite())
}

/// Every nutrient of an answer, times `factor`. A missing one stays missing, never 0.
pub fn read(answer: &Value, suffix: &str, factor: f64) -> Map<String, Value> {
    let mut found = Map::new();
    for (key, name) in ALL {
        if let Some(amount) =
            number(&answer[format!("{name}{suffix}")]).filter(|amount| *amount >= 0.0)
        {
            found.insert(key.into(), rounded(key, amount * factor).into());
        }
    }
    let mut names = HashSet::new();
    let others = answer[format!("other_nutrients{suffix}")]
        .as_array()
        .into_iter()
        .flatten();
    for (key, name, amount) in others.filter_map(printed) {
        if names.len() < 20 && names.insert(name) {
            let amount = rounded(&key, amount * factor);
            found.insert(key, amount.into());
        }
    }
    found
}

/// Something else a label prints, such as `label.mcg.Chromium`.
fn printed(item: &Value) -> Option<(String, String, f64)> {
    let name = item["name"]
        .as_str()?
        .split_whitespace()
        .collect::<Vec<_>>()
        .join(" ");
    let unit = match item["unit"].as_str()?.trim().to_lowercase().as_str() {
        "g" => "g",
        "mg" => "mg",
        "mcg" | "µg" | "μg" | "ug" => "mcg",
        "iu" => "IU",
        _ => return None,
    };
    let amount = number(&item["amount"]).filter(|amount| *amount > 0.0)?;
    let fits = (1..=60).contains(&name.chars().count()) && !is_known(&name);
    fits.then(|| (format!("label.{unit}.{name}"), name.to_lowercase(), amount))
}

/// Whether the food has a place for it already, however the label writes it.
fn is_known(name: &str) -> bool {
    let mut plain = String::new();
    let mut inside = false;
    for c in name.to_lowercase().chars() {
        match c {
            '(' => inside = true,
            ')' => inside = false,
            _ if !inside && c.is_ascii_alphanumeric() => plain.push(c),
            _ => {}
        }
    }
    KNOWN.contains(plain.as_str())
}

static KNOWN: LazyLock<HashSet<String>> = LazyLock::new(|| {
    let more = "energy energykcal energykj caloriesfromfat calories calorie kcal kj kilojoules protein proteins totalprotein carbs carb \
        carbohydrate carbohydrates totalcarbohydrate totalcarbohydrates totalcarbs netcarbs netcarbohydrates fat fats totalfat totalfats sugars \
        totalsugar totalsugars ofwhichsugars addedsugars includesaddedsugars fibre fibers fibres dietaryfiber dietaryfibre totalfiber totalfibre \
        totaldietaryfiber totaldietaryfibre saturates saturated saturatedfats saturatedfattyacids ofwhichsaturates monounsaturated \
        monounsaturates monounsaturatedfats monounsaturatedfattyacids polyunsaturated polyunsaturates polyunsaturatedfats \
        polyunsaturatedfattyacids trans transfats transfattyacids omega3s omega3fattyacids omega3fattyacid omega3fat omega3fats totalomega3 \
        totalomega3s totalomega3fattyacids salt saltequivalent sodiumchloride vitb1 b1 vitaminb1 thiamine thiaminhydrochloride \
        thiaminmononitrate vitb2 b2 vitaminb2 riboflavine vitb3 b3 vitaminb3 niacinamide nicotinamide nicotinicacid niacinequivalent \
        niacinequivalents vitb5 b5 vitaminb5 pantothenate calciumpantothenate vitb6 b6 pyridoxine pyridoxin pyridoxinehydrochloride vitb7 b7 \
        vitaminb7 vitb8 b8 vitaminb8 vitaminh vitb9 b9 vitaminb9 folicacid folacin folates totalfolate dietaryfolateequivalents vitb12 b12 \
        cobalamin cyanocobalamin methylcobalamin vita retinol retinolequivalent retinolequivalents vitc ascorbicacid vitd vitamind2 vitamind3 \
        cholecalciferol ergocalciferol vite tocopherol alphatocopherol vitk vitamink1 phylloquinone phosphorous iodide creatinemonohydrate \
        citrulline citrullinemalate lcitrullinemalate carnitine arginine betaineanhydrous ltaurine";
    ALL.iter()
        .map(|(_, name)| name.replace('_', ""))
        .chain(more.split_whitespace().map(str::to_owned))
        .collect()
});

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn labels_follow_the_shared_examples() {
        let file = std::fs::read(concat!(
            env!("CARGO_MANIFEST_DIR"),
            "/../../../shared/nutrients/examples.json"
        ))
        .unwrap();
        let examples: Value = serde_json::from_slice(&file).unwrap();
        for nutrient in examples["nutrients"].as_array().unwrap() {
            let pair = (
                nutrient["storageKey"].as_str().unwrap(),
                nutrient["jsonKey"].as_str().unwrap(),
            );
            assert!(ALL.contains(&pair), "{pair:?}");
        }
        for name in examples["knownNames"].as_array().unwrap() {
            assert!(is_known(name.as_str().unwrap()), "{name}");
        }
        for name in examples["otherNames"].as_array().unwrap() {
            assert!(!is_known(name.as_str().unwrap()), "{name}");
        }
        for case in examples["labelNutrients"].as_array().unwrap() {
            let found = read(
                &json!({ "other_nutrients": case["input"] }),
                "",
                case["factor"].as_f64().unwrap(),
            );
            let expected = case["expected"].as_object().unwrap();
            assert_eq!(found.len(), expected.len(), "{case}");
            for (key, amount) in expected {
                assert!(
                    (found[key].as_f64().unwrap() - amount.as_f64().unwrap()).abs() < 1e-6,
                    "{case}"
                );
            }
        }
    }
}
