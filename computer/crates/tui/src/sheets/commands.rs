//! Ctrl+K and the slash commands of the input line. Both use the same list.
use std::sync::Arc;

use crossterm::event::{KeyCode, KeyEvent};
use fud_types::{json, t};
use ratatui::layout::Rect;

use crate::{
    app::{App, Flow, Modal, Screen},
    format::{number, shift, today},
    screens::{coach, settings, workouts},
    sheets::{
        Help, library, logs, nutrition,
        picker::{Pick, row},
    },
    text::{Input, fuzzy},
    theme::{bold, fg},
    ui::{Act, Ui},
};

pub struct Command {
    pub name: &'static str,
    /// What can follow it.
    pub args: &'static str,
    pub what: String,
    pub key: &'static str,
    pub run: fn(&mut App, &str),
}

pub fn all() -> Vec<Command> {
    let c = |name, args, what, key, run| Command {
        name,
        args,
        what,
        key,
        run,
    };
    vec![
        c("add", "", t!("Add food you know"), "Ctrl+A", |app, text| {
            library::open(app, text)
        }),
        c(
            "water",
            "500",
            t!("Log water"),
            "w",
            |app, text| match amount(text) {
                Some((value, unit)) => {
                    let ml = match unit.as_str() {
                        "l" => value * 1000.0,
                        "oz" => value * 29.573_529_6,
                        "ml" => value,
                        _ => app.units.ml_from(value),
                    };
                    logs::add_water(app, ml);
                }
                None => logs::water(app),
            },
        ),
        c(
            "weight",
            "77",
            t!("Log weight"),
            "",
            |app, text| match amount(text) {
                Some((value, unit)) => {
                    let unit = if unit == "kg" || unit == "lb" {
                        unit
                    } else {
                        app.units.weight_unit().into()
                    };
                    let shown = format!("{} {unit}", crate::format::short(value, 1));
                    app.call(
                        "log_weight",
                        json!({ "value": value, "unit": unit }),
                        move |app, _| app.say_undo(t!("Logged {shown}")),
                    );
                }
                None => logs::weight(app),
            },
        ),
        c(
            "undo",
            "",
            t!("Undo the last change"),
            "Ctrl+Z",
            |app, _| app.undo(),
        ),
        c("fast", "16", t!("Fasting"), "", |app, text| {
            match number(text) {
                Some(hours) => logs::start_fast(app, hours),
                None => app.open(logs::Fasting),
            }
        }),
        c("endfast", "", t!("End the fast"), "", |app, _| {
            logs::end_fast(app)
        }),
        c("photo", "path", t!("Add a photo"), "Ctrl+V", |app, text| {
            if text.is_empty() {
                logs::photo_path(app);
            } else {
                crate::photo::attach(app, crate::photo::to_path(text));
            }
        }),
        c(
            "barcode",
            "number",
            t!("Look up a barcode"),
            "",
            logs::barcode,
        ),
        c(
            "enter",
            "name",
            t!("Enter food yourself"),
            "e",
            |app, text| {
                let date = app.date();
                logs::manual(app, text, &date);
            },
        ),
        c(
            "nutrition",
            "",
            t!("All nutrients of the day"),
            "n",
            |app, _| nutrition::open(app),
        ),
        c("coach", "question", t!("Ask Coach"), "4", |app, text| {
            app.go(Screen::Coach);
            if !text.is_empty() {
                coach::send(app, text.into());
            }
        }),
        c("today", "", t!("Go to today"), "t", |app, _| {
            app.set_date(today());
            app.go(Screen::Home);
        }),
        c("yesterday", "", t!("Go to yesterday"), "", |app, _| {
            app.set_date(shift(&today(), -1));
            app.go(Screen::Home);
        }),
        c("tomorrow", "", t!("Plan tomorrow"), "", |app, _| {
            app.set_date(shift(&today(), 1));
            app.go(Screen::Home);
        }),
        c("day", "2026-12-24", t!("Go to a day"), "", |app, text| {
            match chrono::NaiveDate::parse_from_str(text, "%Y-%m-%d") {
                Ok(date) => {
                    app.set_date(date.to_string());
                    app.go(Screen::Home);
                }
                Err(_) => logs::date(app),
            }
        }),
        c(
            "copyday",
            "",
            t!("Copy this day to another"),
            "",
            |app, _| logs::copy_day(app),
        ),
        c("bodyfat", "", t!("Log body fat"), "", |app, _| {
            logs::body_fat(app)
        }),
        c("measure", "", t!("Log a measurement"), "", |app, _| {
            logs::measurement(app)
        }),
        c("workout", "", t!("Add an exercise"), "", |app, _| {
            app.go(Screen::Workouts);
            workouts::add(app);
        }),
        c("home", "", t!("Home"), "1", |app, _| app.go(Screen::Home)),
        c("progress", "", t!("Progress"), "2", |app, _| {
            app.go(Screen::Progress)
        }),
        c("health", "", t!("Health"), "3", |app, _| {
            app.go(Screen::Health)
        }),
        c("workouts", "", t!("Workouts"), "5", |app, _| {
            app.go(Screen::Workouts)
        }),
        c("settings", "", t!("Settings"), "6", |app, _| {
            app.go(Screen::Settings)
        }),
        c("goals", "", t!("Change your goals"), "", |app, _| {
            settings::open(app, "goals")
        }),
        c("ai", "", t!("Connect or change the AI"), "", |app, _| {
            settings::open(app, "ai")
        }),
        c("phone", "", t!("Connect your phone"), "", |app, _| {
            settings::open(app, "phone")
        }),
        c("theme", "", t!("Theme color"), "", |app, _| {
            settings::choose_theme(app)
        }),
        c(
            "export",
            "",
            t!("Export or back up the diary"),
            "",
            |app, _| settings::open(app, "data"),
        ),
        c("help", "", t!("Keys"), "?", |app, _| app.open(Help)),
        c("quit", "", t!("Quit"), "Ctrl+C", |app, _| app.quit = true),
    ]
}

/// "500", "500ml" or "1.5 l".
fn amount(text: &str) -> Option<(f64, String)> {
    let text = text.trim().to_lowercase();
    let at = text.find(|c: char| c.is_alphabetic()).unwrap_or(text.len());
    let unit = text[at..].trim().trim_end_matches('s').to_string();
    Some((number(&text[..at]).filter(|value| *value > 0.0)?, unit))
}

/// Commands whose name starts with, or else holds, what is typed after the slash.
pub fn matching(line: &str) -> Vec<Command> {
    let word = line
        .trim_start_matches('/')
        .split(' ')
        .next()
        .unwrap_or("")
        .to_lowercase();
    let mut found: Vec<Command> = all()
        .into_iter()
        .filter(|command| command.name.contains(&word) || fuzzy(&word, &command.what).is_some())
        .collect();
    found.sort_by_key(|command| {
        (
            command.name != word,
            !command.name.starts_with(&word),
            !command.name.contains(&word),
        )
    });
    found
}

/// Runs "/water 500". False when there is no such command.
pub fn run(app: &mut App, line: &str) -> bool {
    let line = line.trim().trim_start_matches('/');
    let (word, rest) = line.split_once(' ').unwrap_or((line, ""));
    let found = matching(word);
    let Some(command) = found.iter().find(|command| command.name == word).or(found
        .first()
        .filter(|command| command.name.starts_with(word)))
    else {
        return false;
    };
    (command.run)(app, rest.trim());
    true
}

pub struct Commands {
    input: Input,
    at: usize,
    acts: Vec<Act>,
}

pub fn open(app: &mut App) {
    app.scroll.remove("commands");
    app.open(Commands {
        input: Input::default(),
        at: 0,
        acts: vec![],
    });
}

impl Modal for Commands {
    fn typing(&self) -> bool {
        true
    }

    fn paste(&mut self, _app: &mut App, text: &str) -> bool {
        self.input.insert(text);
        true
    }

    fn key(&mut self, app: &mut App, key: KeyEvent) -> Flow {
        let count = self.acts.len().max(1);
        match key.code {
            KeyCode::Down | KeyCode::Tab => self.at = (self.at + 1) % count,
            KeyCode::Up | KeyCode::BackTab => self.at = (self.at + count - 1) % count,
            KeyCode::PageDown => self.at = (self.at + 8).min(count - 1),
            KeyCode::PageUp => self.at = self.at.saturating_sub(8),
            KeyCode::Enter => {
                let Some(act) = self.acts.get(self.at).cloned() else {
                    return Flow::Keep;
                };
                app.spawn(async {}, move |app, ()| act(app));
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
        let typed = self.input.text.trim().to_string();
        let query = typed.trim_start_matches('/').to_string();
        let (word, rest) = query
            .split_once(' ')
            .map_or((query.clone(), String::new()), |(word, rest)| {
                (word.into(), rest.trim().into())
            });
        let mut picks: Vec<(i32, Pick)> = vec![];
        for command in all() {
            let score = if query.is_empty() {
                0
            } else if command.name == word {
                200
            } else {
                match fuzzy(&query, &command.what)
                    .into_iter()
                    .chain(fuzzy(&query, command.name))
                    .max()
                {
                    Some(score) => score,
                    None => continue,
                }
            };
            let exact = command.name == word;
            let (run, text) = (
                command.run,
                if exact { rest.clone() } else { String::new() },
            );
            let act: Act = Arc::new(move |app: &mut App| run(app, &text));
            let sub = if exact && !rest.is_empty() {
                rest.clone()
            } else {
                format!("/{} {}", command.name, command.args)
            };
            picks.push((
                -score,
                Pick {
                    act,
                    ..Pick::new(command.what, |_| {})
                }
                .sign("›")
                .color(p.faint)
                .sub(sub)
                .side(command.key),
            ));
        }
        if query.chars().count() >= 2 {
            let mut names = std::collections::HashSet::new();
            let foods = library::search(app, &query)
                .into_iter()
                .filter(|food| names.insert(food["name"].to_string()))
                .take(6);
            for (i, food) in foods.enumerate() {
                let side = food["calories"]
                    .as_f64()
                    .map_or(String::new(), |kcal| app.units.kcal(kcal));
                let score = fuzzy(&query, food["name"].as_str().unwrap_or("")).unwrap_or(0);
                let name = food["name"].as_str().unwrap_or("").to_string();
                let sign = crate::text::emoji(food["emoji"].as_str().unwrap_or(""));
                let mine = food.clone();
                picks.push((
                    -score + 6 + i as i32,
                    Pick::new(name, move |app| library::log(app, &mine))
                        .sign(sign)
                        .sub(t!("log again"))
                        .side(side),
                ));
            }
            let text = typed.clone();
            picks.push((
                40,
                Pick::new(t!("Estimate “{typed}”"), move |app| {
                    app.go(Screen::Home);
                    crate::screens::home::submit(app, text.clone());
                })
                .sign("✦"),
            ));
            let text = typed.clone();
            picks.push((
                41,
                Pick::new(t!("Ask Coach “{typed}”"), move |app| {
                    app.go(Screen::Coach);
                    coach::send(app, text.clone());
                })
                .sign("✦"),
            ));
        }
        picks.sort_by_key(|pick| pick.0);
        self.acts = picks.iter().map(|pick| pick.1.act.clone()).collect();
        self.at = self.at.min(picks.len().saturating_sub(1));
        // It hangs from the top, so it doesn't jump while typing.
        let h = (area.height - 2).min(24);
        let place = Rect::new(area.x, area.y + (area.height - h) / 4, area.width, h + 1);
        let inside = ui.sheet(place, 72, h, "", "");
        let y = inside.y - 2;
        ui.put(inside.x + 1, y, "⌕", bold(p.accent));
        ui.field(
            inside.x + 3,
            y,
            inside.width - 5,
            &self.input,
            &t!("Find a command, a screen or a food"),
            true,
            false,
            bold(p.text),
        );
        ui.line(inside.x, y + 1, inside.width);
        ui.sel = Some(self.at);
        if let Some(slot) = app.sheets.last_mut() {
            slot.sel = self.at;
        }
        ui.page(
            "commands",
            Rect::new(inside.x, inside.y, inside.width, inside.height),
            p.card,
            |ui, w| {
                for (line, (_, pick)) in picks.iter().enumerate() {
                    let act = pick.act.clone();
                    let chosen = ui.item(Rect::new(0, line as u16, w, 1), move |app| {
                        app.close();
                        act(app);
                    });
                    row(ui, line as u16, w, pick, chosen);
                }
                if picks.is_empty() {
                    ui.text(2, 0, w, &t!("Nothing found"), fg(p.muted));
                }
                picks.len().max(1) as u16
            },
        );
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn understands_amounts() {
        assert_eq!(amount("500ml"), Some((500.0, "ml".into())));
        assert_eq!(amount("1.5 l"), Some((1.5, "l".into())));
        assert_eq!(amount("77,4"), Some((77.4, String::new())));
        assert_eq!(amount("lots"), None);
        assert_eq!(matching("/wat")[0].name, "water");
        assert_eq!(matching("/undo")[0].name, "undo");
    }
}
