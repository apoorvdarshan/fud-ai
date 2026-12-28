//! The diary and the AI of Fud AI for the worker of the extension. It answers what the page asks
//! for, like `crates/web/src/api.rs` does for a browser. `page/worker.js` is the other side.
#![cfg(target_family = "wasm")]
use std::{
    cell::RefCell,
    collections::HashMap,
    path::{Path, PathBuf},
    sync::Arc,
};

use base64::{Engine as _, engine::general_purpose::STANDARD};
use fud_core::browser::{self, Browser};
use fud_types::{
    AiEvent, Assistant, Diary, FoodRequest, Photo, Value, fail, json,
    platform::kept::{self, Save},
    t,
};
use futures::future::{AbortHandle, Abortable};
use js_sys::{Array, Function, Uint8Array};
use serde::Deserialize;
use tokio::sync::{broadcast, mpsc};
use wasm_bindgen::prelude::*;

const MOST_PHOTOS: usize = 8;

/// What the browser kept, handed over one by one.
#[wasm_bindgen]
pub struct Saved(browser::Saved);

#[wasm_bindgen]
impl Saved {
    #[wasm_bindgen(constructor)]
    #[allow(clippy::new_without_default)]
    pub fn new() -> Saved {
        kept::reset();
        Saved(browser::Saved::default())
    }

    pub fn row(&mut self, kind: String, id: String, data: String) {
        self.0.row(kind, id, data);
    }

    pub fn undo(&mut self, data: &str) -> bool {
        self.0.undo(data)
    }

    pub fn file(&mut self, name: &str, data: Vec<u8>) {
        kept::lend(name, data);
    }

    pub fn open(self) -> Result<Engine, JsError> {
        let ai =
            fud_assistant::open(Path::new("")).map_err(|error| JsError::new(&error.to_string()))?;
        let browser = self.0.open();
        let diary = browser.diary();
        Ok(Engine {
            changes: RefCell::new(diary.changes()),
            browser: RefCell::new(browser),
            diary,
            ai,
            running: RefCell::default(),
        })
    }
}

/// Looks once a day for a newer list of AI models. Never ends, so the worker starts it once.
#[wasm_bindgen(js_name = keepModelsFresh)]
pub fn keep_models_fresh() {
    wasm_bindgen_futures::spawn_local(fud_assistant::keep_models_fresh(PathBuf::new()));
}

#[wasm_bindgen]
pub struct Engine {
    browser: RefCell<Browser>,
    diary: Arc<dyn Diary>,
    ai: Arc<dyn Assistant>,
    changes: RefCell<broadcast::Receiver<()>>,
    /// Long answers that can be stopped, by the number the page gave them.
    running: RefCell<HashMap<u32, AbortHandle>>,
}

#[derive(Deserialize)]
struct Ask {
    name: String,
    #[serde(default)]
    args: Value,
}

#[derive(Deserialize)]
struct AiAsk {
    method: String,
    #[serde(default)]
    args: Value,
}

#[derive(Deserialize)]
struct SentPhoto {
    data: String,
    #[serde(default, rename = "type")]
    mime: String,
}

#[derive(Deserialize)]
struct FoodAsk {
    text: Option<String>,
    #[serde(default)]
    photos: Vec<SentPhoto>,
    kind: Option<String>,
    #[serde(default)]
    context: Value,
}

#[derive(Deserialize)]
struct CoachAsk {
    messages: Value,
}

fn object(args: Value) -> Value {
    if args.is_object() { args } else { json!({}) }
}

fn bad_request() -> Value {
    fail("bad_request", t!("Fud AI didn't understand that request."))
}

/// By its first bytes, whatever it was called.
fn is_picture(data: &[u8]) -> bool {
    data.starts_with(&[0xff, 0xd8, 0xff])
        || data.starts_with(b"\x89PNG")
        || (data.starts_with(b"RIFF") && data.get(8..12) == Some(b"WEBP"))
}

fn decode(sent: &SentPhoto) -> Option<Photo> {
    let (_, data) = sent.data.rsplit_once("base64,").unwrap_or(("", &sent.data));
    let data = STANDARD.decode(data).ok()?;
    // The mime is only a name; the picture itself is read and made anew before it is sent.
    is_picture(&data).then(|| Photo {
        data,
        mime: sent.mime.clone(),
    })
}

fn line(event: &AiEvent) -> String {
    serde_json::to_string(event).unwrap_or_default() + "\n"
}

/// The last line of a long answer.
fn end(result: Value) -> String {
    line(&if result["ok"] == json!(false) {
        AiEvent::Error {
            code: result["error"].as_str().unwrap_or("failed").into(),
            message: result["message"].as_str().unwrap_or_default().into(),
        }
    } else {
        AiEvent::Done { result }
    })
}

#[wasm_bindgen]
impl Engine {
    /// `view`, `call`, `act` and `ai`, with and giving JSON.
    pub async fn ask(&self, path: &str, body: &str) -> String {
        let answer = if path == "ai" {
            match serde_json::from_str(body) {
                Ok(ask) => self.ask_ai(ask).await,
                Err(_) => bad_request(),
            }
        } else {
            match serde_json::from_str(body) {
                Ok(ask) => self.ask_diary(path, ask).await,
                Err(_) => bad_request(),
            }
        };
        answer.to_string()
    }

    async fn ask_diary(&self, path: &str, Ask { name, args }: Ask) -> Value {
        let args = object(args);
        match path {
            "view" => {
                let mut answer = self.diary.view(&name, args).await;
                if name == "state" && answer["ok"] == json!(true) {
                    answer["ai"] = self.ai.status().await;
                    answer["version"] = env!("CARGO_PKG_VERSION").into();
                }
                answer
            }
            "call" => self.diary.call(&name, args).await,
            "act" => self.diary.act(&name, args).await,
            _ => bad_request(),
        }
    }

    async fn ask_ai(&self, AiAsk { method, args }: AiAsk) -> Value {
        let text = |name: &str| args[name].as_str().unwrap_or_default().to_owned();
        match method.as_str() {
            "providers" => self.ai.providers().await,
            "status" => self.ai.status().await,
            "connect" => self.ai.connect(object(args)).await,
            "disconnect" => self.ai.disconnect(&text("provider")).await,
            "use" => self.ai.choose(object(args)).await,
            "refineFood" => {
                let food = args["food"].clone();
                self.ai.refine_food(food, &text("instruction")).await
            }
            "lookupBarcode" => self.ai.lookup_barcode(&text("code")).await,
            "estimateWorkout" => {
                let (session, profile) = (args["session"].clone(), args["profile"].clone());
                self.ai.estimate_workout(session, profile).await
            }
            _ => fail("unknown_method", t!("Fud AI can't do that.")),
        }
    }

    /// `food` and `coach`: every event is a line of JSON for `on_line`. The last one, `done` or
    /// `error`, is the answer, so what was changed can be saved first. Empty when it was stopped.
    pub async fn stream(&self, number: u32, path: &str, body: &str, on_line: Function) -> String {
        let (stop, stopped) = AbortHandle::new_pair();
        self.running.borrow_mut().insert(number, stop);
        let (sender, mut events) = mpsc::channel(64);
        let run = async {
            match path {
                "food" => self.food(body, sender).await,
                "coach" => match serde_json::from_str(body) {
                    Ok(CoachAsk { messages }) => {
                        self.ai.coach(self.diary.clone(), messages, sender).await
                    }
                    Err(_) => bad_request(),
                },
                _ => bad_request(),
            }
        };
        let forward = async {
            while let Some(event) = events.recv().await {
                // The answer itself says how it ended.
                if !matches!(event, AiEvent::Done { .. } | AiEvent::Error { .. }) {
                    let _ = on_line.call1(&JsValue::NULL, &line(&event).into());
                }
            }
        };
        let work = async { tokio::join!(run, forward).0 };
        let result = Abortable::new(work, stopped).await;
        self.running.borrow_mut().remove(&number);
        result.map(end).unwrap_or_default()
    }

    pub fn stop(&self, number: u32) {
        if let Some(running) = self.running.borrow_mut().remove(&number) {
            running.abort();
        }
    }

    async fn food(&self, body: &str, events: mpsc::Sender<AiEvent>) -> Value {
        let Ok(ask) = serde_json::from_str::<FoodAsk>(body) else {
            return bad_request();
        };
        let text = ask.text.filter(|text| !text.trim().is_empty());
        let photos: Option<Vec<Photo>> = ask.photos.iter().map(decode).collect();
        let Some(photos) = photos else {
            return fail(
                "bad_request",
                t!("That photo can't be read. Use a JPEG, PNG or WebP."),
            );
        };
        if photos.is_empty() && text.is_none() {
            return fail("bad_request", t!("Say what you ate or add a photo."));
        }
        if photos.len() > MOST_PHOTOS {
            return fail("bad_request", t!("Add up to {MOST_PHOTOS} photos."));
        }
        let request = FoodRequest {
            text,
            photos,
            kind: ask.kind.unwrap_or_else(|| "auto".into()),
            context: ask.context,
        };
        self.ai.analyze_food(request, Some(events)).await
    }

    pub async fn transcribe(&self, data: Vec<u8>, mime: &str, language: Option<String>) -> String {
        let is_sound = mime.starts_with("audio/") || mime.starts_with("video/");
        if data.is_empty() || !is_sound {
            return fail("bad_request", t!("No sound was recorded.")).to_string();
        }
        let answer = self.ai.transcribe(data, mime, language.as_deref()).await;
        answer.to_string()
    }

    #[wasm_bindgen(js_name = addPhoto)]
    pub async fn add_photo(&self, data: Vec<u8>) -> String {
        if !is_picture(&data) {
            let message = t!("That photo can't be read. Use a JPEG, PNG or WebP.");
            return fail("bad_request", message).to_string();
        }
        let mime = String::new();
        self.diary.add_photo(Photo { data, mime }).await.to_string()
    }

    /// Where a service, or every connected one, is asked. The browser has to allow these.
    pub fn addresses(&self, provider: Option<String>, given: Option<String>) -> Vec<String> {
        fud_assistant::addresses(Path::new(""), provider.as_deref(), given.as_deref())
    }

    pub fn tick(&self) {
        self.browser.borrow_mut().tick();
    }

    /// Whether the diary changed since the last time this was asked.
    #[wasm_bindgen(js_name = hasNews)]
    pub fn has_news(&self) -> bool {
        use broadcast::error::TryRecvError;
        let mut changes = self.changes.borrow_mut();
        let mut has_news = false;
        while !matches!(
            changes.try_recv(),
            Err(TryRecvError::Empty | TryRecvError::Closed)
        ) {
            has_news = true;
        }
        has_news
    }

    /// What has to be saved now, in this order.
    #[wasm_bindgen(js_name = takeSaves)]
    pub fn take_saves(&self) -> Array {
        let bytes = |data: Vec<u8>| Uint8Array::from(data.as_slice()).into();
        let or_null = |data: Option<JsValue>| data.unwrap_or(JsValue::NULL);
        let list = kept::take().into_iter().map(|save| match save {
            Save::Row { kind, id, data } => Array::of4(
                &"row".into(),
                &kind.into(),
                &id.into(),
                &or_null(data.map(Into::into)),
            ),
            Save::Undo { seq, data } => Array::of3(
                &"undo".into(),
                &(seq as f64).into(),
                &or_null(data.map(Into::into)),
            ),
            Save::File { name, data } => {
                Array::of3(&"file".into(), &name.into(), &or_null(data.map(bytes)))
            }
            Save::Photo { id, data } => Array::of3(&"photo".into(), &id.into(), &bytes(data)),
            Save::NoPhotos => Array::of1(&"no-photos".into()),
        });
        list.collect()
    }

    #[wasm_bindgen(js_name = photosInUse)]
    pub fn photos_in_use(&self) -> Vec<String> {
        self.browser.borrow().photos_in_use()
    }

    /// Photos for a backup, which are not in memory otherwise.
    #[wasm_bindgen(js_name = lendPhoto)]
    pub fn lend_photo(&self, id: &str, data: Vec<u8>) {
        kept::lend(&format!("{id}.jpg"), data);
    }

    #[wasm_bindgen(js_name = giveBackPhoto)]
    pub fn give_back_photo(&self, id: &str) {
        kept::give_back(&format!("{id}.jpg"));
    }
}
