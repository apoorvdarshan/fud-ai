//! Adding food again: recent, frequent, favorites, saved meals and reference foods.
use crossterm::event::{KeyCode, KeyEvent, KeyModifiers};
use fud_types::{Value, json, t};
use ratatui::layout::Rect;

use crate::{
    app::{App, Flow, Modal},
    format::{day_name, short, today},
    sheets::{
        food::{FoodSheet, serving},
        logs,
    },
    text::{Input, fuzzy},
    theme::{bold, fg},
    ui::Ui,
};

const TABS: [&str; 5] = ["recent", "frequent", "favorites", "saved", "reference"];

pub struct Library {
    tab: usize,
    input: Input,
    at: usize,
    shown: Vec<Value>,
}

pub fn open(app: &mut App, query: &str) {
    app.open(Library {
        tab: 0,
        input: Input::new(query),
        at: 0,
        shown: vec![],
    });
}

fn tab_name(tab: &str) -> String {
    match tab {
        "recent" => t!("Recent"),
        "frequent" => t!("Frequent"),
        "favorites" => t!("Favorites"),
        "saved" => t!("Saved"),
        _ => t!("Reference"),
    }
}

/// Logs a food of the library as it is, into the day on screen.
pub fn log(app: &mut App, food: &Value) {
    let id = food["id"].as_str().unwrap_or("").to_string();
    let name = food["name"].as_str().unwrap_or("").to_string();
    let args =
        json!({ "saved_food_id": id, "date": app.date(), "meal": crate::format::meal_now() });
    app.call("log_saved_food", args, move |app, _| {
        app.say_undo(t!("Logged {name}"))
    });
}

/// The list can be the answer itself or in it.
pub fn list(value: &Value) -> Vec<Value> {
    value
        .as_array()
        .or(value["items"].as_array())
        .or(value["foods"].as_array())
        .cloned()
        .unwrap_or_default()
}

/// Everything found for a word, best first: known foods, then reference foods.
pub fn search(app: &mut App, query: &str) -> Vec<Value> {
    let mut found: Vec<(i32, usize, Value)> = vec![];
    for (rank, tab) in TABS.iter().enumerate() {
        let asked = if *tab == "reference" { query } else { "" };
        for food in list(&app.view("library", json!({ "query": asked, "tab": tab }))) {
            let name = food["name"].as_str().unwrap_or("").to_string();
            let Some(score) = fuzzy(query, &name) else {
                continue;
            };
            // The same food was logged many times; the newest stands for all.
            if !found
                .iter()
                .any(|(.., other)| other["name"] == food["name"])
            {
                found.push((-score, rank, food));
            }
        }
    }
    found.sort_by_key(|(score, rank, _)| (*score + *rank as i32 * 4, *rank));
    found.into_iter().map(|(.., food)| food).collect()
}

impl Library {
    fn edit(&self, app: &mut App) {
        let Some(food) = self.shown.get(self.at).cloned() else {
            return;
        };
        let id = food["id"].as_str().unwrap_or("").to_string();
        let (diary, date) = (app.diary.clone(), app.date());
        app.spawn(
            async move { diary.view("food", json!({ "id": id })).await },
            move |app, full| {
                let full = if full["name"].is_string() { full } else { food };
                app.open(FoodSheet::review(vec![full], date, "saved"));
            },
        );
    }
}

impl Modal for Library {
    fn typing(&self) -> bool {
        true
    }

    fn paste(&mut self, _app: &mut App, text: &str) -> bool {
        self.input.insert(text);
        true
    }

    fn key(&mut self, app: &mut App, key: KeyEvent) -> Flow {
        let ctrl = key.modifiers.contains(KeyModifiers::CONTROL);
        let count = self.shown.len().max(1);
        match key.code {
            KeyCode::Down => self.at = (self.at + 1) % count,
            KeyCode::Up => self.at = (self.at + count - 1) % count,
            KeyCode::PageDown => self.at = (self.at + 8).min(count - 1),
            KeyCode::PageUp => self.at = self.at.saturating_sub(8),
            KeyCode::Tab | KeyCode::BackTab => {
                self.tab = (self.tab
                    + if key.code == KeyCode::Tab {
                        1
                    } else {
                        TABS.len() - 1
                    })
                    % TABS.len();
                self.at = 0;
                app.scroll.remove("library");
            }
            KeyCode::Enter => {
                let Some(food) = self.shown.get(self.at).cloned() else {
                    return Flow::Keep;
                };
                log(app, &food);
                return Flow::Close;
            }
            KeyCode::Char('e') if ctrl => self.edit(app),
            KeyCode::Char('d') if ctrl && matches!(TABS[self.tab], "saved" | "favorites") => {
                if let Some(id) = self.shown.get(self.at).and_then(|food| food["id"].as_str()) {
                    app.act("delete_saved", json!({ "id": id }), |app, _| {
                        app.say_undo(t!("Removed"))
                    });
                }
            }
            KeyCode::Char('n') if ctrl => {
                let (text, date) = (self.input.text.clone(), app.date());
                app.spawn(async {}, move |app, ()| logs::manual(app, &text, &date));
                return Flow::Close;
            }
            KeyCode::Char('b') if ctrl => {
                app.spawn(async {}, |app, ()| logs::barcode(app, ""));
                return Flow::Close;
            }
            _ => {
                if !self.input.key(key) {
                    return Flow::Ignored;
                }
                self.at = 0;
            }
        }
        Flow::Keep
    }

    fn draw(&mut self, app: &mut App, ui: &mut Ui, area: Rect) {
        let p = ui.p;
        let title = if app.date() == today() {
            t!("Add food")
        } else {
            t!("Add food to {}", day_name(&app.date()))
        };
        let inside = ui.sheet(area, 84, area.height.min(34), &title, "");
        ui.put(inside.x + 1, inside.y, "⌕", bold(p.accent));
        ui.field(
            inside.x + 3,
            inside.y,
            inside.width - 5,
            &self.input,
            &t!("Find a food"),
            true,
            false,
            bold(p.text),
        );
        let query = self.input.text.trim().to_string();
        let mut top = inside.y + 2;
        if query.is_empty() {
            let mut x = inside.x + 1;
            for (i, tab) in TABS.iter().enumerate() {
                let name = tab_name(tab);
                let wide = crate::text::width(&name) + 2;
                ui.click(Rect::new(x, top, wide, 1), move |app| {
                    app.with::<Self>(|sheet, _| {
                        (sheet.tab, sheet.at) = (i, 0);
                        Flow::Keep
                    });
                });
                if i == self.tab && !p.flat {
                    ui.put(x, top, "▐", fg(p.accent));
                    ui.text(x + 1, top, wide, &name, bold(p.on_accent).bg(p.accent));
                    ui.put(x + wide - 1, top, "▌", fg(p.accent));
                } else {
                    ui.text(
                        x + 1,
                        top,
                        wide,
                        &name,
                        if i == self.tab {
                            bold(p.accent)
                        } else {
                            fg(p.muted)
                        },
                    );
                }
                x += wide + 1;
            }
            top += 2;
            self.shown = list(&app.view("library", json!({ "query": "", "tab": TABS[self.tab] })));
        } else {
            self.shown = search(app, &query);
        }
        self.at = self.at.min(self.shown.len().saturating_sub(1));
        ui.sel = Some(self.at);
        if let Some(slot) = app.sheets.last_mut() {
            slot.sel = self.at;
        }
        let shown = &self.shown;
        let units = app.units.clone();
        let two = inside.width >= 60;
        let body = Rect::new(
            inside.x,
            top,
            inside.width,
            inside.bottom().saturating_sub(top + 2),
        );
        ui.page("library", body, p.card, |ui, w| {
            if shown.is_empty() {
                let text = if !query.is_empty() {
                    t!("Nothing found. Ctrl+N enters it yourself")
                } else {
                    t!("Nothing here yet")
                };
                ui.text(2, 0, w - 4, &text, fg(p.muted));
                return 1;
            }
            for (i, food) in shown.iter().enumerate() {
                let y = i as u16 * 2;
                let row = Rect::new(0, y, w - 1, 2);
                let mine = food.clone();
                let chosen = ui.item(row, move |app| {
                    app.close();
                    log(app, &mine);
                });
                ui.choose(row, chosen);
                let bg = if chosen && !p.flat { p.card2 } else { p.card };
                ui.text(
                    2,
                    y,
                    2,
                    &crate::text::emoji(food["emoji"].as_str().unwrap_or("")),
                    fg(p.text).bg(bg),
                );
                let side = food["calories"]
                    .as_f64()
                    .map_or("–".into(), |kcal| units.kcal(kcal));
                ui.text(
                    6,
                    y,
                    w - 22,
                    food["name"].as_str().unwrap_or(""),
                    bold(p.text).bg(bg),
                );
                ui.right(w - 3, y, 12, &side, bold(p.accent).bg(bg));
                let gram = |key: &str| {
                    food[key]
                        .as_f64()
                        .map_or("–".into(), |value| short(value, 0))
                };
                let line = if two {
                    t!(
                        "{} · P {} · C {} · F {}",
                        serving(food),
                        gram("protein"),
                        gram("carbs"),
                        gram("fat")
                    )
                } else {
                    serving(food)
                };
                ui.text(6, y + 1, w - 9, &line, fg(p.muted).bg(bg));
            }
            shown.len() as u16 * 2
        });
        let hints: Vec<(String, String)> = [
            ("Enter", t!("log")),
            ("Ctrl+E", t!("change first")),
            ("Tab", t!("next list")),
            ("Ctrl+N", t!("enter yourself")),
            ("Ctrl+B", t!("barcode")),
        ]
        .into_iter()
        .map(|(key, what)| (key.to_string(), what))
        .collect();
        crate::app::footer(
            ui,
            Rect::new(inside.x + 1, inside.bottom() - 1, inside.width - 2, 1),
            &hints,
        );
    }
}
