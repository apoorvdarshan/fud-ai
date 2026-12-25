//! What screens draw with: text, cards, buttons, bars, the gauge, charts, and the places that can be
//! chosen with the keyboard or clicked.
use std::{collections::HashMap, sync::Arc, time::Instant};

use ratatui::{
    buffer::{Buffer, Cell},
    layout::Rect,
    style::{Color, Style},
};

use crate::{
    app::App,
    text::{Input, cut, emoji, pieces, width, wrap},
    theme::{Pal, bold, fg, luma, mix},
};

/// What a button does.
pub type Push = Box<dyn Fn(&mut App) + Send + Sync>;
pub type Act = Arc<dyn Fn(&mut App) + Send + Sync>;

/// What the letter keys work on when a place is chosen.
#[derive(Clone, Debug, PartialEq)]
pub enum Thing {
    Food {
        id: String,
        name: String,
        favorite: bool,
        planned: bool,
    },
    Entry {
        kind: &'static str,
        id: String,
        name: String,
    },
    Exercise {
        id: String,
        name: String,
    },
    Set {
        exercise: String,
        id: String,
    },
    Thread {
        id: String,
        name: String,
    },
}

#[derive(Clone)]
pub struct Hit {
    pub x: i32,
    pub y: i32,
    pub w: i32,
    pub h: i32,
    pub act: Act,
    pub thing: Option<Thing>,
    /// Part of the keyboard order.
    pub focus: bool,
    pub visible: bool,
}

#[derive(Default)]
pub struct Anim {
    pub on: bool,
    pub now: Option<Instant>,
    pub values: HashMap<String, (f64, f64, Instant)>,
    /// Something is still moving.
    pub moving: bool,
}

impl Anim {
    pub fn get(&mut self, key: &str, to: f64) -> f64 {
        self.from(key, 0.0, to)
    }

    pub fn from(&mut self, key: &str, start: f64, to: f64) -> f64 {
        let Some(now) = self.now.filter(|_| self.on) else {
            return to;
        };
        const LONG: f64 = 0.55;
        let value = |(from, to, at): (f64, f64, Instant)| {
            let part = (now.duration_since(at).as_secs_f64() / LONG).min(1.0);
            (
                from + (to - from) * (1.0 - (1.0 - part).powi(3)),
                part < 1.0,
            )
        };
        let entry = self.values.entry(key.into()).or_insert((start, to, now));
        if entry.1 != to {
            *entry = (value(*entry).0, to, now);
        }
        let (current, moving) = value(*entry);
        self.moving |= moving;
        current
    }

    pub fn forget(&mut self, prefix: &str) {
        self.values.retain(|key, _| !key.starts_with(prefix));
    }
}

pub struct Ui {
    pub buf: Buffer,
    pub p: Pal,
    pub hits: Vec<Hit>,
    pub wheels: Vec<(Rect, String)>,
    pub scroll: HashMap<String, i32>,
    pub anim: Anim,
    /// Chosen place, counted over the places in keyboard order.
    pub sel: Option<usize>,
    pub count: usize,
    pub cursor: Option<(i32, i32)>,
    /// Bring the chosen place into view.
    pub reveal: bool,
    /// Grows downwards while a page is drawn.
    grows: bool,
    pub tick: u64,
    /// Pictures to draw over the finished window: column, row, width, height.
    pub pictures: Vec<((i32, i32, u16, u16), String)>,
    /// Where the sheet is, so a click beside it closes it.
    pub place: Rect,
}

#[derive(Clone, Copy, PartialEq)]
pub enum Kind {
    Primary,
    Soft,
    Plain,
    Danger,
}

pub struct Series {
    pub points: Vec<(f64, f64)>,
    pub color: Color,
    pub thick: bool,
    pub dashed: bool,
    pub fill: bool,
}

pub struct Chart<'a> {
    pub series: Vec<Series>,
    pub x: (f64, f64),
    pub y: (f64, f64),
    pub goal: Option<f64>,
    pub x_labels: Vec<(f64, String)>,
    pub y_format: &'a dyn Fn(f64) -> String,
}

impl Ui {
    pub fn new(area: Rect, p: Pal) -> Self {
        let mut ui = Self {
            buf: Buffer::empty(area),
            p,
            hits: vec![],
            wheels: vec![],
            scroll: HashMap::new(),
            anim: Anim::default(),
            sel: None,
            count: 0,
            cursor: None,
            reveal: false,
            grows: false,
            tick: 0,
            pictures: vec![],
            place: area,
        };
        ui.fill(area, p.bg);
        ui
    }

    fn cell(&mut self, x: u16, y: u16) -> Option<&mut Cell> {
        if self.grows && y >= self.buf.area.height && y < 2000 {
            let (from, wide) = (self.buf.content.len(), self.buf.area.width);
            self.buf.resize(Rect::new(0, 0, wide, y + 12));
            let bg = self.p.bg;
            self.buf.content[from..].iter_mut().for_each(|cell| {
                cell.set_bg(bg);
            });
        }
        self.buf.cell_mut((x, y))
    }

    pub fn fill(&mut self, area: Rect, color: Color) {
        for y in area.y..area.bottom() {
            for x in area.x..area.right() {
                if let Some(cell) = self.cell(x, y) {
                    cell.reset();
                    cell.set_bg(color).set_fg(color);
                }
            }
        }
    }

    pub fn put(&mut self, x: u16, y: u16, symbol: &str, style: Style) {
        if let Some(cell) = self.cell(x, y) {
            cell.set_symbol(symbol).set_style(style);
        }
    }

    /// Draws one line, at most `max` columns, and says how wide it was.
    pub fn text(&mut self, x: u16, y: u16, max: u16, text: &str, style: Style) -> u16 {
        let mut at = 0;
        for (piece, wide) in pieces(&cut(text, max)) {
            if at + wide > max || wide == 0 {
                continue;
            }
            if let Some(cell) = self.cell(x + at, y) {
                cell.set_symbol(&piece).set_style(style);
            }
            if wide == 2
                && let Some(cell) = self.cell(x + at + 1, y)
            {
                let bg = cell.bg;
                cell.reset();
                cell.set_bg(style.bg.unwrap_or(bg));
            }
            at += wide;
        }
        at
    }

    pub fn right(&mut self, right: u16, y: u16, max: u16, text: &str, style: Style) -> u16 {
        let wide = width(text).min(max);
        self.text(right.saturating_sub(wide), y, wide, text, style)
    }

    pub fn center(&mut self, x: u16, y: u16, w: u16, text: &str, style: Style) -> u16 {
        let wide = width(text).min(w);
        self.text(x + (w - wide) / 2, y, wide, text, style)
    }

    pub fn spans(&mut self, x: u16, y: u16, max: u16, spans: &[(&str, Style)]) -> u16 {
        let mut at = 0;
        for (text, style) in spans {
            at += self.text(x + at, y, max.saturating_sub(at), text, *style);
        }
        at
    }

    pub fn center_spans(&mut self, x: u16, y: u16, w: u16, spans: &[(&str, Style)]) {
        let wide = spans.iter().map(|span| width(span.0)).sum::<u16>().min(w);
        self.spans(x + (w - wide) / 2, y, w, spans);
    }

    pub fn wrap(&mut self, x: u16, y: u16, w: u16, text: &str, style: Style) -> u16 {
        let lines = wrap(text, w);
        for (i, line) in lines.iter().enumerate() {
            self.text(x, y + i as u16, w, line, style);
        }
        lines.len() as u16
    }

    pub fn line(&mut self, x: u16, y: u16, w: u16) {
        for i in 0..w {
            self.put(x + i, y, "─", fg(self.p.line));
        }
    }

    /// A rounded card: its first and last row are half high, so the inside is `y+1..bottom-1`.
    pub fn card(&mut self, area: Rect) {
        self.card_in(area, self.p.card);
    }

    pub fn card_in(&mut self, area: Rect, color: Color) {
        if area.width < 2 || area.height < 2 {
            return;
        }
        let (left, right, top, low) = (area.x, area.right() - 1, area.y, area.bottom() - 1);
        if self.p.flat {
            self.fill(area, self.p.bg);
            let style = fg(if color == self.p.card {
                self.p.faint
            } else {
                color
            });
            for x in left + 1..right {
                self.put(x, top, "─", style);
                self.put(x, low, "─", style);
            }
            for y in top + 1..low {
                self.put(left, y, "│", style);
                self.put(right, y, "│", style);
            }
            for (x, y, sign) in [
                (left, top, "╭"),
                (right, top, "╮"),
                (left, low, "╰"),
                (right, low, "╯"),
            ] {
                self.put(x, y, sign, style);
            }
            return;
        }
        self.fill(
            Rect::new(area.x, area.y + 1, area.width, area.height - 2),
            color,
        );
        for x in left..=right {
            let (up, down) = match x {
                _ if x == left => ("▗", "▝"),
                _ if x == right => ("▖", "▘"),
                _ => ("▄", "▀"),
            };
            for (y, sign) in [(top, up), (low, down)] {
                if let Some(cell) = self.cell(x, y) {
                    let bg = cell.bg;
                    cell.reset();
                    cell.set_symbol(sign).set_fg(color).set_bg(bg);
                }
            }
        }
    }

    /// A sheet in the middle of the window, at most `w`×`h`. Gives the room inside, under its title.
    pub fn sheet(&mut self, area: Rect, w: u16, h: u16, title: &str, side: &str) -> Rect {
        let p = self.p;
        let (w, h) = (
            w.min(area.width.saturating_sub(2)),
            h.min(area.height.saturating_sub(1)),
        );
        let place = Rect::new(
            area.x + (area.width - w) / 2,
            area.y + (area.height - h) / 2,
            w,
            h,
        );
        self.place = place;
        self.card(place);
        let used = self.right(place.right() - 3, place.y + 1, w / 2, side, fg(p.muted));
        self.text(
            place.x + 3,
            place.y + 1,
            w.saturating_sub(7 + used),
            title,
            bold(p.text),
        );
        Rect::new(place.x + 2, place.y + 3, w - 4, h.saturating_sub(4))
    }

    pub fn click(&mut self, area: Rect, act: impl Fn(&mut App) + Send + Sync + 'static) {
        self.add(area, Arc::new(act), None, false);
    }

    fn add(&mut self, area: Rect, act: Act, thing: Option<Thing>, focus: bool) {
        let (x, y, w, h) = (
            area.x as i32,
            area.y as i32,
            area.width as i32,
            area.height as i32,
        );
        self.hits.push(Hit {
            x,
            y,
            w,
            h,
            act,
            thing,
            focus,
            visible: true,
        });
    }

    /// A place in keyboard order. True when it is the chosen one.
    pub fn item(&mut self, area: Rect, act: impl Fn(&mut App) + Send + Sync + 'static) -> bool {
        self.item_of(area, None, act)
    }

    pub fn item_of(
        &mut self,
        area: Rect,
        thing: Option<Thing>,
        act: impl Fn(&mut App) + Send + Sync + 'static,
    ) -> bool {
        self.add(area, Arc::new(act), thing, true);
        self.count += 1;
        self.sel == Some(self.count - 1)
    }

    /// The look of a chosen row inside a card.
    pub fn choose(&mut self, area: Rect, chosen: bool) {
        if !chosen {
            return;
        }
        if !self.p.flat {
            self.fill(area, self.p.card2);
        }
        for y in area.y..area.bottom() {
            self.put(area.x, y, "▎", bold(self.p.accent));
        }
    }

    pub fn button(
        &mut self,
        x: u16,
        y: u16,
        label: &str,
        kind: Kind,
        act: impl Fn(&mut App) + Send + Sync + 'static,
    ) -> u16 {
        let wide = width(label) + 4;
        let chosen = self.item(Rect::new(x, y, wide, 1), act);
        self.pill(x, y, label, kind, chosen);
        wide
    }

    pub fn pill(&mut self, x: u16, y: u16, label: &str, kind: Kind, chosen: bool) -> u16 {
        let p = self.p;
        let (bg, color) = match kind {
            Kind::Primary if chosen => (mix(p.text, p.accent, 0.28), p.on_accent),
            Kind::Primary => (p.accent, p.on_accent),
            Kind::Danger if chosen => (p.red, crate::theme::hex(0xFFFFFF)),
            Kind::Danger => (mix(p.red, p.card, 0.22), p.red),
            _ if chosen => (p.accent, p.on_accent),
            Kind::Soft => (p.card2, p.text),
            Kind::Plain => (p.card, p.accent),
        };
        let wide = width(label) + 4;
        if p.flat {
            let filled = kind == Kind::Primary || chosen;
            let style = if filled {
                bold(color).bg(p.accent)
            } else {
                fg(color)
            };
            let (left, right) = if chosen {
                ("▸ ", " ◂")
            } else if filled {
                ("  ", "  ")
            } else {
                ("[ ", " ]")
            };
            self.spans(x, y, wide, &[(left, style), (label, style), (right, style)]);
            return wide;
        }
        if kind == Kind::Plain && !chosen {
            self.text(x + 2, y, wide, label, bold(p.accent));
            return wide;
        }
        self.put(x, y, "▐", fg(bg));
        self.put(x + wide - 1, y, "▌", fg(bg));
        let style = bold(color).bg(bg);
        self.text(x + 1, y, wide, &format!(" {label} "), style);
        wide
    }

    /// Choices in one pill. `x` is the left edge; says how wide it was.
    pub fn segments(
        &mut self,
        x: u16,
        y: u16,
        labels: &[String],
        on: usize,
        act: impl Fn(&mut App, usize) + Send + Sync + 'static,
    ) -> u16 {
        let act = Arc::new(act);
        let p = self.p;
        let track = p.card2;
        let mut at = x;
        for (i, label) in labels.iter().enumerate() {
            let wide = width(label) + 2;
            let run = act.clone();
            let chosen = self.item(Rect::new(at, y, wide + 1, 1), move |app| run(app, i));
            let (bg, color) = if i == on {
                (p.accent, p.on_accent)
            } else {
                (track, if chosen { p.text } else { p.muted })
            };
            if p.flat {
                let style = if i == on {
                    bold(color).bg(bg)
                } else {
                    fg(color)
                };
                self.text(
                    at,
                    y,
                    wide,
                    &format!(
                        "{}{label}{}",
                        if chosen { "▸" } else { " " },
                        if chosen { "◂" } else { " " }
                    ),
                    style,
                );
            } else {
                let style = if i == on || chosen {
                    bold(color).bg(bg)
                } else {
                    fg(color).bg(bg)
                };
                self.text(at + 1, y, wide, &format!(" {label} "), style);
                let left = if i == 0 { p.card } else { track };
                if i == 0 {
                    self.put(at, y, "▐", fg(bg));
                } else {
                    self.put(
                        at,
                        y,
                        if i == on {
                            "▐"
                        } else if i == on + 1 {
                            "▌"
                        } else {
                            " "
                        },
                        fg(p.accent).bg(left),
                    );
                }
                if chosen {
                    self.put(
                        at + 1,
                        y,
                        "›",
                        bold(if i == on { p.on_accent } else { p.accent }).bg(bg),
                    );
                }
            }
            at += wide + u16::from(!p.flat);
            if i + 1 == labels.len() && !p.flat {
                self.put(at, y, "▌", fg(bg));
                at += 1;
            }
        }
        at - x
    }

    /// A line with a text field. `focus` shows the cursor.
    #[allow(clippy::too_many_arguments)]
    pub fn field(
        &mut self,
        x: u16,
        y: u16,
        w: u16,
        input: &Input,
        hint: &str,
        focus: bool,
        secret: bool,
        style: Style,
    ) {
        if input.text.is_empty() {
            self.text(
                x,
                y,
                w,
                hint,
                fg(self.p.faint).bg(style.bg.unwrap_or(self.p.card)),
            );
            if focus {
                self.cursor = Some((x as i32, y as i32));
            }
            return;
        }
        let shown = if secret {
            Input::new("•".repeat(input.text.chars().count()))
        } else {
            input.clone()
        };
        let (text, at) = shown.window(w);
        self.text(x, y, w, &text, style);
        if focus {
            self.cursor = Some(((x + at) as i32, y as i32));
        }
    }

    /// The phone's bar of slanted pieces, one row high.
    pub fn slant(&mut self, x: u16, y: u16, w: u16, part: f64, color: Color, back: Color) {
        let p = self.p;
        let part = part.clamp(0.0, 1.0);
        if p.flat {
            let on = (w as f64 * part).round() as u16;
            for i in 0..w {
                self.put(
                    x + i,
                    y,
                    if i < on { "█" } else { "·" },
                    fg(if i < on { color } else { p.faint }),
                );
            }
            return;
        }
        let empty = if luma(back) > 0.5 {
            mix(p.text, back, 0.12)
        } else {
            mix(p.text, back, 0.13)
        };
        let step = if w >= 24 { 5 } else { 4 };
        // Whole pieces over the full width: some are one wider than others.
        let last = i32::from(w);
        let pieces = (last / step).max(1);
        let ends: Vec<i32> = (1..=pieces).map(|i| i * last / pieces - 1).collect();
        let on = (part * last as f64).round() as i32;
        let pixel = |at: i32, top: bool| -> Option<Color> {
            let shifted = at - i32::from(top);
            if shifted < 0 || shifted >= last || ends.contains(&shifted) {
                return None;
            }
            Some(if shifted < on { color } else { empty })
        };
        for i in 0..w {
            let (top, low) = (pixel(i as i32, true), pixel(i as i32, false));
            let (sign, style) = match (top, low) {
                (Some(a), Some(b)) if a == b => ("█", fg(a).bg(back)),
                (Some(a), Some(b)) => ("▀", fg(a).bg(b)),
                (Some(a), None) => ("▀", fg(a).bg(back)),
                (None, Some(b)) => ("▄", fg(b).bg(back)),
                (None, None) => (" ", fg(back).bg(back)),
            };
            self.put(x + i, y, sign, style);
        }
    }

    /// Big numbers made of half blocks. 4 rows high when `large`, else 3.
    pub fn digits(&mut self, x: u16, y: u16, text: &str, large: bool, color: Color) -> u16 {
        let mut at = x;
        for letter in text.chars() {
            let rows = glyph(letter, large);
            let wide = rows[0].len() as u16;
            for (row, pair) in rows.chunks(2).enumerate() {
                for column in 0..wide as usize {
                    let on = |line: usize| {
                        pair.get(line)
                            .is_some_and(|line| line.as_bytes()[column] == b'#')
                    };
                    let sign = match (on(0), on(1)) {
                        (true, true) => "█",
                        (true, false) => "▀",
                        (false, true) => "▄",
                        _ => continue,
                    };
                    self.put(at + column as u16, y + row as u16, sign, fg(color));
                }
            }
            at += wide + 1;
        }
        at.saturating_sub(x + 1)
    }

    pub fn digits_width(text: &str, large: bool) -> u16 {
        text.chars()
            .map(|letter| glyph(letter, large)[0].len() as u16 + 1)
            .sum::<u16>()
            .saturating_sub(1)
    }

    /// The calorie gauge: an arc of ticks, `w` columns wide and `w / 4` rows high.
    pub fn gauge(&mut self, x: u16, y: u16, w: u16, part: f64, color: Color, back: Color) {
        let rows = gauge_rows(w);
        let radius = w as f64 - 0.5;
        let inner = radius * 0.83;
        let ticks = if w >= 40 { 37 } else { 27 };
        let empty = mix(self.p.text, back, 0.15);
        let on = (part.clamp(0.0, 1.0) * ticks as f64).round() as i32;
        let (cx, cy) = (w as f64 - 0.5, rows as f64 * 4.0 - 1.0);
        for row in 0..rows {
            for column in 0..w {
                let (mut bits, mut full, mut hollow) = (0u32, 0, 0);
                for (dx, dy, bit) in DOTS {
                    let px = column as f64 * 2.0 + dx as f64 - cx;
                    let py = cy - (row as f64 * 4.0 + dy as f64);
                    let far = px.hypot(py);
                    if py < -0.6 || far > radius + 0.3 || far < inner {
                        continue;
                    }
                    let turn = 1.0 - py.max(0.0).atan2(px) / std::f64::consts::PI;
                    let place = turn * ticks as f64;
                    if (place.fract() - 0.5).abs() > 0.28 {
                        continue;
                    }
                    bits |= bit;
                    if (place as i32) < on {
                        full += 1
                    } else {
                        hollow += 1
                    }
                }
                if bits > 0 {
                    let sign = char::from_u32(0x2800 + bits).unwrap_or(' ').to_string();
                    self.put(
                        x + column,
                        y + row,
                        &sign,
                        fg(if full >= hollow { color } else { empty }),
                    );
                }
            }
        }
    }

    /// Lines drawn with braille dots, with a soft area under the main one and labels on the right.
    pub fn chart(&mut self, area: Rect, chart: &Chart) {
        let p = self.p;
        let (y0, y1) = chart.y;
        if area.width < 12 || area.height < 3 || y1 <= y0 {
            return;
        }
        let labels: Vec<f64> = nice_steps(y0, y1, (area.height / 3).clamp(2, 6) as usize);
        let side = labels
            .iter()
            .map(|value| width(&(chart.y_format)(*value)))
            .max()
            .unwrap_or(0)
            + 1;
        let (w, h) = (area.width - side, area.height - 1);
        let span = (chart.x.1 - chart.x.0).max(1e-9);
        let row_of = |value: f64| (y1 - value) / (y1 - y0) * (h as f64 * 4.0 - 1.0);
        for value in &labels {
            let row = (row_of(*value) / 4.0) as u16;
            if row < h {
                for i in 0..w {
                    self.put(area.x + i, area.y + row, "─", fg(mix(p.line, p.card, 0.55)));
                }
                self.text(
                    area.x + w + 1,
                    area.y + row,
                    side,
                    &(chart.y_format)(*value),
                    fg(p.muted),
                );
            }
        }
        if let Some(goal) = chart.goal.filter(|goal| (y0..=y1).contains(goal)) {
            let row = (row_of(goal) / 4.0) as u16;
            for i in 0..w {
                self.put(area.x + i, area.y + row.min(h - 1), "╌", fg(p.green));
            }
        }
        let mut dots = vec![(0u32, p.accent, false); w as usize * h as usize];
        for series in &chart.series {
            let mut line = vec![None::<f64>; w as usize * 2];
            for pair in series.points.windows(2) {
                let place = |point: (f64, f64)| {
                    (
                        (point.0 - chart.x.0) / span * (w as f64 * 2.0 - 1.0),
                        row_of(point.1),
                    )
                };
                let (a, b) = (place(pair[0]), place(pair[1]));
                let steps = ((b.0 - a.0).abs().max((b.1 - a.1).abs()) * 1.5)
                    .ceil()
                    .max(1.0) as usize;
                for step in 0..=steps {
                    let part = step as f64 / steps as f64;
                    let (px, py) = (a.0 + (b.0 - a.0) * part, a.1 + (b.1 - a.1) * part);
                    if px < 0.0 || py < 0.0 || px >= w as f64 * 2.0 || py >= h as f64 * 4.0 {
                        continue;
                    }
                    let at = px.round() as usize;
                    if at < line.len() {
                        line[at] = Some(line[at].map_or(py, |old: f64| old.max(py)));
                    }
                    if series.dashed && (px as usize / 3) % 2 == 1 {
                        continue;
                    }
                    for extra in 0..if series.thick { 2 } else { 1 } {
                        let (dx, dy) = (at.min(w as usize * 2 - 1), py.round() as usize + extra);
                        if dy >= h as usize * 4 {
                            continue;
                        }
                        let cell = &mut dots[dy / 4 * w as usize + dx / 2];
                        let bit = DOTS
                            .iter()
                            .find(|dot| dot.0 as usize == dx % 2 && dot.1 as usize == dy % 4)
                            .map_or(0, |dot| dot.2);
                        if series.thick && !cell.2 {
                            *cell = (0, series.color, true);
                        }
                        if series.thick || !cell.2 {
                            cell.0 |= bit;
                            cell.1 = series.color;
                        }
                    }
                }
            }
            if series.fill && !p.flat {
                for column in 0..w {
                    // It starts under the line, whose own cells can't have two colours.
                    let (a, b) = (line[column as usize * 2], line[column as usize * 2 + 1]);
                    let Some(top) = a.into_iter().chain(b).reduce(f64::max) else {
                        continue;
                    };
                    let under = top.round() + if series.thick { 1.0 } else { 0.0 };
                    // The line's own cell too when most of it is under the line, so the edge has small steps.
                    let first = (under / 4.0) as u16 + u16::from(under % 4.0 > 1.0);
                    for row in first..h {
                        let depth = row as f32 / h as f32;
                        let tint = mix(
                            series.color,
                            p.card,
                            0.15 * (1.0 - depth * 0.9) * if row == first { 0.6 } else { 1.0 },
                        );
                        if let Some(cell) = self.cell(area.x + column, area.y + row) {
                            cell.set_bg(tint);
                        }
                    }
                }
            }
        }
        for (i, (bits, color, _)) in dots.iter().enumerate() {
            if *bits > 0 {
                let sign = char::from_u32(0x2800 + bits).unwrap_or(' ').to_string();
                self.put(
                    area.x + i as u16 % w,
                    area.y + i as u16 / w,
                    &sign,
                    fg(*color),
                );
            }
        }
        let mut free = area.x;
        for (value, label) in &chart.x_labels {
            let at = area.x + ((value - chart.x.0) / span * (w - 1) as f64) as u16;
            let wide = width(label);
            let start = at
                .saturating_sub(wide / 2)
                .clamp(area.x, (area.x + w).saturating_sub(wide).max(area.x));
            if start >= free {
                self.text(start, area.y + h, wide, label, fg(p.muted));
                free = start + wide + 2;
            }
        }
    }

    /// One bar per value, with an optional line for the goal.
    pub fn bars(
        &mut self,
        area: Rect,
        values: &[Option<f64>],
        goal: Option<f64>,
        color: Color,
        labels: &[String],
    ) {
        let p = self.p;
        let top = values
            .iter()
            .flatten()
            .copied()
            .fold(goal.unwrap_or(0.0), f64::max)
            * 1.08;
        if values.is_empty() || top <= 0.0 || area.height < 3 {
            return;
        }
        let h = area.height - 1;
        let each = (area.width as f64 / values.len() as f64).max(1.0);
        let gap = if each >= 3.0 { 1 } else { 0 };
        let thin = ["▁", "▂", "▃", "▄", "▅", "▆", "▇", "█"];
        let goal_row = goal.map(|goal| ((1.0 - goal / top) * h as f64) as u16);
        if let Some(row) = goal_row {
            for i in 0..area.width {
                self.put(area.x + i, area.y + row.min(h - 1), "╌", fg(p.muted));
            }
        }
        let mut free = 0;
        for (i, value) in values.iter().enumerate() {
            let from = (i as f64 * each) as u16;
            let to = (((i + 1) as f64 * each) as u16).min(area.width);
            let wide = to.saturating_sub(from).saturating_sub(gap).clamp(1, 14);
            let from = from
                + (to
                    .saturating_sub(from)
                    .saturating_sub(gap)
                    .saturating_sub(wide))
                    / 2;
            if from >= area.width {
                break;
            }
            let high = (value.unwrap_or(0.0) / top * h as f64 * 8.0).round() as u16;
            let over = goal.is_some_and(|goal| value.unwrap_or(0.0) > goal * 1.05);
            let tone = if over && color == p.accent {
                p.orange
            } else {
                color
            };
            for row in 0..h {
                let filled = high.saturating_sub((h - 1 - row) * 8).min(8);
                if filled == 0 {
                    continue;
                }
                for column in 0..wide.min(area.width - from) {
                    let mut style = fg(tone);
                    if goal_row == Some(row) && filled < 8 {
                        style = style.bg(p.card);
                    }
                    self.put(
                        area.x + from + column,
                        area.y + row,
                        thin[filled as usize - 1],
                        style,
                    );
                }
            }
            if let Some(label) = labels.get(i).filter(|label| !label.is_empty()) {
                let size = width(label);
                let start = (from + wide / 2)
                    .saturating_sub(size / 2)
                    .min(area.width.saturating_sub(size));
                if start >= free {
                    self.text(area.x + start, area.y + h, size, label, fg(p.muted));
                    free = start + size + 1;
                }
            }
        }
    }

    /// Small picture beside a food: its emoji on a soft tile, 6×2 or 4×1.
    pub fn tile(&mut self, x: u16, y: u16, sign: &str, tint: Option<Color>) {
        let p = self.p;
        let sign = emoji(sign);
        if p.flat {
            self.text(x + 1, y, 2, &sign, Style::new());
            return;
        }
        let color = tint.map_or(p.card2, |tint| mix(tint, p.card, 0.24));
        self.put(x, y, "▐", fg(color));
        self.put(x + 5, y, "▌", fg(color));
        for i in 1..5 {
            self.put(x + i, y, " ", fg(color).bg(color));
        }
        self.text(x + 2, y, 2, &sign, Style::new().bg(color));
    }

    pub fn spinner(&self) -> &'static str {
        ["⠋", "⠙", "⠹", "⠸", "⠼", "⠴", "⠦", "⠧", "⠇", "⠏"][self.tick as usize % 10]
    }

    /// Draws a page that can be longer than its place and scrolls it. `draw` says how many rows it used.
    pub fn page(
        &mut self,
        key: &str,
        area: Rect,
        bg: Color,
        draw: impl FnOnce(&mut Ui, u16) -> u16,
    ) {
        if area.width < 4 || area.height == 0 {
            return;
        }
        let mut inside = Ui::new(
            Rect::new(0, 0, area.width, area.height),
            Pal { bg, ..self.p },
        );
        inside.grows = true;
        inside.anim = std::mem::take(&mut self.anim);
        inside.scroll = std::mem::take(&mut self.scroll);
        (inside.sel, inside.count, inside.tick, inside.reveal) =
            (self.sel, self.count, self.tick, self.reveal);
        inside.p.bg = self.p.bg;
        let used = draw(&mut inside, area.width) as i32;
        self.anim = std::mem::take(&mut inside.anim);
        self.scroll = std::mem::take(&mut inside.scroll);
        let room = area.height as i32;
        let most = (used - room).max(0);
        let at = self.scroll.entry(key.into()).or_insert(0);
        if self.reveal {
            for (order, hit) in (self.count..).zip(inside.hits.iter().filter(|hit| hit.focus)) {
                if self.sel == Some(order) {
                    if hit.y - 1 < *at {
                        *at = if hit.y <= 4 { 0 } else { hit.y - 1 };
                    } else if hit.y + hit.h + 1 > *at + room {
                        *at = hit.y + hit.h + 1 - room;
                    }
                }
            }
        }
        *at = (*at).clamp(0, most);
        let from = *at;
        self.count = inside.count;
        let high = inside.buf.area.height as i32;
        for y in 0..room.min(high - from) {
            for x in 0..area.width {
                let cell = inside.buf[(x, (y + from) as u16)].clone();
                if let Some(target) = self.cell(area.x + x, area.y + y as u16) {
                    *target = cell;
                }
            }
        }
        for mut hit in inside.hits {
            hit.y -= from;
            hit.visible &= hit.y + hit.h > 0 && hit.y < room;
            (hit.x, hit.y) = (hit.x + area.x as i32, hit.y + area.y as i32);
            self.hits.push(hit);
        }
        for ((x, y, w, h), key) in inside.pictures {
            if y >= from && y + h as i32 <= from + room {
                self.pictures
                    .push(((x + area.x as i32, y - from + area.y as i32, w, h), key));
            }
        }
        for (mut place, name) in inside.wheels {
            place.y = (place.y as i32 - from).max(0) as u16 + area.y;
            place.x += area.x;
            self.wheels.push((place, name));
        }
        if let Some((x, y)) = inside
            .cursor
            .filter(|(_, y)| (from..from + room).contains(y))
        {
            self.cursor = Some((x + area.x as i32, y - from + area.y as i32));
        }
        if most > 0 {
            self.wheels.push((area, key.into()));
            let size = (room * room / used).max(1);
            let start = from * (room - size) / most;
            for y in start..start + size {
                // In the free column beside the page.
                self.put(
                    area.right(),
                    area.y + y as u16,
                    if self.p.flat { "┃" } else { "▐" },
                    fg(self.p.line),
                );
            }
        }
    }
}

pub fn gauge_rows(w: u16) -> u16 {
    w.div_ceil(4)
}

const DOTS: [(u8, u8, u32); 8] = [
    (0, 0, 1),
    (0, 1, 2),
    (0, 2, 4),
    (1, 0, 8),
    (1, 1, 16),
    (1, 2, 32),
    (0, 3, 64),
    (1, 3, 128),
];

/// Round numbers between two values.
pub fn nice_steps(low: f64, high: f64, most: usize) -> Vec<f64> {
    let rough = (high - low) / most.max(1) as f64;
    let power = 10f64.powf(rough.log10().floor());
    let step = [1.0, 2.0, 2.5, 5.0, 10.0]
        .iter()
        .map(|by| by * power)
        .find(|step| *step >= rough)
        .unwrap_or(power * 10.0);
    let mut value = (low / step).ceil() * step;
    let mut out = vec![];
    while value <= high + step * 1e-6 && out.len() < 20 {
        out.push(value);
        value += step;
    }
    out
}

fn glyph(letter: char, large: bool) -> &'static [&'static str] {
    if large {
        match letter {
            '0' => &[
                ".####.", "######", "##..##", "##..##", "##..##", "##..##", "######", ".####.",
            ],
            '1' => &[
                ".###", "####", "####", ".###", ".###", ".###", ".###", ".###",
            ],
            '2' => &[
                ".####.", "######", "##..##", "...###", "..###.", ".###..", "######", "######",
            ],
            '3' => &[
                "#####.", "######", "....##", ".#####", ".#####", "....##", "######", "#####.",
            ],
            '4' => &[
                "...###", "..####", ".##.##", "##..##", "######", "######", "....##", "....##",
            ],
            '5' => &[
                "######", "######", "##....", "#####.", "######", "....##", "######", "#####.",
            ],
            '6' => &[
                ".####.", "#####.", "##....", "#####.", "######", "##..##", "######", ".####.",
            ],
            '7' => &[
                "######", "######", "....##", "...###", "..###.", "..###.", ".###..", ".###..",
            ],
            '8' => &[
                ".####.", "######", "##..##", ".####.", "######", "##..##", "######", ".####.",
            ],
            '9' => &[
                ".####.", "######", "##..##", "######", ".#####", "....##", ".#####", ".####.",
            ],
            ',' => &["..", "..", "..", "..", "..", "##", "##", "#."],
            '.' => &["..", "..", "..", "..", "..", "..", "##", "##"],
            ':' => &["..", "##", "##", "..", "..", "##", "##", ".."],
            '-' | '−' => &[
                "....", "....", "....", "####", "####", "....", "....", "....",
            ],
            _ => &["..", "..", "..", "..", "..", "..", "..", ".."],
        }
    } else {
        match letter {
            '0' => &[".###.", "##.##", "##.##", "##.##", "##.##", ".###."],
            '1' => &[".##", "###", ".##", ".##", ".##", ".##"],
            '2' => &["####.", "...##", "..###", ".###.", "###..", "#####"],
            '3' => &["####.", "...##", ".###.", "...##", "...##", "####."],
            '4' => &["##.##", "##.##", "##.##", "#####", "...##", "...##"],
            '5' => &["#####", "##...", "####.", "...##", "...##", "####."],
            '6' => &[".###.", "##...", "####.", "##.##", "##.##", ".###."],
            '7' => &["#####", "...##", "..##.", "..##.", ".##..", ".##.."],
            '8' => &[".###.", "##.##", ".###.", "##.##", "##.##", ".###."],
            '9' => &[".###.", "##.##", "##.##", ".####", "...##", ".###."],
            ',' => &["..", "..", "..", "..", "##", ".#"],
            '.' => &["..", "..", "..", "..", "##", "##"],
            ':' => &["..", "##", "..", "..", "##", ".."],
            '-' | '−' => &["...", "...", "###", "...", "...", "..."],
            _ => &["..", "..", "..", "..", "..", ".."],
        }
    }
}

/// The pink mascot, two pixels to a character.
const MASCOT: [&str; 24] = [
    "..pp................",
    "..ptpp..............",
    "...pbtp.............",
    "...ptbtpp...........",
    "....pbtbtp..........",
    "....ptbtppcc........",
    ".....pppccccc.......",
    "....cbccccbccc......",
    "...ccccbccccccb.....",
    "..cccccccccbcccc....",
    "pppppppppppppppppppp",
    "pppppppppppppppppppp",
    "ppppccpppppppccppppp",
    "ppppccpppppppccpppp.",
    "ppccccccccccccccccp.",
    "ppccccccccccccccccp.",
    "ppcddddccccccddddcp.",
    "ppcewwecccccceweecp.",
    "ppcceeccccccccee.cp.",
    "ppkkccccccccccckkcp.",
    "ppccccccccccccccccp.",
    "pppppppp...pppppppp.",
    "ppppppp.....ppppppp.",
    ".pppp.........pppp..",
];

pub const MASCOT_SIZE: (u16, u16) = (20, 12);

impl Ui {
    /// `mood`: the eyes are closed now and then while it waits.
    pub fn mascot(&mut self, x: u16, y: u16, blink: bool) {
        let p = self.p;
        if p.mono {
            for (row, text) in [
                "  \\\\",
                "   \\\\_",
                "  (____)",
                "┌────────┐",
                "│ ▾    ▾ │",
                "│   ‿‿   │",
                "└──┐  ┌──┘",
            ]
            .iter()
            .enumerate()
            {
                self.text(x + 4, y + 3 + row as u16, 12, text, Style::new());
            }
            return;
        }
        let color = |row: usize, column: usize| -> Option<Color> {
            let sign = MASCOT[row].as_bytes()[column];
            Some(crate::theme::hex(match sign {
                b'p' => 0xFF5DB8,
                b't' => 0xF0C39A,
                b'b' => 0x7A4A2A,
                b'd' => 0x5A1A4A,
                b'e' | b'w' if blink => 0xFFF1D2,
                b'e' => 0x1E90FF,
                b'w' => 0x0B5FC0,
                b'k' => 0xFF86A8,
                b'c' => 0xFFF1D2,
                b'.' if row == 18 && column == 16 => 0xFFF1D2,
                _ => return None,
            }))
        };
        for row in 0..12 {
            for column in 0..20 {
                let (top, low) = (color(row * 2, column), color(row * 2 + 1, column));
                let (sign, style) = match (top, low) {
                    (Some(a), Some(b)) => ("▀", fg(a).bg(b)),
                    (Some(a), None) => ("▀", fg(a)),
                    (None, Some(b)) => ("▄", fg(b)),
                    _ => continue,
                };
                self.put(x + column as u16, y + row as u16, sign, style);
            }
        }
    }
}
