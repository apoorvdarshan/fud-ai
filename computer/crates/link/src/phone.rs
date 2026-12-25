//! The phones this computer may use, and the open connection to one of them.
use std::{
    path::{Path, PathBuf},
    sync::{
        Arc, Mutex, Weak,
        atomic::{AtomicBool, Ordering},
    },
    time::Duration,
};

use chrono::Local;
use fud_types::{Value, json, t};
use tokio::{
    net::TcpStream,
    sync::{broadcast, watch},
    time::{Instant, sleep, timeout},
};
use uuid::Uuid;

use crate::{
    discover::{Place, find_everywhere, is_blocked, is_tailscale},
    files::{read_json, write_privately},
    later::{LaterList, dated},
    reasons::AWAY,
    secure::{LinkError, Pairing, Result, Wire, start_pairing, start_session, text_of},
    tools::PhoneTools,
};

/// A little longer than the phone waits for the person to answer.
const CALL_TIMEOUT: Duration = Duration::from_secs(55);
/// How often to look for the phone while something waits for it. Each look that finds nothing
/// makes the next ones rarer, up to a minute.
const LOOK_EVERY: Duration = Duration::from_secs(5);
const RAREST: u32 = 12;
/// After a call, this long it also looks whether the person turned on Save for Later meanwhile.
const ASK_AGAIN: Duration = Duration::from_secs(600);
/// A connection nobody used for this long is closed. The phone takes only a few at a time.
const IDLE: Duration = Duration::from_secs(120);
/// A connection used this recently is still there.
const FRESH: Duration = Duration::from_secs(5);

/// `phones.json`: `{ phones: [{ id, secret, phone, address, tailscale, later }] }`, the most
/// recently used first. The older program reads and writes the same file.
pub struct PhoneBook {
    file: PathBuf,
}

impl PhoneBook {
    pub fn new(folder: &Path) -> Self {
        Self {
            file: folder.join("phones.json"),
        }
    }

    pub fn all(&self) -> Vec<Value> {
        let phones = read_json(&self.file)["phones"]
            .as_array()
            .cloned()
            .unwrap_or_default();
        phones.into_iter().filter(Value::is_object).collect()
    }

    /// The phone in use.
    pub fn first(&self) -> Option<Value> {
        self.all().into_iter().next()
    }

    pub fn find(&self, id: &str) -> Option<Value> {
        self.all().into_iter().find(|phone| phone["id"] == id)
    }

    pub fn put_first(&self, phone: Value) -> Result<()> {
        let others = self
            .all()
            .into_iter()
            .filter(|other| other["id"] != phone["id"]);
        self.save([phone.clone()].into_iter().chain(others).collect())
    }

    /// Keeps its place in the list.
    pub fn update(&self, phone: &Value) -> Result<()> {
        let mut phones = self.all();
        match phones.iter_mut().find(|known| known["id"] == phone["id"]) {
            Some(known) if known != phone => known.clone_from(phone),
            _ => return Ok(()),
        }
        self.save(phones)
    }

    pub fn remove(&self, id: &str) -> Result<()> {
        self.save(
            self.all()
                .into_iter()
                .filter(|phone| phone["id"] != id)
                .collect(),
        )
    }

    fn save(&self, phones: Vec<Value>) -> Result<()> {
        let text = serde_json::to_string_pretty(&json!({ "phones": phones })).unwrap_or_default();
        write_privately(&self.file, &text).map_err(|error| LinkError::because("no_folder", error))
    }
}

/// The saved id of a phone.
pub fn id_of(phone: &Value) -> &str {
    phone["id"].as_str().unwrap_or_default()
}

/// What the phone calls itself.
pub fn name_of(phone: &Value) -> &str {
    phone["phone"].as_str().unwrap_or("Phone")
}

async fn open_wire(place: &Place) -> Result<Wire> {
    // Tailscale may first have to find a way between two networks.
    let patience = Duration::from_secs(if is_tailscale(&place.host) { 5 } else { 3 });
    match timeout(
        patience,
        TcpStream::connect((place.host.as_str(), place.port)),
    )
    .await
    {
        Ok(Ok(socket)) => Ok(Wire::new(socket)),
        Ok(Err(error)) => Err(LinkError::because("unreachable", error)),
        Err(_) => Err(LinkError::because("unreachable", "No answer")),
    }
}

/// The reason to give when no phone answered.
async fn no_phone(error: LinkError) -> LinkError {
    let is_missing = ["not_found", "unreachable"].contains(&error.code.as_str());
    if is_missing
        && tokio::task::spawn_blocking(is_blocked)
            .await
            .unwrap_or(false)
    {
        LinkError::new("blocked")
    } else {
        error
    }
}

/// What this computer calls itself on the phone.
fn computer_name() -> String {
    let name = hostname::get()
        .unwrap_or_default()
        .to_string_lossy()
        .into_owned();
    let name: String = name
        .strip_suffix(".local")
        .unwrap_or(&name)
        .chars()
        .take(40)
        .collect();
    if name.is_empty() {
        t!("Computer")
    } else {
        name
    }
}

/// What happened with the phone, for whoever shows it.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Event {
    /// The phone has another list of actions.
    Tools,
    /// Connected, or not any more.
    Connection,
    /// Something was saved on the phone, or kept for later.
    Diary,
}

/// How the looks for a phone that is away went.
#[derive(Default)]
struct Looks {
    count: u32,
    /// How many times `LOOK_EVERY` lie between two looks now, and how many of them are left.
    pause: u32,
    skip: u32,
    last_call: Option<Instant>,
}

struct Connection {
    wire: Wire,
    phone: Value,
    last_used: Instant,
}

pub struct PhoneLink {
    pub book: PhoneBook,
    pub later: LaterList,
    pub tools: PhoneTools,
    events: broadcast::Sender<Event>,
    /// Calls wait for each other, as they do on the phone.
    turn: tokio::sync::Mutex<Option<Connection>>,
    /// The open connection's phone, and whether it closed.
    open: Mutex<Option<(String, watch::Receiver<bool>)>>,
    pairing: Mutex<Option<(Place, Pairing)>>,
    last_call: Mutex<Option<Instant>>,
    is_watching: AtomicBool,
    myself: Weak<Self>,
}

impl PhoneLink {
    pub fn new(folder: &Path) -> Arc<Self> {
        Arc::new_cyclic(|myself| Self {
            book: PhoneBook::new(folder),
            later: LaterList::new(folder.join("later")),
            tools: PhoneTools::new(folder),
            events: broadcast::channel(32).0,
            turn: tokio::sync::Mutex::new(None),
            open: Mutex::new(None),
            pairing: Mutex::new(None),
            last_call: Mutex::new(None),
            is_watching: AtomicBool::new(false),
            myself: myself.clone(),
        })
    }

    pub fn events(&self) -> broadcast::Receiver<Event> {
        self.events.subscribe()
    }

    fn tell(&self, event: Event) {
        let _ = self.events.send(event);
    }

    /// Whether the phone in use is connected right now.
    pub fn is_connected(&self) -> bool {
        let in_use = self.book.first();
        let open = self.open.lock().unwrap();
        match (&*open, in_use) {
            (Some((id, closed)), Some(phone)) => !*closed.borrow() && id == id_of(&phone),
            _ => false,
        }
    }

    pub fn is_pairing(&self) -> bool {
        self.pairing.lock().unwrap().is_some()
    }

    /// Starts approval on the phone that has its Connect to Computer page open. Gives the code.
    pub async fn pair(&self, address: Option<&str>) -> Result<String> {
        *self.pairing.lock().unwrap() = None;
        let places = match address.map(str::trim).filter(|address| !address.is_empty()) {
            Some(address) => vec![Place::parse(address)?],
            None => find_everywhere().await,
        };
        let mut failure = LinkError::new("not_found");
        for place in places {
            let started = async { start_pairing(open_wire(&place).await?, &computer_name()).await };
            match started.await {
                Ok(pairing) => {
                    let code = pairing.code.clone();
                    *self.pairing.lock().unwrap() = Some((place, pairing));
                    return Ok(code);
                }
                // Another phone may be the one with the page open, so keep the most useful reason.
                Err(error) if failure.code == "not_found" || error.code == "busy" => {
                    failure = error
                }
                Err(_) => {}
            }
        }
        Err(no_phone(failure).await)
    }

    /// Waits for the person to tap Allow, then connects.
    pub async fn finish_pairing(&self) -> Result<Value> {
        let (place, pairing) = self
            .pairing
            .lock()
            .unwrap()
            .take()
            .ok_or_else(|| LinkError::new("not_started"))?;
        let mut phone = pairing.answer(CALL_TIMEOUT).await?;
        phone["address"] = place.to_json();
        self.book.put_first(phone)?;
        self.disconnect().await;
        self.connect().await
    }

    /// Runs one action on the phone. Something logged while the phone is away waits for it, if the
    /// person turned on Save for Later there. It finishes also when nobody waits for the answer.
    pub async fn call(&self, name: &str, args: Value) -> Result<Value> {
        self.run(name, args, None, false).await
    }

    /// The same without a long search when the phone isn't where it was before.
    pub async fn call_quickly(&self, name: &str, args: Value) -> Result<Value> {
        self.run(name, args, None, true).await
    }

    /// The same, for something that must be saved once, however often it is sent. It never waits.
    pub async fn call_once(&self, key: &str, name: &str, args: Value) -> Result<Value> {
        self.run(name, args, Some(key.into()), false).await
    }

    async fn run(
        &self,
        name: &str,
        args: Value,
        once: Option<String>,
        is_quick: bool,
    ) -> Result<Value> {
        let Some(link) = self.myself.upgrade() else {
            return Err(LinkError::new("disconnected"));
        };
        let name = name.to_owned();
        let running = tokio::spawn(async move {
            let result = link.call_in_turn(&name, args, once, is_quick).await;
            let may_have_changed = match &result {
                Ok(answer) => answer["ok"] != false,
                Err(error) => error.sent,
            };
            if may_have_changed && crate::tools::kind(&name) != "read" {
                link.tell(Event::Diary);
            }
            result
        });
        running
            .await
            .unwrap_or_else(|error| Err(LinkError::because("failed", error)))
    }

    async fn call_in_turn(
        &self,
        name: &str,
        args: Value,
        once: Option<String>,
        is_quick: bool,
    ) -> Result<Value> {
        let mut turn = self.turn.lock().await;
        *self.last_call.lock().unwrap() = Some(Instant::now());
        let can_wait = once.is_none() && name.starts_with("log_");
        let key = once.or_else(|| can_wait.then(|| Uuid::new_v4().to_string()));
        let phone = self.book.first();
        let waits = can_wait && phone.as_ref().is_some_and(|phone| phone["later"] == true);
        let mut params = json!({ "name": name, "arguments": args });
        if let Some(key) = &key {
            params["key"] = key.as_str().into();
        }
        let result = async {
            // What can wait doesn't need a long search first.
            self.connect_in_turn(&mut turn, phone, waits || is_quick)
                .await?;
            request(&mut turn, "call", Some(params), CALL_TIMEOUT).await
        };
        let error = match result.await {
            Ok(answer) => return Ok(answer),
            Err(error) => error,
        };
        // Read again: connecting may have learnt that Save for Later was turned on or off.
        let phone = self.book.first();
        match (key, phone) {
            (Some(key), Some(phone))
                if can_wait && phone["later"] == true && AWAY.contains(&error.code.as_str()) =>
            {
                let args = dated(&args, &self.tools.properties(name), Local::now());
                self.later
                    .add(&key, id_of(&phone), name, args)
                    .map_err(|error| LinkError::because("no_folder", error))?;
                Ok(json!({
                    "ok": true, "saved_for_later": true, "waiting": self.later.waiting_for(id_of(&phone)).len(),
                    "message": t!("Not in the diary yet, because Fud AI isn't open on {}. This computer keeps it and adds it when Fud AI is open there again.", name_of(&phone)),
                }))
            }
            _ => Err(error),
        }
    }

    /// Makes sure there is a live connection to the phone in use.
    pub async fn connect(&self) -> Result<Value> {
        self.connect_now(false).await
    }

    /// `is_quick` tries only the addresses the phone had before.
    pub async fn connect_now(&self, is_quick: bool) -> Result<Value> {
        let mut turn = self.turn.lock().await;
        self.connect_in_turn(&mut turn, self.book.first(), is_quick)
            .await?;
        Ok(turn
            .as_ref()
            .map(|open| open.phone.clone())
            .unwrap_or_default())
    }

    /// Waits for what the phone is doing now.
    pub async fn disconnect(&self) {
        *self.turn.lock().await = None;
        self.tell(Event::Connection);
    }

    /// While something waits for a phone, or may soon, looks every few seconds whether Fud AI is open there.
    pub fn watch(&self) {
        if self.is_watching.swap(true, Ordering::SeqCst) {
            return;
        }
        let link = self.myself.clone();
        tokio::spawn(async move {
            let mut looks = Looks::default();
            loop {
                sleep(LOOK_EVERY).await;
                let Some(link) = link.upgrade() else { return };
                link.look(&mut looks).await;
            }
        });
    }

    async fn look(&self, looks: &mut Looks) {
        // A running call means the phone is there.
        let Ok(mut turn) = self.turn.try_lock() else {
            return;
        };
        let is_idle = |open: &Connection| !open.wire.is_open() || open.last_used.elapsed() > IDLE;
        if turn.as_ref().is_some_and(is_idle) {
            *turn = None;
            self.tell(Event::Connection);
        }
        let mut wanted: Vec<String> = self
            .later
            .waiting()
            .iter()
            .map(|item| item.text("phone").to_owned())
            .collect();
        let is_waiting = !wanted.is_empty();
        let last_call = *self.last_call.lock().unwrap();
        let was_used = last_call.is_some_and(|call| call.elapsed() < ASK_AGAIN);
        if let Some(phone) = self.book.first()
            && phone["later"] != true
            && turn.is_none()
            && was_used
        {
            wanted.push(id_of(&phone).into());
        }
        if wanted.is_empty() {
            return;
        }
        if std::mem::replace(&mut looks.last_call, last_call) != last_call {
            *looks = Looks {
                last_call,
                ..Looks::default()
            };
        }
        if looks.skip > 0 {
            looks.skip -= 1;
            return;
        }
        let was_open = turn.is_some();
        looks.count += u32::from(is_waiting);
        // Now and then everywhere, in case the phone has a new address.
        let is_quick = !is_waiting || !looks.count.is_multiple_of(4);
        let mut found = false;
        for phone in self.book.all() {
            if wanted.iter().any(|id| id == id_of(&phone)) {
                let result = self.connect_in_turn(&mut turn, Some(phone), is_quick).await;
                found |= result.is_ok();
            }
        }
        looks.pause = if found {
            1
        } else {
            (looks.pause * 2).clamp(1, RAREST)
        };
        looks.skip = looks.pause - 1;
        if !was_open && turn.take().is_some() {
            self.tell(Event::Connection);
        }
    }

    async fn connect_in_turn(
        &self,
        turn: &mut Option<Connection>,
        phone: Option<Value>,
        is_quick: bool,
    ) -> Result<()> {
        let phone = phone.ok_or_else(|| LinkError::new("not_paired"))?;
        self.open(turn, &phone, is_quick).await?;
        for item in self.later.waiting_for(id_of(&phone)) {
            let params = json!({ "name": item.text("name"), "arguments": item.saved["arguments"], "key": item.text("key") });
            let result = request(turn, "call", Some(params), CALL_TIMEOUT).await;
            let result = result.map_err(|error| LinkError {
                sent: false,
                ..error
            })?;
            if result["ok"] != false {
                self.later.remove(&item);
                self.tell(Event::Diary);
            } else if result["error"] == "cancelled" {
                return Ok(());
            } else {
                let reason = if result["message"].is_null() {
                    &result["error"]
                } else {
                    &result["message"]
                };
                self.later.fail(&item, &text_of(reason));
            }
        }
        Ok(())
    }

    async fn open(
        &self,
        turn: &mut Option<Connection>,
        phone: &Value,
        is_quick: bool,
    ) -> Result<()> {
        if let Some(open) = turn
            && open.wire.is_open()
            && open.phone["id"] == phone["id"]
        {
            // The phone may have been locked or left the Wi-Fi without saying so.
            if open.last_used.elapsed() < FRESH
                || request(turn, "ping", None, Duration::from_secs(3))
                    .await
                    .is_ok()
            {
                return Ok(());
            }
        }
        *turn = None;
        let mut failure = LinkError::new("not_found");
        let mut known: Vec<Place> = [&phone["address"], &phone["tailscale"]]
            .into_iter()
            .filter_map(Place::from_json)
            .collect();
        known.dedup();
        for place in known {
            if self.attempt(turn, phone, &place, &mut failure).await {
                return Ok(());
            }
        }
        if is_quick {
            return Err(failure);
        }
        // Another phone of this person answers too, but doesn't know this approval.
        let others = self
            .book
            .all()
            .into_iter()
            .filter(|other| other["id"] != phone["id"]);
        let others: Vec<Place> = others
            .flat_map(|other| {
                [
                    Place::from_json(&other["address"]),
                    Place::from_json(&other["tailscale"]),
                ]
            })
            .flatten()
            .collect();
        for place in find_everywhere().await {
            if !others.contains(&place) && self.attempt(turn, phone, &place, &mut failure).await {
                return Ok(());
            }
        }
        Err(no_phone(failure).await)
    }

    async fn attempt(
        &self,
        turn: &mut Option<Connection>,
        phone: &Value,
        place: &Place,
        failure: &mut LinkError,
    ) -> bool {
        let connected = async {
            let mut wire = open_wire(place).await?;
            start_session(&mut wire, id_of(phone), &phone["secret"]).await?;
            let closed = wire.closed();
            *turn = Some(Connection {
                wire,
                phone: phone.clone(),
                last_used: Instant::now(),
            });
            let hello = request(turn, "hello", None, Duration::from_secs(4)).await?;
            let tailscale = hello["tailscale"].as_str().map(Place::parse).transpose()?;
            let mut phone = phone.clone();
            if !hello["phone"].is_null() {
                phone["phone"] = text_of(&hello["phone"]).into();
            }
            phone["address"] = place.to_json();
            phone["tailscale"] = tailscale.map(|place| place.to_json()).unwrap_or_default();
            phone["later"] = (hello["later"] == true).into();
            for field in ["app", "platform"] {
                if hello[field].is_string() {
                    phone[field] = hello[field].clone();
                }
            }
            self.book.update(&phone)?;
            if let Some(open) = turn {
                open.phone.clone_from(&phone);
            }
            if self.tools.take(&hello["tools"]) {
                self.tell(Event::Tools);
            }
            *self.open.lock().unwrap() = Some((id_of(&phone).into(), closed.clone()));
            self.notice_closing(closed, id_of(&phone).into());
            self.tell(Event::Connection);
            Ok(())
        };
        match connected.await {
            Ok(()) => true,
            Err(error) => {
                let error: LinkError = error;
                *turn = None;
                if error.code != "unreachable" {
                    *failure = error;
                }
                false
            }
        }
    }

    /// The phone also closes the connection when its switches change, so ask again what they are.
    fn notice_closing(&self, mut closed: watch::Receiver<bool>, id: String) {
        let link = self.myself.clone();
        tokio::spawn(async move {
            // An error means this computer closed it.
            if closed.wait_for(|is_closed| *is_closed).await.is_err() {
                return;
            }
            if let Some(link) = link.upgrade() {
                link.tell(Event::Connection);
            }
            sleep(Duration::from_secs(1)).await;
            let Some(link) = link.upgrade() else { return };
            let mut turn = link.turn.lock().await;
            if let Some(phone) = link.book.find(&id)
                && !turn.as_ref().is_some_and(|open| open.wire.is_open())
            {
                let _ = link.connect_in_turn(&mut turn, Some(phone), true).await;
            }
        });
    }
}

/// One question to the connected phone. Any failure closes the connection, because a late answer
/// would be taken for the next one.
async fn request(
    turn: &mut Option<Connection>,
    method: &str,
    params: Option<Value>,
    patience: Duration,
) -> Result<Value> {
    // Taken out while it is in use, so it is also closed when this is cancelled.
    let Some(mut open) = turn.take().filter(|open| open.wire.is_open()) else {
        return Err(LinkError::new("disconnected"));
    };
    let id = Uuid::new_v4().as_u128() as u32;
    let mut message = json!({ "id": id, "method": method });
    if let Some(params) = params {
        message["params"] = params;
    }
    let answered = async {
        open.wire.send(&message).await?;
        let reply = open.wire.receive(patience).await?;
        if reply["id"] != id {
            return Err(LinkError::new("bad_message"));
        }
        if !reply["error"].is_null() {
            return Err(LinkError::new(&text_of(&reply["error"])));
        }
        Ok(if reply["result"].is_null() {
            json!({})
        } else {
            reply["result"].clone()
        })
    };
    match answered.await {
        Ok(result) => {
            open.last_used = Instant::now();
            *turn = Some(open);
            Ok(result)
        }
        Err(error) => Err(LinkError {
            sent: method == "call",
            ..error
        }),
    }
}
