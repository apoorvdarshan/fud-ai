//! USDA values for generic foods (`shared/reference-foods`).
use std::collections::{BTreeSet, HashMap};

pub struct Food {
    id: u32,
    pub name: String,
    /// Per 100 g, by the column names of the file.
    values: HashMap<String, f64>,
    core: Vec<String>,
    head: BTreeSet<String>,
}

impl Food {
    pub fn value(&self, column: &str) -> Option<f64> {
        self.values.get(column).copied()
    }

    fn read(columns: &str, line: &str) -> Option<Self> {
        let mut cells = line.split('\t');
        let id = cells.next()?.parse().ok()?;
        let name = cells.next()?;
        let core = without_brackets(name);
        Some(Self {
            id,
            name: name.into(),
            values: columns
                .split('\t')
                .skip(2)
                .zip(cells)
                .filter_map(|(column, cell)| Some((column.into(), cell.parse().ok()?)))
                .collect(),
            head: tokens(core.split(',').next().unwrap_or_default())
                .into_iter()
                .collect(),
            core: tokens(&core),
        })
    }
}

/// The foods whose name has every wanted word. Only these are kept in memory.
fn covering(wanted: &BTreeSet<String>) -> Vec<Food> {
    fud_core::with_reference_foods(|text| {
        let mut lines = text.lines();
        let columns = lines.next().unwrap_or_default();
        lines
            .filter(|line| {
                let words = tokens(line.split('\t').nth(1).unwrap_or_default());
                wanted.iter().all(|word| words.contains(word))
            })
            .filter_map(|line| Food::read(columns, line))
            .collect()
    })
}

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
pub fn find(name: &str) -> Option<Food> {
    let wanted: BTreeSet<String> = tokens(name).into_iter().collect();
    if wanted.is_empty() {
        return None;
    }
    let mut candidates = covering(&wanted);
    let is_headed = |food: &Food| !food.head.is_empty() && food.head.is_subset(&wanted);
    if candidates.iter().any(is_headed) {
        candidates.retain(is_headed);
    }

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
    let best = (0..candidates.len()).min_by_key(|&index| rank(&candidates[index]))?;
    if rank(&candidates[best]).0 == 0 {
        return Some(candidates.swap_remove(best));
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
    (same_energy && same_macros).then(|| candidates.swap_remove(best))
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
