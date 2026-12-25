//! A sheet with fields. It stays open with what was typed until the diary has taken it.
use std::sync::Arc;

use crossterm::event::{KeyCode, KeyEvent, KeyModifiers};
use fud_types::{Value, t};
use ratatui::layout::Rect;
use serde_json::Map;

use crate::{
    app::{App, Flow, Modal, buttons, problem},
    format::number,
    text::{Input, width, wrap},
    theme::{bold, fg},
    ui::{Kind, Ui},
};

pub enum Is {
    Text,
    Secret,
    Number(String),
    Choice(Vec<(Value, String)>, usize),
    Toggle(bool),
}

pub struct Field {
    pub key: String,
    pub label: String,
    pub is: Is,
    pub input: Input,
    pub hint: String,
    pub note: String,
}

pub fn text(key: &str, label: String, value: &str) -> Field {
    Field {
        key: key.into(),
        label,
        is: Is::Text,
        input: Input::new(value),
        hint: String::new(),
        note: String::new(),
    }
}

pub fn secret(key: &str, label: String) -> Field {
    Field {
        is: Is::Secret,
        ..text(key, label, "")
    }
}

pub fn amount(key: &str, label: String, unit: &str, value: Option<f64>) -> Field {
    let shown = value.map_or(String::new(), |value| crate::format::short(value, 2));
    Field {
        is: Is::Number(unit.into()),
        ..text(key, label, &shown)
    }
}

pub fn choice(key: &str, label: String, options: Vec<(Value, String)>, on: &Value) -> Field {
    let at = options
        .iter()
        .position(|option| option.0 == *on)
        .unwrap_or(0);
    Field {
        is: Is::Choice(options, at),
        ..text(key, label, "")
    }
}

pub fn toggle(key: &str, label: String, on: bool) -> Field {
    Field {
        is: Is::Toggle(on),
        ..text(key, label, "")
    }
}

impl Field {
    pub fn hint(mut self, hint: String) -> Self {
        self.hint = hint;
        self
    }

    pub fn note(mut self, note: String) -> Self {
        self.note = note;
        self
    }

    pub fn value(&self) -> Value {
        match &self.is {
            Is::Text | Is::Secret => self.input.text.trim().into(),
            Is::Number(_) => number(&self.input.text).map_or(Value::Null, Value::from),
            Is::Choice(options, at) => options
                .get(*at)
                .map_or(Value::Null, |option| option.0.clone()),
            Is::Toggle(on) => (*on).into(),
        }
    }

    /// True when the key was used.
    pub fn key(&mut self, key: KeyEvent) -> bool {
        let step = match key.code {
            KeyCode::Left => -1,
            KeyCode::Right | KeyCode::Char(' ') => 1,
            _ => 0,
        };
        match &mut self.is {
            Is::Choice(options, at) => {
                if step == 0 {
                    // The first letter picks a choice.
                    let KeyCode::Char(letter) = key.code else {
                        return false;
                    };
                    let starts = |i: &usize| {
                        options[*i]
                            .1
                            .to_lowercase()
                            .starts_with(letter.to_ascii_lowercase())
                    };
                    let count = options.len();
                    if let Some(found) = (1..=count).map(|by| (*at + by) % count).find(starts) {
                        *at = found;
                    }
                    return true;
                }
                *at = (*at as i32 + step).rem_euclid(options.len().max(1) as i32) as usize;
                true
            }
            Is::Toggle(on) => {
                if step != 0 {
                    *on = !*on;
                }
                step != 0
            }
            Is::Number(_) => match key.code {
                KeyCode::Char(c)
                    if key.modifiers.is_empty() && !(c.is_ascii_digit() || ".,-:/".contains(c)) =>
                {
                    true
                }
                _ => self.input.key(key),
            },
            Is::Text | Is::Secret => self.input.key(key),
        }
    }

    /// Draws the field in a row and says how many rows it took.
    pub fn draw(&self, ui: &mut Ui, x: u16, y: u16, w: u16, label: u16, chosen: bool) -> u16 {
        let p = ui.p;
        ui.text(
            x,
            y,
            label - 1,
            &self.label,
            if chosen { bold(p.text) } else { fg(p.muted) },
        );
        let (left, room) = (x + label, w - label);
        let edge = if chosen { p.accent } else { p.line };
        match &self.is {
            Is::Choice(options, at) => {
                let total: u16 = options.iter().map(|option| width(&option.1) + 3).sum();
                if options.len() <= 6 && total < room {
                    let mut at_x = left;
                    for (i, (_, name)) in options.iter().enumerate() {
                        let on = i == *at;
                        let wide = width(name) + 2;
                        if on && !p.flat {
                            let tone = if chosen {
                                p.accent
                            } else {
                                crate::theme::mix(p.accent, p.card, 0.55)
                            };
                            ui.put(at_x, y, "▐", fg(tone));
                            ui.text(at_x + 1, y, wide, name, bold(p.on_accent).bg(tone));
                            ui.put(at_x + wide - 1, y, "▌", fg(tone));
                        } else {
                            ui.text(
                                at_x,
                                y,
                                wide,
                                &if on {
                                    format!("[{name}]")
                                } else {
                                    format!(" {name} ")
                                },
                                if on { bold(p.accent) } else { fg(p.muted) },
                            );
                        }
                        at_x += wide + 1;
                    }
                } else {
                    let name = options.get(*at).map_or("", |option| option.1.as_str());
                    ui.spans(
                        left,
                        y,
                        room,
                        &[("‹ ", bold(edge)), (name, bold(p.text)), (" ›", bold(edge))],
                    );
                }
            }
            Is::Toggle(on) => {
                if p.flat {
                    ui.text(
                        left,
                        y,
                        room,
                        if *on { "[x]" } else { "[ ]" },
                        bold(if chosen { p.accent } else { p.text }),
                    );
                } else {
                    toggle_at(ui, left, y, *on, chosen);
                }
            }
            is => {
                if !p.flat {
                    ui.fill(Rect::new(left, y, room, 1), p.card2);
                }
                ui.put(left, y, "▎", bold(edge));
                let unit = if let Is::Number(unit) = is {
                    unit.as_str()
                } else {
                    ""
                };
                let side = if unit.is_empty() { 0 } else { width(unit) + 1 };
                let style = bold(p.text);
                let style = if p.flat { style } else { style.bg(p.card2) };
                ui.field(
                    left + 2,
                    y,
                    room.saturating_sub(3 + side),
                    &self.input,
                    &self.hint,
                    chosen,
                    matches!(is, Is::Secret),
                    style,
                );
                let mut unit_style = fg(p.muted);
                if !p.flat {
                    unit_style = unit_style.bg(p.card2);
                }
                ui.right(left + room - 1, y, side, unit, unit_style);
            }
        }
        let mut rows = 1;
        if !self.note.is_empty() {
            rows += ui.wrap(left, y + 1, room, &self.note, fg(p.faint));
        }
        rows
    }
}

pub fn toggle_at(ui: &mut Ui, x: u16, y: u16, on: bool, chosen: bool) {
    let p = ui.p;
    if p.flat {
        ui.text(
            x,
            y,
            3,
            if on { "[x]" } else { "[ ]" },
            bold(if chosen { p.accent } else { p.text }),
        );
        return;
    }
    // Thin, so switches in rows under each other stay apart.
    for i in 0..5 {
        ui.put(x + i, y, "━", bold(if on { p.accent } else { p.line }));
    }
    ui.put(
        x + if on { 4 } else { 0 },
        y,
        "●",
        bold(if on { p.accent } else { p.muted }),
    );
    if chosen {
        ui.put(x + 6, y, "◂", bold(p.accent));
    }
}

/// What to do with a finished form.
pub enum Then {
    Close,
    Problem(String),
    /// An action of the phone (`true`) or the computer, and what to say after.
    Run {
        call: bool,
        name: String,
        args: Value,
        after: After,
    },
}

type After = Box<dyn FnOnce(&mut App, &Value) + Send>;
type Submit = Arc<dyn Fn(&mut App, &Map<String, Value>) -> Then + Send + Sync>;

pub struct Form {
    pub title: String,
    pub intro: String,
    pub fields: Vec<Field>,
    pub button: String,
    pub submit: Submit,
    pub error: String,
    pub busy: bool,
    id: u64,
}

static NEXT: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(1);

impl Form {
    pub fn new(
        title: String,
        button: String,
        fields: Vec<Field>,
        submit: impl Fn(&mut App, &Map<String, Value>) -> Then + Send + Sync + 'static,
    ) -> Self {
        let id = NEXT.fetch_add(1, std::sync::atomic::Ordering::Relaxed);
        Self {
            title,
            intro: String::new(),
            fields,
            button,
            submit: Arc::new(submit),
            error: String::new(),
            busy: false,
            id,
        }
    }

    pub fn intro(mut self, intro: String) -> Self {
        self.intro = intro;
        self
    }

    pub fn save(&mut self, app: &mut App) -> Flow {
        if self.busy {
            return Flow::Keep;
        }
        let wrong = self.fields.iter().find(|field| {
            matches!(field.is, Is::Number(_))
                && !field.input.text.trim().is_empty()
                && field.value().is_null()
        });
        if let Some(field) = wrong {
            self.error = t!("{} needs a number", field.label);
            return Flow::Keep;
        }
        let values: Map<String, Value> = self
            .fields
            .iter()
            .map(|field| (field.key.clone(), field.value()))
            .collect();
        self.error.clear();
        match (self.submit.clone())(app, &values) {
            Then::Close => Flow::Close,
            Then::Problem(text) => {
                self.error = text;
                Flow::Keep
            }
            Then::Run {
                call,
                name,
                args,
                after,
            } => {
                self.busy = true;
                app.waiting += 1;
                let (diary, id) = (app.diary.clone(), self.id);
                app.spawn(
                    async move {
                        if call {
                            diary.call(&name, args).await
                        } else {
                            diary.act(&name, args).await
                        }
                    },
                    move |app, answer| {
                        app.waiting = app.waiting.saturating_sub(1);
                        app.refresh();
                        if answer["ok"] == false {
                            let mut found = false;
                            app.with::<Form>(|form, _| {
                                if form.id == id {
                                    (form.busy, form.error, found) =
                                        (false, problem(&answer), true);
                                }
                                Flow::Keep
                            });
                            if !found {
                                app.bad(problem(&answer));
                            }
                            return;
                        }
                        app.with::<Form>(|form, _| {
                            if form.id == id {
                                Flow::Close
                            } else {
                                Flow::Keep
                            }
                        });
                        after(app, &answer);
                    },
                );
                Flow::Keep
            }
        }
    }
}

impl Modal for Form {
    fn typing(&self) -> bool {
        true
    }

    fn paste(&mut self, app: &mut App, text: &str) -> bool {
        let at = app.sheets.last().map_or(0, |slot| slot.sel);
        if let Some(field) = self.fields.get_mut(at) {
            field.input.insert(text.trim());
        }
        true
    }

    fn key(&mut self, app: &mut App, key: KeyEvent) -> Flow {
        let at = app.sheets.last().map_or(0, |slot| slot.sel);
        if key.code == KeyCode::Char('s') && key.modifiers.contains(KeyModifiers::CONTROL) {
            return self.save(app);
        }
        let count = self.fields.len();
        let Some(field) = self.fields.get_mut(at) else {
            return Flow::Ignored;
        };
        if key.code == KeyCode::Enter {
            if at + 1 == count {
                return self.save(app);
            }
            if let Some(slot) = app.sheets.last_mut() {
                slot.sel += 1;
            }
            return Flow::Keep;
        }
        if field.key(key) {
            Flow::Keep
        } else {
            Flow::Ignored
        }
    }

    fn draw(&mut self, _app: &mut App, ui: &mut Ui, area: Rect) {
        let p = ui.p;
        let label = self
            .fields
            .iter()
            .map(|field| width(&field.label))
            .max()
            .unwrap_or(0)
            .clamp(8, 20)
            + 2;
        let w = 66.min(area.width - 2);
        let room = w - 6;
        let intro = if self.intro.is_empty() {
            0
        } else {
            wrap(&self.intro, room).len() as u16 + 1
        };
        let notes: u16 = self
            .fields
            .iter()
            .map(|field| {
                if field.note.is_empty() {
                    0
                } else {
                    wrap(&field.note, room - label).len() as u16
                }
            })
            .sum();
        let count = self.fields.len() as u16;
        let airy = count * 2 + notes + intro + 8 <= area.height;
        let error = if self.error.is_empty() {
            0
        } else {
            wrap(&self.error, room).len() as u16 + 1
        };
        let h = count * if airy { 2 } else { 1 } + notes + intro + error + 6;
        let inside = ui.sheet(area, w, h, &self.title, "");
        let body = Rect::new(
            inside.x + 1,
            inside.y,
            inside.width - 1,
            inside.height.saturating_sub(2),
        );
        let fields = &self.fields;
        let (intro_text, error_text) = (&self.intro, &self.error);
        ui.page("form", body, p.card, |ui, _| {
            let mut y = 0;
            if intro > 0 {
                y += ui.wrap(0, 0, room, intro_text, fg(p.muted)) + 1;
            }
            for (i, field) in fields.iter().enumerate() {
                let chosen = ui.item(Rect::new(0, y, room, 1), move |app| {
                    app.with::<Form>(|form, _| {
                        if let Some(Field {
                            is: Is::Toggle(on), ..
                        }) = form.fields.get_mut(i)
                        {
                            *on = !*on;
                        } else if let Some(Field {
                            is: Is::Choice(options, at),
                            ..
                        }) = form.fields.get_mut(i)
                        {
                            *at = (*at + 1) % options.len().max(1);
                        }
                        Flow::Keep
                    });
                });
                y += field.draw(ui, 0, y, room, label, chosen) + u16::from(airy);
            }
            if error > 0 {
                y += ui.wrap(0, y, room, error_text, bold(p.red));
            }
            y
        });
        let label = if self.busy {
            format!("{} {}", ui.spinner(), self.button)
        } else {
            self.button.clone()
        };
        buttons(
            ui,
            inside.right(),
            inside.bottom() - 1,
            vec![
                (t!("Cancel"), Kind::Soft, Box::new(App::close)),
                (
                    label,
                    Kind::Primary,
                    Box::new(|app| app.with::<Form>(|form, app| form.save(app))),
                ),
            ],
        );
    }

    fn closed(&mut self, _app: &mut App) {}
}
