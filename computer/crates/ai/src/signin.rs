//! "Sign in with OpenRouter": the person agrees on openrouter.ai and Fud AI gets a key of its own
//! (OAuth with PKCE, <https://openrouter.ai/docs/guides/overview/auth/oauth>).
use std::time::Duration;

use base64::{Engine, prelude::BASE64_URL_SAFE_NO_PAD};
use fud_types::t;
use reqwest::{Client, Url};
use serde_json::json;
use sha2::{Digest, Sha256};
use tokio::{
    io::{AsyncReadExt, AsyncWriteExt},
    net::{TcpListener, TcpStream},
};

use crate::{
    error::{Kind, Result},
    http,
};

/// A code is good for ten minutes.
const PATIENCE: Duration = Duration::from_secs(600);

pub struct SignIn {
    pub url: String,
    verifier: String,
    state: String,
    /// Without it, the person copies the code from the page.
    listener: Option<TcpListener>,
}

fn random() -> String {
    let bytes = [uuid::Uuid::new_v4(), uuid::Uuid::new_v4()]
        .map(uuid::Uuid::into_bytes)
        .concat();
    BASE64_URL_SAFE_NO_PAD.encode(bytes)
}

pub async fn start(site: &str) -> Result<SignIn> {
    let (verifier, state) = (random() + &random(), random());
    let challenge = BASE64_URL_SAFE_NO_PAD.encode(Sha256::digest(verifier.as_bytes()));
    let listener = TcpListener::bind(("127.0.0.1", 0)).await.ok();
    let mut url = Url::parse(&format!("{site}/auth")).map_err(|_| Kind::Address)?;
    {
        let mut query = url.query_pairs_mut();
        if let Some(port) = listener
            .as_ref()
            .and_then(|listener| listener.local_addr().ok())
            .map(|address| address.port())
        {
            query.append_pair("callback_url", &format!("http://localhost:{port}/callback"));
        }
        query.extend_pairs([
            ("code_challenge", challenge.as_str()),
            ("code_challenge_method", "S256"),
            ("key_label", "Fud AI"),
            ("state", &state),
        ]);
    }
    Ok(SignIn {
        url: url.into(),
        verifier,
        state,
        listener,
    })
}

impl SignIn {
    /// Waits for the person to agree in the browser.
    pub async fn wait(&self) -> Result<String> {
        let listener = self.listener.as_ref().ok_or(Kind::Generic)?;
        let work = async {
            loop {
                let Ok((mut stream, _)) = listener.accept().await else {
                    continue;
                };
                // A connection that says nothing mustn't hold up the real one.
                let answer =
                    tokio::time::timeout(Duration::from_secs(5), self.answer(&mut stream)).await;
                if let Ok(Some(code)) = answer {
                    return code;
                }
            }
        };
        tokio::time::timeout(PATIENCE, work)
            .await
            .map_err(|_| Kind::Timeout)?
    }

    /// The code of the callback, or `None` for anything else the browser asks for.
    async fn answer(&self, stream: &mut TcpStream) -> Option<Result<String>> {
        let mut head = Vec::new();
        while !head.windows(4).any(|end| end == b"\r\n\r\n") && head.len() < 16_384 {
            let mut part = [0; 2048];
            match stream.read(&mut part).await {
                Ok(0) | Err(_) => break,
                Ok(size) => head.extend_from_slice(&part[..size]),
            }
        }
        let head = String::from_utf8_lossy(&head);
        let path = head.strip_prefix("GET ")?.split(' ').next()?;
        let url = Url::parse("http://localhost").ok()?.join(path).ok()?;
        let value = |name: &str| {
            url.query_pairs()
                .find(|(key, _)| key == name)
                .map(|(_, value)| value.into_owned())
        };
        // Another site could send its own code here. Without a state, the verifier still refuses it.
        let ours =
            url.path() == "/callback" && value("state").is_none_or(|state| state == self.state);
        let code = value("code").filter(|code| ours && !code.is_empty());
        let (status, text) = match (&code, ours) {
            (Some(_), _) => (
                "200 OK",
                t!("You're signed in. You can close this tab and go back to Fud AI."),
            ),
            (None, true) => ("200 OK", t!("You didn't sign in. You can close this tab.")),
            _ => ("404 Not Found", t!("Nothing here.")),
        };
        let page = format!(
            "<!doctype html><meta charset=utf-8><meta name=viewport content=\"width=device-width\"><title>Fud AI</title>\
             <body style=\"font:18px system-ui;display:grid;place-items:center;height:90vh;margin:0;padding:0 24px;text-align:center;color-scheme:light dark\"><p>{text}</p>"
        );
        let response = format!(
            "HTTP/1.1 {status}\r\ncontent-type: text/html; charset=utf-8\r\ncontent-length: {}\r\ncache-control: no-store\r\nreferrer-policy: no-referrer\r\nconnection: close\r\n\r\n{page}",
            page.len()
        );
        let _ = stream.write_all(response.as_bytes()).await;
        let _ = stream.shutdown().await;
        ours.then(|| code.ok_or_else(|| Kind::Stopped.into()))
    }

    /// Trades the code for a key.
    pub async fn key(&self, client: &Client, base_url: &str, code: &str) -> Result<String> {
        let body = json!({ "code": code.trim(), "code_verifier": self.verifier, "code_challenge_method": "S256" });
        let request = client
            .post(format!("{base_url}/auth/keys"))
            .timeout(Duration::from_secs(30))
            .json(&body);
        let answer = http::read_json(http::send(request, false, &[]).await?).await?;
        answer["key"]
            .as_str()
            .filter(|key| !key.is_empty())
            .map(str::to_owned)
            .ok_or_else(|| Kind::Unreadable.into())
    }
}

/// Opens an address in the person's browser.
pub fn open_browser(url: &str) -> bool {
    let (program, args): (&str, &[&str]) = if cfg!(target_os = "macos") {
        ("open", &[])
    } else if cfg!(windows) {
        ("rundll32", &["url.dll,FileProtocolHandler"])
    } else {
        ("xdg-open", &[])
    };
    let null = std::process::Stdio::null;
    std::process::Command::new(program)
        .args(args)
        .arg(url)
        .stdin(null())
        .stdout(null())
        .stderr(null())
        .spawn()
        .is_ok()
}
