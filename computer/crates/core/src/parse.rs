//! Reads the loosely typed values AI apps send: numbers as text, dates as words.
use chrono::{NaiveDate, NaiveTime};
use serde_json::Value;
use unicode_normalization::{UnicodeNormalization, char::is_combining_mark};

use crate::days::{self, Now};

pub const POUNDS: f64 = 2.20462;
pub const FLUID_OUNCE: f64 = 29.5735295625;

pub struct Invalid;

pub fn string(value: &Value) -> Option<String> {
    let text = value.as_str()?.trim();
    (!text.is_empty()).then(|| text.to_string())
}

pub fn number(value: &Value) -> Option<f64> {
    let number = match value {
        Value::Number(number) => number.as_f64()?,
        Value::String(text) => {
            let text = text.trim();
            if text.is_empty()
                || text
                    .chars()
                    .any(|c| c.is_alphabetic() && c != 'e' && c != 'E')
            {
                return None;
            }
            text.replace(',', ".").parse().ok()?
        }
        _ => return None,
    };
    number.is_finite().then_some(number)
}

pub fn boolean(value: &Value) -> Option<bool> {
    match value {
        Value::Bool(on) => Some(*on),
        Value::Number(number) => Some(number.as_f64()? != 0.0),
        _ => match string(value)?.to_lowercase().as_str() {
            "true" | "yes" | "on" | "1" => Some(true),
            "false" | "no" | "off" | "0" => Some(false),
            _ => None,
        },
    }
}

/// "today", "yesterday", "tomorrow" or yyyy-MM-dd; `None` when nothing was given.
pub fn day(value: &Value, now: &Now) -> Result<Option<NaiveDate>, Invalid> {
    let Some(text) = string(value) else {
        return if value.is_null() || value.is_string() {
            Ok(None)
        } else {
            Err(Invalid)
        };
    };
    let today = now.date_naive();
    match text.to_lowercase().as_str() {
        "today" => Ok(Some(today)),
        "yesterday" => Ok(Some(days::add(today, -1))),
        "tomorrow" => Ok(Some(days::add(today, 1))),
        text => days::parse(text).map(Some).ok_or(Invalid),
    }
}

pub fn time(value: &Value) -> Result<Option<NaiveTime>, Invalid> {
    let Some(text) = string(value) else {
        return if value.is_null() || value.is_string() {
            Ok(None)
        } else {
            Err(Invalid)
        };
    };
    let (hour, minute) = text.split_once(':').ok_or(Invalid)?;
    let read = |text: &str| text.parse::<u32>().map_err(|_| Invalid);
    NaiveTime::from_hms_opt(read(hour)?, read(minute)?, 0)
        .map(Some)
        .ok_or(Invalid)
}

/// The given day at the given time; without one, now for today and the current time on another day.
pub fn log_time(day: NaiveDate, time: Option<NaiveTime>, now: &Now) -> i64 {
    match time {
        Some(time) => days::at(day, time),
        None if day == now.date_naive() => now.timestamp_millis(),
        None => days::at(day, now.time()),
    }
}

pub fn milliliters(amount: f64, unit: &str) -> Option<i64> {
    let factor = match unit.to_lowercase().as_str() {
        "ml" | "milliliter" | "milliliters" => 1.0,
        "l" | "liter" | "liters" | "litre" | "litres" => 1000.0,
        "oz" | "fl oz" | "floz" | "ounce" | "ounces" => FLUID_OUNCE,
        "cup" | "cups" => 240.0,
        "glass" | "glasses" => 250.0,
        _ => return None,
    };
    let ml = (amount * factor).round();
    (ml.is_finite() && (1.0..1e9).contains(&ml)).then_some(ml as i64)
}

pub fn kilograms(value: f64, unit: &str) -> Option<f64> {
    if value <= 0.0 {
        return None;
    }
    match unit.to_lowercase().as_str() {
        "kg" | "kgs" | "kilogram" | "kilograms" => Some(value),
        "lb" | "lbs" | "pound" | "pounds" => Some(value / POUNDS),
        _ => None,
    }
}

pub fn meal(value: &Value) -> Option<&'static str> {
    let text = string(value)?.to_lowercase();
    crate::model::MEALS.into_iter().find(|meal| *meal == text)
}

/// Lower case without accents, for searching.
pub fn fold(text: &str) -> String {
    text.nfd()
        .filter(|c| !is_combining_mark(*c))
        .flat_map(char::to_lowercase)
        .collect()
}

pub fn words(text: &str) -> Vec<String> {
    fold(text)
        .split(|c: char| !c.is_alphanumeric())
        .filter(|word| !word.is_empty())
        .map(String::from)
        .collect()
}

pub fn first_chars(text: &str, count: usize) -> String {
    text.chars().take(count).collect()
}

pub fn tenth(value: f64) -> f64 {
    (value * 10.0).round() / 10.0
}

/// 12 rather than 12.0, as the phone writes it.
pub fn num(value: f64) -> Value {
    if value.is_finite() && value == value.trunc() && value.abs() < 9e15 {
        Value::from(value as i64)
    } else {
        Value::from(value)
    }
}

pub fn opt(value: Option<f64>) -> Value {
    value.map_or(Value::Null, num)
}

pub fn amount_text(value: f64) -> String {
    if (value.round() - value).abs() < 0.0001 {
        format!("{}", value.round() as i64)
    } else {
        format!("{value:.1}")
    }
}
