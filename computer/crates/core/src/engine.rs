//! Answers the calls of the web, the terminal and AI apps, one at a time.
use std::sync::{Mutex, MutexGuard};
#[cfg(not(target_family = "wasm"))]
use std::{
    path::Path,
    sync::{Arc, Weak},
    time::Duration,
};

use async_trait::async_trait;
use chrono::Local;
use fud_types::{Diary, DiaryKind, Photo, Value, fail, json, ok, platform, t};
use tokio::sync::broadcast;

use crate::{
    body, coach,
    days::{self, Now},
    diary::unsupported,
    files,
    food::{self, Answer},
    model::new_id,
    person, planning,
    store::{self, Data, Reach, Stop, Store, Tx},
    thumbnail, views, workouts,
};

#[cfg(not(target_family = "wasm"))]
/// Asking SQLite whether another process wrote takes microseconds.
const POLL: Duration = Duration::from_secs(1);
#[cfg(not(target_family = "wasm"))]
/// Every half minute: foods that repeat, a new day, weekly goals, and letting go of what isn't used.
const TICKS: u32 = 30;
const MAX_PHOTO: usize = 25_000_000;

pub struct Computer {
    store: Mutex<Store>,
    changes: broadcast::Sender<()>,
}

#[cfg(not(target_family = "wasm"))]
pub fn open(folder: &Path) -> anyhow::Result<Arc<dyn Diary>> {
    let store = Store::open(folder)?;
    let diary = Arc::new(Computer {
        store: Mutex::new(store),
        changes: broadcast::channel(64).0,
    });
    diary.keep_up();
    let weak = Arc::downgrade(&diary);
    std::thread::Builder::new()
        .name("fud-diary".into())
        .spawn(move || watch(&weak))?;
    Ok(diary)
}

#[cfg(not(target_family = "wasm"))]
/// Tells the screens what another process changed, until nobody uses this diary any more.
fn watch(diary: &Weak<Computer>) {
    let mut day = Local::now().date_naive();
    let mut ticks = 0;
    let mut is_new = true;
    loop {
        std::thread::sleep(POLL);
        let Some(diary) = diary.upgrade() else { return };
        let changed = diary.lock().sync().unwrap_or(false);
        ticks += 1;
        let today = Local::now().date_naive();
        if changed || today != day {
            diary.tell();
        }
        if ticks >= TICKS || today != day {
            ticks = 0;
            day = today;
            diary.keep_up();
            let mut store = diary.lock();
            let is_smaller = store.rest().unwrap_or(false) | crate::reference::rest();
            if std::mem::take(&mut is_new) {
                let _ = store.remove_old_photos();
            }
            drop(store);
            if is_smaller {
                give_back_memory();
            }
        }
    }
}

#[cfg(not(target_family = "wasm"))]
/// The allocator keeps freed memory for itself unless it is asked to return it.
fn give_back_memory() {
    #[cfg(target_os = "macos")]
    {
        unsafe extern "C" {
            fn malloc_zone_pressure_relief(zone: *mut std::ffi::c_void, goal: usize) -> usize;
        }
        // SAFETY: a null zone means all of them and 0 as much as possible; it may be called at any time.
        unsafe { malloc_zone_pressure_relief(std::ptr::null_mut(), 0) };
    }
    #[cfg(all(target_os = "linux", target_env = "gnu"))]
    {
        unsafe extern "C" {
            fn malloc_trim(pad: usize) -> i32;
        }
        // SAFETY: may be called at any time from any thread.
        unsafe { malloc_trim(0) };
    }
}

/// How far back a call looks. What isn't found is looked for once more in the whole diary.
fn reach(name: &str, args: &Value, now: &Now) -> Reach {
    let mut reach = Reach::usual(now.date_naive());
    let days = args
        .as_object()
        .into_iter()
        .flatten()
        .filter_map(|(_, value)| days::parse(value.as_str()?.trim().get(..10)?));
    if let Some(first) = days.min().map(|day| days::add(day, -10)) {
        reach.log = reach.log.min(Some(first));
        reach.workouts = reach.workouts.min(Some(first));
    }
    match name {
        "get_data_summary" | "import" => return Reach::ALL,
        "export" if args["from"].is_null() => return Reach::ALL,
        "save_meal" if !args["ids"].is_null() => reach.log = None,
        "library" => reach.log = reach.log.min(Some(days::add(now.date_naive(), -366))),
        // Earlier sets, personal bests and the history.
        "workouts" | "exercise" | "get_exercise_lift_history" => reach.workouts = None,
        _ => {}
    }
    reach
}

fn answer(result: Answer) -> Value {
    match result {
        Ok(answer) => answer,
        Err(Stop::Answer(answer)) => answer,
        Err(Stop::Fault(error)) => fail("failed", t!("The diary couldn't do this: {error}")),
    }
}

fn unknown(name: &str) -> Value {
    fail(
        "unsupported",
        t!("Fud AI on the computer doesn't know {name}."),
    )
}

type Make = fn(&mut Tx, &Value, &Now) -> Answer;

/// The phone's actions that change something.
fn phone_change(name: &str) -> Option<Make> {
    Some(match name {
        "log_meal" => food::log_meal,
        "log_saved_food" => food::log_saved_food,
        "update_food_entry" => food::update,
        "delete_food_entry" => |tx, args, _| food::delete(tx, args),
        "favorite_food" => food::favorite,
        "log_water" => body::log_water,
        "start_fast" => body::start_fast,
        "end_fast" => |tx, _, now| body::end_fast(tx, now),
        "log_weight" => body::log_weight,
        "log_body_fat" => body::log_body_fat,
        "log_measurement" => body::log_measurement,
        "log_workout" => workouts::log_workout,
        "log_cardio" => workouts::log_cardio,
        "delete_entry" => body::delete_entry,
        "update_setting" => person::update_setting,
        "update_profile" => person::update_profile,
        _ => return None,
    })
}

fn own_change(name: &str) -> Option<Make> {
    Some(match name {
        "onboard" => person::onboard,
        "set_goals" => person::set_goals,
        "set_nutrient_goal" => |tx, args, _| person::set_nutrient_goal(tx, args),
        "set" => person::set_any,
        "log_foods" | "plan_food" => planning::log_foods,
        "edit_food" => planning::edit_food,
        "copy_foods" => planning::copy_foods,
        "move_food" => planning::move_food,
        "save_meal" => planning::save_meal,
        "delete_saved" => |tx, args, _| planning::delete_saved(tx, args),
        "repeat_food" => planning::repeat_food,
        "edit_entry" => planning::edit_entry,
        "water_presets" => |tx, args, _| planning::water_presets(tx, args),
        "import" => |tx, args, _| files::import(tx, args),
        "coach_save" => coach::save,
        "coach_delete" => |tx, args, _| coach::delete(tx, args),
        _ => return None,
    })
}

impl Computer {
    #[cfg(target_family = "wasm")]
    pub fn new(store: Store) -> Self {
        Computer {
            store: Mutex::new(store),
            changes: broadcast::channel(64).0,
        }
    }

    pub fn lock(&self) -> MutexGuard<'_, Store> {
        // A panic never leaves a half-made change: the file has it whole or not at all.
        self.store
            .lock()
            .unwrap_or_else(std::sync::PoisonError::into_inner)
    }

    pub fn tell(&self) {
        let _ = self.changes.send(());
    }

    fn change(&self, reach: Reach, make: impl Fn(&mut Tx) -> Answer) -> Value {
        let mut store = self.lock();
        let result = store
            .need(reach)
            .map_err(Stop::Fault)
            .and_then(|()| store.change("", &make));
        let result = match result {
            Err(Stop::Answer(answer)) if answer["error"] == "not_found" && !store.is_whole() => {
                store
                    .need(Reach::ALL)
                    .map_err(Stop::Fault)
                    .and_then(|()| store.change("", &make))
            }
            result => result,
        };
        drop(store);
        match result {
            Ok((value, changed, others)) => {
                if changed || others {
                    self.tell();
                }
                value
            }
            Err(stop) => answer(Err(stop)),
        }
    }

    fn read(&self, reach: Reach, read: impl Fn(&Data) -> Value) -> Value {
        let mut store = self.lock();
        let mut changed = false;
        let mut look = |store: &mut Store, reach| -> anyhow::Result<Value> {
            store.need(reach)?;
            changed |= store.sync()?;
            Ok(read(&store.data))
        };
        let value = match look(&mut store, reach) {
            Ok(value) if value["error"] == "not_found" && !store.is_whole() => {
                look(&mut store, Reach::ALL)
            }
            result => result,
        };
        drop(store);
        if changed {
            self.tell();
        }
        value.unwrap_or_else(|error| answer(Err(Stop::Fault(error))))
    }

    pub fn keep_up(&self) {
        let now = Local::now();
        let is_due = {
            let store = self.lock();
            planning::is_due(&store.data, &now)
                || person::adapt_is_due(&store.data, now.date_naive())
        };
        if is_due {
            self.change(Reach::usual(now.date_naive()), |tx| {
                tx.quiet();
                planning::log_due(tx, &now)?;
                if person::adapt_is_due(tx.data, now.date_naive()) {
                    person::adapt(tx, now.date_naive())?;
                }
                Ok(Value::Null)
            });
        }
    }

    fn restore(&self, args: &Value) -> Value {
        let backup = match files::read_backup(args) {
            Ok(backup) => backup,
            Err(stop) => return answer(Err(stop)),
        };
        // Photos first, so the diary never names one that isn't there.
        for (id, data) in &backup.photos {
            let path = self.lock().photo_path(id);
            let saved = match path {
                Some(path) if !path.exists() => store::write_private(&path, data),
                _ => Ok(()),
            };
            if let Err(error) = saved {
                return fail(
                    "failed",
                    t!("The photos couldn't be saved, so nothing was changed: {error}"),
                );
            }
        }
        self.change(Reach::usual(Local::now().date_naive()), |tx| {
            files::restore(tx, &backup.rows)
        })
    }

    /// Everything, also the daily copies, the photos and what undo knows.
    fn erase_all(&self, args: &Value) -> Value {
        if args["confirm"] != "DELETE" {
            return fail(
                "invalid_arguments",
                t!("Give confirm: \"DELETE\" to delete everything."),
            );
        }
        let done = self.change(Reach::usual(Local::now().date_naive()), |tx| {
            tx.quiet();
            tx.erase()?;
            Ok(ok(json!({})))
        });
        if done["ok"] == true {
            let mut store = self.lock();
            store.remove_backups();
            store.remove_photos();
            if let Err(error) = store.forget_log() {
                return answer(Err(Stop::Fault(error)));
            }
        }
        done
    }

    fn save_photo(&self, photo: &Photo) -> anyhow::Result<String> {
        let id = new_id();
        let path = self.lock().photo_path(&id).unwrap_or_default();
        store::write_private(&path, &photo.data)?;
        Ok(id)
    }
}

fn mime(data: &[u8]) -> Option<&'static str> {
    Some(match data {
        [0xFF, 0xD8, 0xFF, ..] => "image/jpeg",
        [0x89, b'P', b'N', b'G', ..] => "image/png",
        [b'G', b'I', b'F', b'8', ..] => "image/gif",
        [
            b'R',
            b'I',
            b'F',
            b'F',
            _,
            _,
            _,
            _,
            b'W',
            b'E',
            b'B',
            b'P',
            ..,
        ] => "image/webp",
        [
            _,
            _,
            _,
            _,
            b'f',
            b't',
            b'y',
            b'p',
            b'a',
            b'v',
            b'i',
            b'f',
            ..,
        ] => "image/avif",
        [_, _, _, _, b'f', b't', b'y', b'p', b'h' | b'm', ..] => "image/heic",
        _ => return None,
    })
}

#[async_trait]
impl Diary for Computer {
    fn kind(&self) -> DiaryKind {
        DiaryKind::Computer
    }

    async fn call(&self, name: &str, args: Value) -> Value {
        let now = Local::now();
        if let Some(make) = phone_change(name) {
            return self.change(reach(name, &args, &now), |tx| make(tx, &args, &now));
        }
        self.read(reach(name, &args, &now), |data| match name {
            "get_app_state" => person::app_state(data, &now),
            "get_settings" => person::get_settings(data, &now),
            "search_foods" => answer(food::search(data, &args, &now)),
            "search_exercise_library" => answer(workouts::search_library(data, &args)),
            "list_entries" => answer(body::list_entries(data, &args, &now)),
            _ => coach::read(data, name, &args, &now).map_or_else(|| unknown(name), answer),
        })
    }

    async fn view(&self, name: &str, args: Value) -> Value {
        let now = Local::now();
        self.read(reach(name, &args, &now), |data| {
            views::view(data, name, &args, &now)
        })
    }

    async fn act(&self, name: &str, args: Value) -> Value {
        let now = Local::now();
        if let Some(make) = own_change(name) {
            return self.change(reach(name, &args, &now), |tx| make(tx, &args, &now));
        }
        match name {
            "undo" => {
                let done = self.lock().undo();
                match done {
                    Ok(Some(label)) => {
                        self.tell();
                        ok(
                            json!({ "message": if label.is_empty() { t!("Undone") } else { t!("Undone: {label}") }, "undone": label }),
                        )
                    }
                    Ok(None) => fail("nothing_to_undo", t!("There is nothing to undo.")),
                    Err(stop) => answer(Err(stop)),
                }
            }
            "export" => self.read(reach(name, &args, &now), |data| {
                answer(files::export(data, &args, &now))
            }),
            "backup" => {
                let store = self.lock();
                answer(
                    store
                        .photos_in_use()
                        .map_err(Stop::Fault)
                        .and_then(|used| files::backup(&store, &used, &now)),
                )
            }
            "restore" => self.restore(&args),
            "erase_all" => self.erase_all(&args),
            _ if name.starts_with("workout_") || name == "add_exercise" => self
                .change(reach(name, &args, &now), |tx| {
                    workouts::act(tx, name, &args, &now)
                }),
            _ => answer(Err(unsupported(t!(
                "Fud AI on the computer doesn't know {name}."
            )))),
        }
    }

    async fn add_photo(&self, photo: Photo) -> Value {
        if photo.data.len() > MAX_PHOTO {
            return fail("too_large", t!("That photo is too large."));
        }
        if mime(&photo.data).is_none() {
            return fail(
                "invalid_arguments",
                t!("That file isn't a photo Fud AI can keep."),
            );
        }
        match self.save_photo(&photo) {
            Ok(id) => ok(json!({ "url": format!("/api/photo/{id}"), "id": id })),
            Err(error) => fail("failed", t!("The photo couldn't be saved: {error}")),
        }
    }

    /// `<id>?small` is a small copy, made the first time it is asked for.
    async fn photo(&self, id: &str) -> Option<Photo> {
        let (id, is_small) = id
            .strip_suffix("?small")
            .map_or((id, false), |id| (id, true));
        let path = self.lock().photo_path(id)?;
        let read = move || {
            if is_small && let Some(data) = thumbnail::read(&path) {
                return Some(data);
            }
            store::read_file(path).ok()
        };
        let data = platform::spawn_blocking(read).await.ok()??;
        let mime = mime(&data)
            .unwrap_or("application/octet-stream")
            .to_string();
        Some(Photo { data, mime })
    }

    fn changes(&self) -> broadcast::Receiver<()> {
        self.changes.subscribe()
    }
}
