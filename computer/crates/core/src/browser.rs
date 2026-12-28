//! The same diary inside the browser extension. The worker (`computer/extension/worker.js`) hands over
//! the saved rows, and saves what `platform::kept` collects.
use std::sync::Arc;

use chrono::{Local, NaiveDate};
use fud_types::Diary;

use crate::{
    engine::Computer,
    store::{Store, UndoRow},
};

/// The rows as they were saved, given one after the other.
#[derive(Default)]
pub struct Saved {
    rows: Vec<(String, String, String)>,
    undo: Vec<UndoRow>,
}

impl Saved {
    pub fn row(&mut self, kind: String, id: String, data: String) {
        self.rows.push((kind, id, data));
    }

    /// False when it can't be read; undo then stops there.
    pub fn undo(&mut self, data: &str) -> bool {
        let row = serde_json::from_str(data);
        row.map(|row| self.undo.push(row)).is_ok()
    }

    pub fn open(self) -> Browser {
        let computer = Arc::new(Computer::new(Store::open(self.rows, self.undo)));
        computer.keep_up();
        Browser {
            day: Local::now().date_naive(),
            computer,
        }
    }
}

pub struct Browser {
    computer: Arc<Computer>,
    day: NaiveDate,
}

impl Browser {
    pub fn diary(&self) -> Arc<dyn Diary> {
        self.computer.clone()
    }

    /// Now and then: foods that repeat, a new day, weekly goals, and another time zone.
    pub fn tick(&mut self) {
        let today = Local::now().date_naive();
        let has_moved = self.computer.lock().sync().unwrap_or(false);
        if has_moved || today != self.day {
            self.day = today;
            self.computer.tell();
        }
        self.computer.keep_up();
        crate::reference::rest();
    }

    pub fn photos_in_use(&self) -> Vec<String> {
        let used = self.computer.lock().photos_in_use().unwrap_or_default();
        used.into_iter().collect()
    }
}
