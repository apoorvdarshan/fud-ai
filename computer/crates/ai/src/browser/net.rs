//! The few parts of `reqwest` the AI services need, on the browser's own `fetch`.
//!
//! The worker of the extension gives `fudFetch(method, url, headers, body, milliseconds)`, which never
//! follows a redirect and sends no cookies (`computer/extension/worker.js`). Everything that belongs
//! to JavaScript stays in its own task, so the rest can be waited for like any other request.
use std::{fmt, time::Duration};

pub use http::{HeaderMap, StatusCode, header};
use http::{HeaderName, HeaderValue};
use js_sys::{Array, Function, Reflect, Uint8Array};
use serde::Serialize;
use tokio::sync::{mpsc, oneshot};
pub use url::Url;
use wasm_bindgen::{JsCast, JsValue};
use wasm_bindgen_futures::{JsFuture, spawn_local};

#[derive(Clone, Copy, Debug)]
pub enum Error {
    Timeout,
    Offline,
    Failed,
}

impl fmt::Display for Error {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str(match self {
            Error::Timeout => "it took too long",
            Error::Offline => "network is down",
            Error::Failed => "the request failed",
        })
    }
}

impl std::error::Error for Error {}

impl Error {
    pub fn is_timeout(&self) -> bool {
        matches!(self, Error::Timeout)
    }

    fn of(thrown: &JsValue) -> Self {
        match get(thrown, "name").as_string().as_deref() {
            Some("TimeoutError") => Error::Timeout,
            Some("OfflineError") => Error::Offline,
            _ => Error::Failed,
        }
    }
}

#[derive(Clone)]
pub struct Client;

impl Client {
    pub fn get(&self, url: impl ToString) -> RequestBuilder {
        RequestBuilder::new("GET", url)
    }

    pub fn post(&self, url: impl ToString) -> RequestBuilder {
        RequestBuilder::new("POST", url)
    }

    pub fn delete(&self, url: impl ToString) -> RequestBuilder {
        RequestBuilder::new("DELETE", url)
    }
}

#[derive(Clone)]
pub struct RequestBuilder {
    method: &'static str,
    /// Nothing when the address can't be read.
    url: Option<Url>,
    headers: Vec<(HeaderName, HeaderValue)>,
    body: Option<Vec<u8>>,
    timeout: Option<Duration>,
}

impl RequestBuilder {
    fn new(method: &'static str, url: impl ToString) -> Self {
        RequestBuilder {
            method,
            url: Url::parse(&url.to_string()).ok(),
            headers: Vec::new(),
            body: None,
            timeout: None,
        }
    }

    pub fn header<V>(mut self, name: &'static str, value: V) -> Self
    where
        HeaderValue: TryFrom<V>,
    {
        let name = HeaderName::from_bytes(name.as_bytes());
        if let (Ok(name), Ok(value)) = (name, HeaderValue::try_from(value)) {
            self.headers.retain(|(old, _)| *old != name);
            self.headers.push((name, value));
        }
        self
    }

    pub fn query(mut self, pairs: &[(&str, &str)]) -> Self {
        if let Some(url) = &mut self.url {
            url.query_pairs_mut().extend_pairs(pairs);
        }
        self
    }

    pub fn body(mut self, body: Vec<u8>) -> Self {
        self.body = Some(body);
        self
    }

    pub fn json(self, body: &impl Serialize) -> Self {
        self.header("content-type", "application/json")
            .body(serde_json::to_vec(body).unwrap_or_default())
    }

    pub fn multipart(self, form: multipart::Form) -> Self {
        let kind = format!("multipart/form-data; boundary={}", form.boundary);
        self.header("content-type", kind).body(form.finish())
    }

    pub fn timeout(mut self, time: Duration) -> Self {
        self.timeout = Some(time);
        self
    }

    /// Like `reqwest`'s, though nothing here stops it.
    pub fn try_clone(&self) -> Option<Self> {
        Some(self.clone())
    }

    pub async fn send(self) -> Result<Response, Error> {
        let (sender, answer) = oneshot::channel();
        spawn_local(run(self, sender));
        answer.await.unwrap_or(Err(Error::Failed))
    }
}

pub struct Response {
    status: StatusCode,
    headers: HeaderMap,
    chunks: mpsc::Receiver<Result<Vec<u8>, Error>>,
}

impl Response {
    pub fn status(&self) -> StatusCode {
        self.status
    }

    pub fn headers(&self) -> &HeaderMap {
        &self.headers
    }

    pub async fn chunk(&mut self) -> Result<Option<Vec<u8>>, Error> {
        self.chunks.recv().await.transpose()
    }

    pub async fn bytes(mut self) -> Result<Vec<u8>, Error> {
        let mut all = Vec::new();
        while let Some(chunk) = self.chunk().await? {
            all.extend_from_slice(&chunk);
        }
        Ok(all)
    }

    pub async fn text(self) -> Result<String, Error> {
        let bytes = self.bytes().await?;
        Ok(String::from_utf8_lossy(&bytes).into_owned())
    }
}

fn get(of: &JsValue, name: &str) -> JsValue {
    Reflect::get(of, &name.into()).unwrap_or_default()
}

async fn call(of: &JsValue, name: &str, args: &Array) -> Result<JsValue, JsValue> {
    let function: Function = get(of, name).dyn_into()?;
    let answer = Reflect::apply(&function, of, args)?;
    JsFuture::from(js_sys::Promise::resolve(&answer)).await
}

/// Lives until the answer is read, or nobody wants it any more; then the request is stopped.
async fn run(request: RequestBuilder, mut sender: oneshot::Sender<Result<Response, Error>>) {
    let Some(url) = &request.url else {
        let _ = sender.send(Err(Error::Failed));
        return;
    };
    let headers = Array::new();
    for (name, value) in &request.headers {
        if let Ok(value) = value.to_str() {
            headers.push(&Array::of2(&name.as_str().into(), &value.into()));
        }
    }
    let body = request
        .body
        .as_deref()
        .map_or(JsValue::NULL, |body| Uint8Array::from(body).into());
    let time = request.timeout.unwrap_or(Duration::from_secs(120));
    let time = JsValue::from_f64(time.as_millis() as f64);
    let args = Array::of5(
        &request.method.into(),
        &url.as_str().into(),
        &headers,
        &body,
        &time,
    );
    // `{stop}` at once, with the answer in `ready`, so it can be stopped while it is still on its way.
    let asked = match call(&js_sys::global(), "fudFetch", &args).await {
        Ok(asked) => asked,
        Err(thrown) => {
            let _ = sender.send(Err(Error::of(&thrown)));
            return;
        }
    };
    let none = Array::new();
    let ready = tokio::select! {
        biased;
        ready = call(&asked, "ready", &none) => ready,
        () = sender.closed() => {
            let _ = call(&asked, "stop", &none).await;
            return;
        }
    };
    let ready = match ready {
        Ok(ready) => ready,
        Err(thrown) => {
            let _ = sender.send(Err(Error::of(&thrown)));
            return;
        }
    };
    let status = get(&ready, "status").as_f64().unwrap_or_default() as u16;
    let mut headers = HeaderMap::new();
    for pair in Array::from(&get(&ready, "headers")).iter() {
        let pair = Array::from(&pair);
        let text = |at| pair.get(at).as_string().unwrap_or_default();
        if let (Ok(name), Ok(value)) = (
            HeaderName::from_bytes(text(0).as_bytes()),
            HeaderValue::from_str(&text(1)),
        ) {
            headers.append(name, value);
        }
    }
    let (chunks, received) = mpsc::channel(8);
    let response = Response {
        status: StatusCode::from_u16(status).unwrap_or(StatusCode::BAD_GATEWAY),
        headers,
        chunks: received,
    };
    if sender.send(Ok(response)).is_ok() {
        loop {
            let chunk = tokio::select! {
                biased;
                chunk = call(&asked, "read", &none) => chunk,
                () = chunks.closed() => break,
            };
            let (chunk, is_last) = match chunk {
                Ok(chunk) if chunk.is_null() || chunk.is_undefined() => return,
                Ok(chunk) => (Ok(Uint8Array::new(&chunk).to_vec()), false),
                Err(thrown) => (Err(Error::of(&thrown)), true),
            };
            if chunks.send(chunk).await.is_err() || is_last {
                break;
            }
        }
    }
    let _ = call(&asked, "stop", &none).await;
}

pub mod multipart {
    use std::convert::Infallible;

    pub struct Part {
        data: Vec<u8>,
        name: &'static str,
        mime: String,
    }

    impl Part {
        pub fn bytes(data: Vec<u8>) -> Self {
            Part {
                data,
                name: "",
                mime: "application/octet-stream".into(),
            }
        }

        pub fn file_name(mut self, name: &'static str) -> Self {
            self.name = name;
            self
        }

        pub fn mime_str(mut self, mime: &str) -> Result<Self, Infallible> {
            // It becomes a header.
            self.mime = mime.chars().filter(|c| c.is_ascii_graphic()).collect();
            Ok(self)
        }
    }

    pub struct Form {
        pub boundary: String,
        body: Vec<u8>,
    }

    impl Form {
        pub fn new() -> Self {
            Form {
                boundary: format!("fud-ai-{}", uuid::Uuid::new_v4().simple()),
                body: Vec::new(),
            }
        }

        fn add(&mut self, about: &str, data: &[u8]) {
            let head = format!(
                "--{}\r\nContent-Disposition: form-data; {about}\r\n\r\n",
                self.boundary
            );
            self.body.extend_from_slice(head.as_bytes());
            self.body.extend_from_slice(data);
            self.body.extend_from_slice(b"\r\n");
        }

        pub fn text(mut self, name: &str, value: impl Into<String>) -> Self {
            self.add(&format!("name=\"{name}\""), value.into().as_bytes());
            self
        }

        pub fn part(mut self, name: &str, part: Part) -> Self {
            let about = format!(
                "name=\"{name}\"; filename=\"{}\"\r\nContent-Type: {}",
                part.name, part.mime
            );
            self.add(&about, &part.data);
            self
        }

        pub fn finish(mut self) -> Vec<u8> {
            self.body
                .extend_from_slice(format!("--{}--\r\n", self.boundary).as_bytes());
            self.body
        }
    }
}
