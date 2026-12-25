//! The workout of a day with its sets, the exercise library, plans and what was done before.
use crossterm::event::{KeyCode, KeyEvent, KeyModifiers};
use fud_types::{Value, json, t};
use ratatui::layout::Rect;

use crate::{
    app::{App, Flow, Modal, problem},
    format::{day_name, duration, shift, short, short_day, today},
    screens::{home, progress::figures},
    sheets::{
        form::{Form, Then, amount, choice, text},
        logs,
        picker::{Pick, Picker},
    },
    text::{Input, width},
    theme::{bold, fg},
    ui::{Kind, Thing, Ui},
};

#[derive(Default)]
pub struct Workouts {
    burning: bool,
}

fn list(value: &Value) -> Vec<Value> {
    value.as_array().cloned().unwrap_or_default()
}

fn words(value: &Value) -> String {
    value.as_array().map_or_else(
        || value.as_str().unwrap_or("").to_string(),
        |list| {
            list.iter()
                .filter_map(Value::as_str)
                .collect::<Vec<_>>()
                .join(", ")
        },
    )
}

fn is_phone(app: &mut App) -> bool {
    app.view("state", json!({}))["diary"] == "phone"
}

fn change(app: &mut App, name: &str, args: Value) {
    app.act(name, args, |_, _| {});
}

pub fn draw(app: &mut App, ui: &mut Ui, area: Rect) {
    let p = ui.p;
    let date = app.date();
    let view = app.view("workouts", json!({ "date": date }));
    let mut shown = (*view).clone();
    shown["streak"] = Value::Null;
    for day in shown["week"].as_array_mut().into_iter().flatten() {
        if day["logged"].is_null() {
            day["logged"] = (day["done"] == true).into();
        }
    }
    let body = home::head(app, ui, area, &shown, &date);
    if view.is_null() {
        return;
    }
    if view["ok"] == false {
        ui.card(Rect::new(body.x, body.y, body.width, 5));
        ui.wrap(
            body.x + 3,
            body.y + 1,
            body.width - 6,
            &problem(&view),
            fg(p.muted),
        );
        return;
    }
    let side = match body.width {
        0..=99 => 0,
        wide => (wide / 3).clamp(36, 54),
    };
    let left = body.width - side - if side > 0 { 2 } else { 0 };
    ui.page(
        "workouts",
        Rect::new(body.x, body.y, left, body.height),
        p.bg,
        |ui, w| {
            let y = session(app, ui, w, &view, &date);
            if side == 0 {
                rest(app, ui, y, w, &view, &date)
            } else {
                y
            }
        },
    );
    if side > 0 {
        ui.page(
            "workouts-side",
            Rect::new(body.right() - side, body.y, side, body.height),
            p.bg,
            |ui, w| rest(app, ui, 0, w, &view, &date),
        );
    }
}

fn session(app: &mut App, ui: &mut Ui, w: u16, view: &Value, date: &str) -> u16 {
    let p = ui.p;
    let exercises = list(&view["session"]["exercises"]);
    let future = date > today().as_str();
    if exercises.is_empty() {
        ui.card(Rect::new(0, 0, w, 8));
        ui.center(
            0,
            2,
            w,
            &if future {
                t!("Nothing planned yet")
            } else {
                t!("No workout yet")
            },
            bold(p.text),
        );
        ui.center(
            0,
            3,
            w,
            &t!("Add exercises, or start from a plan"),
            fg(p.muted),
        );
        let (a, b) = (t!("Add exercise"), t!("Plans"));
        let wide = width(&a) + width(&b) + 9;
        let used = ui.button((w - wide) / 2, 5, &a, Kind::Primary, add);
        ui.button((w - wide) / 2 + used + 1, 5, &b, Kind::Soft, plans);
        return 9;
    }
    let sets: Vec<Value> = exercises
        .iter()
        .flat_map(|exercise| list(&exercise["sets"]))
        .filter(|set| set["done"] == true)
        .collect();
    let reps: f64 = sets.iter().filter_map(|set| set["reps"].as_f64()).sum();
    let volume: f64 = sets
        .iter()
        .map(|set| set["reps"].as_f64().unwrap_or(0.0) * set["weightKg"].as_f64().unwrap_or(0.0))
        .sum();
    let burn = view["session"]["calories"].as_f64();
    ui.card(Rect::new(0, 0, w, 6));
    let mut all = vec![
        (sets.len().to_string(), t!("Sets"), false),
        (exercises.len().to_string(), t!("Exercises"), false),
        (short(reps, 0), t!("Reps"), false),
    ];
    if w >= 60 && volume > 0.0 {
        all.push((
            format!(
                "{} {}",
                crate::format::thousands(app.units.weight_value(volume)),
                app.units.weight_unit()
            ),
            t!("Lifted"),
            false,
        ));
    }
    all.push((
        burn.map_or("–".into(), |kcal| app.units.kcal(kcal)),
        t!("Burn"),
        true,
    ));
    figures(ui, 2, 1, w - 4, &all);
    let label = if app.workouts.burning {
        format!("{} {}", ui.spinner(), t!("Estimating"))
    } else {
        t!("Estimate the burn")
    };
    let wide = width(&label) + 4;
    ui.button((w - wide) / 2, 4, &label, Kind::Plain, burn_estimate);
    let mut y = 7;
    for exercise in &exercises {
        y += card(app, ui, y, w, exercise) + 1;
    }
    let label = t!("Add exercise");
    let used = ui.button(1, y, &label, Kind::Primary, add);
    ui.button(2 + used, y, &t!("Plans"), Kind::Soft, plans);
    y + 2
}

fn set_text(app: &App, set: &Value) -> (String, String, String) {
    let weight = set["weightKg"].as_f64().map_or("–".into(), |kg| {
        if kg > 0.0 {
            short(app.units.weight_value(kg), 1)
        } else {
            "–".into()
        }
    });
    let reps = set["reps"]
        .as_f64()
        .map_or("–".into(), |reps| short(reps, 0));
    (
        weight,
        reps,
        set["effort"]
            .as_f64()
            .map_or("–".into(), |effort| short(effort, 1)),
    )
}

fn card(app: &mut App, ui: &mut Ui, y: u16, w: u16, exercise: &Value) -> u16 {
    let p = ui.p;
    let id = exercise["id"].as_str().unwrap_or("").to_string();
    let name = exercise["name"].as_str().unwrap_or("").to_string();
    let sets = list(&exercise["sets"]);
    let cardio = exercise["cardio"] == true || (sets.is_empty() && exercise["minutes"].is_number());
    let note = exercise["note"].as_str().filter(|note| !note.is_empty());
    let table = if sets.is_empty() {
        0
    } else {
        sets.len() as u16 + 1
    };
    let h =
        4 + table + if table > 0 { 1 } else { 0 } + u16::from(note.is_some()) + u16::from(cardio);
    ui.card(Rect::new(0, y, w, h));
    let thing = Thing::Exercise {
        id: id.clone(),
        name: name.clone(),
    };
    let catalog = exercise["catalogId"].as_str().unwrap_or("").to_string();
    let place = Rect::new(1, y + 1, w - 2, 2);
    let chosen = ui.item_of(place, Some(thing), move |app| {
        if !catalog.is_empty() {
            details(app, &catalog);
        }
    });
    ui.choose(place, chosen);
    let bg = if chosen && !p.flat { p.card2 } else { p.card };
    ui.text(3, y + 1, w - 20, &name, bold(p.text).bg(bg));
    let muscles = words(&exercise["muscles"]);
    let about: Vec<String> = [muscles, words(&exercise["equipment"])]
        .into_iter()
        .filter(|text| !text.is_empty())
        .collect();
    let about = if about.is_empty() {
        exercise["category"].as_str().unwrap_or("").to_string()
    } else {
        about.join(" · ")
    };
    let mark = if exercise["waiting"] == true {
        t!("waiting for the phone")
    } else {
        String::new()
    };
    ui.text(3, y + 2, w - 26, &about, fg(p.muted).bg(bg));
    let side = match (exercise["minutes"].as_f64(), exercise["calories"].as_f64()) {
        (Some(minutes), _) => duration(minutes),
        (_, Some(kcal)) => app.units.kcal(kcal),
        _ if !sets.is_empty() => t!(
            "{} of {} done",
            sets.iter().filter(|set| set["done"] == true).count(),
            sets.len()
        ),
        _ => String::new(),
    };
    ui.right(w - 3, y + 1, 16, &side, bold(p.accent).bg(bg));
    ui.right(w - 3, y + 2, 22, &mark, fg(p.orange).bg(bg));
    let mut at = y + 3;
    if let Some(note) = note {
        ui.text(3, at, w - 6, &t!("“{note}”"), fg(p.muted));
        at += 1;
    }
    if cardio {
        let timer = &exercise["timer"];
        let running = timer["running"] == true;
        let mut x = 3;
        if running {
            app.live = true;
            let seconds = timer["seconds"].as_f64().unwrap_or(0.0) as i64;
            x += ui.text(
                x,
                at,
                12,
                &format!("{}:{:02}", seconds / 60, seconds % 60),
                bold(p.indigo),
            ) + 2;
        }
        let (mine, state) = (id.clone(), if running { "save" } else { "start" });
        x += ui.button(
            x,
            at,
            &if running {
                t!("Stop")
            } else {
                t!("Start timer")
            },
            Kind::Soft,
            move |app| change(app, "workout_timer", json!({ "id": mine, "state": state })),
        ) + 1;
        let (mine, minutes) = (id.clone(), exercise["minutes"].as_f64());
        ui.button(x, at, &t!("Minutes"), Kind::Plain, move |app| {
            time(app, &mine, minutes)
        });
        at += 1;
    }
    if sets.is_empty() {
        return h;
    }
    // Columns: number, weight, reps, effort, done.
    let each = ((w - 24) / 3).min(16);
    let xs = [3, 11, 11 + each, 11 + each * 2, 11 + each * 3];
    at += 1;
    for (x, label) in xs[1..4].iter().zip([
        app.units.weight_unit().to_string(),
        t!("Reps"),
        t!("Effort"),
    ]) {
        ui.text(*x, at, each, &label, fg(p.muted));
    }
    for (i, set) in sets.iter().enumerate() {
        let y = at + 1 + i as u16;
        let done = set["done"] == true;
        let (weight, reps, effort) = set_text(app, set);
        let place = Rect::new(1, y, w - 2, 1);
        let set_id = set["id"].as_str().unwrap_or("").to_string();
        let thing = Thing::Set {
            exercise: id.clone(),
            id: set_id,
        };
        let (mine, set) = (id.clone(), set.clone());
        let chosen = ui.item_of(place, Some(thing), move |app| edit_set(app, &mine, &set));
        ui.choose(place, chosen);
        let bg = if chosen && !p.flat { p.card2 } else { p.card };
        ui.text(xs[0], y, 7, &t!("Set {}", i + 1), fg(p.muted).bg(bg));
        for (x, value) in xs[1..4].iter().zip([weight, reps, effort]) {
            let style = if value == "–" {
                fg(p.faint)
            } else if done {
                bold(p.text)
            } else {
                fg(p.muted)
            };
            ui.text(*x, y, each, &value, style.bg(bg));
        }
        ui.text(
            xs[4],
            y,
            8,
            &if done { t!("✓ done") } else { t!("○") },
            if done { bold(p.green) } else { fg(p.faint) }.bg(bg),
        );
    }
    h
}

fn rest(app: &mut App, ui: &mut Ui, y: u16, w: u16, view: &Value, date: &str) -> u16 {
    let mut y = y;
    let stats = &view["stats"];
    let figure = |key: &str| stats[key].as_f64();
    let mut all = vec![];
    if let Some(count) = figure("thisWeek") {
        all.push((
            figure("goalPerWeek").map_or_else(
                || short(count, 0),
                |goal| t!("{} of {}", short(count, 0), short(goal, 0)),
            ),
            t!("This week"),
            true,
        ));
    } else if let Some(count) = figure("sessions") {
        all.push((short(count, 0), t!("This week"), true));
    }
    if let Some(count) = figure("last28Days") {
        all.push((short(count, 0), t!("28 days"), false));
    }
    if let Some(kcal) = figure("calories28Days").or(figure("calories")) {
        all.push((
            app.units.energy(kcal),
            t!("{} burned", app.units.energy_unit()),
            false,
        ));
    }
    if !all.is_empty() {
        ui.card(Rect::new(0, y, w, 4));
        figures(ui, 2, y + 1, w - 4, &all);
        y += 5;
    }
    let ahead = list(&view["plans"]);
    if !ahead.is_empty() {
        y = days(ui, y, w, &t!("Planned"), &ahead, date, 4, |_| String::new());
    }
    let history = list(&view["history"]);
    if !history.is_empty() {
        let units = app.units.clone();
        y = days(ui, y, w, &t!("Done before"), &history, date, 8, |day| {
            let mut parts = vec![];
            if let Some(minutes) = day["minutes"].as_f64().filter(|minutes| *minutes > 0.0) {
                parts.push(duration(minutes));
            }
            if let Some(kcal) = day["calories"].as_f64() {
                parts.push(units.kcal(kcal));
            }
            if let (true, Some(sets)) = (parts.is_empty(), day["sets"].as_f64()) {
                parts.push(t!("{} sets", short(sets, 0)));
            }
            parts.last().cloned().unwrap_or_default()
        });
    }
    y
}

#[allow(clippy::too_many_arguments)]
fn days(
    ui: &mut Ui,
    y: u16,
    w: u16,
    title: &str,
    all: &[Value],
    date: &str,
    most: usize,
    side: impl Fn(&Value) -> String,
) -> u16 {
    let p = ui.p;
    let all = &all[..all.len().min(most)];
    let h = all.len() as u16 * 3 + 3;
    ui.card(Rect::new(0, y, w, h));
    ui.text(3, y + 1, w, title, bold(p.text));
    for (i, one) in all.iter().enumerate() {
        let y = y + 3 + i as u16 * 3;
        let at = one["date"].as_str().unwrap_or("").to_string();
        let names = if one["names"].is_array() {
            words(&one["names"])
        } else {
            words(&one["exercises"])
        };
        let place = Rect::new(1, y, w - 2, 2);
        let to = at.clone();
        let chosen = ui.item(place, move |app| app.set_date(to.clone()));
        ui.choose(place, chosen);
        let bg = if chosen && !p.flat { p.card2 } else { p.card };
        ui.text(
            3,
            y,
            w - 18,
            &day_name(&at),
            bold(if at == date { p.accent } else { p.text }).bg(bg),
        );
        ui.right(w - 3, y, 14, &side(one), fg(p.muted).bg(bg));
        ui.text(3, y + 1, w - 6, &names, fg(p.muted).bg(bg));
    }
    y + h + 1
}

pub fn add(app: &mut App) {
    app.scroll.remove("exercises");
    app.open(Exercises {
        input: Input::default(),
        muscle: 0,
        equipment: 0,
        at: 0,
        shown: vec![],
    });
}

fn add_one(app: &mut App, exercise: &Value) {
    let (id, name, date) = (
        exercise["id"].clone(),
        exercise["name"].as_str().unwrap_or("").to_string(),
        app.date(),
    );
    if !is_phone(app) {
        return app.act(
            "workout_add",
            json!({ "date": date, "catalogId": id, "name": name }),
            move |app, _| app.say_undo(t!("Added {name}")),
        );
    }
    // The phone takes a finished exercise, not an empty one.
    let unit = app.units.weight_unit();
    let fields = vec![
        amount("sets", t!("Sets"), "", Some(3.0)),
        amount("reps", t!("Reps"), "", Some(10.0)),
        amount("weight", t!("Weight"), unit, None),
    ];
    app.open(Form::new(name.clone(), t!("Log"), fields, move |_, values| {
        let count = values["sets"].as_f64().unwrap_or(1.0).clamp(1.0, 20.0) as usize;
        let set = json!({ "reps": values["reps"], "weight": values["weight"], "weight_unit": unit });
        let shown = name.clone();
        Then::Run {
            call: true,
            name: "log_workout".into(),
            args: json!({ "date": date, "exercises": [{ "name": name, "catalog_id": id, "sets": vec![set; count] }] }),
            after: Box::new(move |app, _| app.say(t!("Logged {shown}"))),
        }
    }));
}

fn time(app: &mut App, id: &str, minutes: Option<f64>) {
    let id = id.to_string();
    app.open(Form::new(
        t!("How long?"),
        t!("Save"),
        vec![amount("minutes", t!("Time"), "min", minutes)],
        move |_, values| Then::Run {
            call: false,
            name: "workout_edit".into(),
            args: json!({ "id": id, "minutes": values["minutes"] }),
            after: Box::new(|_, _| {}),
        },
    ));
}

fn edit_set(app: &mut App, exercise: &str, set: &Value) {
    let (exercise, id) = (exercise.to_string(), set["id"].clone());
    if !id.is_string() {
        return app.say(t!("Sets can be changed in Fud AI on your phone"));
    }
    let units = app.units.clone();
    let fields = vec![
        amount(
            "weight",
            t!("Weight"),
            units.weight_unit(),
            set["weightKg"].as_f64().map(|kg| units.weight_value(kg)),
        ),
        amount("reps", t!("Reps"), "", set["reps"].as_f64()),
        amount("effort", t!("Effort"), "RPE", set["effort"].as_f64())
            .note(t!("How hard it was, on the scale chosen in Settings")),
        crate::sheets::form::toggle("done", t!("Done"), set["done"] == true),
    ];
    app.open(Form::new(t!("Set"), t!("Save"), fields, move |_, values| Then::Run {
        call: false,
        name: "workout_set".into(),
        args: json!({ "exercise_id": exercise, "set_id": id, "weightKg": values["weight"].as_f64().map(|weight| units.kg_from(weight)),
            "reps": values["reps"], "effort": values["effort"], "done": values["done"] }),
        after: Box::new(|_, _| {}),
    }));
}

fn plans(app: &mut App) {
    let date = app.date();
    let view = app.view("workouts", json!({ "date": date }));
    let mut items = vec![];
    for plan in list(&view["routines"]) {
        let (id, name, to) = (
            plan["id"].clone(),
            plan["name"].as_str().unwrap_or("").to_string(),
            date.clone(),
        );
        let sub = list(&plan["exercises"])
            .iter()
            .filter_map(|one| one["name"].as_str().map(str::to_string))
            .collect::<Vec<_>>()
            .join(", ");
        let shown = name.clone();
        let act = move |app: &mut App| {
            let shown = shown.clone();
            app.act(
                "workout_plan",
                json!({ "id": id, "date": to }),
                move |app, _| app.say_undo(t!("Added {shown}")),
            );
        };
        items.push(Pick::new(name, act).sub(sub).sign("▤"));
    }
    if !list(&view["session"]["exercises"]).is_empty() {
        let from = date.clone();
        items.push(
            Pick::new(t!("Save this day as a plan"), move |app| {
                let from = from.clone();
                let field = text("name", t!("Name"), "").hint(t!("Such as Push day"));
                app.open(Form::new(
                    t!("Save as a plan"),
                    t!("Save"),
                    vec![field],
                    move |_, values| Then::Run {
                        call: false,
                        name: "workout_plan".into(),
                        args: json!({ "name": values["name"], "date": from }),
                        after: Box::new(|app, _| app.say_undo(t!("The plan was saved"))),
                    },
                ));
            })
            .sign("+"),
        );
        items.push(Pick::new(t!("Copy this day to another"), copy_day).sign("⧉"));
    }
    for day in list(&view["history"])
        .into_iter()
        .filter(|day| day["date"] != date.as_str())
        .take(8)
    {
        let (from, to) = (day["date"].as_str().unwrap_or("").to_string(), date.clone());
        let names = if day["names"].is_array() {
            words(&day["names"])
        } else {
            words(&day["exercises"])
        };
        items.push(
            Pick::new(t!("Repeat {}", short_day(&from)), move |app| {
                app.act(
                    "workout_copy_day",
                    json!({ "from": from, "to": to }),
                    |app, _| app.say_undo(t!("Copied the workout")),
                );
            })
            .sub(names)
            .sign("↻"),
        );
    }
    if items.is_empty() {
        return app.say(t!(
            "No plans yet. Add exercises, then save the day as a plan"
        ));
    }
    app.open(Picker::new(t!("Plans"), items, 0));
}

fn copy_day(app: &mut App) {
    let from = app.date();
    let days = (0..=14)
        .map(|by| shift(&today(), by))
        .filter(|day| *day != from)
        .map(|day| (day.as_str().into(), day_name(&day)))
        .collect();
    app.open(Form::new(
        t!("Copy this workout"),
        t!("Copy"),
        vec![choice("to", t!("To"), days, &Value::Null)],
        move |_, values| {
            let place = day_name(values["to"].as_str().unwrap_or(""));
            Then::Run {
                call: false,
                name: "workout_copy_day".into(),
                args: json!({ "from": from, "to": values["to"] }),
                after: Box::new(move |app, _| app.say_undo(t!("Copied to {place}"))),
            }
        },
    ));
}

fn burn_estimate(app: &mut App) {
    let date = app.date();
    let view = app.view("workouts", json!({ "date": date }));
    let exercises = list(&view["session"]["exercises"]);
    if exercises.is_empty() || app.workouts.burning {
        return;
    }
    app.workouts.burning = true;
    app.waiting += 1;
    let (ai, diary) = (app.ai.clone(), app.diary.clone());
    let session = json!({ "exercises": exercises.clone() });
    let work = async move {
        let settings = diary.call("get_settings", json!({})).await;
        ai.estimate_workout(session, settings["profile"].clone())
            .await
    };
    app.spawn(work, move |app, answer| {
        app.workouts.burning = false;
        app.waiting = app.waiting.saturating_sub(1);
        let Some(total) = answer["calories"].as_f64().filter(|_| answer["ok"] != false) else { return app.bad(problem(&answer)) };
        let shown = app.units.kcal(total);
        let why = answer["explanation"].as_str().unwrap_or("").to_string();
        // Each exercise keeps its part, so the day adds up to the estimate.
        let parts = list(&answer["exercises"]);
        let known: Vec<Option<f64>> = exercises
            .iter()
            .map(|exercise| parts.iter().find(|part| part["name"].as_str().zip(exercise["name"].as_str()).is_some_and(|(a, b)| a.eq_ignore_ascii_case(b))).and_then(|part| part["calories"].as_f64()))
            .collect();
        let even = total / exercises.len().max(1) as f64;
        let all = known.iter().all(Option::is_some);
        let changes: Vec<Value> = exercises.iter().zip(known).map(|(exercise, part)| json!({ "id": exercise["id"], "calories": part.filter(|_| all).unwrap_or(even).round() })).collect();
        let text = t!("About {shown}. {why}");
        app.open(Burn { text, changes });
    });
}

struct Burn {
    text: String,
    changes: Vec<Value>,
}

impl Modal for Burn {
    fn draw(&mut self, _app: &mut App, ui: &mut Ui, area: Rect) {
        let w = 62.min(area.width - 2);
        let rows = crate::text::wrap(&self.text, w - 6).len() as u16;
        let inside = ui.sheet(area, w, rows + 7, &t!("Calories burned"), "");
        ui.wrap(
            inside.x + 1,
            inside.y,
            inside.width - 2,
            &self.text,
            fg(ui.p.text),
        );
        let changes = self.changes.clone();
        crate::app::buttons(
            ui,
            inside.right(),
            inside.bottom() - 1,
            vec![
                (
                    t!("Save"),
                    Kind::Primary,
                    Box::new(move |app| {
                        app.close();
                        for one in &changes {
                            change(app, "workout_edit", one.clone());
                        }
                        app.say(t!("The burn was saved"));
                    }),
                ),
                (t!("Close"), Kind::Soft, Box::new(App::close)),
            ],
        );
    }
}

pub fn key(app: &mut App, key: KeyEvent) -> bool {
    if key.modifiers.contains(KeyModifiers::CONTROL) {
        return false;
    }
    let date = app.date();
    match key.code {
        KeyCode::Char('a' | '+') => add(app),
        KeyCode::Char('p') => plans(app),
        KeyCode::Char('b') => burn_estimate(app),
        KeyCode::Char('t') => app.set_date(today()),
        KeyCode::Char('[') => app.set_date(shift(&date, -1)),
        KeyCode::Char(']') => app.set_date(shift(&date, 1)),
        KeyCode::Left | KeyCode::Char('h') => {
            if !app.walk(-1, 0) {
                app.set_date(shift(&date, -1));
            }
        }
        KeyCode::Right | KeyCode::Char('l') => {
            if !app.walk(1, 0) {
                app.set_date(shift(&date, 1));
            }
        }
        _ => {
            let Some(thing) = app.chosen().and_then(|hit| hit.thing.clone()) else {
                return false;
            };
            return on_thing(app, &thing, key.code);
        }
    }
    true
}

fn on_thing(app: &mut App, thing: &Thing, key: KeyCode) -> bool {
    match (thing, key) {
        (Thing::Exercise { id, .. } | Thing::Set { exercise: id, .. }, KeyCode::Char('s')) => {
            change(app, "workout_set", json!({ "exercise_id": id }))
        }
        (Thing::Exercise { id, name }, KeyCode::Char('d' | 'x') | KeyCode::Delete) => {
            let name = name.clone();
            if is_phone(app) {
                logs::delete_entry(app, "workout_exercise", id, &name);
            } else {
                app.act("workout_remove", json!({ "id": id }), move |app, _| {
                    app.say_undo(t!("Removed {name}"))
                });
            }
        }
        (Thing::Exercise { id, .. }, KeyCode::Char('n')) => {
            let id = id.clone();
            app.open(Form::new(
                t!("Note"),
                t!("Save"),
                vec![text("note", t!("Note"), "")],
                move |_, values| Then::Run {
                    call: false,
                    name: "workout_note".into(),
                    args: json!({ "id": id, "note": values["note"] }),
                    after: Box::new(|_, _| {}),
                },
            ));
        }
        (Thing::Exercise { id, .. }, KeyCode::Char('K' | 'J')) => {
            let date = app.date();
            let view = app.view("workouts", json!({ "date": date }));
            let at = list(&view["session"]["exercises"])
                .iter()
                .position(|one| one["id"] == id.as_str())
                .unwrap_or(0);
            let to = if key == KeyCode::Char('K') {
                at.saturating_sub(1)
            } else {
                at + 1
            };
            change(app, "workout_move", json!({ "id": id, "to": to }));
        }
        (Thing::Set { exercise, id }, KeyCode::Char('d' | 'x') | KeyCode::Delete) => {
            app.act(
                "workout_set",
                json!({ "exercise_id": exercise, "set_id": id, "remove": true }),
                |app, _| app.say_undo(t!("Removed the set")),
            );
        }
        (Thing::Set { exercise, id }, KeyCode::Char(' ')) => {
            let date = app.date();
            let view = app.view("workouts", json!({ "date": date }));
            let all = list(&view["session"]["exercises"]);
            let sets = all
                .iter()
                .find(|one| one["id"] == exercise.as_str())
                .map(|one| list(&one["sets"]))
                .unwrap_or_default();
            let done = sets
                .iter()
                .find(|set| set["id"] == id.as_str())
                .is_some_and(|set| set["done"] == true);
            change(
                app,
                "workout_set",
                json!({ "exercise_id": exercise, "set_id": id, "done": !done }),
            );
        }
        _ => return false,
    }
    true
}

const MUSCLES: [&str; 16] = [
    "",
    "chest",
    "lats",
    "middle back",
    "lower back",
    "shoulders",
    "biceps",
    "triceps",
    "forearms",
    "abdominals",
    "quadriceps",
    "hamstrings",
    "glutes",
    "calves",
    "traps",
    "adductors",
];
const EQUIPMENT: [&str; 10] = [
    "",
    "barbell",
    "dumbbell",
    "machine",
    "cable",
    "body only",
    "kettlebells",
    "bands",
    "medicine ball",
    "exercise ball",
];

/// The library: found by name, narrowed by muscle and equipment.
struct Exercises {
    input: Input,
    muscle: usize,
    equipment: usize,
    at: usize,
    shown: Vec<Value>,
}

fn title_case(text: &str) -> String {
    let mut letters = text.chars();
    letters.next().map_or(String::new(), |first| {
        first.to_uppercase().chain(letters).collect()
    })
}

impl Modal for Exercises {
    fn typing(&self) -> bool {
        true
    }

    fn paste(&mut self, _app: &mut App, text: &str) -> bool {
        self.input.insert(text);
        true
    }

    fn key(&mut self, app: &mut App, key: KeyEvent) -> Flow {
        let count = self.shown.len().max(1);
        let ctrl = key.modifiers.contains(KeyModifiers::CONTROL);
        match key.code {
            KeyCode::Down => self.at = (self.at + 1) % count,
            KeyCode::Up => self.at = (self.at + count - 1) % count,
            KeyCode::PageDown => self.at = (self.at + 10).min(count - 1),
            KeyCode::PageUp => self.at = self.at.saturating_sub(10),
            KeyCode::Tab => (self.muscle, self.at) = ((self.muscle + 1) % MUSCLES.len(), 0),
            KeyCode::BackTab => {
                (self.muscle, self.at) = ((self.muscle + MUSCLES.len() - 1) % MUSCLES.len(), 0)
            }
            KeyCode::Char('e') if ctrl => {
                (self.equipment, self.at) = ((self.equipment + 1) % EQUIPMENT.len(), 0)
            }
            KeyCode::Char('o') if ctrl => {
                if let Some(id) = self.shown.get(self.at).and_then(|one| one["id"].as_str()) {
                    details(app, id);
                }
            }
            KeyCode::Char('n') if ctrl => {
                let name = self.input.text.trim().to_string();
                app.spawn(async {}, move |app, ()| own(app, &name));
                return Flow::Close;
            }
            KeyCode::Enter => {
                let Some(one) = self.shown.get(self.at).cloned() else {
                    return Flow::Keep;
                };
                app.spawn(async {}, move |app, ()| add_one(app, &one));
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
        let args = json!({ "query": self.input.text.trim(), "muscle": MUSCLES[self.muscle], "equipment": EQUIPMENT[self.equipment], "limit": 60, "offset": 0 });
        let view = app.view("exercises", args);
        if !view.is_null() {
            self.shown = list(&view["items"]);
        }
        self.at = self.at.min(self.shown.len().saturating_sub(1));
        let side = view["total"]
            .as_f64()
            .map_or(String::new(), |total| t!("{} exercises", short(total, 0)));
        let inside = ui.sheet(area, 112, area.height.min(38), &t!("Add exercise"), &side);
        ui.put(inside.x + 1, inside.y, "⌕", bold(p.accent));
        ui.field(
            inside.x + 3,
            inside.y,
            inside.width - 5,
            &self.input,
            &t!("Find an exercise"),
            true,
            false,
            bold(p.text),
        );
        let mut x = inside.x + 1;
        for (label, value, muscle) in [
            (t!("Muscle"), MUSCLES[self.muscle], true),
            (t!("Equipment"), EQUIPMENT[self.equipment], false),
        ] {
            let value = if value.is_empty() {
                t!("any")
            } else {
                value.to_string()
            };
            let wide = width(&label) + width(&value) + 5;
            ui.spans(
                x,
                inside.y + 2,
                wide,
                &[
                    (&label, fg(p.muted)),
                    (" ‹ ", bold(p.accent)),
                    (&value, bold(p.text)),
                    (" ›", bold(p.accent)),
                ],
            );
            ui.click(Rect::new(x, inside.y + 2, wide, 1), move |app| {
                app.with::<Exercises>(|sheet, _| {
                    if muscle {
                        sheet.muscle = (sheet.muscle + 1) % MUSCLES.len()
                    } else {
                        sheet.equipment = (sheet.equipment + 1) % EQUIPMENT.len()
                    }
                    sheet.at = 0;
                    Flow::Keep
                });
            });
            x += wide + 3;
        }
        ui.sel = Some(self.at);
        if let Some(slot) = app.sheets.last_mut() {
            slot.sel = self.at;
        }
        let about = if inside.width >= 90 { 44 } else { 0 };
        let body = Rect::new(
            inside.x,
            inside.y + 4,
            inside.width - about,
            inside.height.saturating_sub(6),
        );
        let shown = &self.shown;
        ui.page("exercises", body, p.card, |ui, w| {
            if shown.is_empty() {
                let text = view["note"].as_str().map_or_else(
                    || {
                        if view.is_null() {
                            t!("Looking")
                        } else {
                            t!("Nothing found. Ctrl+N adds your own")
                        }
                    },
                    str::to_string,
                );
                ui.wrap(2, 0, w - 4, &text, fg(p.muted));
                return 2;
            }
            for (i, one) in shown.iter().enumerate() {
                let y = i as u16;
                let mine = one.clone();
                let chosen = ui.item(Rect::new(0, y, w - 1, 1), move |app| {
                    app.close();
                    add_one(app, &mine);
                });
                ui.choose(Rect::new(0, y, w - 1, 1), chosen);
                let bg = if chosen && !p.flat { p.card2 } else { p.card };
                let used = ui.right(
                    w - 3,
                    y,
                    w / 3,
                    &title_case(&words(&one["muscles"])),
                    fg(p.muted).bg(bg),
                );
                ui.text(
                    2,
                    y,
                    w - used - 7,
                    one["name"].as_str().unwrap_or(""),
                    bold(p.text).bg(bg),
                );
            }
            shown.len() as u16
        });
        if about > 0 {
            for y in body.y..body.bottom() {
                ui.put(body.right(), y, "│", fg(p.line));
            }
            if let Some(id) = shown.get(self.at).and_then(|one| one["id"].as_str()) {
                let view = app.view("exercise", json!({ "id": id }));
                let units = app.units.clone();
                about_exercise(
                    ui,
                    Rect::new(body.right() + 3, body.y, about - 4, body.height),
                    &view,
                    &units,
                );
            }
        }
        let hints: Vec<(String, String)> = [
            ("Enter", t!("add")),
            ("Tab", t!("muscle")),
            ("Ctrl+E", t!("equipment")),
            ("Ctrl+O", t!("details")),
            ("Ctrl+N", t!("your own")),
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

fn about_exercise(ui: &mut Ui, area: Rect, view: &Value, units: &crate::format::Units) {
    let p = ui.p;
    let mut y = area.y;
    let end = area.bottom();
    if view["ok"] == false || !view["name"].is_string() {
        return;
    }
    y += ui.wrap(
        area.x,
        y,
        area.width,
        view["name"].as_str().unwrap_or(""),
        bold(p.text),
    );
    let facts = [
        (t!("Muscles"), words(&view["muscles"])),
        (t!("Also"), words(&view["secondaryMuscles"])),
        (t!("Equipment"), words(&view["equipment"])),
        (t!("Level"), words(&view["level"])),
    ];
    for (label, value) in facts.iter().filter(|fact| !fact.1.is_empty()) {
        if y < end {
            ui.spans(
                area.x,
                y,
                area.width,
                &[(&format!("{label}  "), fg(p.muted)), (value, fg(p.text))],
            );
            y += 1;
        }
    }
    let best = if view["personalBest"].is_object() {
        &view["personalBest"]
    } else {
        &view["best"]
    };
    let kg = best["weightKg"].as_f64();
    if let Some(text) = match (kg, best["reps"].as_f64()) {
        (Some(kg), Some(reps)) => Some(t!("{} × {}", units.weight(kg), short(reps, 0))),
        (Some(kg), None) => Some(units.weight(kg)),
        (None, Some(reps)) => Some(t!("{} reps", short(reps, 0))),
        _ => None,
    } {
        ui.spans(
            area.x,
            y,
            area.width,
            &[(&t!("Your best  "), fg(p.muted)), (&text, bold(p.accent))],
        );
        y += 1;
    }
    y += 1;
    for (i, step) in list(&view["instructions"])
        .iter()
        .filter_map(Value::as_str)
        .enumerate()
    {
        for (n, line) in crate::text::wrap(step, area.width - 3).iter().enumerate() {
            if y >= end {
                return;
            }
            if n == 0 {
                ui.text(area.x, y, 3, &(i + 1).to_string(), bold(p.accent));
            }
            ui.text(area.x + 3, y, area.width - 3, line, fg(p.muted));
            y += 1;
        }
    }
}

fn own(app: &mut App, name: &str) {
    let muscles = MUSCLES[1..]
        .iter()
        .map(|muscle| ((*muscle).into(), title_case(muscle)))
        .collect();
    let kinds = ["Strength", "Cardio", "Stretching"]
        .iter()
        .map(|kind| ((*kind).into(), (*kind).to_string()))
        .collect();
    let date = app.date();
    let fields = vec![
        text("name", t!("Name"), name),
        choice("category", t!("Kind"), kinds, &"Strength".into()),
        choice("muscle", t!("Muscle"), muscles, &"chest".into()),
        text("equipment", t!("Equipment"), ""),
    ];
    app.open(Form::new(t!("Your own exercise"), t!("Add"), fields, move |_, values| {
        let (date, name) = (date.clone(), values["name"].clone());
        Then::Run {
            call: false,
            name: "add_exercise".into(),
            args: json!({ "name": values["name"], "category": values["category"], "muscles": [values["muscle"]], "equipment": values["equipment"] }),
            after: Box::new(move |app, answer| app.act("workout_add", json!({ "date": date, "catalogId": answer["id"], "name": name }), |app, _| app.say_undo(t!("Added")))),
        }
    }));
}

struct Details {
    id: String,
}

fn details(app: &mut App, id: &str) {
    app.open(Details { id: id.into() });
}

impl Modal for Details {
    fn draw(&mut self, app: &mut App, ui: &mut Ui, area: Rect) {
        let p = ui.p;
        let view = app.view("exercise", json!({ "id": self.id }));
        let units = app.units.clone();
        let inside = ui.sheet(
            area,
            84,
            area.height.min(40),
            view["name"].as_str().unwrap_or(""),
            &t!("Esc closes"),
        );
        if view["ok"] == false {
            ui.wrap(
                inside.x + 1,
                inside.y,
                inside.width - 2,
                &problem(&view),
                fg(p.muted),
            );
            return;
        }
        ui.page("exercise", inside, p.card, |ui, w| {
            let mut y = 0;
            for (label, key) in [
                (t!("Muscles"), "muscles"),
                (t!("Also"), "secondaryMuscles"),
                (t!("Equipment"), "equipment"),
                (t!("Level"), "level"),
            ] {
                let value = words(&view[key]);
                if !value.is_empty() {
                    ui.text(1, y, 12, &label, fg(p.muted));
                    y += ui.wrap(13, y, w - 16, &title_case(&value), fg(p.text));
                }
            }
            let history = list(&view["history"]);
            if !history.is_empty() {
                y += 1;
                ui.text(1, y, w, &t!("Your sets"), bold(p.accent));
                y += 1;
                let best = |day: &Value| {
                    list(&day["sets"])
                        .iter()
                        .filter_map(|set| set["weightKg"].as_f64())
                        .fold(0.0, f64::max)
                };
                let points: Vec<(f64, f64)> = history
                    .iter()
                    .rev()
                    .enumerate()
                    .map(|(i, day)| (i as f64, units.weight_value(best(day))))
                    .filter(|point| point.1 > 0.0)
                    .collect();
                if points.len() > 2 {
                    let (low, high) = (
                        points.iter().map(|point| point.1).fold(f64::MAX, f64::min),
                        points.iter().map(|point| point.1).fold(f64::MIN, f64::max),
                    );
                    let x = (points[0].0, points[points.len() - 1].0);
                    let pad = ((high - low) * 0.15).max(1.0);
                    let labels = vec![
                        (
                            x.0,
                            short_day(history[history.len() - 1]["date"].as_str().unwrap_or("")),
                        ),
                        (x.1, short_day(history[0]["date"].as_str().unwrap_or(""))),
                    ];
                    let series = vec![crate::ui::Series {
                        points,
                        color: p.accent,
                        thick: true,
                        dashed: false,
                        fill: true,
                    }];
                    ui.chart(
                        Rect::new(1, y, w - 3, 8),
                        &crate::ui::Chart {
                            series,
                            x,
                            y: (low - pad, high + pad),
                            goal: None,
                            x_labels: labels,
                            y_format: &|value| short(value, 1),
                        },
                    );
                    y += 9;
                }
                for day in history.iter().take(6) {
                    let sets = list(&day["sets"]);
                    let sets = sets.iter().map(|set| {
                        let reps = set["reps"]
                            .as_f64()
                            .map_or("–".into(), |reps| short(reps, 0));
                        set["weightKg"].as_f64().map_or_else(
                            || reps.clone(),
                            |kg| format!("{}×{reps}", short(units.weight_value(kg), 1)),
                        )
                    });
                    ui.text(
                        1,
                        y,
                        12,
                        &short_day(day["date"].as_str().unwrap_or("")),
                        fg(p.muted),
                    );
                    ui.text(
                        13,
                        y,
                        w - 16,
                        &sets.collect::<Vec<_>>().join("   "),
                        fg(p.text),
                    );
                    y += 1;
                }
            }
            let steps = list(&view["instructions"]);
            if !steps.is_empty() {
                y += 1;
                ui.text(1, y, w, &t!("How to do it"), bold(p.accent));
                y += 1;
                for (i, step) in steps.iter().filter_map(Value::as_str).enumerate() {
                    ui.text(1, y, 3, &(i + 1).to_string(), bold(p.muted));
                    y += ui.wrap(4, y, w - 7, step, fg(p.text));
                }
            }
            y
        });
    }
}
