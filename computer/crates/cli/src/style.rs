//! Colours, bars and columns. Everything stays readable without colour, which `anstream` takes
//! out when the output isn't a terminal or `NO_COLOR` is set.
use std::io::{BufRead, IsTerminal, Write};

use unicode_width::UnicodeWidthStr;

use crate::{Done, problem};

pub const PINK: (u8, u8, u8) = (255, 55, 95);
pub const WATER: (u8, u8, u8) = (10, 132, 255);
pub const PROTEIN: (u8, u8, u8) = (255, 107, 138);
pub const CARBS: (u8, u8, u8) = (255, 179, 64);
pub const FAT: (u8, u8, u8) = (175, 130, 255);

/// Writes and never fails: the reader of a pipe may leave early.
pub fn say(text: impl AsRef<str>) {
    let mut out = anstream::stdout().lock();
    let _ = writeln!(out, "{}", text.as_ref());
    let _ = out.flush();
}

/// Beside the result, so it doesn't end up in a file or pipe.
pub fn note(text: impl AsRef<str>) {
    let _ = writeln!(anstream::stderr().lock(), "{}", text.as_ref());
}

pub fn complain(text: &str) {
    note(format!("{} {text}", paint(PINK, "✕")));
}

/// A line that the next one replaces. Only on a terminal.
pub fn working(text: &str) {
    if std::io::stderr().is_terminal() {
        let _ = write!(anstream::stderr().lock(), "\r\x1b[2K{}", dim(text));
        let _ = std::io::stderr().flush();
    }
}

/// Draws a text again in the place of the one before it, when that is still on the screen.
pub fn replace(old: &str, new: &str) {
    if old == new {
        return;
    }
    let lines = old.lines().count();
    let fits = terminal_size::terminal_size().is_some_and(|(columns, rows)| {
        usize::from(rows.0) > lines
            && old
                .lines()
                .all(|line| width(line) <= usize::from(columns.0))
    });
    say(if fits {
        format!("\x1b[{lines}A\x1b[J{new}")
    } else {
        format!("\n{new}")
    });
}

/// Turns while something is worked on, on a terminal.
pub async fn spinning<T>(text: &str, work: impl Future<Output = T>) -> T {
    tokio::pin!(work);
    let mut turns = tokio::time::interval(std::time::Duration::from_millis(120));
    for frame in "⠋⠙⠹⠸⠼⠴⠦⠧⠇⠏".chars().cycle() {
        tokio::select! {
            done = &mut work => {
                stop_working();
                return done;
            }
            _ = turns.tick() => working(&format!("{frame} {text}")),
        }
    }
    unreachable!("the frames start over")
}

pub fn stop_working() {
    if std::io::stderr().is_terminal() {
        let _ = write!(std::io::stderr().lock(), "\r\x1b[2K");
    }
}

pub fn can_ask() -> bool {
    std::io::stdin().is_terminal() && std::io::stderr().is_terminal()
}

/// One line from the person.
pub fn ask(question: &str) -> Done<String> {
    let _ = write!(anstream::stderr().lock(), "{question} ");
    let _ = std::io::stderr().flush();
    let mut line = String::new();
    if std::io::stdin().lock().read_line(&mut line)? == 0 {
        return Err(problem("Cancelled."));
    }
    Ok(line.trim().into())
}

pub fn agrees(question: &str, usually: bool) -> Done<bool> {
    let choices = if usually { "[Y/n]" } else { "[y/N]" };
    loop {
        match ask(&format!("{question} {}", dim(choices)))?
            .to_lowercase()
            .as_str()
        {
            "" => return Ok(usually),
            "y" | "yes" => return Ok(true),
            "n" | "no" => return Ok(false),
            _ => note("Type y or n."),
        }
    }
}

pub fn bold(text: impl AsRef<str>) -> String {
    format!("\x1b[1m{}\x1b[0m", text.as_ref())
}

pub fn dim(text: impl AsRef<str>) -> String {
    format!("\x1b[2m{}\x1b[0m", text.as_ref())
}

fn has_truecolor() -> bool {
    std::env::var("COLORTERM").is_ok_and(|colors| ["truecolor", "24bit"].contains(&colors.as_str()))
}

pub fn paint((red, green, blue): (u8, u8, u8), text: impl AsRef<str>) -> String {
    let color = if has_truecolor() {
        format!("38;2;{red};{green};{blue}")
    } else {
        // The 6 × 6 × 6 colours every terminal has.
        let step = |value: u8| (u16::from(value) * 5 + 127) / 255;
        format!(
            "38;5;{}",
            16 + 36 * step(red) + 6 * step(green) + step(blue)
        )
    };
    format!("\x1b[{color}m{}\x1b[0m", text.as_ref())
}

/// `#FF375F`
pub fn color(hex: &str) -> Option<(u8, u8, u8)> {
    let number =
        u32::from_str_radix(hex.strip_prefix('#').filter(|hex| hex.len() == 6)?, 16).ok()?;
    Some(((number >> 16) as u8, (number >> 8) as u8, number as u8))
}

/// The part that is done in full blocks, the rest in light ones, so it also reads without colour.
pub fn bar(done: f64, width: usize, color: (u8, u8, u8)) -> String {
    let done = if done.is_finite() {
        done.clamp(0.0, 1.0)
    } else {
        0.0
    };
    let mut full = (done * width as f64).round() as usize;
    if done > 0.0 {
        full = full.max(1);
    }
    format!(
        "{}{}",
        paint(color, "█".repeat(full)),
        dim("░".repeat(width - full))
    )
}

/// How many columns a text takes, without its colours.
pub fn width(text: &str) -> usize {
    anstream::adapter::strip_str(text).to_string().width()
}

pub fn left(text: &str, columns: usize) -> String {
    format!("{text}{}", " ".repeat(columns.saturating_sub(width(text))))
}

pub fn right(text: &str, columns: usize) -> String {
    format!("{}{text}", " ".repeat(columns.saturating_sub(width(text))))
}

/// Cut at the end when it is too long.
pub fn fit(text: &str, columns: usize) -> String {
    // A name comes from an AI or a file, so it can't be allowed to steer the terminal.
    let text: String = text.chars().filter(|letter| !letter.is_control()).collect();
    if text.width() <= columns {
        return left(&text, columns);
    }
    let mut cut = String::new();
    for letter in text.chars() {
        if format!("{cut}{letter}").width() >= columns {
            break;
        }
        cut.push(letter);
    }
    left(&(cut + "…"), columns)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn columns_line_up() {
        assert_eq!(width(&bar(0.5, 10, PINK)), 10);
        assert_eq!(width(&bar(9.0, 10, PINK)), 10);
        assert_eq!(
            anstream::adapter::strip_str(&bar(0.001, 4, PINK)).to_string(),
            "█░░░"
        );
        for name in [
            "Oats",
            "🥣 Porridge with a lot of berries",
            "日本のカレーライス大盛り",
            "\x1b[31mred",
        ] {
            assert_eq!(width(&fit(name, 12)), 12, "{name}");
        }
        assert_eq!(right(&bold("12"), 4), format!("  {}", bold("12")));
        assert_eq!(color("#FF375F"), Some(PINK));
        assert_eq!(color("pink"), None);
    }
}
