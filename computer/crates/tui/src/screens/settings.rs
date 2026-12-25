//! Goals, the AI, the phone, units, look, data and what only this terminal remembers.
use std::sync::Arc;

use crossterm::event::KeyEvent;
use fud_types::{Value, json, t};
use ratatui::layout::Rect;

use crate::{
    app::{App, Flow, Modal, buttons, diary_line, problem},
    format::{Units, number, short, today},
    sheets::{
        Note,
        form::{Form, Then, amount, choice, secret, text, toggle_at},
        link, logs,
        picker::{Pick, Picker},
    },
    theme::{bold, fg},
    ui::{Act, Kind, Ui},
};

#[derive(Default)]
pub struct Settings {
    /// The provider being connected.
    connecting: Option<String>,
}

fn list(value: &Value) -> Vec<Value> {
    value.as_array().cloned().unwrap_or_default()
}

fn items(view: &Value) -> Vec<(String, Value)> {
    let groups = list(&view["groups"]);
    let of = |group: &Value| {
        let title = group["title"]
            .as_str()
            .or(group["label"].as_str())
            .unwrap_or("")
            .to_string();
        let rows = ["items", "settings", "rows"]
            .iter()
            .find_map(|key| group[*key].as_array())
            .cloned()
            .unwrap_or_default();
        rows.into_iter()
            .map(|row| (title.clone(), row))
            .collect::<Vec<_>>()
    };
    groups.iter().flat_map(of).collect()
}

/// The value of one setting.
pub fn find(view: &Value, key: &str) -> Option<Value> {
    items(view)
        .into_iter()
        .find(|(_, item)| item["key"] == key)
        .map(|(_, item)| item["value"].clone())
}

pub fn set(app: &mut App, key: &str, value: Value) {
    app.act("set", json!({ "key": key, "value": value }), |_, _| {});
}

pub fn choose_theme(app: &mut App) {
    let now = app.view("state", json!({}))["theme"]["color"].clone();
    let options = crate::theme::COLORS
        .iter()
        .map(|color| (color.0.into(), color.1.to_string()))
        .collect();
    logs::choose(app, "theme_color".into(), t!("Theme color"), options, &now);
}

pub fn open(app: &mut App, place: &str) {
    match place {
        "ai" => ai(app),
        "phone" => link::switch(app),
        "goals" => goals(app),
        _ => data(app),
    }
}

struct Row {
    label: String,
    value: String,
    /// Shown as a switch.
    on: Option<bool>,
    color: Option<ratatui::style::Color>,
    act: Act,
}

impl Row {
    fn new(
        label: String,
        value: impl Into<String>,
        act: impl Fn(&mut App) + Send + Sync + 'static,
    ) -> Self {
        Self {
            label,
            value: value.into(),
            on: None,
            color: None,
            act: Arc::new(act),
        }
    }
    fn on(mut self, on: bool) -> Self {
        self.on = Some(on);
        self
    }
}

fn clock(minutes: f64) -> String {
    let minutes = minutes as i64;
    crate::format::hour(&format!("{:02}:{:02}", minutes / 60, minutes % 60))
}

/// A setting of the diary as a row, with what changes it.
fn row(app: &App, item: &Value) -> Option<Row> {
    let key = item["key"].as_str()?.to_string();
    let label = item["label"].as_str().unwrap_or(&key).to_string();
    let value = item["value"].clone();
    if [
        "diary",
        "calorie_goal",
        "protein_goal_g",
        "carbs_goal_g",
        "fat_goal_g",
    ]
    .contains(&key.as_str())
    {
        return None;
    }
    let units = app.units.clone();
    let choices: Vec<(Value, String)> = list(&item["choices"])
        .iter()
        .map(|one| {
            let value = if one.is_object() {
                if one["value"].is_null() {
                    one["key"].clone()
                } else {
                    one["value"].clone()
                }
            } else {
                one.clone()
            };
            let label = one["label"]
                .as_str()
                .or(one["name"].as_str())
                .or(value.as_str())
                .unwrap_or("")
                .to_string();
            (value, label)
        })
        .collect();
    let kind = item["type"].as_str().unwrap_or("");
    if value.is_boolean() || matches!(kind, "toggle" | "boolean" | "bool") {
        let on = value == true;
        return Some(Row::new(label, "", move |app| set(app, &key, (!on).into())).on(on));
    }
    if !choices.is_empty() {
        let shown = choices
            .iter()
            .find(|one| one.0 == value)
            .map_or(String::new(), |one| one.1.clone());
        let color = (key == "theme_color").then_some(app.pal.accent);
        let title = label.clone();
        let mut row = Row::new(label, shown, move |app| {
            // Two choices simply swap.
            if let [a, b] = &choices[..] {
                let next = if a.0 == value {
                    b.0.clone()
                } else {
                    a.0.clone()
                };
                return set(app, &key, next);
            }
            logs::choose(app, key.clone(), title.clone(), choices.clone(), &value);
        });
        row.color = color;
        return Some(row);
    }
    if key == "water_presets" {
        let amounts: Vec<f64> = value.as_array()?.iter().filter_map(Value::as_f64).collect();
        let shown = amounts
            .iter()
            .map(|ml| short(units.water_value(*ml), 0))
            .collect::<Vec<_>>()
            .join(" · ");
        return Some(Row::new(
            label.clone(),
            format!("{shown} {}", units.water_unit()),
            move |app| {
                let units = app.units.clone();
                let fields = amounts
                    .iter()
                    .enumerate()
                    .map(|(i, ml)| {
                        amount(
                            &i.to_string(),
                            t!("Amount {}", i + 1),
                            units.water_unit(),
                            Some(units.water_value(*ml).round()),
                        )
                    })
                    .collect();
                app.open(Form::new(
                    label.clone(),
                    t!("Save"),
                    fields,
                    move |_, values| {
                        let all: Vec<f64> = values
                            .values()
                            .filter_map(Value::as_f64)
                            .map(|shown| units.ml_from(shown).round())
                            .collect();
                        Then::Run {
                            call: false,
                            name: "set".into(),
                            args: json!({ "key": "water_presets", "value": all }),
                            after: Box::new(|_, _| {}),
                        }
                    },
                ));
            },
        ));
    }
    let now = value.as_f64()?;
    if kind == "time" || key.ends_with("_start") {
        return Some(Row::new(label.clone(), clock(now), move |app| {
            let key = key.clone();
            let minutes = now as i64;
            let field = text(
                "value",
                t!("Starts at"),
                &format!("{:02}:{:02}", minutes / 60, minutes % 60),
            );
            app.open(Form::new(
                label.clone(),
                t!("Save"),
                vec![field],
                move |_, values| Then::Run {
                    call: false,
                    name: "set".into(),
                    args: json!({ "key": key, "value": values["value"] }),
                    after: Box::new(|_, _| {}),
                },
            ));
        }));
    }
    let water = key == "water_goal_ml";
    let hours = key == "fasting_goal_minutes";
    let unit = if water {
        units.water_unit().to_string()
    } else if hours {
        "h".into()
    } else {
        item["unit"].as_str().unwrap_or("").to_string()
    };
    let shown = if water {
        units.water_value(now)
    } else if hours {
        now / 60.0
    } else {
        now
    };
    let text = format!(
        "{} {unit}",
        crate::format::short(shown, if hours { 1 } else { 0 })
    );
    Some(Row::new(
        label.clone(),
        text.trim().to_string(),
        move |app| {
            let (key, units) = (key.clone(), app.units.clone());
            let field = amount(
                "value",
                t!("Value"),
                &unit,
                Some(if hours { shown } else { shown.round() }),
            );
            app.open(Form::new(
                label.clone(),
                t!("Save"),
                vec![field],
                move |_, values| {
                    let Some(typed) = values["value"].as_f64() else {
                        return Then::Problem(t!("Write a number"));
                    };
                    let value = if water {
                        units.ml_from(typed)
                    } else if hours {
                        typed * 60.0
                    } else {
                        typed
                    };
                    Then::Run {
                        call: false,
                        name: "set".into(),
                        args: json!({ "key": key, "value": value.round() }),
                        after: Box::new(|_, _| {}),
                    }
                },
            ));
        },
    ))
}

pub fn draw(app: &mut App, ui: &mut Ui, area: Rect) {
    let p = ui.p;
    let view = app.view("settings", json!({}));
    let state = app.view("state", json!({}));
    let roomy = area.height >= 28;
    let y = area.y + u16::from(roomy);
    // A narrow window has the name above already.
    let top = if app.narrow { area.y } else { y + 2 };
    if !app.narrow {
        ui.text(area.x + 1, y, area.width, &t!("Settings"), bold(p.text));
    }
    let body = Rect::new(area.x, top, area.width, area.bottom().saturating_sub(top));
    let mut cards: Vec<(String, Vec<Row>, String)> = vec![];

    // You, the AI and the diary first: they are what people look for.
    let home = app.view("home", json!({ "date": today() }));
    let goal = home["calories"]["goal"]
        .as_f64()
        .map_or(String::new(), |goal| app.units.kcal(goal));
    let gram = |key: &str| {
        home["macros"][key]["goal"]
            .as_f64()
            .map_or("–".into(), |goal| short(goal, 0))
    };
    let you = vec![
        Row::new(t!("Daily goals"), goal, goals),
        Row::new(
            t!("Protein, carbs, fat"),
            t!(
                "{} · {} · {} g",
                gram("protein"),
                gram("carbs"),
                gram("fat")
            ),
            goals,
        ),
        Row::new(t!("Nutrient goals"), "›", nutrients),
        Row::new(
            t!("Profile"),
            state["name"].as_str().unwrap_or("›"),
            profile,
        ),
        Row::new(
            t!("Goals from your profile"),
            t!("recalculate"),
            recalculate,
        ),
    ];
    cards.push((t!("You"), you, String::new()));

    let status = app.ai_view("status");
    let ready = status["ready"] == true;
    let name = status["name"]
        .as_str()
        .or(status["provider"].as_str())
        .unwrap_or("")
        .to_string();
    let count = list(&status["backups"]).len();
    let brain = vec![
        Row::new(t!("AI"), if ready { name } else { t!("connect one") }, ai),
        Row::new(t!("Model"), status["model"].as_str().unwrap_or("–"), models),
        Row::new(
            t!("Backups"),
            if count == 0 {
                t!("none")
            } else {
                count.to_string()
            },
            backups,
        ),
        Row::new(
            t!("What it should know about you"),
            if status["context"]
                .as_str()
                .is_some_and(|text| !text.is_empty())
            {
                t!("written")
            } else {
                "›".into()
            },
            context,
        ),
        Row::new(t!("Check numbers with reference foods"), "", {
            let on = status["referenceFoods"] == true;
            move |app| choose_ai(app, json!({ "referenceFoods": !on }))
        })
        .on(status["referenceFoods"] == true),
    ];
    cards.push((
        t!("AI"),
        brain,
        if ready {
            String::new()
        } else {
            t!("Bring your own: a program you have, a free key, or one on this computer.")
        },
    ));

    let (sign, open_name, note) = diary_line(&state, &p);
    let mut first = Row::new(
        t!("Diary"),
        if note.is_empty() {
            open_name
        } else {
            format!("{open_name} · {note}")
        },
        link::switch,
    );
    first.color = Some(sign);
    let mut phone = vec![
        first,
        Row::new(
            if state["phone"].is_object() {
                t!("Connect another phone")
            } else {
                t!("Connect your phone")
            },
            "›",
            link::connect,
        ),
    ];
    if state["phone"].is_object() {
        phone.push(Row::new(t!("Remove this phone"), "›", link::forget));
    }
    cards.push((t!("Phone and diary"), phone, String::new()));

    let mut group = String::new();
    for (title, item) in items(&view) {
        let Some(row) = row(app, &item) else { continue };
        if title != group || cards.is_empty() {
            group.clone_from(&title);
            cards.push((title, vec![], String::new()));
        }
        if let Some(card) = cards.last_mut() {
            card.1.push(row);
        }
    }
    let (animations, mascot, pictures) =
        (app.prefs.animations, app.prefs.mascot, app.prefs.pictures);
    let flip = |which: fn(&mut crate::prefs::Prefs)| {
        move |app: &mut App| {
            which(&mut app.prefs);
            app.anim.on = app.prefs.animations;
            app.prefs.save();
        }
    };
    let here = vec![
        Row::new(
            t!("Animations"),
            "",
            flip(|prefs| prefs.animations = !prefs.animations),
        )
        .on(animations),
        Row::new(t!("Mascot"), "", flip(|prefs| prefs.mascot = !prefs.mascot)).on(mascot),
        Row::new(
            t!("Photos in the terminal"),
            "",
            flip(|prefs| prefs.pictures = !prefs.pictures),
        )
        .on(pictures),
    ];
    cards.push((t!("This terminal"), here, String::new()));
    let files = vec![
        Row::new(t!("Export"), "json · csv · md", export),
        Row::new(t!("Import"), "›", |app| read(app, "import")),
        Row::new(t!("Back up everything"), "›", backup),
        Row::new(t!("Restore a backup"), "›", |app| read(app, "restore")),
        Row::new(t!("Delete everything"), "›", erase),
    ];
    cards.push((t!("Data"), files, String::new()));
    let site = |url: &'static str| move |app: &mut App| visit(app, url);
    let about = vec![
        Row::new(t!("Version"), env!("CARGO_PKG_VERSION"), |app| {
            app.go(crate::app::Screen::Settings)
        }),
        Row::new(
            t!("Website"),
            "www.fud-ai.app",
            site("https://www.fud-ai.app"),
        ),
        Row::new(
            t!("Source code"),
            "github.com/apoorvdarshan/fud-ai",
            site("https://github.com/apoorvdarshan/fud-ai"),
        ),
        Row::new(
            t!("Ko-fi"),
            "ko-fi.com/apoorvdarshan",
            site("https://ko-fi.com/apoorvdarshan"),
        ),
        Row::new(
            t!("GitHub Sponsors"),
            "github.com/sponsors/apoorvdarshan",
            site("https://github.com/sponsors/apoorvdarshan"),
        ),
    ];
    cards.push((
        t!("About"),
        about,
        t!("Fud AI is free and open source. A small amount helps keep it going."),
    ));

    let columns = if body.width >= 160 {
        3
    } else if body.width >= 92 {
        2
    } else {
        1
    };
    let gap = 2;
    let each = (body.width - gap * (columns - 1)) / columns;
    ui.page("settings", body, p.bg, |ui, _| {
        let mut heights = vec![0u16; columns as usize];
        for (title, rows, note) in cards {
            let column = (0..columns as usize)
                .min_by_key(|i| heights[*i])
                .unwrap_or(0);
            let (x, y) = (column as u16 * (each + gap), heights[column]);
            let extra = if note.is_empty() {
                0
            } else {
                crate::text::wrap(&note, each - 6).len() as u16 + 1
            };
            let h = rows.len() as u16 + 4 + extra;
            ui.card(Rect::new(x, y, each, h));
            ui.text(x + 3, y + 1, each, &title, bold(p.accent));
            for (i, row) in rows.into_iter().enumerate() {
                let place = Rect::new(x + 1, y + 3 + i as u16, each - 2, 1);
                let act = row.act.clone();
                let chosen = ui.item(place, move |app| act(app));
                ui.choose(place, chosen);
                let bg = if chosen && !p.flat { p.card2 } else { p.card };
                let right = x + each - 3;
                let used = match row.on {
                    Some(on) => {
                        toggle_at(ui, right - 5, place.y, on, false);
                        for at in (right - 5..right).filter(|_| !p.flat) {
                            if let Some(cell) = ui.buf.cell_mut((at, place.y)) {
                                cell.set_bg(bg);
                            }
                        }
                        6
                    }
                    None => {
                        let used = ui.right(
                            right,
                            place.y,
                            each.saturating_sub(crate::text::width(&row.label) + 10),
                            &row.value,
                            fg(p.muted).bg(bg),
                        );
                        if let Some(color) = row.color {
                            ui.text(right - used - 2, place.y, 1, "●", bold(color).bg(bg));
                        }
                        used + 2
                    }
                };
                ui.text(
                    x + 3,
                    place.y,
                    each.saturating_sub(used + 7),
                    &row.label,
                    fg(p.text).bg(bg),
                );
            }
            if extra > 0 {
                ui.wrap(x + 3, y + h - extra, each - 6, &note, fg(p.muted));
            }
            heights[column] += h + 1;
        }
        heights.into_iter().max().unwrap_or(0)
    });
}

pub fn key(_app: &mut App, _key: KeyEvent) -> bool {
    false
}

fn visit(app: &mut App, url: &'static str) {
    let open = move || {
        let (program, first): (&str, &[&str]) = if cfg!(target_os = "macos") {
            ("open", &[])
        } else if cfg!(windows) {
            ("rundll32", &["url.dll,FileProtocolHandler"])
        } else {
            ("xdg-open", &[])
        };
        let quiet = std::process::Stdio::null;
        std::process::Command::new(program)
            .args(first)
            .arg(url)
            .stdin(quiet())
            .stdout(quiet())
            .stderr(quiet())
            .status()
            .is_ok_and(|status| status.success())
    };
    app.spawn(
        async move { tokio::task::spawn_blocking(open).await.unwrap_or(false) },
        move |app, fine| {
            if fine {
                app.say(t!("Opened {url}"))
            } else {
                app.open(Note {
                    title: t!("Open this in a browser"),
                    text: url.into(),
                })
            }
        },
    );
}

// Goals and profile

fn goals(app: &mut App) {
    let home = app.view("home", json!({ "date": today() }));
    let units = app.units.clone();
    let of = |key: &str| home["macros"][key]["goal"].as_f64();
    let kcal = home["calories"]["goal"]
        .as_f64()
        .map(|kcal| units.energy_value(kcal).round());
    let water = home["water"]["goal"]
        .as_f64()
        .map(|ml| units.water_value(ml).round());
    let mut fields = vec![
        amount("calories", t!("Calories"), units.energy_unit(), kcal),
        amount("protein", t!("Protein"), "g", of("protein")),
        amount("carbs", t!("Carbs"), "g", of("carbs")),
        amount("fat", t!("Fat"), "g", of("fat")),
    ];
    if water.is_some() {
        fields.push(amount("water_ml", t!("Water"), units.water_unit(), water));
    }
    let before = [
        ("calories", kcal),
        ("protein", of("protein")),
        ("carbs", of("carbs")),
        ("fat", of("fat")),
        ("water_ml", water),
    ];
    let form = Form::new(t!("Daily goals"), t!("Save"), fields, move |_, values| {
        let mut args = serde_json::Map::new();
        for (key, old) in before {
            let Some(new) = values.get(key).and_then(Value::as_f64) else {
                continue;
            };
            if old.is_none_or(|old| (old - new).abs() > 0.005) {
                let value = match key {
                    "calories" => units.kcal_from(new),
                    "water_ml" => units.ml_from(new),
                    _ => new,
                };
                args.insert(key.into(), value.round().into());
            }
        }
        if args.is_empty() {
            return Then::Close;
        }
        Then::Run {
            call: false,
            name: "set_goals".into(),
            args: args.into(),
            after: Box::new(|app, _| app.say_undo(t!("Your goals were changed"))),
        }
    });
    app.open(form.intro(t!(
        "Change one and the others make room for it. What you set yourself stays put."
    )));
}

fn recalculate(app: &mut App) {
    let text = t!(
        "Calories and macros are worked out again from your profile, and from your diary once there is enough in it. Your own goals are replaced."
    );
    app.confirm(
        t!("Calculate your goals again?"),
        text,
        t!("Calculate"),
        |app| {
            app.act("set_goals", json!({ "recalculate": true }), |app, _| {
                app.say_undo(t!("Your goals were calculated again"))
            });
        },
    );
}

fn nutrients(app: &mut App) {
    let diary = app.diary.clone();
    app.spawn(
        async move { diary.view("goals", json!({})).await },
        |app, view| {
            let all = list(&view["nutrients"]);
            if all.is_empty() {
                return app.bad(problem(&view));
            }
            let items = all
                .iter()
                .filter(|one| one["goal"].is_number())
                .map(|one| {
                    let (key, unit) = (
                        one["key"].clone(),
                        one["unit"].as_str().unwrap_or("").to_string(),
                    );
                    let (label, goal) = (
                        one["label"].as_str().unwrap_or("").to_string(),
                        one["goal"].as_f64(),
                    );
                    let side =
                        goal.map_or("–".into(), |goal| format!("{} {unit}", short(goal, 1)));
                    let sub = if one["kind"] == "limit" {
                        t!("limit")
                    } else {
                        String::new()
                    };
                    Pick::new(label.clone(), move |app| {
                        let key = key.clone();
                        let field = amount("value", t!("Goal"), &unit, goal)
                            .note(t!("Leave it empty for the usual one"));
                        app.open(Form::new(
                            label.clone(),
                            t!("Save"),
                            vec![field],
                            move |_, values| Then::Run {
                                call: false,
                                name: "set_nutrient_goal".into(),
                                args: json!({ "key": key, "value": values["value"] }),
                                after: Box::new(|app, _| app.say_undo(t!("The goal was changed"))),
                            },
                        ));
                    })
                    .sub(sub)
                    .side(side)
                })
                .collect();
            app.open(Picker::new(t!("Nutrient goals"), items, 0));
        },
    );
}

/// "5'11", "5 11" and "5 ft 11 in", or centimetres.
pub fn height_from(text: &str, units: &Units) -> Option<f64> {
    if !units.ftin {
        return number(text.trim_end_matches("cm"));
    }
    let parts: Vec<f64> = text
        .split(|c: char| !(c.is_ascii_digit() || c == '.'))
        .filter(|part| !part.is_empty())
        .filter_map(|part| part.parse().ok())
        .collect();
    match parts[..] {
        [feet] if feet < 9.0 => Some(feet * 30.48),
        [inches] => Some(inches * 2.54),
        [feet, inches, ..] => Some((feet * 12.0 + inches) * 2.54),
        _ => None,
    }
}

pub fn height_text(cm: f64, units: &Units) -> String {
    if !units.ftin {
        return short(cm, 1);
    }
    let inches = (cm / 2.54).round();
    format!("{}'{}\"", (inches / 12.0).floor(), inches % 12.0)
}

pub fn activities() -> Vec<(Value, String)> {
    vec![
        ("sedentary".into(), t!("Sedentary, under 5,000 steps")),
        ("light".into(), t!("Light, exercise 1–3 days a week")),
        ("moderate".into(), t!("Moderate, sport 3–5 days a week")),
        (
            "active".into(),
            t!("Active, most days or a job on your feet"),
        ),
        (
            "veryActive".into(),
            t!("Very active, hard training 6–7 days"),
        ),
        (
            "extraActive".into(),
            t!("Extra active, twice a day or heavy work"),
        ),
    ]
}

fn profile(app: &mut App) {
    let diary = app.diary.clone();
    app.spawn(
        async move { diary.call("get_settings", json!({})).await },
        |app, answer| {
            if answer["ok"] == false {
                return app.bad(problem(&answer));
            }
            let old = answer["profile"].clone();
            let units = app.units.clone();
            let word = |key: &str| old[key].as_str().unwrap_or("").to_string();
            let goal = old["goal_weight_kg"]
                .as_f64()
                .map(|kg| units.weight_value(kg));
            let fields = vec![
                text("name", t!("Name"), &word("name")),
                choice(
                    "sex",
                    t!("Sex"),
                    vec![("male".into(), t!("Male")), ("female".into(), t!("Female"))],
                    &old["sex"],
                )
                .note(t!("For the formula of your calories")),
                text("birthday", t!("Birthday"), &word("birthday")).hint("1995-06-30".into()),
                text(
                    "height_cm",
                    t!("Height"),
                    &old["height_cm"]
                        .as_f64()
                        .map_or(String::new(), |cm| height_text(cm, &units)),
                )
                .hint(if units.ftin {
                    "5'11".into()
                } else {
                    "cm".into()
                }),
                choice(
                    "activity_level",
                    t!("Activity"),
                    activities(),
                    &old["activity_level"],
                ),
                choice(
                    "goal",
                    t!("Goal"),
                    vec![
                        ("lose".into(), t!("Lose")),
                        ("maintain".into(), t!("Maintain")),
                        ("gain".into(), t!("Gain")),
                    ],
                    &old["goal"],
                ),
                amount(
                    "goal_weight_kg",
                    t!("Goal weight"),
                    units.weight_unit(),
                    goal,
                ),
                choice(
                    "weekly_change_kg",
                    t!("Each week"),
                    rates(&units),
                    &old["weekly_change_kg"],
                ),
            ];
            app.open(Form::new(
                t!("Profile"),
                t!("Save"),
                fields,
                move |app, values| {
                    let mut changes = vec![];
                    for key in [
                        "name",
                        "sex",
                        "birthday",
                        "height_cm",
                        "activity_level",
                        "goal",
                        "goal_weight_kg",
                        "weekly_change_kg",
                    ] {
                        let mut value = values[key].clone();
                        if key == "height_cm" {
                            let Some(cm) = height_from(value.as_str().unwrap_or(""), &units) else {
                                return Then::Problem(t!("Write your height"));
                            };
                            value = ((cm * 10.0).round() / 10.0).into();
                        }
                        if key == "goal_weight_kg" {
                            value = value.as_f64().map_or(Value::Null, |shown| {
                                ((units.kg_from(shown) * 10.0).round() / 10.0).into()
                            });
                        }
                        let weight = matches!(key, "goal_weight_kg" | "weekly_change_kg");
                        let same = value == old[key]
                            || value
                                .as_f64()
                                .zip(old[key].as_f64())
                                .is_some_and(|(a, b)| (a - b).abs() < 0.06);
                        if !(same
                            || value.is_null()
                            || value == ""
                            || (weight && values["goal"] == "maintain"))
                        {
                            changes.push(json!({ "field": key, "value": value }));
                        }
                    }
                    if changes.is_empty() {
                        return Then::Close;
                    }
                    let diary = app.diary.clone();
                    let work = async move {
                        for args in changes {
                            let answer = diary.call("update_profile", args).await;
                            if answer["ok"] == false {
                                return answer;
                            }
                        }
                        json!({ "ok": true })
                    };
                    app.spawn(work, |app, answer| {
                        app.refresh();
                        if answer["ok"] == false {
                            app.bad(problem(&answer))
                        } else {
                            app.say(t!("Your profile was saved"))
                        }
                    });
                    Then::Close
                },
            ));
        },
    );
}

pub fn rates(units: &Units) -> Vec<(Value, String)> {
    [0.25, 0.5, 1.0]
        .iter()
        .map(|kg| {
            (
                (*kg).into(),
                format!(
                    "{} {}",
                    short(units.weight_value(*kg), if units.lb { 1 } else { 2 }),
                    units.weight_unit()
                ),
            )
        })
        .collect()
}

// The AI

fn choose_ai(app: &mut App, args: Value) {
    let ai = app.ai.clone();
    app.spawn(async move { ai.choose(args).await }, |app, answer| {
        app.refresh();
        if answer["ok"] == false {
            app.bad(problem(&answer));
        }
    });
}

fn is_connected(provider: &Value) -> bool {
    if provider["kind"] == "program" {
        provider["model"].is_string() || provider["connected"] == true
    } else {
        provider["ready"] == true
    }
}

/// Every AI there is, what works already first.
pub fn ai(app: &mut App) {
    let mut picker = Picker::of_ai(t!("Your AI"), Arc::new(ai_rows));
    picker.hint = t!("Type a name, such as Gemini or Claude Code");
    app.open(picker);
}

fn ai_rows(app: &App, answer: &Value, status: &Value) -> Vec<Pick> {
    let mut all = answer
        .as_array()
        .cloned()
        .unwrap_or_else(|| list(&answer["providers"]));
    all.retain(|one| one["chat"] != false);
    let used = status["provider"].clone();
    let rank = |one: &Value| match (one["kind"].as_str().unwrap_or(""), one["ready"] == true) {
        _ if one["id"] == used => 0,
        _ if is_connected(one) => 1,
        ("program", true) => 2,
        ("local", true) => 3,
        ("key", _) if one["free"] == true => 4,
        ("key", _) => 5,
        ("local", _) => 6,
        ("custom", _) => 7,
        _ => 8,
    };
    all.sort_by_key(rank);
    all.iter()
        .map(|one| {
            let mine = one.clone();
            let rank = rank(one);
            let busy = one["checking"] == true || one["loadingModels"] == true;
            let side = match rank {
                0 => t!("in use"),
                1 => t!("connected"),
                2 | 3 => t!("on this computer"),
                4 => t!("free key"),
                5 => t!("key"),
                _ if one["checking"] == true => t!("checking"),
                6 => t!("on this computer, not running"),
                7 => t!("your own address"),
                _ => t!("not installed"),
            };
            let sub = one["note"].as_str().unwrap_or("").to_string();
            let color = if rank < 2 {
                app.pal.green
            } else if rank < 5 {
                app.pal.accent
            } else {
                app.pal.faint
            };
            let pick = Pick::new(one["name"].as_str().unwrap_or(""), move |app| {
                provider(app, &mine)
            })
            .sub(sub)
            .side(side)
            .sign("●")
            .color(color);
            Pick { busy, ..pick }
        })
        .collect()
}

fn provider(app: &mut App, one: &Value) {
    let id = one["id"].as_str().unwrap_or("").to_string();
    let name = one["name"].as_str().unwrap_or("").to_string();
    if is_connected(one) {
        let (a, b, c, mine) = (id.clone(), id.clone(), id.clone(), id);
        let shown = name.clone();
        let items = vec![
            Pick::new(t!("Use {name}"), move |app| {
                choose_ai(app, json!({ "provider": a }));
                app.say(t!("{shown} answers from now on"));
            })
            .sign("✓"),
            Pick::new(t!("Choose the model"), move |app| {
                pick_model(app, mine.clone())
            })
            .sign("≡")
            .sub(one["model"].as_str().unwrap_or("")),
            Pick::new(t!("Connect it again"), {
                let mine = one.clone();
                move |app| set_up(app, &mine)
            })
            .sign("↻"),
            Pick::new(t!("Disconnect"), move |app| {
                let (ai, id) = (
                    app.ai.clone(),
                    if b.is_empty() { c.clone() } else { b.clone() },
                );
                app.spawn(async move { ai.disconnect(&id).await }, |app, answer| {
                    app.refresh();
                    if answer["ok"] == false {
                        app.bad(problem(&answer))
                    } else {
                        app.say(t!("Disconnected"))
                    }
                });
            })
            .sign("×"),
        ];
        return app.open(Picker::new(name, items, 0));
    }
    set_up(app, one);
}

fn set_up(app: &mut App, one: &Value) {
    let id = one["id"].as_str().unwrap_or("").to_string();
    let name = one["name"].as_str().unwrap_or("").to_string();
    let hint = one["installHint"].as_str().unwrap_or("").to_string();
    let note = one["note"].as_str().unwrap_or("").to_string();
    match one["kind"].as_str().unwrap_or("") {
        "program"
            if one["installed"] == false || (one["ready"] != true && one["signedIn"].is_null()) =>
        {
            let text = t!(
                "{name} isn't on this computer yet. Install it, sign in there once, then choose it here again.\n\n{hint}\n\n{note}"
            );
            app.open(Note { title: name, text });
        }
        "program" if one["ready"] != true => {
            let sign_in = one["signIn"].as_str().unwrap_or("").to_string();
            app.open(Note {
                title: t!("Sign in to {name} first"),
                text: t!(
                    "Fud AI uses {name} as it is, with your own sign-in.\n\n{sign_in}\n\n{note}"
                ),
            });
        }
        "program" => agree(app, &name, &id, &note),
        "local" => {
            if one["ready"] == true {
                return agree(app, &name, &id, &note);
            }
            let address = one["baseUrl"].as_str().unwrap_or("").to_string();
            let form = Form::new(
                name.clone(),
                t!("Connect"),
                vec![text("baseUrl", t!("Address"), &address)],
                move |app, values| {
                    connect(
                        app,
                        &name,
                        json!({ "provider": id, "baseUrl": values["baseUrl"] }),
                    );
                    Then::Close
                },
            );
            app.open(form.intro(t!("It isn't running at the usual address. Start it, or write where it is. {hint} {note}")));
        }
        "custom" => {
            let fields = vec![
                text(
                    "baseUrl",
                    t!("Address"),
                    one["baseUrl"].as_str().unwrap_or(""),
                )
                .hint(
                    one["addressHint"]
                        .as_str()
                        .unwrap_or("http://localhost:8080/v1")
                        .into(),
                ),
                secret("key", t!("Key")).hint(t!("only if it needs one")),
                text("model", t!("Model"), one["model"].as_str().unwrap_or(""))
                    .hint(t!("found by itself when possible")),
            ];
            app.open(
                Form::new(name.clone(), t!("Connect"), fields, move |app, values| {
                    let mut args = json!({ "provider": id });
                    for key in ["baseUrl", "key", "model"] {
                        if values[key].as_str().is_some_and(|text| !text.is_empty()) {
                            args[key] = values[key].clone();
                        }
                    }
                    connect(app, &name, args);
                    Then::Close
                })
                .intro(note),
            );
        }
        _ => {
            if one["signIn"] == "browser" {
                let (a, b, c, shown) = (one.clone(), id.clone(), id, name.clone());
                let other = name.clone();
                let items = vec![
                    Pick::new(t!("Sign in with the browser"), move |app| {
                        connect(app, &shown, json!({ "provider": b, "signIn": true }))
                    })
                    .sign("↗")
                    .sub(note),
                    Pick::new(t!("Sign in on another device"), move |app| {
                        sign_in_elsewhere(app, &other, &c)
                    })
                    .sign("⧉")
                    .sub(t!("shows an address, for SSH")),
                    Pick::new(t!("Paste a key"), move |app| key_form(app, &a)).sign("✎"),
                ];
                return app.open(Picker::new(name, items, 0));
            }
            key_form(app, one);
        }
    }
}

/// What it costs or counts towards, before anything is sent.
fn agree(app: &mut App, name: &str, id: &str, note: &str) {
    let (shown, id) = (name.to_string(), id.to_string());
    let first = t!("Fud AI asks it one small question to see that it works.");
    app.open(Agree {
        name: shown,
        id,
        text: if note.is_empty() {
            first
        } else {
            format!("{note}\n\n{first}")
        },
    });
}

struct Agree {
    name: String,
    id: String,
    text: String,
}

impl Modal for Agree {
    fn draw(&mut self, _app: &mut App, ui: &mut Ui, area: Rect) {
        let w = 62.min(area.width - 2);
        let rows = crate::text::wrap(&self.text, w - 6).len() as u16;
        let inside = ui.sheet(area, w, rows + 7, &t!("Use {}?", self.name), "");
        ui.wrap(
            inside.x + 1,
            inside.y,
            inside.width - 2,
            &self.text,
            fg(ui.p.text),
        );
        let (name, id) = (self.name.clone(), self.id.clone());
        let go = move |app: &mut App| {
            app.close();
            connect(app, &name, json!({ "provider": id }));
        };
        buttons(
            ui,
            inside.right(),
            inside.bottom() - 1,
            vec![
                (t!("Connect"), Kind::Primary, Box::new(go)),
                (t!("Cancel"), Kind::Soft, Box::new(App::close)),
            ],
        );
    }
}

/// The browser is on another device: its address is shown, and the code it gives can be typed here.
fn sign_in_elsewhere(app: &mut App, name: &str, id: &str) {
    let (ai, name, id) = (app.ai.clone(), name.to_string(), id.to_string());
    let args = json!({ "provider": id, "signIn": "start" });
    app.spawn(async move { ai.connect(args).await }, move |app, answer| {
        let Some(url) = answer["signIn"]["url"].as_str() else { return app.bad(problem(&answer)) };
        let field = text("code", t!("Code"), "").hint(t!("empty waits for the browser on this computer"));
        let form = Form::new(t!("Sign in to {name}"), t!("Continue"), vec![field], move |app, values| {
            let code = values["code"].as_str().unwrap_or("");
            // The whole address the browser ended on works too.
            let code = code.split_once("code=").map_or(code, |(_, rest)| rest.split('&').next().unwrap_or(rest));
            connect(app, &name, if code.is_empty() { json!({ "provider": id, "signIn": "wait" }) } else { json!({ "provider": id, "code": code }) });
            Then::Close
        });
        app.open(form.intro(t!("Open this address, sign in, then paste the code or the address of the page it ends on:\n\n{url}")));
    });
}

fn key_form(app: &mut App, one: &Value) {
    let (id, name) = (
        one["id"].as_str().unwrap_or("").to_string(),
        one["name"].as_str().unwrap_or("").to_string(),
    );
    let env = one["env"].as_str().map(str::to_string);
    let url = one["keyUrl"].as_str().unwrap_or("").to_string();
    let mut intro = String::new();
    if !url.is_empty() {
        intro += &t!("Get it at {url}");
    }
    if let Some(note) = one["note"].as_str().filter(|note| !note.is_empty()) {
        intro = format!("{note}\n\n{intro}");
    }
    let field = secret("key", t!("Key")).hint(
        env.as_ref()
            .map_or_else(|| t!("paste it here"), |env| t!("empty uses {env}")),
    );
    let form = Form::new(
        name.clone(),
        t!("Connect"),
        vec![field.note(t!(
            "Kept in this computer's keychain. It only goes to {name}."
        ))],
        move |app, values| {
            let key = values["key"].as_str().unwrap_or("");
            let args = match (key.is_empty(), &env) {
                (false, _) => json!({ "provider": id, "key": key }),
                (true, Some(_)) => json!({ "provider": id, "useEnv": true }),
                _ => return Then::Problem(t!("Paste your key")),
            };
            connect(app, &name, args);
            Then::Close
        },
    );
    app.open(form.intro(intro));
}

struct Connecting {
    name: String,
    task: Option<tokio::task::AbortHandle>,
}

impl Modal for Connecting {
    fn draw(&mut self, app: &mut App, ui: &mut Ui, area: Rect) {
        app.live = true;
        let inside = ui.sheet(area, 52, 9, &t!("Connecting"), "");
        let text = t!("Asking {} a first small question", self.name);
        ui.spans(
            inside.x + 1,
            inside.y + 1,
            inside.width - 2,
            &[
                (ui.spinner(), bold(ui.p.accent)),
                ("  ", fg(ui.p.muted)),
                (&text, fg(ui.p.text)),
            ],
        );
        buttons(
            ui,
            inside.right(),
            inside.bottom() - 1,
            vec![(t!("Cancel"), Kind::Soft, Box::new(App::close))],
        );
    }

    fn closed(&mut self, app: &mut App) {
        if let Some(task) = self.task.take() {
            task.abort();
            app.waiting = app.waiting.saturating_sub(1);
            app.settings.connecting = None;
        }
    }
}

fn connect(app: &mut App, name: &str, args: Value) {
    let (ai, shown) = (app.ai.clone(), name.to_string());
    let id = args["provider"].clone();
    app.settings.connecting = id.as_str().map(str::to_string);
    app.waiting += 1;
    let work = async move {
        let answer = ai.connect(args).await;
        if answer["ok"] != false {
            // Whoever connects an AI wants to use it.
            ai.choose(json!({ "provider": id })).await;
        }
        answer
    };
    let task = app.spawn(work, move |app, answer| {
        app.waiting = app.waiting.saturating_sub(1);
        app.settings.connecting = None;
        app.with::<Connecting>(|sheet, _| {
            sheet.task = None;
            Flow::Close
        });
        app.refresh();
        if answer["ok"] == false {
            let hint = answer["installHint"]
                .as_str()
                .or(answer["signIn"].as_str())
                .map_or(String::new(), |hint| format!("\n\n{hint}"));
            return app.open(Note {
                title: t!("{shown} didn't connect"),
                text: format!("{}{hint}", problem(&answer)),
            });
        }
        match answer["warning"].as_str() {
            Some(warning) => app.open(Note {
                title: t!("{shown} is connected"),
                text: warning.into(),
            }),
            None => app.say(t!("{shown} is connected")),
        }
    });
    // Later than any sheet that is just closing.
    let name = name.to_string();
    app.spawn(async {}, move |app, ()| {
        if app.settings.connecting.is_some() {
            app.open(Connecting {
                name,
                task: Some(task),
            });
        }
    });
}

fn models(app: &mut App) {
    match app.ai_view("status")["provider"]
        .as_str()
        .map(str::to_string)
    {
        Some(id) => pick_model(app, id),
        None => ai(app),
    }
}

fn pick_model(app: &mut App, id: String) {
    let rows = move |_: &App, answer: &Value, _: &Value| {
        let all = answer
            .as_array()
            .cloned()
            .unwrap_or_else(|| list(&answer["providers"]));
        let one = all
            .iter()
            .find(|one| one["id"] == id.as_str())
            .cloned()
            .unwrap_or_default();
        let mut items: Vec<Pick> = list(&one["models"])
            .iter()
            .map(|model| {
                let (id, name) = (id.clone(), model["id"].clone());
                let side = if model["id"] == one["model"] {
                    "✓".to_string()
                } else if model["vision"] == false {
                    t!("no photos")
                } else {
                    String::new()
                };
                Pick::new(
                    model["name"]
                        .as_str()
                        .or(model["id"].as_str())
                        .unwrap_or(""),
                    move |app| choose_ai(app, json!({ "provider": id, "model": name })),
                )
                .side(side)
            })
            .collect();
        let id = id.clone();
        items.push(
            Pick::new(t!("Another model"), move |app| {
                let id = id.clone();
                app.open(Form::new(
                    t!("Another model"),
                    t!("Use it"),
                    vec![text("model", t!("Its ID"), "")],
                    move |app, values| {
                        choose_ai(app, json!({ "provider": id, "model": values["model"] }));
                        Then::Close
                    },
                ));
            })
            .sign("✎"),
        );
        items
    };
    app.open(Picker::of_ai(t!("Model"), Arc::new(rows)));
}

fn backups(app: &mut App) {
    let ai = app.ai.clone();
    app.spawn(
        async move { (ai.providers().await, ai.status().await) },
        |app, (answer, status)| {
            let all = answer
                .as_array()
                .cloned()
                .unwrap_or_else(|| list(&answer["providers"]));
            let now: Vec<Value> = list(&status["backups"])
                .iter()
                .map(|one| json!({ "provider": one["provider"], "model": one["model"] }))
                .collect();
            let items: Vec<Pick> = all
                .iter()
                .filter(|one| {
                    is_connected(one) && one["id"] != status["provider"] && one["chat"] != false
                })
                .map(|one| {
                    let on = now.iter().any(|backup| backup["provider"] == one["id"]);
                    let mut next: Vec<Value> = now
                        .iter()
                        .filter(|backup| backup["provider"] != one["id"])
                        .cloned()
                        .collect();
                    if !on {
                        next.push(json!({ "provider": one["id"] }));
                    }
                    Pick::new(one["name"].as_str().unwrap_or(""), move |app| {
                        choose_ai(app, json!({ "backups": next }))
                    })
                    .side(if on { "✓" } else { "" })
                })
                .collect();
            if items.is_empty() {
                return app.say(t!(
                    "Connect a second AI and it can step in when the first can't answer"
                ));
            }
            app.open(Picker::new(
                t!("Who steps in when the first can't answer"),
                items,
                0,
            ));
        },
    );
}

fn context(app: &mut App) {
    let now = app.ai_view("status")["context"]
        .as_str()
        .unwrap_or("")
        .to_string();
    let form = Form::new(
        t!("What the AI should know"),
        t!("Save"),
        vec![text("context", t!("About you"), &now)],
        |app, values| {
            choose_ai(app, json!({ "context": values["context"] }));
            Then::Close
        },
    );
    app.open(form.intro(t!("Such as your country, a diet, or how you cook. It goes along with every question to the AI.")));
}

// Files

pub fn data(app: &mut App) {
    let items = vec![
        Pick::new(t!("Export"), export)
            .sign("↑")
            .sub("json · csv · md"),
        Pick::new(t!("Import"), |app| read(app, "import")).sign("↓"),
        Pick::new(t!("Back up everything"), backup).sign("⧉"),
        Pick::new(t!("Restore a backup"), |app| read(app, "restore")).sign("↻"),
    ];
    app.open(Picker::new(t!("Your data"), items, 0));
}

fn folder() -> String {
    let home = std::env::var_os("HOME")
        .or_else(|| std::env::var_os("USERPROFILE"))
        .map(std::path::PathBuf::from)
        .unwrap_or_default();
    let downloads = home.join("Downloads");
    if downloads.is_dir() { downloads } else { home }
        .display()
        .to_string()
}

fn content(answer: &Value) -> String {
    let found = ["text", "content", "data", "backup"]
        .iter()
        .map(|key| &answer[*key])
        .find(|value| !value.is_null())
        .unwrap_or(answer);
    found.as_str().map_or_else(
        || serde_json::to_string_pretty(found).unwrap_or_default(),
        str::to_string,
    )
}

/// Saves beside a file of the same name, never over it.
fn keep(path: &std::path::Path, text: &str) -> std::io::Result<std::path::PathBuf> {
    use std::io::Write;
    let (stem, kind) = (
        path.file_stem()
            .unwrap_or_default()
            .to_string_lossy()
            .into_owned(),
        path.extension()
            .map_or(String::new(), |kind| format!(".{}", kind.to_string_lossy())),
    );
    for count in 1..100 {
        let path = if count == 1 {
            path.to_path_buf()
        } else {
            path.with_file_name(format!("{stem}-{count}{kind}"))
        };
        match std::fs::OpenOptions::new()
            .write(true)
            .create_new(true)
            .open(&path)
        {
            Ok(mut file) => return file.write_all(text.as_bytes()).map(|()| path),
            Err(error) if error.kind() == std::io::ErrorKind::AlreadyExists => {}
            Err(error) => return Err(error),
        }
    }
    Err(std::io::ErrorKind::AlreadyExists.into())
}

fn saved(app: &mut App, path: &std::path::Path, answer: &Value) {
    match keep(path, &content(answer)) {
        Ok(path) => app.open(Note {
            title: t!("Saved"),
            text: path.display().to_string(),
        }),
        Err(error) => app.bad(t!("The file couldn't be saved: {error}")),
    }
}

fn export(app: &mut App) {
    let kinds = vec![
        ("json".into(), t!("JSON")),
        ("csv".into(), t!("CSV")),
        ("md".into(), t!("Markdown")),
    ];
    let spans = vec![
        (7.into(), t!("7 days")),
        (30.into(), t!("30 days")),
        (90.into(), t!("90 days")),
        (Value::Null, t!("Everything")),
    ];
    let fields = vec![
        choice("format", t!("As"), kinds, &Value::Null),
        choice("days", t!("Which days"), spans, &30.into()),
        text("folder", t!("Folder"), &folder()),
    ];
    app.open(Form::new(t!("Export"), t!("Save"), fields, |_, values| {
        let format = values["format"].as_str().unwrap_or("json").to_string();
        let mut args = json!({ "format": format, "to": today() });
        if let Some(days) = values["days"].as_i64() {
            args["from"] = crate::format::shift(&today(), 1 - days).into();
        }
        let path = crate::photo::to_path(values["folder"].as_str().unwrap_or(""))
            .join(format!("fud-ai-{}.{format}", today()));
        Then::Run {
            call: false,
            name: "export".into(),
            args,
            after: Box::new(move |app, answer| saved(app, &path, answer)),
        }
    }));
}

fn backup(app: &mut App) {
    let form = Form::new(
        t!("Back up everything"),
        t!("Save"),
        vec![text("folder", t!("Folder"), &folder())],
        |_, values| {
            let path = crate::photo::to_path(values["folder"].as_str().unwrap_or(""))
                .join(format!("fud-ai-backup-{}.json", today()));
            Then::Run {
                call: false,
                name: "backup".into(),
                args: json!({}),
                after: Box::new(move |app, answer| saved(app, &path, answer)),
            }
        },
    );
    app.open(form.intro(t!(
        "One file with your whole diary and settings. Keys are not in it."
    )));
}

fn read(app: &mut App, action: &'static str) {
    let restore = action == "restore";
    let title = if restore {
        t!("Restore a backup")
    } else {
        t!("Import")
    };
    let form = Form::new(
        title,
        if restore { t!("Restore") } else { t!("Import") },
        vec![text("path", t!("File"), "").hint(t!("path, or drop the file here"))],
        move |_, values| {
            let path = crate::photo::to_path(values["path"].as_str().unwrap_or(""));
            let Ok(text) = std::fs::read_to_string(&path) else {
                return Then::Problem(t!("That file can't be read"));
            };
            Then::Run {
                call: false,
                name: action.into(),
                args: json!({ "text": text }),
                after: Box::new(move |app, answer| {
                    let text = answer["message"].as_str().map_or_else(
                        || {
                            if restore {
                                t!("Your diary is as it was in the backup.")
                            } else {
                                t!("The entries were added.")
                            }
                        },
                        str::to_string,
                    );
                    app.open(Note {
                        title: t!("Done"),
                        text,
                    });
                }),
            }
        },
    );
    let intro = if restore {
        t!("It replaces what is in this computer's diary now.")
    } else {
        t!("A diary file from Fud AI, or a CSV. What is there already isn't added twice.")
    };
    app.open(form.intro(intro));
}

fn erase(app: &mut App) {
    let form = Form::new(
        t!("Delete everything"),
        t!("Delete"),
        vec![text("confirm", t!("Write DELETE"), "")],
        |_, values| {
            if values["confirm"] != "DELETE" {
                return Then::Problem(t!("Write DELETE in capitals to go on"));
            }
            Then::Run {
                call: false,
                name: "erase_all".into(),
                args: json!({ "confirm": "DELETE" }),
                after: Box::new(|app, _| app.say(t!("The diary was deleted"))),
            }
        },
    );
    app.open(form.intro(t!("Every entry, photo and setting of this computer's diary goes away. Make a backup first if you may want it back.")));
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn reads_heights() {
        let feet = Units {
            ftin: true,
            ..Units::default()
        };
        assert_eq!(height_from("5'11\"", &feet).map(f64::round), Some(180.0));
        assert_eq!(
            height_from("5 ft 11 in", &feet).map(f64::round),
            Some(180.0)
        );
        assert_eq!(height_from("71", &feet).map(f64::round), Some(180.0));
        assert_eq!(height_from("180", &Units::default()), Some(180.0));
        assert_eq!(height_text(180.0, &feet), "5'11\"");
        assert_eq!(height_from("tall", &feet), None);
    }

    #[test]
    fn never_writes_over_a_file() {
        let folder = tempfile::tempdir().unwrap();
        let path = folder.path().join("a.json");
        assert_eq!(keep(&path, "one").unwrap(), path);
        assert_eq!(keep(&path, "two").unwrap(), folder.path().join("a-2.json"));
        assert_eq!(std::fs::read_to_string(path).unwrap(), "one");
    }
}
