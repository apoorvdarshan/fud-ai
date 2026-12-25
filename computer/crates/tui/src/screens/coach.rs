//! Coach: a conversation about the diary. Changes it proposes are cards to confirm.
use crossterm::event::{KeyCode, KeyEvent, KeyModifiers};
use fud_types::{AiEvent, Value, json, t};
use ratatui::{layout::Rect, style::Style};
use tokio::{sync::mpsc, task::AbortHandle};

use crate::{
    app::{App, problem},
    format::{short_day, today},
    sheets::{
        Help, logs,
        picker::{Pick, Picker},
    },
    text::{Input, width, wrap},
    theme::{Pal, bold, fg, mix},
    ui::{Kind, Thing, Ui},
};

#[derive(Clone, Copy, PartialEq)]
enum Is {
    Waiting,
    Doing,
    Done,
    Refused,
}

enum Turn {
    User(String),
    Coach(String),
    Proposal {
        name: String,
        args: Value,
        summary: String,
        is: Is,
    },
    Problem(String),
}

#[derive(Default)]
pub struct Coach {
    pub input: Input,
    id: Option<String>,
    turns: Vec<Turn>,
    status: String,
    task: Option<AbortHandle>,
    run: u64,
    /// The end stays in view until someone scrolls up.
    stick: bool,
    last: i32,
}

impl Coach {
    fn busy(&self) -> bool {
        self.task.is_some()
    }
}

fn asked() -> [String; 5] {
    [
        t!("How am I doing this week?"),
        t!("What should I eat for dinner to hit my protein?"),
        t!("What's my expected weight in 30 days?"),
        t!("Which foods bring most of my sodium?"),
        t!("Plan a light lunch for tomorrow"),
    ]
}

pub fn send(app: &mut App, text: String) {
    let text = text.trim().to_string();
    if text.is_empty() || app.coach.busy() {
        return;
    }
    let status = app.ai_view("status");
    if !status.is_null() && status["ready"] != true {
        app.coach.input.set(text);
        return super::settings::open(app, "ai");
    }
    let coach = &mut app.coach;
    coach.turns.push(Turn::User(text));
    ask(app);
}

fn messages(turns: &[Turn], saved: bool) -> Value {
    let list = turns.iter().filter_map(|turn| match turn {
        Turn::User(text) => Some(json!({ "role": "user", "content": text })),
        Turn::Coach(text) if !text.trim().is_empty() => {
            Some(json!({ "role": "assistant", "content": text }))
        }
        Turn::Proposal { summary, is, .. } => {
            let what = match is {
                Is::Done => t!("Confirmed: {summary}"),
                Is::Refused => t!("Not wanted: {summary}"),
                _ => t!("Proposed: {summary}"),
            };
            Some(if saved {
                json!({ "role": "assistant", "content": what, "note": true })
            } else {
                json!({ "role": "assistant", "content": format!("({what})") })
            })
        }
        _ => None,
    });
    list.collect()
}

fn ask(app: &mut App) {
    let coach = &mut app.coach;
    coach.run += 1;
    (coach.stick, coach.status) = (true, t!("Thinking"));
    let run = coach.run;
    let asked = messages(&coach.turns, false);
    let (events, mut heard) = mpsc::channel(64);
    let tx = app.tx.clone();
    let listener = tokio::spawn(async move {
        while let Some(event) = heard.recv().await {
            let _ = tx.send(Box::new(move |app: &mut App| {
                if app.coach.run == run && app.coach.busy() {
                    hear(app, event);
                }
            }));
        }
    });
    let (ai, diary) = (app.ai.clone(), app.diary.clone());
    app.waiting += 1;
    let task = app.spawn(
        async move {
            let answer = ai.coach(diary, asked, events).await;
            // Everything heard is on screen before the end is.
            let _ = listener.await;
            answer
        },
        move |app, answer| {
            if app.coach.run != run || !app.coach.busy() {
                return;
            }
            finish(app);
            if answer["ok"] == false {
                app.coach.turns.push(Turn::Problem(problem(&answer)));
            } else if !matches!(
                app.coach.turns.last(),
                Some(Turn::Coach(_) | Turn::Proposal { .. })
            ) {
                let text = answer["text"].as_str().unwrap_or("").to_string();
                app.coach.turns.push(if text.is_empty() {
                    Turn::Problem(t!("Coach had no answer. Ask again."))
                } else {
                    Turn::Coach(text)
                });
            }
            save(app);
        },
    );
    app.coach.task = Some(task);
}

fn finish(app: &mut App) {
    if app.coach.task.take().is_some() {
        app.waiting = app.waiting.saturating_sub(1);
    }
    app.coach.status.clear();
}

fn hear(app: &mut App, event: AiEvent) {
    let coach = &mut app.coach;
    match event {
        AiEvent::Text { delta } => {
            coach.status.clear();
            match coach.turns.last_mut() {
                Some(Turn::Coach(text)) => text.push_str(&delta),
                _ => coach.turns.push(Turn::Coach(delta)),
            }
        }
        AiEvent::Tool { label, .. } => coach.status = label,
        AiEvent::Progress { text } => coach.status = text,
        AiEvent::Proposal {
            name,
            args,
            summary,
            ..
        } => coach.turns.push(Turn::Proposal {
            name,
            args,
            summary,
            is: Is::Waiting,
        }),
        // The answer itself says these too.
        AiEvent::Done { .. } | AiEvent::Error { .. } => {}
    }
}

fn stop(app: &mut App) {
    if let Some(task) = &app.coach.task {
        task.abort();
    }
    finish(app);
    save(app);
}

fn save(app: &mut App) {
    let coach = &mut app.coach;
    let Some(first) = coach.turns.iter().find_map(|turn| {
        if let Turn::User(text) = turn {
            Some(text)
        } else {
            None
        }
    }) else {
        return;
    };
    let title = crate::text::cut(first, 48);
    let now = chrono::Local::now();
    let id = coach
        .id
        .get_or_insert_with(|| format!("tui-{:x}", now.timestamp_micros()))
        .clone();
    let args = json!({ "thread": { "id": id, "title": title, "at": now.to_rfc3339() }, "messages": messages(&coach.turns, true) });
    app.act("coach_save", args, |_, _| {});
}

fn fresh(app: &mut App) {
    if app.coach.busy() {
        stop(app);
    }
    let input = std::mem::take(&mut app.coach.input);
    app.coach = Coach {
        input,
        run: app.coach.run + 1,
        ..Coach::default()
    };
    app.typing = true;
    app.sel.remove(&app.screen);
}

fn load(app: &mut App, id: &str) {
    let (diary, id) = (app.diary.clone(), id.to_string());
    let asked = json!({ "thread": id });
    app.spawn(
        async move { diary.view("coach", asked).await },
        move |app, view| {
            fresh(app);
            let list = view["messages"].as_array().cloned().unwrap_or_default();
            app.coach.turns = list
                .iter()
                .map(|one| {
                    let text = one["content"]
                        .as_str()
                        .or(one["text"].as_str())
                        .unwrap_or("")
                        .to_string();
                    if one["role"] == "user" {
                        Turn::User(text)
                    } else {
                        Turn::Coach(text)
                    }
                })
                .collect();
            (app.coach.id, app.coach.stick) = (Some(id), true);
        },
    );
}

fn delete(app: &mut App, id: &str) {
    if app.coach.id.as_deref() == Some(id) {
        fresh(app);
    }
    app.act("coach_delete", json!({ "thread": id }), |app, _| {
        app.say(t!("The chat was deleted"))
    });
}

fn chats(app: &mut App) {
    let view = app.view("coach", json!({}));
    let threads = view["threads"].as_array().cloned().unwrap_or_default();
    if threads.is_empty() {
        return app.say(t!("No earlier chats"));
    }
    let items = threads
        .iter()
        .map(|thread| {
            let id = thread["id"].as_str().unwrap_or("").to_string();
            Pick::new(thread["title"].as_str().unwrap_or(""), move |app| {
                load(app, &id)
            })
            .side(short_day(thread["at"].as_str().unwrap_or("")))
        })
        .collect();
    app.open(Picker::new(t!("Chats"), items, 0));
}

fn decide(app: &mut App, at: usize, yes: bool) {
    let Some(Turn::Proposal { name, args, is, .. }) = app.coach.turns.get_mut(at) else {
        return;
    };
    if *is != Is::Waiting {
        return;
    }
    if !yes {
        *is = Is::Refused;
        return save(app);
    }
    *is = Is::Doing;
    let (run, name, args, diary) = (app.coach.run, name.clone(), args.clone(), app.diary.clone());
    app.waiting += 1;
    app.spawn(
        async move { diary.call(&name, args).await },
        move |app, answer| {
            app.waiting = app.waiting.saturating_sub(1);
            app.refresh();
            let fine = answer["ok"] != false;
            if app.coach.run == run {
                if let Some(Turn::Proposal { is, .. }) = app.coach.turns.get_mut(at) {
                    *is = if fine { Is::Done } else { Is::Waiting };
                }
                save(app);
            }
            if fine {
                app.say_undo(t!("Done"))
            } else {
                app.bad(problem(&answer))
            }
        },
    );
}

pub fn draw(app: &mut App, ui: &mut Ui, area: Rect) {
    let p = ui.p;
    let side = if area.width >= 118 { 34 } else { 0 };
    let main = Rect::new(
        area.x,
        area.y,
        area.width - side - if side > 0 { 2 } else { 0 },
        area.height,
    );
    let body = Rect::new(
        main.x,
        main.y + 1,
        main.width,
        main.height.saturating_sub(4),
    );
    if app.coach.turns.is_empty() {
        welcome(app, ui, body);
    } else {
        if app.coach.last > ui.scroll.get("coach").copied().unwrap_or(0) {
            app.coach.stick = false;
        }
        if app.coach.stick && !ui.reveal {
            ui.scroll.insert("coach".into(), i32::MAX / 2);
        }
        let mut used = 0;
        ui.page("coach", body, p.bg, |ui, w| {
            used = talk(app, ui, w);
            used
        });
        let at = ui.scroll.get("coach").copied().unwrap_or(0);
        app.coach.last = at;
        app.coach.stick |= at + body.height as i32 >= used as i32;
    }
    entry(app, ui, Rect::new(main.x, main.bottom() - 3, main.width, 3));
    if side > 0 {
        threads(
            app,
            ui,
            Rect::new(area.right() - side, area.y + 1, side, area.height - 1),
        );
    }
}

fn welcome(app: &mut App, ui: &mut Ui, area: Rect) {
    let p = ui.p;
    let all = asked();
    let mascot = app.prefs.mascot && area.height >= 26;
    let h = if mascot { 14 } else { 0 } + 3 + all.len() as u16 * 2;
    let mut y = area.y + area.height.saturating_sub(h) / 2;
    if mascot {
        ui.mascot(area.x + (area.width - 20) / 2, y, false);
        y += 13;
    }
    ui.center(
        area.x,
        y,
        area.width,
        &t!("Ask about your food, weight or workouts"),
        bold(p.text),
    );
    let how = if area.width >= 64 {
        t!("Coach reads your diary and asks before it changes anything.")
    } else {
        t!("It reads your diary and asks before a change.")
    };
    ui.center(area.x, y + 1, area.width, &how, fg(p.muted));
    y += 3;
    let step = if area.bottom() >= y + all.len() as u16 * 2 {
        2
    } else {
        1
    };
    for text in all {
        let wide = width(&text) + 4;
        let ask = text.clone();
        let x = area.x + area.width.saturating_sub(wide) / 2;
        let chosen = ui.item(Rect::new(x, y, wide, 1), move |app| send(app, ask.clone()));
        ui.pill(x, y, &text, Kind::Soft, chosen);
        y += step;
    }
}

fn talk(app: &App, ui: &mut Ui, w: u16) -> u16 {
    let p = ui.p;
    let most = (w - 8).min(92);
    let mut y = 0;
    for (i, turn) in app.coach.turns.iter().enumerate() {
        match turn {
            Turn::User(text) => {
                let lines = wrap(text, most.min(w * 3 / 4) - 4);
                let wide = lines.iter().map(|line| width(line)).max().unwrap_or(0) + 4;
                let h = lines.len() as u16 + 2;
                let place = Rect::new(w - wide - 1, y, wide, h);
                ui.card_in(place, p.accent);
                let style = if p.flat {
                    bold(p.text)
                } else {
                    bold(p.on_accent).bg(p.accent)
                };
                for (i, line) in lines.iter().enumerate() {
                    ui.text(place.x + 2, y + 1 + i as u16, wide - 3, line, style);
                }
                y += h;
            }
            Turn::Coach(text) => {
                let lines = markdown(text, most - 4, &p);
                let wide = lines
                    .iter()
                    .map(|line| line.iter().map(|part| width(&part.0)).sum::<u16>())
                    .max()
                    .unwrap_or(0)
                    + 4;
                let h = lines.len() as u16 + 2;
                ui.text(1, y + 1, 1, "✦", bold(p.accent));
                ui.card(Rect::new(3, y, wide, h));
                for (i, line) in lines.iter().enumerate() {
                    let mut x = 5;
                    for (text, style) in line {
                        x += ui.text(x, y + 1 + i as u16, wide, text, *style);
                    }
                }
                y += h;
            }
            Turn::Proposal { summary, is, .. } => {
                let wide = most.min(66);
                let rows = wrap(summary, wide - 6);
                let open = *is == Is::Waiting;
                let h = rows.len() as u16 + if open { 6 } else { 4 };
                ui.card(Rect::new(3, y, wide, h));
                let (sign, title, color) = match is {
                    Is::Waiting => ("✎", t!("Coach suggests"), p.accent),
                    Is::Doing => (ui.spinner(), t!("Saving"), p.accent),
                    Is::Done => ("✓", t!("Done"), p.green),
                    Is::Refused => ("–", t!("Left as it was"), p.muted),
                };
                ui.spans(
                    6,
                    y + 1,
                    wide,
                    &[(sign, bold(color)), (" ", fg(color)), (&title, bold(color))],
                );
                for (i, row) in rows.iter().enumerate() {
                    ui.text(
                        6,
                        y + 2 + i as u16,
                        wide - 6,
                        row,
                        if open { bold(p.text) } else { fg(p.muted) },
                    );
                }
                if open {
                    let low = y + h - 2;
                    let used = ui.button(6, low, &t!("Confirm"), Kind::Primary, move |app| {
                        decide(app, i, true)
                    });
                    ui.button(7 + used, low, &t!("Not now"), Kind::Soft, move |app| {
                        decide(app, i, false)
                    });
                    ui.right(wide, low, 10, "Ctrl+Y", fg(p.faint));
                }
                y += h;
            }
            Turn::Problem(text) => {
                ui.text(1, y, 1, "!", bold(p.red));
                y += ui.wrap(3, y, most, text, fg(p.muted));
                let label = t!("Ask again");
                ui.button(3, y + 1, &label, Kind::Soft, |app| {
                    if !app.coach.busy() {
                        app.coach
                            .turns
                            .retain(|turn| !matches!(turn, Turn::Problem(_)));
                        ask(app);
                    }
                });
                y += 2;
            }
        }
        y += 1;
    }
    if app.coach.busy() && !app.coach.status.is_empty() {
        ui.spans(
            1,
            y,
            w,
            &[
                (ui.spinner(), bold(p.accent)),
                ("  ", fg(p.muted)),
                (&app.coach.status, fg(p.muted)),
            ],
        );
        y += 2;
    }
    y
}

type Line = Vec<(String, Style)>;

/// The little formatting answers use: headings, bold, code and lists.
pub fn markdown(text: &str, max: u16, p: &Pal) -> Vec<Line> {
    let base = if p.flat {
        Style::new()
    } else {
        Style::new().bg(p.card)
    };
    let (plain, strong) = (base.patch(fg(p.text)), base.patch(bold(p.text)));
    let (soft, sign) = (base.patch(fg(p.muted)), base.patch(bold(p.accent)));
    let mut out: Vec<Line> = vec![];
    for source in text.trim_end().lines() {
        let line = source.trim_end();
        let bare = line.trim_start();
        if bare.is_empty() {
            if out.last().is_some_and(|line| !line.is_empty()) {
                out.push(vec![]);
            }
            continue;
        }
        if bare.len() >= 3
            && bare
                .chars()
                .all(|c| matches!(c, '-' | '|' | ':' | ' ' | '='))
        {
            continue;
        }
        let indent = ((line.len() - bare.len()) as u16).min(6);
        let heading = bare.starts_with('#');
        let (mark, rest) = if heading {
            (
                String::new(),
                bare.trim_start_matches('#').trim_start().to_string(),
            )
        } else if let Some(rest) = ["- ", "* ", "• "]
            .iter()
            .find_map(|mark| bare.strip_prefix(mark))
        {
            ("• ".into(), rest.to_string())
        } else if let Some((number, rest)) = bare
            .split_once(". ")
            .filter(|(number, _)| number.len() <= 2 && number.chars().all(|c| c.is_ascii_digit()))
        {
            (format!("{number}. "), rest.to_string())
        } else if bare.starts_with('|') {
            (
                String::new(),
                bare.trim_matches('|')
                    .split('|')
                    .map(str::trim)
                    .collect::<Vec<_>>()
                    .join("  ·  "),
            )
        } else {
            (String::new(), bare.to_string())
        };
        let hang = indent + width(&mark);
        let mut row: Line = vec![(" ".repeat(indent as usize), plain), (mark, sign)];
        let mut at = hang;
        let (mut thick, mut code) = (heading, false);
        for word in rest.split_inclusive(' ') {
            // A word can turn bold or code on and off inside.
            let mut parts: Line = vec![];
            let mut now = String::new();
            let mut letters = word.chars().peekable();
            let style = |thick: bool, code: bool| {
                if code {
                    soft
                } else if thick {
                    strong
                } else {
                    plain
                }
            };
            while let Some(letter) = letters.next() {
                let double = letter == '*' && letters.peek() == Some(&'*');
                if double || letter == '`' {
                    parts.push((std::mem::take(&mut now), style(thick, code)));
                    if double {
                        letters.next();
                        thick = !thick || heading;
                    } else {
                        code = !code;
                    }
                } else {
                    now.push(letter);
                }
            }
            parts.push((now, style(thick, code)));
            let long: u16 = parts.iter().map(|part| width(part.0.trim_end())).sum();
            if at + long > max && at > hang {
                out.push(std::mem::replace(
                    &mut row,
                    vec![(" ".repeat(hang as usize), plain)],
                ));
                at = hang;
            }
            at += parts.iter().map(|part| width(&part.0)).sum::<u16>();
            row.extend(parts.into_iter().filter(|part| !part.0.is_empty()));
        }
        out.push(row);
    }
    out
}

fn entry(app: &mut App, ui: &mut Ui, area: Rect) {
    let p = ui.p;
    let on = app.typing && app.sheets.is_empty();
    ui.card_in(area, if p.flat && on { p.accent } else { p.card });
    ui.click(area, |app| app.typing = true);
    let busy = app.coach.busy();
    ui.text(
        area.x + 2,
        area.y + 1,
        2,
        if busy { ui.spinner() } else { "✦" },
        bold(p.accent),
    );
    let side = if busy {
        t!("Esc stops")
    } else if app.coach.input.text.is_empty() {
        String::new()
    } else {
        t!("Enter ↵")
    };
    let room = area.width - 7 - width(&side);
    ui.right(
        area.right() - 2,
        area.y + 1,
        10,
        &side,
        bold(if busy { p.muted } else { p.accent }),
    );
    ui.field(
        area.x + 4,
        area.y + 1,
        room,
        &app.coach.input,
        &t!("Ask Coach"),
        on,
        false,
        bold(p.text),
    );
}

fn threads(app: &mut App, ui: &mut Ui, area: Rect) {
    let p = ui.p;
    let view = app.view("coach", json!({}));
    let list = view["threads"].as_array().cloned().unwrap_or_default();
    ui.card(area);
    ui.text(
        area.x + 3,
        area.y + 1,
        area.width,
        &t!("Chats"),
        bold(p.text),
    );
    let label = t!("+ New");
    ui.button(
        area.right() - width(&label) - 5,
        area.y + 1,
        &label,
        Kind::Plain,
        fresh,
    );
    let now = app.coach.id.clone();
    ui.page(
        "coach-threads",
        Rect::new(area.x + 1, area.y + 3, area.width - 2, area.height - 4),
        p.card,
        |ui, w| {
            if list.is_empty() {
                ui.wrap(
                    2,
                    0,
                    w - 4,
                    &t!("Your chats stay on this computer."),
                    fg(p.muted),
                );
            }
            for (i, thread) in list.iter().enumerate() {
                let y = i as u16 * 3;
                let id = thread["id"].as_str().unwrap_or("").to_string();
                let title = thread["title"].as_str().unwrap_or("").to_string();
                let on = now.as_deref() == Some(id.as_str());
                let place = Rect::new(0, y, w - 1, 2);
                let thing = Thing::Thread {
                    id: id.clone(),
                    name: title.clone(),
                };
                let chosen = ui.item_of(place, Some(thing), move |app| load(app, &id));
                ui.choose(place, chosen);
                let bg = if chosen && !p.flat { p.card2 } else { p.card };
                ui.text(
                    2,
                    y,
                    w - 4,
                    &title,
                    bold(if on { p.accent } else { p.text }).bg(bg),
                );
                let date = thread["at"].as_str().unwrap_or("");
                let day = if date.starts_with(&today()) {
                    t!("Today")
                } else {
                    short_day(date)
                };
                ui.text(2, y + 1, w - 4, &day, fg(mix(p.muted, bg, 0.9)).bg(bg));
            }
            list.len() as u16 * 3
        },
    );
}

fn common(app: &mut App, key: KeyEvent) -> bool {
    if !key.modifiers.contains(KeyModifiers::CONTROL) {
        return false;
    }
    match key.code {
        KeyCode::Char('n') => fresh(app),
        KeyCode::Char('t') => chats(app),
        KeyCode::Char('y') => {
            let open = app.coach.turns.iter().rposition(|turn| {
                matches!(
                    turn,
                    Turn::Proposal {
                        is: Is::Waiting,
                        ..
                    }
                )
            });
            if let Some(at) = open {
                decide(app, at, true);
            }
        }
        _ => return false,
    }
    true
}

pub fn type_key(app: &mut App, key: KeyEvent) -> bool {
    if common(app, key) {
        return true;
    }
    let empty = app.coach.input.text.is_empty();
    match key.code {
        KeyCode::Char('?') if empty => app.open(Help),
        KeyCode::Enter if !empty => {
            if !app.coach.busy() {
                let text = app.coach.input.take();
                app.sel.remove(&app.screen);
                send(app, text);
            }
        }
        KeyCode::Esc if app.coach.busy() => stop(app),
        KeyCode::Esc if !empty => {
            app.coach.input.take();
        }
        KeyCode::Esc => app.typing = false,
        _ => return app.coach.input.key(key),
    }
    true
}

pub fn key(app: &mut App, key: KeyEvent) -> bool {
    if common(app, key) {
        return true;
    }
    match key.code {
        KeyCode::Char('i') => app.typing = true,
        KeyCode::Char('n') => fresh(app),
        KeyCode::Char('t') => chats(app),
        KeyCode::Char('w') => logs::water(app),
        KeyCode::Esc if app.coach.busy() => stop(app),
        KeyCode::Char('d') | KeyCode::Delete => {
            let Some(Thing::Thread { id, name }) = app.chosen().and_then(|hit| hit.thing.clone())
            else {
                return false;
            };
            app.confirm(t!("Delete this chat?"), name, t!("Delete"), move |app| {
                delete(app, &id)
            });
        }
        _ => return false,
    }
    true
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::theme::Depth;

    #[test]
    fn formats_answers() {
        let p = Pal::new(&Value::Null, false, Depth::True);
        let plain = |text: &str, max| -> Vec<String> {
            markdown(text, max, &p)
                .iter()
                .map(|line| {
                    line.iter()
                        .map(|part| part.0.as_str())
                        .collect::<String>()
                        .trim_end()
                        .to_string()
                })
                .collect()
        };
        assert_eq!(
            plain("## Good **week**\n\n\n- one `two`\n- three four five", 14),
            ["Good week", "", "• one two", "• three four", "  five"]
        );
        assert_eq!(
            plain("| a | b |\n|---|---|\n| 1 | 2 |", 40),
            ["a  ·  b", "1  ·  2"]
        );
        assert!(plain("half **open", 40)[0].contains("open"));
    }
}
