//! The nutrients Fud AI keeps besides calories, protein, carbs and fat.
use std::collections::BTreeMap;

pub struct Nutrient {
    /// As stored and as in `tools.json`: `addedSugar`.
    pub key: &'static str,
    /// As in exports: `added_sugar`.
    pub json: &'static str,
    pub label: &'static str,
    pub unit: &'static str,
    pub group: &'static str,
    /// `None` for the two without a goal.
    pub goal: Option<Goal>,
}

pub struct Goal {
    pub limit: bool,
    pub default: f64,
    pub low: f64,
    pub high: f64,
    pub step: f64,
    /// Stored goals are whole numbers of 1/scale.
    pub scale: f64,
}

const DETAILED: &str = "Detailed Nutrition";
const VITAMINS: &str = "Vitamins";
const MINERALS: &str = "Minerals";
const SUPPLEMENTS: &str = "Supplements";

type Numbers = (bool, f64, f64, f64, f64, f64);

const fn n(
    key: &'static str,
    json: &'static str,
    label: &'static str,
    unit: &'static str,
    group: &'static str,
    g: Numbers,
) -> Nutrient {
    let goal = Goal {
        limit: g.0,
        default: g.1,
        low: g.2,
        high: g.3,
        step: g.4,
        scale: g.5,
    };
    Nutrient {
        key,
        json,
        label,
        unit,
        group,
        goal: Some(goal),
    }
}

const fn plain(key: &'static str, json: &'static str, label: &'static str) -> Nutrient {
    Nutrient {
        key,
        json,
        label,
        unit: "g",
        group: DETAILED,
        goal: None,
    }
}

const fn supplement(key: &'static str, json: &'static str, label: &'static str) -> Nutrient {
    n(
        key,
        json,
        label,
        "g",
        SUPPLEMENTS,
        (false, 0.0, 0.0, 50.0, 1.0, 1.0),
    )
}

pub static ALL: [Nutrient; 43] = [
    n(
        "sugar",
        "sugar",
        "Sugar",
        "g",
        DETAILED,
        (true, 50.0, 0.0, 200.0, 5.0, 1.0),
    ),
    n(
        "addedSugar",
        "added_sugar",
        "Added Sugar",
        "g",
        DETAILED,
        (true, 25.0, 0.0, 100.0, 5.0, 1.0),
    ),
    n(
        "fiber",
        "fiber",
        "Fiber",
        "g",
        DETAILED,
        (false, 30.0, 5.0, 100.0, 5.0, 1.0),
    ),
    n(
        "saturatedFat",
        "saturated_fat",
        "Saturated Fat",
        "g",
        DETAILED,
        (true, 20.0, 0.0, 80.0, 5.0, 1.0),
    ),
    plain(
        "monounsaturatedFat",
        "monounsaturated_fat",
        "Mono Unsat. Fat",
    ),
    plain(
        "polyunsaturatedFat",
        "polyunsaturated_fat",
        "Poly Unsat. Fat",
    ),
    n(
        "transFat",
        "trans_fat",
        "Trans Fat",
        "g",
        DETAILED,
        (true, 0.0, 0.0, 10.0, 1.0, 1.0),
    ),
    n(
        "omega3",
        "omega_3",
        "Omega-3",
        "g",
        DETAILED,
        (false, 2.0, 0.0, 10.0, 1.0, 1.0),
    ),
    n(
        "cholesterol",
        "cholesterol",
        "Cholesterol",
        "mg",
        DETAILED,
        (true, 300.0, 0.0, 1000.0, 50.0, 1.0),
    ),
    n(
        "caffeine",
        "caffeine",
        "Caffeine",
        "mg",
        DETAILED,
        (true, 400.0, 0.0, 1000.0, 25.0, 1.0),
    ),
    n(
        "vitaminA",
        "vitamin_a",
        "Vitamin A",
        "mcg",
        VITAMINS,
        (false, 900.0, 300.0, 3000.0, 50.0, 1.0),
    ),
    n(
        "thiamin",
        "thiamin",
        "Vitamin B1",
        "mg",
        VITAMINS,
        (false, 1.2, 0.5, 10.0, 0.1, 10.0),
    ),
    n(
        "riboflavin",
        "riboflavin",
        "Vitamin B2",
        "mg",
        VITAMINS,
        (false, 1.3, 0.5, 10.0, 0.1, 10.0),
    ),
    n(
        "niacin",
        "niacin",
        "Vitamin B3",
        "mg",
        VITAMINS,
        (false, 16.0, 5.0, 50.0, 1.0, 1.0),
    ),
    n(
        "pantothenicAcid",
        "pantothenic_acid",
        "Vitamin B5",
        "mg",
        VITAMINS,
        (false, 5.0, 1.0, 30.0, 1.0, 1.0),
    ),
    n(
        "vitaminB6",
        "vitamin_b6",
        "Vitamin B6",
        "mg",
        VITAMINS,
        (false, 1.7, 0.5, 25.0, 0.1, 10.0),
    ),
    n(
        "vitaminB12",
        "vitamin_b12",
        "Vitamin B12",
        "mcg",
        VITAMINS,
        (false, 3.0, 1.0, 20.0, 1.0, 1.0),
    ),
    n(
        "vitaminC",
        "vitamin_c",
        "Vitamin C",
        "mg",
        VITAMINS,
        (false, 90.0, 20.0, 500.0, 10.0, 1.0),
    ),
    n(
        "vitaminD",
        "vitamin_d",
        "Vitamin D",
        "mcg",
        VITAMINS,
        (false, 20.0, 5.0, 100.0, 1.0, 1.0),
    ),
    n(
        "vitaminE",
        "vitamin_e",
        "Vitamin E",
        "mg",
        VITAMINS,
        (false, 15.0, 5.0, 100.0, 1.0, 1.0),
    ),
    n(
        "vitaminK",
        "vitamin_k",
        "Vitamin K",
        "mcg",
        VITAMINS,
        (false, 120.0, 30.0, 300.0, 10.0, 1.0),
    ),
    n(
        "folate",
        "folate",
        "Folate",
        "mcg",
        VITAMINS,
        (false, 400.0, 100.0, 1000.0, 50.0, 1.0),
    ),
    n(
        "biotin",
        "biotin",
        "Biotin",
        "mcg",
        VITAMINS,
        (false, 30.0, 10.0, 300.0, 5.0, 1.0),
    ),
    n(
        "choline",
        "choline",
        "Choline",
        "mg",
        VITAMINS,
        (false, 550.0, 100.0, 2000.0, 50.0, 1.0),
    ),
    n(
        "sodium",
        "sodium",
        "Sodium",
        "mg",
        MINERALS,
        (true, 2300.0, 500.0, 6000.0, 50.0, 1.0),
    ),
    n(
        "potassium",
        "potassium",
        "Potassium",
        "mg",
        MINERALS,
        (false, 3500.0, 1000.0, 6000.0, 50.0, 1.0),
    ),
    n(
        "calcium",
        "calcium",
        "Calcium",
        "mg",
        MINERALS,
        (false, 1000.0, 300.0, 2000.0, 50.0, 1.0),
    ),
    n(
        "iron",
        "iron",
        "Iron",
        "mg",
        MINERALS,
        (false, 18.0, 5.0, 45.0, 1.0, 1.0),
    ),
    n(
        "magnesium",
        "magnesium",
        "Magnesium",
        "mg",
        MINERALS,
        (false, 400.0, 100.0, 800.0, 25.0, 1.0),
    ),
    n(
        "zinc",
        "zinc",
        "Zinc",
        "mg",
        MINERALS,
        (false, 11.0, 3.0, 40.0, 1.0, 1.0),
    ),
    n(
        "phosphorus",
        "phosphorus",
        "Phosphorus",
        "mg",
        MINERALS,
        (false, 1250.0, 300.0, 3000.0, 50.0, 1.0),
    ),
    n(
        "selenium",
        "selenium",
        "Selenium",
        "mcg",
        MINERALS,
        (false, 55.0, 20.0, 400.0, 5.0, 1.0),
    ),
    n(
        "copper",
        "copper",
        "Copper",
        "mg",
        MINERALS,
        (false, 0.9, 0.2, 10.0, 0.1, 10.0),
    ),
    n(
        "manganese",
        "manganese",
        "Manganese",
        "mg",
        MINERALS,
        (false, 2.3, 0.5, 11.0, 0.1, 10.0),
    ),
    n(
        "iodine",
        "iodine",
        "Iodine",
        "mcg",
        MINERALS,
        (false, 150.0, 50.0, 1000.0, 10.0, 1.0),
    ),
    supplement("creatine", "creatine", "Creatine"),
    supplement("betaAlanine", "beta_alanine", "Beta-Alanine"),
    supplement("lCitrulline", "l_citrulline", "L-Citrulline"),
    supplement("lCarnitine", "l_carnitine", "L-Carnitine"),
    supplement("lArginine", "l_arginine", "L-Arginine"),
    supplement("taurine", "taurine", "Taurine"),
    supplement("betaine", "betaine", "Betaine"),
    supplement("hmb", "hmb", "HMB"),
];

/// Those the phone maps from food databases; they keep three decimals.
const MAPPED: [&str; 12] = [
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

pub const AMINO_ACIDS: [&str; 9] = [
    "histidine",
    "isoleucine",
    "leucine",
    "lysine",
    "methionine",
    "phenylalanine",
    "threonine",
    "tryptophan",
    "valine",
];

pub const LABEL: &str = "label.";
pub const ESTIMATED: &str = "estimated.";

pub type Amounts = BTreeMap<String, f64>;

pub fn find(key: &str) -> Option<&'static Nutrient> {
    ALL.iter().find(|nutrient| nutrient.key == key)
}

pub fn find_json(json: &str) -> Option<&'static Nutrient> {
    ALL.iter().find(|nutrient| nutrient.json == json)
}

pub fn is_mapped(key: &str) -> bool {
    MAPPED.contains(&key)
}

impl Nutrient {
    /// `fiber_g`
    pub fn export_key(&self) -> String {
        format!("{}_{}", self.json, self.unit)
    }

    pub fn is_supplement(&self) -> bool {
        self.group == SUPPLEMENTS
    }
}

pub fn steps(key: &str) -> f64 {
    if AMINO_ACIDS.contains(&key) || is_mapped(key) || key.starts_with(LABEL) {
        1000.0
    } else {
        10.0
    }
}

pub fn rounded(key: &str, amount: f64) -> f64 {
    (amount * steps(key)).round() / steps(key)
}

pub fn is_estimate_mark(key: &str) -> bool {
    key.starts_with(ESTIMATED)
}

pub fn estimate_mark(nutrient: &Nutrient) -> String {
    format!("{ESTIMATED}{}", nutrient.json)
}

pub fn scaled(amounts: &Amounts, factor: f64) -> Amounts {
    if factor == 1.0 {
        return amounts.clone();
    }
    let scale = |(key, amount): (&String, &f64)| {
        (
            key.clone(),
            if is_estimate_mark(key) {
                *amount
            } else {
                rounded(key, amount * factor)
            },
        )
    };
    amounts.iter().map(scale).collect()
}

/// Whether a key may be stored with a food.
pub fn is_known(key: &str) -> bool {
    find(key).is_some()
        || AMINO_ACIDS.contains(&key)
        || key
            .strip_prefix(ESTIMATED)
            .is_some_and(|json| find_json(json).is_some())
        || label_parts(key).is_some()
}

/// `label.mg.Rutin` → ("mg", "Rutin")
pub fn label_parts(key: &str) -> Option<(&str, &str)> {
    let (unit, name) = key.strip_prefix(LABEL)?.split_once('.')?;
    (["g", "mg", "mcg", "IU"].contains(&unit) && !name.is_empty()).then_some((unit, name))
}

/// What is known about a food beyond its macros, named with the unit: `fiber_g`, `chromium_mcg`.
pub fn exported(amounts: &Amounts) -> Vec<(String, f64)> {
    let mut result = Vec::with_capacity(amounts.len());
    for (key, amount) in amounts {
        if let Some(nutrient) = find(key) {
            result.push((nutrient.export_key(), *amount));
        } else if AMINO_ACIDS.contains(&key.as_str()) {
            result.push((format!("{key}_g"), *amount));
        } else if let Some((unit, name)) = label_parts(key) {
            result.push((
                format!("{}_{unit}", name.replace(' ', "_")).to_lowercase(),
                *amount,
            ));
        }
    }
    result
}
