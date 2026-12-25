//! `fud-ai-desktop`: Fud AI in a window of its own, for macOS and Windows. The window shows the
//! same local web app as `fud-ai web`. Started with `mcp` it is the MCP server for AI apps.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

#[cfg(any(target_os = "macos", windows))]
mod app;
#[cfg(any(target_os = "macos", windows))]
mod check;
#[cfg(any(target_os = "macos", windows))]
mod links;
#[cfg(any(target_os = "macos", windows))]
mod look;
#[cfg(any(target_os = "macos", windows))]
mod place;
#[cfg(any(target_os = "macos", windows))]
mod server;
#[cfg(target_os = "macos")]
#[path = "mac.rs"]
mod system;
#[cfg(windows)]
#[path = "windows.rs"]
mod system;
#[cfg(any(target_os = "macos", windows))]
mod update;

#[cfg(any(target_os = "macos", windows))]
fn main() {
    let mut args = std::env::args_os().skip(1);
    let first = args.next().unwrap_or_default();
    let code = match first.to_str() {
        Some("mcp") => server::mcp(),
        Some("--version" | "-V") => {
            println!("fud-ai-desktop {}", env!("CARGO_PKG_VERSION"));
            0
        }
        Some("--check") => app::run(Some(check::Check::start(args.next().map(Into::into)))),
        // The system may add words of its own, so others just open the window.
        _ => app::run(None),
    };
    std::process::exit(code)
}

#[cfg(not(any(target_os = "macos", windows)))]
fn main() {
    eprintln!("This app is for Mac and Windows. On Linux, use “fud-ai web” or “fud-ai tui”.");
    std::process::exit(1)
}
