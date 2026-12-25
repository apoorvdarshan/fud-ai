//! Weight, calories, the forecast and the rest over a range of days.
use crossterm::event::{KeyCode, KeyEvent};
use fud_types::{Value, json, t};
use ratatui::layout::Rect;

use crate::{
    app::App,
    format::{day, shift, short, short_day, signed, today},
    sheets::logs,
    text::width,
    theme::{bold, fg, mix},
    ui::{Chart, Kind, Series, Ui},
};

const RANGES: [(&str, i64); 6] = [
    ("1W", 7),
    ("1M", 30),
    ("3M", 90),
    ("6M", 182),
    ("1Y", 365),
    ("All", 3650),
];

pub struct Progress {
    range: usize,
    back: i64,
    fat: bool,
}

impl Default for Progress {
    fn default() -> Self {
        Self {
            range: 2,
            back: 0,
            fat: false,
        }
    }
}

fn number(value: &Value) -> f64 {
    value.as_f64().unwrap_or(0.0)
}

fn at(date: &Value) -> f64 {
    let date = day(date.as_str().unwrap_or(""));
    chrono::Datelike::num_days_from_ce(&date) as f64
}

fn points(list: &Value, key: &str, by: impl Fn(f64) -> f64) -> Vec<(f64, f64)> {
    list.as_array()
        .into_iter()
        .flatten()
        .filter_map(|point| Some((at(&point["date"]), by(point[key].as_f64()?))))
        .collect()
}

/// Some days along the bottom.
fn day_labels(from: f64, to: f64, w: u16) -> Vec<(f64, String)> {
    let count = (w / 12).clamp(2, 8) as i64;
    let step = ((to - from) / count as f64).max(1.0);
    (0..=count)
        .map(|i| from + step * (i as f64 + 0.35))
        .filter(|at| *at <= to)
        .map(|at| {
            let date = chrono::NaiveDate::from_num_days_from_ce_opt(at as i32).unwrap_or_default();
            (
                at,
                if to - from > 400.0 {
                    date.format("%b %Y").to_string()
                } else {
                    date.format("%b %-d").to_string()
                },
            )
        })
        .collect()
}

pub fn weight_chart(app: &App, ui: &mut Ui, area: Rect, weight: &Value, from: &str, to: &str) {
    let units = app.units.clone();
    line_chart(
        ui,
        area,
        points(&weight["trend"], "kg", |kg| units.weight_value(kg)),
        points(&weight["points"], "kg", |kg| units.weight_value(kg)),
        weight["goalKg"].as_f64().map(|kg| units.weight_value(kg)),
        from,
        to,
    );
}

fn line_chart(
    ui: &mut Ui,
    area: Rect,
    trend: Vec<(f64, f64)>,
    raw: Vec<(f64, f64)>,
    goal: Option<f64>,
    from: &str,
    to: &str,
) {
    let p = ui.p;
    let all: Vec<f64> = trend.iter().chain(&raw).map(|point| point.1).collect();
    let Some(first) = trend
        .iter()
        .chain(&raw)
        .map(|point| point.0)
        .min_by(f64::total_cmp)
    else {
        return;
    };
    let (mut low, mut high) = (
        all.iter().copied().fold(f64::MAX, f64::min),
        all.iter().copied().fold(f64::MIN, f64::max),
    );
    // The goal is on the chart when it isn't so far that the line would be flat.
    let near = goal
        .filter(|goal| (goal - low).abs().min((goal - high).abs()) < (high - low).max(1.0) * 2.5);
    if let Some(goal) = near {
        (low, high) = (low.min(goal), high.max(goal));
    }
    let pad = ((high - low) * 0.12).max(0.4);
    let x0 = at(&from.into()).max(first);
    let x1 = at(&to.into()).max(x0 + 1.0);
    let main = if trend.len() > 1 {
        trend.clone()
    } else {
        raw.clone()
    };
    // The line draws itself from left to right the first time.
    let shown = ui.anim.get(&format!("line-{}-{from}", area.width), 1.0);
    let until = x0 + (x1 - x0) * shown;
    let cut = |list: Vec<(f64, f64)>| {
        list.into_iter()
            .filter(|point| point.0 <= until)
            .collect::<Vec<_>>()
    };
    let mut series = vec![];
    if trend.len() > 1 {
        series.push(Series {
            points: cut(raw),
            color: mix(p.accent, p.card, 0.42),
            thick: false,
            dashed: false,
            fill: false,
        });
    }
    series.push(Series {
        points: cut(main),
        color: p.accent,
        thick: true,
        dashed: false,
        fill: true,
    });
    ui.chart(
        area,
        &Chart {
            series,
            x: (x0, x1),
            y: (low - pad, high + pad),
            goal: near,
            x_labels: day_labels(x0, x1, area.width),
            y_format: &|value| short(value, 1),
        },
    );
}

/// Numbers with their names under them, side by side.
pub fn figures(ui: &mut Ui, x: u16, y: u16, w: u16, all: &[(String, String, bool)]) {
    let p = ui.p;
    let each = w / all.len().max(1) as u16;
    for (i, (value, name, strong)) in all.iter().enumerate() {
        let x = x + i as u16 * each;
        ui.center(
            x,
            y,
            each,
            value,
            bold(if *strong { p.accent } else { p.text }),
        );
        ui.center(x, y + 1, each, name, fg(p.muted));
        if i > 0 {
            ui.put(x, y, "│", fg(p.line));
            ui.put(x, y + 1, "│", fg(p.line));
        }
    }
}

pub fn draw(app: &mut App, ui: &mut Ui, area: Rect) {
    let p = ui.p;
    let to = shift(&today(), -app.progress.back);
    let from = shift(&to, 1 - RANGES[app.progress.range].1);
    let view = app.view("progress", json!({ "from": from, "to": to }));
    let roomy = area.height >= 28;
    let mut y = area.y + u16::from(roomy);
    let names: Vec<String> = RANGES.iter().map(|range| range.0.to_string()).collect();
    ui.p.card = p.bg;
    ui.segments(area.x, y, &names, app.progress.range, |app, i| {
        (app.progress.range, app.progress.back) = (i, 0)
    });
    ui.p.card = p.card;
    let title = if RANGES[app.progress.range].0 == "All" {
        t!("Everything")
    } else {
        format!("{} – {}", short_day(&from), short_day(&to))
    };
    let wide = width(&title);
    if area.width >= 34 + wide + 8 {
        let right = area.right() - 1;
        ui.text(right - wide - 2, y, wide, &title, bold(p.text));
        for (sign, x, by) in [("‹", right - wide - 4, 1), ("›", right, -1)] {
            ui.put(
                x,
                y,
                sign,
                bold(if by == -1 && app.progress.back == 0 {
                    p.faint
                } else {
                    p.accent
                }),
            );
            ui.click(Rect::new(x - 1, y, 3, 1), move |app| turn(app, by));
        }
    }
    y += 1 + u16::from(roomy);
    let body = Rect::new(area.x, y, area.width, area.bottom().saturating_sub(y));
    if view.is_null() {
        return;
    }
    if view["ok"] == false {
        ui.wrap(
            body.x + 1,
            body.y,
            body.width - 2,
            &crate::app::problem(&view),
            fg(p.muted),
        );
        return;
    }
    let columns = if area.width >= 170 {
        3
    } else if area.width >= 104 {
        2
    } else {
        1
    };
    let gap = 2;
    let each = (body.width - gap * (columns - 1)) / columns;
    ui.page("progress", body, p.bg, |ui, w| {
        type Block = fn(&mut App, &mut Ui, Rect, &Value, &str, &str) -> u16;
        let blocks: [Block; 7] = [
            weight,
            calories,
            forecast,
            energy,
            macros,
            water,
            measurements,
        ];
        let mut heights = vec![0u16; columns as usize];
        for block in blocks {
            // The next card goes where there is the most room.
            let column = (0..columns as usize)
                .min_by_key(|i| heights[*i])
                .unwrap_or(0);
            let x = column as u16 * (each + gap);
            let y = heights[column];
            let used = block(app, ui, Rect::new(x, y, each.min(w), 0), &view, &from, &to);
            if used > 0 {
                heights[column] += used + 1;
            }
        }
        heights.into_iter().max().unwrap_or(0)
    });
}

fn turn(app: &mut App, by: i64) {
    let step = RANGES[app.progress.range].1;
    app.progress.back = (app.progress.back + by * step).max(0);
}

pub fn key(app: &mut App, key: KeyEvent) -> bool {
    let state = &mut app.progress;
    match key.code {
        KeyCode::Char('[') => turn(app, 1),
        KeyCode::Char(']') => turn(app, -1),
        KeyCode::Char('-') => (state.range, state.back) = (state.range.saturating_sub(1), 0),
        KeyCode::Char('+' | '=') => {
            (state.range, state.back) = ((state.range + 1).min(RANGES.len() - 1), 0)
        }
        KeyCode::Char('w') => logs::weight(app),
        KeyCode::Char('f') => state.fat = !state.fat,
        KeyCode::Char('m') => logs::measurement(app),
        _ => return false,
    }
    true
}

fn title(ui: &mut Ui, area: Rect, h: u16, text: &str) {
    ui.card(Rect::new(area.x, area.y, area.width, h));
    ui.text(
        area.x + 3,
        area.y + 1,
        area.width - 6,
        text,
        bold(ui.p.text),
    );
}

fn weight(app: &mut App, ui: &mut Ui, area: Rect, view: &Value, from: &str, to: &str) -> u16 {
    let p = ui.p;
    let fat = app.progress.fat;
    let high = if app.size.height >= 40 { 24 } else { 19 };
    title(ui, area, high, "");
    let names = [t!("Weight"), t!("Body fat")];
    ui.segments(
        area.x + 2,
        area.y + 1,
        &names,
        usize::from(fat),
        |app, i| app.progress.fat = i == 1,
    );
    let label = if fat {
        t!("+ Log body fat")
    } else {
        t!("+ Log weight")
    };
    let wide = width(&label) + 4;
    ui.button(
        area.right() - wide - 1,
        area.y + 1,
        &label,
        Kind::Plain,
        move |app| {
            if fat {
                logs::body_fat(app)
            } else {
                logs::weight(app)
            }
        },
    );
    let x = area.x + 2;
    let w = area.width - 4;
    let units = app.units.clone();
    let place = Rect::new(area.x + 3, area.y + 6, area.width - 5, high - 8);
    if fat {
        let list = points(&view["bodyFat"]["points"], "percent", |value| value);
        let list = if list.is_empty() {
            points(&view["bodyFat"]["points"], "value", |value| value)
        } else {
            list
        };
        let Some(last) = list.last().copied() else {
            ui.center(
                x,
                area.y + 8,
                w,
                &t!("No body fat logged in these days"),
                fg(p.muted),
            );
            return high;
        };
        let goal = view["bodyFat"]["goal"].as_f64();
        let show = |value: f64| format!("{} %", short(value, 1));
        figures(
            ui,
            x,
            area.y + 3,
            w,
            &[
                (show(last.1), t!("Current"), true),
                (goal.map_or("–".into(), show), t!("Goal"), false),
                (
                    signed(last.1 - list[0].1, show(last.1 - list[0].1)),
                    t!("Change"),
                    false,
                ),
            ],
        );
        line_chart(ui, place, vec![], list, goal, from, to);
        return high;
    }
    let one = &view["weight"];
    let list = points(&one["points"], "kg", |kg| kg);
    if list.is_empty() {
        ui.center(
            x,
            area.y + 8,
            w,
            &t!("No weight logged in these days"),
            fg(p.muted),
        );
        return high;
    }
    let show = |value: &Value| value.as_f64().map_or("–".into(), |kg| units.weight(kg));
    let average = list.iter().map(|point| point.1).sum::<f64>() / list.len() as f64;
    let change = one["changeKg"]
        .as_f64()
        .map_or("–".into(), |kg| signed(kg, units.weight(kg)));
    let mut all = vec![
        (show(&one["latestKg"]), t!("Current"), true),
        (show(&one["goalKg"]), t!("Goal"), false),
        (change, t!("Change"), false),
    ];
    if w >= 56 {
        all.push((units.weight(average), t!("Average"), false));
    }
    if let Some(week) = one["perWeekKg"].as_f64().filter(|_| w >= 72) {
        all.push((signed(week, units.weight(week)), t!("A week"), false));
    }
    figures(ui, x, area.y + 3, w, &all);
    weight_chart(app, ui, place, one, from, to);
    ui.spans(
        area.x + 3,
        area.y + high - 2,
        w,
        &[
            ("━ ", bold(p.accent)),
            (&t!("Trend"), fg(p.muted)),
            ("   ─ ", fg(mix(p.accent, p.card, 0.5))),
            (&t!("Weigh-ins"), fg(p.muted)),
            ("   ╌ ", fg(p.green)),
            (&t!("Goal"), fg(p.muted)),
        ],
    );
    if let Some(text) = view["suddenChange"]["text"].as_str() {
        let rows = ui.wrap(area.x + 3, area.y + high, w - 2, text, fg(p.muted));
        return high + rows;
    }
    high
}

fn calories(app: &mut App, ui: &mut Ui, area: Rect, view: &Value, _: &str, _: &str) -> u16 {
    let p = ui.p;
    let one = &view["calories"];
    let mut days = one["days"].as_array().cloned().unwrap_or_default();
    title(ui, area, 15, &t!("Calories"));
    // Long ranges are shown by week, so a bar is never thinner than a character.
    let room = (area.width - 6) as usize;
    let by = days.len().div_ceil(room.max(1)).max(1);
    let by = if by > 1 { by.max(7) } else { 1 };
    if days.len() > 3650 / 2 {
        let first = days
            .iter()
            .position(|day| number(&day["eaten"]) > 0.0)
            .unwrap_or(0);
        days.drain(..first);
    }
    let grow = ui
        .anim
        .get(&format!("bars-{}-{}", days.len(), app.progress.back), 1.0);
    let bars: Vec<Option<f64>> = days
        .chunks(by)
        .map(|part| {
            let known: Vec<f64> = part
                .iter()
                .filter_map(|day| day["eaten"].as_f64())
                .filter(|kcal| *kcal > 0.0)
                .collect();
            (!known.is_empty()).then(|| {
                app.units
                    .energy_value(known.iter().sum::<f64>() / known.len() as f64)
                    * grow
            })
        })
        .collect();
    let every = (bars.len() / (room / 10).max(1)).max(1);
    let labels: Vec<String> = days
        .chunks(by)
        .enumerate()
        .map(|(i, part)| {
            let date = part[0]["date"].as_str().unwrap_or("");
            if bars.len() <= 8 {
                day(date).format("%a").to_string()
            } else if i % every == every / 2 {
                day(date).format("%b %-d").to_string()
            } else {
                String::new()
            }
        })
        .collect();
    let goal = one["averageGoal"]
        .as_f64()
        .or_else(|| days.iter().rev().find_map(|day| day["goal"].as_f64()));
    if let Some(average) = one["average"].as_f64() {
        let text = t!("average {}", app.units.kcal(average));
        let side = goal.map_or(String::new(), |goal| {
            t!("  goal {}", app.units.energy(goal))
        });
        let used = ui.right(area.right() - 3, area.y + 1, 18, &side, fg(p.muted));
        ui.right(
            area.right() - 3 - used,
            area.y + 1,
            24,
            &text,
            bold(p.accent),
        );
    }
    ui.bars(
        Rect::new(area.x + 3, area.y + 3, area.width - 6, 11),
        &bars,
        goal.map(|goal| app.units.energy_value(goal)),
        p.accent,
        &labels,
    );
    15
}

fn forecast(app: &mut App, ui: &mut Ui, area: Rect, view: &Value, _: &str, _: &str) -> u16 {
    let p = ui.p;
    let one = &view["forecast"];
    if !one.is_object() {
        return 0;
    }
    let units = app.units.clone();
    let w = area.width - 6;
    if one["locked"] == true || one["status"] == "locked" {
        let missing = one["missing"]
            .as_str()
            .or(one["reason"].as_str().filter(|text| text.contains(' ')))
            .map(str::to_string)
            .or_else(|| {
                let list: Vec<&str> = one["missing"]
                    .as_array()?
                    .iter()
                    .filter_map(Value::as_str)
                    .collect();
                (!list.is_empty()).then(|| list.join("\n"))
            });
        let text = missing
            .unwrap_or_else(|| t!("Log food on 7 days and your weight on 2 days to see it."));
        let rows = crate::text::wrap(&text, w).len() as u16;
        title(ui, area, rows + 4, &t!("Weight forecast"));
        ui.wrap(area.x + 3, area.y + 3, w, &text, fg(p.muted));
        return rows + 4;
    }
    let today_kg = one["todayKg"].as_f64().or(one["startKg"].as_f64());
    let level = one["levelOffKg"].as_f64();
    let goal = view["weight"]["goalKg"].as_f64();
    let days = one["goal"]["days"].as_f64();
    let h = 17;
    title(ui, area, h, &t!("Weight forecast"));
    let after = |count: f64| short_day(&shift(&today(), count as i64 - 1));
    let line = match (one["goal"]["status"].as_str(), days, goal) {
        (Some("reached"), ..) => t!("You are at your goal weight."),
        (_, Some(days), Some(goal)) => t!("{} around {}", units.weight(goal), after(days)),
        _ => one["text"].as_str().map_or_else(
            || t!("On this plan your weight stays about the same."),
            str::to_string,
        ),
    };
    ui.text(area.x + 3, area.y + 2, w, &line, bold(p.accent));
    let next = &one["next"];
    if let (Some(kg), Some(days)) = (next["kg"].as_f64(), next["days"].as_f64()) {
        let range = match (next["earliest"].as_f64(), next["latest"].as_f64()) {
            (Some(early), Some(late)) => t!(", between {} and {}", after(early), after(late)),
            _ => String::new(),
        };
        let first = t!("{} around {}", units.weight(kg), after(days));
        let range = if width(&first) + width(&range) <= w {
            range
        } else {
            String::new()
        };
        ui.text(
            area.x + 3,
            area.y + 3,
            w,
            &format!("{first}{range}"),
            fg(p.muted),
        );
    }
    if let (Some(now), Some(level)) = (today_kg, level) {
        // The curve of shared/weight-forecast: it comes closer to where the weight levels off.
        let balance = one["dailyBalance"].as_f64().unwrap_or(0.0);
        let rate = if (level - now).abs() > 1e-6 {
            balance / (level - now) / 7700.0
        } else {
            0.0
        };
        let until = days.map_or(120.0, |days| (days * 1.15).clamp(30.0, 400.0));
        let curve = |rate: f64, level: f64| -> Vec<(f64, f64)> {
            (0..=60)
                .map(|i| i as f64 / 60.0 * until)
                .map(|t| {
                    (
                        t,
                        units.weight_value(level + (now - level) * (-rate * t).exp()),
                    )
                })
                .collect()
        };
        let mut past = points(&view["weight"]["trend"], "kg", |kg| units.weight_value(kg));
        let zero = at(&today().into());
        past.retain(|point| point.0 >= zero - until / 3.0);
        past.iter_mut().for_each(|point| point.0 -= zero);
        let shown = ui.anim.get("forecast", 1.0);
        let mut plan = curve(rate, level);
        plan.truncate(((plan.len() as f64) * shown).ceil().max(2.0) as usize);
        let mut series = vec![];
        let habit = &one["habit"];
        if let (Some(level), Some(balance)) =
            (habit["levelOffKg"].as_f64(), habit["balance"].as_f64())
            && (level - now).abs() > 1e-6
        {
            series.push(Series {
                points: curve(balance / (level - now) / 7700.0, level),
                color: p.muted,
                thick: false,
                dashed: true,
                fill: false,
            });
        }
        series.push(Series {
            points: past.clone(),
            color: p.accent,
            thick: true,
            dashed: false,
            fill: false,
        });
        series.push(Series {
            points: plan.clone(),
            color: p.accent,
            thick: true,
            dashed: true,
            fill: false,
        });
        let every: Vec<f64> = series
            .iter()
            .flat_map(|one| one.points.iter().map(|point| point.1))
            .chain(
                goal.map(|kg| units.weight_value(kg))
                    .filter(|_| days.is_some()),
            )
            .collect();
        let (low, high) = (
            every.iter().copied().fold(f64::MAX, f64::min),
            every.iter().copied().fold(f64::MIN, f64::max),
        );
        let pad = ((high - low) * 0.1).max(0.3);
        let from = past.first().map_or(0.0, |point| point.0);
        let labels = day_labels(zero + from, zero + until, area.width)
            .into_iter()
            .map(|(at, label)| (at - zero, label))
            .collect();
        ui.chart(
            Rect::new(area.x + 3, area.y + 5, area.width - 5, h - 7),
            &Chart {
                series,
                x: (from, until),
                y: (low - pad, high + pad),
                goal: goal.map(|kg| units.weight_value(kg)),
                x_labels: labels,
                y_format: &|value| short(value, 1),
            },
        );
        ui.spans(
            area.x + 3,
            area.y + h - 2,
            w,
            &[
                ("╍ ", bold(p.accent)),
                (&t!("On your plan"), fg(p.muted)),
                ("   ╌ ", fg(p.muted)),
                (&t!("As you eat now"), fg(p.muted)),
                ("   ╌ ", fg(p.green)),
                (&t!("Goal"), fg(p.muted)),
            ],
        );
    }
    h
}

fn energy(app: &mut App, ui: &mut Ui, area: Rect, view: &Value, _: &str, _: &str) -> u16 {
    let p = ui.p;
    let (balance, maintenance) = (&view["energyBalance"], &view["maintenance"]);
    if balance["total"].is_null() && maintenance["kcal"].is_null() {
        return 0;
    }
    title(ui, area, 8, &t!("Energy balance"));
    let mut all = vec![];
    if let Some(total) = balance["total"].as_f64() {
        let days = number(&balance["days"]);
        all.push((
            signed(total, app.units.energy(total)),
            if total <= 0.0 {
                t!("Deficit, {} days", short(days, 0))
            } else {
                t!("Surplus, {} days", short(days, 0))
            },
            true,
        ));
        if let Some(kg) = balance["kg"].as_f64() {
            all.push((
                t!("≈ {}", signed(kg, app.units.weight(kg))),
                t!("By the numbers"),
                false,
            ));
        }
    }
    if let Some(kcal) = maintenance["kcal"].as_f64() {
        let margin = maintenance["margin"]
            .as_f64()
            .map_or(String::new(), |margin| {
                format!(" ± {}", app.units.energy(margin))
            });
        all.push((
            format!("{}{margin}", app.units.energy(kcal)),
            t!("Maintenance"),
            false,
        ));
    }
    figures(ui, area.x + 2, area.y + 3, area.width - 4, &all);
    let text = match (
        maintenance["source"].as_str(),
        maintenance["daysNeeded"]
            .as_f64()
            .filter(|days| *days > 0.0),
    ) {
        (Some("diary"), _) => t!("Learned from your food and weight."),
        (_, Some(days)) => t!(
            "From a formula. {} more days of food and weight make it yours.",
            short(days, 0)
        ),
        _ => t!("From a formula, until there is enough food and weight."),
    };
    ui.text(area.x + 3, area.y + 6, area.width - 6, &text, fg(p.muted));
    8
}

fn macros(_: &mut App, ui: &mut Ui, area: Rect, view: &Value, _: &str, _: &str) -> u16 {
    let p = ui.p;
    let averages = &view["macros"]["averages"];
    if !averages.is_object() {
        return 0;
    }
    title(ui, area, 15, &t!("Average day"));
    for (i, key) in ["protein", "carbs", "fat", "fiber"].iter().enumerate() {
        let one = &averages[*key];
        let value = one
            .as_f64()
            .or(one["average"].as_f64())
            .or(one["value"].as_f64())
            .or(one["eaten"].as_f64());
        let goal = one["goal"]
            .as_f64()
            .or(view["macros"]["goals"][*key].as_f64());
        let y = area.y + 3 + i as u16 * 3;
        let name = super::home::macro_name(key);
        ui.spans(
            area.x + 3,
            y,
            area.width,
            &[
                (&name, fg(p.muted)),
                (" ", fg(p.muted)),
                (
                    &value.map_or("–".into(), |value| t!("{} g", short(value, 0))),
                    bold(p.text),
                ),
            ],
        );
        if let Some(goal) = goal {
            ui.right(
                area.right() - 3,
                y,
                14,
                &t!("goal {} g", short(goal, 0)),
                fg(p.muted),
            );
        }
        {
            let part = ui.anim.get(
                &format!("average-{key}"),
                goal.filter(|goal| *goal > 0.0)
                    .map_or(0.0, |goal| value.unwrap_or(0.0) / goal),
            );
            ui.slant(area.x + 3, y + 1, area.width - 6, part, p.accent, p.card);
        }
    }
    15
}

fn water(app: &mut App, ui: &mut Ui, area: Rect, view: &Value, _: &str, _: &str) -> u16 {
    let p = ui.p;
    let days = view["water"]["days"]
        .as_array()
        .cloned()
        .unwrap_or_default();
    let known: Vec<f64> = days
        .iter()
        .filter_map(|day| day["ml"].as_f64())
        .filter(|ml| *ml > 0.0)
        .collect();
    if known.is_empty() {
        return 0;
    }
    title(ui, area, 10, &t!("Water"));
    ui.right(
        area.right() - 3,
        area.y + 1,
        24,
        &t!(
            "average {}",
            app.units
                .water(known.iter().sum::<f64>() / known.len() as f64)
        ),
        bold(p.water),
    );
    let room = (area.width - 6) as usize;
    let by = days.len().div_ceil(room).max(1);
    let grow = ui.anim.get("water-bars", 1.0);
    let bars: Vec<Option<f64>> = days
        .chunks(by)
        .map(|part| {
            let known: Vec<f64> = part
                .iter()
                .filter_map(|day| day["ml"].as_f64())
                .filter(|ml| *ml > 0.0)
                .collect();
            (!known.is_empty()).then(|| known.iter().sum::<f64>() / known.len() as f64 * grow)
        })
        .collect();
    let goal = view["water"]["goal"]
        .as_f64()
        .or_else(|| days.iter().rev().find_map(|day| day["goal"].as_f64()));
    ui.bars(
        Rect::new(area.x + 3, area.y + 3, area.width - 6, 6),
        &bars,
        goal,
        p.water,
        &[],
    );
    10
}

fn measurements(app: &mut App, ui: &mut Ui, area: Rect, view: &Value, _: &str, _: &str) -> u16 {
    let p = ui.p;
    let sites: Vec<(String, Vec<f64>)> = logs::SITES
        .iter()
        .filter_map(|(key, name)| {
            let list = view["measurements"][*key].as_array()?;
            let list: Vec<f64> = list
                .iter()
                .filter_map(|point| point["cm"].as_f64())
                .collect();
            (!list.is_empty()).then(|| ((*name).to_string(), list))
        })
        .collect();
    let h = if sites.is_empty() {
        5
    } else {
        sites.len() as u16 * 2 + 3
    };
    title(ui, area, h, &t!("Measurements"));
    let label = t!("+ Log");
    ui.button(
        area.right() - width(&label) - 5,
        area.y + 1,
        &label,
        Kind::Plain,
        logs::measurement,
    );
    if sites.is_empty() {
        ui.text(
            area.x + 3,
            area.y + 3,
            area.width - 6,
            &t!("Waist, hips and others show up here."),
            fg(p.muted),
        );
    }
    for (i, (name, list)) in sites.iter().enumerate() {
        let y = area.y + 3 + i as u16 * 2;
        ui.text(area.x + 3, y, 12, name, fg(p.muted));
        ui.text(
            area.x + 15,
            y,
            10,
            &app.units.length(list[list.len() - 1]),
            bold(p.text),
        );
        let change = list[list.len() - 1] - list[0];
        ui.right(
            area.right() - 3,
            y,
            10,
            &signed(change, short(app.units.length_value(change), 1)),
            fg(p.muted),
        );
        let room = area.width.saturating_sub(42).min(30) as usize;
        if list.len() > 1 && room > 4 {
            let (low, high) = (
                list.iter().copied().fold(f64::MAX, f64::min),
                list.iter().copied().fold(f64::MIN, f64::max),
            );
            for column in 0..room {
                let value = list[column * (list.len() - 1) / (room - 1)];
                let step = ((value - low) / (high - low).max(1e-9) * 7.0).round() as usize;
                ui.put(
                    area.x + 27 + column as u16,
                    y,
                    ["▁", "▂", "▃", "▄", "▅", "▆", "▇", "█"][step.min(7)],
                    fg(p.accent),
                );
            }
        }
    }
    h
}
