//! The person's own AI: a key, a server or a program on this computer. See CONTRACT.md.
//!
//! Besides the contract, `connect` takes `signIn: true` (OpenRouter: opens the browser and waits),
//! `signIn: "start"` (returns the address to open), `signIn: "wait"`, and `code` for a code the
//! person copied. `choose` also takes `context` and `referenceFoods`.
mod assistant;
mod backups;
mod barcode;
mod catalog;
mod coach;
mod config;
mod engine;
#[cfg_attr(target_family = "wasm", allow(dead_code))]
mod error;
mod food;
mod http;
#[cfg_attr(target_family = "wasm", allow(dead_code))]
mod models;
#[cfg(not(target_family = "wasm"))]
use reqwest as net;
#[cfg(target_family = "wasm")]
#[path = "browser/net.rs"]
mod net;
mod nutrients;
mod photos;
#[cfg_attr(target_family = "wasm", path = "browser/programs.rs")]
mod programs;
mod prompts;
mod reference;
mod secrets;
#[cfg_attr(target_family = "wasm", path = "browser/signin.rs")]
mod signin;
mod speech;
#[cfg(test)]
mod tests;
mod wire;
mod workout;

use std::{
    collections::HashMap,
    path::{Path, PathBuf},
    sync::Arc,
};

use fud_types::Assistant;

pub fn open(folder: &Path) -> anyhow::Result<Arc<dyn Assistant>> {
    models::look_in(folder);
    // Another home is for tests and separate setups, which shouldn't share the system's keychain.
    let own_home = std::env::var_os("FUD_AI_HOME").is_some_and(|home| !home.is_empty());
    let options = assistant::Options {
        places: programs::Places::system(),
        keychain: !own_home,
        addresses: HashMap::new(),
        browser: true,
        soon: std::time::Duration::from_millis(400),
    };
    Ok(Arc::new(assistant::Ai::new(folder, options)))
}

/// Where the extension has to be allowed to ask: the address of one service, or of every connected one.
#[cfg(target_family = "wasm")]
pub fn addresses(folder: &Path, provider: Option<&str>, given: Option<&str>) -> Vec<String> {
    assistant::addresses(folder, provider, given)
}

/// For the apps that stay open: looks once a day whether fud-ai.app has a newer list of models, which
/// `open` uses from the next start. Never ends.
pub async fn keep_models_fresh(folder: PathBuf) {
    models::keep_fresh(folder).await
}
