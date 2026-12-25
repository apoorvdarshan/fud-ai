//! USDA values for generic foods (`shared/reference-foods`).
use std::{
    collections::{BTreeSet, HashMap},
    sync::LazyLock,
};

pub struct Food {
    id: u32,
    pub name: &'static str,
    /// Per 100 g, by the column names of the file.
    values: HashMap<&'static str, f64>,
    all: BTreeSet<String>,
    core: Vec<String>,
    head: BTreeSet<String>,
}

impl Food {
    pub fn value(&self, column: &str) -> Option<f64> {
        self.values.get(column).copied()
    }
}

static FOODS: LazyLock<Vec<Food>> = LazyLock::new(|| {
    let mut lines = include_str!("../assets/reference_foods.tsv").lines();
    let columns: Vec<&str> = lines.next().unwrap_or_default().split('\t').collect();
    lines
        .filter_map(|line| {
            let cells: Vec<&str> = line.split('\t').collect();
            let name = *cells.get(1)?;
            let core = without_brackets(name);
            Some(Food {
                id: cells[0].parse().ok()?,
                name,
                values: columns
                    .iter()
                    .zip(&cells)
                    .skip(2)
                    .filter_map(|(column, cell)| Some((*column, cell.parse().ok()?)))
                    .collect(),
                all: tokens(name).into_iter().collect(),
                head: tokens(core.split(',').next().unwrap_or_default())
                    .into_iter()
                    .collect(),
                core: tokens(&core),
            })
        })
        .collect()
});

fn without_brackets(text: &str) -> String {
    let mut result = String::new();
    let mut rest = text;
    while let Some((before, after)) = rest.split_once('(') {
        result.push_str(before);
        result.push(' ');
        rest = after.split_once(')').map_or("", |(_, after)| after);
    }
    result + rest
}

fn tokens(text: &str) -> Vec<String> {
    text.to_ascii_lowercase()
        .split(|c: char| !c.is_ascii_lowercase() && !c.is_ascii_digit())
        .filter(|word| !matches!(*word, "" | "and" | "or" | "of" | "the" | "a"))
        .map(|word| match word {
            _ if word.len() <= 3 => word.to_owned(),
            _ if word.ends_with("ies") => format!("{}y", &word[..word.len() - 3]),
            _ if word.ends_with("oes") => word[..word.len() - 2].to_owned(),
            _ if word.ends_with('s') && !word.ends_with("ss") && !word.ends_with("us") => {
                word[..word.len() - 1].to_owned()
            }
            _ => word.to_owned(),
        })
        .collect()
}

/// The one food a name means, or nothing when it could be several.
pub fn find(name: &str) -> Option<&'static Food> {
    let wanted: BTreeSet<String> = tokens(name).into_iter().collect();
    if wanted.is_empty() {
        return None;
    }
    let covering: Vec<&Food> = FOODS
        .iter()
        .filter(|food| wanted.is_subset(&food.all))
        .collect();
    let headed: Vec<&Food> = covering
        .iter()
        .copied()
        .filter(|food| !food.head.is_empty() && food.head.is_subset(&wanted))
        .collect();
    let candidates = if headed.is_empty() { covering } else { headed };

    let rank = |food: &Food| {
        let core: BTreeSet<&String> = food.core.iter().collect();
        let extras = core
            .iter()
            .filter(|token| !wanted.contains(**token))
            .count();
        let with = core.iter().any(|token| *token == "with") && !wanted.contains("with");
        let order: usize = wanted
            .iter()
            .map(|token| {
                food.core
                    .iter()
                    .position(|other| other == token)
                    .unwrap_or(food.core.len())
            })
            .sum();
        (extras, with, order, food.id)
    };
    let best = candidates.iter().copied().min_by_key(|food| rank(food))?;
    if rank(best).0 == 0 {
        return Some(best);
    }
    let range = |column: &str| {
        let values = candidates
            .iter()
            .map(|food| food.value(column).unwrap_or(0.0));
        values.fold((f64::INFINITY, f64::NEG_INFINITY), |(low, high), value| {
            (low.min(value), high.max(value))
        })
    };
    let (low, high) = range("kcal");
    let same_energy = if low < 20.0 {
        high - low <= 5.0
    } else {
        high / low <= 1.25
    };
    let same_macros = ["protein", "fat", "carbs"].iter().all(|column| {
        let (low, high) = range(column);
        high - low <= f64::max(2.0, high * 0.25)
    });
    (same_energy && same_macros).then_some(best)
}

/// Whether both can be the same food; raw rice isn't cooked rice.
pub fn plausible(estimate: f64, reference: f64) -> bool {
    (reference - estimate).abs() <= 15.0
        || (estimate > 0.0 && (0.5..=2.0).contains(&(reference / estimate)))
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::Value;

    pub fn examples() -> Value {
        let file = std::fs::read(concat!(
            env!("CARGO_MANIFEST_DIR"),
            "/../../../shared/reference-foods/examples.json"
        ))
        .unwrap();
        serde_json::from_slice(&file).unwrap()
    }

    #[test]
    fn names_match_the_shared_examples() {
        let examples = examples();
        for case in examples["tokens"].as_array().unwrap() {
            assert_eq!(
                serde_json::json!(tokens(case["text"].as_str().unwrap())),
                case["tokens"]
            );
        }
        for case in examples["matches"].as_array().unwrap() {
            let found = find(case["query"].as_str().unwrap());
            assert_eq!(
                found.map(|food| u64::from(food.id)),
                case["fdcId"].as_u64(),
                "{case}"
            );
        }
        for case in examples["density"].as_array().unwrap() {
            assert_eq!(
                plausible(
                    case["ai"].as_f64().unwrap(),
                    case["reference"].as_f64().unwrap()
                ),
                case["plausible"] == true,
                "{case}"
            );
        }
    }
}
