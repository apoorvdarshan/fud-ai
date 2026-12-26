//! `fud-ai`: the commands, and the MCP server when an AI app starts it.
mod args;
mod commands;
mod food;
mod link;
mod quiet;
mod setup;
mod show;
mod style;
mod update;

use std::{io::IsTerminal, sync::Arc};

use args::{Args, Command};
use clap::{CommandFactory, Parser};
use fud_link::Current;
use fud_types::{Value, config_folder, t};

/// Why a command didn't work: what to tell the person, and the exit code.
#[derive(Debug)]
pub struct Problem {
    pub message: String,
    pub code: u8,
}

pub const FAILED: u8 = 1;
/// The phone's diary is in use and the phone can't be reached.
pub const PHONE_AWAY: u8 = 3;

pub type Done<T = ()> = Result<T, Problem>;

pub fn problem(message: impl Into<String>) -> Problem {
    Problem {
        message: message.into(),
        code: FAILED,
    }
}

impl From<anyhow::Error> for Problem {
    fn from(error: anyhow::Error) -> Self {
        problem(format!("{error:#}"))
    }
}

impl From<std::io::Error> for Problem {
    fn from(error: std::io::Error) -> Self {
        problem(error.to_string())
    }
}

/// An answer of the diary, or the reason it gives.
pub fn checked(answer: Value) -> Done<Value> {
    if answer["ok"] != false {
        return Ok(answer);
    }
    let message = answer["message"]
        .as_str()
        .or(answer["error"].as_str())
        .unwrap_or("Something went wrong.");
    let is_away = answer["error"] == "phone_away";
    Err(Problem {
        message: message.into(),
        code: if is_away { PHONE_AWAY } else { FAILED },
    })
}

/// What every command needs.
pub struct Context {
    pub current: Arc<Current>,
    pub json: bool,
}

impl Drop for Context {
    fn drop(&mut self) {
        if let Some(phone) = self.phone() {
            phone.keep();
        }
    }
}

/// One thread is enough for a command and the MCP server. The apps get two, so drawing goes on
/// while something is worked out.
fn runtime(is_app: bool) -> std::io::Result<tokio::runtime::Runtime> {
    use tokio::runtime::Builder;
    let mut builder = if is_app {
        Builder::new_multi_thread()
    } else {
        Builder::new_current_thread()
    };
    if is_app {
        builder.worker_threads(2);
    }
    builder
        .max_blocking_threads(6)
        .thread_keep_alive(std::time::Duration::from_secs(3))
        .enable_all()
        .build()
}

fn main() {
    let args = Args::parse();
    let is_app = matches!(
        args.command,
        Some(Command::Web { .. } | Command::Tui | Command::DemoHere { .. })
    );
    match runtime(is_app) {
        Ok(runtime) => runtime.block_on(start(args)),
        Err(error) => finish(Err(error.into())),
    }
}

async fn start(args: Args) {
    let is_server = match &args.command {
        Some(command) => matches!(command, Command::Mcp),
        None => !std::io::stdin().is_terminal(),
    };
    if is_server {
        let done = fud_link::mcp::run(&config_folder()).await;
        finish(done.map_err(Problem::from));
    }
    let is_quiet = args.json
        || matches!(
            args.command,
            Some(Command::Completions { .. } | Command::Quietly { .. })
        );
    let news = if !is_quiet && std::io::stdout().is_terminal() {
        update::look()
    } else {
        None
    };
    let done = run(args).await;
    if let (Ok(()), Some(news)) = (&done, news) {
        style::note(news);
    }
    finish(done)
}

/// Leaves right away: a question on the terminal may still be waiting for a line.
fn finish(done: Done) -> ! {
    let code = match done {
        Ok(()) => 0,
        Err(problem) => {
            style::complain(&problem.message);
            problem.code
        }
    };
    std::process::exit(code.into())
}

async fn run(args: Args) -> Done {
    let context = || Context {
        current: Current::open(&config_folder()),
        json: args.json,
    };
    match args.command {
        None => commands::welcome(&context()),
        Some(Command::Mcp) => Ok(()),
        Some(Command::Web { port, no_open }) => {
            let (diary, ai) = both(&context())?;
            tokio::spawn(fud_assistant::keep_models_fresh(config_folder()));
            Ok(fud_web::serve(
                diary,
                ai,
                fud_web::Options {
                    port,
                    open_browser: !no_open,
                },
            )
            .await?)
        }
        Some(Command::Tui) => {
            let (diary, ai) = both(&context())?;
            tokio::spawn(fud_assistant::keep_models_fresh(config_folder()));
            Ok(fud_tui::run(diary, ai).await?)
        }
        Some(Command::Demo { app, port, no_open }) => commands::demo(app, port, no_open).await,
        Some(Command::DemoHere { app, port, no_open }) => {
            let context = context();
            let (diary, ai) = both(&context)?;
            commands::fill_demo(&context).await?;
            match app {
                args::App::Web => Ok(fud_web::serve(
                    diary,
                    ai,
                    fud_web::Options {
                        port,
                        open_browser: !no_open,
                    },
                )
                .await?),
                args::App::Tui => Ok(fud_tui::run(diary, ai).await?),
            }
        }
        Some(Command::Log(log)) => food::log(&context(), log).await,
        Some(Command::Today { date, fresh }) => commands::today(&context(), date, fresh).await,
        Some(Command::Week { fresh }) => commands::week(&context(), fresh).await,
        Some(Command::Water { amount, date }) => {
            commands::water(&context(), &amount.join(" "), date).await
        }
        Some(Command::Weight { amount, date }) => {
            commands::weight(&context(), &amount.join(" "), date).await
        }
        Some(Command::Ai { action }) => {
            setup::ai(&context(), action.unwrap_or(args::Ai::List)).await
        }
        Some(Command::Connect { address }) => link::connect(&context(), address).await,
        Some(Command::Link { action }) => {
            link::link(&context(), action.unwrap_or(args::Link::Status)).await
        }
        Some(Command::Export {
            format,
            from,
            to,
            output,
        }) => commands::export(&context(), format, from, to, output).await,
        Some(Command::Import { file }) => commands::import(&context(), &file).await,
        Some(Command::Backup { output }) => commands::backup(&context(), output).await,
        Some(Command::Restore { file, yes }) => commands::restore(&context(), &file, yes).await,
        Some(Command::Quietly { view, args }) => {
            quiet::work(&context(), view, args).await;
            Ok(())
        }
        Some(Command::About) => {
            commands::about();
            Ok(())
        }
        Some(Command::Completions { shell }) => {
            clap_complete::generate(
                shell,
                &mut Args::command(),
                "fud-ai",
                &mut std::io::stdout(),
            );
            Ok(())
        }
    }
}

fn both(context: &Context) -> Done<(Arc<dyn fud_types::Diary>, Arc<dyn fud_types::Assistant>)> {
    Ok((context.current.clone(), assistant()?))
}

pub fn assistant() -> Done<Arc<dyn fud_types::Assistant>> {
    fud_assistant::open(&config_folder())
        .map_err(|error| problem(t!("The AI settings couldn't be opened: {error:#}")))
}
