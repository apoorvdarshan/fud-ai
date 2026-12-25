//! The diary in use: the computer's own or the phone's. It switches while everything runs, also
//! when another program on this computer changed the choice, and adds the `link_*` actions.
use std::{
    collections::HashMap,
    path::{Path, PathBuf},
    sync::{Arc, Mutex, Weak},
    time::{Duration, SystemTime},
};

use async_trait::async_trait;
use fud_types::{Diary, DiaryKind, Photo, Value, fail, json, ok, t};
use tokio::{sync::broadcast, task::AbortHandle, time::sleep};

use crate::{
    copy::Copy,
    discover::find_everywhere,
    ledger::{Choice, Ledger},
    mover::{self, Sent},
    phone::{PhoneLink, id_of, name_of},
    phone_diary::{PhoneDiary, iso},
    reasons::{self, APP_STORE, GOOGLE_PLAY},
    secure::LinkError,
};

type Opener = Box<dyn Fn(&Path) -> anyhow::Result<Arc<dyn Diary>> + Send + Sync>;

const DIARY_FILE: &str = "diary.sqlite3";

pub struct Current {
    folder: PathBuf,
    pub link: Arc<PhoneLink>,
    choice: Choice,
    /// The computer's diary is opened, and made, only when it is needed.
    opener: Opener,
    computer: Mutex<Option<Arc<dyn Diary>>>,
    phone: Mutex<Option<Arc<PhoneDiary>>>,
    changes: broadcast::Sender<()>,
    moving: Mutex<Option<Value>>,
    /// Counting the computer's entries takes a moment, so it is kept until something changes.
    countable: Mutex<HashMap<String, Value>>,
    follows: Mutex<Vec<AbortHandle>>,
    myself: Weak<Self>,
}

/// The diary in use, for the web app, the terminal app, the commands and the MCP server.
pub fn open_current(folder: &Path) -> Arc<dyn Diary> {
    Current::open(folder)
}

fn digits(code: &str) -> String {
    format!(
        "{} {}",
        code.get(..3).unwrap_or(code),
        code.get(3..).unwrap_or_default()
    )
}

impl Current {
    pub fn open(folder: &Path) -> Arc<Self> {
        Self::new(folder, Box::new(fud_core::open))
    }

    /// How far a running `link_move` is: `{ done, total }`.
    pub fn moving(&self) -> Option<Value> {
        self.moving.lock().unwrap().clone()
    }

    pub fn new(folder: &Path, opener: Opener) -> Arc<Self> {
        let current = Arc::new_cyclic(|myself| Self {
            folder: folder.into(),
            link: PhoneLink::new(folder),
            choice: Choice::new(folder),
            opener,
            computer: Mutex::new(None),
            phone: Mutex::new(None),
            changes: broadcast::channel(64).0,
            moving: Mutex::new(None),
            countable: Mutex::default(),
            follows: Mutex::default(),
            myself: myself.clone(),
        });
        let phones = current.link.book.all();
        Copy::tidy(folder, &phones.iter().map(id_of).collect::<Vec<_>>());
        current.link.watch();
        let known = (current.times(), current.in_use());
        current.follow(tokio::spawn(notice_choice(Arc::downgrade(&current), known)).abort_handle());
        current
    }

    fn follow(&self, work: AbortHandle) {
        self.follows.lock().unwrap().push(work);
    }

    /// When the files that say which diary is in use were written.
    fn times(&self) -> [Option<SystemTime>; 2] {
        let time = |file: &Path| {
            std::fs::metadata(file)
                .and_then(|about| about.modified())
                .ok()
        };
        [
            time(self.choice.file()),
            time(&self.folder.join("phones.json")),
        ]
    }

    fn in_use(&self) -> (DiaryKind, Option<String>) {
        (self.kind(), crate::phone_diary::id_in_use(&self.link))
    }

    pub fn chosen(&self) -> Option<DiaryKind> {
        self.choice.diary()
    }

    /// A phone, or a diary on this computer that someone started or chose.
    pub fn is_set_up(&self) -> bool {
        self.link.book.first().is_some()
            || self.chosen() == Some(DiaryKind::Computer)
            || self.has_computer_diary()
    }

    pub fn has_computer_diary(&self) -> bool {
        self.folder.join(DIARY_FILE).exists()
    }

    pub fn computer(&self) -> anyhow::Result<Arc<dyn Diary>> {
        let mut computer = self.computer.lock().unwrap();
        if let Some(diary) = &*computer {
            return Ok(diary.clone());
        }
        let diary = (self.opener)(&self.folder)?;
        let (mut theirs, me) = (diary.changes(), self.myself.clone());
        let follow = tokio::spawn(async move {
            while !matches!(
                theirs.recv().await,
                Err(broadcast::error::RecvError::Closed)
            ) {
                let Some(me) = me.upgrade() else { return };
                me.countable.lock().unwrap().clear();
                if me.kind() == DiaryKind::Computer {
                    let _ = me.changes.send(());
                }
            }
        });
        self.follow(follow.abort_handle());
        *computer = Some(diary.clone());
        Ok(diary)
    }

    /// The diary of the phone in use, whether or not it is the one shown.
    pub fn phone(&self) -> Option<Arc<PhoneDiary>> {
        let id = crate::phone_diary::id_in_use(&self.link)?;
        let mut phone = self.phone.lock().unwrap();
        if let Some(diary) = &*phone
            && diary.phone == id
        {
            return Some(diary.clone());
        }
        let diary = PhoneDiary::new(&self.folder, self.link.clone(), &id, self.changes.clone());
        *phone = Some(diary.clone());
        Some(diary)
    }

    /// The diary in use, or why it can't be opened.
    pub fn diary(&self) -> Result<Arc<dyn Diary>, Value> {
        if self.kind() == DiaryKind::Phone
            && let Some(phone) = self.phone()
        {
            return Ok(phone);
        }
        self.computer().map_err(|error| {
            fail(
                "no_diary",
                t!("The diary on this computer couldn't be opened: {error:#}"),
            )
        })
    }

    fn changed(&self) {
        let _ = self.changes.send(());
    }

    async fn link_act(&self, name: &str, args: &Value) -> Value {
        let done = match name {
            "link_status" => Ok(self.status().await),
            "link_find" => Ok(self.find().await),
            "link_start" => self.link.pair(args["address"].as_str()).await.map(|code| {
                json!({ "code": digits(&code), "message": t!("Check that your phone shows {}, then tap Allow there. If the code is different, tap Don't Allow.", digits(&code)) })
            }),
            "link_finish" => self.finish().await,
            "link_use" => self.choose(args).await,
            "link_forget" => self.forget(args).await,
            "link_move" => self.move_entries(args).await,
            "link_later" => self.later(args),
            _ => return fail("unsupported", t!("Unknown action {name}.")),
        };
        match done {
            Ok(answer) if answer["ok"] == false => answer,
            Ok(answer) => ok(answer),
            Err(error) if ["not_chosen", "failed", "no_diary"].contains(&error.code.as_str()) => {
                fail(&error.code, error.message)
            }
            Err(error) => fail(&error.code, reasons::tell(&error)),
        }
    }

    fn about(&self, phone: &Value) -> Value {
        let in_use = self
            .link
            .book
            .first()
            .is_some_and(|first| first["id"] == phone["id"]);
        let updated_at = Copy::of(&self.folder, id_of(phone))
            .age(&crate::copy::key("get_app_state", &json!({})))
            .map(|(at, _)| iso(at));
        json!({
            "id": phone["id"], "name": name_of(phone), "inUse": in_use, "connected": in_use && self.link.is_connected(), "app": phone["app"],
            "platform": phone["platform"], "saveForLater": phone["later"] == true, "updatedAt": updated_at,
            "waiting": self.link.later.waiting_for(id_of(phone)).len(),
        })
    }

    async fn status(&self) -> Value {
        let phones: Vec<Value> = self
            .link
            .book
            .all()
            .iter()
            .map(|phone| self.about(phone))
            .collect();
        let first = self.link.book.first();
        let moving = self.moving.lock().unwrap().clone();
        let mut entries = Value::Null;
        if let Some(phone) = &first {
            entries = self.count(id_of(phone)).await;
            entries["asked"] = self.choice.has_answered_move(id_of(phone)).into();
        }
        json!({
            "diary": self.kind(), "chosen": self.chosen().is_some(), "phone": phones.first(), "phones": phones,
            "isPairing": self.link.is_pairing(), "computerDiary": self.has_computer_diary(), "move": entries, "moving": moving,
            "problems": self.link.later.all().iter().filter(|item| item.problem().is_some()).count(),
            "getApp": { "ios": APP_STORE, "android": GOOGLE_PLAY },
        })
    }

    /// The computer's entries this phone didn't get, without making a diary to look in.
    async fn count(&self, phone: &str) -> Value {
        if !self.has_computer_diary() {
            return mover::counts([]);
        }
        if let Some(known) = self.countable.lock().unwrap().get(phone) {
            return known.clone();
        }
        let Ok(computer) = self.computer() else {
            return mover::counts([]);
        };
        match mover::candidates(&*computer, &Ledger::open(&self.folder, phone)).await {
            Ok(entries) => {
                let counts = mover::counts(&entries);
                self.countable
                    .lock()
                    .unwrap()
                    .insert(phone.into(), counts.clone());
                counts
            }
            Err(_) => mover::counts([]),
        }
    }

    async fn find(&self) -> Value {
        let places = find_everywhere().await;
        let addresses: Vec<String> = places.iter().map(ToString::to_string).collect();
        json!({ "found": addresses.len(), "addresses": addresses })
    }

    async fn finish(&self) -> Result<Value, LinkError> {
        let phone = self.link.finish_pairing().await?;
        self.countable.lock().unwrap().clear();
        self.changed();
        let mut status = self.status().await;
        status["name"] = name_of(&phone).into();
        // The screens ask only then which diary to use.
        status["needsChoice"] = self.chosen().is_none().into();
        Ok(status)
    }

    /// By id or name.
    fn named(&self, wanted: &Value) -> Result<Value, LinkError> {
        let wanted = wanted.as_str().unwrap_or_default().trim().to_lowercase();
        let phones = self.link.book.all();
        let found = phones.iter().find(|phone| {
            id_of(phone).to_lowercase() == wanted || name_of(phone).to_lowercase() == wanted
        });
        found.cloned().ok_or_else(|| {
            LinkError::because("not_chosen", t!("No phone here is called {wanted}."))
        })
    }

    async fn choose(&self, args: &Value) -> Result<Value, LinkError> {
        let no_folder = |error| LinkError::because("no_folder", error);
        if !args["phone"].is_null() {
            let phone = self.named(&args["phone"])?;
            if self
                .link
                .book
                .first()
                .is_none_or(|first| first["id"] != phone["id"])
            {
                self.link.book.put_first(phone)?;
                self.link.disconnect().await;
            }
        }
        match args["diary"].as_str() {
            Some("computer") => self.choice.choose(DiaryKind::Computer).map_err(no_folder)?,
            Some("phone") if self.link.book.first().is_none() => {
                return Err(LinkError::new("not_paired"));
            }
            Some("phone") => self.choice.choose(DiaryKind::Phone).map_err(no_folder)?,
            None if !args["phone"].is_null() => {}
            _ => {
                return Err(LinkError::because(
                    "not_chosen",
                    t!("Choose phone or computer."),
                ));
            }
        }
        self.changed();
        Ok(self.status().await)
    }

    async fn forget(&self, args: &Value) -> Result<Value, LinkError> {
        let phone = if args["phone"].is_null() {
            self.link
                .book
                .first()
                .ok_or_else(|| LinkError::new("not_paired"))?
        } else {
            self.named(&args["phone"])?
        };
        let id = id_of(&phone);
        self.link.disconnect().await;
        self.link.book.remove(id)?;
        for item in self.link.later.of(id) {
            self.link.later.remove(&item);
        }
        if let Some(diary) = self
            .phone
            .lock()
            .unwrap()
            .take_if(|diary| diary.phone == id)
        {
            diary.copy.give_up();
        }
        Copy::delete(&self.folder, id);
        if self.link.book.first().is_none() {
            // The next phone gets the question again.
            let _ = self.choice.forget_choice();
        }
        self.changed();
        Ok(self.status().await)
    }

    /// What waits for a phone, and what a phone didn't take.
    fn later(&self, args: &Value) -> Result<Value, LinkError> {
        let mut all = self.link.later.all();
        if let Some(remove) = args["remove"].as_str() {
            let (chosen, rest): (Vec<_>, Vec<_>) = all
                .into_iter()
                .partition(|item| remove == "all" || item.text("key") == remove);
            if chosen.is_empty() {
                return Err(LinkError::because(
                    "not_chosen",
                    t!("Nothing here has that id."),
                ));
            }
            for item in &chosen {
                self.link.later.remove(item);
            }
            self.changed();
            all = rest;
        }
        let phones = self.link.book.all();
        let rows = all.iter().map(|item| {
            let phone = phones.iter().find(|phone| id_of(phone) == item.text("phone")).map(name_of);
            json!({
                "id": item.text("key"), "name": item.text("name"), "args": item.saved["arguments"], "phone": phone,
                "at": item.saved["savedAt"].as_i64().map(iso), "problem": item.problem(),
            })
        });
        Ok(json!({ "items": rows.collect::<Vec<_>>() }))
    }

    /// Without `confirm` only a preview. `{skip:true}` remembers that the person said no.
    async fn move_entries(&self, args: &Value) -> Result<Value, LinkError> {
        let phone = self
            .link
            .book
            .first()
            .ok_or_else(|| LinkError::new("not_paired"))?;
        let id = id_of(&phone).to_owned();
        if args["skip"] == true {
            self.choice
                .answer_move(&id)
                .map_err(|error| LinkError::because("no_folder", error))?;
            return Ok(json!({ "skipped": true }));
        }
        if !self.has_computer_diary() {
            return Ok(
                json!({ "preview": true, "add": mover::counts([]), "alreadyThere": mover::counts([]), "stays": [] }),
            );
        }
        let computer = self
            .computer()
            .map_err(|error| LinkError::because("no_diary", error))?;
        if args["confirm"] != true {
            let plan = mover::plan(&*computer, &self.link, &self.folder, &id).await?;
            return Ok(json!({
                "preview": true, "phone": name_of(&phone), "add": mover::counts(&plan.to_add), "alreadyThere": mover::counts(&plan.known),
                "stays": mover::stays(&*computer).await,
            }));
        }
        {
            let mut moving = self.moving.lock().unwrap();
            if moving.is_some() {
                return Err(LinkError::because(
                    "failed",
                    t!("Your entries are being added already."),
                ));
            }
            *moving = Some(json!({ "done": 0, "total": null }));
        }
        let Some(me) = self.myself.upgrade() else {
            return Err(LinkError::new("disconnected"));
        };
        // It goes on when nobody waits for the answer, such as after the page was closed.
        let running = tokio::spawn(async move {
            let done = me.add_entries(&*computer, &id).await;
            *me.moving.lock().unwrap() = None;
            me.countable.lock().unwrap().clear();
            if let Some(phone) = me.phone() {
                phone.touch(crate::copy::Touched::Everything);
            }
            me.changed();
            done
        });
        running
            .await
            .unwrap_or_else(|error| Err(LinkError::because("failed", error)))
    }

    async fn add_entries(&self, computer: &dyn Diary, phone: &str) -> Result<Value, LinkError> {
        let no_folder = |error| LinkError::because("no_folder", error);
        // Two programs moving at the same time would each find the same entries missing.
        crate::files::private_folder(&self.folder).map_err(no_folder)?;
        let lock = std::fs::File::create(self.folder.join("move.lock")).map_err(no_folder)?;
        if lock.try_lock().is_err() {
            return Err(LinkError::because(
                "failed",
                t!("Your entries are being added already."),
            ));
        }
        self.choice.answer_move(phone).map_err(no_folder)?;
        let plan = mover::plan(computer, &self.link, &self.folder, phone).await?;
        let mut ledger = Ledger::open(&self.folder, phone);
        ledger
            .add(plan.known.iter().map(|entry| entry.id.clone()))
            .map_err(no_folder)?;
        let total = plan.to_add.len();
        let (mut added, mut refused) = (Vec::new(), Vec::new());
        let mut stopped = None;
        for (done, entry) in plan.to_add.iter().enumerate() {
            *self.moving.lock().unwrap() = Some(json!({ "done": done, "total": total }));
            if done % 10 == 0 {
                self.changed();
            }
            if self
                .link
                .book
                .first()
                .is_none_or(|first| id_of(&first) != phone)
            {
                stopped = Some(t!("Another phone was chosen."));
                break;
            }
            match mover::send(computer, &self.link, entry).await {
                Ok(Sent::Added) => {
                    ledger.add([entry.id.clone()]).map_err(no_folder)?;
                    added.push(entry.clone());
                }
                Ok(Sent::Refused(reason)) => refused.push((entry.clone(), reason)),
                Err(error) => {
                    // Whether the last one arrived shows when the diaries are compared again.
                    stopped = Some(if error.code == "failed" {
                        error.message
                    } else {
                        reasons::tell(&LinkError {
                            sent: false,
                            ..error
                        })
                    });
                    break;
                }
            }
        }
        let mut reasons: Vec<(String, usize)> = Vec::new();
        for (_, reason) in &refused {
            match reasons.iter_mut().find(|(known, _)| known == reason) {
                Some((_, count)) => *count += 1,
                None => reasons.push((reason.clone(), 1)),
            }
        }
        let left = total - added.len() - refused.len();
        let message = match &stopped {
            Some(reason) => t!(
                "{} of {total} entries were added, then it stopped. {reason} Start again to add the rest. Nothing is added twice.",
                added.len()
            ),
            None if refused.is_empty() => t!("{} entries were added to your phone.", added.len()),
            None => t!(
                "{} entries were added to your phone. It didn't take {}.",
                added.len(),
                refused.len()
            ),
        };
        Ok(json!({
            "added": mover::counts(&added), "alreadyThere": mover::counts(&plan.known), "refused": mover::counts(refused.iter().map(|(entry, _)| entry)),
            "refusedBecause": reasons.iter().map(|(reason, count)| json!({ "reason": reason, "count": count })).collect::<Vec<_>>(),
            "left": left, "finished": stopped.is_none(), "message": message, "stays": mover::stays(computer).await,
        }))
    }
}

impl Drop for Current {
    fn drop(&mut self) {
        for work in self.follows.lock().unwrap().iter() {
            work.abort();
        }
    }
}

type Known = ([Option<SystemTime>; 2], (DiaryKind, Option<String>));

/// Another program may have chosen the other diary, or connected or removed a phone.
async fn notice_choice(current: Weak<Current>, (mut times, mut in_use): Known) {
    loop {
        sleep(Duration::from_secs(1)).await;
        let Some(current) = current.upgrade() else {
            return;
        };
        if std::mem::replace(&mut times, current.times()) != times
            && std::mem::replace(&mut in_use, current.in_use()) != in_use
        {
            current.changed();
        }
    }
}

#[async_trait]
impl Diary for Current {
    /// The choice, else the phone's when there is one. Without a phone it is always the computer's.
    fn kind(&self) -> DiaryKind {
        let is_computer =
            self.chosen() == Some(DiaryKind::Computer) || self.link.book.first().is_none();
        if is_computer {
            DiaryKind::Computer
        } else {
            DiaryKind::Phone
        }
    }

    async fn call(&self, name: &str, args: Value) -> Value {
        match self.diary() {
            Ok(diary) => diary.call(name, args).await,
            Err(problem) => problem,
        }
    }

    async fn view(&self, name: &str, args: Value) -> Value {
        let diary = match self.diary() {
            Ok(diary) => diary,
            Err(problem) => return problem,
        };
        let mut view = diary.view(name, args).await;
        if name == "state" && view["ok"] != false && diary.kind() == DiaryKind::Computer {
            view["diary"] = json!(DiaryKind::Computer);
            // A connected phone that isn't the diary in use.
            view["phone"] = self
                .link
                .book
                .first()
                .map(|phone| self.about(&phone))
                .unwrap_or_default();
        }
        view
    }

    async fn act(&self, name: &str, args: Value) -> Value {
        if name.starts_with("link_") {
            return self.link_act(name, &args).await;
        }
        match self.diary() {
            Ok(diary) => diary.act(name, args).await,
            Err(problem) => problem,
        }
    }

    async fn add_photo(&self, photo: Photo) -> Value {
        match self.diary() {
            Ok(diary) => diary.add_photo(photo).await,
            Err(problem) => problem,
        }
    }

    async fn photo(&self, id: &str) -> Option<Photo> {
        self.diary().ok()?.photo(id).await
    }

    fn changes(&self) -> broadcast::Receiver<()> {
        self.changes.subscribe()
    }
}
