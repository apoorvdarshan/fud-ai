//! `link.json`: which diary was chosen, and which of the computer's entries a phone already has.
use std::{
    collections::HashSet,
    path::{Path, PathBuf},
};

use fud_types::{DiaryKind, Value, json};

use crate::files::{read_json, write_privately};

pub struct Choice {
    file: PathBuf,
}

impl Choice {
    pub fn new(folder: &Path) -> Self {
        Self {
            file: folder.join("link.json"),
        }
    }

    pub fn file(&self) -> &Path {
        &self.file
    }

    pub fn diary(&self) -> Option<DiaryKind> {
        match read_json(&self.file)["diary"].as_str()? {
            "phone" => Some(DiaryKind::Phone),
            "computer" => Some(DiaryKind::Computer),
            _ => None,
        }
    }

    pub fn has_answered_move(&self, phone: &str) -> bool {
        read_json(&self.file)["moveAnswered"]
            .as_array()
            .is_some_and(|phones| phones.iter().any(|known| known == phone))
    }

    fn change(&self, change: impl FnOnce(&mut Value)) -> std::io::Result<()> {
        let mut saved = read_json(&self.file);
        if !saved.is_object() {
            saved = json!({});
        }
        change(&mut saved);
        write_privately(&self.file, &saved.to_string())
    }

    pub fn choose(&self, diary: DiaryKind) -> std::io::Result<()> {
        self.change(|saved| saved["diary"] = json!(diary))
    }

    pub fn forget_choice(&self) -> std::io::Result<()> {
        self.change(|saved| saved["diary"] = Value::Null)
    }

    pub fn answer_move(&self, phone: &str) -> std::io::Result<()> {
        if self.has_answered_move(phone) {
            return Ok(());
        }
        self.change(|saved| match saved["moveAnswered"].as_array_mut() {
            Some(phones) => phones.push(phone.into()),
            None => saved["moveAnswered"] = json!([phone]),
        })
    }
}

/// The computer's entries one phone has, so they are never added twice, however often a move is
/// started, stopped or repeated.
pub struct Ledger {
    file: PathBuf,
    done: HashSet<String>,
}

impl Ledger {
    pub fn open(folder: &Path, phone: &str) -> Self {
        let name: String = crate::secure::sha256(&[phone.as_bytes()])[..12]
            .iter()
            .map(|byte| format!("{byte:02x}"))
            .collect();
        let file = folder.join("moved").join(format!("{name}.json"));
        let done = read_json(&file)["entries"]
            .as_array()
            .into_iter()
            .flatten()
            .filter_map(Value::as_str)
            .map(String::from)
            .collect();
        Self { file, done }
    }

    pub fn has(&self, id: &str) -> bool {
        self.done.contains(id)
    }

    pub fn add(&mut self, ids: impl IntoIterator<Item = String>) -> std::io::Result<()> {
        let before = self.done.len();
        self.done.extend(ids);
        if self.done.len() == before {
            return Ok(());
        }
        let mut entries: Vec<&String> = self.done.iter().collect();
        entries.sort_unstable();
        write_privately(&self.file, &json!({ "entries": entries }).to_string())
    }
}
