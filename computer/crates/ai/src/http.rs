//! Requests to the AI services. Keys only travel in headers.
use std::time::Duration;

use fud_types::platform::sleep;
use serde_json::Value;

use crate::{
    error::{AiError, Kind, Result, classify},
    net::{self, Client, RequestBuilder, Response},
};

pub const WAITS: [u64; 3] = [1000, 2000, 4000];
/// Gemini tries once more, so an overloaded model shows its error quickly.
pub const GEMINI_WAITS: [u64; 1] = [1500];

/// The browser has its own limits, and `browser/net.rs` refuses redirects.
#[cfg(target_family = "wasm")]
pub fn client() -> Client {
    Client
}

#[cfg(not(target_family = "wasm"))]
pub fn client() -> Client {
    // Another part of the program may have chosen one already.
    #[allow(deprecated)] // the other one needs CMake to build
    let _ = rustls::crypto::ring::default_provider().install_default();
    Client::builder()
        .user_agent(concat!(
            "FudAI/",
            env!("CARGO_PKG_VERSION"),
            " (https://fud-ai.app)"
        ))
        .connect_timeout(Duration::from_secs(15))
        // A redirect could carry the key to another server.
        .redirect(net::redirect::Policy::none())
        .build()
        .expect("the HTTP client starts")
}

/// How long to wait before trying the same model again (`shared/ai-backups`, `retries`).
pub fn retry_wait(status: u16, attempt: usize, more_left: bool, waits: &[u64]) -> Option<u64> {
    match (status, more_left) {
        (503 | 529, true) => (attempt == 0).then_some(1000),
        (429 | 503 | 529, false) => waits.get(attempt).copied(),
        _ => None,
    }
}

pub fn network(error: &net::Error) -> AiError {
    if error.is_timeout() {
        return Kind::Timeout.into();
    }
    let mut text = String::new();
    let mut source: Option<&dyn std::error::Error> = Some(error);
    while let Some(error) = source {
        text = format!("{text} {error}").to_lowercase();
        source = error.source();
    }
    let offline = [
        "dns",
        "lookup",
        "resolve",
        "network is unreachable",
        "network is down",
        "no route",
    ]
    .iter()
    .any(|part| text.contains(part));
    if offline {
        Kind::Offline.into()
    } else {
        Kind::Connection.into()
    }
}

/// Sends until it works or trying again is pointless.
pub async fn send(request: RequestBuilder, more_left: bool, waits: &[u64]) -> Result<Response> {
    for attempt in 0.. {
        let again = request.try_clone().ok_or(Kind::Generic)?;
        let response = again.send().await.map_err(|error| network(&error))?;
        let status = response.status().as_u16();
        if (200..300).contains(&status) {
            return Ok(response);
        }
        let error = failure(response).await;
        // Waiting doesn't bring back a used-up day.
        let hopeless = matches!(error.kind, Kind::DailyQuota | Kind::Quota | Kind::NoCredit);
        match retry_wait(status, attempt, more_left, waits).filter(|_| !hopeless) {
            Some(wait) => sleep(Duration::from_millis(wait)).await,
            None => return Err(error),
        }
    }
    unreachable!("the loop only ends with an answer")
}

pub async fn failure(response: Response) -> AiError {
    let status = response.status().as_u16();
    classify(status, &response.text().await.unwrap_or_default())
}

pub async fn read_json(response: Response) -> Result<Value> {
    let bytes = response.bytes().await.map_err(|error| network(&error))?;
    serde_json::from_slice(&bytes).map_err(|_| Kind::Unreadable.into())
}

/// Server-sent events, one `data` at a time.
pub struct Sse {
    response: Response,
    buffer: Vec<u8>,
    done: bool,
}

impl Sse {
    pub fn new(response: Response) -> Self {
        Sse {
            response,
            buffer: Vec::new(),
            done: false,
        }
    }

    /// The next event as JSON; `None` at the end.
    pub async fn next(&mut self) -> Result<Option<Value>> {
        loop {
            while let Some(end) = self.buffer.iter().position(|byte| *byte == b'\n') {
                let line: Vec<u8> = self.buffer.drain(..=end).collect();
                if let Some(event) = data(&line) {
                    return Ok(Some(event));
                }
            }
            if self.done {
                let rest = std::mem::take(&mut self.buffer);
                return Ok(data(&rest));
            }
            match self
                .response
                .chunk()
                .await
                .map_err(|error| network(&error))?
            {
                Some(chunk) => self.buffer.extend_from_slice(&chunk),
                None => self.done = true,
            }
        }
    }
}

/// Every service here writes one JSON object per `data:` line. `[DONE]` isn't JSON and is skipped.
fn data(line: &[u8]) -> Option<Value> {
    let line = line.strip_prefix(b"data:")?;
    serde_json::from_slice(line.trim_ascii()).ok()
}

pub fn is_stream(response: &Response) -> bool {
    let kind = response
        .headers()
        .get("content-type")
        .and_then(|value| value.to_str().ok());
    kind.is_none_or(|kind| !kind.contains("application/json"))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn retries_follow_the_shared_examples() {
        let file = std::fs::read(concat!(
            env!("CARGO_MANIFEST_DIR"),
            "/../../../shared/ai-backups/examples.json"
        ))
        .unwrap();
        let examples: Value = serde_json::from_slice(&file).unwrap();
        for case in examples["retries"].as_array().unwrap() {
            let waits: Vec<u64> = case["waits"]
                .as_array()
                .unwrap()
                .iter()
                .filter_map(Value::as_u64)
                .collect();
            let status = u16::try_from(case["status"].as_u64().unwrap()).unwrap();
            let attempt = usize::try_from(case["attempt"].as_u64().unwrap()).unwrap();
            assert_eq!(
                retry_wait(status, attempt, case["moreLeft"].as_bool().unwrap(), &waits),
                case["wait"].as_u64(),
                "{case}"
            );
        }
    }
}
