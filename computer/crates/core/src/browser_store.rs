//! The diary of the browser extension: every row in memory, and each whole change handed to the
//! browser's own database. It has the same parts as `store.rs`, so the rest of the diary can't tell.
use std::{
    collections::{BTreeMap, HashSet},
    path::{Path, PathBuf},
};

use fud_types::platform::kept::{self, Save};
use serde::{Deserialize, Serialize};
use serde_json::Value;

pub use crate::data::{Data, Reach, Stop, is_readable, photo_path};
use crate::{
    data::{SETTING, offset},
    model::{Profile, Record, new_id},
};

/// The same as the file's, since backups go both ways.
pub const VERSION: i64 = 3;
/// Rows of earlier changes that undo still knows.
const KEPT_UNDO: usize = 1000;

type Key = (String, String);

#[derive(Clone, Serialize, Deserialize)]
pub struct UndoRow {
    seq: i64,
    group: String,
    label: String,
    kind: String,
    id: String,
    before: Option<String>,
    after: Option<String>,
}

/// A change being made. Reads see what was already changed.
pub struct Tx<'a> {
    pub data: &'a mut Data,
    rows: &'a mut BTreeMap<Key, String>,
    undo: &'a [UndoRow],
    written: Vec<UndoRow>,
    /// The change that was taken back, so it isn't again.
    undone: Option<String>,
    label: String,
    is_quiet: bool,
    is_bulk: bool,
}

impl Tx<'_> {
    fn write(&mut self, kind: &str, id: &str, after: Option<String>) {
        let key = (kind.to_owned(), id.to_owned());
        let before = match &after {
            Some(text) => self.rows.insert(key, text.clone()),
            None => self.rows.remove(&key),
        };
        if before == after {
            return;
        }
        if !self.is_bulk {
            self.data.apply(kind, id, after.as_deref());
        }
        self.written.push(UndoRow {
            seq: 0,
            group: String::new(),
            label: String::new(),
            kind: kind.into(),
            id: id.into(),
            before,
            after,
        });
    }

    pub fn put<T: Record>(&mut self, record: &T) -> anyhow::Result<()> {
        self.write(T::KIND, record.id(), Some(serde_json::to_string(record)?));
        Ok(())
    }

    pub fn delete<T: Record>(&mut self, id: &str) -> anyhow::Result<()> {
        self.write(T::KIND, id, None);
        Ok(())
    }

    pub fn set(&mut self, key: &str, value: Value) -> anyhow::Result<()> {
        let text = (!value.is_null()).then(|| value.to_string());
        self.write(SETTING, key, text);
        Ok(())
    }

    pub fn save_profile(&mut self, profile: &Profile) -> anyhow::Result<()> {
        self.set("profile", serde_json::to_value(profile)?)
    }

    pub fn label(&mut self, label: impl Into<String>) {
        self.label = label.into();
    }

    /// This change is not something the person would undo.
    pub fn quiet(&mut self) {
        self.is_quiet = true;
    }

    /// So many rows change that everything is read again at the end instead.
    pub fn bulk(&mut self) {
        self.is_bulk = true;
    }

    pub fn erase_row(&mut self, kind: &str, id: &str) -> anyhow::Result<()> {
        self.write(kind, id, None);
        Ok(())
    }

    pub fn erase(&mut self) -> anyhow::Result<()> {
        self.bulk();
        for (kind, id) in self.rows()? {
            self.write(&kind, &id, None);
        }
        Ok(())
    }

    pub fn rows(&self) -> anyhow::Result<Vec<Key>> {
        Ok(self.rows.keys().cloned().collect())
    }

    /// Puts back a row as it was, whatever this version thinks of it.
    pub fn restore(&mut self, kind: &str, id: &str, data: &Value) -> anyhow::Result<()> {
        self.write(kind, id, Some(data.to_string()));
        Ok(())
    }

    fn undo_last(&mut self) -> Option<String> {
        let last = self.undo.last()?;
        let (group, label) = (last.group.clone(), last.label.clone());
        let rows = self.undo.iter().rev().filter(|row| row.group == group);
        for row in rows.cloned().collect::<Vec<_>>() {
            // What changed again since then stays as it is.
            let now = self.rows.get(&(row.kind.clone(), row.id.clone()));
            if now == row.after.as_ref() {
                self.write(&row.kind, &row.id, row.before);
            }
        }
        self.undone = Some(group);
        Some(label)
    }
}

pub struct Store {
    pub data: Data,
    rows: BTreeMap<Key, String>,
    undo: Vec<UndoRow>,
    seq: i64,
    offset: i32,
}

impl Store {
    pub fn open(rows: Vec<(String, String, String)>, mut undo: Vec<UndoRow>) -> Store {
        undo.sort_by_key(|row| row.seq);
        let mut store = Store {
            data: Data::default(),
            rows: rows
                .into_iter()
                .map(|(kind, id, data)| ((kind, id), data))
                .collect(),
            seq: undo.last().map_or(0, |row| row.seq),
            undo,
            offset: 0,
        };
        store.load();
        store
    }

    fn load(&mut self) {
        let mut data = Data {
            reach: Some(Reach::ALL),
            ..Data::default()
        };
        for ((kind, id), text) in &self.rows {
            data.load(kind, id, text);
        }
        data.sort();
        self.data = data;
        self.offset = offset();
    }

    /// Everything is always here.
    pub fn need(&mut self, _reach: Reach) -> anyhow::Result<()> {
        Ok(())
    }

    pub fn is_whole(&self) -> bool {
        true
    }

    /// True when the same moments fall on other days now, after travelling or a change of the clocks.
    pub fn sync(&mut self) -> anyhow::Result<bool> {
        let has_moved = self.offset != offset();
        if has_moved {
            self.load();
        }
        Ok(has_moved)
    }

    /// Makes one change: all of it is kept, or nothing.
    pub fn change<R>(
        &mut self,
        label: &str,
        make: impl FnOnce(&mut Tx) -> Result<R, Stop>,
    ) -> Result<(R, bool, bool), Stop> {
        let mut tx = Tx {
            data: &mut self.data,
            rows: &mut self.rows,
            undo: &self.undo,
            written: Vec::new(),
            undone: None,
            label: label.into(),
            is_quiet: false,
            is_bulk: false,
        };
        let result = make(&mut tx);
        let (written, label, undone) = (tx.written, tx.label, tx.undone);
        let (is_quiet, is_bulk) = (tx.is_quiet, tx.is_bulk);
        let has_changed = !written.is_empty();
        let value = match result {
            Ok(value) => value,
            Err(stop) => {
                for row in written.into_iter().rev() {
                    let key = (row.kind, row.id);
                    match row.before {
                        Some(text) => self.rows.insert(key, text),
                        None => self.rows.remove(&key),
                    };
                }
                if has_changed {
                    self.load();
                }
                return Err(stop);
            }
        };
        if let Some(group) = undone {
            self.forget(|row| row.group == group);
        }
        let group = new_id();
        for row in written {
            kept::save(Save::Row {
                kind: row.kind.clone(),
                id: row.id.clone(),
                data: row.after.clone(),
            });
            if !is_quiet {
                self.seq += 1;
                let row = UndoRow {
                    seq: self.seq,
                    group: group.clone(),
                    label: label.clone(),
                    ..row
                };
                kept::save(Save::Undo {
                    seq: row.seq,
                    data: serde_json::to_string(&row).ok(),
                });
                self.undo.push(row);
            }
        }
        // Whole changes only: half of one could not be undone.
        if let Some(at) = self.undo.len().checked_sub(KEPT_UNDO) {
            let oldest = self.undo[at].group.clone();
            let first = self.undo.iter().find(|row| row.group == oldest);
            let first = first.map_or(0, |row| row.seq);
            self.forget(|row| row.seq < first);
        }
        if is_bulk {
            self.load();
        }
        Ok((value, has_changed, false))
    }

    fn forget(&mut self, is_over: impl Fn(&UndoRow) -> bool) {
        self.undo.retain(|row| {
            let stays = !is_over(row);
            if !stays {
                kept::save(Save::Undo {
                    seq: row.seq,
                    data: None,
                });
            }
            stays
        });
    }

    pub fn undo(&mut self) -> Result<Option<String>, Stop> {
        self.change("", |tx| {
            tx.quiet();
            Ok(tx.undo_last())
        })
        .map(|done| done.0)
    }

    /// Every row as it was saved, for a backup.
    pub fn rows(&self) -> anyhow::Result<Vec<(String, String, Value)>> {
        self.rows
            .iter()
            .map(|((kind, id), text)| Ok((kind.clone(), id.clone(), serde_json::from_str(text)?)))
            .collect()
    }

    pub fn forget_log(&mut self) -> anyhow::Result<()> {
        self.forget(|_| true);
        Ok(())
    }

    /// The extension makes no copies by itself.
    pub fn remove_backups(&self) {}

    pub fn remove_photos(&self) {
        kept::save(Save::NoPhotos);
    }

    /// The photos any row names.
    pub fn photos_in_use(&self) -> anyhow::Result<HashSet<String>> {
        let mut used = HashSet::new();
        for ((kind, _), text) in &self.rows {
            if !["food", "favorite", "meal", "repeating"].contains(&kind.as_str())
                || !text.contains("\"photos\":[")
            {
                continue;
            }
            let data: Value = serde_json::from_str(text)?;
            let food = if data["food"].is_object() {
                &data["food"]
            } else {
                &data
            };
            let photos = food["photos"].as_array().into_iter().flatten();
            used.extend(photos.filter_map(Value::as_str).map(String::from));
        }
        Ok(used)
    }

    pub fn photo_path(&self, id: &str) -> Option<PathBuf> {
        photo_path(Path::new(""), id)
    }
}

pub use kept::read as read_file;

pub fn make_private_folder(_path: &Path) -> anyhow::Result<()> {
    Ok(())
}

pub fn write_private(path: &Path, bytes: &[u8]) -> anyhow::Result<()> {
    kept::write(path, bytes);
    Ok(())
}
