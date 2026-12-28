//! The diary and formulas of Fud AI on the computer. See CONTRACT.md.
mod body;
#[cfg(target_family = "wasm")]
pub mod browser;
mod coach;
mod data;
mod days;
pub mod demo;
mod diary;
mod engine;
#[cfg(test)]
mod examples;
mod files;
mod food;
mod forecast;
mod goals;
mod health;
mod maintenance;
mod model;
mod nutrients;
mod parse;
mod person;
mod planning;
mod recap;
mod reference;
mod settings;
#[cfg(not(target_family = "wasm"))]
mod store;
#[cfg(target_family = "wasm")]
#[path = "browser_store.rs"]
mod store;
mod thumbnail;
mod trend;
mod views;
mod workouts;

#[cfg(not(target_family = "wasm"))]
use std::{path::Path, sync::Arc};

/// The computer's own diary in `folder`, made on first use. Two programs may have it open at once.
#[cfg(not(target_family = "wasm"))]
pub fn open(folder: &Path) -> anyhow::Result<Arc<dyn fud_types::Diary>> {
    engine::open(folder)
}

/// The table of USDA foods (`shared/reference-foods`), tab-separated with a header.
pub fn with_reference_foods<R>(read: impl FnOnce(&str) -> R) -> R {
    reference::table(read)
}
