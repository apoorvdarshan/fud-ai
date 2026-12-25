//! The rules that keep other websites, other computers and other people out.
use std::{sync::Arc, time::Duration};

use async_trait::async_trait;
use axum::{
    Router,
    body::Body,
    http::{Request, Response, StatusCode},
};
use fud_types::{
    AiEvent, Assistant, Diary, DiaryKind, Events, FoodRequest, Photo, Value, fail, json, ok,
};
use http_body_util::BodyExt;
use tokio::sync::broadcast;
use tower::ServiceExt;

use crate::{App, sessions::Sessions};

const HOST: &str = "127.0.0.1:4877";
const OWN: &str = "http://127.0.0.1:4877";
const JPEG: [u8; 4] = [0xff, 0xd8, 0xff, 0xe0];

struct Fake(broadcast::Sender<()>);

#[async_trait]
impl Diary for Fake {
    fn kind(&self) -> DiaryKind {
        DiaryKind::Computer
    }
    async fn call(&self, name: &str, args: Value) -> Value {
        ok(json!({ "called": name, "args": args }))
    }
    async fn view(&self, name: &str, args: Value) -> Value {
        ok(json!({ "view": name, "args": args }))
    }
    async fn act(&self, name: &str, args: Value) -> Value {
        ok(json!({ "act": name, "args": args }))
    }
    async fn add_photo(&self, photo: Photo) -> Value {
        ok(json!({ "id": "p1", "type": photo.mime }))
    }
    async fn photo(&self, id: &str) -> Option<Photo> {
        if id == "p1?small" {
            return Some(Photo {
                data: [&JPEG[..], b"small"].concat(),
                mime: "image/jpeg".into(),
            });
        }
        // Anything that got past the check of ids would be found.
        (id != "gone" && !id.contains('?')).then(|| Photo {
            data: JPEG.to_vec(),
            mime: "image/jpeg".into(),
        })
    }
    fn changes(&self) -> broadcast::Receiver<()> {
        self.0.subscribe()
    }
}

#[async_trait]
impl Assistant for Fake {
    async fn providers(&self) -> Value {
        ok(json!({ "providers": [] }))
    }
    async fn status(&self) -> Value {
        ok(json!({ "ready": true }))
    }
    async fn connect(&self, _: Value) -> Value {
        ok(json!({}))
    }
    async fn disconnect(&self, _: &str) -> Value {
        ok(json!({}))
    }
    async fn choose(&self, _: Value) -> Value {
        ok(json!({}))
    }
    async fn analyze_food(&self, request: FoodRequest, events: Option<Events>) -> Value {
        let events = events.expect("the page wants to see progress");
        let _ = events
            .send(AiEvent::Progress {
                text: "Looking".into(),
            })
            .await;
        match request.text.as_deref() {
            Some("fail") => fail("rate_limited", "Wait a minute."),
            Some("panic") => panic!("on purpose"),
            _ => ok(json!({ "foods": [], "photos": request.photos.len() })),
        }
    }
    async fn refine_food(&self, _: Value, _: &str) -> Value {
        ok(json!({}))
    }
    async fn lookup_barcode(&self, code: &str) -> Value {
        ok(json!({ "code": code }))
    }
    async fn coach(&self, _: Arc<dyn Diary>, _: Value, events: Events) -> Value {
        let _ = events.send(AiEvent::Text { delta: "Hi".into() }).await;
        ok(json!({ "text": "Hi" }))
    }
    async fn transcribe(&self, audio: Vec<u8>, mime: &str, _: Option<&str>) -> Value {
        ok(json!({ "text": format!("{} {mime}", audio.len()) }))
    }
    async fn estimate_workout(&self, _: Value, _: Value) -> Value {
        ok(json!({}))
    }
}

struct Server {
    app: Router,
    sessions: Arc<Sessions>,
    changed: broadcast::Sender<()>,
}

fn server() -> Server {
    let changed = broadcast::channel(4).0;
    let fake = Arc::new(Fake(changed.clone()));
    let sessions = Arc::new(Sessions::open(None));
    let app = crate::router(App {
        diary: fake.clone(),
        ai: fake,
        sessions: sessions.clone(),
        port: 4877,
    });
    Server {
        app,
        sessions,
        changed,
    }
}

impl Server {
    fn cookie(&self) -> String {
        format!(
            "fud_ai_web={}",
            self.sessions.trade(&self.sessions.new_key()).unwrap()
        )
    }
    async fn send(&self, request: Request<Body>) -> Response<Body> {
        self.app.clone().oneshot(request).await.unwrap()
    }
    /// A request the page itself would make, with these headers changed (`""` leaves one out).
    async fn ask(
        &self,
        method: &str,
        path: &str,
        changed: &[(&str, &str)],
        body: impl Into<Body>,
    ) -> Response<Body> {
        let cookie = self.cookie();
        let mut headers = vec![
            ("host", HOST),
            ("cookie", &cookie),
            ("sec-fetch-site", "same-origin"),
        ];
        if method == "POST" {
            headers.extend([("origin", OWN), ("content-type", "application/json")]);
        }
        headers.retain(|(name, _)| !changed.iter().any(|(other, _)| other == name));
        headers.extend(changed.iter().filter(|(_, value)| !value.is_empty()));
        let mut request = Request::builder().method(method).uri(path);
        for (name, value) in headers {
            request = request.header(name, value);
        }
        self.send(request.body(body.into()).unwrap()).await
    }
}

async fn text(response: Response<Body>) -> String {
    String::from_utf8(
        response
            .into_body()
            .collect()
            .await
            .unwrap()
            .to_bytes()
            .to_vec(),
    )
    .unwrap()
}

async fn value(response: Response<Body>) -> Value {
    serde_json::from_str(&text(response).await).unwrap()
}

const VIEW: &str = r#"{"name":"home"}"#;

#[tokio::test]
async fn the_page_can_read_and_change() {
    let server = server();
    for (path, key) in [
        ("/api/view", "view"),
        ("/api/call", "called"),
        ("/api/act", "act"),
    ] {
        let response = server.ask("POST", path, &[], VIEW).await;
        assert_eq!(response.status(), StatusCode::OK);
        assert_eq!(response.headers()["cache-control"], "no-store");
        assert_eq!(
            value(response).await,
            json!({ "ok": true, key: "home", "args": {} })
        );
    }
    // The diary doesn't know the AI; the server adds it.
    let state = value(
        server
            .ask("POST", "/api/view", &[], r#"{"name":"state"}"#)
            .await,
    )
    .await;
    assert_eq!(state["ai"]["ready"], true);
    let host = [
        ("host", "localhost:4877"),
        ("origin", "http://localhost:4877"),
    ];
    assert_eq!(
        server.ask("POST", "/api/view", &host, VIEW).await.status(),
        StatusCode::OK
    );
}

#[tokio::test]
async fn another_name_for_this_computer_is_refused() {
    let server = server();
    for host in [
        "evil.example",
        "evil.example:4877",
        "127.0.0.1",
        "127.0.0.1:80",
        "127.0.0.1:4877.evil.example",
        "[::1]:4877",
        "",
    ] {
        for (method, path) in [
            ("GET", "/"),
            ("POST", "/api/view"),
            ("POST", "/api/session"),
        ] {
            let response = server.ask(method, path, &[("host", host)], VIEW).await;
            assert_eq!(response.status(), StatusCode::FORBIDDEN, "{host} {path}");
        }
    }
}

#[tokio::test]
async fn other_websites_are_refused() {
    let server = server();
    for origin in [
        "https://evil.example",
        "null",
        "http://127.0.0.1:3000",
        "http://localhost:4877",
        "https://127.0.0.1:4877",
        "",
    ] {
        for path in ["/api/view", "/api/act", "/api/photo", "/api/session"] {
            let response = server.ask("POST", path, &[("origin", origin)], VIEW).await;
            assert_eq!(response.status(), StatusCode::FORBIDDEN, "{origin} {path}");
        }
    }
    for site in ["cross-site", "same-site"] {
        for path in ["/api/photo/p1", "/api/events"] {
            let response = server
                .ask("GET", path, &[("sec-fetch-site", site)], "")
                .await;
            assert_eq!(response.status(), StatusCode::FORBIDDEN, "{site} {path}");
        }
    }
    // A form of another site can only send these kinds.
    let form = [("content-type", "text/plain")];
    assert_eq!(
        server.ask("POST", "/api/act", &form, VIEW).await.status(),
        StatusCode::UNSUPPORTED_MEDIA_TYPE
    );
}

#[tokio::test]
async fn everything_private_needs_the_cookie() {
    let server = server();
    let private = [
        ("POST", "/api/view"),
        ("POST", "/api/call"),
        ("POST", "/api/act"),
        ("POST", "/api/ai"),
        ("POST", "/api/ai/food"),
        ("POST", "/api/ai/coach"),
        ("POST", "/api/ai/transcribe"),
        ("POST", "/api/photo"),
        ("GET", "/api/photo/p1"),
        ("GET", "/api/events"),
    ];
    for (method, path) in private {
        for cookie in ["", "fud_ai_web=", "fud_ai_web=guess", "other=1"] {
            let response = server.ask(method, path, &[("cookie", cookie)], VIEW).await;
            assert_eq!(
                response.status(),
                StatusCode::UNAUTHORIZED,
                "{path} {cookie}"
            );
            assert_eq!(value(response).await["error"], "locked");
        }
    }
}

#[tokio::test]
async fn the_opening_key_works_once() {
    let server = server();
    let body = json!({ "key": server.sessions.new_key() }).to_string();
    let trade = || server.ask("POST", "/api/session", &[("cookie", "")], body.clone());
    let first = trade().await;
    assert_eq!(first.status(), StatusCode::OK);
    let set = first.headers()["set-cookie"].to_str().unwrap().to_owned();
    for part in ["HttpOnly", "SameSite=Strict", "Path=/"] {
        assert!(set.contains(part), "{set}");
    }
    assert!(!set.contains(server.sessions.new_key().as_str()));
    let cookie = set.split(';').next().unwrap();
    assert_eq!(
        server
            .ask("POST", "/api/view", &[("cookie", cookie)], VIEW)
            .await
            .status(),
        StatusCode::OK
    );

    let second = trade().await;
    assert_eq!(second.status(), StatusCode::UNAUTHORIZED);
    assert!(!second.headers().contains_key("set-cookie"));
    for wrong in [r#"{"key":""}"#, r#"{"key":"0000"}"#] {
        assert_eq!(
            server
                .ask("POST", "/api/session", &[], wrong)
                .await
                .status(),
            StatusCode::UNAUTHORIZED
        );
    }
}

#[test]
fn browsers_are_remembered_as_hashes_only() {
    let folder = tempfile::tempdir().unwrap();
    let file = folder.path().join("fud-ai/web-sessions.json");
    let sessions = Sessions::open(Some(file.clone()));
    let cookie = sessions.trade(&sessions.new_key()).unwrap();
    let saved = std::fs::read_to_string(&file).unwrap();
    assert!(!saved.contains(&cookie));
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        assert_eq!(
            std::fs::metadata(&file).unwrap().permissions().mode() & 0o777,
            0o600
        );
    }
    assert!(Sessions::open(Some(file.clone())).knows(&cookie));
    // What the file holds doesn't let anyone in, and what has run out is forgotten.
    let hash = serde_json::from_str::<Value>(&saved)
        .unwrap()
        .as_object()
        .unwrap()
        .keys()
        .next()
        .unwrap()
        .clone();
    assert!(!Sessions::open(Some(file.clone())).knows(&hash));
    std::fs::write(&file, json!({ hash: 1 }).to_string()).unwrap();
    assert!(!Sessions::open(Some(file)).knows(&cookie));
}

#[tokio::test]
async fn every_answer_has_the_safety_headers() {
    let server = server();
    let refused = server
        .ask("GET", "/", &[("host", "evil.example")], "")
        .await;
    let missing = server.ask("GET", "/nothing", &[], "").await;
    assert_eq!(missing.status(), StatusCode::NOT_FOUND);
    for response in [
        server.ask("GET", "/", &[], "").await,
        server.ask("POST", "/api/view", &[], VIEW).await,
        refused,
        missing,
    ] {
        let headers = response.headers();
        let policy = headers["content-security-policy"].to_str().unwrap();
        for part in [
            "default-src 'none'",
            "script-src 'self';",
            "connect-src 'self';",
            "frame-ancestors 'none'",
        ] {
            assert!(policy.contains(part), "{policy}");
        }
        assert!(!policy.contains("unsafe"));
        assert_eq!(headers["x-content-type-options"], "nosniff");
        assert_eq!(headers["x-frame-options"], "DENY");
        assert_eq!(headers["cross-origin-resource-policy"], "same-origin");
        assert!(!headers.contains_key("access-control-allow-origin"));
    }
}

#[tokio::test]
async fn the_page_has_nothing_the_policy_would_block() {
    let server = server();
    let page = text(server.ask("GET", "/", &[("cookie", "")], "").await).await;
    assert!(page.contains("<script"));
    for piece in page.split("<script").skip(1) {
        assert!(
            piece.split('>').next().unwrap().contains("src=\"/"),
            "a script inside the page"
        );
    }
    assert!(!page.contains("<style") && !page.contains("style=\"") && !page.contains("https://"));
    for path in [
        "/app.js",
        "/lib.js",
        "/home.css",
        "/manifest.webmanifest",
        "/pages/home.js",
        "/pages/onboarding.js",
    ] {
        let response = server.ask("GET", path, &[("cookie", "")], "").await;
        assert_eq!(response.status(), StatusCode::OK, "{path}");
        let tag = response.headers()["etag"].to_str().unwrap().to_owned();
        let again = server
            .ask("GET", path, &[("if-none-match", &tag)], "")
            .await;
        assert_eq!(again.status(), StatusCode::NOT_MODIFIED);
    }
}

/// Everything the first page needs is asked for at once, not one import after another.
#[test]
fn the_first_page_loads_in_one_go() {
    let public = std::path::Path::new(env!("CARGO_MANIFEST_DIR")).join("public");
    let read =
        |path: &str| std::fs::read_to_string(public.join(path.trim_start_matches('/'))).unwrap();
    let page = read("index.html");
    let (mut open, mut seen) = (
        vec!["/app.js".to_owned(), "/pages/home.js".to_owned()],
        Vec::new(),
    );
    while let Some(path) = open.pop() {
        if seen.contains(&path) {
            continue;
        }
        assert!(
            page.contains(&format!("href=\"{path}\"")) || path == "/app.js",
            "{path} isn't in index.html"
        );
        for piece in read(&path).split(" from \"").skip(1) {
            open.push(piece.split('"').next().unwrap().to_owned());
        }
        seen.push(path);
    }
    assert_eq!(
        page.matches("modulepreload").count(),
        seen.len() - 1,
        "index.html loads more than it needs"
    );
}

#[cfg(packed)]
#[tokio::test]
async fn files_come_compressed() {
    let server = server();
    let mut sizes = Vec::new();
    for (accepted, encoding) in [
        ("gzip, deflate, br, zstd", Some("br")),
        ("gzip, deflate", Some("gzip")),
        ("", None),
    ] {
        let response = server
            .ask("GET", "/ui.js", &[("accept-encoding", accepted)], "")
            .await;
        assert_eq!(
            response
                .headers()
                .get("content-encoding")
                .map(|value| value.to_str().unwrap()),
            encoding
        );
        sizes.push(
            response
                .into_body()
                .collect()
                .await
                .unwrap()
                .to_bytes()
                .len(),
        );
    }
    assert!(sizes[0] < sizes[1] && sizes[1] < sizes[2] / 2, "{sizes:?}");
}

#[tokio::test]
async fn files_outside_the_page_stay_out() {
    let server = server();
    for path in [
        "/../Cargo.toml",
        "/%2e%2e/Cargo.toml",
        "/..%2fsrc/lib.rs",
        "//etc/passwd",
        "/src/lib.rs",
    ] {
        assert_eq!(
            server.ask("GET", path, &[], "").await.status(),
            StatusCode::NOT_FOUND,
            "{path}"
        );
    }
}

#[tokio::test]
async fn photos_are_checked() {
    let server = server();
    for id in [
        "..%2f..%2fsecret",
        "a%2fb",
        "a.b",
        "%00",
        "gone",
        &"a".repeat(81),
    ] {
        assert_eq!(
            server
                .ask("GET", &format!("/api/photo/{id}"), &[], "")
                .await
                .status(),
            StatusCode::NOT_FOUND,
            "{id}"
        );
    }
    let photo = server.ask("GET", "/api/photo/p-1_A.jpg", &[], "").await;
    assert_eq!(
        (photo.status(), &photo.headers()["content-type"]),
        (StatusCode::OK, &"image/jpeg".parse().unwrap())
    );

    let size = async |path| {
        server
            .ask("GET", path, &[], "")
            .await
            .into_body()
            .collect()
            .await
            .unwrap()
            .to_bytes()
            .len()
    };
    assert_eq!(
        (
            size("/api/photo/p1?small").await,
            size("/api/photo/p1").await
        ),
        (9, 4)
    );
    assert_eq!(
        size("/api/photo/p2?small").await,
        4,
        "the whole photo when there is no small one"
    );

    let jpeg = [("content-type", "image/jpeg")];
    assert_eq!(
        value(server.ask("POST", "/api/photo", &jpeg, JPEG.to_vec()).await).await["type"],
        "image/jpeg"
    );
    for bad in ["<svg onload=alert(1)>", "<html>", ""] {
        assert_eq!(
            server.ask("POST", "/api/photo", &jpeg, bad).await.status(),
            StatusCode::BAD_REQUEST
        );
    }
}

#[tokio::test]
async fn large_requests_are_refused() {
    let server = server();
    let big = |bytes: usize| {
        format!(
            r#"{{"name":"home","args":{{"x":"{}"}}}}"#,
            "a".repeat(bytes)
        )
    };
    for (path, bytes) in [
        ("/api/view", 65 * 1024),
        ("/api/call", 3 << 20),
        ("/api/session", 2048),
    ] {
        let status = server.ask("POST", path, &[], big(bytes)).await.status();
        assert!(!status.is_success(), "{path} {status}");
    }
    let response = server.ask("POST", "/api/view", &[], big(65 * 1024)).await;
    assert_eq!(response.status(), StatusCode::PAYLOAD_TOO_LARGE);
    assert_eq!(value(response).await["ok"], false);
    let photo = [("content-type", "image/jpeg")];
    let status = server
        .ask("POST", "/api/photo", &photo, vec![0xff; 17 << 20])
        .await
        .status();
    assert_eq!(status, StatusCode::PAYLOAD_TOO_LARGE);
}

async fn lines(response: Response<Body>) -> Vec<Value> {
    assert_eq!(response.headers()["content-type"], "application/x-ndjson");
    text(response)
        .await
        .lines()
        .map(|line| serde_json::from_str(line).unwrap())
        .collect()
}

#[tokio::test]
async fn long_answers_come_as_lines_and_always_end() {
    let server = server();
    let food = |text: &str| {
        server.ask(
            "POST",
            "/api/ai/food",
            &[],
            json!({ "text": text }).to_string(),
        )
    };
    let done = lines(food("eggs").await).await;
    assert_eq!(done[0], json!({ "type": "progress", "text": "Looking" }));
    assert_eq!((&done[1]["type"], done.len()), (&json!("done"), 2));

    let failed = lines(food("fail").await).await;
    assert_eq!(
        failed[1],
        json!({ "type": "error", "code": "rate_limited", "message": "Wait a minute." })
    );
    assert_eq!(lines(food("panic").await).await[1]["type"], "error");

    let coach = lines(
        server
            .ask("POST", "/api/ai/coach", &[], r#"{"messages":[]}"#)
            .await,
    )
    .await;
    assert_eq!(
        (&coach[0]["delta"], &coach[1]["type"]),
        (&json!("Hi"), &json!("done"))
    );

    assert_eq!(food(" ").await.status(), StatusCode::BAD_REQUEST);
    let bad = json!({ "photos": [{ "data": "aGVsbG8=", "type": "image/jpeg" }] }).to_string();
    assert_eq!(
        server.ask("POST", "/api/ai/food", &[], bad).await.status(),
        StatusCode::BAD_REQUEST
    );
}

#[tokio::test]
async fn sound_has_to_be_sound() {
    let server = server();
    let sound = [("content-type", "audio/webm;codecs=opus")];
    let answer = value(
        server
            .ask("POST", "/api/ai/transcribe?language=en", &sound, "abc")
            .await,
    )
    .await;
    assert_eq!(answer["text"], "3 audio/webm;codecs=opus");
    assert_eq!(
        server
            .ask("POST", "/api/ai/transcribe", &sound, "")
            .await
            .status(),
        StatusCode::BAD_REQUEST
    );
    assert_eq!(
        server
            .ask("POST", "/api/ai/transcribe", &[], "abc")
            .await
            .status(),
        StatusCode::BAD_REQUEST
    );
}

#[tokio::test]
async fn changes_reach_the_page() {
    let server = server();
    let response = server.ask("GET", "/api/events", &[], "").await;
    assert_eq!(response.headers()["content-type"], "text/event-stream");
    let mut body = response.into_body();
    // The page is told only once it listens.
    let next =
        tokio::spawn(async move { body.frame().await.unwrap().unwrap().into_data().unwrap() });
    for _ in 0..50 {
        if server.changed.send(()).is_ok() {
            break;
        }
        tokio::time::sleep(Duration::from_millis(10)).await;
    }
    let sent = tokio::time::timeout(Duration::from_secs(5), next)
        .await
        .unwrap()
        .unwrap();
    assert!(String::from_utf8_lossy(&sent).contains("event: change"));
}

#[tokio::test]
async fn it_listens_on_this_computer_only() {
    let fake = Arc::new(Fake(broadcast::channel(1).0));
    let running = crate::start(fake.clone(), fake.clone(), None, None)
        .await
        .unwrap();
    assert!(
        running
            .link
            .starts_with(&format!("http://127.0.0.1:{}/#k=", running.port))
    );
    // A port that was asked for is used or refused, never swapped for another.
    assert!(
        crate::start(fake.clone(), fake, Some(running.port), None)
            .await
            .is_err()
    );
    running.task.abort();
}
