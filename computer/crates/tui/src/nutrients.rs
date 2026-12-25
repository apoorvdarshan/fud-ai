//! Names of the nutrients the AI may give, for foods that aren't in the diary yet.
use fud_types::Value;

const NAMES: [(&str, &str, &str); 43] = [
    ("fiber", "Fiber", "g"),
    ("sugar", "Sugar", "g"),
    ("addedSugar", "Added Sugar", "g"),
    ("saturatedFat", "Saturated Fat", "g"),
    ("monounsaturatedFat", "Mono Unsat. Fat", "g"),
    ("polyunsaturatedFat", "Poly Unsat. Fat", "g"),
    ("transFat", "Trans Fat", "g"),
    ("omega3", "Omega-3", "g"),
    ("cholesterol", "Cholesterol", "mg"),
    ("caffeine", "Caffeine", "mg"),
    ("sodium", "Sodium", "mg"),
    ("potassium", "Potassium", "mg"),
    ("calcium", "Calcium", "mg"),
    ("iron", "Iron", "mg"),
    ("magnesium", "Magnesium", "mg"),
    ("zinc", "Zinc", "mg"),
    ("phosphorus", "Phosphorus", "mg"),
    ("selenium", "Selenium", "mcg"),
    ("copper", "Copper", "mg"),
    ("manganese", "Manganese", "mg"),
    ("iodine", "Iodine", "mcg"),
    ("vitaminA", "Vitamin A", "mcg"),
    ("thiamin", "Vitamin B1", "mg"),
    ("riboflavin", "Vitamin B2", "mg"),
    ("niacin", "Vitamin B3", "mg"),
    ("pantothenicAcid", "Vitamin B5", "mg"),
    ("vitaminB6", "Vitamin B6", "mg"),
    ("vitaminB12", "Vitamin B12", "mcg"),
    ("vitaminC", "Vitamin C", "mg"),
    ("vitaminD", "Vitamin D", "mcg"),
    ("vitaminE", "Vitamin E", "mg"),
    ("vitaminK", "Vitamin K", "mcg"),
    ("folate", "Folate", "mcg"),
    ("biotin", "Biotin", "mcg"),
    ("choline", "Choline", "mg"),
    ("creatine", "Creatine", "g"),
    ("betaAlanine", "Beta-Alanine", "g"),
    ("lCitrulline", "L-Citrulline", "g"),
    ("lCarnitine", "L-Carnitine", "g"),
    ("lArginine", "L-Arginine", "g"),
    ("taurine", "Taurine", "g"),
    ("betaine", "Betaine", "g"),
    ("hmb", "HMB", "g"),
];

pub struct Row {
    pub key: String,
    pub label: String,
    pub unit: String,
    pub value: Option<f64>,
    pub estimated: bool,
}

/// From a diary entry (a list with names) or from the AI (`{fiber: 4}`), known ones first.
pub fn rows(food: &Value) -> Vec<Row> {
    let mut rows: Vec<Row> = match &food["nutrients"] {
        Value::Array(list) => list
            .iter()
            .map(|one| Row {
                key: one["key"].as_str().unwrap_or("").into(),
                label: one["label"].as_str().unwrap_or("").into(),
                unit: one["unit"].as_str().unwrap_or("").into(),
                value: one["value"].as_f64(),
                estimated: one["estimated"] == true,
            })
            .collect(),
        map => NAMES
            .iter()
            .map(|(key, label, unit)| Row {
                key: (*key).into(),
                label: (*label).into(),
                unit: (*unit).into(),
                value: map[*key].as_f64(),
                estimated: false,
            })
            .collect(),
    };
    rows.sort_by_key(|row| row.value.is_none());
    rows
}

pub fn set(food: &mut Value, key: &str, value: Option<f64>) {
    let value = value.map_or(Value::Null, Value::from);
    match &mut food["nutrients"] {
        Value::Array(list) => {
            if let Some(one) = list.iter_mut().find(|one| one["key"] == key) {
                one["value"] = value;
                one["estimated"] = false.into();
            }
        }
        map => {
            if !map.is_object() {
                *map = Value::Object(Default::default());
            }
            map[key] = value;
        }
    }
}

pub fn scale(food: &mut Value, factor: f64) {
    let times = |value: &mut Value| {
        if let Some(number) = value.as_f64() {
            *value = (number * factor).into();
        }
    };
    match &mut food["nutrients"] {
        Value::Array(list) => list.iter_mut().for_each(|one| times(&mut one["value"])),
        Value::Object(map) => map.values_mut().for_each(times),
        _ => {}
    }
}

/// `{key: value}` of the known ones.
pub fn map(food: &Value) -> Value {
    match &food["nutrients"] {
        Value::Array(list) => list
            .iter()
            .filter(|one| !one["value"].is_null())
            .map(|one| {
                (
                    one["key"].as_str().unwrap_or("").to_string(),
                    one["value"].clone(),
                )
            })
            .collect(),
        other => other.clone(),
    }
}
