//! The diary file. The rows of the last months are kept in memory, so screens are quick, and older
//! food, water and workouts only while something needs them (`Reach`). Every change is one SQLite
//! transaction with the rows' earlier contents in `log`: that is what undo reads, and how another
//! process sees what changed.
use std::{
    collections::{BTreeMap, HashSet},
    fs,
    path::{Path, PathBuf},
    time::{Duration, Instant, SystemTime},
};

use anyhow::{Context, bail};
use chrono::{Datelike, Local, NaiveDate, Offset};
use fud_types::t;
use rusqlite::{Connection, OpenFlags, OptionalExtension, TransactionBehavior, params};
use serde_json::Value;

use crate::{
    days,
    model::{
        BodyFat, DayPlan, Fast, Favorite, Food, LibraryItem, Measurement, Profile, Record,
        Repeating, Routine, Saved, Thread, Water, Weight, new_id,
    },
};

pub const VERSION: i64 = 3;
const KEPT_LOG: i64 = 4000;
/// From here on, reading the whole file again is quicker than one row after the other.
const MANY: usize = 1000;
const KEPT_BACKUPS: usize = 7;
const SETTING: &str = "setting";
/// Enough for the learned maintenance (90 days) and every figure of today.
const USUAL_DAYS: i64 = 120;
/// When older days are needed, some more come along, so paging back doesn't read each day.
const MORE_DAYS: i64 = 90;
const KEPT_WIDE: Duration = Duration::from_secs(60);
/// What rows are stored in the order of, so the last months lie together: the time of a food or
/// water, and the day of a workout as a number. `?1` is the kind, `?2` the id and `?3` the row.
const PLACE: &str = "CASE WHEN ?1 IN ('food', 'water') AND json_valid(?3) THEN CAST(ifnull(json_extract(?3, '$.at'), 0) AS INTEGER)
    WHEN ?1 = 'workout' THEN CAST(replace(?2, '-', '') AS INTEGER) ELSE 0 END";
/// Kinds read whole: small, or needed from the start for goals and trends.
const WHOLE: [&str; 11] = [
    SETTING,
    "favorite",
    "meal",
    "weight",
    "body_fat",
    "measurement",
    "fast",
    "repeating",
    "routine",
    "exercise",
    "coach",
];

/// The first day needed of food and water, and of workouts. `None` is everything there is.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Reach {
    pub log: Option<NaiveDate>,
    pub workouts: Option<NaiveDate>,
}

impl Reach {
    pub const ALL: Reach = Reach {
        log: None,
        workouts: None,
    };

    pub fn usual(today: NaiveDate) -> Reach {
        let first = Some(days::add(today, -USUAL_DAYS));
        Reach {
            log: first,
            workouts: first,
        }
    }
}

fn covers(have: Option<NaiveDate>, want: Option<NaiveDate>) -> bool {
    have.is_none_or(|have| want.is_some_and(|want| want >= have))
}

#[derive(Default)]
pub struct Data {
    pub foods: Vec<Food>,
    pub favorites: Vec<Favorite>,
    pub meals: Vec<Saved>,
    pub water: Vec<Water>,
    pub weights: Vec<Weight>,
    pub body_fat: Vec<BodyFat>,
    pub measurements: Vec<Measurement>,
    pub fasts: Vec<Fast>,
    pub repeating: Vec<Repeating>,
    pub workouts: Vec<DayPlan>,
    pub routines: Vec<Routine>,
    pub exercises: Vec<LibraryItem>,
    pub threads: Vec<Thread>,
    pub settings: BTreeMap<String, Value>,
    /// Rows this version can't read. They stay in the file untouched.
    pub unreadable: usize,
    /// Days with food before the ones in `foods`, the latest last.
    pub older_days: Vec<NaiveDate>,
    pub reach: Option<Reach>,
    /// A row outside the reach changed.
    pub is_stale: bool,
}

macro_rules! kinds {
    ($kind:expr, $type:ident => $body:expr, else $other:expr) => {
        match $kind {
            "food" => {
                type $type = Food;
                $body
            }
            "favorite" => {
                type $type = Favorite;
                $body
            }
            "meal" => {
                type $type = Saved;
                $body
            }
            "water" => {
                type $type = Water;
                $body
            }
            "weight" => {
                type $type = Weight;
                $body
            }
            "body_fat" => {
                type $type = BodyFat;
                $body
            }
            "measurement" => {
                type $type = Measurement;
                $body
            }
            "fast" => {
                type $type = Fast;
                $body
            }
            "repeating" => {
                type $type = Repeating;
                $body
            }
            "workout" => {
                type $type = DayPlan;
                $body
            }
            "routine" => {
                type $type = Routine;
                $body
            }
            "exercise" => {
                type $type = LibraryItem;
                $body
            }
            "coach" => {
                type $type = Thread;
                $body
            }
            _ => $other,
        }
    };
}

fn read<T: Record>(text: &str) -> Option<T> {
    let mut record: T = serde_json::from_str(text).ok()?;
    record.prepare();
    Some(record)
}

impl Data {
    fn put<T: Record>(&mut self, record: T) {
        let list = T::list_mut(self);
        if let Some(index) = list.iter().position(|old| old.id() == record.id()) {
            if list[index].order() == record.order() {
                list[index] = record;
                return;
            }
            list.remove(index);
        }
        let index = list.partition_point(|old| old.order() <= record.order());
        list.insert(index, record);
    }

    fn remove<T: Record>(&mut self, id: &str) {
        T::list_mut(self).retain(|old| old.id() != id);
    }

    /// Whether a row of `kind` at `order` lies before what is in memory.
    fn is_beyond(&self, kind: &str, order: i64) -> bool {
        let first = self.reach.and_then(|reach| match kind {
            "food" | "water" => reach.log,
            "workout" => reach.workouts,
            _ => None,
        });
        first.is_some_and(|first| order < days::start(first))
    }

    /// Takes one row as the file has it. False when this version can't read it.
    fn apply(&mut self, kind: &str, id: &str, data: Option<&str>) -> bool {
        if kind == SETTING {
            match data.map(serde_json::from_str) {
                None => self.settings.remove(id),
                Some(Ok(value)) => self.settings.insert(id.into(), value),
                Some(Err(_)) => return false,
            };
            return true;
        }
        kinds!(kind, T => match data {
            None => {
                let count = T::list(self).len();
                self.remove::<T>(id);
                self.is_stale |= count == T::list(self).len() && self.is_beyond(kind, i64::MIN);
                true
            }
            Some(text) => match read::<T>(text) {
                Some(record) if record.id() == id => {
                    self.is_stale |= self.is_beyond(kind, record.order());
                    self.put(record);
                    true
                }
                _ => false,
            },
        }, else false)
    }

    fn load(&mut self, kind: &str, id: &str, text: &str) {
        let known = if kind == SETTING {
            self.apply(kind, id, Some(text))
        } else {
            kinds!(kind, T => match read::<T>(text) {
                Some(record) if record.id() == id => { T::list_mut(self).push(record); true }
                _ => false,
            }, else false)
        };
        self.unreadable += usize::from(!known);
    }

    fn sort(&mut self) {
        fn sort<T: Record>(list: &mut [T]) {
            list.sort_by_key(Record::order);
        }
        sort(&mut self.foods);
        sort(&mut self.favorites);
        sort(&mut self.meals);
        sort(&mut self.water);
        sort(&mut self.weights);
        sort(&mut self.body_fat);
        sort(&mut self.measurements);
        sort(&mut self.fasts);
        sort(&mut self.repeating);
        sort(&mut self.workouts);
        sort(&mut self.routines);
        sort(&mut self.exercises);
        sort(&mut self.threads);
    }

    pub fn find<T: Record>(&self, id: &str) -> Option<&T> {
        T::list(self)
            .iter()
            .find(|record| record.id().eq_ignore_ascii_case(id))
    }

    pub fn profile(&self) -> Profile {
        self.settings
            .get("profile")
            .and_then(|value| serde_json::from_value(value.clone()).ok())
            .unwrap_or_default()
    }

    pub fn active_fast(&self) -> Option<&Fast> {
        self.fasts.iter().rev().find(|fast| fast.end.is_none())
    }
}

/// A change being made. Reads see what was already changed.
pub struct Tx<'a> {
    pub data: &'a mut Data,
    sql: &'a rusqlite::Transaction<'a>,
    group: String,
    label: String,
    /// 0 for a change that can be undone, 2 for one that can't.
    state: i64,
    at: i64,
    pub changed: usize,
    /// So many rows change that everything is read again at the end instead.
    bulk: bool,
}

/// Whether a backup's row is one this version keeps.
pub fn is_readable(kind: &str, id: &str, data: &Value) -> bool {
    kind == SETTING
        || kinds!(kind, T => serde_json::from_value::<T>(data.clone()).is_ok_and(|record| record.id() == id), else false)
}

impl Tx<'_> {
    fn current(&self, kind: &str, id: &str) -> anyhow::Result<Option<String>> {
        let mut statement = self
            .sql
            .prepare_cached("SELECT data FROM records WHERE kind = ? AND id = ?")?;
        Ok(statement
            .query_row([kind, id], |row| row.get(0))
            .optional()?)
    }

    fn write(&mut self, kind: &str, id: &str, after: Option<String>) -> anyhow::Result<()> {
        let before = self.current(kind, id)?;
        if before == after {
            return Ok(());
        }
        match &after {
            Some(text) => {
                let text_of = format!(
                    "INSERT INTO records (kind, id, data, place) VALUES (?1, ?2, ?3, {PLACE})
                     ON CONFLICT (kind, id) DO UPDATE SET data = excluded.data, place = excluded.place"
                );
                self.sql
                    .prepare_cached(&text_of)?
                    .execute(params![kind, id, text])?;
            }
            None => {
                self.sql
                    .prepare_cached("DELETE FROM records WHERE kind = ? AND id = ?")?
                    .execute([kind, id])?;
            }
        }
        self.sql
            .prepare_cached("INSERT INTO log (grp, label, at, kind, id, before, after, state) VALUES (?, ?, ?, ?, ?, ?, ?, ?)")?
            .execute(params![self.group, self.label, self.at, kind, id, before, after, self.state])?;
        if !self.bulk {
            self.data.apply(kind, id, after.as_deref());
        }
        self.changed += 1;
        Ok(())
    }

    pub fn put<T: Record>(&mut self, record: &T) -> anyhow::Result<()> {
        self.write(T::KIND, record.id(), Some(serde_json::to_string(record)?))
    }

    pub fn delete<T: Record>(&mut self, id: &str) -> anyhow::Result<()> {
        self.write(T::KIND, id, None)
    }

    pub fn set(&mut self, key: &str, value: Value) -> anyhow::Result<()> {
        let text = (!value.is_null()).then(|| value.to_string());
        self.write(SETTING, key, text)
    }

    pub fn save_profile(&mut self, profile: &Profile) -> anyhow::Result<()> {
        self.set("profile", serde_json::to_value(profile)?)
    }

    pub fn label(&mut self, label: impl Into<String>) {
        self.label = label.into();
    }

    /// This change is not something the person would undo.
    pub fn quiet(&mut self) {
        self.state = 2;
    }

    pub fn bulk(&mut self) {
        self.bulk = true;
    }

    pub fn erase_row(&mut self, kind: &str, id: &str) -> anyhow::Result<()> {
        self.write(kind, id, None)
    }

    pub fn erase(&mut self) -> anyhow::Result<()> {
        self.bulk();
        for (kind, id) in self.rows()? {
            self.write(&kind, &id, None)?;
        }
        Ok(())
    }

    pub fn rows(&self) -> anyhow::Result<Vec<(String, String)>> {
        let mut statement = self.sql.prepare("SELECT kind, id FROM records")?;
        let rows = statement.query_map([], |row| Ok((row.get(0)?, row.get(1)?)))?;
        Ok(rows.collect::<Result<_, _>>()?)
    }

    /// Puts back a row as it was, whatever this version thinks of it.
    pub fn restore(&mut self, kind: &str, id: &str, data: &Value) -> anyhow::Result<()> {
        self.write(kind, id, Some(data.to_string()))
    }

    fn undo_last(&mut self) -> anyhow::Result<Option<String>> {
        let last: Option<(String, String)> = self
            .sql
            .query_row(
                "SELECT grp, label FROM log WHERE state = 0 ORDER BY seq DESC LIMIT 1",
                [],
                |row| Ok((row.get(0)?, row.get(1)?)),
            )
            .optional()?;
        let Some((group, label)) = last else {
            return Ok(None);
        };
        type Row = (String, String, Option<String>, Option<String>);
        let rows: Vec<Row> = self
            .sql
            .prepare("SELECT kind, id, before, after FROM log WHERE grp = ? ORDER BY seq DESC")?
            .query_map([&group], |row| {
                Ok((row.get(0)?, row.get(1)?, row.get(2)?, row.get(3)?))
            })?
            .collect::<Result<_, _>>()?;
        if rows.len() > MANY {
            self.bulk();
        }
        for (kind, id, before, after) in rows {
            // What changed again since then stays as it is.
            if self.current(&kind, &id)? == after {
                self.write(&kind, &id, before)?;
            }
        }
        self.sql
            .execute("UPDATE log SET state = 1 WHERE grp = ?", [&group])?;
        Ok(Some(label))
    }
}

pub struct Store {
    pub folder: PathBuf,
    sql: Connection,
    pub data: Data,
    seq: i64,
    seen: i64,
    offset: i32,
    backup_day: String,
    reach: Reach,
    /// When more than the usual days were last needed.
    wide_at: Instant,
    /// Another process's change came along with a full read, and nobody was told yet.
    has_news: bool,
}

/// Why a change was not made: an answer for the person, or a fault.
pub enum Stop {
    Answer(Value),
    Fault(anyhow::Error),
}

impl<E: Into<anyhow::Error>> From<E> for Stop {
    fn from(error: E) -> Self {
        Stop::Fault(error.into())
    }
}

fn offset() -> i32 {
    Local::now().offset().fix().local_minus_utc()
}

impl Store {
    pub fn open(folder: &Path) -> anyhow::Result<Store> {
        make_private_folder(folder)?;
        make_private_folder(&folder.join("photos"))?;
        make_private_folder(&folder.join("backups"))?;
        let path = folder.join("diary.sqlite3");
        let existed = fs::metadata(&path).is_ok_and(|file| file.len() > 0);
        if !existed {
            make_private_file(&path)?;
        }
        let mut sql = connect(&path).with_context(|| unreadable(&path))?;
        let version: i64 = sql
            .query_row("PRAGMA user_version", [], |row| row.get(0))
            .with_context(|| unreadable(&path))?;
        if version > VERSION {
            bail!(t!(
                "Your diary was saved by a newer Fud AI. Update Fud AI to open it."
            ));
        }
        sql.pragma_update(None, "journal_mode", "WAL")?;
        sql.pragma_update(None, "synchronous", "NORMAL")?;
        if version < VERSION {
            migrate(&mut sql)?;
        }
        for name in ["diary.sqlite3", "diary.sqlite3-wal", "diary.sqlite3-shm"] {
            set_mode(&folder.join(name), 0o600);
        }
        let mut store = Store {
            folder: folder.into(),
            sql,
            data: Data::default(),
            seq: 0,
            seen: -1,
            offset: offset(),
            backup_day: String::new(),
            reach: Reach::usual(Local::now().date_naive()),
            wide_at: Instant::now(),
            has_news: false,
        };
        store.load().with_context(|| unreadable(&path))?;
        store.has_news = false;
        Ok(store)
    }

    fn load(&mut self) -> anyhow::Result<()> {
        // One snapshot, so rows and the log's end belong together.
        let sql = self.sql.transaction()?;
        let mut data = Data {
            reach: Some(self.reach),
            ..Data::default()
        };
        {
            let mut statement =
                sql.prepare("SELECT id, data FROM records WHERE kind = ? AND place >= ?")?;
            let mut take = |kind: &str, first: i64| -> anyhow::Result<()> {
                let mut rows = statement.query(params![kind, first])?;
                while let Some(row) = rows.next()? {
                    data.load(kind, row.get_ref(0)?.as_str()?, row.get_ref(1)?.as_str()?);
                }
                Ok(())
            };
            for kind in WHOLE {
                take(kind, i64::MIN)?;
            }
            let first = self.reach.log.map_or(i64::MIN, days::start);
            take("food", first)?;
            take("water", first)?;
            let day = |day: NaiveDate| {
                i64::from(day.year()) * 10_000 + i64::from(day.month() * 100 + day.day())
            };
            take("workout", self.reach.workouts.map_or(i64::MIN, day))?;
        }
        if let Some(first) = self.reach.log {
            // The index has the place, so the rows themselves aren't read.
            let mut statement =
                sql.prepare("SELECT place FROM records INDEXED BY records_id WHERE kind = 'food'")?;
            let places = statement.query_map([], |row| row.get::<_, i64>(0))?;
            let mut places = places.collect::<Result<Vec<_>, _>>()?;
            places.sort_unstable();
            let first = days::start(first);
            for at in places.into_iter().take_while(|at| *at < first) {
                let day = days::day_of(at);
                if data.older_days.last() != Some(&day) {
                    data.older_days.push(day);
                }
            }
        }
        data.sort();
        let seq = sql.query_row("SELECT coalesce(max(seq), 0) FROM log", [], |row| {
            row.get(0)
        })?;
        self.has_news |= seq != self.seq;
        self.seq = seq;
        self.seen = sql.query_row("PRAGMA data_version", [], |row| row.get(0))?;
        sql.commit()?;
        self.data = data;
        self.offset = offset();
        Ok(())
    }

    /// Reads older days too when `reach` asks for them.
    pub fn need(&mut self, reach: Reach) -> anyhow::Result<()> {
        let usual = Reach::usual(Local::now().date_naive());
        if !covers(usual.log, reach.log) || !covers(usual.workouts, reach.workouts) {
            self.wide_at = Instant::now();
        }
        let more = |have: Option<NaiveDate>, want: Option<NaiveDate>| {
            if covers(have, want) {
                have
            } else {
                want.map(|day| days::add(day, -MORE_DAYS))
            }
        };
        let wanted = Reach {
            log: more(self.reach.log, reach.log),
            workouts: more(self.reach.workouts, reach.workouts),
        };
        if wanted == self.reach {
            return Ok(());
        }
        let before = std::mem::replace(&mut self.reach, wanted);
        self.load().inspect_err(|_| self.reach = before)
    }

    /// Lets go of older days nobody has asked for in a while. True when there were some.
    pub fn rest(&mut self) -> anyhow::Result<bool> {
        let usual = Reach::usual(Local::now().date_naive());
        let is_wide =
            !covers(usual.log, self.reach.log) || !covers(usual.workouts, self.reach.workouts);
        if !is_wide || self.wide_at.elapsed() < KEPT_WIDE {
            return Ok(false);
        }
        self.reach = usual;
        self.load()?;
        Ok(true)
    }

    pub fn is_whole(&self) -> bool {
        self.reach == Reach::ALL
    }

    /// Reads again when a change touched a day that isn't in memory.
    fn freshen(&mut self) -> anyhow::Result<()> {
        if self.data.is_stale {
            self.load()
        } else {
            Ok(())
        }
    }

    /// Takes over what another process changed. True when there was something.
    pub fn sync(&mut self) -> anyhow::Result<bool> {
        if self.offset != offset() {
            // Travelled, or the clocks changed: the same moments fall on other days.
            self.load()?;
            return Ok(true);
        }
        let seen: i64 = self
            .sql
            .query_row("PRAGMA data_version", [], |row| row.get(0))?;
        if seen != self.seen {
            self.has_news |= self.catch_up()?;
            self.seen = seen;
        }
        Ok(std::mem::take(&mut self.has_news))
    }

    fn catch_up(&mut self) -> anyhow::Result<bool> {
        let rows = changes_since(&self.sql, self.seq)?;
        let Some(first) = rows.first() else {
            return Ok(false);
        };
        if first.0 != self.seq + 1 || rows.len() > MANY {
            // The log was shortened past what this process had seen.
            self.load()?;
            return Ok(true);
        }
        self.seq = rows.last().map_or(self.seq, |row| row.0);
        for (_, kind, id, after) in rows {
            self.data.apply(&kind, &id, after.as_deref());
        }
        self.freshen()?;
        Ok(true)
    }

    /// Makes one change: all of it is saved, or nothing.
    pub fn change<R>(
        &mut self,
        label: &str,
        make: impl FnOnce(&mut Tx) -> Result<R, Stop>,
    ) -> Result<(R, bool, bool), Stop> {
        self.backup();
        // Holding the write lock first means nobody else can change a row between reading and writing it.
        let sql = rusqlite::Transaction::new_unchecked(&self.sql, TransactionBehavior::Immediate)?;
        let rows = changes_since(&sql, self.seq)?;
        let others = !rows.is_empty();
        if let Some(first) = rows.first() {
            if first.0 != self.seq + 1 || rows.len() > MANY {
                drop(sql);
                self.load()?;
                return self.change(label, make);
            }
            for (seq, kind, id, after) in rows {
                self.data.apply(&kind, &id, after.as_deref());
                self.seq = seq;
            }
        }
        let mut tx = Tx {
            data: &mut self.data,
            sql: &sql,
            group: new_id(),
            label: label.into(),
            state: 0,
            at: Local::now().timestamp_millis(),
            changed: 0,
            bulk: false,
        };
        let result = make(&mut tx);
        let (changed, bulk) = (tx.changed, tx.bulk);
        let (group, label, state) = (tx.group, tx.label, tx.state);
        let finished = match result {
            Ok(value) => (|| {
                if changed > 0 {
                    sql.execute(
                        "UPDATE log SET label = ?, state = ? WHERE grp = ?",
                        params![label, state, group],
                    )?;
                    // Whole changes only: half of one could not be undone.
                    sql.execute(
                        "DELETE FROM log WHERE seq < (SELECT min(seq) FROM log WHERE grp = (SELECT grp FROM log WHERE seq = (SELECT max(seq) FROM log) - ?))",
                        [KEPT_LOG],
                    )?;
                }
                let seq: i64 =
                    sql.query_row("SELECT coalesce(max(seq), ?) FROM log", [self.seq], |row| {
                        row.get(0)
                    })?;
                sql.commit()?;
                Ok::<_, Stop>((value, seq))
            })(),
            Err(stop) => {
                drop(sql);
                Err(stop)
            }
        };
        match finished {
            Ok((value, seq)) => {
                self.seq = seq;
                if bulk {
                    self.load()?;
                }
                self.freshen()?;
                Ok((value, changed > 0, others))
            }
            Err(stop) => {
                if changed > 0 {
                    self.load()?;
                }
                Err(stop)
            }
        }
    }

    pub fn undo(&mut self) -> Result<Option<String>, Stop> {
        self.change("", |tx| {
            tx.quiet();
            Ok(tx.undo_last()?)
        })
        .map(|done| done.0)
    }

    /// Every row as it is in the file, for a backup.
    pub fn rows(&self) -> anyhow::Result<Vec<(String, String, Value)>> {
        let mut statement = self
            .sql
            .prepare("SELECT kind, id, data FROM records ORDER BY kind, id")?;
        let rows = statement.query_map([], |row| {
            Ok((row.get(0)?, row.get(1)?, row.get::<_, String>(2)?))
        })?;
        let mut result = Vec::new();
        for row in rows {
            let (kind, id, text) = row?;
            result.push((kind, id, serde_json::from_str(&text)?));
        }
        Ok(result)
    }

    pub fn forget_log(&mut self) -> anyhow::Result<()> {
        // One row stays, so the numbering goes on for the other process.
        self.sql
            .execute("DELETE FROM log WHERE seq < (SELECT max(seq) FROM log)", [])?;
        self.sql
            .execute("UPDATE log SET before = NULL, state = 2, label = ''", [])?;
        self.sql
            .execute_batch("VACUUM; PRAGMA wal_checkpoint(TRUNCATE);")?;
        Ok(())
    }

    /// A copy of the file as it was before the first change of each day. A failure never stops the diary.
    fn backup(&mut self) {
        let today = days::iso(Local::now().date_naive());
        if self.backup_day == today {
            return;
        }
        self.backup_day.clone_from(&today);
        let folder = self.folder.join("backups");
        let target = folder.join(format!("diary-{today}.sqlite3"));
        let has_rows = self
            .sql
            .query_row("SELECT EXISTS (SELECT 1 FROM records)", [], |row| {
                row.get(0)
            })
            .unwrap_or(false);
        if target.exists() || !has_rows {
            return;
        }
        let draft = folder.join(format!(".{}.tmp", new_id()));
        let copied = self
            .sql
            .execute("VACUUM INTO ?", [draft.to_string_lossy()])
            .is_ok();
        set_mode(&draft, 0o600);
        if !copied || fs::rename(&draft, &target).is_err() {
            let _ = fs::remove_file(&draft);
            return;
        }
        let Ok(files) = fs::read_dir(&folder) else {
            return;
        };
        let mut copies: Vec<PathBuf> = files
            .flatten()
            .map(|file| file.path())
            .filter(|path| {
                path.file_name()
                    .is_some_and(|name| name.to_string_lossy().starts_with("diary-"))
            })
            .collect();
        copies.sort();
        for old in copies.iter().rev().skip(KEPT_BACKUPS) {
            let _ = fs::remove_file(old);
        }
    }

    pub fn remove_backups(&self) {
        self.empty("backups");
    }

    pub fn remove_photos(&self) {
        self.empty("photos");
        self.empty("thumbnails");
    }

    /// The photos any row names.
    pub fn photos_in_use(&self) -> anyhow::Result<HashSet<String>> {
        let mut statement = self.sql.prepare(
            "SELECT data FROM records WHERE kind IN ('food', 'favorite', 'meal', 'repeating') AND data LIKE '%\"photos\":[%'",
        )?;
        let mut rows = statement.query([])?;
        let mut used = HashSet::new();
        while let Some(row) = rows.next()? {
            let data: Value = serde_json::from_str(row.get_ref(0)?.as_str()?)?;
            let food = if data["food"].is_object() {
                &data["food"]
            } else {
                &data
            };
            used.extend(
                food["photos"]
                    .as_array()
                    .into_iter()
                    .flatten()
                    .filter_map(Value::as_str)
                    .map(String::from),
            );
        }
        Ok(used)
    }

    /// Removes photos no row mentions any more, a month after they were made.
    pub fn remove_old_photos(&self) -> anyhow::Result<()> {
        let month = Duration::from_secs(30 * 86_400);
        let mut old = Vec::new();
        for file in fs::read_dir(self.folder.join("photos"))?.flatten() {
            let age = file
                .metadata()
                .and_then(|meta| meta.modified())
                .ok()
                .and_then(|time| SystemTime::now().duration_since(time).ok());
            if age.is_some_and(|age| age > month) {
                old.push(file.path());
            }
        }
        if old.is_empty() {
            return Ok(());
        }
        let used = self.photos_in_use()?;
        for path in old {
            let id = path
                .file_stem()
                .map(|name| name.to_string_lossy().into_owned())
                .unwrap_or_default();
            if !used.contains(&id) {
                let _ = fs::remove_file(&path);
                let _ = fs::remove_file(self.folder.join("thumbnails").join(format!("{id}.jpg")));
            }
        }
        Ok(())
    }

    fn empty(&self, folder: &str) {
        for file in fs::read_dir(self.folder.join(folder))
            .into_iter()
            .flatten()
            .flatten()
        {
            let _ = fs::remove_file(file.path());
        }
    }

    pub fn photo_path(&self, id: &str) -> Option<PathBuf> {
        photo_path(&self.folder, id)
    }
}

pub fn photo_path(folder: &Path, id: &str) -> Option<PathBuf> {
    let safe =
        (1..=64).contains(&id.len()) && id.chars().all(|c| c.is_ascii_alphanumeric() || c == '-');
    safe.then(|| folder.join("photos").join(format!("{id}.jpg")))
}

type Row = (i64, String, String, Option<String>);

fn changes_since(sql: &Connection, seq: i64) -> anyhow::Result<Vec<Row>> {
    let mut statement =
        sql.prepare_cached("SELECT seq, kind, id, after FROM log WHERE seq > ? ORDER BY seq")?;
    let rows = statement.query_map([seq], |row| {
        Ok((row.get(0)?, row.get(1)?, row.get(2)?, row.get(3)?))
    })?;
    Ok(rows.collect::<Result<_, _>>()?)
}

fn connect(path: &Path) -> anyhow::Result<Connection> {
    let sql = Connection::open_with_flags(
        path,
        OpenFlags::SQLITE_OPEN_READ_WRITE
            | OpenFlags::SQLITE_OPEN_CREATE
            | OpenFlags::SQLITE_OPEN_NO_MUTEX,
    )?;
    sql.busy_timeout(Duration::from_secs(15))?;
    // Half a megabyte: the rows in use are in memory already.
    sql.pragma_update(None, "cache_size", -512)?;
    Ok(sql)
}

fn migrate(sql: &mut Connection) -> anyhow::Result<()> {
    let tx = sql.transaction_with_behavior(TransactionBehavior::Immediate)?;
    // The other process may have done it while this one waited.
    let version: i64 = tx.query_row("PRAGMA user_version", [], |row| row.get(0))?;
    if version < 1 {
        tx.execute_batch(
            "CREATE TABLE records (kind TEXT NOT NULL, id TEXT NOT NULL, data TEXT NOT NULL, PRIMARY KEY (kind, id)) WITHOUT ROWID;
             CREATE TABLE log (seq INTEGER PRIMARY KEY AUTOINCREMENT, grp TEXT NOT NULL, label TEXT NOT NULL, at INTEGER NOT NULL,
                 kind TEXT NOT NULL, id TEXT NOT NULL, before TEXT, after TEXT, state INTEGER NOT NULL);
             CREATE INDEX log_group ON log (grp);",
        )?;
    }
    if version < 3 {
        tx.execute_batch(&format!(
            "ALTER TABLE records RENAME TO old;
             CREATE TABLE records (kind TEXT NOT NULL, place INTEGER NOT NULL, id TEXT NOT NULL, data TEXT NOT NULL, PRIMARY KEY (kind, place, id)) WITHOUT ROWID;
             CREATE UNIQUE INDEX records_id ON records (kind, id);
             INSERT INTO records (kind, id, data, place) SELECT kind, id, data, {} FROM old ORDER BY 1, 4, 2;
             DROP TABLE old;
             PRAGMA user_version = 3;",
            PLACE.replace("?1", "kind").replace("?2", "id").replace("?3", "data")
        ))?;
    }
    tx.commit()?;
    Ok(())
}

fn unreadable(path: &Path) -> String {
    t!(
        "Fud AI can't read your diary file and left it as it is: {}. Daily copies are in the backups folder beside it.",
        path.display()
    )
}

#[cfg(unix)]
pub fn set_mode(path: &Path, mode: u32) {
    use std::os::unix::fs::PermissionsExt;
    let _ = fs::set_permissions(path, fs::Permissions::from_mode(mode));
}

#[cfg(not(unix))]
pub fn set_mode(_path: &Path, _mode: u32) {}

pub fn make_private_folder(path: &Path) -> anyhow::Result<()> {
    fs::create_dir_all(path)
        .with_context(|| t!("Fud AI couldn't make its folder {}.", path.display()))?;
    set_mode(path, 0o700);
    Ok(())
}

fn make_private_file(path: &Path) -> anyhow::Result<()> {
    write_options().append(true).create(true).open(path)?;
    set_mode(path, 0o600);
    Ok(())
}

fn write_options() -> fs::OpenOptions {
    #[allow(unused_mut)]
    let mut options = fs::OpenOptions::new();
    #[cfg(unix)]
    std::os::unix::fs::OpenOptionsExt::mode(&mut options, 0o600);
    options
}

/// Writes a private file completely or not at all.
pub fn write_private(path: &Path, bytes: &[u8]) -> anyhow::Result<()> {
    use std::io::Write;
    let draft = path.with_extension(format!("{}.tmp", new_id()));
    let written = (|| {
        let mut file = write_options().write(true).create_new(true).open(&draft)?;
        file.write_all(bytes)?;
        file.sync_all()?;
        fs::rename(&draft, path)
    })();
    if written.is_err() {
        let _ = fs::remove_file(&draft);
    }
    Ok(written?)
}
