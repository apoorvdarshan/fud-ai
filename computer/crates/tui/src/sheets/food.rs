//! One food or several: what the AI estimated before it is saved, or an entry of the diary. Every
//! number can be changed in place.
use crossterm::event::{KeyCode, KeyEvent, KeyModifiers};
use fud_types::{AiEvent, FoodRequest, Value, json, t};
use ratatui::layout::Rect;
use tokio::{sync::mpsc, task::AbortHandle};

use crate::{
    app::{App, Flow, Modal, buttons, problem},
    format::{MEALS, grams, hour, meal_name, meal_now, number, short, thousands, today},
    nutrients,
    photo::{self, Shot},
    sheets::{
        Slot, logs,
        picker::{Pick, Picker},
        thinking,
    },
    text::{Input, width},
    theme::{bold, fg, mix},
    ui::{Kind, Push, Ui},
};

enum State {
    Working {
        text: String,
        fact: String,
        task: Option<AbortHandle>,
    },
    Failed(String),
    Ready,
}

pub struct FoodSheet {
    state: State,
    foods: Vec<Value>,
    at: usize,
    /// An entry of the diary, instead of something new.
    id: Option<String>,
    pub meal: String,
    pub date: String,
    time: Option<String>,
    shots: Vec<Shot>,
    request: String,
    source: &'static str,
    question: Option<String>,
    editing: Option<(String, Input)>,
    ask: Option<Input>,
    all: bool,
    changed: bool,
    turn: u64,
}

fn fact() -> String {
    let facts: Vec<&str> = include_str!("../facts.txt").lines().collect();
    let now = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map_or(0, |time| time.as_secs() as usize);
    facts
        .get(now * 7 % facts.len().max(1))
        .map_or(String::new(), |fact| (*fact).to_string())
}

impl FoodSheet {
    fn blank(date: String) -> Self {
        Self {
            state: State::Ready,
            foods: vec![],
            at: 0,
            id: None,
            meal: meal_now().into(),
            date,
            time: None,
            shots: vec![],
            request: String::new(),
            source: "textInput",
            question: None,
            editing: None,
            ask: None,
            all: false,
            changed: false,
            turn: 0,
        }
    }

    /// Foods to check before they are saved.
    pub fn review(foods: Vec<Value>, date: String, source: &'static str) -> Self {
        Self {
            foods,
            source,
            ..Self::blank(date)
        }
    }

    fn total(&self, key: &str) -> f64 {
        self.foods
            .iter()
            .filter_map(|food| food[key].as_f64())
            .sum()
    }

    fn value(&self, app: &App, path: &str) -> String {
        let food = &self.foods[self.at];
        let show = |value: &Value| {
            value
                .as_f64()
                .map_or(String::new(), |value| short(value, 1))
        };
        match path {
            "name" | "brand" | "note" => food[path].as_str().unwrap_or("").into(),
            "calories" => food["calories"]
                .as_f64()
                .map_or(String::new(), |kcal| short(app.units.energy_value(kcal), 0)),
            "amount" => food["serving"]["amount"]
                .as_f64()
                .map_or(String::new(), |value| short(value, 2)),
            "time" => self.time.clone().unwrap_or_default(),
            _ if path.starts_with("n:") => nutrients::rows(food)
                .iter()
                .find(|row| row.key == path[2..])
                .and_then(|row| row.value)
                .map_or(String::new(), |value| short(value, 2)),
            _ if path.starts_with("i:") => path[2..]
                .parse::<usize>()
                .ok()
                .map_or(String::new(), |i| show(&food["ingredients"][i]["grams"])),
            _ => show(&food[path]),
        }
    }

    fn edit(&mut self, app: &App, path: &str) {
        self.editing = Some((path.into(), Input::new(self.value(app, path))));
    }

    /// Takes what was typed. A wrong number is left as it was.
    fn commit(&mut self, app: &mut App) {
        let Some((path, input)) = self.editing.take() else {
            return;
        };
        let text = input.text.trim().to_string();
        if text == self.value(app, &path) {
            return;
        }
        let food = &mut self.foods[self.at];
        let amount = number(&text).filter(|value| *value >= 0.0);
        match path.as_str() {
            "name" if text.is_empty() => return,
            "name" | "brand" | "note" => {
                food[path.as_str()] = if text.is_empty() {
                    Value::Null
                } else {
                    text.into()
                }
            }
            "time" => match chrono::NaiveTime::parse_from_str(&text, "%H:%M")
                .or_else(|_| chrono::NaiveTime::parse_from_str(&text.to_uppercase(), "%I:%M %p"))
            {
                Ok(time) => self.time = Some(time.format("%H:%M").to_string()),
                Err(_) => return app.bad(t!("Write a time such as 13:30")),
            },
            "amount" | "grams" => {
                let old = if path == "grams" {
                    food["grams"].as_f64()
                } else {
                    food["serving"]["amount"].as_f64()
                };
                match (
                    amount.filter(|value| *value > 0.0),
                    old.filter(|value| *value > 0.0),
                ) {
                    (Some(new), Some(old)) => scale(food, new / old),
                    (Some(new), None) if path == "grams" => food["grams"] = new.into(),
                    _ => return app.bad(t!("Write an amount above zero")),
                }
            }
            _ if path.starts_with("n:") => nutrients::set(food, &path[2..], amount),
            _ if path.starts_with("i:") => {
                let Some((i, new)) = path[2..].parse::<usize>().ok().zip(amount) else {
                    return;
                };
                change_ingredient(food, i, new);
            }
            "calories" => match amount {
                Some(value) => food["calories"] = app.units.kcal_from(value).into(),
                None => return app.bad(t!("Write a number")),
            },
            _ => match amount {
                Some(value) => food[path.as_str()] = value.into(),
                None => return app.bad(t!("Write a number")),
            },
        }
        self.changed = true;
    }

    fn step(&mut self, by: f64) {
        let food = &mut self.foods[self.at];
        let amount = food["serving"]["amount"]
            .as_f64()
            .filter(|value| *value > 0.0);
        let grams = food["grams"].as_f64().filter(|value| *value > 0.0);
        let factor = match (amount, grams) {
            (Some(now), _) => {
                let size = if now >= 20.0 {
                    10.0
                } else if now >= 2.0 {
                    0.5
                } else {
                    0.25
                };
                (now + by * size).max(size) / now
            }
            (None, Some(now)) => (now + by * 10.0).max(5.0) / now,
            _ => 1.0 + by * 0.25,
        };
        scale(food, factor);
        self.changed = true;
    }

    fn drop_food(&mut self) -> Flow {
        if self.foods.len() < 2 {
            return Flow::Close;
        }
        self.foods.remove(self.at);
        self.at = self.at.min(self.foods.len() - 1);
        Flow::Keep
    }

    fn save(&mut self, app: &mut App) -> Flow {
        if self.editing.is_some() {
            self.commit(app);
        }
        if !matches!(self.state, State::Ready) || self.foods.is_empty() {
            return Flow::Keep;
        }
        let tidy = |food: &Value| {
            let mut food = food.clone();
            food["calories"] = food["calories"]
                .as_f64()
                .map_or(Value::Null, |kcal| (kcal.round() as i64).into());
            food["nutrients"] = nutrients::map(&food);
            food
        };
        if let Some(id) = &self.id {
            let mut args = tidy(&self.foods[0]);
            args["id"] = id.as_str().into();
            args["meal"] = self.meal.as_str().into();
            args["date"] = self.date.as_str().into();
            if let Some(time) = &self.time {
                args["time"] = time.as_str().into();
            }
            for key in ["at", "photo", "ok", "source"] {
                if let Some(map) = args.as_object_mut() {
                    map.remove(key);
                }
            }
            app.act("edit_food", args, |app, _| app.say_undo(t!("Saved")));
            return Flow::Close;
        }
        let foods: Vec<Value> = self.foods.iter().map(tidy).collect();
        let what = if let [one] = foods.as_slice() {
            one["name"].as_str().unwrap_or("").to_string()
        } else {
            t!("{} foods", foods.len())
        };
        let kcal = app.units.kcal(self.total("calories"));
        let mut args =
            json!({ "foods": foods, "meal": self.meal, "date": self.date, "source": self.source });
        if let Some(time) = &self.time {
            args["time"] = time.as_str().into();
        }
        let (diary, photo) = (
            app.diary.clone(),
            self.shots.first().map(|shot| shot.photo.clone()),
        );
        app.spawn(
            async move {
                if let Some(photo) = photo {
                    let saved = diary.add_photo(photo).await;
                    if let Some(id) = saved["id"].as_str().or(saved["photo"].as_str()) {
                        args["photo"] = id.into();
                    }
                }
                diary.act("log_foods", args).await
            },
            move |app, answer| {
                app.refresh();
                if answer["ok"] == false {
                    return app.bad(problem(&answer));
                }
                app.say_undo(t!("Logged {what}, {kcal}"));
            },
        );
        Flow::Close
    }

    fn working(&mut self, text: String, task: Option<AbortHandle>) {
        self.turn += 1;
        self.state = State::Working {
            text,
            fact: fact(),
            task,
        };
    }

    fn correct(&mut self, app: &mut App, instruction: String) {
        if instruction.trim().is_empty() {
            return;
        }
        let (ai, food) = (app.ai.clone(), self.foods[self.at].clone());
        self.working(t!("Changing the estimate"), None);
        let turn = self.turn;
        app.waiting += 1;
        let task = app.spawn(
            async move { ai.refine_food(food, &instruction).await },
            move |app, answer| {
                app.waiting = app.waiting.saturating_sub(1);
                app.with::<Self>(|sheet, app| {
                    if sheet.turn != turn {
                        return Flow::Keep;
                    }
                    sheet.state = State::Ready;
                    if answer["ok"] == false {
                        app.bad(problem(&answer));
                    } else {
                        let food = if answer["food"].is_object() {
                            answer["food"].clone()
                        } else if answer["foods"].is_array() {
                            answer["foods"][0].clone()
                        } else {
                            answer
                        };
                        if food["name"].is_string() {
                            let at = sheet.at;
                            sheet.foods[at] = food;
                            sheet.changed = true;
                        }
                    }
                    Flow::Keep
                });
            },
        );
        if let State::Working { task: place, .. } = &mut self.state {
            *place = Some(task);
        }
    }

    fn buttons(&mut self, app: &App, ui: &mut Ui, inside: Rect) {
        let y = inside.bottom() - 1;
        let compact = inside.width < 70;
        let mut all: Vec<(String, Kind, Push)> = vec![];
        let run = |with: fn(&mut Self, &mut App) -> Flow| -> Push {
            Box::new(move |app| app.with::<Self>(with))
        };
        if self.id.is_some() {
            let food = &self.foods[0];
            if self.changed {
                all.push((t!("Save"), Kind::Primary, run(Self::save)));
            }
            let favorite = food["favorite"] == true;
            let id = self.id.clone().unwrap_or_default();
            let name = food["name"].as_str().unwrap_or("").to_string();
            let (a, b, c, d, e) = (id.clone(), id.clone(), id.clone(), id.clone(), name.clone());
            all.push((
                if favorite {
                    t!("♥ Favorite")
                } else {
                    t!("♡ Favorite")
                },
                Kind::Soft,
                Box::new(move |app| logs::favorite(app, &a, !favorite)),
            ));
            all.push((
                t!("Copy"),
                Kind::Soft,
                Box::new(move |app| logs::copy(app, &b, false)),
            ));
            all.push((
                t!("Move"),
                Kind::Soft,
                Box::new(move |app| logs::copy(app, &c, true)),
            ));
            all.push((
                t!("Delete"),
                Kind::Danger,
                Box::new(move |app| {
                    app.close();
                    logs::delete_food(app, &d, &e);
                }),
            ));
        } else {
            let label = if self.date > today() {
                t!("Plan {}", app.units.kcal(self.total("calories")))
            } else {
                t!("Log {}", app.units.kcal(self.total("calories")))
            };
            all.push((label, Kind::Primary, run(Self::save)));
            all.push((
                if compact {
                    t!("Correct")
                } else {
                    t!("Correct with AI")
                },
                Kind::Soft,
                run(|sheet, _| {
                    sheet.ask = Some(Input::default());
                    Flow::Keep
                }),
            ));
            all.push((t!("Cancel"), Kind::Soft, Box::new(App::close)));
        }
        buttons(ui, inside.right(), y, all);
    }

    /// A number or text that can be changed where it stands.
    #[allow(clippy::too_many_arguments)]
    fn place(
        &self,
        app: &App,
        ui: &mut Ui,
        path: &str,
        x: u16,
        y: u16,
        w: u16,
        label: &str,
        unit: &str,
    ) {
        let p = ui.p;
        let owned = path.to_string();
        let chosen = ui.item(Rect::new(x, y, w, 1), move |app| {
            app.with::<Self>(|sheet, app| {
                sheet.commit(app);
                sheet.edit(app, &owned);
                Flow::Keep
            });
        });
        let editing = self.editing.as_ref().filter(|(now, _)| now == path);
        ui.choose(Rect::new(x, y, w, 1), chosen || editing.is_some());
        let bg = if (chosen || editing.is_some()) && !p.flat {
            p.card2
        } else {
            p.card
        };
        ui.text(x + 2, y, w - 2, label, fg(p.muted).bg(bg));
        let right = x + w - 1;
        let side = if unit.is_empty() { 0 } else { width(unit) + 1 };
        ui.right(right, y, side, unit, fg(p.muted).bg(bg));
        if let Some((_, input)) = editing {
            let room = (w / 2).max(8);
            let left = right.saturating_sub(side + room);
            let (shown, at) = input.window(room);
            let wide = width(&shown);
            ui.text(left + room - wide, y, room, &shown, bold(p.accent).bg(bg));
            ui.cursor = Some(((left + room - wide + at) as i32, y as i32));
        } else {
            let value = match path {
                "time" => self.time.as_deref().map_or_else(|| t!("now"), hour),
                _ => self.value(app, path),
            };
            let (value, style) = if value.is_empty() {
                ("–".to_string(), fg(p.faint))
            } else {
                (value, bold(p.text))
            };
            ui.right(
                right - side,
                y,
                w.saturating_sub(side + width(label) + 5),
                &value,
                style.bg(bg),
            );
        }
    }

    fn details(&mut self, app: &mut App, ui: &mut Ui, w: u16) -> u16 {
        let p = ui.p;
        let food = self.foods[self.at].clone();
        let text = |key: &str| food[key].as_str().unwrap_or("").to_string();
        let kcal = food["calories"].as_f64().unwrap_or(0.0);
        // The food itself.
        ui.tile(1, 0, &text("emoji"), None);
        let named = self
            .editing
            .as_ref()
            .is_some_and(|(path, _)| path == "name");
        let chosen = ui.item(Rect::new(7, 0, w - 8, 1), |app| {
            app.with::<Self>(|sheet, app| {
                sheet.commit(app);
                sheet.edit(app, "name");
                Flow::Keep
            });
        });
        if let Some((_, input)) = self.editing.as_ref().filter(|_| named) {
            ui.field(8, 0, w - 10, input, "", true, false, bold(p.accent));
        } else {
            let used = ui.text(
                8,
                0,
                w - 11,
                &text("name"),
                bold(if chosen { p.accent } else { p.text }),
            );
            if chosen {
                ui.text(9 + used, 0, 2, "✎", fg(p.muted));
            }
        }
        let mut under = vec![];
        if !text("brand").is_empty() {
            under.push(text("brand"));
        }
        match food["confidence"].as_f64() {
            Some(sure) if self.id.is_none() => under.push(t!(
                "{}% sure",
                (if sure <= 1.0 { sure * 100.0 } else { sure }).round()
            )),
            _ => {}
        }
        if self.id.is_none() {
            match food["confidence"].as_str() {
                Some("estimate") => under.push(t!("AI estimate")),
                Some("reference") => under.push(t!("From the USDA food tables")),
                Some("label") => under.push(t!("From the label")),
                _ => {}
            }
        }
        if self.id.is_some() {
            let time = self.time.as_deref().map(hour).unwrap_or_default();
            under.push(format!("{} · {time}", meal_name(&self.meal)));
        }
        if food["waiting"] == true {
            under.push(t!("waiting for the phone"));
        }
        ui.text(8, 1, w - 9, &under.join(" · "), fg(p.muted));
        let mut y = 3;
        // Calories big, macros beside them.
        let shown = ui.anim.get(
            &format!("sheet-kcal-{}", self.turn),
            app.units.energy_value(kcal),
        );
        let digits = thousands(shown);
        let wide = ui.digits(2, y, &digits, false, p.accent);
        ui.text(3 + wide, y + 2, 5, app.units.energy_unit(), fg(p.muted));
        let left = (wide + 10).max(24);
        let each = (w.saturating_sub(left + 2) / 3).max(8);
        let parts = [
            ("protein", t!("Protein"), 4.0),
            ("carbs", t!("Carbs"), 4.0),
            ("fat", t!("Fat"), 9.0),
        ];
        let sum: f64 = parts
            .iter()
            .map(|(key, _, by)| food[*key].as_f64().unwrap_or(0.0) * by)
            .sum::<f64>()
            .max(1.0);
        for (i, (key, label, by)) in parts.iter().enumerate() {
            let x = left + i as u16 * each;
            let value = food[*key].as_f64();
            ui.text(x, y, each - 1, label, fg(p.muted));
            ui.text(x, y + 1, each - 1, &grams(value), bold(p.text));
            let part = ui.anim.get(
                &format!("sheet-{key}-{}", self.turn),
                value.unwrap_or(0.0) * by / sum,
            );
            ui.slant(x, y + 2, each - 2, part, p.accent, p.card);
        }
        y += 4;
        if let Some(id) = food["photo"].as_str() {
            let high = 12.min(w / 4);
            if let Some(key) = photo::show(app, id) {
                ui.pictures
                    .push(((2, y as i32, (high * 3).min(w - 4), high), key));
                y += high + 1;
            }
        }
        // Amount.
        let unit = food["serving"]["unit"].as_str().unwrap_or("").to_string();
        let served = food["serving"]["amount"].as_f64().is_some()
            && !unit.is_empty()
            && !["g", "gram", "grams"].contains(&unit.as_str());
        let half = if w >= 64 { w / 2 } else { w };
        let mut left_y = y;
        if served {
            self.place(app, ui, "amount", 1, left_y, half - 2, &t!("Amount"), &unit);
            left_y += 1;
        }
        self.place(app, ui, "grams", 1, left_y, half - 2, &t!("Weight"), "g");
        left_y += 1;
        let mut right_y = if half < w { y } else { left_y };
        let right_x = if half < w { half + 1 } else { 1 };
        let rows = [
            ("calories", t!("Calories"), app.units.energy_unit()),
            ("protein", t!("Protein"), "g"),
            ("carbs", t!("Carbs"), "g"),
            ("fat", t!("Fat"), "g"),
        ];
        for (path, label, unit) in rows {
            self.place(app, ui, path, right_x, right_y, half - 2, &label, unit);
            right_y += 1;
        }
        if half == w {
            left_y = right_y;
        }
        // When.
        let meal = self.meal.clone();
        let chosen = ui.item(Rect::new(1, left_y, half - 2, 1), |app| {
            app.with::<Self>(|sheet, app| {
                sheet.commit(app);
                let at = MEALS
                    .iter()
                    .position(|meal| *meal == sheet.meal)
                    .unwrap_or(3);
                sheet.meal = MEALS[(at + 1) % 4].into();
                sheet.changed = true;
                Flow::Keep
            });
        });
        ui.choose(Rect::new(1, left_y, half - 2, 1), chosen);
        let bg = if chosen && !p.flat { p.card2 } else { p.card };
        ui.text(3, left_y, 10, &t!("Meal"), fg(p.muted).bg(bg));
        ui.right(half - 2, left_y, 20, &meal_name(&meal), bold(p.text).bg(bg));
        left_y += 1;
        self.place(app, ui, "time", 1, left_y, half - 2, &t!("Time"), "");
        left_y += 1;
        y = left_y.max(right_y) + 1;
        // Ingredients.
        let ingredients = food["ingredients"].as_array().cloned().unwrap_or_default();
        if !ingredients.is_empty() {
            ui.text(2, y, w, &t!("Ingredients"), bold(p.text));
            y += 1;
            for (i, item) in ingredients.iter().enumerate() {
                let side = item["calories"]
                    .as_f64()
                    .map_or(String::new(), |kcal| app.units.kcal(kcal));
                self.place(
                    app,
                    ui,
                    &format!("i:{i}"),
                    1,
                    y,
                    w - 14,
                    item["name"].as_str().unwrap_or(""),
                    "g",
                );
                ui.right(w - 2, y, 11, &side, fg(p.muted));
                y += 1;
            }
            y += 1;
        }
        // Nutrients.
        let rows = nutrients::rows(&food);
        let known = rows.iter().filter(|row| row.value.is_some()).count();
        let show = if self.all {
            rows.len()
        } else {
            known.min(if w >= 64 { 16 } else { 8 })
        };
        ui.text(2, y, w, &t!("Nutrients"), bold(p.text));
        if known == 0 && !self.all {
            ui.text(
                4 + width(&t!("Nutrients")),
                y,
                w / 2,
                &t!("none known"),
                fg(p.faint),
            );
        }
        let more = if self.all {
            t!("Show less")
        } else {
            t!("Show all")
        };
        let chosen = ui.item(
            Rect::new(w - 3 - width(&more), y, width(&more) + 1, 1),
            |app| {
                app.with::<Self>(|sheet, _| {
                    sheet.all = !sheet.all;
                    Flow::Keep
                });
            },
        );
        ui.right(
            w - 2,
            y,
            14,
            &more,
            if chosen { bold(p.text) } else { fg(p.accent) },
        );
        y += 1;
        let columns = if w >= 64 { 2 } else { 1 };
        let each = w / columns;
        for (i, row) in rows.iter().take(show).enumerate() {
            let (column, line) = (i as u16 % columns, i as u16 / columns);
            let label = if row.estimated {
                format!("{} ~", row.label)
            } else {
                row.label.clone()
            };
            self.place(
                app,
                ui,
                &format!("n:{}", row.key),
                1 + column * each,
                y + line,
                each - 2,
                &label,
                &row.unit,
            );
        }
        y += (show as u16).div_ceil(columns) + 1;
        self.place(app, ui, "brand", 1, y, w - 2, &t!("Brand"), "");
        self.place(app, ui, "note", 1, y + 1, w - 2, &t!("Note"), "");
        y += 2;
        if let Some(list) = food["allergens"].as_array().filter(|list| !list.is_empty()) {
            let names: Vec<&str> = list.iter().filter_map(Value::as_str).collect();
            y += ui.wrap(
                3,
                y,
                w - 5,
                &t!("May contain: {}", names.join(", ")),
                fg(p.orange),
            );
        }
        y + ui.wrap(
            3,
            y + 1,
            w - 5,
            &t!("Numbers are estimates, not medical advice."),
            fg(p.faint),
        ) + 1
    }

    fn list(&mut self, app: &mut App, ui: &mut Ui, w: u16) -> u16 {
        let p = ui.p;
        let mut y = 0;
        for (i, food) in self.foods.iter().enumerate() {
            let chosen = ui.item(Rect::new(0, y, w - 1, 2), move |app| {
                app.with::<Self>(|sheet, app| {
                    sheet.commit(app);
                    sheet.at = i;
                    sheet.turn += 1;
                    Flow::Keep
                });
            });
            let on = i == self.at;
            if on && !p.flat {
                ui.fill(Rect::new(0, y, w - 1, 2), p.card2);
            }
            if on || chosen {
                for row in 0..2 {
                    ui.put(0, y + row, "▎", bold(if on { p.accent } else { p.muted }));
                }
            }
            let bg = if on && !p.flat { p.card2 } else { p.card };
            ui.text(
                2,
                y,
                2,
                &crate::text::emoji(food["emoji"].as_str().unwrap_or("")),
                fg(p.text).bg(bg),
            );
            ui.text(
                5,
                y,
                w - 7,
                food["name"].as_str().unwrap_or(""),
                bold(p.text).bg(bg),
            );
            let used = ui.text(
                5,
                y + 1,
                w - 7,
                &app.units.kcal(food["calories"].as_f64().unwrap_or(0.0)),
                bold(p.accent).bg(bg),
            );
            ui.text(
                6 + used,
                y + 1,
                w.saturating_sub(8 + used),
                &t!("· {}", serving(food)),
                fg(p.muted).bg(bg),
            );
            y += 3;
        }
        y
    }
}

/// "2 large", "180 g" or both.
pub fn serving(food: &Value) -> String {
    let weight = food["grams"]
        .as_f64()
        .map(|grams| format!("{} g", short(grams, 0)));
    if let Some(text) = food["serving"].as_str() {
        // "0.94 bowl (291.1 g)" says more than anyone needs in a list.
        return match (text.split_once(" ("), weight) {
            (Some((first, _)), Some(weight)) => format!("{first} · {weight}"),
            _ => text.into(),
        };
    }
    let unit = food["serving"]["unit"].as_str().unwrap_or("");
    match (food["serving"]["amount"].as_f64(), unit) {
        (Some(amount), unit) if !unit.is_empty() && !["g", "gram", "grams"].contains(&unit) => {
            format!("{} {unit}", short(amount, 2))
        }
        _ => weight.unwrap_or_else(|| t!("1 serving")),
    }
}

pub fn scale(food: &mut Value, factor: f64) {
    let times = |value: &mut Value| {
        if let Some(number) = value.as_f64() {
            *value = (number * factor).into();
        }
    };
    for key in ["calories", "protein", "carbs", "fat", "grams"] {
        if food[key].is_number() {
            times(&mut food[key]);
        }
    }
    if food["serving"]["amount"].is_number() {
        times(&mut food["serving"]["amount"]);
    }
    nutrients::scale(food, factor);
    for item in food["ingredients"].as_array_mut().into_iter().flatten() {
        for key in ["calories", "protein", "carbs", "fat", "grams"] {
            if item[key].is_number() {
                times(&mut item[key]);
            }
        }
    }
}

/// Changes one ingredient, and the food by the difference.
fn change_ingredient(food: &mut Value, at: usize, new: f64) {
    let Some(old) = food["ingredients"][at]["grams"]
        .as_f64()
        .filter(|old| *old > 0.0)
    else {
        return;
    };
    let factor = new / old;
    for key in ["calories", "protein", "carbs", "fat", "grams"] {
        let Some(before) = food["ingredients"][at][key].as_f64() else {
            continue;
        };
        let after = before * factor;
        food["ingredients"][at][key] = after.into();
        if let Some(total) = food[key].as_f64() {
            food[key] = (total + after - before).max(0.0).into();
        }
    }
    if new == 0.0
        && let Some(list) = food["ingredients"].as_array_mut()
    {
        list.remove(at);
    }
}

impl Modal for FoodSheet {
    fn typing(&self) -> bool {
        self.editing.is_some() || self.ask.is_some()
    }

    fn paste(&mut self, _app: &mut App, text: &str) -> bool {
        if let Some(input) = self
            .ask
            .as_mut()
            .or(self.editing.as_mut().map(|(_, input)| input))
        {
            input.insert(text);
        }
        true
    }

    fn closed(&mut self, app: &mut App) {
        if let State::Working {
            task: Some(task), ..
        } = &self.state
            && !task.is_finished()
        {
            task.abort();
            app.waiting = app.waiting.saturating_sub(1);
        }
    }

    fn key(&mut self, app: &mut App, key: KeyEvent) -> Flow {
        if key.code == KeyCode::Char('s') && key.modifiers.contains(KeyModifiers::CONTROL) {
            return self.save(app);
        }
        if let Some(input) = &mut self.ask {
            match key.code {
                KeyCode::Esc => self.ask = None,
                KeyCode::Enter => {
                    let text = self.ask.take().map(|input| input.text).unwrap_or_default();
                    self.correct(app, text);
                }
                _ => {
                    input.key(key);
                }
            }
            return Flow::Keep;
        }
        if let Some((_, input)) = &mut self.editing {
            match key.code {
                KeyCode::Esc => self.editing = None,
                KeyCode::Enter => self.commit(app),
                KeyCode::Tab | KeyCode::Down | KeyCode::Up | KeyCode::BackTab => {
                    self.commit(app);
                    return Flow::Ignored;
                }
                _ => {
                    input.key(key);
                }
            }
            return Flow::Keep;
        }
        if !matches!(self.state, State::Ready) || self.foods.is_empty() {
            return Flow::Ignored;
        }
        match key.code {
            KeyCode::Char('+' | '=') => self.step(1.0),
            KeyCode::Char('-') => self.step(-1.0),
            KeyCode::Char('m') => {
                let at = MEALS
                    .iter()
                    .position(|meal| *meal == self.meal)
                    .unwrap_or(3);
                self.meal = MEALS[(at + 1) % 4].into();
                self.changed = true;
            }
            KeyCode::Char('e') if self.id.is_none() => self.ask = Some(Input::default()),
            KeyCode::Char('d' | 'x') | KeyCode::Delete if self.id.is_none() => {
                return self.drop_food();
            }
            KeyCode::Char('d') | KeyCode::Delete => {
                let (id, name) = (
                    self.id.clone().unwrap_or_default(),
                    self.foods[0]["name"].as_str().unwrap_or("").to_string(),
                );
                logs::delete_food(app, &id, &name);
                return Flow::Close;
            }
            KeyCode::Char(c) if c.is_ascii_digit() => {
                // Typing a number on a chosen row starts changing it.
                app.sheets.last_mut().map(|slot: &mut Slot| slot.sel);
                return Flow::Ignored;
            }
            _ => return Flow::Ignored,
        }
        Flow::Keep
    }

    fn draw(&mut self, app: &mut App, ui: &mut Ui, area: Rect) {
        let p = ui.p;
        // An entry of the diary, until something is changed here.
        if let Some(id) = self
            .id
            .clone()
            .filter(|_| !self.changed && self.editing.is_none())
        {
            let food = app.view("food", json!({ "id": id }));
            if food["ok"] == false {
                self.state = State::Failed(problem(&food));
            } else if food["name"].is_string() || food["food"].is_object() {
                let food = if food["food"].is_object() {
                    food["food"].clone()
                } else {
                    (*food).clone()
                };
                self.meal = food["meal"].as_str().unwrap_or("snack").into();
                if let Some(at) = food["at"].as_str() {
                    self.date = food["date"]
                        .as_str()
                        .unwrap_or_else(|| at.get(..10).unwrap_or(at))
                        .into();
                    self.time = food["time"]
                        .as_str()
                        .map(str::to_string)
                        .or_else(|| at.get(11..16).map(str::to_string));
                }
                self.foods = vec![food];
                self.state = State::Ready;
            }
        }
        let title = match (&self.id, &self.state) {
            (Some(_), _) => t!("Food"),
            (_, State::Working { .. }) => self.request.clone(),
            _ if self.date > today() => t!("Plan for {}", crate::format::day_name(&self.date)),
            _ => t!("Check and log"),
        };
        let title = if title.is_empty() {
            t!("Looking at your photo")
        } else {
            title
        };
        let many = self.foods.len() > 1;
        let working = matches!(self.state, State::Working { .. });
        let w = if working {
            64
        } else if many || !self.shots.is_empty() {
            112
        } else {
            84
        };
        let h = if working {
            24
        } else {
            area.height.saturating_sub(2).min(40)
        };
        let side = match (&self.state, self.id.is_some()) {
            (State::Ready, false) => format!(
                "{} · {}",
                meal_name(&self.meal),
                crate::format::day_name(&self.date)
            ),
            _ => t!("Esc closes"),
        };
        let inside = ui.sheet(area, w, h, &title, &side);
        match &self.state {
            State::Working { text, fact, .. } => {
                let (text, fact) = (text.clone(), fact.clone());
                thinking(
                    app,
                    ui,
                    Rect::new(inside.x, inside.y, inside.width, inside.height - 1),
                    &text,
                    &fact,
                );
                buttons(
                    ui,
                    inside.right(),
                    inside.bottom() - 1,
                    vec![(t!("Cancel"), Kind::Soft, Box::new(App::close))],
                );
                return;
            }
            State::Failed(text) => {
                let rows = ui.wrap(inside.x + 1, inside.y, inside.width - 2, text, fg(p.text));
                if self.id.is_none() {
                    let (request, date) = (self.request.clone(), self.date.clone());
                    let again = request.clone();
                    buttons(
                        ui,
                        inside.right(),
                        inside.y + rows + 1,
                        vec![
                            (
                                t!("Try again"),
                                Kind::Primary,
                                Box::new(move |app| {
                                    let mut shots = vec![];
                                    app.with::<Self>(|sheet, _| {
                                        shots = std::mem::take(&mut sheet.shots);
                                        Flow::Close
                                    });
                                    estimate(app, again.clone(), shots);
                                }),
                            ),
                            (
                                t!("Enter it myself"),
                                Kind::Soft,
                                Box::new(move |app| {
                                    app.close();
                                    logs::manual(app, &request, &date);
                                }),
                            ),
                            (t!("Close"), Kind::Soft, Box::new(App::close)),
                        ],
                    );
                }
                return;
            }
            State::Ready => {}
        }
        if self.foods.is_empty() {
            ui.text(
                inside.x + 1,
                inside.y,
                inside.width,
                &format!("{} {}", ui.spinner(), t!("Opening")),
                fg(p.muted),
            );
            return;
        }
        self.buttons(app, ui, inside);
        let mut body = Rect::new(inside.x, inside.y, inside.width, inside.height - 2);
        if let Some(input) = &self.ask {
            let y = body.y;
            ui.put(body.x + 1, y, "✦", bold(p.accent));
            ui.field(
                body.x + 3,
                y,
                body.width - 5,
                input,
                &t!("What should change? Such as: it was 200 g, without butter"),
                true,
                false,
                bold(p.text),
            );
            body = Rect::new(body.x, y + 2, body.width, body.height - 2);
        }
        if let Some(question) = self.question.clone() {
            let rows = ui.wrap(
                body.x + 1,
                body.y,
                body.width - 2,
                &question,
                bold(p.orange),
            );
            body = Rect::new(
                body.x,
                body.y + rows + 1,
                body.width,
                body.height.saturating_sub(rows + 1),
            );
        }
        let shot = self
            .shots
            .first()
            .filter(|shot| app.pictures.has(&shot.key) && app.prefs.pictures && !p.flat)
            .map(|shot| shot.key.clone());
        if many || shot.is_some() {
            if inside.width >= 90 {
                let left = 36;
                let mut top = body.y;
                if let Some(key) = shot {
                    let high = 11.min(body.height / 2);
                    app.pictures
                        .places
                        .push((Rect::new(body.x + 1, top, left - 3, high), key));
                    top += high + 1;
                }
                ui.page(
                    "review-list",
                    Rect::new(body.x, top, left, body.bottom() - top),
                    p.card,
                    |ui, w| if many { self.list(app, ui, w) } else { 0 },
                );
                for y in body.y..body.bottom() {
                    ui.put(body.x + left, y, "│", fg(mix(p.line, p.card, 0.7)));
                }
                body = Rect::new(
                    body.x + left + 1,
                    body.y,
                    body.width - left - 1,
                    body.height,
                );
            } else if many {
                let high = (self.foods.len() as u16 * 3).min(body.height / 3).max(3);
                ui.page(
                    "review-list",
                    Rect::new(body.x, body.y, body.width, high),
                    p.card,
                    |ui, w| self.list(app, ui, w),
                );
                ui.line(body.x + 1, body.y + high, body.width - 2);
                body = Rect::new(
                    body.x,
                    body.y + high + 1,
                    body.width,
                    body.height.saturating_sub(high + 1),
                );
            }
        }
        let key = format!("food-{}", self.at);
        ui.page(&key, body, p.card, |ui, w| self.details(app, ui, w));
    }
}

/// Opens an entry of the diary.
pub fn open(app: &mut App, id: &str) {
    app.scroll.retain(|key, _| !key.starts_with("food-"));
    app.anim.forget("sheet-");
    let date = app.date();
    app.open(FoodSheet {
        id: Some(id.into()),
        ..FoodSheet::blank(date)
    });
}

/// Asks the AI what was eaten, then shows it to check.
pub fn estimate(app: &mut App, text: String, shots: Vec<Shot>) {
    app.scroll.retain(|key, _| !key.starts_with("food-"));
    app.anim.forget("sheet-");
    let mut sheet = FoodSheet::blank(app.date());
    (sheet.request, sheet.shots) = (text.clone(), shots);
    sheet.source = if sheet.shots.is_empty() {
        "textInput"
    } else {
        "snapFood"
    };
    let request = FoodRequest {
        text: (!text.trim().is_empty()).then_some(text),
        photos: sheet.shots.iter().map(|shot| shot.photo.clone()).collect(),
        kind: "auto".into(),
        context: json!({ "meal": sheet.meal, "date": sheet.date }),
    };
    let start = if sheet.shots.is_empty() {
        t!("Working out the numbers")
    } else {
        t!("Looking at your photo")
    };
    sheet.working(start, None);
    let turn = sheet.turn;
    let (events, mut heard) = mpsc::channel(32);
    let tx = app.tx.clone();
    tokio::spawn(async move {
        while let Some(event) = heard.recv().await {
            let AiEvent::Progress { text } = event else {
                continue;
            };
            let _ = tx.send(Box::new(move |app: &mut App| {
                app.with::<FoodSheet>(|sheet, _| {
                    if let State::Working { text: shown, .. } = &mut sheet.state {
                        *shown = text;
                    }
                    Flow::Keep
                });
            }));
        }
    });
    let ai = app.ai.clone();
    app.waiting += 1;
    let task = app.spawn(
        async move { ai.analyze_food(request, Some(events)).await },
        move |app, answer| {
            app.waiting = app.waiting.saturating_sub(1);
            app.with::<FoodSheet>(|sheet, _| {
                if sheet.turn != turn {
                    return Flow::Keep;
                }
                let foods = answer["foods"].as_array().cloned().unwrap_or_default();
                sheet.question = answer["question"]
                    .as_str()
                    .filter(|text| !text.is_empty())
                    .map(str::to_string);
                sheet.state = if answer["ok"] == false {
                    State::Failed(problem(&answer))
                } else if foods.is_empty() {
                    State::Failed(
                        sheet
                            .question
                            .take()
                            .unwrap_or_else(|| t!("No food was found in that")),
                    )
                } else {
                    State::Ready
                };
                sheet.foods = foods;
                Flow::Keep
            });
        },
    );
    if let State::Working { task: place, .. } = &mut sheet.state {
        *place = Some(task);
    }
    app.open(sheet);
}

/// Without an AI the food can still be found or typed in.
pub fn no_ai(app: &mut App, text: &str) {
    let (a, b, date) = (text.to_string(), text.to_string(), app.date());
    let items = vec![
        Pick::new(
            t!("Look in foods you know and reference foods"),
            move |app| super::library::open(app, &a),
        )
        .sign("⌕"),
        Pick::new(t!("Enter the numbers myself"), move |app| {
            logs::manual(app, &b, &date)
        })
        .sign("✎"),
        Pick::new(t!("Connect an AI"), |app| {
            crate::screens::settings::open(app, "ai")
        })
        .sign("✦")
        .sub(t!("some are free, or use a program you have")),
    ];
    app.open(Picker::new(t!("No AI is connected yet"), items, 0));
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_new_amount_scales_everything_known() {
        let mut food = json!({ "name": "Eggs", "calories": 140, "protein": 12, "carbs": null, "fat": 10, "grams": 100,
            "serving": { "amount": 2, "unit": "large" }, "nutrients": { "sodium": 140 },
            "ingredients": [{ "name": "Egg", "grams": 100, "calories": 140 }] });
        scale(&mut food, 1.5);
        assert_eq!(food["calories"], 210.0);
        assert_eq!(food["serving"]["amount"], 3.0);
        assert_eq!(food["nutrients"]["sodium"], 210.0);
        assert!(food["carbs"].is_null());
        change_ingredient(&mut food, 0, 100.0);
        assert_eq!(food["calories"], 140.0);
        assert_eq!(serving(&food), "3 large");
    }
}
