//! The built-in USDA foods (shared/reference-foods).
use std::{
    cmp::Reverse,
    io::Read,
    sync::{Mutex, PoisonError},
    time::Duration,
};

use fud_types::platform::Instant;

use crate::{
    model::{Food, ServingUnit},
    nutrients::{self, Amounts},
    parse,
};

pub fn unpack(bytes: &[u8]) -> String {
    // The last four bytes are the size, so the text is never moved while it grows.
    let size = bytes
        .last_chunk()
        .map_or(0, |size| u32::from_le_bytes(*size) as usize);
    let mut text = String::with_capacity(size + 1);
    // The bytes are part of the program; a test reads both files.
    let _ = flate2::read::GzDecoder::new(bytes).read_to_string(&mut text);
    text
}

/// Kept while someone searches, and let go a while after.
static TABLE: Mutex<Option<(String, Instant)>> = Mutex::new(None);
const KEPT: Duration = Duration::from_secs(60);

pub fn table<R>(read: impl FnOnce(&str) -> R) -> R {
    let mut table = TABLE.lock().unwrap_or_else(PoisonError::into_inner);
    let (text, used) = table.get_or_insert_with(|| {
        (
            unpack(include_bytes!("../data/reference_foods.tsv.gz")),
            Instant::now(),
        )
    });
    *used = Instant::now();
    read(text)
}

/// True when it was let go now.
pub fn rest() -> bool {
    let mut table = TABLE.lock().unwrap_or_else(PoisonError::into_inner);
    let is_old = table.as_ref().is_some_and(|table| table.1.elapsed() > KEPT);
    if is_old {
        *table = None;
    }
    is_old
}

pub struct Found {
    pub id: String,
    pub food: Food,
}

/// Id, name and the values per 100 g.
fn rows(text: &str) -> impl Iterator<Item = (&str, &str, &str)> {
    text.lines().skip(1).filter_map(|line| {
        let (id, rest) = line.split_once('\t')?;
        let (name, values) = rest.split_once('\t')?;
        Some((id, name, values))
    })
}

fn read(text: &str, name: &str, values: &str) -> Food {
    let mut food = Food {
        name: name.into(),
        source: "manual".into(),
        grams: Some(100.0),
        unit: Some("g".into()),
        quantity: Some(100.0),
        units: vec![ServingUnit {
            unit: "g".into(),
            grams: 1.0,
        }],
        ..Food::default()
    };
    let columns = text.lines().next().unwrap_or_default().split('\t').skip(2);
    let mut amounts = Amounts::new();
    for (column, value) in columns.zip(values.split('\t')) {
        let Ok(amount) = value.parse::<f64>() else {
            continue;
        };
        match column {
            "kcal" => food.calories = amount.round() as i64,
            "protein" => food.protein = amount,
            "carbs" => food.carbs = amount,
            "fat" => food.fat = amount,
            _ => {
                if let Some(nutrient) = nutrients::find_json(column) {
                    amounts.insert(
                        nutrient.key.into(),
                        nutrients::rounded(nutrient.key, amount),
                    );
                }
            }
        }
    }
    food.nutrients = amounts;
    food
}

pub fn food(id: &str) -> Option<Food> {
    table(|text| {
        rows(text)
            .find(|row| row.0 == id)
            .map(|row| read(text, row.1, row.2))
    })
}

/// Every word of the query starts a word of the name. Short names with the first word in front come first.
pub fn search(query: &str, limit: usize) -> Vec<Found> {
    let terms = parse::words(query);
    if terms.is_empty() {
        return Vec::new();
    }
    let score = |name: &str| {
        let words = parse::words(name);
        let hit = |term: &String| {
            words
                .iter()
                .position(|word| word.starts_with(term.as_str()))
        };
        let places = terms.iter().map(hit).collect::<Option<Vec<_>>>()?;
        let exact = terms.iter().filter(|term| words.contains(term)).count();
        let is_raw = words.iter().any(|word| word == "raw");
        Some((
            places[0],
            Reverse(exact),
            places.iter().sum::<usize>(),
            !is_raw,
            words.len(),
        ))
    };
    table(|text| {
        let mut plain = String::new();
        let mut found = Vec::new();
        for row in rows(text) {
            // Most names are out before their words are looked at.
            plain.clear();
            plain.push_str(row.1);
            plain.make_ascii_lowercase();
            if row.1.is_ascii() && !terms.iter().all(|term| plain.contains(term.as_str())) {
                continue;
            }
            found.extend(score(row.1).map(|score| (score, row)));
        }
        found.sort_by_key(|one| one.0);
        let found = found.into_iter().take(limit);
        found
            .map(|(_, (id, name, values))| Found {
                id: id.into(),
                food: read(text, name, values),
            })
            .collect()
    })
}

#[cfg(test)]
pub fn all() -> Vec<(String, String)> {
    table(|text| rows(text).map(|row| (row.0.into(), row.1.into())).collect())
}
