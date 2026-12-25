//! A private copy of what was last read from a phone, so its diary opens at once and can be seen
//! while the phone is away. One small database per phone, which only the person's own user can
//! read. It holds the phone's answers as they came, by action and arguments. Only the answers a
//! screen needs are read from it, so a long diary takes no memory.
use std::{
    collections::HashMap,
    fs,
    path::{Path, PathBuf},
    sync::Mutex,
    time::Duration,
};

use chrono::{NaiveDate, Utc};
use fud_types::Value;
use rusqlite::{Connection, ErrorCode, OptionalExtension, params};

use crate::{files::private_folder, secure::sha256};

const VERSION: i64 = 1;
const MOST_ANSWERS: i64 = 4000;

#[derive(Clone, Debug)]
pub struct Kept {
    /// Milliseconds since 1970.
    pub at: i64,
    pub value: Value,
}

/// Which answers a change made old.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Touched {
    Everything,
    /// Answers about this day, and those that aren't about certain days.
    Day(NaiveDate),
}

#[derive(Default)]
struct Data {
    file: Option<Connection>,
    /// What isn't in the file yet.
    fresh: HashMap<String, (i64, String)>,
    is_gone: bool,
    is_tidy: bool,
    all_old_before: i64,
    general_old_before: i64,
    days_old_before: HashMap<NaiveDate, i64>,
}

pub struct Copy {
    file: PathBuf,
    data: Mutex<Data>,
}

pub fn now() -> i64 {
    Utc::now().timestamp_millis()
}

pub fn key(name: &str, args: &Value) -> String {
    format!("{name} {args}")
}

fn folder_in(folder: &Path) -> PathBuf {
    folder.join("phone-copy")
}

fn file_of(folder: &Path, phone: &str) -> PathBuf {
    named(folder, phone, ".sqlite3")
}

fn named(folder: &Path, phone: &str, ending: &str) -> PathBuf {
    // The phone chose its id, so it doesn't become part of a path as it is.
    let name: String = sha256(&[phone.as_bytes()])[..12]
        .iter()
        .map(|byte| format!("{byte:02x}"))
        .collect();
    folder_in(folder).join(format!("{name}{ending}"))
}

impl Copy {
    pub fn of(folder: &Path, phone: &str) -> Self {
        Self {
            file: file_of(folder, phone),
            data: Mutex::default(),
        }
    }

    /// Conversations with the AI about this phone's diary.
    pub fn coach_file(folder: &Path, phone: &str) -> PathBuf {
        named(folder, phone, "-coach.json")
    }

    /// Deletes the copy of a phone that was removed from this computer.
    pub fn delete(folder: &Path, phone: &str) {
        let journal = named(folder, phone, ".sqlite3-journal");
        for file in [
            file_of(folder, phone),
            journal,
            Self::coach_file(folder, phone),
        ] {
            remove(&file);
        }
    }

    /// Deletes copies of phones that aren't connected any more, such as after the older program
    /// removed one.
    pub fn tidy(folder: &Path, phones: &[&str]) {
        let kept: Vec<PathBuf> = phones
            .iter()
            .flat_map(|phone| {
                let journal = named(folder, phone, ".sqlite3-journal");
                [
                    file_of(folder, phone),
                    journal,
                    Self::coach_file(folder, phone),
                ]
            })
            .collect();
        for entry in fs::read_dir(folder_in(folder))
            .into_iter()
            .flatten()
            .flatten()
        {
            if !kept.contains(&entry.path()) {
                remove(&entry.path());
            }
        }
    }

    /// The phone was removed: what is still being read must not be written any more.
    pub fn give_up(&self) {
        self.data.lock().unwrap().is_gone = true;
    }

    /// The answer, and whether something changed since.
    pub fn get(&self, key: &str) -> Option<(Kept, bool)> {
        let mut data = self.data.lock().unwrap();
        let (at, text) = data.read(&self.file, key)?;
        let kept = Kept {
            at,
            value: serde_json::from_str(&text).ok()?,
        };
        let is_old = data.is_old(key, at);
        Some((kept, is_old))
    }

    /// When the answer was read, and whether something changed since.
    pub fn age(&self, key: &str) -> Option<(i64, bool)> {
        let mut data = self.data.lock().unwrap();
        let at = match data.fresh.get(key) {
            Some((at, _)) => *at,
            None => {
                let file = data.open(&self.file, false)?;
                let mut ask = file.prepare_cached("SELECT at FROM answers WHERE key = ?1");
                let at = ask.as_mut().ok()?.query_row([key], |row| row.get(0));
                at.optional().ok()??
            }
        };
        let at = at.min(now());
        Some((at, data.is_old(key, at)))
    }

    /// True when it is not what was kept before. `at` is when it was asked for.
    pub fn put(&self, key: &str, value: &Value, at: i64) -> bool {
        let mut data = self.data.lock().unwrap();
        let text = value.to_string();
        let is_new = !data.read(&self.file, key).is_some_and(|(_, old)| {
            old == text || serde_json::from_str(&old).is_ok_and(|old| same(&old, value))
        });
        data.fresh.insert(key.into(), (at, text));
        is_new
    }

    pub fn touch(&self, touched: Touched) {
        let mut data = self.data.lock().unwrap();
        // Something asked for in the same millisecond may have been answered before the change.
        let now = now() + 1;
        match touched {
            Touched::Everything => data.all_old_before = now,
            Touched::Day(day) => {
                data.general_old_before = now;
                data.days_old_before.insert(day, now);
            }
        }
    }

    /// Looks through the answers of one action, one at a time. Only those with `text` in them,
    /// if it is given.
    pub fn find<T>(
        &self,
        name: &str,
        text: &str,
        mut find: impl FnMut(Value) -> Option<T>,
    ) -> Option<T> {
        self.save();
        let mut data = self.data.lock().unwrap();
        let file = data.open(&self.file, false)?;
        let ask = "SELECT value FROM answers WHERE key >= ?1 || ' ' AND key < ?1 || '!' AND instr(value, ?2) > 0";
        let mut ask = file.prepare_cached(ask).ok()?;
        let mut rows = ask.query([name, text]).ok()?;
        while let Ok(Some(row)) = rows.next() {
            let value = row
                .get_ref(0)
                .ok()
                .and_then(|value| serde_json::from_slice(value.as_bytes().ok()?).ok());
            if let Some(found) = value.and_then(&mut find) {
                return Some(found);
            }
        }
        None
    }

    /// Writes what is new. Another program's answers stay, unless these are newer.
    pub fn save(&self) {
        let mut data = self.data.lock().unwrap();
        // Once a phone is removed its file is gone, and stays gone.
        if data.fresh.is_empty() || data.is_gone || (data.file.is_some() && !self.file.exists()) {
            return;
        }
        let fresh = std::mem::take(&mut data.fresh);
        let is_tidy = data.is_tidy;
        let written = data
            .open(&self.file, true)
            .is_some_and(|file| write(file, &fresh, is_tidy).is_ok());
        if written {
            data.is_tidy = true;
        } else {
            data.fresh = fresh;
        }
    }
}

fn write(
    file: &mut Connection,
    fresh: &HashMap<String, (i64, String)>,
    is_tidy: bool,
) -> rusqlite::Result<()> {
    let change = file.transaction()?;
    {
        let mut put = change.prepare_cached(
            "INSERT INTO answers (key, at, value) VALUES (?1, ?2, ?3)
             ON CONFLICT (key) DO UPDATE SET at = excluded.at, value = excluded.value WHERE excluded.at >= at OR at > ?4",
        )?;
        for (key, (at, text)) in fresh {
            put.execute(params![key, at, text, now()])?;
        }
    }
    if !is_tidy {
        change.execute(
            "DELETE FROM answers WHERE at < (SELECT at FROM answers ORDER BY at DESC LIMIT 1 OFFSET ?1)",
            [MOST_ANSWERS],
        )?;
    }
    change.commit()
}

fn open(file: &Path) -> rusqlite::Result<Connection> {
    let open = Connection::open(file)?;
    open.busy_timeout(Duration::from_millis(500))?;
    // It can be read from the phone again, so nobody has to wait for the disk.
    open.execute_batch("PRAGMA synchronous = OFF; PRAGMA cache_size = -256;")?;
    let version: i64 = open.query_row("PRAGMA user_version", [], |row| row.get(0))?;
    if version != VERSION {
        open.execute_batch(&format!(
            "BEGIN IMMEDIATE; DROP TABLE IF EXISTS answers;
             CREATE TABLE answers (key TEXT PRIMARY KEY, at INTEGER NOT NULL, value TEXT NOT NULL);
             PRAGMA user_version = {VERSION}; COMMIT;"
        ))?;
    }
    Ok(open)
}

impl Drop for Copy {
    fn drop(&mut self) {
        self.save();
    }
}

/// Windows keeps a file that another copy of the program has open. What is in it goes anyway, and
/// `tidy` removes the empty file later.
fn remove(file: &Path) {
    if fs::remove_file(file).is_err()
        && file.extension().is_some_and(|ending| ending == "sqlite3")
        && file.exists()
    {
        let _ = empty(file);
    }
}

/// Without the table, a program that still has it open can't write to it either.
fn empty(file: &Path) -> rusqlite::Result<()> {
    let open = Connection::open(file)?;
    open.busy_timeout(Duration::from_millis(500))?;
    open.execute_batch("DROP TABLE IF EXISTS answers; PRAGMA user_version = 0; VACUUM;")
}

/// Made with its rights right away, so it is never open to others.
fn make(file: &Path) -> std::io::Result<()> {
    if let Some(folder) = file.parent() {
        private_folder(folder)?;
    }
    let mut options = fs::OpenOptions::new();
    options.append(true).create(true);
    #[cfg(unix)]
    std::os::unix::fs::OpenOptionsExt::mode(&mut options, 0o600);
    options.open(file).map(drop)
}

impl Data {
    /// The file, made only when there is something to write.
    fn open(&mut self, file: &Path, may_make: bool) -> Option<&mut Connection> {
        if self.file.is_none() {
            if !file.exists() && !(may_make && make(file).is_ok()) {
                return None;
            }
            let opened = open(file).or_else(|error| {
                let is_broken = matches!(
                    error.sqlite_error_code(),
                    Some(ErrorCode::NotADatabase | ErrorCode::DatabaseCorrupt)
                );
                if !is_broken {
                    return Err(error);
                }
                // Only a copy: the phone has it all.
                let _ = fs::remove_file(file);
                let _ = make(file);
                open(file)
            });
            self.file = opened.ok();
        }
        self.file.as_mut()
    }

    fn read(&mut self, file: &Path, key: &str) -> Option<(i64, String)> {
        if let Some(fresh) = self.fresh.get(key) {
            return Some(fresh.clone());
        }
        let file = self.open(file, false)?;
        let mut ask = file
            .prepare_cached("SELECT at, value FROM answers WHERE key = ?1")
            .ok()?;
        let found = ask.query_row([key], |row| Ok((row.get::<_, i64>(0)?, row.get(1)?)));
        let (at, text) = found.optional().ok()??;
        // A clock that was set back must not keep old answers for ever.
        Some((at.min(now()), text))
    }

    fn is_old(&self, key: &str, at: i64) -> bool {
        if at < self.all_old_before {
            return true;
        }
        let args: Value = key
            .split_once(' ')
            .and_then(|(_, args)| serde_json::from_str(args).ok())
            .unwrap_or_default();
        match (day(&args["from"]), day(&args["to"])) {
            (Some(from), Some(to)) => self
                .days_old_before
                .iter()
                .any(|(day, before)| (from..=to).contains(day) && at < *before),
            _ => at < self.general_old_before,
        }
    }
}

pub fn day(value: &Value) -> Option<NaiveDate> {
    value.as_str()?.get(..10)?.parse().ok()
}

/// Clocks run on without anything having changed.
fn same(old: &Value, new: &Value) -> bool {
    const CLOCKS: [&str; 5] = [
        "time",
        "elapsed_minutes",
        "duration_minutes",
        "hours",
        "screen",
    ];
    match (old, new) {
        (Value::Object(old), Value::Object(new)) => {
            let is_running = ["running", "active"]
                .iter()
                .any(|key| new.get(*key) == Some(&Value::Bool(true)))
                || new.get("status").is_some_and(|status| status == "active")
                || new.contains_key("today_totals");
            old.len() == new.len()
                && new.iter().all(|(key, value)| {
                    let is_clock = is_running && CLOCKS.contains(&key.as_str());
                    old.get(key)
                        .is_some_and(|before| is_clock || same(before, value))
                })
        }
        (Value::Array(old), Value::Array(new)) => {
            old.len() == new.len() && old.iter().zip(new).all(|(old, new)| same(old, new))
        }
        _ => old == new,
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use fud_types::json;

    #[test]
    fn answers_are_kept_shared_and_grow_old_by_day() {
        let folder = tempfile::tempdir().unwrap();
        let copy = Copy::of(folder.path(), "../phone");
        let (monday, tuesday) = (
            json!({ "from": "2026-12-21", "to": "2026-12-21" }),
            json!({ "from": "2026-12-22", "to": "2026-12-22" }),
        );
        let (first, second, general) = (
            key("foods", &monday),
            key("foods", &tuesday),
            key("state", &json!({})),
        );
        for key in [&first, &second, &general] {
            assert!(copy.put(key, &json!({ "ok": true }), now()));
            assert!(!copy.put(key, &json!({ "ok": true }), now()));
        }
        copy.save();
        let other = Copy::of(folder.path(), "../phone");
        assert_eq!(other.get(&first).unwrap().0.value, json!({ "ok": true }));

        copy.touch(Touched::Day("2026-12-22".parse().unwrap()));
        assert_eq!(
            [&first, &second, &general].map(|key| copy.get(key).unwrap().1),
            [false, true, true]
        );
        copy.touch(Touched::Everything);
        assert!(copy.get(&first).unwrap().1 && copy.age(&first).unwrap().1);
        let count = |name, text| {
            let mut count = 0;
            copy.find(name, text, |_| {
                count += 1;
                None::<()>
            });
            count
        };
        assert_eq!(
            [
                count("foods", ""),
                count("foods", "ok"),
                count("foods", "no"),
                count("food", "")
            ],
            [2, 2, 0, 0]
        );

        // Both programs write; nothing is lost.
        other.put(&second, &json!(2), now() + 5);
        other.save();
        copy.put(&first, &json!(1), now() + 5);
        copy.save();
        let third = Copy::of(folder.path(), "../phone");
        assert_eq!(
            (
                third.get(&first).unwrap().0.value,
                third.get(&second).unwrap().0.value
            ),
            (json!(1), json!(2))
        );
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            assert_eq!(
                fs::metadata(&copy.file).unwrap().permissions().mode() & 0o777,
                0o600
            );
            assert_eq!(
                fs::metadata(copy.file.parent().unwrap())
                    .unwrap()
                    .permissions()
                    .mode()
                    & 0o777,
                0o700
            );
        }

        Copy::delete(folder.path(), "../phone");
        copy.put(&first, &json!(3), now());
        drop(copy);
        #[cfg(unix)]
        assert!(!third.file.exists());
        std::mem::forget(third);
        assert!(
            Copy::of(folder.path(), "../phone").get(&first).is_none(),
            "a removed phone's copy doesn't come back"
        );
    }

    /// What `delete` does on Windows while another program has the file open.
    #[test]
    fn a_copy_that_cannot_be_deleted_is_emptied() {
        let folder = tempfile::tempdir().unwrap();
        let first = key("foods", &json!({}));
        let copy = Copy::of(folder.path(), "phone");
        copy.put(&first, &json!("private words"), now());
        copy.save();
        empty(&copy.file).unwrap();
        let left = fs::read(&copy.file).unwrap();
        assert!(!String::from_utf8_lossy(&left).contains("private words"));
        copy.put(&first, &json!("private words"), now());
        copy.save();
        let left = fs::read(&copy.file).unwrap();
        assert!(!String::from_utf8_lossy(&left).contains("private words"));
    }

    #[test]
    fn a_broken_copy_is_started_again() {
        let folder = tempfile::tempdir().unwrap();
        let copy = Copy::of(folder.path(), "phone");
        assert!(copy.get("state {}").is_none() && !copy.file.exists());
        private_folder(copy.file.parent().unwrap()).unwrap();
        fs::write(
            &copy.file,
            "not a database, and long enough to be looked at as one ".repeat(40),
        )
        .unwrap();
        assert!(copy.put("state {}", &json!(1), now()));
        copy.save();
        assert_eq!(
            Copy::of(folder.path(), "phone")
                .get("state {}")
                .unwrap()
                .0
                .value,
            json!(1)
        );
    }

    #[test]
    fn a_running_clock_is_not_a_change() {
        let fast = |minutes| json!({ "today_totals": {}, "time": "10:00", "fasting": { "active": true, "elapsed_minutes": minutes } });
        assert!(same(&fast(1), &fast(2)));
        assert!(!same(
            &json!({ "hours": 1, "running": false }),
            &json!({ "hours": 2, "running": false })
        ));
    }
}
