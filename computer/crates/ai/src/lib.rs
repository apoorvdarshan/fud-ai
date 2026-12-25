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
mod error;
mod food;
mod http;
mod nutrients;
mod photos;
mod programs;
mod prompts;
mod reference;
mod secrets;
mod signin;
mod speech;
#[cfg(test)]
mod tests;
mod wire;
mod workout;

use std::{collections::HashMap, path::Path, sync::Arc};

use fud_types::Assistant;

pub fn open(folder: &Path) -> anyhow::Result<Arc<dyn Assistant>> {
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
