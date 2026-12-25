//! Numbers, units and days as people read them.
use chrono::{Datelike, Duration, Local, NaiveDate, NaiveDateTime};
use fud_types::{Value, t};

#[derive(Clone, Debug, Default)]
pub struct Units {
    pub lb: bool,
    pub ftin: bool,
    pub oz: bool,
    pub kj: bool,
}

const LB: f64 = 2.204_622_621_8;
const OZ: f64 = 29.573_529_562_5;
const KJ: f64 = 4.184;

impl Units {
    pub fn new(units: &Value) -> Self {
        let is = |key: &str, value: &str| units[key].as_str() == Some(value);
        Self {
            lb: is("weight", "lb"),
            ftin: is("height", "ftin"),
            oz: is("water", "oz"),
            kj: is("energy", "kJ"),
        }
    }

    pub fn energy_unit(&self) -> &'static str {
        if self.kj { "kJ" } else { "kcal" }
    }
    pub fn energy(&self, kcal: f64) -> String {
        thousands(if self.kj { kcal * KJ } else { kcal })
    }
    pub fn energy_value(&self, kcal: f64) -> f64 {
        if self.kj { kcal * KJ } else { kcal }
    }
    pub fn kcal_from(&self, shown: f64) -> f64 {
        if self.kj { shown / KJ } else { shown }
    }
    pub fn kcal(&self, kcal: f64) -> String {
        format!("{} {}", self.energy(kcal), self.energy_unit())
    }
    pub fn weight_unit(&self) -> &'static str {
        if self.lb { "lb" } else { "kg" }
    }
    pub fn weight_value(&self, kg: f64) -> f64 {
        if self.lb { kg * LB } else { kg }
    }
    pub fn kg_from(&self, shown: f64) -> f64 {
        if self.lb { shown / LB } else { shown }
    }
    pub fn weight(&self, kg: f64) -> String {
        format!("{} {}", short(self.weight_value(kg), 1), self.weight_unit())
    }
    pub fn water_unit(&self) -> &'static str {
        if self.oz { "oz" } else { "ml" }
    }
    pub fn water_value(&self, ml: f64) -> f64 {
        if self.oz { ml / OZ } else { ml }
    }
    pub fn ml_from(&self, shown: f64) -> f64 {
        if self.oz { shown * OZ } else { shown }
    }
    pub fn water(&self, ml: f64) -> String {
        format!("{} {}", thousands(self.water_value(ml)), self.water_unit())
    }
    pub fn length_unit(&self) -> &'static str {
        if self.ftin { "in" } else { "cm" }
    }
    pub fn length_value(&self, cm: f64) -> f64 {
        if self.ftin { cm / 2.54 } else { cm }
    }
    pub fn length(&self, cm: f64) -> String {
        format!("{} {}", short(self.length_value(cm), 1), self.length_unit())
    }
}

pub fn thousands(value: f64) -> String {
    let whole = value.round() as i64;
    let digits = whole.unsigned_abs().to_string();
    let mut out = String::new();
    for (i, digit) in digits.chars().enumerate() {
        if i > 0 && (digits.len() - i).is_multiple_of(3) {
            out.push(',');
        }
        out.push(digit);
    }
    if whole < 0 { format!("-{out}") } else { out }
}

/// At most `most` decimals, without zeros at the end.
pub fn short(value: f64, most: usize) -> String {
    let text = format!("{value:.most$}");
    let text = if text.contains('.') {
        text.trim_end_matches('0').trim_end_matches('.')
    } else {
        &text
    };
    if text == "-0" {
        "0".into()
    } else {
        text.into()
    }
}

pub fn grams(value: Option<f64>) -> String {
    value.map_or("–".into(), |value| {
        format!("{}g", short(value, if value < 10.0 { 1 } else { 0 }))
    })
}

pub fn signed(value: f64, text: String) -> String {
    if value > 0.0 {
        format!("+{text}")
    } else {
        text
    }
}

/// A number typed by hand, with a comma or a point.
pub fn number(text: &str) -> Option<f64> {
    let text = text
        .trim()
        .replace(',', if text.contains('.') { "" } else { "." });
    text.parse::<f64>().ok().filter(|value| value.is_finite())
}

pub fn today() -> String {
    Local::now().format("%Y-%m-%d").to_string()
}

pub fn day(text: &str) -> NaiveDate {
    NaiveDate::parse_from_str(text.get(..10).unwrap_or(text), "%Y-%m-%d")
        .unwrap_or_else(|_| Local::now().date_naive())
}

pub fn shift(date: &str, days: i64) -> String {
    (day(date) + Duration::days(days)).to_string()
}

pub fn day_name(date: &str) -> String {
    let (date, now) = (day(date), Local::now().date_naive());
    match (date - now).num_days() {
        0 => t!("Today"),
        -1 => t!("Yesterday"),
        1 => t!("Tomorrow"),
        -6..=6 => date.format("%A").to_string(),
        _ if date.year() == now.year() => date.format("%A, %b %-d").to_string(),
        _ => date.format("%b %-d, %Y").to_string(),
    }
}

pub fn short_day(date: &str) -> String {
    let date = day(date);
    let form = if date.year() == Local::now().year() {
        "%b %-d"
    } else {
        "%b %-d, %Y"
    };
    date.format(form).to_string()
}

pub fn duration(minutes: f64) -> String {
    let minutes = minutes.max(0.0) as i64;
    match (minutes / 60, minutes % 60) {
        (0, m) => t!("{m} min"),
        (h, 0) => t!("{h}h"),
        (h, m) => t!("{h}h {m}m"),
    }
}

/// Seconds since a moment written as ISO time, with or without a time zone.
pub fn seconds_since(at: &str) -> Option<i64> {
    if let Ok(time) = chrono::DateTime::parse_from_rfc3339(at) {
        return Some((Local::now() - time.with_timezone(&Local)).num_seconds());
    }
    let time = [
        "%Y-%m-%dT%H:%M:%S%.f",
        "%Y-%m-%dT%H:%M",
        "%Y-%m-%d %H:%M:%S",
    ]
    .iter()
    .find_map(|form| NaiveDateTime::parse_from_str(at, form).ok())?;
    Some((Local::now().naive_local() - time).num_seconds())
}

/// The time of a moment, with its day when that isn't today. A bare "14:30" stays as it is.
pub fn clock(at: &str) -> Option<String> {
    let time = match chrono::DateTime::parse_from_rfc3339(at) {
        Ok(time) => time.with_timezone(&Local).naive_local(),
        Err(_) => [
            "%Y-%m-%dT%H:%M:%S%.f",
            "%Y-%m-%dT%H:%M",
            "%Y-%m-%d %H:%M:%S",
        ]
        .iter()
        .find_map(|form| NaiveDateTime::parse_from_str(at, form).ok())?,
    };
    let hour = time.format("%-I:%M %p").to_string();
    Some(if time.date() == Local::now().date_naive() {
        hour
    } else {
        format!("{}, {hour}", short_day(&time.date().to_string()))
    })
}

/// "08:20" as "8:20 AM".
pub fn hour(time: &str) -> String {
    chrono::NaiveTime::parse_from_str(time, "%H:%M").map_or_else(
        |_| time.to_string(),
        |time| time.format("%-I:%M %p").to_string(),
    )
}

pub fn meal_name(key: &str) -> String {
    match key {
        "breakfast" => t!("Breakfast"),
        "lunch" => t!("Lunch"),
        "dinner" => t!("Dinner"),
        _ => t!("Snack"),
    }
}

pub const MEALS: [&str; 4] = ["breakfast", "lunch", "dinner", "snack"];

pub fn meal_now() -> &'static str {
    match Local::now()
        .format("%H")
        .to_string()
        .parse::<u8>()
        .unwrap_or(12)
    {
        4..=10 => "breakfast",
        11..=15 => "lunch",
        18..=22 => "dinner",
        _ => "snack",
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn reads_and_writes_numbers() {
        assert_eq!(thousands(1149.4), "1,149");
        assert_eq!(thousands(-1021.0), "-1,021");
        assert_eq!(short(78.40, 1), "78.4");
        assert_eq!(short(100.0, 0), "100");
        assert_eq!(number("77,5"), Some(77.5));
        assert_eq!(number("1,234.5"), Some(1234.5));
        assert_eq!(number("abc"), None);
        assert_eq!(duration(725.0), "12h 5m");
    }

    #[test]
    fn units_only_change_what_is_shown() {
        let units = Units {
            lb: true,
            ftin: true,
            oz: true,
            kj: true,
        };
        assert_eq!(units.weight(77.0), "169.8 lb");
        assert_eq!(units.kcal(100.0), "418 kJ");
        assert!((units.kg_from(units.weight_value(77.0)) - 77.0).abs() < 1e-9);
        assert!((units.ml_from(units.water_value(500.0)) - 500.0).abs() < 1e-9);
    }
}
