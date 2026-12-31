//! `fud-ai-desktop`: Fud AI in a window of its own, for macOS, Windows and Linux. The window
//! shows the same local web app as `fud-ai web`. Started with `mcp` it is the MCP server for AI apps.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

// It takes a copy that isn't signed for the old one, and downloads from anywhere.
#[cfg(all(feature = "rehearsal", not(debug_assertions)))]
compile_error!("`rehearsal` is only for trying the update, never for a release");

#[cfg(any(target_os = "macos", windows, target_os = "linux"))]
mod app;
#[cfg(any(target_os = "macos", windows, target_os = "linux"))]
mod check;
#[cfg(any(target_os = "macos", windows, target_os = "linux"))]
mod links;
#[cfg(any(target_os = "macos", windows, target_os = "linux"))]
mod look;
#[cfg(any(target_os = "macos", windows, target_os = "linux"))]
mod place;
#[cfg(target_os = "macos")]
mod renew;
#[cfg(any(target_os = "macos", windows, target_os = "linux"))]
mod server;
#[cfg(target_os = "macos")]
#[path = "mac.rs"]
mod system;
#[cfg(windows)]
#[path = "windows.rs"]
mod system;
#[cfg(target_os = "linux")]
#[path = "linux.rs"]
mod system;
#[cfg(any(target_os = "macos", windows, target_os = "linux"))]
mod update;

#[cfg(any(target_os = "macos", windows, target_os = "linux"))]
fn main() {
    #[cfg(target_os = "linux")]
    system::avoid_empty_window();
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

#[cfg(not(any(target_os = "macos", windows, target_os = "linux")))]
fn main() {
    eprintln!("This app is for Mac, Windows and Linux. Here, use “fud-ai web” or “fud-ai tui”.");
    std::process::exit(1)
}
