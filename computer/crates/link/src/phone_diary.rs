//! The diary on the phone, seen from this computer. Screens are built from the phone's 43 actions.
//! While the phone is away they come from the private copy, together with what waits to be added.
use std::{
    collections::HashSet,
    path::{Path, PathBuf},
    sync::{Arc, Mutex, Weak},
    time::Duration,
};

use async_trait::async_trait;
use chrono::{DateTime, Local, NaiveDate, SecondsFormat, TimeZone};
use fud_types::{Diary, DiaryKind, Photo, Value, fail, json, t};
use tokio::{
    sync::{Notify, broadcast, watch},
    time::{Instant, sleep, timeout},
};

use crate::{
    copy::{Copy, Touched, key, now},
    phone::{Event, PhoneLink, id_of, name_of},
    reasons::{self, AWAY},
    secure::LinkError,
    tools,
};

/// An answer this new is as good as asking again.
const FRESH: i64 = 15_000;
/// How long a screen waits for the connected phone when something was just changed. Otherwise it
/// shows the copy at once, and hears when the phone says something else.
const PATIENCE: Duration = Duration::from_millis(1500);
/// How long a screen that was never read waits for a phone that isn't connected yet.
const FIRST_TIME: Duration = Duration::from_secs(4);
/// After the phone didn't answer, screens don't make this computer try again for this long.
const REST: Duration = Duration::from_secs(8);
/// While someone looks at a screen and the phone is away, the time between two looks for it.
const LOOKS: [u64; 5] = [5, 5, 10, 20, 40];
const SELDOM: Duration = Duration::from_secs(60);
/// How often the phone is asked whether something changed there, while someone looks at a screen.
const LOOK_EVERY: Duration = Duration::from_secs(20);
const WATCHED_FOR: Duration = Duration::from_secs(30 * 60);
/// Recent weeks are read one answer at a time, with pauses, so the phone stays quick.
const FILL_PAUSE: Duration = Duration::from_millis(400);
pub const FILL_DAYS: i64 = 56;
const FILLED_AGAIN_AFTER: i64 = 12 * 3_600_000;

pub struct PhoneDiary {
    pub(crate) folder: PathBuf,
    pub(crate) link: Arc<PhoneLink>,
    pub(crate) phone: String,
    pub(crate) copy: Copy,
    changes: broadcast::Sender<()>,
    /// The last time the phone couldn't be reached, and why.
    away: Mutex<Option<(Instant, LinkError)>>,
    /// Answers being asked for right now.
    asking: Mutex<HashSet<String>>,
    looked_at: Mutex<Option<Instant>>,
    /// When the phone was looked for last, and wakes the quiet work before its time.
    tried: Mutex<Option<Instant>>,
    wake: Arc<Notify>,
    pub(crate) last: Mutex<Option<crate::acts::Undo>>,
    /// Ends the quiet work when this diary is no longer in use.
    _alive: watch::Sender<()>,
    myself: Weak<Self>,
}

/// Collects how old the parts of one screen are.
#[derive(Default)]
pub struct Age(Mutex<Option<i64>>);

impl Age {
    fn saw(&self, at: i64) {
        let mut oldest = self.0.lock().unwrap();
        *oldest = Some(oldest.map_or(at, |oldest| oldest.min(at)));
    }

    /// When the oldest part was read, if any part came from the copy.
    pub fn updated_at(&self) -> Option<String> {
        self.0.lock().unwrap().map(iso)
    }
}

pub fn iso(at: i64) -> String {
    Local
        .timestamp_millis_opt(at)
        .single()
        .unwrap_or_else(Local::now)
        .to_rfc3339_opts(SecondsFormat::Secs, false)
}

pub fn today() -> NaiveDate {
    Local::now().date_naive()
}

impl PhoneDiary {
    /// For the phone with this id. `changes` also gets what happens here.
    pub fn new(
        folder: &Path,
        link: Arc<PhoneLink>,
        phone: &str,
        changes: broadcast::Sender<()>,
    ) -> Arc<Self> {
        let (alive, ended) = watch::channel(());
        let diary = Arc::new_cyclic(|myself| Self {
            folder: folder.into(),
            link,
            phone: phone.into(),
            copy: Copy::of(folder, phone),
            changes,
            away: Mutex::new(None),
            asking: Mutex::default(),
            looked_at: Mutex::new(None),
            tried: Mutex::new(None),
            wake: Arc::default(),
            last: Mutex::new(None),
            _alive: alive,
            myself: myself.clone(),
        });
        let quiet_work = [
            tokio::spawn(follow(diary.link.events(), diary.myself.clone())),
            tokio::spawn(keep_up(diary.myself.clone())),
        ];
        for work in quiet_work {
            let mut ended = ended.clone();
            let stop = work.abort_handle();
            tokio::spawn(async move {
                let _ = ended.changed().await;
                stop.abort();
            });
        }
        diary
    }

    pub(crate) fn changed(&self) {
        let _ = self.changes.send(());
    }

    pub(crate) fn saved_phone(&self) -> Value {
        self.link.book.find(&self.phone).unwrap_or_default()
    }

    pub fn is_connected(&self) -> bool {
        self.link.is_connected()
    }

    /// What is known about the phone now, for `state`.
    pub fn about_phone(&self) -> Value {
        let updated_at = self
            .copy
            .age(&key("get_app_state", &json!({})))
            .map(|(at, _)| iso(at));
        let phone = self.saved_phone();
        json!({
            "id": self.phone, "name": name_of(&phone), "connected": self.is_connected(), "updatedAt": updated_at,
            "saveForLater": phone["later"] == true, "waiting": self.link.later.waiting_for(&self.phone).len(),
        })
    }

    /// Makes the next screens ask the phone again.
    pub fn touch(&self, touched: Touched) {
        self.copy.touch(touched);
    }

    pub(crate) fn is_away(&self) -> Option<LinkError> {
        if self.is_connected() {
            return None;
        }
        self.away
            .lock()
            .unwrap()
            .as_ref()
            .filter(|(since, _)| since.elapsed() < REST)
            .map(|(_, error)| error.clone())
    }

    /// One of the phone's answers for a screen: new when the phone is there, else as last read.
    pub(crate) async fn read(
        &self,
        age: &Age,
        name: &str,
        args: Value,
    ) -> Result<Value, LinkError> {
        self.look_after();
        let key = key(name, &args);
        let kept = self.copy.get(&key);
        let is_connected = self.is_connected();
        if let Some((kept, is_old)) = &kept {
            if !is_connected {
                age.saw(kept.at);
                return Ok(kept.value.clone());
            }
            if !is_old {
                if !(0..FRESH).contains(&(now() - kept.at)) {
                    self.ask_quietly(name, args);
                }
                return Ok(kept.value.clone());
            }
        }
        let from_copy = |error: LinkError| match &kept {
            Some((kept, _)) if is_away(&error) => {
                age.saw(kept.at);
                Ok(kept.value.clone())
            }
            _ => Err(error),
        };
        if let Some(error) = self.is_away() {
            return from_copy(error);
        }
        let Some(diary) = self.myself.upgrade() else {
            return from_copy(LinkError::new("disconnected"));
        };
        let name = name.to_owned();
        let mut asking = tokio::spawn(async move { diary.ask(&name, args).await });
        let patience = match (kept.is_some(), is_connected) {
            (true, _) => PATIENCE,
            (false, true) => Duration::from_secs(60),
            (false, false) => FIRST_TIME,
        };
        match timeout(patience, &mut asking).await {
            Ok(Ok(Ok(answer))) => Ok(answer),
            Ok(Ok(Err(error))) => from_copy(error),
            Ok(Err(error)) => from_copy(LinkError::because("disconnected", error)),
            // It goes on, and the screen hears about it.
            Err(_) => {
                self.tell_when_done(asking);
                from_copy(LinkError::new("timeout"))
            }
        }
    }

    /// Someone looks at a screen: the quiet work goes on, or starts again.
    fn look_after(&self) {
        let before = self.looked_at.lock().unwrap().replace(Instant::now());
        let was_asleep = before.is_none_or(|before| before.elapsed() >= WATCHED_FOR);
        let has_rested = || {
            let tried = self.tried.lock().unwrap();
            tried.is_none_or(|tried| tried.elapsed() >= REST)
        };
        if was_asleep || (!self.is_connected() && has_rested()) {
            self.wake.notify_one();
        }
    }

    fn tell_when_done(&self, asking: tokio::task::JoinHandle<Result<Value, LinkError>>) {
        let diary = self.myself.clone();
        tokio::spawn(async move {
            if let (Ok(Ok(_)), Some(diary)) = (asking.await, diary.upgrade()) {
                diary.changed();
            }
        });
    }

    /// Asks the phone and keeps the answer.
    async fn ask(&self, name: &str, args: Value) -> Result<Value, LinkError> {
        // Someone else may have asked the same while this waited for its turn.
        let asked = now();
        let key = key(name, &args);
        match self.link.call_quickly(name, args).await {
            Ok(answer) => {
                *self.away.lock().unwrap() = None;
                if answer["error"] != "cancelled" {
                    self.copy.put(&key, &answer, asked);
                    self.save_soon();
                }
                Ok(answer)
            }
            Err(error) => {
                if is_away(&error) {
                    *self.away.lock().unwrap() = Some((Instant::now(), error.clone()));
                }
                Err(error)
            }
        }
    }

    fn ask_quietly(&self, name: &str, args: Value) {
        let key = key(name, &args);
        if !self.asking.lock().unwrap().insert(key.clone()) {
            return;
        }
        let (diary, name) = (self.myself.clone(), name.to_owned());
        tokio::spawn(async move {
            let Some(diary) = diary.upgrade() else { return };
            let asked = now();
            if let Ok(answer) = diary.link.call_quickly(&name, args).await
                && diary.copy.put(&key, &answer, asked)
            {
                diary.changed();
            }
            diary.asking.lock().unwrap().remove(&key);
            diary.save_soon();
        });
    }

    fn save_soon(&self) {
        const MARK: &str = "saving";
        if !self.asking.lock().unwrap().insert(MARK.into()) {
            return;
        }
        let diary = self.myself.clone();
        tokio::spawn(async move {
            sleep(Duration::from_secs(2)).await;
            let Some(diary) = diary.upgrade() else { return };
            diary.asking.lock().unwrap().remove(MARK);
            let _ = tokio::task::spawn_blocking(move || diary.copy.save()).await;
        });
    }

    /// For a command that shows one screen: connects, with a long search only when there is
    /// nothing from before to show instead.
    pub async fn refresh(&self) -> Result<(), LinkError> {
        self.link
            .connect_now(self.has_copy())
            .await
            .inspect_err(|error| {
                *self.away.lock().unwrap() = Some((Instant::now(), error.clone()));
            })?;
        self.touch(Touched::Everything);
        Ok(())
    }

    /// Whether there is something to show without the phone.
    pub fn has_copy(&self) -> bool {
        self.copy.age(&key("get_app_state", &json!({}))).is_some()
    }

    /// Writes what was read now, for a program that is about to end.
    pub fn keep(&self) {
        self.copy.save();
    }

    /// Runs an action and gives the phone's answer, or what the person can do about it.
    pub(crate) async fn run(&self, name: &str, args: Value) -> Value {
        match self.intercept(name, &args).await {
            Some(answer) => answer,
            None => self.send(name, args).await,
        }
    }

    pub(crate) async fn send(&self, name: &str, args: Value) -> Value {
        let is_read = tools::kind(name) == "read";
        let kept_key = key(name, &args);
        let touched = touched_by(name, &args);
        let result = if is_read {
            self.link.call_quickly(name, args).await
        } else {
            self.link.call(name, args).await
        };
        match result {
            Ok(answer) => {
                if !is_read && answer["ok"] != false {
                    self.touch(touched);
                    self.remember(name, &answer);
                    self.changed();
                }
                answer
            }
            Err(error) => {
                if is_read
                    && is_away(&error)
                    && let Some((kept, _)) = self.copy.get(&kept_key)
                {
                    let mut answer = kept.value;
                    answer["updated_at"] = iso(kept.at).into();
                    return answer;
                }
                if error.sent {
                    self.touch(Touched::Everything);
                }
                self.failure(&error, !is_read)
            }
        }
    }

    pub(crate) fn failure(&self, error: &LinkError, is_change: bool) -> Value {
        if !is_away(error) {
            return fail(&error.code, reasons::tell(error));
        }
        let saves = self.saved_phone()["later"] == true;
        let advice = match (is_change, saves) {
            (true, false) if error.code != "blocked" => t!(
                " To log food without your phone, turn on Save for Later under Settings → Connect to Computer on it."
            ),
            (true, true) => {
                t!(" Only new entries can wait for your phone. Changes and deletes need it.")
            }
            _ => String::new(),
        };
        fail("phone_away", reasons::tell(error) + &advice)
    }
}

pub fn is_away(error: &LinkError) -> bool {
    AWAY.contains(&error.code.as_str())
}

/// The days an action can change.
fn touched_by(name: &str, args: &Value) -> Touched {
    let is_new = name.starts_with("log_") || ["start_fast", "end_fast"].contains(&name);
    let day = if args["date"].is_null() {
        Some(today())
    } else {
        crate::copy::day(&args["date"])
    };
    match day {
        // The end of a fast also belongs to the day it started.
        Some(day) if is_new && name != "end_fast" => Touched::Day(day),
        _ => Touched::Everything,
    }
}

/// Hears from the connection when something was saved, also what had waited.
async fn follow(mut events: broadcast::Receiver<Event>, diary: Weak<PhoneDiary>) {
    loop {
        let event = match events.recv().await {
            Ok(event) => event,
            Err(broadcast::error::RecvError::Lagged(_)) => Event::Diary,
            Err(broadcast::error::RecvError::Closed) => return,
        };
        let Some(diary) = diary.upgrade() else { return };
        match event {
            Event::Diary => diary.touch(Touched::Everything),
            Event::Connection if diary.is_connected() => {
                *diary.away.lock().unwrap() = None;
                // Something may have been logged on the phone meanwhile.
                diary.touch(Touched::Day(today()));
            }
            Event::Connection | Event::Tools => {}
        }
        diary.changed();
    }
}

/// While someone looks at a screen: notices changes made on the phone, comes back when the phone
/// does, and reads recent weeks for when it is away. Otherwise it sleeps.
async fn keep_up(diary: Weak<PhoneDiary>) {
    let Some(wake) = diary.upgrade().map(|diary| diary.wake.clone()) else {
        return;
    };
    let mut asked = Instant::now();
    let mut tries = 0;
    loop {
        let Some(diary) = diary.upgrade() else { return };
        let pause = diary.keep_up(&mut asked, &mut tries).await;
        drop(diary);
        let _ = timeout(pause, wake.notified()).await;
    }
}

impl PhoneDiary {
    /// One step of the quiet work. Gives how long to rest after it.
    async fn keep_up(&self, asked_at: &mut Instant, tries: &mut usize) -> Duration {
        let looked = self
            .looked_at
            .lock()
            .unwrap()
            .map(|looked| looked.elapsed());
        let Some(looked) = looked.filter(|looked| *looked < WATCHED_FOR) else {
            return WATCHED_FOR;
        };
        if !self.is_connected() {
            // Now and then everywhere, in case the phone has a new address.
            let is_quick = *tries % LOOKS.len() != LOOKS.len() - 1;
            let found = self.link.connect_now(is_quick).await;
            *self.tried.lock().unwrap() = Some(Instant::now());
            if let Err(error) = found {
                *self.away.lock().unwrap() = Some((Instant::now(), error));
                let pause = LOOKS
                    .get(*tries)
                    .map(|seconds| Duration::from_secs(*seconds));
                *tries += 1;
                return pause.unwrap_or(SELDOM);
            }
            // The first screens after this come first.
            return Duration::from_secs(1);
        }
        *tries = 0;
        if asked_at.elapsed() >= LOOK_EVERY {
            *asked_at = Instant::now();
            let (state, asked) = (key("get_app_state", &json!({})), now());
            if let Ok(answer) = self.link.call_quickly("get_app_state", json!({})).await
                && self.copy.put(&state, &answer, asked)
            {
                self.touch(Touched::Day(today()));
                // This one is new already.
                self.copy.put(&state, &answer, now() + 1);
                self.changed();
            }
            self.save_soon();
        }
        if looked < Duration::from_secs(1) {
            return Duration::from_secs(1);
        }
        match self.next_to_fill() {
            Some((name, args)) => match self.ask(name, args).await {
                Ok(_) => FILL_PAUSE,
                Err(_) => LOOK_EVERY,
            },
            None => LOOK_EVERY.saturating_sub(asked_at.elapsed()),
        }
    }
}

impl PhoneDiary {
    /// The next answer to read ahead: nothing that was read in the last hours.
    fn next_to_fill(&self) -> Option<(&'static str, Value)> {
        let (today, now) = (today(), now());
        let is_missing = |name: &str, args: &Value| {
            self.copy
                .age(&key(name, args))
                .is_none_or(|(at, is_old)| is_old || now - at > FILLED_AGAIN_AFTER)
        };
        let has = |name: &str| self.link.tools.has(name);
        let mut wanted = Vec::new();
        for name in [
            "get_app_state",
            "get_settings",
            "get_insights",
            "get_saved_foods",
            "get_data_summary",
            "get_body_measurements",
        ] {
            wanted.push((name, json!({})));
        }
        let start = today - chrono::Days::new(FILL_DAYS as u64);
        for month in crate::ranges::months(start, today) {
            wanted.push(("get_nutrition_totals", month.args()));
            if has("get_workout_history") {
                wanted.push(("get_workout_history", month.args()));
                wanted.push(("get_workout_plans", month.args()));
            }
        }
        for half in crate::ranges::halves(start, today) {
            wanted.push(("get_water_history", half.args()));
            wanted.push(("get_fasting_history", half.args()));
            wanted.push(("list_entries", half.with("kind", "weight")));
            wanted.push(("list_entries", half.with("kind", "body_fat")));
        }
        let with_food = self.days_with_food(start, today);
        for day in start
            .iter_days()
            .take_while(|day| *day <= today)
            .collect::<Vec<_>>()
            .into_iter()
            .rev()
        {
            if day == today || with_food.contains(&day) {
                wanted.push(("get_food_entries", crate::ranges::Range::day(day).args()));
            }
        }
        for week in crate::ranges::weeks(start, today).into_iter().rev() {
            wanted.push(("list_entries", week.with("kind", "water")));
        }
        wanted
            .into_iter()
            .find(|(name, args)| has(name) && is_missing(name, args))
    }

    fn days_with_food(&self, from: NaiveDate, to: NaiveDate) -> HashSet<NaiveDate> {
        let months = crate::ranges::months(from, to).into_iter();
        let answers =
            months.filter_map(|month| self.copy.get(&key("get_nutrition_totals", &month.args())));
        answers
            .flat_map(|(kept, _)| kept.value["days"].as_array().cloned().unwrap_or_default())
            .filter_map(|day| crate::copy::day(&day["date"]))
            .collect()
    }
}

#[async_trait]
impl Diary for PhoneDiary {
    fn kind(&self) -> DiaryKind {
        DiaryKind::Phone
    }

    async fn call(&self, name: &str, args: Value) -> Value {
        self.run(name, args).await
    }

    async fn view(&self, name: &str, args: Value) -> Value {
        crate::views::view(self, name, &args).await
    }

    async fn act(&self, name: &str, args: Value) -> Value {
        crate::acts::act(self, name, args).await
    }

    async fn add_photo(&self, _: Photo) -> Value {
        fail(
            "unsupported",
            t!(
                "Photos can't be added to your phone's diary from this computer. The food itself can."
            ),
        )
    }

    async fn photo(&self, _: &str) -> Option<Photo> {
        None
    }

    fn changes(&self) -> broadcast::Receiver<()> {
        self.changes.subscribe()
    }
}

/// The local time of something, as the screens want it.
pub fn at(day: NaiveDate, time: &str) -> Option<DateTime<Local>> {
    let time = chrono::NaiveTime::parse_from_str(time, "%H:%M").ok()?;
    Local.from_local_datetime(&day.and_time(time)).earliest()
}

pub(crate) fn id_in_use(link: &PhoneLink) -> Option<String> {
    link.book.first().map(|phone| id_of(&phone).to_owned())
}
