//! Health age and diet quality.
use fud_types::{Value, json, t};
use ratatui::layout::Rect;

use crate::{
    app::App,
    format::{short, signed},
    theme::{bold, fg},
    ui::{Chart, Series, Ui, gauge_rows},
};

pub fn draw(app: &mut App, ui: &mut Ui, area: Rect) {
    let p = ui.p;
    let view = app.view("health", json!({}));
    let roomy = area.height >= 28;
    let y = area.y + u16::from(roomy);
    // A narrow window has the name above already.
    let top = if app.narrow { area.y } else { y + 2 };
    if !app.narrow {
        ui.text(area.x + 1, y, area.width, &t!("Health"), bold(p.text));
    }
    let body = Rect::new(area.x, top, area.width, area.bottom().saturating_sub(top));
    if view.is_null() {
        return;
    }
    if view["ok"] == false || view["available"] == false {
        let text = view["message"]
            .as_str()
            .or(view["reason"].as_str())
            .unwrap_or("")
            .to_string();
        let text = if text.is_empty() || !text.contains(' ') {
            t!("Health age and the diet quality score are for people of 18 and older.")
        } else {
            text
        };
        ui.card(Rect::new(body.x, body.y, body.width, 5));
        ui.wrap(body.x + 3, body.y + 1, body.width - 6, &text, fg(p.muted));
        return;
    }
    let two = body.width >= 100;
    ui.page("health", body, p.bg, |ui, w| {
        let each = if two { (w - 2) / 2 } else { w };
        let left = age(ui, Rect::new(0, 0, each, 0), &view["healthAge"]);
        let (x, y) = if two { (each + 2, 0) } else { (0, left + 1) };
        let low = y + diet(ui, Rect::new(x, y, each, 0), &view["dietQuality"]);
        // Under the shorter column.
        let (at, under) = if two && left < low { (0, left) } else { (x, low) };
        let under = under + trend(ui, Rect::new(at, under + 1, each, 0), &view["trends"]);
        let end = low.max(left).max(under) + 1;
        ui.wrap(1, end, w - 2, &t!("Estimates from what is in your diary, made to show what helps. They are no medical advice."), fg(p.faint)) + end
    });
}

fn age(ui: &mut Ui, area: Rect, view: &Value) -> u16 {
    let p = ui.p;
    let (x, y, w) = (area.x + 3, area.y, area.width - 6);
    let Some(years) = view["years"].as_f64() else {
        ui.card(Rect::new(area.x, y, area.width, 6));
        ui.text(x, y + 1, w, &t!("Health age"), bold(p.text));
        ui.wrap(x, y + 3, w, &t!("It shows up once your height, weight and birthday are known, and when it is turned on in Settings."), fg(p.muted));
        return 6;
    };
    let factors = view["factors"].as_array().cloned().unwrap_or_default();
    let h = 11 + factors.len() as u16 * 2;
    ui.card(Rect::new(area.x, y, area.width, h));
    ui.text(x, y + 1, w, &t!("Health age"), bold(p.text));
    let delta = view["delta"].as_f64().unwrap_or(0.0);
    let good = delta <= 0.0;
    let shown = ui.anim.get("health-age", years);
    let wide = ui.digits(
        x,
        y + 3,
        &short(shown, 0),
        true,
        if good { p.green } else { p.orange },
    );
    let side = x + wide + 4;
    let room = (area.x + area.width).saturating_sub(side + 2);
    if let Some(real) = view["realAge"].as_f64() {
        ui.text(
            side,
            y + 4,
            room,
            &t!("Your age is {}", short(real, 0)),
            fg(p.muted),
        );
    }
    let text = match delta {
        delta if delta.abs() < 0.05 => t!("The same as your age"),
        delta if delta < 0.0 => t!("{} years younger", short(-delta, 1)),
        delta => t!("{} years older", short(delta, 1)),
    };
    ui.text(side, y + 5, room, &text, bold(p.text));
    ui.text(x, y + 8, w, &t!("What moves it"), fg(p.muted));
    let most = factors
        .iter()
        .filter_map(|one| one["years"].as_f64())
        .map(f64::abs)
        .fold(1.0, f64::max);
    let names = 18.min(w / 3);
    for (i, one) in factors.iter().enumerate() {
        let y = y + 10 + i as u16 * 2;
        let label = one["label"].as_str().unwrap_or("");
        ui.text(x, y, names, label, fg(p.text));
        let years = one["years"].as_f64().filter(|_| one["known"] != false);
        let bar = w.saturating_sub(names + 10);
        // Younger goes left of the middle, older right.
        let middle = x + names + bar / 2;
        for i in 0..bar {
            ui.put(x + names + i, y, "─", fg(p.line));
        }
        ui.put(middle, y, "┼", fg(p.muted));
        match years {
            Some(years) => {
                let grown = ui.anim.get(&format!("health-{label}"), years);
                let long = (grown.abs() / most * (bar / 2 - 1) as f64).round() as u16;
                for i in 1..=long {
                    let at = if years < 0.0 { middle - i } else { middle + i };
                    ui.put(
                        at,
                        y,
                        "━",
                        bold(if years < 0.0 { p.green } else { p.orange }),
                    );
                }
                let color = if years < 0.0 {
                    p.green
                } else if years > 0.0 {
                    p.orange
                } else {
                    p.muted
                };
                ui.right(x + w, y, 9, &signed(years, short(years, 1)), bold(color));
            }
            None => {
                ui.right(x + w, y, 9, &t!("unknown"), fg(p.faint));
            }
        }
    }
    h
}

pub fn grade(key: &str) -> String {
    match key {
        "excellent" => t!("Excellent"),
        "good" => t!("Good"),
        "fair" => t!("Fair"),
        "needsWork" => t!("Needs work"),
        other => other.to_string(),
    }
}

fn diet(ui: &mut Ui, area: Rect, view: &Value) -> u16 {
    let p = ui.p;
    let (x, y, w) = (area.x + 3, area.y, area.width - 6);
    let Some(score) = view["score"].as_f64() else {
        ui.card(Rect::new(area.x, y, area.width, 6));
        ui.text(x, y + 1, w, &t!("Diet quality"), bold(p.text));
        let days = view["daysNeeded"].as_f64().filter(|days| *days > 0.0);
        let text = days.map_or_else(
            || t!("It shows up when a few days have food with known nutrients."),
            |days| {
                t!(
                    "Log {} more days with their nutrients to see your score.",
                    short(days, 0)
                )
            },
        );
        ui.wrap(x, y + 3, w, &text, fg(p.muted));
        return 6;
    };
    let parts = view["parts"].as_array().cloned().unwrap_or_default();
    let gauge = 36.min(w / 4 * 4);
    let rows = gauge_rows(gauge);
    let h = rows + 4 + parts.len() as u16 * 2;
    ui.card(Rect::new(area.x, y, area.width, h));
    ui.text(x, y + 1, w, &t!("Diet quality"), bold(p.text));
    let days = view["days"]
        .as_f64()
        .map_or(String::new(), |days| t!("last {} days", short(days, 0)));
    ui.right(x + w, y + 1, 18, &days, fg(p.muted));
    let gx = x + (w - gauge) / 2;
    let shown = ui.anim.get("diet-score", score);
    let color = if score >= 60.0 {
        p.green
    } else if score >= 40.0 {
        p.orange
    } else {
        p.red
    };
    ui.gauge(gx, y + 2, gauge, shown / 100.0, color, p.card);
    let digits = short(shown, 0);
    let wide = Ui::digits_width(&digits, false);
    ui.digits(gx + (gauge - wide) / 2, y + rows - 3, &digits, false, color);
    ui.center(
        gx,
        y + rows,
        gauge,
        &grade(view["grade"].as_str().unwrap_or("")),
        bold(p.text),
    );
    let names = 22.min(w / 2);
    let weakest = view["weakest"].as_str().unwrap_or("");
    for (i, part) in parts.iter().enumerate() {
        let y = y + rows + 3 + i as u16 * 2;
        let weak = part["key"] == weakest;
        ui.text(
            x,
            y,
            names - 1,
            part["label"].as_str().unwrap_or(""),
            if weak { bold(p.text) } else { fg(p.muted) },
        );
        let value = part["score"].as_f64();
        let share = ui
            .anim
            .get(&format!("diet-{i}"), value.unwrap_or(0.0) / 100.0);
        ui.slant(
            x + names,
            y,
            w - names - 5,
            share,
            if weak { p.orange } else { p.accent },
            p.card,
        );
        ui.right(
            x + w,
            y,
            4,
            &value.map_or("–".into(), |value| short(value, 0)),
            bold(p.text),
        );
    }
    h
}

fn trend(ui: &mut Ui, area: Rect, view: &Value) -> u16 {
    let p = ui.p;
    let points: Vec<(f64, f64)> = view
        .as_array()
        .into_iter()
        .flatten()
        .enumerate()
        .filter_map(|(i, week)| Some((i as f64, week["dietQuality"].as_f64()?)))
        .collect();
    if points.len() < 2 {
        return 0;
    }
    ui.card(Rect::new(area.x, area.y, area.width, 11));
    ui.text(
        area.x + 3,
        area.y + 1,
        area.width,
        &t!("Diet quality by week"),
        bold(p.text),
    );
    let (first, last) = (points[0].0, points[points.len() - 1].0);
    let low = points.iter().map(|point| point.1).fold(f64::MAX, f64::min);
    let high = points.iter().map(|point| point.1).fold(f64::MIN, f64::max);
    let labels = vec![
        (first, t!("{} weeks ago", short(last - first, 0))),
        (last, t!("now")),
    ];
    let series = vec![Series {
        points,
        color: p.accent,
        thick: true,
        dashed: false,
        fill: true,
    }];
    let chart = Chart {
        series,
        x: (first, last),
        y: ((low - 6.0).max(0.0), (high + 6.0).min(100.0)),
        goal: None,
        x_labels: labels,
        y_format: &|value| short(value, 0),
    };
    ui.chart(Rect::new(area.x + 3, area.y + 3, area.width - 5, 7), &chart);
    12
}
