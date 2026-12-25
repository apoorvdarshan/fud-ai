//! The terminal app of Fud AI: `run` shows it until the person leaves.
mod app;
mod format;
mod nutrients;
mod photo;
mod prefs;
mod screens;
mod sheets;
mod terminal;
mod text;
mod theme;
mod ui;

#[cfg(test)]
mod tests;

pub use terminal::run;
