//! What the parts of Fud AI on the computer agree on. See CONTRACT.md for the JSON inside `Value`.
pub mod platform;

use std::{path::PathBuf, sync::Arc};

use async_trait::async_trait;
use serde::{Deserialize, Serialize};
pub use serde_json::{Value, json};
use tokio::sync::{broadcast, mpsc};

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum DiaryKind {
    Computer,
    Phone,
}

/// The computer's own diary, the phone's, or the one in use now. Every answer is
/// `{"ok":true,…}` or `{"ok":false,"error":"code","message":"for the person"}`.
#[async_trait]
pub trait Diary: Send + Sync {
    fn kind(&self) -> DiaryKind;
    /// One of the 43 actions of `tools.json`, with the phone's names, arguments and answers.
    async fn call(&self, name: &str, args: Value) -> Value;
    /// What a screen shows.
    async fn view(&self, name: &str, args: Value) -> Value;
    /// Actions only the computer has.
    async fn act(&self, name: &str, args: Value) -> Value;
    async fn add_photo(&self, photo: Photo) -> Value;
    async fn photo(&self, id: &str) -> Option<Photo>;
    /// Sends when something changed, also by another process.
    fn changes(&self) -> broadcast::Receiver<()>;
}

#[derive(Clone, Debug)]
pub struct Photo {
    pub data: Vec<u8>,
    /// Such as `image/jpeg`.
    pub mime: String,
}

#[derive(Clone, Debug, Default)]
pub struct FoodRequest {
    pub text: Option<String>,
    pub photos: Vec<Photo>,
    /// `food`, `label` or `auto`.
    pub kind: String,
    /// Anything that helps, such as the meal or the language.
    pub context: Value,
}

/// Progress of a long answer.
#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(tag = "type", rename_all = "lowercase")]
pub enum AiEvent {
    /// Such as "Looking at your photo".
    Progress {
        text: String,
    },
    Text {
        delta: String,
    },
    /// The AI looks something up in the diary.
    Tool {
        name: String,
        label: String,
    },
    /// A change the person has to confirm: run `call(name, args)` when they do.
    Proposal {
        id: String,
        name: String,
        args: Value,
        summary: String,
    },
    Done {
        result: Value,
    },
    Error {
        code: String,
        message: String,
    },
}

pub type Events = mpsc::Sender<AiEvent>;

/// The person's own AI. Dropping a future cancels its request.
#[async_trait]
pub trait Assistant: Send + Sync {
    async fn providers(&self) -> Value;
    async fn status(&self) -> Value;
    async fn connect(&self, args: Value) -> Value;
    async fn disconnect(&self, provider: &str) -> Value;
    async fn choose(&self, args: Value) -> Value;
    async fn analyze_food(&self, request: FoodRequest, events: Option<Events>) -> Value;
    async fn refine_food(&self, food: Value, instruction: &str) -> Value;
    async fn lookup_barcode(&self, code: &str) -> Value;
    async fn coach(&self, diary: Arc<dyn Diary>, messages: Value, events: Events) -> Value;
    async fn transcribe(&self, audio: Vec<u8>, mime: &str, language: Option<&str>) -> Value;
    async fn estimate_workout(&self, session: Value, profile: Value) -> Value;
}

pub fn ok(mut value: Value) -> Value {
    if let Some(object) = value.as_object_mut() {
        object.insert("ok".into(), true.into());
    }
    value
}

pub fn fail(error: &str, message: impl Into<String>) -> Value {
    json!({ "ok": false, "error": error, "message": message.into() })
}

/// Where Fud AI keeps its files on this computer. The same folder as the npm program's.
pub fn config_folder() -> PathBuf {
    let set = |name: &str| {
        std::env::var_os(name)
            .filter(|value| !value.is_empty())
            .map(PathBuf::from)
    };
    if let Some(folder) = set("FUD_AI_HOME") {
        return folder;
    }
    let base = if cfg!(windows) {
        set("APPDATA")
    } else {
        set("XDG_CONFIG_HOME")
    };
    let home = set("HOME")
        .or_else(|| set("USERPROFILE"))
        .unwrap_or_default();
    base.unwrap_or_else(|| home.join(".config")).join("fud-ai")
}

/// User-facing text goes through this, so it can be translated later.
#[macro_export]
macro_rules! t {
    ($($text:tt)*) => { format!($($text)*) };
}
