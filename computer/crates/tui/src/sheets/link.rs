//! Connecting the phone, and choosing which diary this computer uses.
use crossterm::event::{KeyCode, KeyEvent};
use fud_types::{Value, json, t};
use ratatui::layout::Rect;
use tokio::task::AbortHandle;

use crate::{
    app::{App, Flow, Modal, buttons, problem},
    screens::onboarding::Onboarding,
    text::Input,
    theme::{bold, fg},
    ui::{Kind, Push, Ui},
};

#[derive(Clone, Copy, PartialEq)]
enum Step {
    Start,
    Looking,
    Code,
    Choice,
    Move,
    Moving,
    Done,
}

pub struct Link {
    step: Step,
    address: Input,
    problem: String,
    code: String,
    status: Value,
    phone: bool,
    text: String,
    finished: bool,
    task: Option<AbortHandle>,
}

impl Link {
    fn new(step: Step, status: Value) -> Self {
        let phone = step == Step::Start || status["diary"] == "phone" || status["chosen"] == false;
        Self {
            step,
            address: Input::default(),
            problem: String::new(),
            code: String::new(),
            status,
            phone,
            text: String::new(),
            finished: true,
            task: None,
        }
    }

    fn name(&self) -> String {
        self.status["phone"]["name"]
            .as_str()
            .or(self.status["name"].as_str())
            .map_or_else(|| t!("your phone"), str::to_string)
    }

    fn start(&mut self, app: &mut App) {
        self.problem.clear();
        self.step = Step::Looking;
        let address = self.address.text.trim().to_string();
        let args = if address.is_empty() {
            json!({})
        } else {
            json!({ "address": address })
        };
        let diary = app.diary.clone();
        self.task = Some(app.spawn(
            async move { diary.act("link_start", args).await },
            |app, answer| {
                app.with::<Link>(|sheet, app| {
                    if answer["ok"] == false {
                        (sheet.step, sheet.problem) = (Step::Start, problem(&answer));
                        return Flow::Keep;
                    }
                    sheet.step = Step::Code;
                    sheet.code = answer["code"].as_str().unwrap_or("").to_string();
                    let diary = app.diary.clone();
                    sheet.task = Some(app.spawn(
                        async move { diary.act("link_finish", json!({})).await },
                        |app, answer| {
                            app.refresh();
                            app.with::<Link>(|sheet, _| {
                                if answer["ok"] == false {
                                    (sheet.step, sheet.problem) = (Step::Start, problem(&answer));
                                } else {
                                    (sheet.step, sheet.status, sheet.phone) =
                                        (Step::Choice, answer, true);
                                }
                                Flow::Keep
                            });
                        },
                    ));
                    Flow::Keep
                });
            },
        ));
    }

    fn choose(&mut self, app: &mut App) {
        let phone = self.phone;
        let mut args = json!({ "diary": if phone { "phone" } else { "computer" } });
        if self.status["phone"]["id"].is_string() {
            args["phone"] = self.status["phone"]["id"].clone();
        }
        app.act("link_use", args, move |app, answer| {
            let ask = phone
                && answer["move"]["asked"] != true
                && answer["move"]["total"].as_f64().unwrap_or(0.0) > 0.0;
            let answer = answer.clone();
            app.with::<Link>(|sheet, app| {
                sheet.status = answer;
                if ask {
                    sheet.step = Step::Move;
                } else {
                    app.spawn(async {}, move |app, ()| finish(app, phone));
                }
                Flow::Keep
            });
        });
    }

    fn move_entries(&mut self, app: &mut App) {
        self.step = Step::Moving;
        let diary = app.diary.clone();
        app.waiting += 1;
        app.spawn(
            async move { diary.act("link_move", json!({ "confirm": true })).await },
            |app, answer| {
                app.waiting = app.waiting.saturating_sub(1);
                app.refresh();
                let text = if answer["message"].is_string() {
                    problem(&answer)
                } else {
                    t!("Your entries were added to your phone.")
                };
                let finished = answer["ok"] != false && answer["finished"] != false;
                app.with::<Link>(|sheet, _| {
                    (sheet.step, sheet.text, sheet.finished) = (Step::Done, text.clone(), finished);
                    Flow::Keep
                });
            },
        );
    }

    fn leave(app: &mut App) {
        app.act("link_move", json!({ "skip": true }), |app, _| {
            finish(app, true)
        });
    }
}

fn finish(app: &mut App, phone: bool) {
    app.refresh();
    app.with::<Link>(|_, _| Flow::Close);
    if phone {
        app.with::<Onboarding>(|_, _| Flow::Close);
        app.say(t!("This computer now uses your phone's diary"));
    } else {
        app.say(t!("This computer keeps its own diary"));
    }
}

pub fn connect(app: &mut App) {
    app.open(Link::new(Step::Start, Value::Null));
}

/// The choice between the two diaries, for Settings.
pub fn switch(app: &mut App) {
    app.act("link_status", json!({}), |app, status| {
        if status["phone"].is_object() {
            app.open(Link::new(Step::Choice, status.clone()))
        } else {
            connect(app)
        }
    });
}

pub fn forget(app: &mut App) {
    let text = t!(
        "This computer stops using the phone and deletes its copy of the phone's diary. The phone keeps everything."
    );
    app.confirm(t!("Remove this phone?"), text, t!("Remove"), |app| {
        app.act("link_forget", json!({}), |app, _| {
            app.say(t!("The phone was removed"))
        })
    });
}

fn option(ui: &mut Ui, area: Rect, on: bool, title: &str, text: &str, phone: bool) {
    let p = ui.p;
    let chosen = ui.item(area, move |app| {
        app.with::<Link>(|sheet, app| {
            if sheet.phone == phone {
                sheet.choose(app);
            }
            sheet.phone = phone;
            Flow::Keep
        });
    });
    ui.choose(area, chosen);
    let bg = if chosen && !p.flat { p.card2 } else { p.card };
    ui.text(
        area.x + 2,
        area.y,
        2,
        if on { "◉" } else { "○" },
        bold(if on { p.accent } else { p.muted }).bg(bg),
    );
    ui.text(
        area.x + 5,
        area.y,
        area.width - 6,
        title,
        bold(p.text).bg(bg),
    );
    for (i, line) in crate::text::wrap(text, area.width - 7)
        .iter()
        .take(2)
        .enumerate()
    {
        ui.text(
            area.x + 5,
            area.y + 1 + i as u16,
            area.width - 6,
            line,
            fg(p.muted).bg(bg),
        );
    }
}

impl Modal for Link {
    fn typing(&self) -> bool {
        self.step == Step::Start
    }

    fn paste(&mut self, _app: &mut App, text: &str) -> bool {
        self.address.insert(text.trim());
        true
    }

    fn key(&mut self, app: &mut App, key: KeyEvent) -> Flow {
        if self.step == Step::Choice {
            match key.code {
                KeyCode::Up | KeyCode::Down | KeyCode::Char('j' | 'k')
                    if app.sheets.last().is_some_and(|slot| slot.sel < 2) =>
                {
                    self.phone = !self.phone
                }
                KeyCode::Enter if app.sheets.last().is_some_and(|slot| slot.sel < 2) => {
                    self.choose(app);
                    return Flow::Keep;
                }
                _ => return Flow::Ignored,
            }
            if let Some(slot) = app.sheets.last_mut() {
                slot.sel = usize::from(!self.phone);
            }
            return Flow::Keep;
        }
        if self.step == Step::Start && self.address.key(key) {
            Flow::Keep
        } else {
            Flow::Ignored
        }
    }

    fn closed(&mut self, _app: &mut App) {
        if let Some(task) = self.task.take() {
            task.abort();
        }
    }

    fn draw(&mut self, app: &mut App, ui: &mut Ui, area: Rect) {
        let p = ui.p;
        let h = match self.step {
            Step::Start | Step::Looking => 21,
            Step::Choice => 15,
            _ => 14,
        };
        let title = match self.step {
            Step::Start | Step::Looking | Step::Code => t!("Connect your phone"),
            Step::Choice => t!("Which diary should this computer use?"),
            Step::Move | Step::Moving => t!("Add this computer's entries to your phone?"),
            Step::Done => t!("Your entries"),
        };
        let inside = ui.sheet(area, 68, h, &title, "");
        let (x, w) = (inside.x + 1, inside.width - 2);
        let low = inside.bottom() - 1;
        let button = |act: fn(&mut Link, &mut App)| -> Push {
            Box::new(move |app| {
                app.with::<Link>(|sheet, app| {
                    act(sheet, app);
                    Flow::Keep
                });
            })
        };
        match self.step {
            Step::Start | Step::Looking => {
                let mut y = inside.y;
                let steps = [
                    (
                        t!("Open Fud AI on your phone"),
                        t!(
                            "Phone and computer have to be on the same Wi-Fi, or both on Tailscale."
                        ),
                    ),
                    (
                        t!("Go to Settings → Connect to Computer"),
                        t!("Leave that page open."),
                    ),
                    (
                        t!("Find it from here"),
                        t!("Both screens then show the same code, and you tap Allow."),
                    ),
                ];
                for (i, (title, text)) in steps.iter().enumerate() {
                    ui.text(x, y, 2, &(i + 1).to_string(), bold(p.accent));
                    ui.text(x + 3, y, w - 3, title, bold(p.text));
                    y += 1 + ui.wrap(x + 3, y + 1, w - 3, text, fg(p.muted));
                }
                y += 1;
                ui.text(x, y, 16, &t!("Address"), fg(p.muted));
                let hint = t!("only if it isn't found, such as 192.168.1.20");
                ui.put(x + 9, y, "▎", bold(p.accent));
                ui.field(
                    x + 11,
                    y,
                    w - 11,
                    &self.address,
                    &hint,
                    self.step == Step::Start,
                    false,
                    bold(p.text),
                );
                y += 2;
                if !self.problem.is_empty() {
                    ui.wrap(x, y, w, &self.problem, bold(p.red));
                } else {
                    ui.wrap(x, y, w, &t!("No app yet? It is in the App Store and on Google Play, or at https://www.fud-ai.app"), fg(p.faint));
                }
                if self.step == Step::Looking {
                    app.live = true;
                    ui.text(
                        x,
                        low,
                        w,
                        &t!("{} Looking for your phone", ui.spinner()),
                        bold(p.text),
                    );
                    return;
                }
                buttons(
                    ui,
                    inside.right(),
                    low,
                    vec![
                        (t!("Find my phone"), Kind::Primary, button(Link::start)),
                        (t!("Not now"), Kind::Soft, Box::new(App::close)),
                    ],
                );
            }
            Step::Code => {
                app.live = true;
                ui.center(
                    x,
                    inside.y,
                    w,
                    &t!("Does your phone show this code?"),
                    bold(p.text),
                );
                let wide = Ui::digits_width(&self.code, true);
                ui.digits(
                    x + w.saturating_sub(wide) / 2,
                    inside.y + 2,
                    &self.code,
                    true,
                    p.accent,
                );
                ui.center(
                    x,
                    inside.y + 7,
                    w,
                    &t!("The same: tap Allow there. Different: tap Don't Allow."),
                    fg(p.muted),
                );
                ui.text(
                    x,
                    low,
                    w,
                    &t!("{} Waiting for your phone", ui.spinner()),
                    fg(p.muted),
                );
                buttons(
                    ui,
                    inside.right(),
                    low,
                    vec![(t!("Cancel"), Kind::Soft, Box::new(App::close))],
                );
            }
            Step::Choice => {
                let name = self.name();
                let all = [
                    (
                        t!("Use my phone's diary"),
                        t!("The same meals, goals and settings here and on {name}."),
                        true,
                    ),
                    (
                        t!("Keep this computer separate"),
                        t!("This computer has its own diary. {name} stays as it is."),
                        false,
                    ),
                ];
                for (i, (title, text, phone)) in all.into_iter().enumerate() {
                    option(
                        ui,
                        Rect::new(inside.x, inside.y + i as u16 * 4, inside.width, 3),
                        self.phone == phone,
                        &title,
                        &text,
                        phone,
                    );
                }
                ui.text(
                    x,
                    inside.y + 8,
                    w,
                    &t!("You can change this any time. Nothing gets deleted."),
                    fg(p.faint),
                );
                buttons(
                    ui,
                    inside.right(),
                    low,
                    vec![(t!("Continue"), Kind::Primary, button(Link::choose))],
                );
            }
            Step::Move => {
                let count = self.status["move"]["total"].as_f64().unwrap_or(0.0);
                let text = t!(
                    "There are {count} entries here that your phone doesn't have. They are copied, and this computer keeps its own too."
                );
                ui.wrap(x, inside.y, w, &text, fg(p.muted));
                buttons(
                    ui,
                    inside.right(),
                    low,
                    vec![
                        (
                            t!("Add {count} entries"),
                            Kind::Primary,
                            button(Link::move_entries),
                        ),
                        (t!("Leave them here"), Kind::Soft, Box::new(Link::leave)),
                    ],
                );
            }
            Step::Moving => {
                ui.wrap(
                    x,
                    inside.y,
                    w,
                    &t!(
                        "{} Adding them. Keep Fud AI open on your phone.",
                        ui.spinner()
                    ),
                    bold(p.text),
                );
            }
            Step::Done => {
                ui.wrap(x, inside.y, w, &self.text, fg(p.text));
                let mut all: Vec<(String, Kind, Push)> =
                    vec![(t!("Done"), Kind::Primary, Box::new(|app| finish(app, true)))];
                if !self.finished {
                    all.push((t!("Add the rest"), Kind::Soft, button(Link::move_entries)));
                }
                buttons(ui, inside.right(), low, all);
            }
        }
    }
}
