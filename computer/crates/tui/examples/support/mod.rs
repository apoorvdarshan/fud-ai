//! A made-up diary of 90 days, an AI that only plays one, and a phone that isn't there. For the example and the tests.
use std::{
    path::Path,
    sync::{
        Arc, Mutex,
        atomic::{AtomicUsize, Ordering},
    },
    time::Duration,
};

use async_trait::async_trait;
use fud_types::{
    AiEvent, Assistant, Diary, DiaryKind, Events, FoodRequest, Photo, Value, fail, json, ok,
};
use tokio::sync::broadcast;

/// Which diary the example opens.
#[derive(Clone, Copy, PartialEq, Eq)]
pub enum Kind {
    /// Nothing set up yet.
    New,
    Computer,
    /// The same diary, shown as one a phone keeps.
    Phone,
    /// The phone's, last heard from earlier today.
    PhoneAway,
}

pub async fn open(folder: &Path, kind: Kind) -> anyhow::Result<(Arc<dyn Diary>, Arc<Ai>)> {
    let diary = fud_core::open(folder)?;
    if kind != Kind::New && diary.view("state", json!({})).await["onboarded"] != true {
        fud_core::demo::fill(diary.as_ref()).await?;
    }
    let link = Linked {
        inner: diary,
        phone: Mutex::new(matches!(kind, Kind::Phone | Kind::PhoneAway)),
        known: Mutex::new(kind != Kind::New && kind != Kind::Computer),
        away: kind == Kind::PhoneAway,
    };
    Ok((
        Arc::new(link),
        Arc::new(Ai {
            connected: Mutex::new((kind != Kind::New).then(|| "gemini".into())),
            slow: Duration::from_millis(35),
            looks: AtomicUsize::new(0),
        }),
    ))
}

/// The computer's diary with the `link_` actions around it.
struct Linked {
    inner: Arc<dyn Diary>,
    phone: Mutex<bool>,
    known: Mutex<bool>,
    away: bool,
}

impl Linked {
    fn is_phone(&self) -> bool {
        *self.phone.lock().unwrap()
    }

    fn about(&self) -> Value {
        let phone = json!({ "id": "one", "name": "Sam's iPhone", "connected": !self.away, "updatedAt": self.away.then(|| format!("{}T14:30:00", chrono::Local::now().date_naive())) });
        if *self.known.lock().unwrap() {
            phone
        } else {
            Value::Null
        }
    }

    fn status(&self) -> Value {
        ok(
            json!({ "diary": if self.is_phone() { "phone" } else { "computer" }, "chosen": true, "phone": self.about(), "move": { "total": 214, "days": 31, "asked": false } }),
        )
    }
}

#[async_trait]
impl Diary for Linked {
    fn kind(&self) -> DiaryKind {
        if self.is_phone() {
            DiaryKind::Phone
        } else {
            DiaryKind::Computer
        }
    }

    async fn call(&self, name: &str, args: Value) -> Value {
        self.inner.call(name, args).await
    }

    async fn view(&self, name: &str, args: Value) -> Value {
        let mut view = self.inner.view(name, args).await;
        if name == "state" {
            view["phone"] = self.about();
            if self.is_phone() {
                (view["diary"], view["onboarded"]) = ("phone".into(), true.into());
            }
        }
        if name == "home" && self.away {
            let last = view["meals"].as_array_mut().and_then(|meals| {
                meals
                    .iter_mut()
                    .rev()
                    .find_map(|meal| meal["items"].as_array_mut()?.last_mut())
            });
            if let Some(item) = last {
                item["waiting"] = true.into();
            }
        }
        view
    }

    async fn act(&self, name: &str, args: Value) -> Value {
        match name {
            "link_status" => self.status(),
            "link_start" => {
                tokio::time::sleep(Duration::from_millis(300)).await;
                ok(json!({ "code": "482 913", "message": "Compare the codes" }))
            }
            "link_finish" => {
                tokio::time::sleep(Duration::from_millis(1500)).await;
                *self.known.lock().unwrap() = true;
                let mut status = self.status();
                (status["needsChoice"], status["name"]) = (true.into(), "Sam's iPhone".into());
                status
            }
            "link_use" => {
                *self.phone.lock().unwrap() = args["diary"] == "phone";
                self.status()
            }
            "link_move" if args["confirm"] == true => ok(
                json!({ "message": "214 entries were added to your phone.", "finished": true, "left": 0 }),
            ),
            "link_move" => ok(json!({ "add": 214, "alreadyThere": 3, "stays": [] })),
            "link_forget" => {
                (*self.phone.lock().unwrap(), *self.known.lock().unwrap()) = (false, false);
                ok(json!({}))
            }
            "link_later" => ok(json!({ "items": [] })),
            _ => self.inner.act(name, args).await,
        }
    }

    async fn add_photo(&self, photo: Photo) -> Value {
        self.inner.add_photo(photo).await
    }

    async fn photo(&self, id: &str) -> Option<Photo> {
        self.inner.photo(id).await
    }

    fn changes(&self) -> broadcast::Receiver<()> {
        self.inner.changes()
    }
}

/// Answers the same few things without asking anyone.
pub struct Ai {
    connected: Mutex<Option<String>>,
    slow: Duration,
    /// How often the list was asked for: the first answers come before every check is done.
    looks: AtomicUsize,
}

fn egg() -> Value {
    json!({ "name": "Scrambled eggs", "emoji": "🍳", "grams": 110, "serving": { "amount": 2, "unit": "eggs" }, "calories": 182, "protein": 12.6, "carbs": 1.4, "fat": 13.8,
        "nutrients": { "cholesterol": 372, "saturatedFat": 4.4, "sodium": 171, "vitaminD": 2.2, "vitaminB12": 1.1 },
        "ingredients": [{ "name": "Eggs", "grams": 100, "calories": 143, "protein": 12.5, "carbs": 0.7, "fat": 9.5 }, { "name": "Butter", "grams": 5, "calories": 36, "protein": 0, "carbs": 0, "fat": 4.1 }, { "name": "Milk", "grams": 5, "calories": 3, "protein": 0.2, "carbs": 0.2, "fat": 0.2 }],
        "confidence": "high" })
}

fn toast() -> Value {
    json!({ "name": "Sourdough toast", "emoji": "🍞", "grams": 50, "serving": { "amount": 1, "unit": "slice" }, "calories": 136, "protein": 5.4, "carbs": 26.0, "fat": 0.9,
        "nutrients": { "fiber": 1.5, "sodium": 296, "sugar": 1.3 }, "ingredients": [], "confidence": "high" })
}

#[async_trait]
impl Assistant for Ai {
    async fn providers(&self) -> Value {
        let now = self.connected.lock().unwrap().clone();
        let mut all = json!([
            { "id": "claude-code", "name": "Claude Code", "kind": "program", "installed": true, "signedIn": true, "ready": true, "note": "Counts towards the limits of your own Claude plan.", "models": [{ "id": "sonnet", "name": "Claude Sonnet", "vision": true }] },
            { "id": "codex", "name": "Codex", "kind": "program", "installed": true, "signedIn": true, "ready": true, "note": "Counts towards the limits of your own ChatGPT plan.", "models": [] },
            { "id": "gemini", "name": "Google Gemini", "kind": "key", "free": true, "keyUrl": "https://aistudio.google.com/apikey", "note": "The free key has daily limits and is enough for most diaries.", "ready": false, "models": [{ "id": "gemini-flash", "name": "Gemini Flash", "vision": true }, { "id": "gemini-pro", "name": "Gemini Pro", "vision": true }], "model": "gemini-flash" },
            { "id": "openai", "name": "OpenAI", "kind": "key", "free": false, "keyUrl": "https://platform.openai.com/api-keys", "ready": false, "models": [] },
            { "id": "openrouter", "name": "OpenRouter", "kind": "key", "free": true, "signIn": "browser", "keyUrl": "https://openrouter.ai/keys", "ready": false, "models": [] },
            { "id": "ollama", "name": "Ollama", "kind": "local", "ready": false, "baseUrl": "http://localhost:11434", "installHint": "Get it at https://ollama.com", "models": [] },
            { "id": "custom", "name": "Another address", "kind": "custom", "ready": false, "models": [] },
            { "id": "copilot", "name": "GitHub Copilot CLI", "kind": "program", "installed": false, "ready": false, "note": "Each question uses credits of your own Copilot plan.", "installHint": "npm install -g @github/copilot", "models": [] }
        ]);
        for one in all.as_array_mut().into_iter().flatten() {
            if one["id"].as_str() == now.as_deref() {
                (one["ready"], one["connected"]) = (true.into(), true.into());
            }
        }
        if self.looks.fetch_add(1, Ordering::Relaxed) < 3 {
            for (at, key) in [
                (1, "checking"),
                (3, "loadingModels"),
                (5, "checking"),
                (7, "checking"),
            ] {
                all[at][key] = true.into();
            }
        }
        ok(json!({ "providers": all }))
    }

    async fn status(&self) -> Value {
        match self.connected.lock().unwrap().as_deref() {
            Some(id) => ok(
                json!({ "ready": true, "provider": id, "name": if id == "gemini" { "Google Gemini" } else { id }, "model": "gemini-flash", "vision": true, "backups": [], "context": "", "referenceFoods": false }),
            ),
            None => ok(json!({ "ready": false, "provider": null, "model": null, "backups": [] })),
        }
    }

    async fn connect(&self, args: Value) -> Value {
        tokio::time::sleep(Duration::from_millis(400)).await;
        if args["signIn"] == "start" {
            return ok(
                json!({ "signIn": { "url": "https://openrouter.ai/auth?callback_url=http://localhost:3000" } }),
            );
        }
        if args["key"] == "wrong" {
            return fail("bad_key", "Google Gemini didn't accept this key.");
        }
        *self.connected.lock().unwrap() = args["provider"].as_str().map(str::to_string);
        ok(json!({ "provider": args["provider"], "model": "gemini-flash", "selected": true }))
    }

    async fn disconnect(&self, _provider: &str) -> Value {
        *self.connected.lock().unwrap() = None;
        ok(json!({}))
    }

    async fn choose(&self, args: Value) -> Value {
        if let Some(id) = args["provider"].as_str() {
            *self.connected.lock().unwrap() = Some(id.to_string());
        }
        ok(json!({}))
    }

    async fn analyze_food(&self, request: FoodRequest, events: Option<Events>) -> Value {
        if let Some(events) = events {
            let text = if request.photos.is_empty() {
                "Reading what you wrote"
            } else {
                "Looking at your photo"
            };
            let _ = events.send(AiEvent::Progress { text: text.into() }).await;
        }
        tokio::time::sleep(self.slow * 20).await;
        if request
            .text
            .as_deref()
            .is_some_and(|text| text.contains("fail"))
        {
            return fail(
                "rate_limit",
                "Google Gemini is busy. Try again in a minute.",
            );
        }
        ok(json!({ "foods": [egg(), toast()], "provider": "gemini", "model": "gemini-flash" }))
    }

    async fn refine_food(&self, food: Value, _instruction: &str) -> Value {
        tokio::time::sleep(self.slow * 10).await;
        let mut food = food;
        food["calories"] = (food["calories"].as_f64().unwrap_or(100.0) * 1.5)
            .round()
            .into();
        ok(json!({ "food": food }))
    }

    async fn lookup_barcode(&self, code: &str) -> Value {
        if code.starts_with('0') {
            return fail("not_found", "This barcode isn't in Open Food Facts.");
        }
        ok(
            json!({ "food": { "name": "Oat drink", "brand": "Example Farm", "emoji": "🥛", "grams": 250, "serving": { "amount": 1, "unit": "glass" }, "calories": 115, "protein": 2.5, "carbs": 16.5, "fat": 3.8, "nutrients": { "fiber": 2, "calcium": 300 }, "ingredients": [] } }),
        )
    }

    async fn coach(&self, _diary: Arc<dyn Diary>, messages: Value, events: Events) -> Value {
        let _ = events
            .send(AiEvent::Tool {
                name: "get_day".into(),
                label: "Reading your last 7 days".into(),
            })
            .await;
        tokio::time::sleep(self.slow * 15).await;
        let text = "You are **on track**. Over the last 7 days you ate a little under your goal on most days, and your weight keeps going down slowly.\n\n- **Protein** is the weak spot: about 20 g short a day\n- **Fiber** is good, thanks to the lentils and oats\n- **Sodium** was high on two evenings\n\nA pot of Greek yogurt in the afternoon would close most of the protein gap.";
        for word in text.split_inclusive(' ') {
            let _ = events.send(AiEvent::Text { delta: word.into() }).await;
            tokio::time::sleep(self.slow).await;
        }
        let last = messages
            .as_array()
            .and_then(|all| all.last())
            .and_then(|one| one["content"].as_str())
            .unwrap_or("")
            .to_lowercase();
        if ["water", "log", "plan", "lunch", "add"]
            .iter()
            .any(|word| last.contains(word))
        {
            let args = json!({ "amount": 300, "unit": "ml" });
            let _ = events
                .send(AiEvent::Proposal {
                    id: "1".into(),
                    name: "log_water".into(),
                    args,
                    summary: "Log 300 ml of water now".into(),
                })
                .await;
        }
        ok(json!({ "text": text }))
    }

    async fn transcribe(&self, _audio: Vec<u8>, _mime: &str, _language: Option<&str>) -> Value {
        fail("unsupported", "No voice here.")
    }

    async fn estimate_workout(&self, session: Value, _profile: Value) -> Value {
        tokio::time::sleep(self.slow * 20).await;
        let parts: Vec<Value> = session["exercises"]
            .as_array()
            .into_iter()
            .flatten()
            .map(|one| json!({ "name": one["name"], "calories": 74 }))
            .collect();
        ok(
            json!({ "calories": parts.len() * 74, "minutes": 48, "exercises": parts, "explanation": "Moderate lifting with short rests." }),
        )
    }
}
