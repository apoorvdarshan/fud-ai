//! What can be typed after `fud-ai`.
use std::path::PathBuf;

use chrono::{Days, Local, NaiveDate};
use clap::{Parser, Subcommand, ValueEnum};
use clap_complete::Shell;

const HELP: &str =
    "Started by an AI app, or with piped input, fud-ai is an MCP server (fud-ai mcp).

Fud AI is free. If it helps you, you can support it:
  https://ko-fi.com/apoorvdarshan
  https://github.com/sponsors/apoorvdarshan";

/// Calorie tracker for your browser and terminal, with your own AI. It works with Fud AI on your phone, or without a phone.
#[derive(Debug, Parser)]
#[command(name = "fud-ai", version, about, after_help = HELP, max_term_width = 100)]
pub struct Args {
    /// Print JSON, for scripts
    #[arg(long, global = true)]
    pub json: bool,
    #[command(subcommand)]
    pub command: Option<Command>,
}

#[derive(Debug, Subcommand)]
pub enum Command {
    /// Open the app in your browser
    Web {
        /// The port to use
        #[arg(long)]
        port: Option<u16>,
        /// Only print the link
        #[arg(long)]
        no_open: bool,
    },
    /// Open the app in this terminal
    Tui,
    /// Log food in your own words. Shows the estimate and asks before saving
    #[command(
        after_help = "Examples:\n  fud-ai log 2 eggs and toast\n  fud-ai log \"chicken curry with rice\" --meal dinner --date yesterday\n  fud-ai log --photo lunch.jpg"
    )]
    Log(Log),
    /// Show a day: calories, macros, water and meals
    Today {
        /// Another day: yyyy-mm-dd or yesterday
        #[arg(long, value_parser = day)]
        date: Option<NaiveDate>,
        /// Wait for the phone instead of showing what was read last
        #[arg(long)]
        fresh: bool,
    },
    /// Show the last 7 days
    Week {
        /// Wait for the phone instead of showing what was read last
        #[arg(long)]
        fresh: bool,
    },
    /// Log water, such as 500ml, 2 cups or 16oz
    Water {
        #[arg(required = true)]
        amount: Vec<String>,
        /// yyyy-mm-dd or yesterday
        #[arg(long, value_parser = day)]
        date: Option<NaiveDate>,
    },
    /// Log your weight, such as 77kg or 170lb
    Weight {
        #[arg(required = true)]
        amount: Vec<String>,
        /// yyyy-mm-dd or yesterday
        #[arg(long, value_parser = day)]
        date: Option<NaiveDate>,
    },
    /// Connect and choose your own AI
    Ai {
        #[command(subcommand)]
        action: Option<Ai>,
    },
    /// Connect Fud AI on your phone
    Connect {
        /// The address your phone shows, when it isn't found by itself
        address: Option<String>,
    },
    /// Choose the diary: your phone's or this computer's
    Link {
        #[command(subcommand)]
        action: Option<Link>,
    },
    /// Save your diary as a file you can read or import elsewhere
    Export {
        #[arg(long, value_enum, default_value_t = Format::Csv)]
        format: Format,
        #[arg(long, value_parser = day)]
        from: Option<NaiveDate>,
        #[arg(long, value_parser = day)]
        to: Option<NaiveDate>,
        /// The file to write. Without it, the diary is printed
        #[arg(long, short)]
        output: Option<PathBuf>,
    },
    /// Add the entries of a JSON diary file, from the phone app or from export --format json
    Import { file: PathBuf },
    /// Save everything in this computer's diary to one file
    Backup {
        /// The file to write
        #[arg(long, short)]
        output: Option<PathBuf>,
    },
    /// Replace this computer's diary with a backup
    Restore {
        file: PathBuf,
        /// Don't ask first
        #[arg(long, short)]
        yes: bool,
    },
    /// Try the app with a made-up diary. Yours isn't touched
    Demo {
        #[arg(value_enum, default_value_t = App::Web)]
        app: App,
        #[arg(long)]
        port: Option<u16>,
        #[arg(long)]
        no_open: bool,
    },
    #[command(hide = true)]
    DemoHere {
        #[arg(value_enum)]
        app: App,
        #[arg(long)]
        port: Option<u16>,
        #[arg(long)]
        no_open: bool,
    },
    #[command(hide = true)]
    Quietly {
        view: Option<String>,
        args: Option<String>,
    },
    /// Be the MCP server for an AI app
    Mcp,
    /// Version, links and support
    About,
    /// Print shell completions
    Completions { shell: Shell },
}

#[derive(Debug, clap::Args)]
pub struct Log {
    /// What you ate
    #[arg(required_unless_present = "photo")]
    pub text: Vec<String>,
    /// A photo of the food or its label. Can be given more than once
    #[arg(long)]
    pub photo: Vec<PathBuf>,
    /// Without it, the time of day decides
    #[arg(long, value_enum)]
    pub meal: Option<Meal>,
    /// yyyy-mm-dd, yesterday or tomorrow
    #[arg(long, value_parser = day)]
    pub date: Option<NaiveDate>,
    /// Such as 13:30
    #[arg(long, value_parser = time)]
    pub time: Option<String>,
    /// Save without asking
    #[arg(long, short)]
    pub yes: bool,
}

#[derive(Debug, Subcommand)]
pub enum Ai {
    /// Connect an AI: a key, a server on this computer, or a program such as Claude Code
    Connect {
        /// Such as gemini, ollama or claude-code. fud-ai ai list shows them all
        provider: Option<String>,
        #[arg(long)]
        model: Option<String>,
        /// The address of your own server
        #[arg(long)]
        address: Option<String>,
    },
    /// Use an AI that is connected already
    Use {
        provider: String,
        model: Option<String>,
    },
    /// Show the AIs and which one is in use
    List,
    /// Forget an AI and its key
    Disconnect { provider: String },
}

#[derive(Debug, Subcommand)]
pub enum Link {
    /// Use your phone's diary
    Phone {
        /// Its name, when more than one is connected
        name: Option<String>,
    },
    /// Use the diary on this computer
    Computer,
    /// Show the phones and the diary in use
    Status,
    /// Add this computer's entries to your phone. Shows what first
    Move {
        /// Don't ask first
        #[arg(long, short)]
        yes: bool,
    },
    /// Remove a phone and the copy of its diary from this computer
    Forget { name: Option<String> },
}

#[derive(Clone, Copy, Debug, ValueEnum)]
pub enum Meal {
    Breakfast,
    Lunch,
    Dinner,
    Snack,
}

#[derive(Clone, Copy, Debug, ValueEnum)]
pub enum Format {
    Csv,
    Json,
    Md,
}

#[derive(Clone, Copy, Debug, ValueEnum)]
pub enum App {
    Web,
    Tui,
}

/// The name of a choice as it is typed.
pub fn word(choice: impl ValueEnum) -> String {
    choice
        .to_possible_value()
        .map(|value| value.get_name().to_owned())
        .unwrap_or_default()
}

fn day(text: &str) -> Result<NaiveDate, String> {
    let today = Local::now().date_naive();
    match text.trim().to_lowercase().as_str() {
        "today" => Ok(today),
        "yesterday" => Ok(today - Days::new(1)),
        "tomorrow" => Ok(today + Days::new(1)),
        text => text
            .parse()
            .map_err(|_| "write a day such as 2026-12-25 or yesterday".into()),
    }
}

fn time(text: &str) -> Result<String, String> {
    let time = chrono::NaiveTime::parse_from_str(text.trim(), "%H:%M")
        .map_err(|_| "write a time such as 13:30")?;
    Ok(time.format("%H:%M").to_string())
}
