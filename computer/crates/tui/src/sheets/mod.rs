//! What opens on top of a screen: questions, forms, lists, help and the commands.
pub mod commands;
pub mod food;
pub mod form;
pub mod library;
pub mod link;
pub mod logs;
pub mod nutrition;
pub mod picker;

use fud_types::t;
use ratatui::layout::Rect;

use crate::{
    app::{App, Flow, Modal, buttons},
    text::wrap,
    theme::{bold, fg},
    ui::{Act, Kind, Ui},
};

pub struct Slot {
    pub sheet: Option<Box<dyn Modal>>,
    pub sel: usize,
    pub place: (i32, i32, i32, i32),
}

impl Slot {
    pub fn new(sheet: Box<dyn Modal>) -> Self {
        Self {
            sheet: Some(sheet),
            sel: 0,
            place: (0, 0, 0, 0),
        }
    }
}

pub struct Confirm {
    pub title: String,
    pub text: String,
    pub button: String,
    pub run: Act,
}

impl Modal for Confirm {
    fn draw(&mut self, _app: &mut App, ui: &mut Ui, area: Rect) {
        let w = 54.min(area.width - 2);
        let rows = wrap(&self.text, w - 6).len() as u16;
        let inside = ui.sheet(area, w, rows + 7, &self.title, "");
        ui.wrap(
            inside.x + 1,
            inside.y,
            inside.width - 2,
            &self.text,
            fg(ui.p.muted),
        );
        let run = self.run.clone();
        let label = self.button.clone();
        buttons(
            ui,
            inside.right(),
            inside.y + rows + 1,
            vec![
                (
                    label,
                    Kind::Danger,
                    Box::new(move |app| {
                        app.close();
                        run(app);
                    }),
                ),
                (t!("Cancel"), Kind::Soft, Box::new(App::close)),
            ],
        );
    }

    fn key(&mut self, _app: &mut App, key: crossterm::event::KeyEvent) -> Flow {
        match key.code {
            crossterm::event::KeyCode::Char('n') => Flow::Close,
            _ => Flow::Ignored,
        }
    }
}

/// Longer text to read, such as what an import did.
pub struct Note {
    pub title: String,
    pub text: String,
}

impl Modal for Note {
    fn draw(&mut self, _app: &mut App, ui: &mut Ui, area: Rect) {
        let w = 72.min(area.width - 2);
        let rows = wrap(&self.text, w - 8).len() as u16;
        let inside = ui.sheet(area, w, rows + 7, &self.title, &t!("Esc closes"));
        let text = self.text.clone();
        ui.page(
            "note",
            Rect::new(inside.x + 1, inside.y, inside.width - 1, inside.height - 2),
            ui.p.card,
            |ui, w| ui.wrap(0, 0, w - 2, &text, fg(ui.p.text)),
        );
        buttons(
            ui,
            inside.right(),
            inside.bottom() - 1,
            vec![(t!("Done"), Kind::Primary, Box::new(App::close))],
        );
    }
}

pub struct Help;

impl Modal for Help {
    fn draw(&mut self, _app: &mut App, ui: &mut Ui, area: Rect) {
        let groups: Vec<(String, Vec<(&str, String)>)> = vec![
            (
                t!("Anywhere"),
                vec![
                    ("Ctrl+K", t!("Find a command, a screen or a food")),
                    (
                        "1–6, Alt+1–6",
                        t!("Home, Progress, Health, Coach, Workouts, Settings"),
                    ),
                    ("↑ ↓ ← →, h j k l", t!("Move")),
                    ("Tab, Shift+Tab", t!("Next, previous")),
                    ("Enter, Space", t!("Open or press")),
                    ("Esc", t!("Close, or stop typing")),
                    ("Ctrl+Z, u", t!("Undo the last change")),
                    ("PgUp, PgDn, g, G", t!("Scroll")),
                    ("Ctrl+C, q", t!("Quit")),
                ],
            ),
            (
                t!("Home"),
                vec![
                    ("type, Enter", t!("Estimate what you ate")),
                    ("/", t!("Commands, such as /water 500")),
                    (
                        "Ctrl+V",
                        t!("Add a copied photo. You can also drop a photo here"),
                    ),
                    (
                        "Ctrl+A, a",
                        t!("Add food: recent, favorites, reference foods"),
                    ),
                    ("← →, [ ], t", t!("Earlier, later, today")),
                    (
                        "d  c  m  f  r",
                        t!("Delete, copy, move, favorite, log again"),
                    ),
                    ("w  n  e", t!("Water, nutrition, manual entry")),
                    ("i", t!("Back to the input line")),
                ],
            ),
            (
                t!("Coach"),
                vec![
                    ("Enter", t!("Send")),
                    ("Ctrl+N", t!("New chat")),
                    ("Ctrl+T", t!("Chats")),
                    ("Esc", t!("Stop the answer")),
                ],
            ),
            (
                t!("Workouts"),
                vec![
                    ("a", t!("Add an exercise from the library")),
                    ("s", t!("Add a set like the last one")),
                    ("Space", t!("Mark a set as done")),
                    ("p", t!("Plans")),
                    ("b", t!("Estimate the burn")),
                ],
            ),
            (
                t!("Progress"),
                vec![
                    ("- +", t!("Shorter, longer range")),
                    ("[ ]", t!("Earlier, later")),
                    ("w", t!("Log weight")),
                ],
            ),
        ];
        let inside = ui.sheet(area, 78, 44, &t!("Keys"), &t!("Esc closes"));
        ui.page("help", inside, ui.p.card, |ui, w| {
            let p = ui.p;
            let mut y = 0;
            let left = 19.min(w / 3);
            for (title, rows) in &groups {
                ui.text(1, y, w, title, bold(p.accent));
                y += 1;
                for (key, what) in rows {
                    ui.text(1, y, left, key, bold(p.text));
                    y += ui.wrap(1 + left, y, w - left - 3, what, fg(p.muted));
                }
                y += 1;
            }
            ui.wrap(
                1,
                y,
                w - 3,
                &t!("Click and scroll work too. Animations can be turned off in Settings."),
                fg(p.faint),
            ) + y
        });
    }

    fn key(&mut self, _app: &mut App, key: crossterm::event::KeyEvent) -> Flow {
        if key.code == crossterm::event::KeyCode::Char('?') {
            Flow::Close
        } else {
            Flow::Ignored
        }
    }
}

/// A spinner with a few words, in the middle.
pub fn thinking(app: &mut App, ui: &mut Ui, area: Rect, text: &str, detail: &str) {
    let p = ui.p;
    let show = app.prefs.mascot && area.height >= 19 && area.width >= 30;
    let mut y = area.y + area.height.saturating_sub(if show { 18 } else { 4 }) / 2;
    if show {
        let bob = if ui.anim.on && ui.tick % 12 < 6 { 0 } else { 1 };
        ui.mascot(
            area.x + (area.width - 20) / 2,
            y + bob,
            ui.anim.on && ui.tick % 26 < 2,
        );
        y += 14;
    }
    let line = format!("{} {text}", ui.spinner());
    ui.center(area.x, y, area.width, &line, bold(p.text));
    let w = area.width.min(60);
    for (i, row) in wrap(detail, w).iter().take(3).enumerate() {
        ui.center(area.x, y + 2 + i as u16, area.width, row, fg(p.muted));
    }
}
