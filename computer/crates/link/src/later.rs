//! What was logged while Fud AI wasn't open on the phone. Each one is a file, so every AI app on
//! this computer sees the same list. The phone skips a key it has already saved, so sending twice
//! is safe.
use std::{fs, io, path::PathBuf};

use chrono::{DateTime, Local, Utc};
use fud_types::{Value, json};

use crate::files::{private_folder, write_privately};

/// The arguments with the day and time they were given, for the tools that take them.
pub fn dated(args: &Value, properties: &Value, now: DateTime<Local>) -> Value {
    let day = now.format("%Y-%m-%d").to_string();
    let is_today = args["date"].is_null() || args["date"] == day.as_str();
    let mut args = args.clone();
    if !args.is_object() {
        args = json!({});
    }
    if !properties["date"].is_null() && args["date"].is_null() {
        args["date"] = day.into();
    }
    if !properties["time"].is_null() && args["time"].is_null() && is_today {
        args["time"] = now.format("%H:%M").to_string().into();
    }
    args
}

#[derive(Clone, Debug)]
pub struct Item {
    file: String,
    /// `{ key, phone, name, arguments, savedAt, problem? }`
    pub saved: Value,
}

impl Item {
    pub fn text(&self, field: &str) -> &str {
        self.saved[field].as_str().unwrap_or_default()
    }

    pub fn problem(&self) -> Option<&str> {
        self.saved["problem"].as_str()
    }
}

pub struct LaterList {
    folder: PathBuf,
}

impl LaterList {
    pub fn new(folder: PathBuf) -> Self {
        Self { folder }
    }

    /// Oldest first.
    pub fn all(&self) -> Vec<Item> {
        let entries = fs::read_dir(&self.folder).into_iter().flatten().flatten();
        let mut files: Vec<_> = entries
            .filter_map(|entry| entry.file_name().into_string().ok())
            .collect();
        files.retain(|file| file.ends_with(".json"));
        files.sort_unstable();
        let read = files.into_iter().filter_map(|file| {
            let saved: Value =
                serde_json::from_slice(&fs::read(self.folder.join(&file)).ok()?).ok()?;
            saved.is_object().then_some(Item { file, saved })
        });
        read.collect()
    }

    pub fn of(&self, phone: &str) -> Vec<Item> {
        self.all()
            .into_iter()
            .filter(|item| item.text("phone") == phone)
            .collect()
    }

    /// Without those the phone said no to.
    pub fn waiting(&self) -> Vec<Item> {
        self.all()
            .into_iter()
            .filter(|item| item.problem().is_none())
            .collect()
    }

    pub fn waiting_for(&self, phone: &str) -> Vec<Item> {
        self.of(phone)
            .into_iter()
            .filter(|item| item.problem().is_none())
            .collect()
    }

    pub fn add(&self, key: &str, phone: &str, name: &str, arguments: Value) -> io::Result<()> {
        private_folder(&self.folder)?;
        // The names keep the order, also of two within one millisecond.
        let last = self
            .all()
            .last()
            .and_then(|item| item.saved["savedAt"].as_i64());
        let saved_at = Utc::now()
            .timestamp_millis()
            .max(last.map_or(0, |last| last + 1));
        let saved = json!({ "key": key, "phone": phone, "name": name, "arguments": arguments, "savedAt": saved_at });
        self.write(&format!("{saved_at}-{key}.json"), &saved)
    }

    /// The phone said no. It is kept until someone has been told.
    pub fn fail(&self, item: &Item, problem: &str) {
        let mut saved = item.saved.clone();
        saved["problem"] = problem.into();
        let _ = self.write(&item.file, &saved);
    }

    /// Changes what still waits.
    pub fn replace(&self, item: &Item, saved: &Value) {
        let _ = self.write(&item.file, saved);
    }

    pub fn remove(&self, item: &Item) {
        let _ = fs::remove_file(self.folder.join(&item.file));
    }

    fn write(&self, file: &str, saved: &Value) -> io::Result<()> {
        write_privately(&self.folder.join(file), &saved.to_string())
    }
}
