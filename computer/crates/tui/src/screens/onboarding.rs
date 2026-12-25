//! The first minutes: who you are, where you want to go, the plan, and an AI. A connected phone skips it.
use crossterm::event::{KeyCode, KeyEvent, KeyModifiers};
use fud_types::{Value, json, t};
use ratatui::layout::Rect;

use crate::{
    app::{App, Flow, Modal, problem},
    format::{Units, day, number, thousands, today},
    screens::settings::{activities, height_from, rates},
    sheets::{
        form::{Field, Is, amount, choice, text},
        link,
    },
    text::{width, wrap},
    theme::{bold, fg},
    ui::{Kind, MASCOT_SIZE, Ui},
};

#[derive(Clone, Copy, PartialEq, Debug)]
enum Step {
    Welcome,
    You,
    Goal,
    Plan,
    Ai,
}

pub struct Onboarding {
    step: Step,
    you: Vec<Field>,
    goal: Vec<Field>,
    calories: Field,
    error: String,
    saving: bool,
}

impl Default for Onboarding {
    fn default() -> Self {
        let sexes = vec![("male".into(), t!("Male")), ("female".into(), t!("Female"))];
        let systems = vec![
            ("metric".into(), t!("kg, cm, ml")),
            ("imperial".into(), t!("lb, ft, oz")),
        ];
        Self {
            step: Step::Welcome,
            you: vec![
                choice("units", t!("Units"), systems, &Value::Null),
                text("name", t!("Name"), "").hint(t!("if you like")),
                choice("sex", t!("Sex"), sexes, &Value::Null)
                    .note(t!("The calorie formula needs it")),
                text("birthday", t!("Birthday"), "").hint(t!("1995-06-30")),
                text("height", t!("Height"), "").hint(t!("175")),
                amount("weight", t!("Weight"), "kg", None),
                amount("fat", t!("Body fat"), "%", None).hint(t!("if you know it")),
            ],
            goal: vec![
                choice(
                    "goal",
                    t!("I want to"),
                    vec![
                        ("lose".into(), t!("Lose weight")),
                        ("maintain".into(), t!("Stay")),
                        ("gain".into(), t!("Gain weight")),
                    ],
                    &Value::Null,
                ),
                amount("target", t!("Goal weight"), "kg", None),
                choice(
                    "rate",
                    t!("Each week"),
                    rates(&Units::default()),
                    &0.5.into(),
                ),
                choice("activity", t!("Activity"), activities(), &"light".into()),
            ],
            calories: amount("calories", t!("Calories"), "kcal", None),
            error: String::new(),
            saving: false,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Plan {
    pub maintenance: i64,
    pub calories: i64,
    pub protein: i64,
    pub carbs: i64,
    pub fat: i64,
}

/// The formula of shared/nutrition-goals. The diary works it out again when the profile is saved.
#[allow(clippy::too_many_arguments)]
pub fn plan(
    kg: f64,
    cm: f64,
    age: i64,
    male: bool,
    fat: Option<f64>,
    activity: &str,
    goal: &str,
    rate: f64,
) -> Plan {
    let base = match fat {
        Some(fat) => 370.0 + 21.6 * (1.0 - fat / 100.0) * kg,
        None => 10.0 * kg + 6.25 * cm - 5.0 * age as f64 + if male { 5.0 } else { -161.0 },
    };
    let (factor, protein) = match activity {
        "sedentary" => (1.2, 0.8),
        "light" => (1.375, 1.2),
        "moderate" => (1.465, 1.6),
        "active" => (1.55, 1.8),
        "veryActive" => (1.725, 2.0),
        _ => (1.9, 2.2),
    };
    let maintenance = (base * factor) as i64;
    let daily = (rate * 7700.0 / 7.0) as i64;
    let calories = maintenance
        + if goal == "lose" {
            -daily
        } else if goal == "gain" {
            daily
        } else {
            0
        };
    let protein = ((protein + if goal == "lose" { 0.2 } else { 0.0 }) * kg) as i64;
    let fat = (0.6 * kg) as i64;
    Plan {
        maintenance,
        calories,
        protein,
        carbs: ((calories - protein * 4 - fat * 9) / 4).max(0),
        fat,
    }
}

impl Onboarding {
    fn units(&self) -> Units {
        let imperial = self.you[0].value() == "imperial";
        Units {
            lb: imperial,
            ftin: imperial,
            oz: imperial,
            kj: false,
        }
    }

    fn values(&self) -> Result<Value, String> {
        let units = self.units();
        let birthday = self.you[3].input.text.trim();
        let born = chrono::NaiveDate::parse_from_str(birthday, "%Y-%m-%d")
            .map_err(|_| t!("Write your birthday as year, month and day, such as 1995-06-30"))?;
        let age = day(&today())
            .years_since(born)
            .filter(|age| (1..=120).contains(age))
            .ok_or_else(|| t!("Check your birthday"))?;
        let cm = height_from(&self.you[4].input.text, &units)
            .filter(|cm| (100.0..=250.0).contains(cm))
            .ok_or_else(|| {
                if units.ftin {
                    t!("Write your height, such as 5'11")
                } else {
                    t!("Write your height in cm, such as 175")
                }
            })?;
        let kg = number(&self.you[5].input.text)
            .map(|shown| units.kg_from(shown))
            .filter(|kg| (20.0..=500.0).contains(kg))
            .ok_or_else(|| t!("Write your weight"))?;
        let fat = self.you[6].value();
        if fat.as_f64().is_some_and(|fat| !(2.0..=75.0).contains(&fat))
            || (fat.is_null() && !self.you[6].input.text.trim().is_empty())
        {
            return Err(t!("Body fat is between 2 and 75 %, or leave it empty"));
        }
        let tenth = |value: f64| (value * 10.0).round() / 10.0;
        Ok(
            json!({ "name": self.you[1].value(), "sex": self.you[2].value(), "birthday": born.to_string(), "age": age, "height_cm": tenth(cm), "weight_kg": tenth(kg), "body_fat_percent": fat }),
        )
    }

    fn goal_values(&self, you: &Value) -> Result<Value, String> {
        let goal = self.goal[0].value();
        if goal == "maintain" {
            return Ok(json!({ "goal": goal, "activity_level": self.goal[3].value() }));
        }
        let kg = you["weight_kg"].as_f64().unwrap_or(0.0);
        let target = number(&self.goal[1].input.text)
            .map(|shown| (self.units().kg_from(shown) * 10.0).round() / 10.0);
        let target = target.filter(|target| {
            *target >= 20.0
                && if goal == "lose" {
                    *target < kg
                } else {
                    *target > kg
                }
        });
        let now = self.units().weight(kg);
        let target = target.ok_or_else(|| {
            if goal == "lose" {
                t!("The goal weight has to be below {now}")
            } else {
                t!("The goal weight has to be above {now}")
            }
        })?;
        Ok(
            json!({ "goal": goal, "goal_weight_kg": target, "weekly_change_kg": self.goal[2].value(), "activity_level": self.goal[3].value() }),
        )
    }

    fn plan(&self) -> Option<Plan> {
        let you = self.values().ok()?;
        let goal = self.goal_values(&you).ok()?;
        let number = |value: &Value| value.as_f64().unwrap_or(0.0);
        Some(plan(
            number(&you["weight_kg"]),
            number(&you["height_cm"]),
            you["age"].as_i64().unwrap_or(30),
            you["sex"] == "male",
            you["body_fat_percent"].as_f64(),
            goal["activity_level"].as_str().unwrap_or("light"),
            goal["goal"].as_str().unwrap_or("maintain"),
            goal["weekly_change_kg"].as_f64().unwrap_or(0.5),
        ))
    }

    fn next(&mut self, app: &mut App) -> Flow {
        self.error.clear();
        let problem = match self.step {
            Step::You => self.values().err(),
            Step::Goal => self.values().and_then(|you| self.goal_values(&you)).err(),
            _ => None,
        };
        if let Some(problem) = problem {
            self.error = problem;
            return Flow::Keep;
        }
        let step = match self.step {
            Step::Welcome => Step::You,
            Step::You => {
                let units = self.units();
                if let Is::Choice(options, _) = &mut self.goal[2].is {
                    *options = rates(&units);
                }
                self.goal[1].is = Is::Number(units.weight_unit().into());
                Step::Goal
            }
            Step::Goal => {
                self.calories.input.set("");
                Step::Plan
            }
            Step::Plan => {
                self.save(app);
                return Flow::Keep;
            }
            Step::Ai => return Flow::Close,
        };
        self.go(app, step);
        Flow::Keep
    }

    fn go(&mut self, app: &mut App, step: Step) {
        (self.step, app.reveal) = (step, true);
        app.scroll.remove("onboarding");
        app.anim.forget("plan-");
        if let Some(slot) = app.sheets.last_mut() {
            slot.sel = 0;
        }
    }

    fn back(&mut self, app: &mut App) {
        self.error.clear();
        let step = match self.step {
            Step::Goal => Step::You,
            Step::Plan => Step::Goal,
            _ => Step::Welcome,
        };
        self.go(app, step);
    }

    fn save(&mut self, app: &mut App) {
        if self.saving {
            return;
        }
        let Ok(mut profile) = self.values() else {
            return;
        };
        let Ok(goal) = self.goal_values(&profile) else {
            return;
        };
        if let (Some(profile), Value::Object(goal)) = (profile.as_object_mut(), goal) {
            profile.remove("age");
            profile.extend(goal);
        }
        let mut args = json!({ "profile": profile, "units": if self.units().lb { "imperial" } else { "metric" } });
        let own = self.calories.input.text.trim();
        if !own.is_empty() {
            match number(own).filter(|kcal| (800.0..=10_000.0).contains(kcal)) {
                Some(kcal) => args["goals"] = json!({ "calories": kcal.round() }),
                None => {
                    self.error = t!("Calories have to be between 800 and 10,000");
                    return;
                }
            }
        }
        self.saving = true;
        let diary = app.diary.clone();
        app.spawn(
            async move { diary.act("onboard", args).await },
            |app, answer| {
                app.refresh();
                app.with::<Onboarding>(|sheet, app| {
                    sheet.saving = false;
                    if answer["ok"] == false {
                        sheet.error = problem(&answer);
                    } else {
                        sheet.go(app, Step::Ai);
                    }
                    Flow::Keep
                });
            },
        );
    }

    fn fields(&mut self) -> Option<&mut Vec<Field>> {
        match self.step {
            Step::You => Some(&mut self.you),
            Step::Goal => Some(&mut self.goal),
            _ => None,
        }
    }
}

fn step(app: &mut App) {
    app.with::<Onboarding>(|sheet, app| sheet.next(app));
}

fn back(app: &mut App) {
    app.with::<Onboarding>(|sheet, app| {
        sheet.back(app);
        Flow::Keep
    });
}

impl Modal for Onboarding {
    fn full(&self) -> bool {
        true
    }

    fn typing(&self) -> bool {
        matches!(self.step, Step::You | Step::Goal | Step::Plan)
    }

    fn paste(&mut self, app: &mut App, text: &str) -> bool {
        let at = app.sheets.last().map_or(0, |slot| slot.sel);
        if let Some(field) = self.fields().and_then(|fields| fields.get_mut(at)) {
            field.input.insert(text.trim());
        }
        true
    }

    fn key(&mut self, app: &mut App, key: KeyEvent) -> Flow {
        let at = app.sheets.last().map_or(0, |slot| slot.sel);
        let ctrl = key.modifiers.contains(KeyModifiers::CONTROL);
        match key.code {
            KeyCode::Esc if self.step == Step::Ai => return Flow::Close,
            KeyCode::Esc => {
                self.back(app);
                return Flow::Keep;
            }
            KeyCode::Char('q') if self.step == Step::Welcome && !ctrl => {
                app.quit = true;
                return Flow::Keep;
            }
            _ => {}
        }
        if self.step == Step::Plan && at == 0 && !matches!(key.code, KeyCode::Enter) {
            return if self.calories.key(key) {
                Flow::Keep
            } else {
                Flow::Ignored
            };
        }
        if self.step == Step::Plan && at == 0 {
            return self.next(app);
        }
        let hidden = self.step == Step::Goal && self.goal[0].value() == "maintain";
        let Some(fields) = self.fields() else {
            return Flow::Ignored;
        };
        // Fields that don't apply aren't on screen, so the places move up.
        let real = if hidden && at >= 1 { at + 2 } else { at };
        let count = fields.len() - if hidden { 2 } else { 0 };
        let Some(field) = fields.get_mut(real) else {
            return Flow::Ignored;
        };
        if key.code == KeyCode::Enter {
            if at + 1 == count {
                return self.next(app);
            }
            if let Some(slot) = app.sheets.last_mut() {
                slot.sel += 1;
            }
            return Flow::Keep;
        }
        let used = field.key(key);
        if self.step == Step::You && at == 0 {
            let units = self.units();
            self.you[4].hint = if units.ftin {
                "5'11".into()
            } else {
                "175".into()
            };
            self.you[5].is = Is::Number(units.weight_unit().into());
        }
        if used { Flow::Keep } else { Flow::Ignored }
    }

    fn draw(&mut self, app: &mut App, ui: &mut Ui, area: Rect) {
        let p = ui.p;
        ui.fill(area, p.bg);
        ui.place = area;
        // Not spread over a tall window.
        let h = if self.step == Step::Welcome {
            area.height
        } else {
            area.height.min(if self.step == Step::Ai { 22 } else { 30 })
        };
        let area = Rect::new(area.x, area.y + (area.height - h) / 3, area.width, h);
        let w = 72.min(area.width - 4);
        let x = area.x + (area.width - w) / 2;
        if self.step == Step::Welcome {
            return welcome(ui, area);
        }
        let number = self.step as usize;
        let tall = area.height >= 30;
        let top = area.y + if tall { 2 } else { 0 };
        for i in 1..=4 {
            let each = w / 4;
            let on = i <= number;
            for column in 0..each - 1 {
                ui.put(
                    x + (i - 1) as u16 * each + column,
                    top,
                    "━",
                    bold(if on { p.accent } else { p.line }),
                );
            }
        }
        let (title, about) = match self.step {
            Step::You => (
                t!("About you"),
                t!("It stays on this computer. The AI gets only what a question needs."),
            ),
            Step::Goal => (t!("Where to?"), t!("Slow and steady is easier to keep up.")),
            Step::Plan => (
                t!("Your plan"),
                t!("An estimate to start with. It can learn from your diary later."),
            ),
            _ => (
                t!("Bring your own AI"),
                t!("It works out the numbers of a meal or photo, and is your Coach."),
            ),
        };
        ui.text(x, top + 2, w, &title, bold(p.text));
        ui.text(x, top + 3, w, &about, fg(p.muted));
        let body = Rect::new(x, top + 5, w, area.bottom().saturating_sub(top + 9));
        let low = area.bottom() - 2;
        if self.step == Step::Ai {
            return self.ai(app, ui, body, low);
        }
        let label = 14;
        let error = self.error.clone();
        if self.step == Step::Plan {
            let Some(plan) = self.plan() else { return };
            let own = crate::format::number(&self.calories.input.text);
            ui.page("onboarding", body, p.bg, |ui, w| {
                let shown = ui
                    .anim
                    .get("plan-kcal", own.unwrap_or(plan.calories as f64));
                let wide = body.height >= 18;
                let h = if wide { 17 } else { 12 };
                ui.card(Rect::new(0, 0, w, h));
                let digits = thousands(shown);
                let gauge = if wide { 44 } else { 0 };
                let mut y = 1;
                if wide {
                    let part = ui.anim.get("plan-part", 1.0);
                    ui.gauge((w - gauge) / 2, 1, gauge, part, p.accent, p.card);
                    ui.center(0, 6, w, &t!("CALORIES A DAY"), fg(p.muted));
                    y = 8;
                }
                let long = Ui::digits_width(&digits, true);
                ui.digits((w - long) / 2, y, &digits, true, p.accent);
                y += 4;
                ui.center(
                    0,
                    y + u16::from(!wide),
                    w,
                    &t!(
                        "{} would keep your weight",
                        thousands(plan.maintenance as f64)
                    ),
                    fg(p.muted),
                );
                y += 2;
                for (i, (name, grams)) in [
                    (t!("Protein"), plan.protein),
                    (t!("Carbs"), plan.carbs),
                    (t!("Fat"), plan.fat),
                ]
                .into_iter()
                .enumerate()
                {
                    let each = w / 3;
                    ui.center(
                        i as u16 * each,
                        y,
                        each,
                        &format!("{grams} g"),
                        bold(p.text),
                    );
                    ui.center(i as u16 * each, y + 1, each, &name, fg(p.muted));
                }
                let y = h + 1;
                ui.p.card = p.bg;
                let chosen = ui.item(Rect::new(0, y, w, 1), |_| {});
                let mut field = Field {
                    input: self.calories.input.clone(),
                    hint: t!("keep {}", thousands(plan.calories as f64)),
                    ..amount("", t!("Your own"), "kcal", None)
                };
                field.note = t!("A goal from a doctor or dietitian goes here");
                let used = field.draw(ui, 0, y, w, label, chosen);
                ui.p.card = p.card;
                y + used
                    + if error.is_empty() {
                        0
                    } else {
                        ui.wrap(0, y + used, w, &error, bold(p.red))
                    }
            });
        } else {
            let hidden = self.step == Step::Goal && self.goal[0].value() == "maintain";
            let fields = if self.step == Step::You {
                &self.you
            } else {
                &self.goal
            };
            let airy = body.height >= fields.len() as u16 * 2 + 5;
            ui.page("onboarding", body, p.bg, |ui, w| {
                let shown: Vec<&Field> = fields
                    .iter()
                    .enumerate()
                    .filter(|(i, _)| !(hidden && matches!(i, 1 | 2)))
                    .map(|(_, field)| field)
                    .collect();
                let notes: u16 = shown
                    .iter()
                    .map(|field| {
                        if field.note.is_empty() {
                            0
                        } else {
                            wrap(&field.note, w - 6 - label).len() as u16
                        }
                    })
                    .sum();
                let h =
                    shown.len() as u16 * if airy { 2 } else { 1 } + notes + 1 + u16::from(!airy);
                ui.card(Rect::new(0, 0, w, h));
                let mut y = 1;
                for (i, field) in shown.iter().enumerate() {
                    let chosen = ui.item(Rect::new(1, y, w - 2, 1), move |app| {
                        app.with::<Onboarding>(|sheet, _| {
                            if let Some(Is::Choice(options, at)) = sheet
                                .fields()
                                .and_then(|fields| fields.get_mut(i))
                                .map(|field| &mut field.is)
                            {
                                *at = (*at + 1) % options.len().max(1);
                            }
                            Flow::Keep
                        });
                    });
                    if chosen {
                        ui.put(1, y, "▎", bold(p.accent));
                    }
                    y += field.draw(ui, 3, y, w - 6, label, chosen) + u16::from(airy);
                }
                h + if error.is_empty() {
                    0
                } else {
                    ui.wrap(1, h, w - 2, &error, bold(p.red))
                }
            });
        }
        let name = match self.step {
            Step::Plan if self.saving => t!("Saving"),
            Step::Plan => t!("Start with this plan"),
            _ => t!("Continue"),
        };
        let wide = width(&name) + 4;
        ui.button(x + w - wide, low, &name, Kind::Primary, step);
        ui.button(x, low, &t!("Back"), Kind::Soft, back);
        ui.center(x, low, w, &t!("Tab next   ← → choose"), fg(p.faint));
    }
}

fn welcome(ui: &mut Ui, area: Rect) {
    let p = ui.p;
    let mascot = area.height >= 25;
    let h = 13 + if mascot { MASCOT_SIZE.1 } else { 0 };
    let mut y = area.y + area.height.saturating_sub(h) / 2;
    if mascot {
        let grown = ui.anim.get("welcome", 1.0);
        let drop = ((1.0 - grown) * 3.0).round() as u16;
        ui.mascot(
            area.x + (area.width - MASCOT_SIZE.0) / 2,
            y.saturating_sub(drop),
            false,
        );
        y += MASCOT_SIZE.1 + 1;
    }
    ui.center(area.x, y, area.width, "Fud AI", bold(p.accent));
    ui.center(
        area.x,
        y + 2,
        area.width,
        &t!("Type what you ate. See what's left for dinner."),
        bold(p.text),
    );
    ui.center(
        area.x,
        y + 3,
        area.width,
        &t!("Free and open source. Your diary stays on this computer."),
        fg(p.muted),
    );
    let (a, b) = (t!("Set up here"), t!("I have Fud AI on my phone"));
    let wide = width(&a) + width(&b) + 10;
    let x = area.x + (area.width - wide) / 2;
    let used = ui.button(x, y + 6, &a, Kind::Primary, step);
    ui.button(x + used + 2, y + 6, &b, Kind::Soft, link::connect);
    ui.center(
        area.x,
        y + 8,
        area.width,
        &t!("With the phone connected both show the same diary"),
        fg(p.faint),
    );
    ui.center(
        area.x,
        area.bottom() - 1,
        area.width,
        &t!("← → choose   Enter   q quit"),
        fg(p.faint),
    );
}

impl Onboarding {
    fn ai(&self, app: &mut App, ui: &mut Ui, area: Rect, low: u16) {
        let p = ui.p;
        let status = app.ai_view("status");
        let answer = app.ai_view("providers");
        let ready = status["ready"] == true;
        let all = answer
            .as_array()
            .or(answer["providers"].as_array())
            .cloned()
            .unwrap_or_default();
        let found: Vec<String> = all
            .iter()
            .filter(|one| {
                matches!(one["kind"].as_str(), Some("program" | "local")) && one["ready"] == true
            })
            .filter_map(|one| one["name"].as_str().map(str::to_string))
            .collect();
        ui.card(Rect::new(area.x, area.y, area.width, 9));
        let (x, w) = (area.x + 3, area.width - 6);
        if ready {
            let name = status["name"]
                .as_str()
                .or(status["provider"].as_str())
                .unwrap_or("AI")
                .to_string();
            ui.spans(
                x,
                area.y + 1,
                w,
                &[
                    ("✓ ", bold(p.green)),
                    (&t!("{name} is connected"), bold(p.text)),
                ],
            );
            ui.wrap(
                x,
                area.y + 3,
                w,
                &t!("Everything is ready. You can add a backup or change the model in Settings."),
                fg(p.muted),
            );
        } else {
            let more = answer.is_null() || crate::app::still_looking(&answer);
            app.spins |= more;
            let line = if more && found.is_empty() {
                t!("Looking for one on this computer")
            } else if found.is_empty() {
                t!("A free Google Gemini key is a good start")
            } else {
                t!("Found here: {}", found.join(", "))
            };
            ui.spans(
                x,
                area.y + 1,
                w,
                &[
                    (if more { ui.spinner() } else { "✦" }, bold(p.accent)),
                    (" ", bold(p.accent)),
                    (&line, bold(p.text)),
                ],
            );
            let text = t!(
                "Use a program you already have such as Claude Code or Codex, a free key, or a model that runs on this computer. Without one you can still search reference foods and enter numbers yourself."
            );
            ui.wrap(x, area.y + 3, w, &text, fg(p.muted));
        }
        let (a, b) = (
            if ready {
                t!("Start")
            } else {
                t!("Choose an AI")
            },
            if ready { t!("Change it") } else { t!("Later") },
        );
        let used = ui.button(area.x, low, &a, Kind::Primary, move |app| {
            if ready {
                step(app)
            } else {
                super::settings::ai(app)
            }
        });
        ui.button(area.x + used + 1, low, &b, Kind::Soft, move |app| {
            if ready {
                super::settings::ai(app)
            } else {
                step(app)
            }
        });
        ui.button(
            area.x + used + width(&b) + 6,
            low,
            &t!("Connect my phone"),
            Kind::Plain,
            link::connect,
        );
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// The same examples as the tests of both phone apps.
    #[test]
    fn plans_like_the_phone() {
        let file = concat!(
            env!("CARGO_MANIFEST_DIR"),
            "/../../../shared/nutrition-goals/examples.json"
        );
        let all: Vec<Value> =
            serde_json::from_str(&std::fs::read_to_string(file).unwrap()).unwrap();
        assert!(all.len() > 5);
        // Onboarding has no numbers of one's own yet.
        for one in all.iter().filter(|one| one["customCalories"].is_null()) {
            let found = plan(
                one["weightKg"].as_f64().unwrap(),
                one["heightCm"].as_f64().unwrap(),
                one["age"].as_i64().unwrap(),
                one["gender"] == "male",
                one["bodyFatPercentage"].as_f64().map(|fat| fat * 100.0),
                one["activityLevel"].as_str().unwrap(),
                one["goal"].as_str().unwrap(),
                one["weeklyChangeKg"].as_f64().unwrap_or(0.5),
            );
            let number = |key: &str| one[key].as_i64().unwrap();
            let wanted = Plan {
                maintenance: one["tdee"].as_f64().unwrap() as i64,
                calories: number("calories"),
                protein: number("protein"),
                carbs: number("carbs"),
                fat: number("fat"),
            };
            assert_eq!(found, wanted, "{}", one["name"]);
        }
    }
}
