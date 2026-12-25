//! What only this terminal remembers, in `tui.json` beside the diary.
use serde::{Deserialize, Serialize};

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(default)]
pub struct Prefs {
    pub animations: bool,
    pub mascot: bool,
    pub pictures: bool,
}

impl Default for Prefs {
    fn default() -> Self {
        Self {
            animations: true,
            mascot: true,
            pictures: true,
        }
    }
}

impl Prefs {
    pub fn load() -> Self {
        let text = std::fs::read_to_string(fud_types::config_folder().join("tui.json"));
        let mut prefs: Self = text
            .ok()
            .and_then(|text| serde_json::from_str(&text).ok())
            .unwrap_or_default();
        if std::env::var_os("FUD_AI_NO_ANIMATION").is_some_and(|value| !value.is_empty()) {
            prefs.animations = false;
        }
        prefs
    }

    pub fn save(&self) {
        let folder = fud_types::config_folder();
        let _ = std::fs::create_dir_all(&folder);
        if let Ok(text) = serde_json::to_string_pretty(self) {
            let _ = std::fs::write(folder.join("tui.json"), text);
        }
    }
}
