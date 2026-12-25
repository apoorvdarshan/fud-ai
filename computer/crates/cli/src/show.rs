//! A day, a week and foods as text.
use chrono::{DateTime, Local, NaiveDate};
use fud_types::{Value, t};

use crate::style::{
    CARBS, FAT, PINK, PROTEIN, WATER, bar, bold, color, dim, fit, left, paint, right, width,
};

const WIDTH: usize = 58;

pub struct Units {
    is_kj: bool,
    is_pounds: bool,
    is_ounces: bool,
    pub accent: (u8, u8, u8),
}

/// 1240 → "1,240"
pub fn whole(value: f64) -> String {
    let digits = (value.round().abs() as i64).to_string();
    let mut text = String::new();
    for (place, digit) in digits.chars().enumerate() {
        if place > 0 && (digits.len() - place).is_multiple_of(3) {
            text.push(',');
        }
        text.push(digit);
    }
    if value.round() < 0.0 {
        format!("-{text}")
    } else {
        text
    }
}

fn one(value: f64) -> String {
    let text = format!("{value:.1}");
    text.strip_suffix(".0").map(String::from).unwrap_or(text)
}

impl Units {
    pub fn of(state: &Value) -> Self {
        let units = &state["units"];
        Self {
            is_kj: units["energy"] == "kJ",
            is_pounds: units["weight"] == "lb",
            is_ounces: units["water"] == "oz",
            accent: state["theme"]["start"]
                .as_str()
                .and_then(color)
                .unwrap_or(PINK),
        }
    }

    pub fn energy_unit(&self) -> &'static str {
        if self.is_kj { "kJ" } else { "kcal" }
    }

    pub fn energy(&self, kcal: f64) -> String {
        whole(if self.is_kj { kcal * 4.184 } else { kcal })
    }

    pub fn weight_unit(&self) -> &'static str {
        if self.is_pounds { "lb" } else { "kg" }
    }

    pub fn weight(&self, kg: f64) -> String {
        format!(
            "{} {}",
            one(if self.is_pounds { kg * 2.204_62 } else { kg }),
            self.weight_unit()
        )
    }

    pub fn water_unit(&self) -> &'static str {
        if self.is_ounces { "oz" } else { "ml" }
    }

    pub fn water(&self, ml: f64) -> String {
        if self.is_ounces {
            format!("{} fl oz", one(ml / 29.5735))
        } else {
            format!("{} ml", whole(ml))
        }
    }
}

pub fn list<'a>(value: &'a Value, field: &str) -> &'a [Value] {
    value[field].as_array().map_or(&[], Vec::as_slice)
}

pub fn date(value: &Value) -> Option<NaiveDate> {
    value.as_str()?.parse().ok()
}

pub fn time(value: &Value) -> Option<DateTime<Local>> {
    Some(
        DateTime::parse_from_rfc3339(value.as_str()?)
            .ok()?
            .with_timezone(&Local),
    )
}

/// "2:30 PM", with the day when it isn't today.
pub fn moment(value: &Value) -> Option<String> {
    let moment = time(value)?;
    let is_today = moment.date_naive() == Local::now().date_naive();
    Some(
        moment
            .format(if is_today {
                "%-I:%M %p"
            } else {
                "%-d %B, %-I:%M %p"
            })
            .to_string(),
    )
}

pub fn between(start: &str, end: &str, columns: usize) -> String {
    format!(
        "{start}{}",
        right(end, columns.saturating_sub(width(start)))
    )
}

pub fn whose(state: &Value) -> String {
    if state["diary"] == "phone" {
        t!(
            "On {}",
            state["phone"]["name"].as_str().unwrap_or("your phone")
        )
    } else {
        t!("On this computer")
    }
}

/// The line under a screen that came from the copy, or from what waits.
pub fn age(view: &Value, state: &Value) -> Vec<String> {
    let mut lines = Vec::new();
    if let Some(at) = moment(&view["updatedAt"]) {
        lines.push(match state["asking"].as_bool() {
            Some(true) => t!("Last updated {at}. Asking your phone…"),
            Some(false) => t!("Last updated {at}. Your phone can't be reached now."),
            None => t!("Last updated {at}."),
        });
    }
    if let Some(count) = state["phone"]["waiting"]
        .as_u64()
        .filter(|count| *count > 0 && state["diary"] == "phone")
    {
        lines.push(if count == 1 {
            t!("1 entry waits for your phone.")
        } else {
            t!("{count} entries wait for your phone.")
        });
    }
    lines
}

pub fn today(home: &Value, state: &Value) -> String {
    let units = Units::of(state);
    let mut lines = Vec::new();
    let title = date(&home["date"])
        .map(|day| day.format("%A, %-d %B").to_string())
        .unwrap_or_default();
    lines.push(between(&bold(title), &dim(whose(state)), WIDTH + 2));
    lines.push(String::new());

    let calories = &home["calories"];
    let eaten = calories["eaten"].as_f64().unwrap_or(0.0);
    let goal = calories["goal"].as_f64().filter(|goal| *goal > 0.0);
    let headline = paint(units.accent, bold(units.energy(eaten)));
    match goal {
        Some(goal) => {
            let start = format!(
                "{headline} {}",
                t!("of {} {}", units.energy(goal), units.energy_unit())
            );
            let left = goal - eaten;
            let end = if left >= 0.0 {
                t!("{} left", units.energy(left))
            } else {
                t!("{} over", units.energy(-left))
            };
            lines.push(format!("  {}", between(&start, &end, WIDTH)));
            lines.push(format!("  {}", bar(eaten / goal, WIDTH, units.accent)));
        }
        None => lines.push(format!("  {headline} {}", units.energy_unit())),
    }
    lines.push(String::new());
    let macros = &home["macros"];
    for (key, label, color) in [
        ("protein", t!("Protein"), PROTEIN),
        ("carbs", t!("Carbs"), CARBS),
        ("fat", t!("Fat"), FAT),
    ] {
        let eaten = macros[key]["eaten"].as_f64().unwrap_or(0.0);
        lines.push(amount_line(
            &label,
            eaten,
            macros[key]["goal"].as_f64(),
            color,
            whole,
            " g",
        ));
    }
    if home["water"].is_object() {
        let ml = home["water"]["ml"].as_f64().unwrap_or(0.0);
        let unit = if units.water_unit() == "ml" {
            " ml"
        } else {
            " fl oz"
        };
        let shown = |ml: f64| units.water(ml).trim_end_matches(unit).to_owned();
        lines.push(amount_line(
            &t!("Water"),
            ml,
            home["water"]["goal"].as_f64(),
            WATER,
            shown,
            unit,
        ));
    }
    for meal in list(home, "meals") {
        let items = list(meal, "items");
        if items.is_empty() {
            continue;
        }
        lines.push(String::new());
        let total = meal["totals"]["calories"]
            .as_f64()
            .filter(|total| *total > 0.0)
            .map(|total| units.energy(total))
            .unwrap_or_default();
        lines.push(format!(
            "  {}",
            between(
                &bold(meal["title"].as_str().unwrap_or_default()),
                &bold(total),
                WIDTH
            )
        ));
        lines.extend(items.iter().map(|item| item_line(item, &units)));
    }
    if list(home, "meals")
        .iter()
        .all(|meal| list(meal, "items").is_empty())
    {
        lines.push(String::new());
        lines.push(format!(
            "  {}",
            dim(t!("Nothing logged. Try: fud-ai log 2 eggs and toast"))
        ));
    }
    let mut facts = Vec::new();
    if let Some(kg) = home["weight"]["kg"].as_f64() {
        facts.push(units.weight(kg));
    }
    if home["fast"]["active"] == true
        && let Some(minutes) = home["fast"]["elapsedMinutes"].as_i64()
    {
        facts.push(t!("Fasting for {}h {:02}m", minutes / 60, minutes % 60));
    }
    match home["streak"].as_i64() {
        Some(1) => facts.push(t!("1 day logged in a row")),
        Some(days) if days > 1 => facts.push(t!("{days} days logged in a row")),
        _ => {}
    }
    if !facts.is_empty() {
        lines.push(String::new());
        lines.push(format!("  {}", facts.join(" · ")));
    }
    let ages = age(home, state);
    if !ages.is_empty() {
        lines.push(String::new());
        lines.extend(ages.iter().map(|age| format!("  {}", dim(age))));
    }
    lines.join("\n")
}

fn amount_line(
    label: &str,
    eaten: f64,
    goal: Option<f64>,
    color: (u8, u8, u8),
    shown: impl Fn(f64) -> String,
    unit: &str,
) -> String {
    let goal = goal.filter(|goal| *goal > 0.0);
    let numbers = goal.map_or_else(
        || format!("{}{unit}", shown(eaten)),
        |goal| format!("{} / {}{unit}", shown(eaten), shown(goal)),
    );
    let drawn = goal.map_or_else(|| " ".repeat(28), |goal| bar(eaten / goal, 28, color));
    format!(
        "  {}{drawn}{}",
        left(label, 10),
        right(&numbers, WIDTH - 38)
    )
}

fn item_line(item: &Value, units: &Units) -> String {
    let time = item["time"].as_str().unwrap_or("");
    let name = item["name"].as_str().unwrap_or_default();
    let name = item["emoji"]
        .as_str()
        .filter(|emoji| !emoji.is_empty())
        .map_or_else(|| name.into(), |emoji| format!("{emoji} {name}"));
    let end = match item["type"].as_str() {
        Some("water") => item["ml"]
            .as_f64()
            .map(|ml| units.water(ml))
            .unwrap_or_default(),
        Some("fast") => item["minutes"]
            .as_i64()
            .map(|minutes| t!("{}h {:02}m", minutes / 60, minutes % 60))
            .unwrap_or_default(),
        _ => item["calories"]
            .as_f64()
            .map(|kcal| units.energy(kcal))
            .unwrap_or_default(),
    };
    let mark = if item["waiting"] == true {
        t!(" waiting")
    } else if item["planned"] == true {
        t!(" planned")
    } else {
        String::new()
    };
    let start = if time.is_empty() {
        String::new()
    } else {
        format!("{} ", left(time, 5))
    };
    let room = WIDTH - 2 - width(&start) - width(&mark) - 12;
    format!(
        "    {}{}{}{}",
        dim(&start),
        fit(&name, room),
        dim(&mark),
        right(&end, 12)
    )
}

/// The last days as bars, from a `progress` view.
pub fn week(progress: &Value, days: &[NaiveDate], state: &Value) -> String {
    let units = Units::of(state);
    let calories = &progress["calories"];
    let eaten = |day: NaiveDate| {
        list(calories, "days")
            .iter()
            .find(|row| date(&row["date"]) == Some(day))
            .and_then(|row| row["eaten"].as_f64())
    };
    let goal = calories["averageGoal"].as_f64().filter(|goal| *goal > 0.0);
    let most = days
        .iter()
        .filter_map(|day| eaten(*day))
        .chain(goal)
        .fold(1.0, f64::max);
    let mut lines = vec![
        between(&bold(t!("Last 7 days")), &dim(whose(state)), WIDTH + 2),
        String::new(),
    ];
    for day in days {
        let label = left(&day.format("%a %-d").to_string(), 8);
        lines.push(match eaten(*day) {
            Some(kcal) => format!(
                "  {label}{}{}",
                bar(kcal / most, 38, units.accent),
                right(&t!("{} {}", units.energy(kcal), units.energy_unit()), 12)
            ),
            None => format!("  {label}{}", dim(t!("Nothing logged"))),
        });
    }
    lines.push(String::new());
    if let Some(average) = calories["average"].as_f64() {
        let goal = goal
            .map(|goal| t!(", goal {}", units.energy(goal)))
            .unwrap_or_default();
        lines.push(t!(
            "  Average {} {} a day{goal}",
            units.energy(average),
            units.energy_unit()
        ));
        let averages = &progress["macros"]["averages"];
        let part = |key: &str| averages[key].as_f64().map(whole);
        if let (Some(protein), Some(carbs), Some(fat)) =
            (part("protein"), part("carbs"), part("fat"))
        {
            lines.push(t!("  Protein {protein} g · Carbs {carbs} g · Fat {fat} g"));
        }
        lines.push(format!(
            "  {}",
            dim(t!("Averages leave out today and days without food."))
        ));
    }
    let weight = &progress["weight"];
    if let Some(latest) = weight["latestKg"].as_f64() {
        let change = weight["changeKg"]
            .as_f64()
            .filter(|change| change.abs() >= 0.05)
            .map(|change| {
                let shown = units.weight(change.abs());
                if change > 0.0 {
                    t!(", up {shown}")
                } else {
                    t!(", down {shown}")
                }
            });
        lines.push(t!(
            "  Weight {}{}",
            units.weight(latest),
            change.unwrap_or_default()
        ));
    }
    lines.extend(
        age(progress, state)
            .iter()
            .map(|age| format!("  {}", dim(age))),
    );
    lines.join("\n")
}

/// An estimate, before it is saved.
pub fn foods(foods: &[Value], units: &Units) -> String {
    let mut lines = Vec::new();
    let sum = |key: &str| {
        foods
            .iter()
            .filter_map(|food| food[key].as_f64())
            .sum::<f64>()
    };
    for food in foods {
        let name = food["name"].as_str().unwrap_or_default();
        let name = food["emoji"]
            .as_str()
            .filter(|emoji| !emoji.is_empty())
            .map_or_else(|| name.into(), |emoji| format!("{emoji} {name}"));
        let grams = food["grams"]
            .as_f64()
            .map(|grams| t!("{} g", whole(grams)))
            .unwrap_or_default();
        let energy = food["calories"].as_f64().map_or_else(
            || "?".into(),
            |kcal| t!("{} {}", units.energy(kcal), units.energy_unit()),
        );
        lines.push(format!(
            "  {}{}{}",
            fit(&name, WIDTH - 20),
            dim(right(&grams, 8)),
            right(&energy, 12)
        ));
    }
    if foods.len() > 1 {
        let energy = t!("{} {}", units.energy(sum("calories")), units.energy_unit());
        lines.push(format!(
            "  {}",
            between(&bold(t!("Total")), &bold(energy), WIDTH)
        ));
    }
    lines.push(format!(
        "  {}",
        dim(t!(
            "Protein {} g · Carbs {} g · Fat {} g",
            whole(sum("protein")),
            whole(sum("carbs")),
            whole(sum("fat"))
        ))
    ));
    lines.join("\n")
}

#[cfg(test)]
mod tests {
    use super::*;
    use fud_types::json;

    fn plain(text: &str) -> String {
        anstream::adapter::strip_str(text).to_string()
    }

    #[test]
    fn numbers_read_well() {
        assert_eq!(
            [0.4, 999.6, 1_240.0, 1_234_567.0, -1500.0].map(whole),
            ["0", "1,000", "1,240", "1,234,567", "-1,500"]
        );
        let units =
            Units::of(&json!({ "units": { "energy": "kJ", "weight": "lb", "water": "oz" } }));
        assert_eq!(
            (units.energy(100.0), units.weight(80.0), units.water(500.0)),
            ("418".into(), "176.4 lb".into(), "16.9 fl oz".into())
        );
    }

    #[test]
    fn a_day_fits_its_columns() {
        let item = json!({ "type": "food", "name": "Porridge with blueberries, walnuts, honey and a very long name", "emoji": "🥣", "time": "07:30", "calories": 1420, "waiting": true });
        let home = json!({
            "date": "2026-12-25", "calories": { "eaten": 2100, "goal": 2000 }, "macros": { "protein": { "eaten": 80, "goal": 120 }, "carbs": { "eaten": 10, "goal": null }, "fat": {} },
            "water": { "ml": 500, "goal": 2500 }, "meals": [{ "title": "Breakfast", "totals": { "calories": 1420 }, "items": [item, { "type": "water", "name": "Water", "ml": 500 }] }],
            "weight": { "kg": 80.04 }, "streak": 3, "updatedAt": null,
        });
        let text = plain(&today(&home, &json!({ "diary": "computer" })));
        assert!(
            text.contains("2,100 of 2,000 kcal")
                && text.contains("100 over")
                && text.contains("80 kg · 3 days"),
            "{text}"
        );
        for line in text.lines() {
            assert!(width(line) <= WIDTH + 2, "{line}");
        }
        assert!(text.contains(" waiting"));
        let empty = plain(&today(
            &json!({ "date": "2026-12-25", "meals": [] }),
            &json!({ "diary": "phone", "phone": { "name": "Pixel", "waiting": 2 } }),
        ));
        assert!(
            empty.contains("On Pixel")
                && empty.contains("Nothing logged")
                && empty.contains("2 entries wait"),
            "{empty}"
        );
    }
}
