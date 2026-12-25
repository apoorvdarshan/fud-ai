//! The day: calories, macros, water, what was eaten, and the line to type the next food in.
use crossterm::event::{KeyCode, KeyEvent, KeyModifiers};
use fud_types::{Value, json, t};
use ratatui::layout::Rect;

use crate::{
    app::App,
    format::{
        day_name, duration, grams, hour, meal_name, seconds_since, shift, short, short_day, signed,
        thousands, today,
    },
    photo,
    screens::progress,
    sheets::{Help, commands, food, library, logs, nutrition},
    text::width,
    theme::{bold, fg, mix},
    ui::{Kind, Thing, Ui, gauge_rows},
};

pub fn draw(app: &mut App, ui: &mut Ui, area: Rect) {
    let date = app.date();
    let home = app.view("home", json!({ "date": date }));
    let input = Rect::new(area.x, area.bottom() - 3, area.width, 3);
    let top = Rect::new(area.x, area.y, area.width, area.height - 3);
    let body = head(app, ui, top, &home, &date);
    if home["ok"] == false {
        ui.wrap(
            body.x + 1,
            body.y + 1,
            body.width - 2,
            &crate::app::problem(&home),
            fg(ui.p.muted),
        );
    } else if !home.is_null() {
        let gap = 2;
        let (left, middle, right) = match body.width {
            0..=103 => (body.width, 0, 0),
            104..=171 => (
                body.width - 44.min(body.width / 3) - gap,
                44.min(body.width / 3),
                0,
            ),
            wide => (wide - 2 * 46 - 2 * gap, 46, 46),
        };
        ui.page(
            "home",
            Rect::new(body.x, body.y, left, body.height),
            ui.p.bg,
            |ui, w| {
                let y = summary(app, ui, w, &home, body.height);
                meals(app, ui, y + 1, w, &home, &date)
            },
        );
        if middle > 0 {
            ui.page(
                "home-side",
                Rect::new(body.x + left + gap, body.y, middle, body.height),
                ui.p.bg,
                |ui, w| side(app, ui, w, &home, right == 0),
            );
        }
        if right > 0 {
            ui.page(
                "home-nutrients",
                Rect::new(body.right() - right, body.y, right, body.height),
                ui.p.bg,
                |ui, w| nutrients(app, ui, 0, w, 14),
            );
        }
    }
    entry(app, ui, input);
}

/// The day's name and the week. Gives the room under them.
pub fn head(app: &mut App, ui: &mut Ui, area: Rect, view: &Value, date: &str) -> Rect {
    let p = ui.p;
    let roomy = area.height >= 26;
    let y = area.y + u16::from(roomy);
    let mut x = area.x + 1;
    for (sign, by) in [("‹", -1), ("›", 1)] {
        ui.click(Rect::new(x - 1, y, 3, 1), move |app| {
            let date = shift(&app.date(), by);
            app.set_date(date);
        });
        ui.put(x, y, sign, bold(p.accent));
        x += 2;
    }
    x += 1 + ui.text(x + 1, y, area.width / 2, &day_name(date), bold(p.text));
    ui.click(Rect::new(area.x + 6, y, x - area.x - 5, 1), logs::date);
    if date > today().as_str() {
        ui.text(x + 2, y, 12, &t!("planned"), fg(p.accent));
    }
    // Beside the screens' names there is no room for all of it.
    let state = app.view("state", json!({}));
    let (sign, open, note) = crate::app::diary_line(&state, &p);
    if app.narrow && !note.is_empty() {
        let line = format!("{open} · {note}");
        let room = area
            .right()
            .saturating_sub(x + if date > today().as_str() { 14 } else { 3 });
        let wide = ui.right(area.right() - 1, y, room, &line, fg(p.muted));
        ui.put((area.right() - 3).saturating_sub(wide), y, "●", fg(sign));
    } else if let Some(streak) = view["streak"].as_f64().filter(|streak| *streak >= 2.0) {
        ui.right(
            area.right() - 1,
            y,
            20,
            &t!("{} days in a row", short(streak, 0)),
            fg(p.muted),
        );
    }
    let mut y = y + 1 + u16::from(roomy);
    if let Some(week) = view["week"].as_array().filter(|week| week.len() == 7) {
        let each = (area.width / 7).min(12);
        let left = area.x + (area.width - each * 7) / 2;
        for (i, one) in week.iter().enumerate() {
            let at = one["date"].as_str().unwrap_or("").to_string();
            let (x, on, now) = (left + i as u16 * each, at == date, at == today());
            let day = one["day"].as_f64().map_or_else(
                || {
                    at.get(8..10)
                        .unwrap_or("")
                        .trim_start_matches('0')
                        .to_string()
                },
                |day| short(day, 0),
            );
            let name = one["weekday"].as_str().map_or_else(
                || crate::format::day(&at).format("%a").to_string(),
                str::to_string,
            );
            let name: String = name.chars().take(if each >= 8 { 3 } else { 1 }).collect();
            let middle = x + each / 2;
            ui.text(
                middle.saturating_sub(name.chars().count() as u16 / 2),
                y,
                each,
                &name,
                if on || now {
                    bold(p.accent)
                } else {
                    fg(p.muted)
                },
            );
            if on && !p.flat {
                ui.put(middle - 2, y + 1, "▐", fg(p.accent));
                ui.put(middle + 1, y + 1, "▌", fg(p.accent));
                ui.text(
                    middle - 1,
                    y + 1,
                    2,
                    &format!("{day:>2}"),
                    bold(p.on_accent).bg(p.accent),
                );
            } else {
                let style = if on {
                    bold(p.accent)
                } else if at > today() {
                    fg(p.faint)
                } else {
                    bold(p.text)
                };
                ui.text(middle - 1, y + 1, 2, &format!("{day:>2}"), style);
                if on {
                    ui.put(middle - 2, y + 1, "[", bold(p.accent));
                    ui.put(middle + 1, y + 1, "]", bold(p.accent));
                }
            }
            if one["logged"] == true || one["logged"].as_f64().is_some_and(|count| count > 0.0) {
                ui.put(
                    middle + 2,
                    y + 1,
                    "·",
                    bold(if on { p.accent } else { p.muted }),
                );
            }
            ui.click(Rect::new(x, y, each, 2), move |app| {
                app.set_date(at.clone())
            });
        }
        y += 2;
    }
    y += u16::from(roomy);
    Rect::new(area.x, y, area.width, area.bottom().saturating_sub(y))
}

fn digits_for(app: &App, ui: &mut Ui, eaten: f64) -> String {
    let shown = ui.anim.get("home-kcal", app.units.energy_value(eaten));
    thousands(shown)
}

fn summary(app: &mut App, ui: &mut Ui, w: u16, home: &Value, room: u16) -> u16 {
    let p = ui.p;
    let calories = &home["calories"];
    let eaten = calories["eaten"].as_f64().unwrap_or(0.0);
    let goal = calories["goal"].as_f64();
    let left = calories["left"].as_f64().or(goal.map(|goal| goal - eaten));
    let part = ui.anim.get(
        "home-part",
        goal.filter(|goal| *goal > 0.0)
            .map_or(0.0, |goal| eaten / goal),
    );
    let water = Some(&home["water"]).filter(|water| water.is_object());
    let over = left.is_some_and(|left| left < 0.0);
    let left_text = match left {
        Some(left) if over => t!("{} over", app.units.energy(-left)),
        Some(left) => t!("{} left", app.units.energy(left)),
        None => String::new(),
    };
    let digits = digits_for(app, ui, eaten);
    let beside = w >= 92;
    let gauge = if beside {
        (w * 45 / 100).clamp(40, 56)
    } else {
        44.min(w.saturating_sub(30))
    } / 4
        * 4;
    let rows = gauge_rows(gauge);
    let block = if beside { rows + 2 } else { rows + 3 };
    let h = if beside {
        block + 2
    } else {
        block + 8 + if water.is_some() { 3 } else { 0 }
    };
    // The first meal should be in sight as well.
    if w < 66 || h + 4 > room {
        // Compact: digits beside the macros.
        let h = 9 + if water.is_some() { 1 } else { 0 };
        ui.card(Rect::new(0, 0, w, h));
        let place = Rect::new(1, 1, w - 2, 3);
        let chosen = ui.item(place, nutrition::open);
        ui.choose(Rect::new(1, 1, 1, 3), chosen && p.flat);
        let wide = ui.digits(3, 1, &digits, false, if over { p.orange } else { p.accent });
        let x = wide + 6;
        ui.text(
            x,
            1,
            w - x - 2,
            &t!(
                "Goal {}",
                goal.map_or("–".into(), |goal| app.units.kcal(goal))
            ),
            fg(p.muted),
        );
        ui.text(
            x,
            2,
            w - x - 2,
            &left_text,
            bold(if chosen { p.accent } else { p.text }),
        );
        ui.text(x, 3, w - x - 2, &balance(app, calories), fg(p.muted));
        ui.slant(
            3,
            5,
            w - 6,
            part,
            if over { p.orange } else { p.accent },
            p.card,
        );
        let each = (w - 5) / 4;
        for (i, key) in ["protein", "carbs", "fat", "fiber"].iter().enumerate() {
            let x = 3 + i as u16 * each;
            let one = &home["macros"][*key];
            let value = one["eaten"].as_f64();
            let used = ui.text(
                x,
                6,
                each - 1,
                &if each >= 13 {
                    macro_name(key)
                } else {
                    macro_name(key).chars().take(1).collect()
                },
                fg(p.muted),
            );
            ui.text(
                x + used + 1,
                6,
                each - used - 2,
                &short(value.unwrap_or(0.0), 0),
                bold(p.text),
            );
            let part = ui.anim.get(&format!("home-{key}"), share(one));
            ui.slant(x, 7, each - 2, part, p.accent, p.card);
        }
        if let Some(water) = water {
            water_line(app, ui, 3, 8, w - 6, water, false);
        }
        return h;
    }
    ui.card(Rect::new(0, 0, w, h));
    let gx = 3;
    ui.gauge(
        gx,
        1,
        gauge,
        part,
        if over { p.orange } else { p.accent },
        p.card,
    );
    let chosen = ui.item(Rect::new(gx, 1, gauge, rows + 1), nutrition::open);
    let large = Ui::digits_width(&digits, true) + 14 <= gauge && rows >= 11;
    let high = if large { 4 } else { 3 };
    let wide = Ui::digits_width(&digits, large);
    ui.center(
        gx,
        1 + rows - high - 2,
        gauge,
        &if app.units.kj {
            t!("KILOJOULES")
        } else {
            t!("CALORIES")
        },
        if chosen { bold(p.accent) } else { fg(p.muted) },
    );
    ui.digits(
        gx + (gauge - wide) / 2,
        1 + rows - high,
        &digits,
        large,
        if over { p.orange } else { p.accent },
    );
    let goal_text = goal.map_or(String::new(), |goal| t!("Goal {}", app.units.energy(goal)));
    ui.center_spans(
        gx,
        rows + 2,
        gauge,
        &[
            (&goal_text, fg(p.muted)),
            ("  ·  ", fg(p.faint)),
            (&left_text, bold(if over { p.orange } else { p.text })),
        ],
    );
    // Beside the gauge.
    let x = gx + gauge + 3;
    let room = w - x - 3;
    let mut y = if beside { 2 } else { 1 + rows / 3 };
    let maintenance = calories["maintenance"].as_f64();
    if let Some(value) = maintenance {
        ui.spans(
            x,
            y,
            room,
            &[
                ("≈ ", bold(p.accent)),
                (&app.units.energy(value), bold(p.text)),
                (&t!(" Maintenance"), fg(p.muted)),
            ],
        );
    }
    if let Some(value) = calories["balance"].as_f64() {
        let surplus = calories["balanceKind"] == "surplus";
        let name = if surplus {
            t!(" Surplus")
        } else {
            t!(" Deficit")
        };
        let (at_x, at_y) = if beside && room >= 44 {
            (x + room / 2, y)
        } else {
            (x, y + 1 + u16::from(!beside))
        };
        ui.spans(
            at_x,
            at_y,
            room,
            &[
                (if surplus { "↗ " } else { "↘ " }, bold(p.accent)),
                (&app.units.energy(value.abs()), bold(p.text)),
                (&name, fg(p.muted)),
            ],
        );
        y = at_y;
    }
    y += 1 + u16::from(!beside);
    let place = Rect::new(x - 1, y, room + 1, 1);
    let chosen = ui.item(place, logs::weight);
    ui.choose(place, chosen);
    let bg = if chosen && !p.flat { p.card2 } else { p.card };
    let weight = &home["weight"];
    match weight["kg"].as_f64() {
        Some(kg) => {
            ui.spans(
                x + u16::from(chosen),
                y,
                room,
                &[
                    ("⚖ ", bold(p.teal).bg(bg)),
                    (&app.units.weight(kg), bold(p.text).bg(bg)),
                    (
                        &format!(" · {}", short_day(weight["date"].as_str().unwrap_or(""))),
                        fg(p.muted).bg(bg),
                    ),
                ],
            );
        }
        None => {
            ui.spans(
                x + u16::from(chosen),
                y,
                room,
                &[
                    ("⚖ ", bold(p.teal).bg(bg)),
                    (&t!("Log weight"), fg(p.muted).bg(bg)),
                ],
            );
        }
    }
    let (mx, mw, mut y) = if beside {
        (x, room, y + 2)
    } else {
        (3, w - 6, rows + 4)
    };
    let each = mw.div_ceil(2);
    for (i, key) in ["protein", "carbs", "fat", "fiber"].iter().enumerate() {
        let (x, y) = (mx + i as u16 % 2 * (each + 1), y + i as u16 / 2 * 3);
        macro_line(ui, x, y, each - 2, key, &home["macros"][*key]);
    }
    y += 6;
    if let Some(water) = water {
        water_line(
            app,
            ui,
            mx,
            y - u16::from(beside && h < y + 3),
            mw,
            water,
            true,
        );
    }
    h
}

fn balance(app: &App, calories: &Value) -> String {
    match (
        calories["balance"].as_f64(),
        calories["maintenance"].as_f64(),
    ) {
        (Some(value), _) => {
            let name = if calories["balanceKind"] == "surplus" {
                t!("surplus")
            } else {
                t!("deficit")
            };
            format!("{} {name}", app.units.energy(value.abs()))
        }
        (None, Some(value)) => t!("{} maintenance", app.units.energy(value)),
        _ => String::new(),
    }
}

pub fn macro_name(key: &str) -> String {
    match key {
        "protein" => t!("Protein"),
        "carbs" => t!("Carbs"),
        "fat" => t!("Fat"),
        _ => t!("Fiber"),
    }
}

fn share(one: &Value) -> f64 {
    one["goal"]
        .as_f64()
        .filter(|goal| *goal > 0.0)
        .map_or(0.0, |goal| one["eaten"].as_f64().unwrap_or(0.0) / goal)
}

fn macro_line(ui: &mut Ui, x: u16, y: u16, w: u16, key: &str, one: &Value) {
    let p = ui.p;
    let eaten = ui.anim.get(
        &format!("home-n-{key}"),
        one["eaten"].as_f64().unwrap_or(0.0),
    );
    ui.spans(
        x,
        y,
        w,
        &[
            (&macro_name(key), fg(p.muted)),
            (" ", fg(p.muted)),
            (&short(eaten, 0), bold(p.text)),
        ],
    );
    let left = one["left"].as_f64().or(one["goal"]
        .as_f64()
        .map(|goal| goal - one["eaten"].as_f64().unwrap_or(0.0)));
    if let Some(left) = left {
        let text = if left < 0.0 {
            t!("{}g over", short(-left, 0))
        } else {
            t!("{}g left", short(left, 0))
        };
        ui.right(x + w, y, w / 2, &text, fg(p.muted));
    }
    let part = ui.anim.get(&format!("home-{key}"), share(one));
    ui.slant(x, y + 1, w, part, p.accent, p.card);
}

fn water_line(app: &App, ui: &mut Ui, x: u16, y: u16, w: u16, water: &Value, tall: bool) {
    let p = ui.p;
    let ml = water["ml"].as_f64().unwrap_or(0.0);
    let goal = water["goal"].as_f64().filter(|goal| *goal > 0.0);
    let part = ui
        .anim
        .get("home-water", goal.map_or(0.0, |goal| ml / goal));
    let place = Rect::new(x - 1, y, w + 1, 1 + u16::from(tall));
    let chosen = ui.item(place, logs::water);
    let shown = ui.anim.get("home-ml", app.units.water_value(ml));
    let label = if chosen { bold(p.water) } else { fg(p.muted) };
    if tall {
        ui.spans(
            x,
            y,
            w,
            &[
                (&t!("Water"), label),
                (" ", label),
                (&thousands(shown), bold(p.text)),
            ],
        );
        if let Some(goal) = goal {
            let text = if ml >= goal {
                t!("goal reached")
            } else {
                t!("{} left", app.units.water(goal - ml))
            };
            ui.right(x + w, y, w / 2, &text, fg(p.muted));
        }
        ui.slant(x, y + 1, w, part, p.water, p.card);
    } else {
        let text = format!("{} {} ", t!("Water"), app.units.water(ml));
        let used = ui.text(x, y, w / 2, &text, label);
        ui.slant(x + used, y, w - used - 1, part, p.water, p.card);
    }
}

fn meals(app: &mut App, ui: &mut Ui, y: u16, w: u16, home: &Value, date: &str) -> u16 {
    let p = ui.p;
    let mut y = y;
    let mut any = false;
    // One row for each food where the window is small.
    let tight = app.size.height < 30 || w < 60;
    for meal in home["meals"].as_array().into_iter().flatten() {
        let items = meal["items"].as_array().cloned().unwrap_or_default();
        if items.is_empty() {
            continue;
        }
        any = true;
        let totals = &meal["totals"];
        let title = meal["title"].as_str().map_or_else(
            || meal_name(meal["key"].as_str().unwrap_or("")),
            str::to_string,
        );
        let gram = |key: &str| short(totals[key].as_f64().unwrap_or(0.0), 0);
        let mut at = 2 + ui.text(1, y, w / 2, &title, bold(p.text));
        if let Some(kcal) = totals["calories"].as_f64().filter(|kcal| *kcal > 0.0) {
            at += ui.text(at + 1, y, 14, &app.units.kcal(kcal), bold(p.accent)) + 2;
            ui.text(
                at + 1,
                y,
                w.saturating_sub(at + 2),
                &t!(
                    "{}P · {}C · {}F",
                    gram("protein"),
                    gram("carbs"),
                    gram("fat")
                ),
                fg(p.muted),
            );
        }
        y += 1;
        let each = if tight { 1 } else { 3 };
        let h = items.len() as u16 * each + if tight { 2 } else { 1 };
        ui.card(Rect::new(0, y, w, h));
        for (i, item) in items.iter().enumerate() {
            row(app, ui, y + 1 + i as u16 * each, w, item, tight);
        }
        y += h + u16::from(!tight);
    }
    if !any {
        let future = date > today().as_str();
        let h = 8;
        ui.card(Rect::new(0, y, w, h));
        ui.center(
            0,
            y + 2,
            w,
            &if future {
                t!("Nothing planned yet")
            } else {
                t!("Nothing logged yet")
            },
            bold(p.text),
        );
        ui.center(
            0,
            y + 3,
            w,
            &t!("Type what you ate below, or add a food you know"),
            fg(p.muted),
        );
        let label = t!("Add food");
        let x = w / 2 - (width(&label) + 4) / 2;
        ui.button(x, y + 5, &label, Kind::Primary, |app| {
            library::open(app, "")
        });
        y += h;
    }
    y
}

fn row(app: &mut App, ui: &mut Ui, y: u16, w: u16, item: &Value, tight: bool) {
    let p = ui.p;
    let id = item["id"].as_str().unwrap_or("").to_string();
    let kind = item["type"].as_str().unwrap_or("food");
    let time = item["time"].as_str().map(hour).unwrap_or_default();
    let waiting = item["waiting"] == true;
    let planned = item["planned"] == true;
    let (thing, sign, tint, name, main, main_color) = match kind {
        "water" => {
            let text = app.units.water(item["ml"].as_f64().unwrap_or(0.0));
            (
                Thing::Entry {
                    kind: "water",
                    id: id.clone(),
                    name: t!("water"),
                },
                "💧".to_string(),
                Some(p.water),
                t!("Water"),
                text,
                p.water,
            )
        }
        "fast" => {
            let text = duration(item["minutes"].as_f64().unwrap_or(0.0));
            let goal = item["goalHours"]
                .as_f64()
                .map_or_else(String::new, |goal| t!("{}h goal", short(goal, 0)));
            (
                Thing::Entry {
                    kind: "fast",
                    id: id.clone(),
                    name: t!("the fast"),
                },
                "⏳".to_string(),
                Some(p.indigo),
                t!("{text} fast"),
                goal,
                p.muted,
            )
        }
        _ => {
            let name = item["name"].as_str().unwrap_or("").to_string();
            let thing = Thing::Food {
                id: id.clone(),
                name: name.clone(),
                favorite: item["favorite"] == true,
                planned,
            };
            let kcal = item["calories"]
                .as_f64()
                .map_or("–".into(), |kcal| app.units.kcal(kcal));
            (
                thing,
                item["emoji"].as_str().unwrap_or("🍴").to_string(),
                None,
                name,
                kcal,
                p.accent,
            )
        }
    };
    let place = Rect::new(1, y, w - 2, if tight { 1 } else { 2 });
    let chosen = ui.item_of(place, Some(thing), move |app| match kind_of(&id, app) {
        Some("fast") => app.open(logs::Fasting),
        Some("water") => logs::entries(app, "water", t!("Water")),
        _ => food::open(app, &id),
    });
    ui.choose(place, chosen);
    let bg = if chosen && !p.flat { p.card2 } else { p.card };
    let soft = |color| {
        if planned || waiting {
            mix(color, bg, 0.7)
        } else {
            color
        }
    };
    let mut marks = String::new();
    if item["favorite"] == true {
        marks += " ♥";
    }
    if waiting {
        marks += &t!(" waiting for the phone");
    } else if planned {
        marks += &t!(" planned");
    }
    if tight {
        ui.text(3, y, 2, &crate::text::emoji(&sign), fg(p.text).bg(bg));
        let side = if w >= 72 {
            format!("{main}   {time}")
        } else {
            main.clone()
        };
        let used = ui.right(w - 3, y, 28, &side, bold(soft(main_color)).bg(bg));
        if w >= 72 {
            ui.right(w - 3, y, width(&time), &time, fg(p.muted).bg(bg));
        }
        let room = w.saturating_sub(used + 11 + width(&marks));
        let at = ui.text(6, y, room, &name, bold(soft(p.text)).bg(bg));
        ui.text(6 + at, y, width(&marks), &marks, fg(p.orange).bg(bg));
        return;
    }
    ui.tile(3, y, &sign, tint);
    let room = w - 24;
    let at = ui.text(
        11,
        y,
        room - width(&marks),
        &name,
        bold(soft(p.text)).bg(bg),
    );
    ui.text(
        11 + at,
        y,
        width(&marks),
        &marks,
        fg(if waiting || planned {
            p.orange
        } else {
            p.accent
        })
        .bg(bg),
    );
    ui.right(w - 3, y, 10, &time, fg(p.muted).bg(bg));
    let used = ui.text(11, y + 1, 20, &main, bold(soft(main_color)).bg(bg));
    if kind == "food" {
        let mut parts = vec![];
        if item["grams"].is_number() || item["serving"].is_string() || item["serving"].is_object() {
            parts.push(food::serving(item));
        }
        let macros = t!(
            "P {}  C {}  F {}",
            grams(item["protein"].as_f64()),
            grams(item["carbs"].as_f64()),
            grams(item["fat"].as_f64())
        );
        let first = if parts.is_empty() {
            String::new()
        } else {
            format!(" · {}", parts.join(" · "))
        };
        let next = used + ui.text(11 + used, y + 1, 30, &first, fg(p.muted).bg(bg));
        if 11 + next + width(&macros) + 4 < w {
            ui.text(
                11 + next.max(24) + 2,
                y + 1,
                40,
                &macros,
                fg(p.muted).bg(bg),
            );
        }
    }
}

/// The kind of the entry with this id on the day shown.
fn kind_of(id: &str, app: &App) -> Option<&'static str> {
    app.hits.iter().find_map(|hit| match &hit.thing {
        Some(Thing::Entry {
            kind, id: found, ..
        }) if found == id => Some(*kind),
        _ => None,
    })
}

fn side(app: &mut App, ui: &mut Ui, w: u16, home: &Value, with_nutrients: bool) -> u16 {
    let p = ui.p;
    let mut y = 0;
    // The week.
    let week = home["week"].as_array().cloned().unwrap_or_default();
    ui.card(Rect::new(0, y, w, 10));
    ui.text(3, y + 1, w, &t!("This week"), bold(p.text));
    let known: Vec<f64> = week
        .iter()
        .filter(|day| day["logged"] != false)
        .filter_map(|day| day["calories"].as_f64())
        .filter(|kcal| *kcal > 0.0)
        .collect();
    if !known.is_empty() {
        let average = known.iter().sum::<f64>() / known.len() as f64;
        ui.right(
            w - 3,
            y + 1,
            24,
            &t!("average {}", app.units.energy(average)),
            fg(p.muted),
        );
    }
    let grow = ui.anim.get("home-week", 1.0);
    let bars: Vec<Option<f64>> = week
        .iter()
        .map(|day| {
            day["calories"]
                .as_f64()
                .filter(|kcal| *kcal > 0.0)
                .map(|kcal| kcal * grow)
        })
        .collect();
    let labels: Vec<String> = week
        .iter()
        .map(|day| {
            crate::format::day(day["date"].as_str().unwrap_or(""))
                .format("%a")
                .to_string()
        })
        .collect();
    let goal = home["calories"]["goal"].as_f64();
    ui.bars(
        Rect::new(3, y + 3, w - 6, 6),
        &bars,
        goal,
        p.accent,
        &labels,
    );
    y += 11;
    // Weight.
    let (from, to) = (shift(&today(), -60), today());
    let view = app.view("progress", json!({ "from": from, "to": to }));
    let weight = &view["weight"];
    if weight["points"]
        .as_array()
        .is_some_and(|points| points.len() > 1)
    {
        ui.card(Rect::new(0, y, w, 12));
        let place = Rect::new(1, y + 1, w - 2, 1);
        let chosen = ui.item(place, |app| app.go(crate::app::Screen::Progress));
        ui.choose(place, chosen);
        let bg = if chosen && !p.flat { p.card2 } else { p.card };
        ui.text(3, y + 1, w, &t!("Weight"), bold(p.text).bg(bg));
        if let Some(kg) = weight["latestKg"].as_f64() {
            let change = weight["changeKg"].as_f64().map_or(String::new(), |kg| {
                format!("  {}", signed(kg, app.units.weight(kg)))
            });
            let used = ui.right(w - 3, y + 1, 14, &change, fg(p.muted).bg(bg));
            ui.right(
                w - 3 - used,
                y + 1,
                12,
                &app.units.weight(kg),
                bold(p.accent).bg(bg),
            );
        }
        progress::weight_chart(app, ui, Rect::new(3, y + 3, w - 5, 8), weight, &from, &to);
        y += 13;
    }
    // Fasting.
    let fast = &home["fast"];
    if fast.is_object() {
        ui.card(Rect::new(0, y, w, 5));
        let place = Rect::new(1, y + 1, w - 2, 1);
        let chosen = ui.item(place, |app| app.open(logs::Fasting));
        ui.choose(place, chosen);
        let bg = if chosen && !p.flat { p.card2 } else { p.card };
        ui.text(3, y + 1, w, &t!("Fasting"), bold(p.text).bg(bg));
        let goal = fast["goalHours"].as_f64().unwrap_or(16.0);
        let start = fast["startedAt"].as_str().and_then(seconds_since);
        match start.filter(|_| fast["active"] == true) {
            Some(seconds) => {
                app.live = true;
                let clock = format!(
                    "{}:{:02}:{:02}",
                    seconds / 3600,
                    seconds / 60 % 60,
                    seconds % 60
                );
                ui.right(w - 3, y + 1, 20, &clock, bold(p.indigo).bg(bg));
                ui.slant(
                    3,
                    y + 3,
                    w - 6,
                    seconds as f64 / (goal * 3600.0),
                    p.indigo,
                    p.card,
                );
            }
            None => {
                ui.text(3, y + 3, w - 6, &t!("Start a fast"), fg(p.muted));
            }
        }
        y += 6;
    }
    if with_nutrients {
        nutrients(app, ui, y, w, 6)
    } else {
        y
    }
}

fn nutrients(app: &mut App, ui: &mut Ui, y: u16, w: u16, most: usize) -> u16 {
    let p = ui.p;
    let view = app.view("nutrition", json!({ "date": app.date() }));
    let skip = ["calories", "protein", "carbs", "fat", "fiber", "water"];
    let rows: Vec<Value> = view["groups"]
        .as_array()
        .into_iter()
        .flatten()
        .flat_map(|group| group["rows"].as_array().cloned().unwrap_or_default())
        .filter(|row| {
            row["value"].is_number()
                && row["goal"].as_f64().is_some_and(|goal| goal > 0.0)
                && !skip.contains(&row["key"].as_str().unwrap_or(""))
        })
        .take(most)
        .collect();
    if rows.is_empty() {
        return y;
    }
    let h = rows.len() as u16 * 3 + 4;
    ui.card(Rect::new(0, y, w, h));
    let place = Rect::new(1, y + 1, w - 2, 1);
    let chosen = ui.item(place, nutrition::open);
    ui.choose(place, chosen);
    let bg = if chosen && !p.flat { p.card2 } else { p.card };
    ui.text(3, y + 1, w, &t!("Nutrition"), bold(p.text).bg(bg));
    ui.right(w - 3, y + 1, 12, &t!("all ›"), fg(p.muted).bg(bg));
    for (i, row) in rows.iter().enumerate() {
        nutrition::line(
            ui,
            3,
            y + 3 + i as u16 * 3,
            w - 6,
            row,
            false,
            row["key"].as_str().unwrap_or(""),
        );
    }
    y + h + 1
}

/// The line that is always ready for the next food.
fn entry(app: &mut App, ui: &mut Ui, area: Rect) {
    let p = ui.p;
    let on = app.typing && app.sheets.is_empty();
    let color = if p.flat && on { p.accent } else { p.card };
    ui.card_in(area, color);
    ui.click(area, |app| app.typing = true);
    let y = area.y + 1;
    let mut x = area.x + 2;
    x += ui.text(
        x,
        y,
        2,
        if app.waiting > 0 && app.sheets.is_empty() {
            ui.spinner()
        } else {
            "+"
        },
        bold(p.accent),
    ) + 1;
    for shot in app.shots.clone() {
        let name = crate::text::cut(&shot.name, 18);
        x += ui.pill(x, y, &format!("▣ {name}"), Kind::Soft, false) + 1;
    }
    let side = if app.entry.text.is_empty() && app.shots.is_empty() {
        String::new()
    } else {
        t!("Enter ↵")
    };
    ui.right(area.right() - 2, y, 10, &side, bold(p.accent));
    let room = (area.right() - 3).saturating_sub(x + width(&side));
    let hint = match (&app.shots.is_empty(), app.date() > today()) {
        (false, _) => t!("Add a few words, or press Enter"),
        (_, true) => t!("What do you plan to eat?"),
        _ => t!("What did you eat? Such as 2 eggs and toast"),
    };
    ui.field(x, y, room, &app.entry, &hint, on, false, bold(p.text));
    if on && app.entry.text.starts_with('/') && !app.entry.text.contains(' ') {
        let found = commands::matching(&app.entry.text);
        if found.is_empty() {
            return;
        }
        let show = found.len().min(7) as u16;
        app.suggested = app.suggested.min(found.len().saturating_sub(1));
        let from = (app.suggested + 1).saturating_sub(show as usize);
        let place = Rect::new(area.x, area.y - show - 2, 62.min(area.width), show + 2);
        ui.card_in(place, if p.flat { p.faint } else { p.card2 });
        for (i, command) in found.iter().enumerate().skip(from).take(show as usize) {
            let y = place.y + 1 + (i - from) as u16;
            let chosen = i == app.suggested;
            let bg = if p.flat {
                p.bg
            } else if chosen {
                p.accent
            } else {
                p.card2
            };
            let (main, soft) = if chosen && !p.flat {
                (p.on_accent, p.on_accent)
            } else {
                (p.text, p.muted)
            };
            if !p.flat {
                ui.fill(Rect::new(place.x + 1, y, place.width - 2, 1), bg);
            } else if chosen {
                ui.put(place.x + 1, y, "▸", bold(p.accent));
            }
            let used = ui.text(
                place.x + 3,
                y,
                12,
                &format!("/{}", command.name),
                bold(main).bg(bg),
            );
            ui.text(place.x + 4 + used, y, 12, command.args, fg(soft).bg(bg));
            ui.text(
                place.x + 24,
                y,
                place.width.saturating_sub(27),
                &command.what,
                fg(soft).bg(bg),
            );
            let name = command.name;
            ui.click(Rect::new(place.x, y, place.width, 1), move |app| {
                app.entry.take();
                commands::run(app, name);
            });
        }
    }
}

pub fn submit(app: &mut App, text: String) {
    let shots = std::mem::take(&mut app.shots);
    let status = app.ai_view("status");
    // Not answered yet is no no: the estimate itself says it when there is none.
    if !status.is_null() && status["ready"] != true {
        app.shots = shots;
        return food::no_ai(app, &text);
    }
    food::estimate(app, text, shots);
}

/// Keys while the input line has the keyboard.
pub fn type_key(app: &mut App, key: KeyEvent) -> bool {
    let ctrl = key.modifiers.contains(KeyModifiers::CONTROL);
    let empty = app.entry.text.is_empty();
    let slash = app.entry.text.starts_with('/');
    match key.code {
        KeyCode::Char('v') if ctrl => photo::paste(app),
        KeyCode::Char('a') if ctrl && empty => library::open(app, ""),
        KeyCode::Char('?') if empty => app.open(Help),
        KeyCode::Down if slash => app.suggested += 1,
        KeyCode::Up if slash => app.suggested = app.suggested.saturating_sub(1),
        KeyCode::Tab if slash => {
            if let Some(command) = commands::matching(&app.entry.text).get(app.suggested) {
                app.entry.set(format!("/{} ", command.name));
                app.suggested = 0;
            }
        }
        KeyCode::Enter if slash => {
            let line = app.entry.take();
            // A file dropped where the terminal types it out.
            if let Some(path) = crate::photo::dropped(&line) {
                crate::photo::attach(app, path);
                return true;
            }
            let name = commands::matching(&line)
                .get(app.suggested)
                .map(|command| command.name);
            app.suggested = 0;
            let done = match name.filter(|_| !line.contains(' ')) {
                Some(name) => commands::run(app, name),
                None => commands::run(app, &line),
            };
            if !done {
                app.bad(t!("There is no command {line}"));
            }
        }
        KeyCode::Enter if !empty || !app.shots.is_empty() => {
            let text = app.entry.take();
            submit(app, text);
        }
        KeyCode::Backspace if empty && !app.shots.is_empty() => {
            app.shots.pop();
        }
        KeyCode::Esc => {
            if !empty {
                app.entry.take();
            } else if !app.shots.is_empty() {
                app.shots.clear();
            } else {
                app.typing = false;
                app.sel.entry(app.screen).or_insert(0);
                app.reveal = true;
            }
        }
        KeyCode::Left | KeyCode::Right if empty => {
            let date = shift(&app.date(), if key.code == KeyCode::Left { -1 } else { 1 });
            app.set_date(date);
        }
        _ => {
            let used = app.entry.key(key);
            if used {
                app.suggested = 0;
            }
            return used;
        }
    }
    true
}

/// Letter keys while looking around.
pub fn key(app: &mut App, key: KeyEvent) -> bool {
    let date = app.date();
    if key.modifiers.contains(KeyModifiers::CONTROL) {
        match key.code {
            KeyCode::Char('v') => photo::paste(app),
            KeyCode::Char('a') => library::open(app, ""),
            _ => return false,
        }
        return true;
    }
    match key.code {
        KeyCode::Char('i') => app.typing = true,
        KeyCode::Char('/') => {
            app.typing = true;
            app.entry.set("/");
        }
        KeyCode::Char('a' | '+') => library::open(app, ""),
        KeyCode::Char('w') => logs::water(app),
        KeyCode::Char('n') => nutrition::open(app),
        KeyCode::Char('e') => logs::manual(app, "", &date),
        KeyCode::Char('t') => app.set_date(today()),
        KeyCode::Char('[' | 'H') => app.set_date(shift(&date, -1)),
        KeyCode::Char(']' | 'L') => app.set_date(shift(&date, 1)),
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
        (
            Thing::Food { id, name, .. },
            KeyCode::Char('d' | 'x') | KeyCode::Delete | KeyCode::Backspace,
        ) => logs::delete_food(app, id, name),
        (Thing::Food { id, .. }, KeyCode::Char('c')) => logs::copy(app, id, false),
        (Thing::Food { id, .. }, KeyCode::Char('m')) => logs::copy(app, id, true),
        (Thing::Food { id, favorite, .. }, KeyCode::Char('f')) => {
            logs::favorite(app, id, !favorite)
        }
        (Thing::Food { id, name, .. }, KeyCode::Char('r')) => logs::again(app, id, name),
        (
            Thing::Entry { kind, id, name },
            KeyCode::Char('d' | 'x') | KeyCode::Delete | KeyCode::Backspace,
        ) => logs::delete_entry(app, kind, id, name),
        _ => return false,
    }
    true
}
