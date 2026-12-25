//! Short forms and small changes: weight, water, fasts, measurements, copies and deletes.
use std::sync::Arc;

use fud_types::{Value, json, t};

use crate::{
    app::{App, Flow, Modal, buttons, problem},
    format::{MEALS, day_name, duration, meal_name, meal_now, seconds_since, shift, short, today},
    sheets::{
        food::FoodSheet,
        form::{Form, Then, amount, choice, text},
        picker::{Pick, Picker},
    },
    theme::{bold, fg},
    ui::{Kind, Ui},
};

fn past(app: &App) -> String {
    let date = app.date();
    if date > today() { today() } else { date }
}

fn day_field(app: &App) -> super::form::Field {
    let base = past(app);
    let mut options: Vec<(Value, String)> = (0..14)
        .map(|back| shift(&today(), -back))
        .map(|date| (date.as_str().into(), day_name(&date)))
        .collect();
    if !options.iter().any(|option| option.0 == base.as_str()) {
        options.insert(0, (base.as_str().into(), day_name(&base)));
    }
    choice("date", t!("Day"), options, &base.into())
}

pub fn weight(app: &mut App) {
    let last = app.view("home", json!({ "date": today() }))["weight"]["kg"]
        .as_f64()
        .map(|kg| app.units.weight_value(kg));
    let unit = app.units.weight_unit();
    let hint = last.map_or(String::new(), |last| short(last, 1));
    let fields = vec![
        amount("value", t!("Weight"), unit, None).hint(hint),
        day_field(app),
    ];
    app.open(Form::new(
        t!("Log weight"),
        t!("Save"),
        fields,
        move |_, values| {
            if values["value"].is_null() {
                return Then::Problem(t!("Write your weight"));
            }
            let shown = short(values["value"].as_f64().unwrap_or(0.0), 1);
            Then::Run {
                call: true,
                name: "log_weight".into(),
                args: json!({ "value": values["value"], "unit": unit, "date": values["date"] }),
                after: Box::new(move |app, _| app.say_undo(t!("Logged {shown} {unit}"))),
            }
        },
    ));
}

pub fn body_fat(app: &mut App) {
    let fields = vec![amount("percent", t!("Body fat"), "%", None), day_field(app)];
    app.open(Form::new(
        t!("Log body fat"),
        t!("Save"),
        fields,
        |_, values| Then::Run {
            call: true,
            name: "log_body_fat".into(),
            args: json!({ "percent": values["percent"], "date": values["date"] }),
            after: Box::new(|app, _| app.say_undo(t!("Logged body fat"))),
        },
    ));
}

pub const SITES: [(&str, &str); 8] = [
    ("waist", "Waist"),
    ("hips", "Hips"),
    ("chest", "Chest"),
    ("neck", "Neck"),
    ("upperArm", "Upper arm"),
    ("thigh", "Thigh"),
    ("calf", "Calf"),
    ("wrist", "Wrist"),
];

pub fn measurement(app: &mut App) {
    let unit = app.units.length_unit();
    let sites = SITES
        .iter()
        .map(|(key, name)| ((*key).into(), (*name).to_string()))
        .collect();
    let fields = vec![
        choice("site", t!("Where"), sites, &"waist".into()),
        amount("value", t!("Size"), unit, None),
        day_field(app),
    ];
    app.open(Form::new(t!("Log a measurement"), t!("Save"), fields, move |_, values| Then::Run {
        call: true,
        name: "log_measurement".into(),
        args: json!({ "site": values["site"], "value": values["value"], "unit": unit, "date": values["date"] }),
        after: Box::new(|app, _| app.say_undo(t!("Logged"))),
    }));
}

pub fn add_water(app: &mut App, ml: f64) {
    let shown = app.units.water(ml);
    let date = past(app);
    app.call(
        "log_water",
        json!({ "amount": ml.round(), "unit": "ml", "date": date }),
        move |app, _| app.say_undo(t!("Logged {shown} of water")),
    );
}

pub fn water(app: &mut App) {
    let settings = app.view("settings", json!({}));
    let presets = crate::screens::settings::find(&settings, "water_presets")
        .and_then(|value| value.as_array().cloned())
        .unwrap_or_default();
    let mut amounts: Vec<f64> = presets.iter().filter_map(Value::as_f64).collect();
    if amounts.is_empty() {
        amounts = if app.units.oz {
            vec![236.6, 354.9, 591.5]
        } else {
            vec![250.0, 500.0, 750.0]
        };
    }
    let mut items: Vec<Pick> = amounts
        .into_iter()
        .map(|ml| Pick::new(app.units.water(ml), move |app| add_water(app, ml)).sign("💧"))
        .collect();
    items.push(
        Pick::new(t!("Another amount"), |app| {
            let unit = app.units.water_unit();
            let units = app.units.clone();
            app.open(Form::new(
                t!("Log water"),
                t!("Save"),
                vec![amount("value", t!("Water"), unit, None)],
                move |app, values| match values["value"].as_f64() {
                    Some(value) if value > 0.0 => {
                        add_water(app, units.ml_from(value));
                        Then::Close
                    }
                    _ => Then::Problem(t!("Write how much you drank")),
                },
            ));
        })
        .sign("✎"),
    );
    items.push(
        Pick::new(t!("Entries of this day"), |app| {
            entries(app, "water", t!("Water"))
        })
        .sign("≡"),
    );
    app.open(Picker::new(t!("Water"), items, 1));
}

/// What was logged of one kind, to look through and delete.
pub fn entries(app: &mut App, kind: &'static str, title: String) {
    let (from, to) = if kind == "water" {
        (app.date(), app.date())
    } else {
        (shift(&today(), -3650), today())
    };
    let units = app.units.clone();
    app.call(
        "list_entries",
        json!({ "kind": kind, "from": from, "to": to }),
        move |app, answer| {
            let list = answer["entries"].as_array().cloned().unwrap_or_default();
            if list.is_empty() {
                return app.say(t!("Nothing logged yet"));
            }
            let items = list
                .iter()
                .map(|entry| {
                    let id = entry["entry_id"].as_str().unwrap_or("").to_string();
                    let value = |key: &str| entry[key].as_f64();
                    let name = match kind {
                        "water" => units.water(value("ml").unwrap_or(0.0)),
                        "weight" => units.weight(value("kg").unwrap_or(0.0)),
                        "body_fat" => format!("{} %", short(value("percent").unwrap_or(0.0), 1)),
                        "fast" => duration(value("hours").unwrap_or(0.0) * 60.0),
                        "measurement" => SITES
                            .iter()
                            .filter_map(|(key, name)| {
                                Some(format!(
                                    "{name} {}",
                                    units.length(value(&format!("{key}_cm"))?)
                                ))
                            })
                            .collect::<Vec<_>>()
                            .join(" · "),
                        _ => entry["name"].as_str().unwrap_or("").to_string(),
                    };
                    let when = format!(
                        "{} {}",
                        day_name(entry["date"].as_str().unwrap_or("")),
                        entry["time"]
                            .as_str()
                            .map(crate::format::hour)
                            .unwrap_or_default()
                    );
                    let shown = name.clone();
                    Pick::new(name, move |app| delete_entry(app, kind, &id, &shown))
                        .sub(when)
                        .side(t!("delete"))
                })
                .collect();
            app.open(Picker::new(title, items, 0));
        },
    );
}

pub fn delete_entry(app: &mut App, kind: &'static str, id: &str, name: &str) {
    let name = name.to_string();
    app.call(
        "delete_entry",
        json!({ "kind": kind, "entry_id": id }),
        move |app, _| app.say_undo(t!("Deleted {name}")),
    );
}

pub fn delete_food(app: &mut App, id: &str, name: &str) {
    let name = name.to_string();
    app.call(
        "delete_food_entry",
        json!({ "entry_id": id }),
        move |app, _| app.say_undo(t!("Deleted {name}")),
    );
}

pub fn favorite(app: &mut App, id: &str, on: bool) {
    app.call(
        "favorite_food",
        json!({ "entry_id": id, "favorite": on }),
        move |app, _| {
            app.say(if on {
                t!("Added to favorites")
            } else {
                t!("Removed from favorites")
            })
        },
    );
}

pub fn again(app: &mut App, id: &str, name: &str) {
    let (name, meal, date) = (name.to_string(), meal_now(), app.date());
    app.act(
        "copy_foods",
        json!({ "ids": [id], "date": date, "meal": meal }),
        move |app, _| app.say_undo(t!("Logged {name} again")),
    );
}

/// Copies or moves one food to another day or meal.
pub fn copy(app: &mut App, id: &str, moving: bool) {
    let id = id.to_string();
    let now = app.date();
    let days = (-7..=14)
        .map(|by| shift(&today(), by))
        .map(|date| (date.as_str().into(), day_name(&date)))
        .collect();
    let meals = MEALS
        .iter()
        .map(|meal| ((*meal).into(), meal_name(meal)))
        .collect();
    let fields = vec![
        choice("date", t!("Day"), days, &now.into()),
        choice("meal", t!("Meal"), meals, &meal_now().into()),
    ];
    let (title, button) = if moving {
        (t!("Move to"), t!("Move"))
    } else {
        (t!("Copy to"), t!("Copy"))
    };
    app.open(Form::new(title, button, fields, move |_, values| {
        let place = format!(
            "{}, {}",
            day_name(values["date"].as_str().unwrap_or("")),
            meal_name(values["meal"].as_str().unwrap_or(""))
        );
        let (name, args) = match moving {
            true => (
                "move_food",
                json!({ "id": id, "date": values["date"], "meal": values["meal"] }),
            ),
            false => (
                "copy_foods",
                json!({ "ids": [id], "date": values["date"], "meal": values["meal"] }),
            ),
        };
        Then::Run {
            call: false,
            name: name.into(),
            args,
            after: Box::new(move |app, _| {
                app.with::<FoodSheet>(|_, _| Flow::Close);
                app.say_undo(if moving {
                    t!("Moved to {place}")
                } else {
                    t!("Copied to {place}")
                });
            }),
        }
    }));
}

/// The whole day to another one.
pub fn copy_day(app: &mut App) {
    let from = app.date();
    let home = app.view("home", json!({ "date": from }));
    let ids: Vec<Value> = home["meals"]
        .as_array()
        .into_iter()
        .flatten()
        .flat_map(|meal| meal["items"].as_array().cloned().unwrap_or_default())
        .filter(|item| item["type"] == "food")
        .map(|item| item["id"].clone())
        .collect();
    if ids.is_empty() {
        return app.say(t!("This day has no food to copy"));
    }
    let days = (-7..=14)
        .map(|by| shift(&today(), by))
        .filter(|date| *date != from)
        .map(|date| (date.as_str().into(), day_name(&date)))
        .collect();
    let count = ids.len();
    let to = if from == today() {
        shift(&from, 1)
    } else {
        today()
    };
    app.open(
        Form::new(
            t!("Copy this day"),
            t!("Copy"),
            vec![choice("date", t!("To"), days, &to.into())],
            move |_, values| {
                let place = day_name(values["date"].as_str().unwrap_or(""));
                Then::Run {
                    call: false,
                    name: "copy_foods".into(),
                    args: json!({ "ids": ids, "date": values["date"] }),
                    after: Box::new(move |app, _| {
                        app.say_undo(t!("Copied {count} foods to {place}"))
                    }),
                }
            },
        )
        .intro(t!("Every food keeps its meal.")),
    );
}

pub fn manual(app: &mut App, name: &str, date: &str) {
    let unit = app.units.energy_unit();
    let units = app.units.clone();
    let meals = MEALS
        .iter()
        .map(|meal| ((*meal).into(), meal_name(meal)))
        .collect();
    let date = date.to_string();
    let fields = vec![
        text("name", t!("Name"), name).hint(t!("Such as chicken soup")),
        amount("calories", t!("Calories"), unit, None),
        amount("protein", t!("Protein"), "g", None),
        amount("carbs", t!("Carbs"), "g", None),
        amount("fat", t!("Fat"), "g", None),
        amount("grams", t!("Weight"), "g", None).hint(t!("if you know it")),
        choice("meal", t!("Meal"), meals, &meal_now().into()),
    ];
    app.open(Form::new(t!("Enter food"), t!("Log"), fields, move |_, values| {
        let Some(kcal) = values["calories"].as_f64() else { return Then::Problem(t!("Write the calories")) };
        let name = values["name"].as_str().filter(|name| !name.is_empty()).map_or_else(|| t!("Food"), str::to_string);
        let food = json!({ "name": name, "calories": units.kcal_from(kcal).round(), "protein": values["protein"], "carbs": values["carbs"],
            "fat": values["fat"], "grams": values["grams"], "emoji": null, "nutrients": {}, "ingredients": [] });
        let shown = units.kcal(units.kcal_from(kcal));
        Then::Run {
            call: false,
            name: "log_foods".into(),
            args: json!({ "foods": [food], "meal": values["meal"], "date": date, "source": "manual" }),
            after: Box::new(move |app, _| app.say_undo(t!("Logged {name}, {shown}"))),
        }
    }));
}

pub fn barcode(app: &mut App, code: &str) {
    let code: String = code.chars().filter(char::is_ascii_digit).collect();
    if code.is_empty() {
        let field = text("code", t!("Barcode"), "").hint(t!("the number under the lines"));
        app.open(Form::new(
            t!("Look up a barcode"),
            t!("Look up"),
            vec![field],
            |app, values| {
                let code = values["code"].as_str().unwrap_or("").to_string();
                if code.chars().filter(char::is_ascii_digit).count() < 6 {
                    return Then::Problem(t!("Write the whole number"));
                }
                app.spawn(async {}, move |app, ()| barcode(app, &code));
                Then::Close
            },
        ));
        return;
    }
    app.waiting += 1;
    app.say(t!("Looking up {code}"));
    let (ai, date) = (app.ai.clone(), app.date());
    app.spawn(
        async move { ai.lookup_barcode(&code).await },
        move |app, answer| {
            app.waiting = app.waiting.saturating_sub(1);
            app.toast = None;
            if answer["ok"] == false {
                return app.bad(problem(&answer));
            }
            let food = if answer["food"].is_object() {
                answer["food"].clone()
            } else if answer["foods"].is_array() {
                answer["foods"][0].clone()
            } else {
                answer
            };
            if !food["name"].is_string() {
                return app.bad(t!(
                    "That barcode isn't known. Take a photo of the label, or enter it yourself"
                ));
            }
            app.open(FoodSheet::review(vec![food], date, "barcode"));
        },
    );
}

pub fn photo_path(app: &mut App) {
    let field = text("path", t!("Photo"), "").hint(t!("path, or drop the file here"));
    app.open(
        Form::new(t!("Add a photo"), t!("Add"), vec![field], |app, values| {
            let path = crate::photo::to_path(values["path"].as_str().unwrap_or(""));
            if !path.is_file() {
                return Then::Problem(t!("There is no file at that path"));
            }
            crate::photo::attach(app, path);
            Then::Close
        })
        .intro(t!("A copied photo can be added with Ctrl+V on Home.")),
    );
}

pub fn date(app: &mut App) {
    let now = app.date();
    app.open(Form::new(
        t!("Go to a day"),
        t!("Go"),
        vec![text("date", t!("Day"), &now).note(t!("yyyy-MM-dd"))],
        |app, values| match chrono::NaiveDate::parse_from_str(
            values["date"].as_str().unwrap_or(""),
            "%Y-%m-%d",
        ) {
            Ok(date) => {
                app.set_date(date.to_string());
                Then::Close
            }
            Err(_) => Then::Problem(t!("Write a day such as 2026-12-24")),
        },
    ));
}

pub fn start_fast(app: &mut App, hours: f64) {
    app.call(
        "start_fast",
        json!({ "goal_hours": hours }),
        move |app, _| app.say_undo(t!("Fast started, {} hours", short(hours, 1))),
    );
}

pub fn end_fast(app: &mut App) {
    app.call("end_fast", json!({}), |app, answer| {
        let time = duration(answer["duration_minutes"].as_f64().unwrap_or(0.0));
        app.say_undo(t!("Fast ended after {time}"));
    });
}

/// The running fast with its clock, or the ways to start one.
pub struct Fasting;

impl Modal for Fasting {
    fn draw(&mut self, app: &mut App, ui: &mut Ui, area: ratatui::layout::Rect) {
        let p = ui.p;
        let view = app.view("fasting", json!({}));
        let home = app.view("home", json!({ "date": today() }));
        let active = if view["active"].is_object() {
            view["active"].clone()
        } else {
            home["fast"].clone()
        };
        let start = active["startedAt"]
            .as_str()
            .or(active["start"].as_str())
            .map(str::to_string);
        let running = active["active"] != false && start.is_some() && active["endedAt"].is_null();
        let inside = ui.sheet(area, 60, 20, &t!("Fasting"), &t!("Esc closes"));
        let middle = |ui: &mut Ui, y: u16, text: &str, style| {
            ui.center(inside.x, y, inside.width, text, style)
        };
        if let (true, Some(start)) = (running, start) {
            app.live = true;
            let seconds = seconds_since(&start).unwrap_or(0).max(0);
            let goal = active["goalHours"]
                .as_f64()
                .or(active["goalMinutes"].as_f64().map(|goal| goal / 60.0))
                .unwrap_or(16.0);
            let part = seconds as f64 / (goal * 3600.0).max(1.0);
            let w = 44.min(inside.width);
            let x = inside.x + (inside.width - w) / 2;
            ui.gauge(x, inside.y, w, part, p.indigo, p.card);
            let clock = format!(
                "{}:{:02}:{:02}",
                seconds / 3600,
                seconds / 60 % 60,
                seconds % 60
            );
            let wide = Ui::digits_width(&clock, false);
            ui.digits(
                inside.x + (inside.width - wide) / 2,
                inside.y + 6,
                &clock,
                false,
                p.indigo,
            );
            middle(
                ui,
                inside.y + 4,
                &if part >= 1.0 {
                    t!("GOAL REACHED")
                } else {
                    t!("FASTING")
                },
                bold(p.muted),
            );
            let left = goal * 3600.0 - seconds as f64;
            let line = if left > 0.0 {
                t!("{} left of {} hours", duration(left / 60.0), short(goal, 1))
            } else {
                t!("{} past {} hours", duration(-left / 60.0), short(goal, 1))
            };
            middle(ui, inside.y + 11, &line, fg(p.muted));
            middle(
                ui,
                inside.y + 12,
                &t!(
                    "Started {}",
                    crate::format::clock(&start).unwrap_or_default()
                ),
                fg(p.muted),
            );
            buttons(
                ui,
                inside.right(),
                inside.bottom() - 1,
                vec![
                    (
                        t!("End fast"),
                        Kind::Primary,
                        Box::new(|app| {
                            app.close();
                            end_fast(app);
                        }),
                    ),
                    (t!("Close"), Kind::Soft, Box::new(App::close)),
                ],
            );
            return;
        }
        let mut y = inside.y;
        ui.wrap(
            inside.x + 1,
            y,
            inside.width - 2,
            &t!("Choose how long. The clock starts now and keeps running when this is closed."),
            fg(p.muted),
        );
        y += 3;
        for (hours, name) in [
            (12.0, "12:12"),
            (14.0, "14:10"),
            (16.0, "16:8"),
            (18.0, "18:6"),
            (20.0, "20:4"),
            (24.0, "24h"),
        ] {
            let row = ratatui::layout::Rect::new(inside.x, y, inside.width, 1);
            let chosen = ui.item(row, move |app| {
                app.close();
                start_fast(app, hours);
            });
            ui.choose(row, chosen);
            let bg = if chosen && !p.flat { p.card2 } else { p.card };
            ui.text(inside.x + 2, y, 10, name, bold(p.text).bg(bg));
            ui.text(
                inside.x + 12,
                y,
                30,
                &t!("{} hours", short(hours, 0)),
                fg(p.muted).bg(bg),
            );
            y += 1;
        }
        let history = view["history"]
            .as_array()
            .or(view["fasts"].as_array())
            .cloned()
            .unwrap_or_default();
        if !history.is_empty() {
            y += 1;
            ui.text(inside.x + 1, y, 30, &t!("Last fasts"), bold(p.text));
            for fast in history
                .iter()
                .take((inside.bottom().saturating_sub(y + 3)) as usize)
            {
                y += 1;
                let time = fast["minutes"]
                    .as_f64()
                    .or(fast["durationMinutes"].as_f64())
                    .or(fast["hours"].as_f64().map(|hours| hours * 60.0))
                    .unwrap_or(0.0);
                let when = fast["startedAt"]
                    .as_str()
                    .or(fast["start"].as_str())
                    .or(fast["date"].as_str())
                    .unwrap_or("");
                ui.text(inside.x + 2, y, 14, &duration(time), bold(p.indigo));
                ui.text(inside.x + 14, y, 30, &day_name(when), fg(p.muted));
            }
        }
        buttons(
            ui,
            inside.right(),
            inside.bottom() - 1,
            vec![(
                t!("All fasts"),
                Kind::Soft,
                Box::new(|app| entries(app, "fast", t!("Fasts"))),
            )],
        );
    }
}

/// Chooses one of the settings' values.
pub fn choose(
    app: &mut App,
    key: String,
    title: String,
    options: Vec<(Value, String)>,
    now: &Value,
) {
    let at = options
        .iter()
        .position(|option| option.0 == *now)
        .unwrap_or(0);
    let items = options
        .into_iter()
        .enumerate()
        .map(|(i, (value, name))| {
            let key = key.clone();
            let color = crate::theme::COLORS
                .iter()
                .find(|color| key == "theme_color" && value == color.0)
                .map(|color| crate::theme::hex(color.2));
            let act = Arc::new(move |app: &mut App| {
                crate::screens::settings::set(app, &key, value.clone())
            });
            let pick = Pick {
                act,
                ..Pick::new(name, |_| {})
            }
            .side(if i == at { "✓" } else { "" });
            match color {
                Some(color) => pick.sign("●").color(color),
                None => pick,
            }
        })
        .collect();
    app.open(Picker::new(title, items, at));
}
