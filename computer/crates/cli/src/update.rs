//! Once a day, asks npm whether there is a newer version, and only says so. Off with
//! `FUD_AI_NO_UPDATE_CHECK`.
use std::{path::PathBuf, time::Duration};

use chrono::Utc;
use fud_link::files::{read_json, write_privately};
use fud_types::{Value, config_folder, json, t};

use crate::{quiet, style::dim};

const NEWEST: &str = "https://registry.npmjs.org/fud-ai/latest";
const DAY: i64 = 24 * 3600;

fn file() -> PathBuf {
    config_folder().join("update.json")
}

/// Off when set to anything but nothing or 0.
fn is_off(setting: Option<&str>) -> bool {
    setting.is_some_and(|value| !["", "0"].contains(&value))
}

/// What to tell the person, as far as it is known. When it is time, a second program asks again,
/// so nobody waits for the network.
pub fn look() -> Option<String> {
    if is_off(std::env::var("FUD_AI_NO_UPDATE_CHECK").ok().as_deref()) {
        return None;
    }
    let saved = read_json(&file());
    // Someone who only looked around has no folder yet, and shouldn't get one for this.
    if is_time(&saved, Utc::now().timestamp()) && config_folder().exists() {
        quiet::start(&[]);
    }
    let version = saved["version"]
        .as_str()
        .filter(|version| is_newer(version, env!("CARGO_PKG_VERSION")))?;
    let program = std::env::current_exe()
        .and_then(|file| file.canonicalize())
        .unwrap_or_default();
    Some(dim(t!(
        "\nFud AI {version} is out. Update: {}",
        advice(&program.to_string_lossy())
    )))
}

fn is_time(saved: &Value, now: i64) -> bool {
    saved["checkedAt"]
        .as_i64()
        .is_none_or(|at| !(0..DAY).contains(&(now - at)))
}

pub async fn ask() {
    let _ = newest().await;
}

async fn newest() -> Option<()> {
    // Written first, so a slow or missing network isn't asked again with every command.
    let old = read_json(&file());
    let save = |version: &Value| {
        write_privately(
            &file(),
            &json!({ "checkedAt": Utc::now().timestamp(), "version": version }).to_string(),
        )
    };
    save(&old["version"]).ok()?;
    #[allow(deprecated)] // the other one needs CMake to build
    let _ = rustls::crypto::ring::default_provider().install_default();
    let client = reqwest::Client::builder()
        .user_agent("fud-ai")
        .timeout(Duration::from_secs(5))
        .build()
        .ok()?;
    let answer = client
        .get(NEWEST)
        .send()
        .await
        .ok()?
        .error_for_status()
        .ok()?
        .bytes()
        .await
        .ok()?;
    let version = serde_json::from_slice::<Value>(&answer).ok()?["version"]
        .as_str()
        .filter(|version| parts(version).is_some())?
        .to_owned();
    save(&json!(version)).ok()
}

/// "2.1.0" → (2, 1, 0). Versions such as 2.1.0-beta aren't offered.
fn parts(version: &str) -> Option<(u32, u32, u32)> {
    let mut numbers = version.split('.').map(|part| part.parse().ok());
    let parts = (numbers.next()??, numbers.next()??, numbers.next()??);
    numbers.next().is_none().then_some(parts)
}

fn is_newer(version: &str, than: &str) -> bool {
    parts(version)
        .zip(parts(than))
        .is_some_and(|(new, old)| new > old)
}

/// How this copy was installed decides how it is updated.
fn advice(program: &str) -> String {
    let program = program.replace('\\', "/");
    if program.contains("/Cellar/")
        || program.contains("/homebrew/")
        || program.contains("/linuxbrew/")
    {
        "brew upgrade fud-ai".into()
    } else if program.contains("/_npx/") {
        "npx fud-ai@latest".into()
    } else if program.contains("/node_modules/") {
        "npm install -g fud-ai@latest".into()
    } else if program.contains("/.cargo/") {
        "cargo install fud-ai".into()
    } else if program.contains("/scoop/") {
        "scoop update fud-ai".into()
    } else {
        "https://github.com/apoorvdarshan/fud-ai/releases".into()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_newer_versions_are_told_once_a_day() {
        assert!(is_newer("2.10.0", "2.9.9") && is_newer("3.0.0", "2.9.9"));
        for not in ["2.0.0", "1.9.0", "2.1.0-beta", "2.1", "nonsense"] {
            assert!(!is_newer(not, "2.0.0"), "{not}");
        }
        assert!(
            is_time(&Value::Null, 100)
                && is_time(&json!({ "checkedAt": 0 }), DAY)
                && is_time(&json!({ "checkedAt": 500 }), 100)
        );
        assert!(!is_time(&json!({ "checkedAt": 100 }), 200));
        assert!(is_off(Some("1")) && !is_off(Some("")) && !is_off(Some("0")) && !is_off(None));
        assert_eq!(
            advice("/opt/homebrew/Cellar/fud-ai/2.0.0/bin/fud-ai"),
            "brew upgrade fud-ai"
        );
        assert_eq!(
            advice(r"C:\Users\Sam\AppData\Roaming\npm\node_modules\fud-ai\bin.exe"),
            "npm install -g fud-ai@latest"
        );
    }
}
