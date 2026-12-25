//! The nutrients Fud AI keeps, as the phone names them in its answers (`fiber_g`).
pub struct Nutrient {
    pub key: &'static str,
    pub answer: &'static str,
    pub label: &'static str,
    pub unit: &'static str,
    pub group: &'static str,
}

const fn n(
    key: &'static str,
    answer: &'static str,
    label: &'static str,
    unit: &'static str,
    group: &'static str,
) -> Nutrient {
    Nutrient {
        key,
        answer,
        label,
        unit,
        group,
    }
}

pub const GROUPS: [&str; 4] = ["Detailed Nutrition", "Vitamins", "Minerals", "Supplements"];

/// In the order the app lists them.
pub static ALL: [Nutrient; 43] = [
    n("sugar", "sugar_g", "Sugar", "g", "Detailed Nutrition"),
    n(
        "addedSugar",
        "added_sugar_g",
        "Added Sugar",
        "g",
        "Detailed Nutrition",
    ),
    n("fiber", "fiber_g", "Fiber", "g", "Detailed Nutrition"),
    n(
        "saturatedFat",
        "saturated_fat_g",
        "Saturated Fat",
        "g",
        "Detailed Nutrition",
    ),
    n(
        "monounsaturatedFat",
        "monounsaturated_fat_g",
        "Mono Unsat. Fat",
        "g",
        "Detailed Nutrition",
    ),
    n(
        "polyunsaturatedFat",
        "polyunsaturated_fat_g",
        "Poly Unsat. Fat",
        "g",
        "Detailed Nutrition",
    ),
    n(
        "transFat",
        "trans_fat_g",
        "Trans Fat",
        "g",
        "Detailed Nutrition",
    ),
    n("omega3", "omega_3_g", "Omega-3", "g", "Detailed Nutrition"),
    n(
        "cholesterol",
        "cholesterol_mg",
        "Cholesterol",
        "mg",
        "Detailed Nutrition",
    ),
    n(
        "caffeine",
        "caffeine_mg",
        "Caffeine",
        "mg",
        "Detailed Nutrition",
    ),
    n("vitaminA", "vitamin_a_mcg", "Vitamin A", "mcg", "Vitamins"),
    n("thiamin", "thiamin_mg", "Vitamin B1", "mg", "Vitamins"),
    n(
        "riboflavin",
        "riboflavin_mg",
        "Vitamin B2",
        "mg",
        "Vitamins",
    ),
    n("niacin", "niacin_mg", "Vitamin B3", "mg", "Vitamins"),
    n(
        "pantothenicAcid",
        "pantothenic_acid_mg",
        "Vitamin B5",
        "mg",
        "Vitamins",
    ),
    n("vitaminB6", "vitamin_b6_mg", "Vitamin B6", "mg", "Vitamins"),
    n(
        "vitaminB12",
        "vitamin_b12_mcg",
        "Vitamin B12",
        "mcg",
        "Vitamins",
    ),
    n("vitaminC", "vitamin_c_mg", "Vitamin C", "mg", "Vitamins"),
    n("vitaminD", "vitamin_d_mcg", "Vitamin D", "mcg", "Vitamins"),
    n("vitaminE", "vitamin_e_mg", "Vitamin E", "mg", "Vitamins"),
    n("vitaminK", "vitamin_k_mcg", "Vitamin K", "mcg", "Vitamins"),
    n("folate", "folate_mcg", "Folate", "mcg", "Vitamins"),
    n("biotin", "biotin_mcg", "Biotin", "mcg", "Vitamins"),
    n("choline", "choline_mg", "Choline", "mg", "Vitamins"),
    n("sodium", "sodium_mg", "Sodium", "mg", "Minerals"),
    n("potassium", "potassium_mg", "Potassium", "mg", "Minerals"),
    n("calcium", "calcium_mg", "Calcium", "mg", "Minerals"),
    n("iron", "iron_mg", "Iron", "mg", "Minerals"),
    n("magnesium", "magnesium_mg", "Magnesium", "mg", "Minerals"),
    n("zinc", "zinc_mg", "Zinc", "mg", "Minerals"),
    n(
        "phosphorus",
        "phosphorus_mg",
        "Phosphorus",
        "mg",
        "Minerals",
    ),
    n("selenium", "selenium_mcg", "Selenium", "mcg", "Minerals"),
    n("copper", "copper_mg", "Copper", "mg", "Minerals"),
    n("manganese", "manganese_mg", "Manganese", "mg", "Minerals"),
    n("iodine", "iodine_mcg", "Iodine", "mcg", "Minerals"),
    n("creatine", "creatine_g", "Creatine", "g", "Supplements"),
    n(
        "betaAlanine",
        "beta_alanine_g",
        "Beta-Alanine",
        "g",
        "Supplements",
    ),
    n(
        "lCitrulline",
        "l_citrulline_g",
        "L-Citrulline",
        "g",
        "Supplements",
    ),
    n(
        "lCarnitine",
        "l_carnitine_g",
        "L-Carnitine",
        "g",
        "Supplements",
    ),
    n(
        "lArginine",
        "l_arginine_g",
        "L-Arginine",
        "g",
        "Supplements",
    ),
    n("taurine", "taurine_g", "Taurine", "g", "Supplements"),
    n("betaine", "betaine_g", "Betaine", "g", "Supplements"),
    n("hmb", "hmb_g", "HMB", "g", "Supplements"),
];

pub fn by_answer(answer: &str) -> Option<&'static Nutrient> {
    ALL.iter().find(|nutrient| nutrient.answer == answer)
}

pub fn by_key(key: &str) -> Option<&'static Nutrient> {
    ALL.iter().find(|nutrient| nutrient.key == key)
}
