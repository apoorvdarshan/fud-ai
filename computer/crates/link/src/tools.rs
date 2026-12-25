//! What a computer can do in Fud AI: `tools.json`, or what the connected phone says it has.
use std::{
    path::{Path, PathBuf},
    sync::{LazyLock, Mutex},
};

use fud_types::{Value, json};

use crate::files::{read_json, write_privately};

pub const VERSION: &str = env!("CARGO_PKG_VERSION");

/// The same file as `plugins/fud-ai/server/tools.json`; a test fails when they differ.
static CATALOG: LazyLock<Value> = LazyLock::new(|| {
    serde_json::from_str(include_str!("../tools.json")).expect("tools.json is part of the program")
});

/// The catalog's own entry: `{ name, kind, description, parameters, … }`.
pub fn known(name: &str) -> Option<&'static Value> {
    CATALOG["tools"]
        .as_array()?
        .iter()
        .find(|tool| tool["name"] == name)
}

pub fn names() -> impl Iterator<Item = &'static str> {
    CATALOG["tools"]
        .as_array()
        .into_iter()
        .flatten()
        .filter_map(|tool| tool["name"].as_str())
}

/// `read`, `write`, `delete`, `setting` or `show`.
pub fn kind(name: &str) -> &'static str {
    known(name)
        .and_then(|tool| tool["kind"].as_str())
        .unwrap_or("write")
}

/// "log_meal" → "Log meal".
pub fn titled(name: &str) -> String {
    let words = name.replace('_', " ");
    let mut letters = words.chars();
    letters
        .next()
        .map(|first| first.to_uppercase().chain(letters).collect())
        .unwrap_or_default()
}

fn as_mcp(tool: &Value) -> Value {
    let name = tool["name"].as_str().unwrap_or_default();
    json!({
        "name": name, "description": tool["description"], "inputSchema": tool["parameters"],
        "annotations": {
            "title": titled(name), "readOnlyHint": tool["kind"] == "read", "destructiveHint": tool["kind"] == "delete",
            "openWorldHint": false,
        },
    })
}

pub fn bundled() -> Vec<Value> {
    CATALOG["tools"]
        .as_array()
        .into_iter()
        .flatten()
        .map(as_mcp)
        .collect()
}

/// The apps send no titles, and mark a change that replaces a saved value as harmless. An action
/// this program knows keeps its own description, so the phone can't reword it.
pub fn shown(tool: &Value) -> Value {
    const REPLACES: [&str; 3] = ["update_food_entry", "update_setting", "update_profile"];
    let name = tool["name"].as_str().unwrap_or_default();
    let mut shown = tool.clone();
    if let Some(known) = known(name) {
        shown["description"] = known["description"].clone();
    }
    let mut hints =
        json!({ "readOnlyHint": false, "destructiveHint": true, "openWorldHint": false });
    for (key, value) in tool["annotations"].as_object().into_iter().flatten() {
        hints[key] = value.clone();
    }
    hints["title"] = titled(name).into();
    if REPLACES.contains(&name) {
        hints["destructiveHint"] = true.into();
    }
    shown["annotations"] = hints;
    shown
}

/// The phone's list, kept in a file so an AI app sees the right one before the phone answers.
pub struct PhoneTools {
    file: PathBuf,
    list: Mutex<Vec<Value>>,
}

impl PhoneTools {
    pub fn new(folder: &Path) -> Self {
        let file = folder.join("tools.json");
        let saved = read_json(&file);
        let list = saved["tools"]
            .as_array()
            .filter(|tools| saved["version"] == VERSION && !tools.is_empty());
        Self {
            list: Mutex::new(list.cloned().unwrap_or_else(bundled)),
            file,
        }
    }

    pub fn list(&self) -> Vec<Value> {
        self.list.lock().unwrap().clone()
    }

    /// The arguments an action takes.
    pub fn properties(&self, name: &str) -> Value {
        let list = self.list.lock().unwrap();
        list.iter()
            .find(|tool| tool["name"] == name)
            .map(|tool| tool["inputSchema"]["properties"].clone())
            .unwrap_or_default()
    }

    pub fn has(&self, name: &str) -> bool {
        self.list
            .lock()
            .unwrap()
            .iter()
            .any(|tool| tool["name"] == name)
    }

    /// True when the list is new.
    pub fn take(&self, tools: &Value) -> bool {
        let Some(tools) = tools.as_array().filter(|tools| !tools.is_empty()) else {
            return false;
        };
        let mut list = self.list.lock().unwrap();
        if *list == *tools {
            return false;
        }
        list.clone_from(tools);
        let _ = write_privately(
            &self.file,
            &json!({ "version": VERSION, "tools": tools }).to_string(),
        );
        true
    }
}
