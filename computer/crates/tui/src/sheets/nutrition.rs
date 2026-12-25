//! Every nutrient of a day beside its goal or limit, and the foods it came from.
use crossterm::event::{KeyCode, KeyEvent};
use fud_types::{Value, json, t};
use ratatui::layout::Rect;

use crate::{
    app::{App, Flow, Modal},
    format::{day_name, shift, short, thousands},
    text::width,
    theme::{bold, fg},
    ui::Ui,
};

pub struct Nutrition {
    pub open: Option<String>,
}

pub fn open(app: &mut App) {
    app.open(Nutrition { open: None });
}

fn written(value: f64, most: usize) -> String {
    if value >= 1000.0 {
        thousands(value)
    } else {
        short(value, most)
    }
}

/// Name, amount, goal and bar of one nutrient.
#[allow(clippy::too_many_arguments)]
pub fn line(ui: &mut Ui, x: u16, y: u16, w: u16, row: &Value, chosen: bool, key: &str) {
    let p = ui.p;
    let (value, goal) = (
        row["value"].as_f64(),
        row["goal"].as_f64().filter(|goal| *goal > 0.0),
    );
    let limit = row["kind"] == "limit";
    let unit = row["unit"].as_str().unwrap_or("");
    let bg = if chosen && !p.flat { p.card2 } else { p.card };
    let amount = value.map_or("–".into(), |value| {
        written(value, if value < 10.0 { 1 } else { 0 })
    });
    let label = row["label"].as_str().unwrap_or("");
    let room = w.saturating_sub(width(label) + width(&amount) + 2);
    let side = match goal {
        Some(goal) if limit => Some(t!(" / {} {unit} limit", written(goal, 1)))
            .filter(|text| width(text) <= room)
            .unwrap_or_else(|| format!(" / {} {unit}", written(goal, 1))),
        Some(goal) => t!(" / {} {unit}", written(goal, 1)),
        None => format!(" {unit}"),
    };
    let right = x + w;
    let used = ui.right(right, y, w, &side, fg(p.muted).bg(bg));
    let over =
        (limit || key == "calories") && value.zip(goal).is_some_and(|(value, goal)| value > goal);
    ui.right(
        right - used,
        y,
        10,
        &amount,
        bold(if over {
            p.orange
        } else if value.is_none() {
            p.faint
        } else {
            p.text
        })
        .bg(bg),
    );
    let left = w.saturating_sub(used + width(&amount) + 1);
    ui.text(
        x,
        y,
        left,
        label,
        if chosen {
            bold(p.text).bg(bg)
        } else {
            fg(p.text).bg(bg)
        },
    );
    let part = ui.anim.get(
        &format!("nutrient-{key}"),
        goal.map_or(0.0, |goal| value.unwrap_or(0.0) / goal),
    );
    let color = if over {
        p.orange
    } else if limit {
        p.muted
    } else {
        p.accent
    };
    ui.slant(x, y + 1, w, part, color, p.card);
}

impl Modal for Nutrition {
    fn key(&mut self, app: &mut App, key: KeyEvent) -> Flow {
        match key.code {
            KeyCode::Esc | KeyCode::Backspace if self.open.is_some() => self.open = None,
            KeyCode::Char('[') => app.set_date(shift(&app.date(), -1)),
            KeyCode::Char(']') => app.set_date(shift(&app.date(), 1)),
            _ => return Flow::Ignored,
        }
        Flow::Keep
    }

    fn draw(&mut self, app: &mut App, ui: &mut Ui, area: Rect) {
        let p = ui.p;
        let date = app.date();
        let inside = ui.sheet(
            area,
            122,
            area.height.min(46),
            &t!("Nutrition, {}", day_name(&date)),
            &t!("[ ] day   Enter: from which foods"),
        );
        let view = match &self.open {
            Some(key) => app.view("nutrition", json!({ "date": date, "nutrient": key })),
            None => app.view("nutrition", json!({ "date": date })),
        };
        let units = app.units.clone();
        if let Some(key) = &self.open {
            let row = view["groups"]
                .as_array()
                .into_iter()
                .flatten()
                .flat_map(|group| group["rows"].as_array().into_iter().flatten())
                .find(|row| row["key"] == key.as_str())
                .cloned();
            let foods = view["foods"].as_array().cloned().unwrap_or_default();
            ui.page("nutrition-foods", inside, p.card, |ui, w| {
                let mut y = 0;
                let mut unit = String::new();
                if let Some(row) = &row {
                    line(ui, 2, 0, w - 4, row, false, "one");
                    unit = row["unit"].as_str().unwrap_or("").into();
                    y = 3;
                }
                ui.text(2, y, w, &t!("From these foods"), bold(p.text));
                y += 2;
                if foods.is_empty() {
                    ui.text(
                        2,
                        y,
                        w - 4,
                        &t!("No food of this day has it, or it isn't known"),
                        fg(p.muted),
                    );
                }
                let most = foods
                    .iter()
                    .filter_map(|food| food["value"].as_f64())
                    .fold(0.0, f64::max)
                    .max(1e-9);
                for food in &foods {
                    let value = food["value"].as_f64().unwrap_or(0.0);
                    ui.text(
                        2,
                        y,
                        2,
                        &crate::text::emoji(food["emoji"].as_str().unwrap_or("")),
                        fg(p.text),
                    );
                    ui.text(
                        6,
                        y,
                        w - 20,
                        food["name"].as_str().unwrap_or(""),
                        fg(p.text),
                    );
                    ui.right(
                        w - 3,
                        y,
                        12,
                        &format!("{} {unit}", short(value, 1)),
                        bold(p.text),
                    );
                    ui.slant(6, y + 1, w - 9, value / most, p.accent, p.card);
                    y += 3;
                }
                y
            });
            return;
        }
        let groups = view["groups"].as_array().cloned().unwrap_or_default();
        ui.page("nutrition", inside, p.card, |ui, w| {
            if groups.is_empty() {
                ui.text(
                    2,
                    0,
                    w,
                    &if view.is_null() {
                        t!("Opening")
                    } else {
                        t!("Nothing known about this day")
                    },
                    fg(p.muted),
                );
                return 1;
            }
            let columns = if w >= 104 {
                3
            } else if w >= 56 {
                2
            } else {
                1
            };
            let each = w / columns;
            let mut y = 0;
            for group in &groups {
                ui.text(
                    2,
                    y,
                    w,
                    group["title"].as_str().unwrap_or(""),
                    bold(p.accent),
                );
                y += 1;
                let rows = group["rows"].as_array().cloned().unwrap_or_default();
                for (i, row) in rows.iter().enumerate() {
                    let (x, at) = (1 + i as u16 % columns * each, y + i as u16 / columns * 3);
                    let key = row["key"].as_str().unwrap_or("").to_string();
                    let name = key.clone();
                    let place = Rect::new(x, at, each - 2, 2);
                    let chosen = ui.item(place, move |app| {
                        let key = key.clone();
                        app.with::<Self>(|sheet, _| {
                            sheet.open = Some(key);
                            Flow::Keep
                        });
                    });
                    ui.choose(Rect::new(x, at, each - 2, 1), chosen);
                    let mut row = row.clone();
                    if row["unit"] == "kcal" && units.kj {
                        for key in ["value", "goal"] {
                            row[key] = row[key]
                                .as_f64()
                                .map_or(Value::Null, |kcal| units.energy_value(kcal).into());
                        }
                        row["unit"] = "kJ".into();
                    }
                    line(ui, x + 1, at, each - 4, &row, chosen, &name);
                }
                y += (rows.len() as u16).div_ceil(columns) * 3 + 1;
            }
            y
        });
    }
}
