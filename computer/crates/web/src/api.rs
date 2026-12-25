//! What the page asks for. Everything here goes to the diary or the person's AI.
use std::{convert::Infallible, future::Future, time::Duration};

use axum::{
    Json, Router,
    body::{Body, Bytes},
    extract::{DefaultBodyLimit, Path, Query, RawQuery, State, rejection::JsonRejection},
    http::{HeaderMap, StatusCode, header},
    middleware,
    response::{IntoResponse, Response, Sse, sse},
    routing::{get, post},
};
use base64::{Engine, engine::general_purpose::STANDARD};
use fud_types::{AiEvent, Events, FoodRequest, Photo, Value, fail, json, t};
use futures::{Stream, stream};
use serde::Deserialize;
use tokio::{
    sync::{broadcast::error::RecvError, mpsc},
    task::JoinHandle,
};

use crate::{
    App, guard,
    sessions::{COOKIE, COOKIE_SECONDS},
};

const KB: usize = 1024;
const MB: usize = 1024 * KB;
const MOST_PHOTOS: usize = 8;

pub fn router(app: App) -> Router<App> {
    let limit = DefaultBodyLimit::max;
    let private = Router::new()
        .route("/view", post(view).layer(limit(64 * KB)))
        .route("/call", post(call).layer(limit(2 * MB)))
        // A whole diary with its photos can be restored.
        .route("/act", post(act).layer(limit(512 * MB)))
        .route("/ai", post(ai).layer(limit(2 * MB)))
        .route("/ai/food", post(food).layer(limit(48 * MB)))
        .route("/ai/coach", post(coach).layer(limit(24 * MB)))
        .route("/ai/transcribe", post(transcribe).layer(limit(24 * MB)))
        .route("/photo", post(add_photo).layer(limit(16 * MB)))
        .route("/photo/{id}", get(photo))
        .route("/events", get(events))
        .layer(middleware::from_fn_with_state(app, guard::signed_in));
    Router::new()
        .route("/session", post(session).layer(limit(KB)))
        .merge(private)
        .fallback(|| async {
            (
                StatusCode::NOT_FOUND,
                Json(fail("not_found", t!("Not found"))),
            )
        })
        .layer(middleware::map_response(private_answer))
}

/// Nothing of the diary stays in the browser's cache.
async fn private_answer(mut response: Response) -> Response {
    response.headers_mut().insert(
        header::CACHE_CONTROL,
        header::HeaderValue::from_static("no-store"),
    );
    response
}

type Input<T> = Result<Json<T>, JsonRejection>;

#[derive(Deserialize)]
struct Ask {
    name: String,
    #[serde(default)]
    args: Value,
}

fn bad(rejection: &JsonRejection) -> Response {
    let message = match rejection.status() {
        StatusCode::PAYLOAD_TOO_LARGE => t!("That is too large."),
        _ => t!("Fud AI didn't understand that request."),
    };
    (rejection.status(), Json(fail("bad_request", message))).into_response()
}

/// Actions expect an object, also when nothing was given.
fn object(args: Value) -> Value {
    if args.is_object() { args } else { json!({}) }
}

#[derive(Deserialize)]
struct Key {
    key: String,
}

async fn session(State(app): State<App>, input: Input<Key>) -> Response {
    let Ok(Json(Key { key })) = input else {
        return (
            StatusCode::BAD_REQUEST,
            Json(fail("bad_request", t!("The key is missing."))),
        )
            .into_response();
    };
    let Some(cookie) = app.sessions.trade(&key) else {
        let message =
            t!("This link was used already. Open Fud AI again with “fud-ai web” in a terminal.");
        return (StatusCode::UNAUTHORIZED, Json(fail("locked", message))).into_response();
    };
    let cookie =
        format!("{COOKIE}={cookie}; Path=/; HttpOnly; SameSite=Strict; Max-Age={COOKIE_SECONDS}");
    ([(header::SET_COOKIE, cookie)], Json(json!({ "ok": true }))).into_response()
}

async fn view(State(app): State<App>, input: Input<Ask>) -> Response {
    let Json(ask) = match input {
        Ok(input) => input,
        Err(rejection) => return bad(&rejection),
    };
    let mut answer = app.diary.view(&ask.name, object(ask.args)).await;
    // The diary doesn't know the AI, and the page wants both at once.
    if ask.name == "state" && answer["ok"] == json!(true) {
        answer["ai"] = app.ai.status().await;
        answer["version"] = env!("CARGO_PKG_VERSION").into();
    }
    Json(answer).into_response()
}

async fn call(State(app): State<App>, input: Input<Ask>) -> Response {
    match input {
        Ok(Json(ask)) => Json(app.diary.call(&ask.name, object(ask.args)).await).into_response(),
        Err(rejection) => bad(&rejection),
    }
}

async fn act(State(app): State<App>, input: Input<Ask>) -> Response {
    match input {
        Ok(Json(ask)) => Json(app.diary.act(&ask.name, object(ask.args)).await).into_response(),
        Err(rejection) => bad(&rejection),
    }
}

#[derive(Deserialize)]
struct AiAsk {
    method: String,
    #[serde(default)]
    args: Value,
}

async fn ai(State(app): State<App>, input: Input<AiAsk>) -> Response {
    let Json(AiAsk { method, args }) = match input {
        Ok(input) => input,
        Err(rejection) => return bad(&rejection),
    };
    let text = |name: &str| args[name].as_str().unwrap_or_default().to_owned();
    let answer = match method.as_str() {
        "providers" => app.ai.providers().await,
        "status" => app.ai.status().await,
        "connect" => app.ai.connect(object(args)).await,
        "disconnect" => app.ai.disconnect(&text("provider")).await,
        "use" => app.ai.choose(object(args)).await,
        "refineFood" => {
            app.ai
                .refine_food(args["food"].clone(), &text("instruction"))
                .await
        }
        "lookupBarcode" => app.ai.lookup_barcode(&text("code")).await,
        "estimateWorkout" => {
            app.ai
                .estimate_workout(args["session"].clone(), args["profile"].clone())
                .await
        }
        _ => fail("unknown_method", t!("Fud AI can't do that.")),
    };
    Json(answer).into_response()
}

#[derive(Deserialize)]
struct SentPhoto {
    /// Base64, with or without `data:image/jpeg;base64,`.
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

async fn food(State(app): State<App>, input: Input<FoodAsk>) -> Response {
    let Json(ask) = match input {
        Ok(input) => input,
        Err(rejection) => return bad(&rejection),
    };
    let text = ask.text.filter(|text| !text.trim().is_empty());
    let photos: Option<Vec<Photo>> = ask.photos.iter().map(decode).collect();
    let problem = match &photos {
        None => Some(t!("That photo can't be read. Use a JPEG, PNG or WebP.")),
        Some(photos) if photos.len() > MOST_PHOTOS => Some(t!("Add up to {MOST_PHOTOS} photos.")),
        Some(photos) if photos.is_empty() && text.is_none() => {
            Some(t!("Say what you ate or add a photo."))
        }
        Some(_) => None,
    };
    if let Some(message) = problem {
        return (StatusCode::BAD_REQUEST, Json(fail("bad_request", message))).into_response();
    }
    let kind = ask.kind.unwrap_or_else(|| "auto".into());
    let request = FoodRequest {
        text,
        photos: photos.unwrap_or_default(),
        kind,
        context: ask.context,
    };
    events_of(move |events| async move { app.ai.analyze_food(request, Some(events)).await })
}

fn decode(sent: &SentPhoto) -> Option<Photo> {
    let data = sent
        .data
        .rsplit_once("base64,")
        .map_or(sent.data.as_str(), |(_, data)| data);
    let data = STANDARD.decode(data).ok()?;
    let mime =
        picture_kind(&data).or_else(|| (sent.mime == "image/heic").then_some("image/heic"))?;
    Some(Photo {
        data,
        mime: mime.into(),
    })
}

/// By its first bytes, whatever it was called.
fn picture_kind(data: &[u8]) -> Option<&'static str> {
    match data {
        [0xff, 0xd8, 0xff, ..] => Some("image/jpeg"),
        [0x89, b'P', b'N', b'G', ..] => Some("image/png"),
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
        ] => Some("image/webp"),
        _ => None,
    }
}

#[derive(Deserialize)]
struct CoachAsk {
    messages: Value,
}

async fn coach(State(app): State<App>, input: Input<CoachAsk>) -> Response {
    match input {
        Ok(Json(ask)) => events_of(move |events| async move {
            let diary = app.diary.clone();
            app.ai.coach(diary, ask.messages, events).await
        }),
        Err(rejection) => bad(&rejection),
    }
}

/// Stops the AI when the page goes away or its request is cancelled.
struct Work(JoinHandle<Value>);

impl Drop for Work {
    fn drop(&mut self) {
        self.0.abort();
    }
}

/// Runs a long answer and sends its events as lines of JSON, ending with `done` or `error`.
fn events_of<F: Future<Output = Value> + Send + 'static>(
    run: impl FnOnce(Events) -> F,
) -> Response {
    let (sender, events) = mpsc::channel(64);
    let work = Work(tokio::spawn(run(sender)));
    let lines = stream::unfold(Some((events, work)), |state| async move {
        let (mut events, mut work) = state?;
        while let Some(event) = events.recv().await {
            // The answer itself says how it ended.
            if !matches!(event, AiEvent::Done { .. } | AiEvent::Error { .. }) {
                return Some((line(&event), Some((events, work))));
            }
        }
        let last = match (&mut work.0).await {
            Ok(result) if result["ok"] != json!(false) => AiEvent::Done { result },
            Ok(result) => AiEvent::Error {
                code: result["error"].as_str().unwrap_or("failed").into(),
                message: result["message"]
                    .as_str()
                    .map_or_else(|| t!("The AI didn't answer. Try again."), Into::into),
            },
            Err(_) => AiEvent::Error {
                code: "failed".into(),
                message: t!("The AI didn't answer. Try again."),
            },
        };
        Some((line(&last), None))
    });
    (
        [(header::CONTENT_TYPE, "application/x-ndjson")],
        Body::from_stream(lines),
    )
        .into_response()
}

fn line(event: &AiEvent) -> Result<Bytes, Infallible> {
    let mut text = serde_json::to_vec(event).unwrap_or_default();
    text.push(b'\n');
    Ok(text.into())
}

#[derive(Deserialize)]
struct Speech {
    language: Option<String>,
}

fn mime_of(headers: &HeaderMap) -> &str {
    headers
        .get(header::CONTENT_TYPE)
        .and_then(|value| value.to_str().ok())
        .unwrap_or_default()
}

async fn transcribe(
    State(app): State<App>,
    Query(speech): Query<Speech>,
    headers: HeaderMap,
    audio: Bytes,
) -> Response {
    let mime = mime_of(&headers);
    if audio.is_empty() || !(mime.starts_with("audio/") || mime.starts_with("video/")) {
        return (
            StatusCode::BAD_REQUEST,
            Json(fail("bad_request", t!("No sound was recorded."))),
        )
            .into_response();
    }
    Json(
        app.ai
            .transcribe(audio.to_vec(), mime, speech.language.as_deref())
            .await,
    )
    .into_response()
}

async fn add_photo(State(app): State<App>, data: Bytes) -> Response {
    let Some(mime) = picture_kind(&data) else {
        let message = t!("That photo can't be read. Use a JPEG, PNG or WebP.");
        return (StatusCode::BAD_REQUEST, Json(fail("bad_request", message))).into_response();
    };
    Json(
        app.diary
            .add_photo(Photo {
                data: data.to_vec(),
                mime: mime.into(),
            })
            .await,
    )
    .into_response()
}

/// `?small` is a thumbnail, when the diary has one.
async fn photo(
    State(app): State<App>,
    Path(id): Path<String>,
    RawQuery(query): RawQuery,
) -> Response {
    let id = id.strip_suffix(".jpg").unwrap_or(&id);
    let safe = !id.is_empty()
        && id.len() <= 80
        && id
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || b == b'-' || b == b'_');
    if !safe {
        return StatusCode::NOT_FOUND.into_response();
    }
    let small = if query.as_deref() == Some("small") {
        app.diary.photo(&format!("{id}?small")).await
    } else {
        None
    };
    let found = if small.is_some() {
        small
    } else {
        app.diary.photo(id).await
    };
    match found {
        Some(photo) => {
            let mime = picture_kind(&photo.data).unwrap_or("application/octet-stream");
            ([(header::CONTENT_TYPE, mime)], photo.data).into_response()
        }
        None => StatusCode::NOT_FOUND.into_response(),
    }
}

async fn events(State(app): State<App>) -> impl IntoResponse {
    Sse::new(changes(app)).keep_alive(sse::KeepAlive::new().interval(Duration::from_secs(20)))
}

fn changes(app: App) -> impl Stream<Item = Result<sse::Event, Infallible>> {
    stream::unfold(app.diary.changes(), |mut changes| async move {
        match changes.recv().await {
            // Missed some: one reload shows them all.
            Ok(()) | Err(RecvError::Lagged(_)) => {
                Some((Ok(sse::Event::default().event("change").data("1")), changes))
            }
            Err(RecvError::Closed) => None,
        }
    })
}
