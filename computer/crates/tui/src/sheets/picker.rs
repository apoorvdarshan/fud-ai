//! A list to choose from, narrowed by typing.
use std::sync::Arc;

use crossterm::event::{KeyCode, KeyEvent};
use fud_types::{Value, t};
use ratatui::{layout::Rect, style::Color};

use crate::{
    app::{App, Flow, Modal},
    text::{Input, fuzzy, width},
    theme::{bold, fg},
    ui::{Act, Ui},
};

pub struct Pick {
    pub sign: String,
    pub sign_color: Option<Color>,
    pub title: String,
    pub sub: String,
    pub side: String,
    /// Still being looked at: its sign turns.
    pub busy: bool,
    pub act: Act,
}

/// Makes the rows from `providers()` and `status()` of the AI.
pub type Rows = Arc<dyn Fn(&App, &Value, &Value) -> Vec<Pick> + Send + Sync>;

impl Pick {
    pub fn new(title: impl Into<String>, act: impl Fn(&mut App) + Send + Sync + 'static) -> Self {
        Self {
            sign: String::new(),
            sign_color: None,
            title: title.into(),
            sub: String::new(),
            side: String::new(),
            busy: false,
            act: Arc::new(act),
        }
    }
    pub fn sub(mut self, sub: impl Into<String>) -> Self {
        self.sub = sub.into();
        self
    }
    pub fn side(mut self, side: impl Into<String>) -> Self {
        self.side = side.into();
        self
    }
    pub fn sign(mut self, sign: impl Into<String>) -> Self {
        self.sign = sign.into();
        self
    }
    pub fn color(mut self, color: Color) -> Self {
        self.sign_color = Some(color);
        self
    }
}

pub struct Picker {
    pub title: String,
    pub hint: String,
    pub items: Vec<Pick>,
    pub input: Input,
    pub at: usize,
    /// Rows that come from the AI and change while it still looks around.
    rows: Option<(Rows, Arc<Value>)>,
}

impl Picker {
    pub fn of_ai(title: String, rows: Rows) -> Self {
        Self {
            rows: Some((rows, Arc::new(Value::Null))),
            ..Self::new(title, vec![], 0)
        }
    }

    /// Takes over new answers. What is on screen keeps its place. True while more is to come.
    fn update(&mut self, app: &mut App) -> bool {
        let Some((rows, seen)) = &mut self.rows else {
            return false;
        };
        let (answer, status) = (app.ai_view("providers"), app.ai_view("status"));
        if answer.is_null() || status.is_null() {
            return true;
        }
        if !Arc::ptr_eq(&answer, seen) {
            *seen = answer.clone();
            let mut items = rows(app, &answer, &status);
            items.sort_by_key(|item| {
                self.items
                    .iter()
                    .position(|old| old.title == item.title)
                    .unwrap_or(usize::MAX)
            });
            self.items = items;
        }
        crate::app::still_looking(&answer)
    }

    pub fn new(title: String, items: Vec<Pick>, at: usize) -> Self {
        Self {
            title,
            hint: t!("Type to find"),
            items,
            input: Input::default(),
            at,
            rows: None,
        }
    }

    fn found(&self) -> Vec<usize> {
        if self.input.text.trim().is_empty() {
            return (0..self.items.len()).collect();
        }
        let mut found: Vec<(i32, usize)> = self
            .items
            .iter()
            .enumerate()
            .filter_map(|(i, item)| {
                Some((
                    -fuzzy(&self.input.text, &format!("{} {}", item.title, item.sub))?,
                    i,
                ))
            })
            .collect();
        found.sort();
        found.into_iter().map(|(_, i)| i).collect()
    }
}

/// One row of a list, with its look when chosen.
pub fn row(ui: &mut Ui, y: u16, w: u16, item: &Pick, chosen: bool) {
    let p = ui.p;
    ui.choose(Rect::new(0, y, w - 1, 1), chosen);
    let mut x = 2;
    let back = |style: ratatui::style::Style| {
        if chosen && !p.flat {
            style.bg(p.card2)
        } else {
            style
        }
    };
    if !item.sign.is_empty() {
        let sign = if item.busy { ui.spinner() } else { &item.sign };
        ui.text(
            x,
            y,
            2,
            sign,
            back(bold(item.sign_color.unwrap_or(p.accent))),
        );
        x += 3;
    }
    let side = width(&item.side);
    let room = w.saturating_sub(x + side + 4);
    let used = ui.text(x, y, room, &item.title, back(bold(p.text)));
    if used + 4 < room {
        ui.text(
            x + used + 2,
            y,
            room - used - 2,
            &item.sub,
            back(fg(p.muted)),
        );
    }
    ui.right(w - 3, y, side, &item.side, back(fg(p.muted)));
}

impl Modal for Picker {
    fn typing(&self) -> bool {
        true
    }

    fn paste(&mut self, _app: &mut App, text: &str) -> bool {
        self.input.insert(text);
        self.at = 0;
        true
    }

    fn key(&mut self, app: &mut App, key: KeyEvent) -> Flow {
        let found = self.found();
        match key.code {
            KeyCode::Down | KeyCode::Tab => self.at = (self.at + 1) % found.len().max(1),
            KeyCode::Up | KeyCode::BackTab => {
                self.at = (self.at + found.len().max(1) - 1) % found.len().max(1)
            }
            KeyCode::PageDown => self.at = (self.at + 10).min(found.len().saturating_sub(1)),
            KeyCode::PageUp => self.at = self.at.saturating_sub(10),
            KeyCode::Enter => {
                let Some(act) = found.get(self.at).map(|i| self.items[*i].act.clone()) else {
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
        if let Some(slot) = app.sheets.last_mut() {
            slot.sel = self.at;
        }
        Flow::Keep
    }

    fn draw(&mut self, app: &mut App, ui: &mut Ui, area: Rect) {
        let p = ui.p;
        let more = self.update(app);
        app.spins |= more;
        let found = self.found();
        let many = self.items.len() > 7;
        let h = self.items.len() as u16 + if many { 6 } else { 4 };
        let inside = ui.sheet(
            area,
            64,
            h.max(7),
            &self.title,
            &if more {
                t!("{} Looking around", ui.spinner())
            } else {
                String::new()
            },
        );
        let mut top = inside.y;
        if many {
            ui.put(inside.x + 1, top, "›", bold(p.accent));
            let hint = self.hint.clone();
            ui.field(
                inside.x + 3,
                top,
                inside.width - 5,
                &self.input,
                &hint,
                true,
                false,
                bold(p.text),
            );
            top += 2;
        }
        ui.sel = Some(self.at);
        if let Some(slot) = app.sheets.last_mut() {
            slot.sel = self.at;
        }
        let items = &self.items;
        ui.page(
            "picker",
            Rect::new(inside.x, top, inside.width, inside.bottom() - top),
            p.card,
            |ui, w| {
                if found.is_empty() && !(more && items.is_empty()) {
                    ui.text(2, 0, w - 4, &t!("Nothing found"), fg(p.muted));
                }
                for (line, i) in found.iter().enumerate() {
                    let act = items[*i].act.clone();
                    let chosen = ui.item(Rect::new(0, line as u16, w, 1), move |app| {
                        app.close();
                        act(app);
                    });
                    row(ui, line as u16, w, &items[*i], chosen);
                }
                found.len() as u16
            },
        );
    }
}
