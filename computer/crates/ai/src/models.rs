//! Which models each service has: the list inside the program, or a newer one from fud-ai.app that
//! an earlier start saved. A newer one only changes models. It can't add a service or an address.
use std::{
    collections::HashMap,
    path::{Path, PathBuf},
    sync::OnceLock,
    time::Duration,
};

use chrono::Utc;
use fud_types::platform;
use serde::{Deserialize, Serialize};
use serde_json::Value;

use crate::{
    catalog,
    config::{fs, write_private},
    http,
    net::{Client, StatusCode},
};

const ADDRESS: &str = "https://www.fud-ai.app/ai-models/v1.json";
const LARGEST: usize = 256 * 1024;
const HOUR: i64 = 3600;
const DAY: i64 = 24 * HOUR;

/// The models of one service and their quirks.
#[derive(Clone, Debug, Default, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Shared {
    pub id: String,
    #[serde(rename = "baseURL")]
    pub base_url: String,
    pub photo_models: Vec<String>,
    pub text_models: Vec<String>,
    pub thinking_models: Vec<String>,
    pub reasoning_effort: HashMap<String, String>,
    pub tools_without_reasoning: Vec<String>,
    pub responses_for_tools_prefixes: Vec<String>,
    pub completion_token_prefixes: Vec<String>,
    pub optional_reasoning_models: Vec<String>,
    pub text_only_models: Vec<String>,
    pub replacements: HashMap<String, String>,
    /// Only the phones use these two. Here they are checked with the rest.
    photo_replacements: HashMap<String, String>,
    text_replacements: HashMap<String, String>,
    pub max_photos: Option<usize>,
    pub max_photos_by_model: HashMap<String, usize>,
    pub max_request_bytes: Option<usize>,
}

impl Shared {
    pub fn offers(&self, model: &str) -> bool {
        self.photo_models
            .iter()
            .chain(&self.text_models)
            .any(|known| known == model)
    }
}

#[derive(Deserialize)]
pub struct List {
    revision: u64,
    /// By the phone's names.
    pub chat: Vec<Shared>,
    /// The services only the computer has. Their `text_models` leave out the ones that see photos.
    pub computer: Vec<Shared>,
}

/// `ai-models.json`
#[derive(Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
struct Saved {
    next_check: i64,
    list: Option<Value>,
}

static FOLDER: OnceLock<PathBuf> = OnceLock::new();

/// Where a newer list may be. Without this, as in tests, only the one inside the program is used.
pub fn look_in(folder: &Path) {
    let _ = FOLDER.set(folder.to_owned());
}

/// The list for this run of the program.
pub fn list() -> List {
    let bundled = bundled();
    FOLDER
        .get()
        .and_then(|folder| read(load(folder).list?))
        .filter(|list| list.revision > bundled.revision)
        .unwrap_or(bundled)
}

fn bundled() -> List {
    #[derive(Deserialize)]
    struct Phone {
        revision: u64,
        chat: Vec<Shared>,
    }
    #[derive(Deserialize)]
    struct Computer {
        services: Vec<Shared>,
    }
    let phone: Phone = serde_json::from_str(include_str!("../assets/ai_provider_catalog.json"))
        .expect("the bundled catalog is valid");
    let computer: Computer = serde_json::from_str(include_str!("../assets/extra_models.json"))
        .expect("the bundled models are valid");
    List {
        revision: phone.revision,
        chat: phone.chat,
        computer: computer.services,
    }
}

/// The bundled list with the models of a downloaded one. `None` when anything in it is wrong.
fn read(downloaded: Value) -> Option<List> {
    let downloaded: List = serde_json::from_value(downloaded).ok()?;
    let mut list = bundled();
    list.revision = downloaded.revision;
    for (known, entries) in [
        (&mut list.chat, downloaded.chat),
        (&mut list.computer, downloaded.computer),
    ] {
        for entry in entries {
            let Some(old) = known.iter_mut().find(|old| old.id == entry.id) else {
                continue;
            };
            if is_nearby(&old.id) {
                continue;
            }
            if !is_sound(&entry, old) {
                return None;
            }
            *old = Shared {
                base_url: std::mem::take(&mut old.base_url),
                ..entry
            };
        }
    }
    Some(list)
}

/// Runs on the person's own hardware or server.
fn is_nearby(id: &str) -> bool {
    ["(On-Device)", "(Local)", "(OpenAI-compatible)"]
        .iter()
        .any(|end| id.ends_with(end))
}

fn is_sound(entry: &Shared, old: &Shared) -> bool {
    const EFFORTS: [&str; 7] = ["none", "minimal", "low", "medium", "high", "xhigh", "max"];
    let mut models = entry.photo_models.iter().chain(&entry.text_models);
    let mut new_names = [
        &entry.replacements,
        &entry.photo_replacements,
        &entry.text_replacements,
    ]
    .into_iter()
    .flat_map(HashMap::values);
    let mut photos = entry
        .max_photos
        .iter()
        .chain(entry.max_photos_by_model.values());
    (!entry.photo_models.is_empty()
        || (old.photo_models.is_empty() && !entry.text_models.is_empty()))
        && models.all(|model| is_name(model))
        && new_names.all(|model| entry.offers(model))
        && entry
            .reasoning_effort
            .values()
            .all(|effort| EFFORTS.contains(&effort.as_str()))
        && photos.all(|count| (1..=catalog::MOST_PHOTOS).contains(count))
        && entry.max_request_bytes != Some(0)
}

/// A model's name can become part of an address.
fn is_name(model: &str) -> bool {
    model.len() <= 120
        && model.starts_with(|first: char| first.is_ascii_alphanumeric())
        && model
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || "._:/@-".contains(c))
        && !model.contains("..")
        && !model.contains("//")
}

// MARK: Looking for a newer one

/// Once a day, saves a newer list for the next start. Never ends. Off with `FUD_AI_NO_UPDATE_CHECK`,
/// like the look for a newer version.
pub async fn keep_fresh(folder: PathBuf) {
    if std::env::var("FUD_AI_NO_UPDATE_CHECK").is_ok_and(|off| !["", "0"].contains(&off.as_str())) {
        return;
    }
    // Read before a newer one is there, so nothing changes while the app is open.
    catalog::all();
    loop {
        if is_time(load(&folder).next_check, Utc::now().timestamp()) {
            refresh(&folder, ADDRESS).await;
        }
        platform::sleep(Duration::from_secs(3600)).await;
    }
}

/// Also when the clock was changed since.
fn is_time(next: i64, now: i64) -> bool {
    !(1..=DAY).contains(&(next - now))
}

fn load(folder: &Path) -> Saved {
    fs::read(file(folder))
        .ok()
        .and_then(|text| serde_json::from_slice(&text).ok())
        .unwrap_or_default()
}

fn file(folder: &Path) -> PathBuf {
    folder.join("ai-models.json")
}

async fn refresh(folder: &Path, address: &str) {
    let mut saved = load(folder);
    let save = |saved: &Saved| write_private(&file(folder), &serde_json::to_vec(saved)?);
    // Written first, so a slow or missing network isn't asked again and again.
    saved.next_check = Utc::now().timestamp() + HOUR;
    if save(&saved).is_err() {
        return;
    }
    let Some(downloaded) = download(&http::client(), address).await else {
        return;
    };
    let Some(list) = read(downloaded.clone()) else {
        return;
    };
    if list.revision > bundled().revision {
        saved.list = Some(downloaded);
    }
    saved.next_check = Utc::now().timestamp() + DAY;
    let _ = save(&saved);
}

async fn download(client: &Client, address: &str) -> Option<Value> {
    let request = client.get(address).timeout(Duration::from_secs(15));
    let mut answer = request.send().await.ok()?;
    if answer.status() != StatusCode::OK {
        return None;
    }
    let mut text = Vec::new();
    while let Some(part) = answer.chunk().await.ok()? {
        text.extend_from_slice(&part);
        if text.len() > LARGEST {
            return None;
        }
    }
    serde_json::from_slice(&text).ok()
}

#[cfg(test)]
mod tests {
    use serde_json::json;

    use super::*;
    use crate::tests::{JSON, Server};

    fn newer(chat: Value, computer: Value) -> Value {
        json!({ "revision": bundled().revision + 1, "chat": [chat], "computer": [computer] })
    }

    fn entry<'a>(list: &'a [Shared], id: &str) -> Option<&'a Shared> {
        list.iter().find(|entry| entry.id == id)
    }

    #[test]
    fn a_newer_list_changes_only_models() {
        let mut downloaded = newer(
            json!({ "id": "Groq", "baseURL": "https://elsewhere.example", "photoModels": ["new/model"],
                "replacements": { "qwen/qwen3.8-27b": "new/model" }, "somethingNew": 1 }),
            json!({ "id": "qianfan", "textModels": ["ernie-6"] }),
        );
        let chat = downloaded["chat"].as_array_mut().unwrap();
        chat.push(json!({ "id": "Unknown", "photoModels": ["../x"] }));
        chat.push(json!({ "id": "Ollama (Local)", "photoModels": ["x"] }));
        let (list, old) = (read(downloaded).unwrap(), bundled());

        let groq = entry(&list.chat, "Groq").unwrap();
        assert_eq!(groq.base_url, "https://api.groq.com/openai/v1");
        assert_eq!(groq.photo_models, ["new/model"]);
        assert_eq!(groq.replacements["qwen/qwen3.8-27b"], "new/model");
        assert_eq!(groq.max_photos, None);
        assert_eq!(
            entry(&list.computer, "qianfan").unwrap().text_models,
            ["ernie-6"]
        );
        assert!(entry(&list.chat, "Unknown").is_none());
        for same in ["Ollama (Local)", "OpenAI"] {
            assert_eq!(
                entry(&list.chat, same).unwrap().photo_models,
                entry(&old.chat, same).unwrap().photo_models
            );
        }
    }

    #[test]
    fn one_mistake_refuses_the_whole_list() {
        let vercel = json!({ "id": "vercel", "photoModels": ["a"] });
        for wrong in [
            json!({ "photoModels": ["a/../b"] }),
            json!({ "photoModels": ["a//b"] }),
            json!({ "photoModels": ["a?b"] }),
            json!({ "photoModels": ["a".repeat(121)] }),
            json!({ "photoModels": [], "textModels": ["a"] }),
            json!({ "photoModels": ["a"], "replacements": { "b": "c" } }),
            json!({ "photoModels": ["a"], "reasoningEffort": { "a": "huge" } }),
            json!({ "photoModels": ["a"], "maxPhotos": 11 }),
            json!({ "photoModels": ["a"], "maxPhotosByModel": { "a": 0 } }),
            json!({ "photoModels": ["a"], "maxRequestBytes": 0 }),
            json!({ "photoModels": "a" }),
        ] {
            let mut groq = wrong.clone();
            groq["id"] = "Groq".into();
            assert!(read(newer(groq, vercel.clone())).is_none(), "{wrong}");
        }
        assert!(read(json!({ "revision": 9999999999u64 })).is_none());
    }

    #[tokio::test]
    async fn only_a_newer_sound_list_is_saved() {
        let good = newer(
            json!({ "id": "Groq", "photoModels": ["new/model"] }),
            json!({ "id": "vercel", "photoModels": ["a"] }),
        );
        let mut old = good.clone();
        old["revision"] = bundled().revision.into();
        let mut large = good.clone();
        large["more"] = "x".repeat(LARGEST).into();
        let answers = [
            ("/good", good.to_string()),
            ("/old", old.to_string()),
            ("/large", large.to_string()),
            ("/broken", good.to_string()[1..].to_owned()),
        ];
        let server = Server::start(move |asked| {
            let body = answers
                .iter()
                .find(|(path, _)| asked.line.ends_with(path))
                .map(|(_, body)| body.clone());
            (200, JSON, body.unwrap_or_default())
        })
        .await;
        let folder = tempfile::tempdir().unwrap();
        for (path, is_saved, wait) in [
            ("/large", false, HOUR),
            ("/broken", false, HOUR),
            ("/old", false, DAY),
            ("/good", true, DAY),
            // What was there stays.
            ("/broken", true, HOUR),
        ] {
            refresh(folder.path(), &format!("{}{path}", server.url)).await;
            let saved = load(folder.path());
            assert_eq!(saved.list.is_some(), is_saved, "{path}");
            let left = saved.next_check - Utc::now().timestamp();
            assert!((wait - 60..=wait).contains(&left), "{path}: {left}");
        }
        assert!(is_time(0, DAY * 9) && is_time(DAY * 9, 0) && !is_time(HOUR, 0));
    }
}
