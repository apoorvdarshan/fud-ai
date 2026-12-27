//! The whole part against a local server and made-up programs. No real key, service or keychain.
use std::{
    collections::HashMap,
    path::Path,
    sync::{Arc, Mutex},
};

use async_trait::async_trait;
use fud_types::{AiEvent, Assistant, Diary, DiaryKind, FoodRequest, Photo, Value, json};
use tokio::{
    io::{AsyncReadExt, AsyncWriteExt},
    net::TcpListener,
    sync::{broadcast, mpsc},
};

use crate::{
    assistant::{Ai, Options},
    catalog,
    programs::Places,
};

#[derive(Clone, Debug)]
pub struct Asked {
    /// Such as `POST /v1/chat/completions?x=1`.
    pub line: String,
    head: String,
    raw: Vec<u8>,
}

impl Asked {
    fn body(&self) -> Value {
        serde_json::from_slice(&self.raw).unwrap_or_default()
    }

    fn header(&self, name: &str) -> Option<&str> {
        self.head
            .lines()
            .filter_map(|line| line.split_once(": "))
            .find(|(key, _)| key.eq_ignore_ascii_case(name))
            .map(|(_, value)| value)
    }
}

pub type Answer = (u16, &'static str, String);

pub struct Server {
    pub url: String,
    asked: Arc<Mutex<Vec<Asked>>>,
}

impl Server {
    pub async fn start(answer: impl Fn(&Asked) -> Answer + Send + Sync + 'static) -> Server {
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let url = format!("http://{}", listener.local_addr().unwrap());
        let asked: Arc<Mutex<Vec<Asked>>> = Arc::default();
        let (seen, answer) = (asked.clone(), Arc::new(answer));
        tokio::spawn(async move {
            while let Ok((mut stream, _)) = listener.accept().await {
                let (seen, answer) = (seen.clone(), answer.clone());
                tokio::spawn(async move {
                    let mut data = Vec::new();
                    let mut part = [0; 65536];
                    let request = loop {
                        let size = stream.read(&mut part).await.unwrap_or(0);
                        if size == 0 {
                            return;
                        }
                        data.extend_from_slice(&part[..size]);
                        let Some(end) = data.windows(4).position(|end| end == b"\r\n\r\n") else {
                            continue;
                        };
                        let head = String::from_utf8_lossy(&data[..end]).into_owned();
                        let line = head
                            .lines()
                            .next()
                            .unwrap()
                            .trim_end_matches(" HTTP/1.1")
                            .to_owned();
                        let request = Asked {
                            line,
                            head,
                            raw: data[end + 4..].to_vec(),
                        };
                        if request.raw.len()
                            >= request
                                .header("content-length")
                                .map_or(0, |size| size.parse().unwrap())
                        {
                            break request;
                        }
                    };
                    let (status, kind, body) = answer(&request);
                    seen.lock().unwrap().push(request);
                    let head = format!(
                        "HTTP/1.1 {status} X\r\ncontent-type: {kind}\r\ncontent-length: {}\r\nconnection: close\r\n\r\n",
                        body.len()
                    );
                    let _ = stream.write_all((head + &body).as_bytes()).await;
                });
            }
        });
        Server { url, asked }
    }

    fn asked(&self) -> Vec<Asked> {
        self.asked.lock().unwrap().clone()
    }
}

pub const JSON: &str = "application/json";

fn chat(text: &str) -> Answer {
    (200, JSON, json!({ "choices": [{ "message": { "role": "assistant", "content": text }, "finish_reason": "stop" }] }).to_string())
}

fn stream(events: &[Value]) -> Answer {
    let body = events
        .iter()
        .map(|event| format!("data: {event}\n\n"))
        .collect::<String>()
        + "data: [DONE]\n\n";
    (200, "text/event-stream", body)
}

fn egg() -> String {
    json!({ "name": "Egg", "emoji": "🥚", "calories": 72, "protein": 6.3, "carbs": 0.4, "fat": 4.8, "serving_size_grams": 50, "sodium": 71 }).to_string()
}

struct Setup {
    folder: tempfile::TempDir,
    env: HashMap<String, String>,
    addresses: HashMap<String, String>,
    soon: std::time::Duration,
}

impl Setup {
    fn new() -> Self {
        // Nothing listens there, so servers on the real computer are never asked.
        let nowhere = "http://127.0.0.1:9/v1";
        let addresses = catalog::all()
            .iter()
            .filter(|provider| provider.kind == catalog::Kind::Local)
            .map(|provider| (provider.id.to_owned(), nowhere.to_owned()))
            .collect();
        Setup {
            folder: tempfile::tempdir().unwrap(),
            env: HashMap::from([("LANG".into(), "en_US.UTF-8".into())]),
            addresses,
            soon: std::time::Duration::from_secs(60),
        }
    }

    fn at(mut self, provider: &str, url: impl Into<String>) -> Self {
        self.addresses.insert(provider.into(), url.into());
        self
    }

    fn env(mut self, name: &str, value: &str) -> Self {
        self.env.insert(name.into(), value.into());
        self
    }

    fn bin(&self) -> std::path::PathBuf {
        let bin = self.folder.path().join("bin");
        std::fs::create_dir_all(&bin).unwrap();
        bin
    }

    #[cfg(unix)]
    fn program(self, name: &str, script: &str) -> Self {
        use std::os::unix::fs::PermissionsExt;
        let file = self.bin().join(name);
        std::fs::write(
            &file,
            format!(
                "#!/bin/sh\nDIR='{}'\n{script}\n",
                self.folder.path().display()
            ),
        )
        .unwrap();
        std::fs::set_permissions(&file, std::fs::Permissions::from_mode(0o755)).unwrap();
        self
    }

    fn home(&self) -> std::path::PathBuf {
        self.folder.path().join("home")
    }

    fn open(&self) -> Ai {
        let folders = vec![self.bin(), "/bin".into(), "/usr/bin".into()];
        let places = Places::new(folders, self.env.clone());
        Ai::new(
            &self.home(),
            Options {
                places,
                keychain: false,
                addresses: self.addresses.clone(),
                browser: false,
                soon: self.soon,
            },
        )
    }
}

fn say(text: &str) -> FoodRequest {
    FoodRequest {
        text: Some(text.into()),
        kind: "auto".into(),
        ..FoodRequest::default()
    }
}

fn photo() -> Photo {
    let mut data = std::io::Cursor::new(Vec::new());
    image::DynamicImage::new_rgb8(8, 8)
        .write_to(&mut data, image::ImageFormat::Png)
        .unwrap();
    Photo {
        data: data.into_inner(),
        mime: "image/png".into(),
    }
}

fn with_photo() -> FoodRequest {
    FoodRequest {
        photos: vec![photo()],
        kind: "auto".into(),
        ..FoodRequest::default()
    }
}

fn everything_in(folder: &Path) -> String {
    let files = std::fs::read_dir(folder)
        .into_iter()
        .flatten()
        .flatten()
        .map(|entry| entry.path())
        .filter(|file| file.is_file());
    files
        .map(|file| String::from_utf8_lossy(&std::fs::read(file).unwrap()).into_owned())
        .collect()
}

// MARK: Keys

#[tokio::test]
async fn a_key_is_checked_saved_and_only_sent_in_a_header() {
    let server = Server::start(|asked| match asked.header("x-goog-api-key") {
        Some("good-key") if asked.line.contains("generateContent") => {
            (200, JSON, json!({ "candidates": [{ "content": { "parts": [{ "text": egg() }] }, "finishReason": "STOP" }] }).to_string())
        }
        Some("good-key") => (200, JSON, json!({ "models": [{ "name": "models/gemini-9-flash", "supportedGenerationMethods": ["generateContent"] }] }).to_string()),
        _ => (400, JSON, "{\"error\":{\"message\":\"API key not valid: bad-key\"}}".into()),
    })
    .await;
    let setup = Setup::new().at("gemini", format!("{}/v1beta", server.url));
    let ai = setup.open();
    assert_eq!(ai.status().await["ready"], false);
    assert_eq!(ai.analyze_food(say("an egg"), None).await["error"], "no_ai");

    let refused = ai
        .connect(json!({ "provider": "gemini", "key": "bad-key" }))
        .await;
    assert_eq!(refused["error"], "bad_key");
    assert!(!refused.to_string().contains("bad-key"));
    assert_eq!(ai.status().await["ready"], false);
    assert_eq!(
        ai.connect(json!({ "provider": "gemini" })).await["error"],
        "no_key"
    );
    assert_eq!(
        ai.connect(json!({ "provider": "gemini", "key": "two words" }))
            .await["error"],
        "bad_key"
    );

    let connected = ai
        .connect(json!({ "provider": "gemini", "key": " good-key " }))
        .await;
    assert_eq!(
        (&connected["ok"], &connected["model"]),
        (&json!(true), &json!("gemini-flash-lite-latest"))
    );
    let config = std::fs::read_to_string(setup.home().join("ai.json")).unwrap();
    assert!(!config.contains("good-key"));

    // Another process sees the same.
    let again = setup.open();
    assert_eq!(again.status().await["ready"], true);
    let food = again.analyze_food(say("an egg"), None).await;
    assert_eq!(
        (
            &food["foods"][0]["name"],
            &food["foods"][0]["nutrients"]["sodium"],
            &food["provider"]
        ),
        (&json!("Egg"), &json!(71.0), &json!("gemini"))
    );
    let providers = again.providers().await;
    let gemini = providers["providers"]
        .as_array()
        .unwrap()
        .iter()
        .find(|provider| provider["id"] == "gemini")
        .unwrap();
    assert_eq!(gemini["ready"], true);
    assert!(
        gemini["models"]
            .as_array()
            .unwrap()
            .iter()
            .any(|model| model["id"] == "gemini-9-flash")
    );
    assert!(!providers.to_string().contains("good-key"));

    for asked in server.asked() {
        assert!(!asked.line.contains("key"), "{}", asked.line);
        assert!(!String::from_utf8_lossy(&asked.raw).contains("good-key"));
    }
    again.disconnect("gemini").await;
    assert_eq!(again.status().await["ready"], false);
    assert!(!everything_in(&setup.home()).contains("good-key"));
}

#[tokio::test]
async fn keys_of_the_environment_are_offered_but_not_copied() {
    let server = Server::start(|asked| {
        if asked.header("authorization") == Some("Bearer from-env") {
            chat("OK")
        } else {
            (401, JSON, String::new())
        }
    })
    .await;
    let setup = Setup::new()
        .at("groq", &server.url)
        .env("GROQ_API_KEY", "from-env");
    let ai = setup.open();
    let groq = |list: Value| {
        list["providers"]
            .as_array()
            .unwrap()
            .iter()
            .find(|provider| provider["id"] == "groq")
            .unwrap()
            .clone()
    };
    let offered = groq(ai.providers().await);
    assert_eq!(
        (&offered["ready"], &offered["env"]),
        (&json!(false), &json!("GROQ_API_KEY"))
    );
    assert_eq!(ai.connect(json!({ "provider": "groq" })).await["ok"], true);
    assert_eq!(groq(ai.providers().await)["ready"], true);
    assert!(!everything_in(&setup.home()).contains("from-env"));
}

#[tokio::test]
async fn sign_in_with_openrouter() {
    let server = Server::start(|asked| {
        if asked.line.ends_with("/auth/keys") {
            let body = asked.body();
            let good = body["code"] == "the-code"
                && body["code_challenge_method"] == "S256"
                && body["code_verifier"].as_str().unwrap().len() >= 43;
            return if good {
                (200, JSON, "{\"key\":\"sk-or-new\"}".into())
            } else {
                (403, JSON, String::new())
            };
        }
        if asked.header("authorization") == Some("Bearer sk-or-new") {
            chat("OK")
        } else {
            (401, JSON, String::new())
        }
    })
    .await;
    let setup = Setup::new().at("openrouter", format!("{}/api/v1", server.url));
    let ai = Arc::new(setup.open());
    let started = ai
        .connect(json!({ "provider": "openrouter", "signIn": "start" }))
        .await;
    let url = reqwest::Url::parse(started["signIn"]["url"].as_str().unwrap()).unwrap();
    let part = |name: &str| {
        url.query_pairs()
            .find(|(key, _)| key == name)
            .unwrap()
            .1
            .into_owned()
    };
    assert_eq!(
        (url.path(), part("code_challenge_method")),
        ("/auth", "S256".into())
    );

    let waiting = tokio::spawn({
        let ai = ai.clone();
        async move {
            ai.connect(json!({ "provider": "openrouter", "signIn": "wait" }))
                .await
        }
    });
    let back = part("callback_url").replace("localhost", "127.0.0.1");
    let other = reqwest::get(format!("{back}?code=evil&state=wrong"))
        .await
        .unwrap();
    assert_eq!(other.status().as_u16(), 404);
    let page = reqwest::get(format!("{back}?code=the-code&state={}", part("state")))
        .await
        .unwrap()
        .text()
        .await
        .unwrap();
    assert!(page.contains("signed in") && !page.contains("the-code"));
    let answer = waiting.await.unwrap();
    assert_eq!(
        (&answer["ok"], &answer["model"]),
        (&json!(true), &json!("openrouter/free"))
    );
    assert!(!answer.to_string().contains("sk-or-new"));
}

#[tokio::test]
async fn local_servers_are_found_and_any_address_works() {
    let server = Server::start(|asked| match asked.line.as_str() {
        "GET /v1/models" => (200, JSON, json!({ "data": [{ "id": "tiny" }, { "id": "seer:4b" }] }).to_string()),
        "POST /api/show" => (200, JSON, json!({ "capabilities": if asked.body()["model"] == "tiny" { vec!["completion"] } else { vec!["completion", "vision"] } }).to_string()),
        _ => chat(&egg()),
    })
    .await;
    let setup = Setup::new().at("ollama", format!("{}/v1", server.url));
    let ai = setup.open();
    let list = ai.providers().await;
    let ollama = list["providers"]
        .as_array()
        .unwrap()
        .iter()
        .find(|provider| provider["id"] == "ollama")
        .unwrap();
    assert_eq!(
        (&ollama["ready"], &ollama["defaultModel"]),
        (&json!(true), &json!("seer:4b"))
    );
    assert_eq!(
        ai.connect(json!({ "provider": "ollama" })).await["model"],
        "seer:4b"
    );
    assert_eq!(ai.analyze_food(with_photo(), None).await["ok"], true);

    let address = server.url.trim_start_matches("http://");
    assert_eq!(
        ai.connect(json!({ "provider": "custom", "baseUrl": address }))
            .await["model"],
        "tiny"
    );
    for bad in [
        "",
        "ftp://x",
        "http://user:pass@host/v1",
        "file:///etc/passwd",
    ] {
        assert_eq!(
            setup_custom(&Setup::new().open(), bad).await["error"],
            "bad_address",
            "{bad}"
        );
    }
    assert_eq!(
        ai.connect(json!({ "provider": "vllm" })).await["error"],
        "connection"
    );
}

async fn setup_custom(ai: &Ai, address: &str) -> Value {
    ai.connect(json!({ "provider": "custom", "baseUrl": address }))
        .await
}

/// Every service with a key, against a server that answers like one: the address, the key, the
/// model, a photo and what a wrong key says.
#[tokio::test]
async fn every_service_with_a_key_connects_and_reads_a_photo() {
    let server = Server::start(|asked| {
        let key = asked.header("authorization").or(asked.header("x-api-key"));
        if !key.or(asked.header("x-goog-api-key")).is_some_and(|key| key.ends_with("good")) {
            return (401, JSON, json!({ "error": { "message": "Invalid API key" } }).to_string());
        }
        let is_check = String::from_utf8_lossy(&asked.raw).contains("only the word OK");
        let text = if is_check { "OK".to_owned() } else { egg() };
        if asked.line.ends_with("/messages") {
            return (200, JSON, json!({ "content": [{ "type": "text", "text": text }], "stop_reason": "end_turn" }).to_string());
        }
        if asked.line.ends_with(":generateContent") {
            return (200, JSON, json!({ "candidates": [{ "content": { "parts": [{ "text": text }] }, "finishReason": "STOP" }] }).to_string());
        }
        if asked.line.starts_with("GET") {
            return (200, JSON, json!({ "data": [] }).to_string());
        }
        chat(&text)
    })
    .await;
    let mut seen = 0;
    for provider in catalog::all() {
        if !provider.needs_key() || provider.format == catalog::Format::Speech {
            continue;
        }
        let id = provider.id;
        let ai = Setup::new()
            .at(id, format!("{}/{id}/v1", server.url))
            .open();
        let wrong = ai.connect(json!({ "provider": id, "key": "bad" })).await;
        assert_eq!(wrong["error"], "bad_key", "{id}: {wrong}");
        let right = ai.connect(json!({ "provider": id, "key": "good" })).await;
        assert_eq!(
            (&right["ok"], &right["model"]),
            (&json!(true), &json!(provider.default_model)),
            "{id}: {right}"
        );
        let asked = server.asked().pop().unwrap();
        assert!(
            asked.line.starts_with(&format!("POST /{id}/v1/")),
            "{id}: {}",
            asked.line
        );
        let food = ai.analyze_food(with_photo(), None).await;
        if provider.sees(&provider.default_model) == Some(false) {
            assert_eq!(food["error"], "no_vision", "{id}: {food}");
        } else {
            assert_eq!(food["ok"], true, "{id}: {food}");
        }
        seen += 1;
    }
    assert!(seen > 45, "{seen}");
}

#[tokio::test]
async fn a_service_at_your_own_address() {
    let server = Server::start(|asked| {
        if asked.header("authorization") == Some("Bearer k") {
            chat("OK")
        } else {
            (401, JSON, String::new())
        }
    })
    .await;
    let ai = Setup::new().open();
    let azure = json!({ "provider": "azure", "key": "k", "model": "my-deployment" });
    assert_eq!(ai.connect(azure.clone()).await["error"], "bad_address");
    let mut whole = azure;
    whole["baseUrl"] = format!("{}/openai/v1", server.url).into();
    assert_eq!(ai.connect(whole).await["model"], "my-deployment");
    assert_eq!(server.asked()[0].line, "POST /openai/v1/chat/completions");
}

/// The usual model of a service can be gone after this version came out.
#[tokio::test]
async fn a_retired_model_is_replaced_by_one_the_service_has() {
    let server = Server::start(|asked| {
        if asked.line.starts_with("GET") {
            let models = json!([{ "id": "new-text", "supports_vision": false }, { "id": "new-eyes", "supports_vision": true }]);
            (200, JSON, json!({ "data": models }).to_string())
        } else if asked.body()["model"] == "new-eyes" {
            chat("OK")
        } else {
            (404, JSON, json!({ "error": { "message": "The model does not exist" } }).to_string())
        }
    })
    .await;
    let ai = Setup::new().at("requesty", &server.url).open();
    let connect = async |model: Value| {
        ai.connect(json!({ "provider": "requesty", "key": "k", "model": model }))
            .await
    };
    assert_eq!(connect(Value::Null).await["model"], "new-eyes");
    // One the person chose isn't changed behind their back.
    assert_eq!(connect("mine".into()).await["error"], "model_gone");
}

// MARK: Answers

/// Two services that answer as told, connected as primary and backup.
async fn pair(
    first: impl Fn(&Asked) -> Answer + Send + Sync + 'static,
    second: impl Fn(&Asked) -> Answer + Send + Sync + 'static,
) -> (Ai, Server, Server, Setup) {
    let is_check = |asked: &Asked| String::from_utf8_lossy(&asked.raw).contains("only the word OK");
    let one = Server::start(move |asked| {
        if is_check(asked) {
            chat("OK")
        } else {
            first(asked)
        }
    })
    .await;
    let two = Server::start(move |asked| {
        if is_check(asked) {
            chat("OK")
        } else {
            second(asked)
        }
    })
    .await;
    let setup = Setup::new().at("groq", &one.url).at("mistral", &two.url);
    let ai = setup.open();
    for provider in ["groq", "mistral"] {
        assert_eq!(
            ai.connect(json!({ "provider": provider, "key": "k" }))
                .await["ok"],
            true
        );
    }
    assert_eq!(
        ai.choose(json!({ "backups": [{ "provider": "mistral" }] }))
            .await["backups"][0]["ready"],
        true
    );
    one.asked.lock().unwrap().clear();
    two.asked.lock().unwrap().clear();
    (ai, one, two, setup)
}

#[tokio::test]
async fn a_backup_takes_over_at_a_limit_and_after_a_bad_answer() {
    let limit = |_: &Asked| -> Answer {
        (
            429,
            JSON,
            "{\"error\":{\"message\":\"Rate limit reached\"}}".into(),
        )
    };
    let (ai, one, two, _setup) = pair(limit, |_| chat(&egg())).await;
    let (events, mut heard) = mpsc::channel(8);
    let answer = ai.analyze_food(say("an egg"), Some(events)).await;
    assert_eq!(
        (&answer["ok"], &answer["provider"]),
        (&json!(true), &json!("mistral"))
    );
    assert_eq!((one.asked().len(), two.asked().len()), (1, 1));
    let mut texts = Vec::new();
    while let Some(AiEvent::Progress { text }) = heard.recv().await {
        texts.push(text);
    }
    assert_eq!(texts, ["Working out the nutrition", "Asking Mistral"]);

    let (ai, _one, _two, _setup) = pair(|_| chat("I'm sorry, I can't."), |_| chat(&egg())).await;
    assert_eq!(
        ai.analyze_food(say("an egg"), None).await["provider"],
        "mistral"
    );

    let (ai, _one, _two, _setup) = pair(limit, |_| (402, JSON, "secret account data".into())).await;
    let answer = ai.analyze_food(say("an egg"), None).await;
    assert_eq!(answer["error"], "no_credit");
    assert!(
        answer["message"].as_str().unwrap().contains("Mistral")
            && !answer.to_string().contains("secret")
    );
}

#[tokio::test]
async fn a_cut_off_answer_is_asked_for_once_more() {
    let server = Server::start(|asked| {
        if String::from_utf8_lossy(&asked.raw).contains("previous response") {
            return chat(&egg());
        }
        if String::from_utf8_lossy(&asked.raw).contains("only the word OK") {
            return chat("OK");
        }
        (200, JSON, json!({ "choices": [{ "message": { "content": "{\"name\":\"Eg" }, "finish_reason": "length" }] }).to_string())
    })
    .await;
    let setup = Setup::new().at("groq", &server.url);
    let ai = setup.open();
    ai.connect(json!({ "provider": "groq", "key": "k" })).await;
    assert_eq!(
        ai.analyze_food(say("an egg"), None).await["foods"][0]["name"],
        "Egg"
    );
}

#[tokio::test]
async fn photos_need_a_model_that_can_see() {
    let server = Server::start(|asked| {
        if asked.line.contains("models") {
            (404, JSON, String::new())
        } else {
            chat(&egg())
        }
    })
    .await;
    let setup = Setup::new()
        .at("groq", &server.url)
        .at("deepseek", &server.url);
    let ai = setup.open();
    ai.connect(json!({ "provider": "groq", "key": "k", "model": "openai/gpt-oss-20b" }))
        .await;
    assert_eq!(ai.status().await["vision"], false);
    let before = server.asked().len();
    assert_eq!(
        ai.analyze_food(with_photo(), None).await["error"],
        "no_vision"
    );
    assert_eq!(server.asked().len(), before);
    ai.choose(json!({ "provider": "groq", "model": "qwen/qwen3.8-27b" }))
        .await;
    let food = ai
        .analyze_food(
            FoodRequest {
                text: Some("half of it".into()),
                ..with_photo()
            },
            None,
        )
        .await;
    assert_eq!(food["ok"], true, "{food}");
    let sent = server.asked().pop().unwrap().body();
    let content = sent["messages"][1]["content"].as_array().unwrap();
    assert!(
        content[0]["image_url"]["url"]
            .as_str()
            .unwrap()
            .starts_with("data:image/jpeg;base64,")
    );
    assert!(content[1]["text"].as_str().unwrap().contains("half of it"));
    let broken = FoodRequest {
        photos: vec![Photo {
            data: vec![1, 2, 3],
            mime: "image/jpeg".into(),
        }],
        ..FoodRequest::default()
    };
    assert_eq!(ai.analyze_food(broken, None).await["error"], "photo");
}

#[tokio::test]
async fn a_correction_keeps_what_it_does_not_know() {
    let server = Server::start(|_| chat(&json!({ "name": "Eggs", "calories": 144, "protein": 12.6, "carbs": 0.8, "fat": 9.6, "serving_size_grams": 100 }).to_string())).await;
    let setup = Setup::new().at("groq", &server.url);
    let ai = setup.open();
    ai.connect(json!({ "provider": "groq", "key": "k" })).await;
    let old = json!({ "id": "7", "name": "Egg", "brand": "Farm", "photo": "p", "calories": 72, "protein": 6.3, "carbs": 0.4, "fat": 4.8 });
    let food = ai.refine_food(old, "there were two").await["food"].clone();
    assert_eq!(
        (
            &food["id"],
            &food["name"],
            &food["brand"],
            &food["calories"]
        ),
        (&json!("7"), &json!("Eggs"), &json!("Farm"), &json!(144))
    );
    let sent = server.asked().pop().unwrap().body().to_string();
    assert!(sent.contains("there were two") && !sent.contains("\\\"id\\\""));
}

#[tokio::test]
async fn workouts_and_barcodes() {
    let server = Server::start(|asked| {
        if asked.line.starts_with("GET /api/v2/product/4006381333931") {
            return (200, JSON, json!({ "status": 1, "product": { "product_name": "Oats", "nutriments": { "energy-kcal_100g": 370, "proteins_100g": 13 } } }).to_string());
        }
        if asked.line.starts_with("GET /api") { (404, JSON, String::new()) } else { chat("{\"calories\": 210, \"minutes\": 30}") }
    })
    .await;
    let setup = Setup::new()
        .at("groq", &server.url)
        .at("openfoodfacts", &server.url);
    let ai = setup.open();
    assert_eq!(
        ai.lookup_barcode("4006381 333931").await["food"]["calories"],
        370
    );
    assert_eq!(ai.lookup_barcode("40063813").await["error"], "not_found");
    assert_eq!(ai.lookup_barcode("../../x").await["error"], "bad_barcode");
    ai.connect(json!({ "provider": "groq", "key": "k" })).await;
    let burned = ai
        .estimate_workout(
            json!("30 min run"),
            json!({ "weightKg": 70, "name": "Sam" }),
        )
        .await;
    assert_eq!(burned["calories"], 210);
    assert!(!String::from_utf8_lossy(&server.asked().pop().unwrap().raw).contains("Sam"));
}

#[tokio::test]
async fn speech_goes_to_the_next_service_when_one_fails() {
    let failing = Server::start(|asked| {
        if asked.line.contains("chat") {
            chat("OK")
        } else {
            (429, JSON, String::new())
        }
    })
    .await;
    let working = Server::start(|asked| {
        if asked.line.contains("chat") {
            chat("OK")
        } else {
            (200, JSON, "{\"text\":\" two eggs \"}".into())
        }
    })
    .await;
    let setup = Setup::new()
        .at("groq", &failing.url)
        .at("openai", &working.url);
    let ai = setup.open();
    assert_eq!(
        ai.transcribe(vec![1], "audio/webm", None).await["error"],
        "no_speech_ai"
    );
    for provider in ["groq", "openai"] {
        ai.connect(json!({ "provider": provider, "key": "k" }))
            .await;
    }
    let heard = ai
        .transcribe(vec![1; 10], "audio/webm;codecs=opus", Some("pt-BR"))
        .await;
    assert_eq!(
        (&heard["text"], &heard["provider"]),
        (&json!("two eggs"), &json!("openai"))
    );
    let sent = String::from_utf8_lossy(&working.asked().pop().unwrap().raw).into_owned();
    assert!(
        sent.contains("recording.webm")
            && sent.contains("\r\n\r\npt\r\n")
            && sent.contains("audio/webm")
    );
}

#[tokio::test]
async fn grok_and_elevenlabs_have_their_own_ways_to_hear() {
    let server = Server::start(|asked| {
        if asked.line.contains("chat") {
            chat("OK")
        } else {
            (
                200,
                JSON,
                json!({ "text": "two eggs", "data": [] }).to_string(),
            )
        }
    })
    .await;
    for (provider, line, key, fields) in [
        (
            "xai",
            "POST /stt",
            ("authorization", "Bearer k"),
            [
                "\"model\"\r\n\r\ngrok-voice-transcribe-2.0",
                "\"language\"\r\n\r\npt",
            ],
        ),
        (
            "elevenlabs",
            "POST /speech-to-text",
            ("xi-api-key", "k"),
            [
                "\"model_id\"\r\n\r\nscribe_v3",
                "\"language_code\"\r\n\r\npt",
            ],
        ),
    ] {
        let ai = Setup::new().at(provider, &server.url).open();
        let connected = ai
            .connect(json!({ "provider": provider, "key": "k" }))
            .await;
        assert_eq!(connected["ok"], true, "{connected}");
        let heard = ai
            .transcribe(vec![1; 10], "audio/webm", Some("pt-BR"))
            .await;
        assert_eq!(
            (&heard["text"], &heard["provider"]),
            (&json!("two eggs"), &json!(provider))
        );
        let asked = server.asked().pop().unwrap();
        assert_eq!(
            (asked.line.as_str(), asked.header(key.0)),
            (line, Some(key.1))
        );
        let sent = String::from_utf8_lossy(&asked.raw).into_owned();
        let file = sent.find("recording.webm").unwrap();
        for field in fields {
            assert!(
                sent.find(field).is_some_and(|at| at < file),
                "{field}: {sent}"
            );
        }
    }
}

// MARK: Coach

#[derive(Default)]
struct Notes {
    called: Mutex<Vec<String>>,
}

#[async_trait]
impl Diary for Notes {
    fn kind(&self) -> DiaryKind {
        DiaryKind::Computer
    }
    async fn call(&self, name: &str, _: Value) -> Value {
        self.called.lock().unwrap().push(name.into());
        json!({ "ok": true, "entries": [{ "steps": 4321 }] })
    }
    async fn view(&self, _: &str, _: Value) -> Value {
        json!({ "ok": true, "forecast": null })
    }
    async fn act(&self, name: &str, _: Value) -> Value {
        panic!("Coach ran {name}")
    }
    async fn add_photo(&self, _: Photo) -> Value {
        panic!("Coach added a photo")
    }
    async fn photo(&self, _: &str) -> Option<Photo> {
        None
    }
    fn changes(&self) -> broadcast::Receiver<()> {
        broadcast::channel(1).1
    }
}

async fn talk(ai: &Ai, diary: Arc<Notes>, messages: Value) -> (Value, Vec<AiEvent>) {
    let (events, mut heard) = mpsc::channel(100);
    let gather = async {
        let mut all = Vec::new();
        while let Some(event) = heard.recv().await {
            all.push(event);
        }
        all
    };
    tokio::join!(ai.coach(diary, messages, events), gather)
}

fn words(events: &[AiEvent]) -> String {
    events
        .iter()
        .filter_map(|event| {
            if let AiEvent::Text { delta } = event {
                Some(delta.as_str())
            } else {
                None
            }
        })
        .collect()
}

fn check_coach(diary: &Notes, answer: &Value, events: &[AiEvent], text: &str) {
    assert_eq!(answer["ok"], true, "{answer}");
    assert_eq!(answer["text"], text);
    assert_eq!(words(events), text);
    let called = diary.called.lock().unwrap();
    assert!(called.iter().any(|name| name == "get_steps"));
    // The change is only proposed.
    assert!(!called.iter().any(|name| name == "log_water"), "{called:?}");
    assert_eq!(
        (
            &answer["proposals"][0]["name"],
            &answer["proposals"][0]["summary"]
        ),
        (&json!("log_water"), &json!("Log 250 ml of water"))
    );
    let proposals = events
        .iter()
        .filter(|event| matches!(event, AiEvent::Proposal { .. }))
        .count();
    assert_eq!(proposals, 1);
    assert!(
        events
            .iter()
            .any(|event| matches!(event, AiEvent::Tool { name, .. } if name == "get_steps"))
    );
    assert!(matches!(events.last(), Some(AiEvent::Done { .. })));
}

#[tokio::test]
async fn coach_reads_the_diary_and_only_proposes_changes() {
    let server = Server::start(|asked| {
        let body = asked.body();
        let messages = body["messages"].as_array().cloned().unwrap_or_default();
        if body["stream"] != true {
            return chat("OK");
        }
        let results: Vec<&Value> = messages.iter().filter(|message| message["role"] == "tool").collect();
        if results.is_empty() {
            let call = |index: u8, name: &str, args: &str| json!({ "index": index, "id": format!("c{index}"), "type": "function", "function": { "name": name, "arguments": args } });
            return stream(&[
                json!({ "choices": [{ "delta": { "content": "Let me look." } }] }),
                json!({ "choices": [{ "delta": { "tool_calls": [call(0, "get_steps", "{\"from\":\"2026-01-01\",\"to\":\"2026-01-02\"}"), call(1, "log_water", "{\"amount\":250,\"unit\":\"ml\"}"), call(2, "erase_all", "{}")] } }] }),
                json!({ "choices": [{ "delta": {}, "finish_reason": "tool_calls" }] }),
            ]);
        }
        assert_eq!((results.len(), &results[0]["tool_call_id"]), (3, &json!("c0")));
        assert!(results[0]["content"].as_str().unwrap().contains("4321"));
        assert!(results[1]["content"].as_str().unwrap().contains("Nothing is saved"));
        assert!(results[2]["content"].as_str().unwrap().contains("no such function"));
        stream(&[json!({ "choices": [{ "delta": { "content": "You walked " } }] }), json!({ "choices": [{ "delta": { "content": "4321 steps." }, "finish_reason": "stop" }] })])
    })
    .await;
    let setup = Setup::new().at("groq", &server.url);
    let ai = setup.open();
    ai.connect(json!({ "provider": "groq", "key": "k" })).await;
    ai.choose(json!({ "context": "I'm vegan." })).await;
    let diary = Arc::new(Notes::default());
    let (answer, events) = talk(
        &ai,
        diary.clone(),
        json!([{ "role": "user", "content": "How far did I walk? And log 250 ml" }]),
    )
    .await;
    check_coach(
        &diary,
        &answer,
        &events,
        "Let me look.\n\nYou walked 4321 steps.",
    );
    let sent = server.asked().pop().unwrap().body();
    assert!(
        sent["messages"][0]["content"]
            .as_str()
            .unwrap()
            .contains("I'm vegan.")
    );
    // Showing screens is for the phone.
    assert!(
        sent["tools"]
            .as_array()
            .unwrap()
            .iter()
            .all(|tool| tool["function"]["name"] != "show_screen")
    );
    let (nothing, _) = talk(&ai, diary, json!([])).await;
    assert_eq!(nothing["error"], "bad_request");
}

#[tokio::test]
async fn claude_gets_its_thoughts_back_after_a_tool() {
    let thought = json!({ "type": "thinking", "thinking": "Steps", "signature": "signed" });
    let hidden = json!({ "type": "redacted_thinking", "data": "secret" });
    let before = [thought.clone(), hidden.clone()];
    let server = Server::start(move |asked| {
        let body = asked.body();
        if body["stream"] != true {
            return (
                200,
                JSON,
                json!({ "content": [{ "type": "text", "text": "OK" }], "stop_reason": "end_turn" })
                    .to_string(),
            );
        }
        let start = |block: Value| json!({ "type": "content_block_start", "content_block": block });
        let delta = |delta: Value| json!({ "type": "content_block_delta", "delta": delta });
        let stop = json!({ "type": "content_block_stop" });
        let Some(turn) = body["messages"]
            .as_array()
            .unwrap()
            .iter()
            .find(|message| message["role"] == "assistant")
        else {
            return stream(&[
                start(json!({ "type": "thinking", "thinking": "", "signature": "" })),
                delta(json!({ "type": "thinking_delta", "thinking": "Steps" })),
                delta(json!({ "type": "signature_delta", "signature": "signed" })),
                stop.clone(),
                start(hidden.clone()),
                stop.clone(),
                start(json!({ "type": "tool_use", "id": "t", "name": "get_steps", "input": {} })),
                delta(json!({ "type": "input_json_delta", "partial_json": "{}" })),
                stop,
                json!({ "type": "message_delta", "delta": { "stop_reason": "tool_use" } }),
            ]);
        };
        assert_eq!(turn["content"].as_array().unwrap()[..2], before);
        stream(&[
            start(json!({ "type": "text", "text": "" })),
            delta(json!({ "type": "text_delta", "text": "4321 steps." })),
            stop,
            json!({ "type": "message_delta", "delta": { "stop_reason": "end_turn" } }),
        ])
    })
    .await;
    let ai = Setup::new().at("anthropic", &server.url).open();
    ai.connect(json!({ "provider": "anthropic", "key": "k" }))
        .await;
    let question = json!([{ "role": "user", "content": "How far did I walk?" }]);
    let (answer, _) = talk(&ai, Arc::default(), question).await;
    assert_eq!(answer["text"], "4321 steps.", "{answer}");
    let sent = server.asked().pop().unwrap().body();
    assert_eq!(
        (&sent["model"], &sent["output_config"], &sent["max_tokens"]),
        (
            &json!("claude-haiku-5-5"),
            &json!({ "effort": "low" }),
            &json!(2048 + 8192)
        )
    );
    for refused in ["thinking", "temperature", "top_p", "top_k"] {
        assert!(sent[refused].is_null(), "{refused}");
    }
}

/// GMI Cloud sells OpenAI's models as `openai/…`: GPT-6.2 and 6.3 take functions on the
/// Responses API only, and every GPT takes `max_completion_tokens`.
#[tokio::test]
async fn gmi_cloud_gets_openai_models_the_way_it_documents_them() {
    let server = Server::start(|asked| {
        let body = asked.body();
        if asked.line.ends_with("/responses") {
            let results = body["input"].as_array().unwrap().iter().filter(|item| item["type"] == "function_call_output").count();
            let output = if results == 0 {
                json!([{ "type": "function_call", "call_id": "c0", "name": "get_steps", "arguments": "{\"from\":\"2026-01-01\",\"to\":\"2026-01-02\"}" },
                    { "type": "function_call", "call_id": "c1", "name": "log_water", "arguments": "{\"amount\":250,\"unit\":\"ml\"}" }])
            } else {
                json!([{ "type": "message", "content": [{ "type": "output_text", "text": "You walked 4321 steps." }] }])
            };
            return (200, JSON, json!({ "status": "completed", "output": output }).to_string());
        }
        if body["messages"].to_string().contains("only the word OK") { chat("OK") } else { chat(&egg()) }
    })
    .await;
    let setup = Setup::new().at("gmi", format!("{}/v1", server.url));
    let ai = setup.open();

    for model in [
        "openai/gpt-6.2-sol",
        "openai/gpt-6.2-astra",
        "openai/gpt-6.3-astra",
    ] {
        let connected = ai
            .connect(json!({ "provider": "gmi", "key": "k", "model": model }))
            .await;
        assert_eq!(connected["ok"], true, "{connected}");
        let food = ai.analyze_food(say("an egg"), None).await;
        assert_eq!(food["ok"], true, "{food}");
        let asked = server.asked().pop().unwrap();
        assert_eq!(asked.line, "POST /v1/chat/completions", "{model}");
        let body = asked.body();
        assert_eq!(body["max_completion_tokens"], 2048, "{body}");
        assert!(body["max_tokens"].is_null(), "{body}");

        let diary = Arc::new(Notes::default());
        let (answer, events) = talk(
            &ai,
            diary.clone(),
            json!([{ "role": "user", "content": "How far did I walk? And log 250 ml" }]),
        )
        .await;
        check_coach(&diary, &answer, &events, "You walked 4321 steps.");
        let asked = server.asked().pop().unwrap();
        assert_eq!(
            (asked.line.as_str(), asked.header("authorization")),
            ("POST /v1/responses", Some("Bearer k")),
            "{model}"
        );
        let body = asked.body();
        assert_eq!(
            (&body["model"], &body["tools"][0]["type"]),
            (&json!(model), &json!("function"))
        );
        assert!(
            body["messages"].is_null() && body["max_tokens"].is_null(),
            "{body}"
        );
    }
}

/// Where GMI Cloud's own examples keep functions on Chat Completions, so does Coach.
#[tokio::test]
async fn gmi_cloud_keeps_other_models_on_chat_completions() {
    let server = Server::start(|asked| {
        if asked.body()["stream"] != true {
            return chat("OK");
        }
        stream(&[
            json!({ "choices": [{ "delta": { "content": "Hello." }, "finish_reason": "stop" }] }),
        ])
    })
    .await;
    let setup = Setup::new().at("gmi", format!("{}/v1", server.url));
    let ai = setup.open();
    for (model, limit, effort) in [
        ("openai/gpt-6-sol", "max_completion_tokens", json!("none")),
        ("openai/gpt-6.1-sol", "max_completion_tokens", Value::Null),
        ("Qwen/Qwen3.8-Flash", "max_tokens", Value::Null),
    ] {
        ai.connect(json!({ "provider": "gmi", "key": "k", "model": model }))
            .await;
        let (answer, _) = talk(
            &ai,
            Arc::new(Notes::default()),
            json!([{ "role": "user", "content": "Hi" }]),
        )
        .await;
        assert_eq!(answer["ok"], true, "{answer}");
        let asked = server.asked().pop().unwrap();
        assert_eq!(asked.line, "POST /v1/chat/completions", "{model}");
        let body = asked.body();
        assert!(body[limit].is_number(), "{model}: {body}");
        assert_eq!(body["reasoning_effort"], effort, "{model}");
        assert!(!body["tools"].as_array().unwrap().is_empty());
    }
}

#[tokio::test]
async fn coach_works_with_a_model_that_knows_no_functions() {
    let server = Server::start(|asked| {
        let body = asked.body();
        if body["tools"].is_array() {
            return (400, JSON, "{\"error\":\"tiny does not support tools\"}".into());
        }
        let all = body.to_string();
        if all.contains("Result of get_steps") {
            return chat("You walked 4321 steps.");
        }
        if all.contains("Calling a function") {
            return chat("```json\n{\"calls\":[{\"name\":\"get_steps\",\"args\":{\"from\":\"a\",\"to\":\"b\"}},{\"name\":\"log_water\",\"args\":{\"amount\":250,\"unit\":\"ml\"}}]}\n```");
        }
        chat("OK")
    })
    .await;
    let setup = Setup::new();
    let ai = setup.open();
    ai.connect(
        json!({ "provider": "custom", "baseUrl": format!("{}/v1", server.url), "model": "tiny" }),
    )
    .await;
    let diary = Arc::new(Notes::default());
    let (answer, events) = talk(
        &ai,
        diary.clone(),
        json!({ "messages": [{ "role": "user", "content": "Steps?" }] }),
    )
    .await;
    check_coach(&diary, &answer, &events, "You walked 4321 steps.");
}

// MARK: Programs

#[cfg(unix)]
mod with_programs {
    use std::time::Duration;

    use base64::{Engine, prelude::BASE64_STANDARD};

    use super::*;

    /// Like Claude Code: remembers what it got and answers in its format.
    const CLAUDE: &str = r#"
if [ "$1" = "--version" ]; then echo "2.1.358 (Claude Code)"; exit 0; fi
if [ "$1" = "auth" ]; then echo '{"loggedIn": true, "email": "sam@example.com"}'; exit 0; fi
cat > "$DIR/stdin"
printf '%s\n' "$@" > "$DIR/args"
cp system.txt "$DIR/system"
ls -a > "$DIR/files"
if grep -q "Result of get_steps" "$DIR/stdin"; then TEXT='You walked 4321 steps.'
elif grep -q "Calling a function" system.txt; then TEXT='{\"calls\":[{\"name\":\"get_steps\",\"args\":{\"from\":\"a\",\"to\":\"b\"}},{\"name\":\"log_water\",\"args\":{\"amount\":250,\"unit\":\"ml\"}}]}'
else TEXT='{\"name\":\"Egg\",\"calories\":72,\"protein\":6.3,\"carbs\":0.4,\"fat\":4.8}'; fi
echo '{"type":"system","subtype":"init"}'
echo "{\"type\":\"stream_event\",\"event\":{\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"$TEXT\"}}}"
echo "{\"type\":\"result\",\"is_error\":false,\"result\":\"$TEXT\"}"
"#;

    #[tokio::test]
    async fn claude_code() {
        let setup = Setup::new().program("claude", CLAUDE);
        let ai = setup.open();
        let list = ai.providers().await;
        let claude = &list["providers"][0];
        assert_eq!(
            (
                &claude["id"],
                &claude["ready"],
                &claude["version"],
                &claude["signedIn"]
            ),
            (
                &json!("claude-code"),
                &json!(true),
                &json!("2.1.358"),
                &json!(true)
            )
        );
        assert!(!list.to_string().contains("sam@example.com"));
        assert_eq!(
            ai.connect(json!({ "provider": "claude-code" })).await["model"],
            "sonnet"
        );

        let words = "an egg; $(touch /tmp/pwned) \"quoted\" `x` %PATH%";
        let food = ai
            .analyze_food(
                FoodRequest {
                    text: Some(words.into()),
                    ..with_photo()
                },
                None,
            )
            .await;
        assert_eq!(food["foods"][0]["name"], "Egg", "{food}");
        let read = |name: &str| std::fs::read_to_string(setup.folder.path().join(name)).unwrap();
        // What the person wrote never gets near a command line.
        assert!(!read("args").contains("egg"));
        let message: Value = serde_json::from_str(&read("stdin")).unwrap();
        assert!(
            message["message"]["content"][1]["text"]
                .as_str()
                .unwrap()
                .contains(words)
        );
        assert!(
            BASE64_STANDARD
                .decode(
                    message["message"]["content"][0]["source"]["data"]
                        .as_str()
                        .unwrap()
                )
                .is_ok()
        );
        assert_eq!(
            read("files").split_whitespace().collect::<Vec<_>>(),
            [".", "..", "system.txt"]
        );
        assert!(read("args").contains("--tools\n\n"));

        let diary = Arc::new(Notes::default());
        let (answer, events) = talk(&ai, diary.clone(), json!([{ "role": "user", "content": "Steps?" }, { "role": "assistant", "content": "When?" }, { "role": "user", "content": "Today" }])).await;
        check_coach(&diary, &answer, &events, "You walked 4321 steps.");
    }

    #[tokio::test]
    async fn a_key_that_pays_instead_of_the_plan_is_named() {
        let codex = "[ \"$1\" = login ] && echo 'Not logged in' && exit 1\necho 'codex-cli 1.0.0'";
        let setup = Setup::new()
            .program("claude", CLAUDE)
            .program("codex", codex)
            .env("ANTHROPIC_API_KEY", "sk-ant-1")
            .env("OPENAI_API_KEY", "sk-1");
        let list = setup.open().providers().await;
        let (claude, other) = (&list["providers"][0], &list["providers"][1]);
        assert_eq!(
            (&claude["billsKey"], &claude["status"]),
            (
                &json!("ANTHROPIC_API_KEY"),
                &json!("Installed, bills ANTHROPIC_API_KEY")
            )
        );
        assert!(
            claude["note"]
                .as_str()
                .unwrap()
                .contains("instead of your plan")
        );
        assert!(!list.to_string().contains("sk-ant-1"));
        // Codex doesn't use this one when it runs without a window.
        assert_eq!(
            (&other["billsKey"], &other["ready"]),
            (&Value::Null, &json!(false))
        );

        let setup = setup.env("CODEX_API_KEY", "sk-2");
        let ai = setup.open();
        assert_eq!(ai.providers().await["providers"][1]["ready"], true);
        ai.connect(json!({ "provider": "claude-code" })).await;
        assert_eq!(ai.status().await["billsKey"], "ANTHROPIC_API_KEY");
    }

    #[tokio::test]
    async fn slow_programs_dont_hold_up_the_list() {
        let opencode = r#"[ "$1" = "--version" ] && echo "1.0.0" && exit 0
echo x >> "$DIR/asked"
while [ ! -f "$DIR/go" ]; do sleep 0.02; done
echo "a/model""#;
        let codex = r#"while [ ! -f "$DIR/go" ]; do sleep 0.02; done
echo "codex-cli 1.0.0""#;
        let mut setup = Setup::new()
            .program("opencode", opencode)
            .program("codex", codex);
        setup.soon = std::time::Duration::from_millis(100);
        let ai = setup.open();
        let about = |list: &Value, id: &str| {
            let all = list["providers"].as_array().unwrap();
            all.iter().find(|one| one["id"] == id).unwrap().clone()
        };
        let first = ai.providers().await;
        let codex = about(&first, "codex");
        assert_eq!(
            (&codex["checking"], &codex["status"], &codex["ready"]),
            (&json!(true), &json!("Checking"), &json!(true))
        );
        assert_eq!(about(&first, "opencode")["loadingModels"], true);
        assert_eq!(about(&first, "groq")["checking"], false);

        ai.providers().await;
        std::fs::write(setup.folder.path().join("go"), "").unwrap();
        let mut last = Value::Null;
        for _ in 0..100 {
            last = ai.providers().await;
            let all = last["providers"].as_array().unwrap();
            if !all
                .iter()
                .any(|one| one["checking"] == true || one["loadingModels"] == true)
            {
                break;
            }
        }
        assert_eq!(about(&last, "codex")["version"], "1.0.0");
        let models = about(&last, "opencode")["models"].to_string();
        assert!(models.contains("a/model"), "{models}");
        // Asking again joined the look that was going on.
        let asked = std::fs::read_to_string(setup.folder.path().join("asked")).unwrap();
        assert_eq!(asked.lines().count(), 1);
    }

    #[tokio::test]
    async fn problems_of_programs() {
        let limit = r#"[ "$1" = "--version" ] && echo "codex-cli 0.180.0" && exit 0
            [ "$1" = "login" ] && echo "Logged in using ChatGPT" && exit 0
            cat > /dev/null; echo '{"type":"error","message":"You’ve hit your usage limit. Upgrade or try again at Dec 27th, 2026 10:00 AM."}'; exit 1"#;
        let signed_out = "[ \"$1\" = --version ] && echo 1.0.0 && exit 0\ncat > /dev/null; echo 'Error: No authentication information found.' >&2; exit 1";
        let ai = Setup::new()
            .program("codex", limit)
            .program("copilot", signed_out);
        let opened = ai.open();
        let codex = opened.connect(json!({ "provider": "codex" })).await;
        assert_eq!(codex["error"], "quota");
        assert!(
            codex["message"]
                .as_str()
                .unwrap()
                .contains("Dec 27th, 2026 10:00 AM")
        );
        let copilot = opened.connect(json!({ "provider": "copilot" })).await;
        assert_eq!(
            (&copilot["error"], &copilot["signIn"]),
            (&json!("signed_out"), &json!("copilot login"))
        );
        let goose = opened.connect(json!({ "provider": "goose" })).await;
        assert_eq!(goose["error"], "not_installed");
        assert!(
            goose["installHint"]
                .as_str()
                .unwrap()
                .starts_with("https://")
        );
        assert_eq!(
            opened
                .connect(json!({ "provider": "codex", "model": "x --yolo" }))
                .await["error"],
            "model_gone"
        );
    }

    #[tokio::test]
    async fn cancelling_ends_the_program_and_its_children() {
        let setup = Setup::new().program(
            "goose",
            "cat > /dev/null\nsleep 60 &\necho $! > \"$DIR/child\"\nwait",
        );
        let ai = setup.open();
        let asked = tokio::time::timeout(
            Duration::from_millis(1500),
            ai.connect(json!({ "provider": "goose" })),
        )
        .await;
        assert!(asked.is_err());
        let child = std::fs::read_to_string(setup.folder.path().join("child")).unwrap();
        tokio::time::sleep(Duration::from_millis(300)).await;
        let alive = std::process::Command::new("kill")
            .args(["-0", child.trim()])
            .stderr(std::process::Stdio::null())
            .status()
            .unwrap()
            .success();
        assert!(!alive);
    }

    #[tokio::test]
    async fn whisper_on_this_computer() {
        let whisper = "printf '%s\\n' \"$@\" > \"$DIR/args\"\necho ' Two eggs'\necho ' and toast.'";
        let setup = Setup::new().program("whisper-cli", whisper);
        let model = setup.folder.path().join("ggml-base.bin");
        std::fs::write(&model, "x").unwrap();
        let setup = setup.env("WHISPER_MODEL", model.to_str().unwrap());
        let ai = setup.open();
        assert_eq!(ai.status().await["speech"]["provider"], "whisper");
        let heard = ai.transcribe(vec![1], "audio/wav", Some("de")).await;
        assert_eq!(heard["text"], "Two eggs and toast.");
        assert!(
            std::fs::read_to_string(setup.folder.path().join("args"))
                .unwrap()
                .contains("-l\nde\n")
        );
    }
}

/// Asks a real program one small thing, only by hand:
/// `FUD_AI_REAL=claude-code FUD_AI_REAL_PHOTO=egg.webp cargo test -p fud-assistant real_program -- --ignored --nocapture`
#[tokio::test]
#[ignore = "uses the person's own plan"]
async fn real_program() {
    let provider = std::env::var("FUD_AI_REAL").unwrap();
    let model = std::env::var("FUD_AI_REAL_MODEL").unwrap_or_else(|_| "sonnet".into());
    let home = tempfile::tempdir().unwrap();
    let ai = Ai::new(
        home.path(),
        Options {
            places: Places::system(),
            keychain: false,
            addresses: HashMap::new(),
            browser: false,
            soon: std::time::Duration::from_secs(60),
        },
    );
    let account = json!({ "selected": { "provider": provider, "model": model }, "accounts": { &provider: { "key": "none", "model": model } } });
    std::fs::write(home.path().join("ai.json"), account.to_string()).unwrap();
    let started = std::time::Instant::now();
    if provider == "list" {
        // Asks no AI anything.
        for about in ai.providers().await["providers"].as_array().unwrap() {
            let models = about["models"].as_array().unwrap().len();
            println!(
                "{} | {} | {} | {models} models | {}",
                about["name"], about["status"], about["version"], about["ready"]
            );
        }
        return println!("{:?}", started.elapsed());
    }
    if let Ok(file) = std::env::var("FUD_AI_REAL_PHOTO") {
        let photos = vec![Photo {
            data: std::fs::read(file).unwrap(),
            mime: "image/webp".into(),
        }];
        println!(
            "{:#}",
            ai.analyze_food(
                FoodRequest {
                    photos,
                    kind: "food".into(),
                    ..FoodRequest::default()
                },
                None
            )
            .await
        );
    } else {
        let diary = Arc::new(Notes::default());
        let (answer, events) = talk(&ai, diary.clone(), json!([{ "role": "user", "content": "Look up my steps of today, then log 250 ml of water. Answer in one short sentence." }])).await;
        println!(
            "{answer:#}\n{events:#?}\n{:?}",
            diary.called.lock().unwrap()
        );
    }
    println!("{:?}", started.elapsed());
}
