//! The state of the app, what it asks the diary and the AI, and where keys and clicks go.
use std::{
    any::Any,
    collections::HashMap,
    future::Future,
    sync::Arc,
    time::{Duration, Instant},
};

use crossterm::event::{
    Event, KeyCode, KeyEvent, KeyEventKind, KeyModifiers, MouseButton, MouseEventKind,
};
use fud_types::{Assistant, Diary, Value, json, t};
use ratatui::{buffer::Buffer, layout::Rect};
use tokio::{sync::mpsc, task::AbortHandle};

use crate::{
    format::{Units, today},
    photo::{Pictures, Shot},
    prefs::Prefs,
    screens,
    sheets::{Confirm, Help, Slot, commands},
    text::Input,
    theme::{Depth, Pal, bold, fg, mix},
    ui::{Anim, Hit, Kind, MASCOT_SIZE, Push, Thing, Ui},
};

pub type Msg = Box<dyn FnOnce(&mut App) + Send>;

#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash)]
pub enum Screen {
    Home,
    Progress,
    Health,
    Coach,
    Workouts,
    Settings,
}

impl Screen {
    pub const ALL: [Self; 6] = [
        Self::Home,
        Self::Progress,
        Self::Health,
        Self::Coach,
        Self::Workouts,
        Self::Settings,
    ];

    pub fn name(self) -> String {
        match self {
            Self::Home => t!("Home"),
            Self::Progress => t!("Progress"),
            Self::Health => t!("Health"),
            Self::Coach => t!("Coach"),
            Self::Workouts => t!("Workouts"),
            Self::Settings => t!("Settings"),
        }
    }
}

pub enum Flow {
    Keep,
    Close,
    Ignored,
}

/// A sheet on top of the screen.
pub trait Modal: Any + Send {
    fn draw(&mut self, app: &mut App, ui: &mut Ui, area: Rect);
    fn key(&mut self, _app: &mut App, _key: KeyEvent) -> Flow {
        Flow::Ignored
    }
    fn paste(&mut self, _app: &mut App, _text: &str) -> bool {
        false
    }
    /// Letters are typed into it, so they are no shortcuts.
    fn typing(&self) -> bool {
        false
    }
    /// Covers the whole window and stays when clicked beside.
    fn full(&self) -> bool {
        false
    }
    fn closed(&mut self, _app: &mut App) {}
}

struct Seen {
    value: Arc<Value>,
    stale: bool,
    loading: bool,
    wanted: u64,
}

pub struct Toast {
    pub text: String,
    pub undo: bool,
    pub bad: bool,
    pub until: Instant,
}

pub struct App {
    pub diary: Arc<dyn Diary>,
    pub ai: Arc<dyn Assistant>,
    pub tx: mpsc::UnboundedSender<Msg>,
    pub depth: Depth,
    pub terminal_is_light: bool,
    pub pal: Pal,
    pub units: Units,
    pub prefs: Prefs,
    pub screen: Screen,
    /// The day on screen, `None` for today, so it moves on at midnight.
    pub day: Option<String>,
    pub sheets: Vec<Slot>,
    pub sel: HashMap<Screen, usize>,
    pub hits: Vec<Hit>,
    pub wheels: Vec<(Rect, String)>,
    pub scroll: HashMap<String, i32>,
    pub anim: Anim,
    pub reveal: bool,
    pub entry: Input,
    pub shots: Vec<Shot>,
    pub suggested: usize,
    /// The input line has the keyboard.
    pub typing: bool,
    /// The screens are on top instead of beside.
    pub narrow: bool,
    pub toast: Option<Toast>,
    pub quit: bool,
    pub tick: u64,
    /// Something is being waited for, so the spinner turns.
    pub waiting: usize,
    pub live: bool,
    /// A spinner that has nothing to do with `waiting` is on screen.
    pub spins: bool,
    pub size: Rect,
    pub cursor: Option<(u16, u16)>,
    pub pictures: Pictures,
    pub progress: screens::progress::Progress,
    pub coach: screens::coach::Coach,
    pub workouts: screens::workouts::Workouts,
    pub settings: screens::settings::Settings,
    pub onboarding_seen: bool,
    cache: HashMap<String, Seen>,
    frame: u64,
    /// Views asked for that have nothing to show yet.
    pub missing: usize,
}

impl App {
    pub fn new(
        diary: Arc<dyn Diary>,
        ai: Arc<dyn Assistant>,
        tx: mpsc::UnboundedSender<Msg>,
        depth: Depth,
    ) -> Self {
        let prefs = Prefs::load();
        Self {
            diary,
            ai,
            tx,
            depth,
            terminal_is_light: false,
            pal: Pal::new(&Value::Null, false, depth),
            units: Units::default(),
            anim: Anim {
                on: prefs.animations,
                ..Anim::default()
            },
            prefs,
            screen: Screen::Home,
            day: None,
            sheets: vec![],
            sel: HashMap::new(),
            hits: vec![],
            wheels: vec![],
            scroll: HashMap::new(),
            reveal: false,
            entry: Input::default(),
            shots: vec![],
            suggested: 0,
            typing: true,
            narrow: false,
            toast: None,
            quit: false,
            tick: 0,
            waiting: 0,
            live: false,
            spins: false,
            size: Rect::default(),
            cursor: None,
            pictures: Pictures::default(),
            progress: Default::default(),
            coach: Default::default(),
            workouts: Default::default(),
            settings: Default::default(),
            onboarding_seen: false,
            cache: HashMap::new(),
            frame: 0,
            missing: 0,
        }
    }

    pub fn date(&self) -> String {
        self.day.clone().unwrap_or_else(today)
    }

    pub fn set_date(&mut self, date: String) {
        self.day = (date != today()).then_some(date);
        self.scroll.remove("home");
    }

    // Asking

    /// What the diary last said, asked again in the background when something changed.
    pub fn view(&mut self, name: &str, args: Value) -> Arc<Value> {
        let key = format!("{name} {args}");
        let frame = self.frame;
        let seen = self.cache.entry(key.clone()).or_insert_with(|| Seen {
            value: Arc::new(Value::Null),
            stale: true,
            loading: false,
            wanted: 0,
        });
        seen.wanted = frame;
        let value = seen.value.clone();
        if value.is_null() {
            self.missing += 1;
        }
        if seen.stale && !seen.loading {
            (seen.stale, seen.loading) = (false, true);
            let (diary, asked) = (self.diary.clone(), name.to_string());
            self.spawn(
                async move { diary.view(&asked, args).await },
                move |app, value| {
                    if let Some(seen) = app.cache.get_mut(&key) {
                        seen.loading = false;
                        seen.value = Arc::new(value);
                    }
                },
            );
        }
        value
    }

    pub fn ai_view(&mut self, name: &'static str) -> Arc<Value> {
        let key = format!("ai.{name}");
        let frame = self.frame;
        let seen = self.cache.entry(key.clone()).or_insert_with(|| Seen {
            value: Arc::new(Value::Null),
            stale: true,
            loading: false,
            wanted: 0,
        });
        seen.wanted = frame;
        let value = seen.value.clone();
        if seen.stale && !seen.loading {
            (seen.stale, seen.loading) = (false, true);
            let ai = self.ai.clone();
            self.spawn(
                async move {
                    if name == "providers" {
                        ai.providers().await
                    } else {
                        ai.status().await
                    }
                },
                move |app, value| {
                    let more = name == "providers" && still_looking(&value);
                    if let Some(seen) = app.cache.get_mut(&key) {
                        (seen.loading, seen.value) = (false, Arc::new(value));
                    }
                    if more {
                        // Only asked again when it is still on screen by then.
                        app.spawn(
                            tokio::time::sleep(Duration::from_secs(1)),
                            move |app, ()| {
                                if let Some(seen) = app.cache.get_mut(&key) {
                                    seen.stale = true;
                                }
                            },
                        );
                    }
                },
            );
        }
        value
    }

    /// Something changed: ask again for what is on screen, forget the rest.
    pub fn refresh(&mut self) {
        let frame = self.frame;
        self.cache
            .retain(|_, seen| seen.loading || seen.wanted + 3 >= frame);
        for seen in self.cache.values_mut() {
            seen.stale = true;
        }
    }

    pub fn spawn<T: Send + 'static>(
        &self,
        work: impl Future<Output = T> + Send + 'static,
        then: impl FnOnce(&mut App, T) + Send + 'static,
    ) -> AbortHandle {
        let tx = self.tx.clone();
        tokio::spawn(async move {
            let value = work.await;
            let _ = tx.send(Box::new(move |app| then(app, value)));
        })
        .abort_handle()
    }

    /// Runs an action of the diary, then `then` with its answer. Failures are shown.
    pub fn act(
        &mut self,
        name: &str,
        args: Value,
        then: impl FnOnce(&mut App, &Value) + Send + 'static,
    ) {
        let (diary, name) = (self.diary.clone(), name.to_string());
        self.spawn(
            async move { diary.act(&name, args).await },
            move |app, value| app.answered(value, then),
        );
    }

    /// The same for one of the phone's actions.
    pub fn call(
        &mut self,
        name: &str,
        args: Value,
        then: impl FnOnce(&mut App, &Value) + Send + 'static,
    ) {
        let (diary, name) = (self.diary.clone(), name.to_string());
        self.spawn(
            async move { diary.call(&name, args).await },
            move |app, value| app.answered(value, then),
        );
    }

    fn answered(&mut self, value: Value, then: impl FnOnce(&mut App, &Value)) {
        self.refresh();
        if value["ok"] == false {
            self.bad(problem(&value));
        } else {
            then(self, &value);
        }
    }

    pub fn say(&mut self, text: impl Into<String>) {
        self.toast = Some(Toast {
            text: text.into(),
            undo: false,
            bad: false,
            until: Instant::now() + Duration::from_secs(4),
        });
    }

    pub fn say_undo(&mut self, text: impl Into<String>) {
        self.toast = Some(Toast {
            text: text.into(),
            undo: true,
            bad: false,
            until: Instant::now() + Duration::from_secs(8),
        });
    }

    pub fn bad(&mut self, text: impl Into<String>) {
        self.toast = Some(Toast {
            text: text.into(),
            undo: false,
            bad: true,
            until: Instant::now() + Duration::from_secs(7),
        });
    }

    pub fn undo(&mut self) {
        self.act("undo", json!({}), |app, answer| {
            let what = answer["message"]
                .as_str()
                .map_or_else(|| t!("Undone"), str::to_string);
            app.say(what);
        });
    }

    // Sheets

    pub fn open(&mut self, sheet: impl Modal) {
        self.reveal = true;
        self.sheets.push(Slot::new(Box::new(sheet)));
    }

    pub fn close(&mut self) {
        if let Some(slot) = self.sheets.pop()
            && let Some(mut sheet) = slot.sheet
        {
            sheet.closed(self);
        }
    }

    pub fn close_all(&mut self) {
        while !self.sheets.is_empty() {
            self.close();
        }
    }

    /// Runs `with` on the topmost sheet of this type.
    pub fn with<T: Modal>(&mut self, with: impl FnOnce(&mut T, &mut App) -> Flow) {
        let found = self.sheets.iter().rposition(|slot| {
            slot.sheet
                .as_ref()
                .is_some_and(|sheet| (&**sheet as &dyn Any).is::<T>())
        });
        let Some(at) = found else { return };
        let Some(mut sheet) = self.sheets[at].sheet.take() else {
            return;
        };
        let flow = match (&mut *sheet as &mut dyn Any).downcast_mut::<T>() {
            Some(inner) => with(inner, self),
            None => Flow::Keep,
        };
        self.settle(at, sheet, flow);
    }

    fn settle(&mut self, at: usize, mut sheet: Box<dyn Modal>, flow: Flow) {
        if at >= self.sheets.len() {
            return;
        }
        if matches!(flow, Flow::Close) {
            self.sheets.remove(at);
            sheet.closed(self);
        } else {
            self.sheets[at].sheet = Some(sheet);
        }
    }

    pub fn confirm(
        &mut self,
        title: String,
        text: String,
        button: String,
        run: impl Fn(&mut App) + Send + Sync + 'static,
    ) {
        self.open(Confirm {
            title,
            text,
            button,
            run: Arc::new(run),
        });
    }

    pub fn go(&mut self, screen: Screen) {
        self.close_all();
        if self.screen != screen {
            self.screen = screen;
            self.anim.forget("");
        }
        self.typing = matches!(screen, Screen::Home | Screen::Coach);
        self.reveal = true;
    }

    // Drawing

    /// The whole window. Colours are still RGB here.
    pub fn render(&mut self, area: Rect) -> Buffer {
        self.frame += 1;
        self.missing = 0;
        self.live = false;
        self.spins = false;
        self.size = area;
        let state = self.view("state", json!({}));
        self.units = Units::new(&state["units"]);
        self.pal = Pal::new(&state["theme"], self.terminal_is_light, self.depth);
        if state["onboarded"] == false && state["diary"] != "phone" && !self.onboarding_seen {
            self.onboarding_seen = true;
            self.open(screens::onboarding::Onboarding::default());
        }
        let mut ui = Ui::new(area, self.pal);
        ui.anim = std::mem::take(&mut self.anim);
        ui.anim.moving = false;
        ui.anim.now = Some(Instant::now());
        ui.scroll = std::mem::take(&mut self.scroll);
        ui.tick = self.tick;
        self.pictures.places.clear();
        if self.shots.is_empty() && self.sheets.is_empty() {
            self.pictures.forget_shots();
        }
        if area.width < 56 || area.height < 17 {
            self.too_small(&mut ui, area);
        } else {
            let covered = self
                .sheets
                .last()
                .is_some_and(|slot| slot.sheet.as_ref().is_some_and(|sheet| sheet.full()));
            if !covered {
                ui.sel = self
                    .sheets
                    .is_empty()
                    .then(|| self.sel.get(&self.screen).copied())
                    .flatten()
                    .filter(|_| !self.typing || self.entry.text.is_empty());
                ui.reveal = self.reveal && self.sheets.is_empty();
                self.shell(&mut ui, area, &state);
                if self.sheets.is_empty()
                    && let Some(sel) = self.sel.get_mut(&self.screen)
                {
                    *sel = (*sel).min(ui.count.saturating_sub(1));
                }
            }
            for at in 0..self.sheets.len() {
                let last = at + 1 == self.sheets.len();
                let Some(mut sheet) = self.sheets[at].sheet.take() else {
                    continue;
                };
                if !last
                    && self.sheets[at + 1..]
                        .iter()
                        .any(|slot| slot.sheet.as_ref().is_some_and(|sheet| sheet.full()))
                {
                    self.sheets[at].sheet = Some(sheet);
                    continue;
                }
                if !sheet.full() {
                    dim(&mut ui, area);
                }
                self.pictures.places.clear();
                ui.hits.clear();
                ui.wheels.clear();
                (ui.cursor, ui.count) = (None, 0);
                ui.sel = last.then_some(self.sheets[at].sel);
                ui.reveal = self.reveal && last;
                ui.place = area;
                ui.pictures.clear();
                sheet.draw(self, &mut ui, area);
                let place = ui.place;
                self.sheets[at].place = (
                    place.x as i32,
                    place.y as i32,
                    place.width as i32,
                    place.height as i32,
                );
                self.sheets[at].sel = self.sheets[at].sel.min(ui.count.saturating_sub(1));
                self.sheets[at].sheet = Some(sheet);
            }
            self.draw_toast(&mut ui, area);
        }
        self.reveal = self.reveal && self.missing > 0;
        for ((x, y, w, h), key) in std::mem::take(&mut ui.pictures) {
            if x >= 0 && y >= 0 {
                self.pictures
                    .places
                    .push((Rect::new(x as u16, y as u16, w, h).intersection(area), key));
            }
        }
        self.anim = std::mem::take(&mut ui.anim);
        self.scroll = std::mem::take(&mut ui.scroll);
        self.hits = std::mem::take(&mut ui.hits);
        self.wheels = std::mem::take(&mut ui.wheels);
        self.cursor = ui
            .cursor
            .filter(|(x, y)| {
                *x >= 0 && *y >= 0 && *x < area.width as i32 && *y < area.height as i32
            })
            .map(|(x, y)| (x as u16, y as u16));
        ui.buf
    }

    fn too_small(&mut self, ui: &mut Ui, area: Rect) {
        let p = ui.p;
        let middle = area.height / 2;
        if area.height >= MASCOT_SIZE.1 + 4 && area.width >= 22 {
            let top = (area.height - MASCOT_SIZE.1 - 3) / 2;
            ui.mascot((area.width - MASCOT_SIZE.0) / 2, top, false);
            ui.center(
                0,
                top + 13,
                area.width,
                &t!("A bit more room, please"),
                bold(p.text),
            );
            ui.center(
                0,
                top + 14,
                area.width,
                &t!("60 × 20 is enough"),
                fg(p.muted),
            );
            return;
        }
        ui.center(
            0,
            middle.saturating_sub(1),
            area.width,
            &t!("A bit more room, please"),
            bold(p.text),
        );
        ui.center(0, middle, area.width, &t!("60 × 20 is enough"), fg(p.muted));
        ui.center(
            0,
            middle + 1,
            area.width,
            &t!("{}×{} now", area.width, area.height),
            fg(p.faint),
        );
    }

    /// Beside a wide page, on top of a narrow one.
    fn shell(&mut self, ui: &mut Ui, area: Rect, state: &Value) {
        let p = ui.p;
        let foot = area.bottom() - 1;
        self.narrow = area.width < 112;
        let main = if !self.narrow {
            self.sidebar(ui, Rect::new(area.x, area.y, 22, area.height - 1), state);
            Rect::new(area.x + 23, area.y, area.width - 24, area.height - 1)
        } else {
            let mut x = area.x + 1;
            let roomy = area.width >= 90;
            if roomy {
                x += ui.text(x, area.y, 8, "Fud AI", bold(p.accent)) + 2;
            }
            for screen in Screen::ALL {
                let on = self.screen == screen;
                let name = screen.name();
                let wide = crate::text::width(&name) + 2;
                ui.click(Rect::new(x, area.y, wide, 1), move |app| app.go(screen));
                if on && !p.flat {
                    ui.put(x, area.y, "▐", fg(p.accent));
                    ui.text(
                        x + 1,
                        area.y,
                        wide - 2,
                        &name,
                        bold(p.on_accent).bg(p.accent),
                    );
                    ui.put(x + wide - 1, area.y, "▌", fg(p.accent));
                } else if on {
                    ui.text(x, area.y, wide, &format!("[{name}]"), bold(p.accent));
                } else {
                    ui.text(x + 1, area.y, wide, &name, fg(p.muted));
                }
                x += wide + u16::from(area.width >= 64);
            }
            let (sign, open, note) = diary_line(state, &p);
            let name = if note.is_empty() || self.screen == Screen::Home {
                open
            } else {
                note
            };
            let room = area.right().saturating_sub(x + 2);
            if room >= 10 {
                let wide = (crate::text::width(&name) + 2).min(room);
                let left = area.right() - 1 - wide;
                ui.spans(
                    left,
                    area.y,
                    wide,
                    &[("● ", fg(sign)), (&name, fg(p.muted))],
                );
                ui.click(Rect::new(left, area.y, wide, 1), |app| {
                    screens::settings::open(app, "phone")
                });
            } else {
                ui.text(area.right() - 2, area.y, 1, "●", fg(sign));
            }
            Rect::new(area.x + 1, area.y + 1, area.width - 2, area.height - 2)
        };
        match self.screen {
            Screen::Home => screens::home::draw(self, ui, main),
            Screen::Progress => screens::progress::draw(self, ui, main),
            Screen::Health => screens::health::draw(self, ui, main),
            Screen::Coach => screens::coach::draw(self, ui, main),
            Screen::Workouts => screens::workouts::draw(self, ui, main),
            Screen::Settings => screens::settings::draw(self, ui, main),
        }
        let hints = self.hints(ui);
        footer(ui, Rect::new(area.x + 1, foot, area.width - 2, 1), &hints);
    }

    fn sidebar(&mut self, ui: &mut Ui, area: Rect, state: &Value) {
        let p = ui.p;
        let x = area.x + 2;
        ui.text(x + 1, area.y + 1, 18, "Fud AI", bold(p.accent));
        let mut y = area.y + 3;
        for (i, screen) in Screen::ALL.into_iter().enumerate() {
            let on = self.screen == screen;
            ui.click(Rect::new(area.x + 1, y, 20, 1), move |app| app.go(screen));
            let row = Rect::new(area.x + 1, y, 20, 1);
            if on && !p.flat {
                ui.fill(Rect::new(row.x + 1, y, row.width - 2, 1), p.accent);
                ui.put(row.x, y, "▐", fg(p.accent));
                ui.put(row.right() - 1, y, "▌", fg(p.accent));
            }
            if on && p.flat {
                ui.put(x, y, "›", bold(p.accent));
            }
            let style = match on {
                true if p.flat => bold(p.accent),
                true => bold(p.on_accent).bg(p.accent),
                false => fg(p.text),
            };
            let mut key = fg(if on { p.on_accent } else { p.faint });
            if on && !p.flat {
                key = key.bg(p.accent);
            }
            ui.text(x + 1, y, 14, &screen.name(), style);
            ui.text(x + 16, y, 1, &(i + 1).to_string(), key);
            y += 2;
        }
        let bottom = area.bottom();
        // It keeps you company while Coach thinks.
        if bottom > y + MASCOT_SIZE.1 + 8
            && self.prefs.mascot
            && self.screen == Screen::Coach
            && self.waiting > 0
        {
            let blink = self.anim.on && self.tick % 24 < 2;
            ui.mascot(area.x + 1, bottom - MASCOT_SIZE.1 - 7, blink);
        }
        let roomy = u16::from(area.height >= 26);
        let mut y = bottom.saturating_sub(5 + roomy);
        // It may still be on its way, so nothing is claimed until then.
        let ai = self.ai_view("status");
        let ready = ai["ready"] == true;
        let name = match ai["name"].as_str().or(ai["provider"].as_str()) {
            Some(name) if ready => name.to_string(),
            _ if ai.is_null() => "AI".into(),
            _ => t!("No AI connected"),
        };
        let (sign, open, note) = diary_line(state, &p);
        if note.is_empty() {
            y += 1;
        }
        ui.spans(
            x + 1,
            y,
            18,
            &[
                ("● ", fg(if ready { p.green } else { p.faint })),
                (&name, fg(p.muted)),
            ],
        );
        ui.click(Rect::new(x, y, 19, 1), |app| {
            screens::settings::open(app, "ai")
        });
        ui.spans(x + 1, y + 1, 18, &[("● ", fg(sign)), (&open, fg(p.muted))]);
        ui.text(area.x + 2, y + 2, 20, &note, fg(p.faint));
        ui.click(Rect::new(x, y + 1, 19, 2), |app| {
            screens::settings::open(app, "phone")
        });
        ui.spans(
            x + 1,
            bottom - 1 - roomy,
            18,
            &[("Ctrl+K ", fg(p.muted)), (&t!("commands"), fg(p.faint))],
        );
        ui.click(Rect::new(x, bottom - 1 - roomy, 19, 1), commands::open);
    }

    fn hints(&self, ui: &Ui) -> Vec<(String, String)> {
        let pair = |key: &str, what: String| (key.to_string(), what);
        if self.typing && self.screen == Screen::Home {
            return match self.entry.text.is_empty() {
                true => vec![
                    pair("↑↓", t!("choose")),
                    pair("←→", t!("day")),
                    pair("Ctrl+A", t!("add")),
                    pair("Ctrl+V", t!("photo")),
                    pair("/", t!("commands")),
                    pair("Esc", t!("shortcuts")),
                    pair("Ctrl+K", t!("find anything")),
                    pair("Ctrl+C", t!("quit")),
                ],
                false => vec![
                    pair(
                        "Enter",
                        if self.entry.text.starts_with('/') {
                            t!("run")
                        } else {
                            t!("estimate")
                        },
                    ),
                    pair("Esc", t!("clear")),
                    pair("Ctrl+V", t!("add photo")),
                ],
            };
        }
        if self.typing && self.screen == Screen::Coach {
            return vec![
                pair("Enter", t!("send")),
                pair("Ctrl+N", t!("new chat")),
                pair("Ctrl+T", t!("chats")),
                pair("Esc", t!("shortcuts")),
                pair("Ctrl+K", t!("find anything")),
            ];
        }
        let mut hints = vec![];
        let chosen = self
            .sel
            .get(&self.screen)
            .and_then(|sel| ui.hits.iter().filter(|hit| hit.focus).nth(*sel));
        match chosen.and_then(|hit| hit.thing.as_ref()) {
            Some(Thing::Food { .. }) => {
                hints.extend([
                    pair("Enter", t!("open")),
                    pair("d", t!("delete")),
                    pair("c", t!("copy")),
                    pair("m", t!("move")),
                    pair("f", t!("favorite")),
                    pair("r", t!("again")),
                ]);
            }
            Some(Thing::Entry { .. } | Thing::Thread { .. }) => {
                hints.extend([pair("Enter", t!("open")), pair("d", t!("delete"))])
            }
            Some(Thing::Exercise { .. }) => hints.extend([
                pair("s", t!("add set")),
                pair("Enter", t!("details")),
                pair("d", t!("remove")),
            ]),
            Some(Thing::Set { .. }) => hints.extend([
                pair("Space", t!("done")),
                pair("Enter", t!("edit")),
                pair("s", t!("add set")),
                pair("d", t!("remove")),
            ]),
            None => hints.push(pair("↑↓", t!("choose"))),
        }
        match self.screen {
            Screen::Home => hints.extend([
                pair("i", t!("type")),
                pair("a", t!("add")),
                pair("[ ]", t!("day")),
                pair("w", t!("water")),
                pair("n", t!("nutrition")),
            ]),
            Screen::Progress => hints.extend([
                pair("[ ]", t!("earlier, later")),
                pair("- +", t!("range")),
                pair("w", t!("log weight")),
            ]),
            Screen::Coach => hints.extend([pair("i", t!("type"))]),
            Screen::Workouts => hints.extend([
                pair("a", t!("add exercise")),
                pair("[ ]", t!("day")),
                pair("b", t!("burn")),
            ]),
            _ => {}
        }
        hints.extend([
            pair("1–6", t!("screens")),
            pair("u", t!("undo")),
            pair("?", t!("help")),
            pair("q", t!("quit")),
        ]);
        hints
    }

    fn draw_toast(&mut self, ui: &mut Ui, area: Rect) {
        let Some(toast) = &self.toast else { return };
        let p = ui.p;
        let action = if toast.undo {
            t!("  Ctrl+Z undo")
        } else {
            String::new()
        };
        let room = area.width.saturating_sub(8);
        let text = crate::text::cut(
            &toast.text,
            room.saturating_sub(crate::text::width(&action) + 6).max(10),
        );
        let wide = crate::text::width(&text) + crate::text::width(&action) + 6;
        let x = area.x + (area.width - wide.min(area.width)) / 2;
        // Above the line to type in, where there is one.
        let line = matches!(self.screen, Screen::Home | Screen::Coach) && self.sheets.is_empty();
        // And off the buttons of a sheet.
        let y = if self.sheets.is_empty() {
            area.bottom().saturating_sub(if line { 7 } else { 5 })
        } else {
            area.y
        };
        let color = if p.flat {
            p.card2
        } else if toast.bad {
            mix(p.red, p.card2, 0.35)
        } else {
            mix(p.text, p.card2, 0.10)
        };
        ui.card_in(Rect::new(x, y, wide, 3), color);
        let sign = if toast.bad {
            ("! ", bold(if p.flat { p.red } else { p.text }))
        } else {
            ("✓ ", bold(p.green))
        };
        ui.spans(
            x + 2,
            y + 1,
            wide - 3,
            &[sign, (&text, bold(p.text)), (&action, bold(p.accent))],
        );
        if toast.undo {
            ui.click(Rect::new(x, y, wide, 3), |app| {
                app.toast = None;
                app.undo();
            });
        }
    }

    // Keys and clicks

    pub fn event(&mut self, event: Event) {
        match event {
            Event::Key(key) if key.kind != KeyEventKind::Release => self.key(key),
            Event::Paste(text) => self.paste(&text),
            Event::Mouse(mouse) => match mouse.kind {
                MouseEventKind::Down(MouseButton::Left) => self.click(mouse.column, mouse.row),
                MouseEventKind::ScrollDown => self.wheel(mouse.column, mouse.row, 3),
                MouseEventKind::ScrollUp => self.wheel(mouse.column, mouse.row, -3),
                _ => {}
            },
            _ => {}
        }
    }

    fn wheel(&mut self, x: u16, y: u16, by: i32) {
        let place = self
            .wheels
            .iter()
            .rev()
            .find(|(area, _)| area.contains((x, y).into()))
            .or(self.wheels.first())
            .map(|(_, key)| key.clone());
        if let Some(key) = place {
            *self.scroll.entry(key).or_insert(0) += by;
        }
    }

    pub fn click(&mut self, x: u16, y: u16) {
        let (x, y) = (x as i32, y as i32);
        let inside = |hit: &&Hit| {
            hit.visible && x >= hit.x && x < hit.x + hit.w && y >= hit.y && y < hit.y + hit.h
        };
        let Some(at) = self.hits.iter().rposition(|hit| inside(&hit)) else {
            let free = self.sheets.last().is_some_and(|slot| {
                let (left, top, w, h) = slot.place;
                !slot.sheet.as_ref().is_some_and(|sheet| sheet.full())
                    && !(x >= left && x < left + w && y >= top && y < top + h)
            });
            if free {
                self.close();
            }
            return;
        };
        let hit = self.hits[at].clone();
        if hit.focus {
            let order = self.hits[..at].iter().filter(|hit| hit.focus).count();
            self.set_sel(order);
        }
        (hit.act)(self);
    }

    fn set_sel(&mut self, sel: usize) {
        match self.sheets.last_mut() {
            Some(slot) => slot.sel = sel,
            None => {
                self.sel.insert(self.screen, sel);
            }
        }
        self.reveal = true;
    }

    fn get_sel(&self) -> Option<usize> {
        self.sheets.last().map_or_else(
            || self.sel.get(&self.screen).copied(),
            |slot| Some(slot.sel),
        )
    }

    pub fn chosen(&self) -> Option<&Hit> {
        self.hits
            .iter()
            .filter(|hit| hit.focus)
            .nth(self.get_sel()?)
    }

    /// Up, down, left and right go to the nearest place that way.
    pub fn walk(&mut self, dx: i32, dy: i32) -> bool {
        let places: Vec<&Hit> = self.hits.iter().filter(|hit| hit.focus).collect();
        if places.is_empty() {
            return false;
        }
        let Some(now) = self
            .get_sel()
            .and_then(|sel| places.get(sel).map(|hit| (sel, *hit)))
        else {
            self.set_sel(0);
            return true;
        };
        let (at, from) = now;
        let gap = |a: i32, a_len: i32, b: i32, b_len: i32| {
            (b - (a + a_len)).max(a - (b + b_len)).max(-1) + 1
        };
        let best = places
            .iter()
            .enumerate()
            .filter(|(i, _)| *i != at)
            .filter_map(|(i, to)| {
                let (across, along) = (
                    gap(from.x, from.w, to.x, to.w),
                    gap(from.y, from.h, to.y, to.h),
                );
                let cost = match (dx, dy) {
                    (0, 1) if to.y >= from.y + from.h => {
                        along * 4 + across * 3 + (to.x - from.x).abs().min(40) / 8
                    }
                    (0, -1) if to.y + to.h <= from.y => {
                        along * 4 + across * 3 + (to.x - from.x).abs().min(40) / 8
                    }
                    (1, 0) if to.x >= from.x + from.w && along == 0 => across * 2,
                    (-1, 0) if to.x + to.w <= from.x && along == 0 => across * 2,
                    _ => return None,
                };
                Some((cost, i))
            });
        match best.min() {
            Some((_, i)) => {
                self.set_sel(i);
                true
            }
            None => false,
        }
    }

    fn step(&mut self, by: i32) {
        let count = self.hits.iter().filter(|hit| hit.focus).count() as i32;
        if count > 0 {
            let next = self
                .get_sel()
                .map_or(if by > 0 { 0 } else { count - 1 }, |sel| {
                    (sel as i32 + by).rem_euclid(count)
                });
            self.set_sel(next as usize);
        }
    }

    pub fn press(&mut self) -> bool {
        let Some(act) = self.chosen().map(|hit| hit.act.clone()) else {
            return false;
        };
        act(self);
        true
    }

    fn page_key(&self) -> Option<String> {
        self.wheels.first().map(|(_, key)| key.clone())
    }

    pub fn paste(&mut self, text: &str) {
        if let Some(at) = self.sheets.len().checked_sub(1) {
            if let Some(mut sheet) = self.sheets[at].sheet.take() {
                sheet.paste(self, text);
                self.settle(at, sheet, Flow::Keep);
            }
            return;
        }
        // A file dropped on the window arrives as its path.
        if let Some(path) = crate::photo::dropped(text) {
            if self.screen != Screen::Coach {
                self.go(Screen::Home);
            }
            crate::photo::attach(self, path);
            return;
        }
        match self.screen {
            Screen::Coach => self.coach.input.insert(text),
            Screen::Home => self.entry.insert(text),
            _ => return,
        }
        self.typing = true;
    }

    pub fn key(&mut self, key: KeyEvent) {
        let ctrl = key.modifiers.contains(KeyModifiers::CONTROL);
        if self.toast.as_ref().is_some_and(|toast| toast.bad) {
            self.toast = None;
        }
        match key.code {
            KeyCode::Char('c' | 'q') if ctrl => return self.quit = true,
            KeyCode::Char('k' | 'p') if ctrl => {
                let open = self.sheets.last().is_some_and(|slot| {
                    slot.sheet
                        .as_ref()
                        .is_some_and(|sheet| (&**sheet as &dyn Any).is::<commands::Commands>())
                });
                return if open {
                    self.close()
                } else {
                    commands::open(self)
                };
            }
            KeyCode::Char('z') if ctrl => return self.undo(),
            KeyCode::Char('l') if ctrl => return self.refresh(),
            KeyCode::F(1) => return self.open(Help),
            KeyCode::F(n @ 2..=7) if self.sheets.is_empty() => {
                return self.go(Screen::ALL[n as usize - 2]);
            }
            KeyCode::Char(c @ '1'..='6')
                if key.modifiers.contains(KeyModifiers::ALT) && self.sheets.is_empty() =>
            {
                return self.go(Screen::ALL[c as usize - '1' as usize]);
            }
            _ => {}
        }
        if let Some(at) = self.sheets.len().checked_sub(1) {
            let Some(mut sheet) = self.sheets[at].sheet.take() else {
                return;
            };
            let typing = sheet.typing();
            let flow = sheet.key(self, key);
            let used = !matches!(flow, Flow::Ignored);
            self.settle(at, sheet, flow);
            if used {
                self.reveal = true;
                return;
            }
            match key.code {
                KeyCode::Esc => self.close(),
                KeyCode::Char('q') if !typing => self.close(),
                KeyCode::Char('?') if !typing => self.open(Help),
                _ => self.move_keys(key, typing),
            }
            return;
        }
        if self.typing {
            let used = match self.screen {
                Screen::Home => screens::home::type_key(self, key),
                Screen::Coach => screens::coach::type_key(self, key),
                _ => false,
            };
            if used {
                return;
            }
            return self.move_keys(key, true);
        }
        let screen_first = match self.screen {
            Screen::Home => screens::home::key(self, key),
            Screen::Progress => screens::progress::key(self, key),
            Screen::Coach => screens::coach::key(self, key),
            Screen::Workouts => screens::workouts::key(self, key),
            Screen::Settings => screens::settings::key(self, key),
            Screen::Health => false,
        };
        if screen_first {
            return;
        }
        match key.code {
            KeyCode::Char(c @ '1'..='6') => self.go(Screen::ALL[c as usize - '1' as usize]),
            KeyCode::Char('q') => self.quit = true,
            KeyCode::Char('?') => self.open(Help),
            KeyCode::Char('u') => self.undo(),
            KeyCode::Char(':' | '/') => commands::open(self),
            KeyCode::Esc => {
                self.sel.remove(&self.screen);
            }
            _ => self.move_keys(key, false),
        }
    }

    fn move_keys(&mut self, key: KeyEvent, typing: bool) {
        let letter = |c: char| !typing && key.code == KeyCode::Char(c);
        let half = (self.size.height / 2) as i32;
        let turn = |app: &mut App, by: i32| {
            if let Some(name) = app.page_key() {
                *app.scroll.entry(name).or_insert(0) += by;
            }
        };
        match key.code {
            KeyCode::Down => {
                if !self.walk(0, 1) {
                    turn(self, 3);
                }
            }
            KeyCode::Up => {
                if !self.walk(0, -1) {
                    turn(self, -3);
                }
            }
            KeyCode::Left => {
                self.walk(-1, 0);
            }
            KeyCode::Right => {
                self.walk(1, 0);
            }
            _ if letter('j') => {
                if !self.walk(0, 1) {
                    turn(self, 3);
                }
            }
            _ if letter('k') => {
                if !self.walk(0, -1) {
                    turn(self, -3);
                }
            }
            _ if letter('h') => {
                self.walk(-1, 0);
            }
            _ if letter('l') => {
                self.walk(1, 0);
            }
            _ if letter('g') => {
                self.set_sel(0);
                turn(self, -9999);
            }
            _ if letter('G') => {
                let last = self
                    .hits
                    .iter()
                    .filter(|hit| hit.focus)
                    .count()
                    .saturating_sub(1);
                self.set_sel(last);
            }
            KeyCode::PageDown => turn(self, half),
            KeyCode::PageUp => turn(self, -half),
            KeyCode::Tab => self.step(1),
            KeyCode::BackTab => self.step(-1),
            KeyCode::Enter => {
                self.press();
            }
            _ if letter(' ') => {
                self.press();
            }
            _ => {}
        }
    }
}

/// Which diary is open: the colour of its dot, its name, and how old it is while the phone is away.
pub fn diary_line(state: &Value, p: &Pal) -> (ratatui::style::Color, String, String) {
    let phone = &state["phone"];
    if state["diary"] != "phone" {
        return (p.green, t!("This computer"), String::new());
    }
    let name = phone["name"]
        .as_str()
        .map_or_else(|| t!("Phone"), str::to_string);
    if phone["connected"] == true {
        return (p.green, name, String::new());
    }
    let note = phone["updatedAt"]
        .as_str()
        .and_then(crate::format::clock)
        .map_or_else(|| t!("Phone is away"), |time| t!("Last updated {time}"));
    (p.orange, name, note)
}

/// The AI still checks programs, servers or models in the background.
pub fn still_looking(answer: &Value) -> bool {
    let all = answer.as_array().or(answer["providers"].as_array());
    all.is_some_and(|all| {
        all.iter()
            .any(|one| one["checking"] == true || one["loadingModels"] == true)
    })
}

/// What went wrong, for the person.
pub fn problem(value: &Value) -> String {
    value["message"]
        .as_str()
        .filter(|text| !text.is_empty())
        .map_or_else(|| t!("That didn't work"), str::to_string)
}

/// The screen behind a sheet.
fn dim(ui: &mut Ui, area: Rect) {
    if ui.p.flat {
        return;
    }
    let bg = ui.p.bg;
    for y in area.y..area.bottom() {
        for x in area.x..area.right() {
            if let Some(cell) = ui.buf.cell_mut((x, y)) {
                cell.fg = mix(cell.fg, bg, 0.32);
                cell.bg = mix(cell.bg, bg, 0.42);
            }
        }
    }
}

pub fn footer(ui: &mut Ui, area: Rect, hints: &[(String, String)]) {
    let p = ui.p;
    let mut x = area.x;
    for (key, what) in hints {
        let wide = crate::text::width(key) + crate::text::width(what) + 1;
        if x + wide > area.right() {
            break;
        }
        x += ui.spans(
            x,
            area.y,
            wide,
            &[
                (key, bold(p.muted)),
                (" ", fg(p.faint)),
                (what, fg(p.faint)),
            ],
        ) + 3;
    }
}

/// A button that stands on its own, for sheets.
pub fn buttons(ui: &mut Ui, right: u16, y: u16, all: Vec<(String, Kind, Push)>) {
    let total: u16 = all
        .iter()
        .map(|(label, ..)| crate::text::width(label) + 5)
        .sum::<u16>()
        .saturating_sub(1);
    let mut x = right.saturating_sub(total);
    for (label, kind, act) in all {
        x += ui.button(x, y, &label, kind, act) + 1;
    }
}
