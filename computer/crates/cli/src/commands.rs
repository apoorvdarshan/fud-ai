//! The small commands: a day, a week, water, weight and files.
use std::{
    io::IsTerminal,
    path::{Path, PathBuf},
    time::Duration,
};

use chrono::{Days, Local, NaiveDate};
use fud_link::{PhoneDiary, reasons};
use fud_types::{Diary, DiaryKind, Value, config_folder, json, t};

use crate::{
    Context, Done, Problem, args, checked, problem, quiet,
    show::{self, Units},
    style::{agrees, bold, can_ask, dim, note, paint, replace, say, stop_working, working},
};

const KO_FI: &str = "https://ko-fi.com/apoorvdarshan";
const SPONSORS: &str = "https://github.com/sponsors/apoorvdarshan";

impl Context {
    pub async fn view(&self, name: &str, args: Value) -> Done<Value> {
        checked(self.current.view(name, args).await)
    }

    pub async fn state(&self) -> Done<Value> {
        self.view("state", json!({})).await
    }

    pub fn phone(&self) -> Option<std::sync::Arc<PhoneDiary>> {
        (self.current.kind() == DiaryKind::Phone)
            .then(|| self.current.phone())
            .flatten()
    }

    /// Before a screen: reaches the phone, or gets ready to show what was read last.
    pub async fn ready(&self) -> Done {
        if !self.current.is_set_up() {
            return Err(problem(t!(
                "There is no diary yet. Start one on this computer with fud-ai web, or connect your phone with fud-ai connect."
            )));
        }
        if let Some(phone) = self.phone() {
            working(&t!("Looking for your phone"));
            // The screen itself says what happened when it has nothing to show.
            let _ = phone.refresh().await;
            stop_working();
        }
        Ok(())
    }

    pub fn print(&self, value: &Value) {
        say(serde_json::to_string_pretty(value).unwrap_or_default());
    }
}

pub fn welcome(context: &Context) -> Done {
    let row = |command: &str, what: String| {
        format!(
            "  {}{what}",
            crate::style::left(&paint(crate::style::PINK, command), 26)
        )
    };
    let mut lines = vec![
        bold(t!("Fud AI")) + " " + &dim(env!("CARGO_PKG_VERSION")),
        t!("Calorie tracker with your own AI. Free, with or without a phone."),
        String::new(),
    ];
    lines.extend([
        row("fud-ai web", t!("Open it in your browser")),
        row("fud-ai tui", t!("Open it in this terminal")),
        row("fud-ai log 2 eggs", t!("Log food in your own words")),
        row("fud-ai today", t!("See your day")),
        row("fud-ai connect", t!("Use the diary on your phone")),
        row("fud-ai ai connect", t!("Connect your AI")),
        row("fud-ai demo", t!("Look around with a made-up diary")),
        String::new(),
    ]);
    lines.push(match context.phone() {
        Some(phone) => t!("The diary of {} is in use.", phone.phone_name()),
        None if context.current.is_set_up() => t!("The diary on this computer is in use."),
        None => t!("Start with fud-ai web, or fud-ai connect if you have the app on your phone."),
    });
    lines.push(dim(t!("fud-ai help shows every command.")));
    say(lines.join("\n"));
    Ok(())
}

pub fn about() {
    let links = [
        (t!("Website"), "https://www.fud-ai.app"),
        (t!("iPhone app"), reasons::APP_STORE),
        (t!("Android app"), reasons::GOOGLE_PLAY),
        (t!("Source code"), "https://github.com/apoorvdarshan/fud-ai"),
        (t!("Ko-fi"), KO_FI),
        (t!("GitHub Sponsors"), SPONSORS),
    ];
    let mut lines = vec![
        bold(t!("Fud AI {}", env!("CARGO_PKG_VERSION"))),
        t!("Everything is free. Ko-fi and GitHub Sponsors help keep it going."),
        String::new(),
    ];
    lines.extend(
        links
            .iter()
            .map(|(label, link)| format!("  {}{link}", crate::style::left(label, 18))),
    );
    lines.push(String::new());
    lines.push(t!("Your files are in {}", config_folder().display()));
    lines.push(dim(t!(
        "Nutrition numbers are estimates, not medical advice."
    )));
    say(lines.join("\n"));
}

/// Shows one screen. The computer's diary, or the last copy of the phone's, is there at once.
/// The phone is asked after that: on a terminal the screen is then drawn again in its place.
async fn screen(
    context: &Context,
    name: &str,
    args: Value,
    fresh: bool,
    draw: impl Fn(&Value, &Value) -> String,
) -> Done {
    if !context.current.is_set_up()
        || fresh
        || context.phone().is_some_and(|phone| !phone.has_copy())
    {
        context.ready().await?;
    }
    let view = context.view(name, args.clone()).await?;
    let updated_at = show::time(&view["updatedAt"]);
    let (phone, is_terminal) = (
        context.phone().filter(|_| updated_at.is_some() && !fresh),
        std::io::stdout().is_terminal(),
    );
    if context.json {
        context.print(&view);
    }
    let mut state = if context.json {
        Value::Null
    } else {
        context.state().await?
    };
    let Some(phone) = phone else {
        if !context.json {
            say(draw(&view, &state));
        }
        return Ok(());
    };
    if context.json || !is_terminal {
        if !context.json {
            say(draw(&view, &state));
        }
        if updated_at.is_some_and(|at| (Local::now() - at).num_seconds().abs() > 15) {
            quiet::start(&[name, &args.to_string()]);
        }
        return Ok(());
    }
    state["asking"] = true.into();
    let first = draw(&view, &state);
    say(&first);
    let again = tokio::time::timeout(Duration::from_millis(2500), async {
        let _ = phone.refresh().await;
        Ok::<_, Problem>((context.view(name, args).await?, context.state().await?))
    });
    let (view, mut state) = match again.await {
        Ok(again) => again?,
        Err(_) => (view, state),
    };
    state["asking"] = false.into();
    replace(&first, &draw(&view, &state));
    Ok(())
}

pub async fn today(context: &Context, date: Option<NaiveDate>, fresh: bool) -> Done {
    let date = date.unwrap_or_else(|| Local::now().date_naive());
    screen(
        context,
        "home",
        json!({ "date": date.to_string() }),
        fresh,
        show::today,
    )
    .await
}

pub async fn week(context: &Context, fresh: bool) -> Done {
    let today = Local::now().date_naive();
    let days: Vec<NaiveDate> = (0..7).rev().map(|ago| today - Days::new(ago)).collect();
    let args = json!({ "from": days[0].to_string(), "to": today.to_string() });
    screen(context, "progress", args, fresh, |progress, state| {
        show::week(progress, &days, state)
    })
    .await
}

/// "77.5kg" → (77.5, "kg"). A comma can be the decimal point.
fn amount(text: &str) -> Option<(f64, String)> {
    let text = text.trim().to_lowercase().replace(',', ".");
    let end = text
        .find(|letter: char| !letter.is_ascii_digit() && letter != '.')
        .unwrap_or(text.len());
    let value: f64 = text[..end]
        .parse()
        .ok()
        .filter(|value: &f64| *value > 0.0 && value.is_finite())?;
    Some((value, text[end..].trim().trim_end_matches('.').into()))
}

fn water_amount(text: &str, usual: &str) -> Option<(f64, &'static str)> {
    let (value, unit) = amount(text)?;
    let unit = if unit.is_empty() { usual } else { &unit };
    let unit = match unit {
        "ml" | "milliliter" | "milliliters" | "millilitre" | "millilitres" => "ml",
        "l" | "liter" | "liters" | "litre" | "litres" => "l",
        "oz" | "fl oz" | "floz" | "ounce" | "ounces" => "oz",
        "cup" | "cups" => "cup",
        "glass" | "glasses" => "glass",
        _ => return None,
    };
    Some((value, unit))
}

fn weight_amount(text: &str, usual: &str) -> Option<(f64, &'static str)> {
    let (value, unit) = amount(text)?;
    match if unit.is_empty() { usual } else { &unit } {
        "kg" | "kgs" | "kilo" | "kilos" => Some((value, "kg")),
        "lb" | "lbs" | "pound" | "pounds" => Some((value, "lb")),
        _ => None,
    }
}

/// Saves, then says what was saved and whether it waits for the phone.
async fn save(
    context: &Context,
    name: &str,
    mut args: Value,
    date: Option<NaiveDate>,
    what: String,
) -> Done {
    if let Some(date) = date {
        args["date"] = date.to_string().into();
    }
    let answer = checked(context.current.call(name, args).await)?;
    if context.json {
        context.print(&answer);
    } else {
        say(saved(&answer, &what));
    }
    if context.phone().is_some() && answer["saved_for_later"] != true {
        // The next command shows it without asking the phone first.
        let date = date.unwrap_or_else(|| Local::now().date_naive());
        context
            .current
            .view("home", json!({ "date": date.to_string() }))
            .await;
    }
    Ok(())
}

pub fn saved(answer: &Value, what: &str) -> String {
    let mark = paint((52, 199, 89), "✓");
    if answer["saved_for_later"] == true {
        t!("{mark} Kept {what}. It is added when Fud AI is open on your phone again.")
    } else {
        t!("{mark} Logged {what}.")
    }
}

/// A question about units doesn't need the phone when it was given with the number.
async fn usual_units(context: &Context, text: &str) -> Done<Units> {
    let has_unit = text.chars().any(char::is_alphabetic);
    Ok(Units::of(&if has_unit {
        Value::Null
    } else {
        context.state().await?
    }))
}

pub async fn water(context: &Context, text: &str, date: Option<NaiveDate>) -> Done {
    let usual = usual_units(context, text).await?;
    let (value, unit) = water_amount(text, usual.water_unit()).ok_or_else(|| {
        problem(t!(
            "Write an amount such as 500ml, 0.5l, 16oz or 2 glasses."
        ))
    })?;
    let shown = match unit {
        "cup" | "glass" if value != 1.0 => {
            format!("{value} {unit}{}", if unit == "glass" { "es" } else { "s" })
        }
        _ => format!("{value} {unit}"),
    };
    save(
        context,
        "log_water",
        json!({ "amount": value, "unit": unit }),
        date,
        t!("{shown} of water"),
    )
    .await
}

pub async fn weight(context: &Context, text: &str, date: Option<NaiveDate>) -> Done {
    let usual = usual_units(context, text).await?;
    let (value, unit) = weight_amount(text, usual.weight_unit())
        .ok_or_else(|| problem(t!("Write a weight such as 77kg or 170lb.")))?;
    save(
        context,
        "log_weight",
        json!({ "value": value, "unit": unit }),
        date,
        t!("{value} {unit}"),
    )
    .await
}

/// The content of a file from the diary, whatever the answer calls it.
fn content(answer: &Value) -> String {
    let field = ["text", "data", "content", "backup"]
        .into_iter()
        .map(|key| &answer[key])
        .find(|value| !value.is_null());
    field.map_or_else(
        || answer.to_string(),
        |value| {
            value
                .as_str()
                .map_or_else(|| value.to_string(), String::from)
        },
    )
}

/// Never over a file that is there already.
fn write_new(file: &Path, text: &str) -> Done {
    use std::io::Write;
    let mut options = std::fs::OpenOptions::new();
    options.write(true).create_new(true);
    #[cfg(unix)]
    std::os::unix::fs::OpenOptionsExt::mode(&mut options, 0o600);
    let written = options
        .open(file)
        .and_then(|mut open| open.write_all(text.as_bytes()));
    written.map_err(|error| match error.kind() {
        std::io::ErrorKind::AlreadyExists => problem(t!(
            "{} exists already. Choose another name.",
            file.display()
        )),
        _ => problem(t!("{} couldn't be written: {error}", file.display())),
    })
}

fn read(file: &Path) -> Done<String> {
    std::fs::read_to_string(file)
        .map_err(|error| problem(t!("{} couldn't be read: {error}", file.display())))
}

pub async fn export(
    context: &Context,
    format: args::Format,
    from: Option<NaiveDate>,
    to: Option<NaiveDate>,
    output: Option<PathBuf>,
) -> Done {
    context.ready().await?;
    let mut args = json!({ "format": args::word(format) });
    for (key, day) in [("from", from), ("to", to)] {
        if let Some(day) = day {
            args[key] = day.to_string().into();
        }
    }
    let text = content(&checked(context.current.act("export", args).await)?);
    match output {
        Some(file) => {
            write_new(&file, &text)?;
            note(t!("Saved {}", file.display()));
        }
        None => say(text.trim_end()),
    }
    Ok(())
}

pub async fn import(context: &Context, file: &Path) -> Done {
    let text = read(file)?;
    if serde_json::from_str::<Value>(text.trim_start_matches('\u{feff}')).is_err() {
        return Err(problem(t!(
            "{} isn't a diary file Fud AI can add. It reads the JSON export of the app, or of fud-ai export --format json.",
            file.display()
        )));
    }
    let answer = checked(context.current.act("import", json!({ "text": text })).await)?;
    if context.json {
        context.print(&answer);
        return Ok(());
    }
    let count = |key: &str| answer[key].as_u64().unwrap_or(0);
    say(match count("added") {
        0 => t!("Nothing was added. Everything in this file is in the diary already."),
        1 => t!("Added 1 entry."),
        added => t!("Added {added} entries."),
    });
    if count("added") > 0 && count("skipped") > 0 {
        say(dim(t!("{} were in the diary already.", count("skipped"))));
    }
    Ok(())
}

pub async fn backup(context: &Context, output: Option<PathBuf>) -> Done {
    context.ready().await?;
    let text = content(&checked(context.current.act("backup", json!({})).await)?);
    let file = output.unwrap_or_else(|| {
        format!("fud-ai-backup-{}.json", Local::now().format("%Y-%m-%d")).into()
    });
    write_new(&file, &text)?;
    say(t!(
        "Saved {}. It holds your whole diary, so keep it somewhere safe.",
        file.display()
    ));
    Ok(())
}

pub async fn restore(context: &Context, file: &Path, yes: bool) -> Done {
    let text = read(file)?;
    if context.current.kind() == DiaryKind::Phone {
        return Err(problem(t!(
            "A backup can only replace the diary on this computer. Run fud-ai link computer first."
        )));
    }
    if !yes {
        if !can_ask() {
            return Err(problem(t!(
                "This replaces the diary on this computer. Add --yes to do it."
            )));
        }
        if !agrees(
            &t!("Replace the diary on this computer with this backup?"),
            false,
        )? {
            return Err(problem(t!("Nothing changed.")));
        }
    }
    checked(
        context
            .current
            .act("restore", json!({ "text": text, "data": text }))
            .await,
    )?;
    say(t!(
        "The diary on this computer is the one from the backup now."
    ));
    Ok(())
}

/// Runs this program again with its own empty folder, so nothing of the person's is near.
pub async fn demo(app: args::App, port: Option<u16>, no_open: bool) -> Done {
    let folder = tempfile::Builder::new().prefix("fud-ai-demo-").tempdir()?;
    note(dim(t!(
        "This diary is made up and is deleted when you leave."
    )));
    let mut command = tokio::process::Command::new(std::env::current_exe()?);
    command
        .arg("demo-here")
        .arg(args::word(app))
        .env("FUD_AI_HOME", folder.path())
        .env("FUD_AI_NO_DISCOVERY", "1")
        .kill_on_drop(true);
    if let Some(port) = port {
        command.arg("--port").arg(port.to_string());
    }
    if no_open {
        command.arg("--no-open");
    }
    let mut running = command.spawn()?;
    // Ctrl+C reaches both. This one stays to delete the folder.
    let closed = closed();
    tokio::pin!(closed);
    let status = loop {
        tokio::select! {
            status = running.wait() => break status?,
            _ = tokio::signal::ctrl_c() => {}
            () = &mut closed => {
                running.kill().await?;
                return Ok(());
            }
        }
    };
    drop(folder);
    if status.success() || status.code().is_none() {
        Ok(())
    } else {
        Err(problem(t!("The demo couldn't start.")))
    }
}

/// The terminal window was closed, or something asked this program to end.
async fn closed() {
    #[cfg(unix)]
    {
        use tokio::signal::unix::{SignalKind, signal};
        if let (Ok(mut window), Ok(mut end)) = (
            signal(SignalKind::hangup()),
            signal(SignalKind::terminate()),
        ) {
            tokio::select! {
                _ = window.recv() => {}
                _ = end.recv() => {}
            }
            return;
        }
    }
    std::future::pending().await
}

/// Only for the program `demo` starts.
pub async fn fill_demo(context: &Context) -> Done {
    let is_demo = config_folder()
        .file_name()
        .is_some_and(|name| name.to_string_lossy().starts_with("fud-ai-demo-"));
    if !is_demo || context.current.is_set_up() {
        return Err(problem(t!("Use fud-ai demo.")));
    }
    Ok(fud_core::demo::fill(&*context.current.computer()?).await?)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn amounts_are_understood() {
        assert_eq!(water_amount("500ml", "ml"), Some((500.0, "ml")));
        assert_eq!(water_amount("0,5 L", "ml"), Some((0.5, "l")));
        assert_eq!(water_amount("2 glasses", "ml"), Some((2.0, "glass")));
        assert_eq!(water_amount("16 fl oz", "ml"), Some((16.0, "oz")));
        assert_eq!(water_amount("12", "oz"), Some((12.0, "oz")));
        assert_eq!(weight_amount("170lbs", "kg"), Some((170.0, "lb")));
        assert_eq!(weight_amount("77.5", "kg"), Some((77.5, "kg")));
        for wrong in ["", "ml", "-5ml", "0", "5 stone", "1.2.3kg"] {
            assert_eq!(
                (water_amount(wrong, "ml"), weight_amount(wrong, "kg")),
                (None, None),
                "{wrong}"
            );
        }
    }

    #[test]
    fn files_are_never_overwritten() {
        let folder = tempfile::tempdir().unwrap();
        let file = folder.path().join("diary.json");
        write_new(&file, "one").unwrap();
        assert!(
            write_new(&file, "two")
                .unwrap_err()
                .message
                .contains("exists already")
        );
        assert_eq!(read(&file).unwrap(), "one");
    }
}
