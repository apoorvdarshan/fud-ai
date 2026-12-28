//! What the diary holds in memory, whatever keeps it: a file for the programs (`store`), the browser
//! for the extension (`browser_store`).
use std::{
    collections::BTreeMap,
    path::{Path, PathBuf},
};

use chrono::{Local, NaiveDate, Offset};
use serde_json::Value;

use crate::{
    days,
    model::{
        BodyFat, DayPlan, Fast, Favorite, Food, LibraryItem, Measurement, Profile, Record,
        Repeating, Routine, Saved, Thread, Water, Weight,
    },
};

pub const SETTING: &str = "setting";
/// Enough for the learned maintenance (90 days) and every figure of today.
const USUAL_DAYS: i64 = 120;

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
    pub fn apply(&mut self, kind: &str, id: &str, data: Option<&str>) -> bool {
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

    pub fn load(&mut self, kind: &str, id: &str, text: &str) {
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

    pub fn sort(&mut self) {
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

/// Whether a backup's row is one this version keeps.
pub fn is_readable(kind: &str, id: &str, data: &Value) -> bool {
    kind == SETTING
        || kinds!(kind, T => serde_json::from_value::<T>(data.clone()).is_ok_and(|record| record.id() == id), else false)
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

pub fn offset() -> i32 {
    Local::now().offset().fix().local_minus_utc()
}

pub fn photo_path(folder: &Path, id: &str) -> Option<PathBuf> {
    let safe =
        (1..=64).contains(&id.len()) && id.chars().all(|c| c.is_ascii_alphanumeric() || c == '-');
    safe.then(|| folder.join("photos").join(format!("{id}.jpg")))
}
