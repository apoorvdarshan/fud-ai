//! Once a day, asks npm whether there is a newer version, and only says so. Off with
//! `FUD_AI_NO_UPDATE_CHECK`. The answer is kept in the same file as the command line's.
use std::{path::PathBuf, time::Duration};

use anyhow::Context;
use chrono::Utc;
use fud_link::files::{read_json, write_privately};
use fud_types::{Value, config_folder, json};

const NEWEST: &str = "https://registry.npmjs.org/fud-ai/latest";
/// The person gets the new file there. On a Mac the app can also put it in place itself, when they
/// ask for it and nobody else looks after this copy: see `renew.rs`. On Windows and Linux it never
/// changes itself.
pub const DOWNLOAD: &str = if cfg!(target_os = "linux") {
    "https://www.fud-ai.app/download#linux"
} else {
    "https://www.fud-ai.app/download"
};
#[cfg(not(feature = "rehearsal"))]
pub const VERSION: &str = env!("CARGO_PKG_VERSION");
#[cfg(feature = "rehearsal")]
pub const VERSION: &str = "2.3.0";
const DAY: i64 = 24 * 3600;

fn file() -> PathBuf {
    config_folder().join("update.json")
}

/// A newer version, and this app when it can put it in place itself.
#[derive(Clone, Debug, PartialEq)]
pub struct Newer {
    pub version: String,
    pub app: Option<PathBuf>,
}

impl Newer {
    async fn of(version: String) -> Self {
        #[cfg(target_os = "macos")]
        let app = crate::renew::replaceable().await;
        #[cfg(not(target_os = "macos"))]
        let app = None;
        Self { version, app }
    }
}

/// Tells about a newer version, now or on a later day while the window stays open.
pub async fn watch(tell: impl Fn(Newer)) {
    if is_off(std::env::var("FUD_AI_NO_UPDATE_CHECK").ok().as_deref()) {
        return;
    }
    let mut told = None;
    loop {
        if is_time(&read_json(&file()), Utc::now().timestamp()) {
            let _ = newest().await;
        }
        let version = read_json(&file())["version"]
            .as_str()
            .filter(|version| is_newer(version, VERSION))
            .map(String::from);
        if let Some(version) = version.filter(|version| Some(version) != told.as_ref()) {
            told = Some(version.clone());
            tell(Newer::of(version).await);
        }
        tokio::time::sleep(Duration::from_secs(3600)).await;
    }
}

/// Off when set to anything but nothing or 0.
fn is_off(setting: Option<&str>) -> bool {
    setting.is_some_and(|value| !["", "0"].contains(&value))
}

fn is_time(saved: &Value, now: i64) -> bool {
    saved["checkedAt"]
        .as_i64()
        .is_none_or(|at| !(0..DAY).contains(&(now - at)))
}

/// Asks right away. None when this is the newest version.
pub async fn look() -> anyhow::Result<Option<Newer>> {
    let version = newest().await?;
    Ok(match is_newer(&version, VERSION) {
        true => Some(Newer::of(version).await),
        false => None,
    })
}

async fn newest() -> anyhow::Result<String> {
    let save = |version: &Value| {
        write_privately(
            &file(),
            &json!({ "checkedAt": Utc::now().timestamp(), "version": version }).to_string(),
        )
    };
    // Written first, so a slow or missing network isn't asked again and again.
    save(&read_json(&file())["version"])?;
    prepare_tls();
    let answer = reqwest::Client::builder()
        .user_agent("fud-ai")
        .timeout(Duration::from_secs(10))
        .build()?
        .get(NEWEST)
        .send()
        .await?
        .error_for_status()?
        .bytes()
        .await?;
    let version = serde_json::from_slice::<Value>(&answer)?["version"]
        .as_str()
        .filter(|version| parts(version).is_some())
        .context("npm gave no version")?
        .to_owned();
    save(&json!(version))?;
    Ok(version)
}

pub fn prepare_tls() {
    #[allow(deprecated)] // the other one needs CMake to build
    let _ = rustls::crypto::ring::default_provider().install_default();
}

/// "2.1.0" → (2, 1, 0). Versions such as 2.1.0-beta aren't offered.
fn parts(version: &str) -> Option<(u32, u32, u32)> {
    // It becomes a part of an address, so not even the plus that `parse` allows.
    let number = |part: &str| {
        let is_plain = part.bytes().all(|letter| letter.is_ascii_digit());
        is_plain.then(|| part.parse().ok()).flatten()
    };
    let mut numbers = version.split('.').map(number);
    let parts = (numbers.next()??, numbers.next()??, numbers.next()??);
    numbers.next().is_none().then_some(parts)
}

pub fn is_newer(version: &str, than: &str) -> bool {
    parts(version)
        .zip(parts(than))
        .is_some_and(|(new, old)| new > old)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_newer_versions_are_told_once_a_day() {
        assert!(is_newer("2.10.0", "2.9.9") && is_newer("3.0.0", "2.9.9"));
        for not in ["2.0.0", "1.9.0", "2.1.0-beta", "2.1", "+3.0.0", "nonsense"] {
            assert!(!is_newer(not, "2.0.0"), "{not}");
        }
        assert!(is_time(&Value::Null, 100) && is_time(&json!({ "checkedAt": 0 }), DAY));
        assert!(!is_time(&json!({ "checkedAt": 100 }), 200));
        assert!(is_off(Some("1")) && !is_off(Some("")) && !is_off(Some("0")) && !is_off(None));
    }
}
