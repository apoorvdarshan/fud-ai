//! Checks on every request, and the headers on every answer.
//!
//! The server only listens on this computer, but any website open in the browser can still send
//! requests to it. `Host` stops a site that points its own name at 127.0.0.1 (DNS rebinding),
//! `Origin` and `Sec-Fetch-Site` stop requests from other sites, and the cookie stops the rest.
use axum::{
    extract::{Request, State},
    http::{HeaderMap, HeaderValue, Method, StatusCode, header},
    middleware::Next,
    response::{IntoResponse, Response},
};
use fud_types::{fail, t};

use crate::{App, sessions::COOKIE};

const HEADERS: [(&str, &str); 7] = [
    (
        "content-security-policy",
        "default-src 'none'; script-src 'self'; style-src 'self'; font-src 'self'; connect-src 'self'; \
         img-src 'self' data: blob: https://raw.githubusercontent.com; media-src 'self' blob:; manifest-src 'self'; \
         base-uri 'none'; form-action 'none'; frame-ancestors 'none'",
    ),
    ("x-content-type-options", "nosniff"),
    ("x-frame-options", "DENY"),
    ("referrer-policy", "same-origin"),
    ("cross-origin-opener-policy", "same-origin"),
    ("cross-origin-resource-policy", "same-origin"),
    (
        "permissions-policy",
        "camera=(self), microphone=(self), geolocation=(), payment=(), usb=()",
    ),
];

pub async fn check(State(app): State<App>, request: Request, next: Next) -> Response {
    let refusal = refuse(&app, &request);
    let mut response = match refusal {
        Some(message) => (
            StatusCode::FORBIDDEN,
            axum::Json(fail("forbidden", message)),
        )
            .into_response(),
        None => next.run(request).await,
    };
    for (name, value) in HEADERS {
        response
            .headers_mut()
            .insert(name, HeaderValue::from_static(value));
    }
    response
}

fn refuse(app: &App, request: &Request) -> Option<String> {
    let headers = request.headers();
    let host = text(headers, header::HOST.as_str()).unwrap_or_default();
    if ![
        format!("127.0.0.1:{}", app.port),
        format!("localhost:{}", app.port),
    ]
    .iter()
    .any(|own| own == host)
    {
        return Some(t!("This address isn't Fud AI's."));
    }
    let own = format!("http://{host}");
    let reads = matches!(*request.method(), Method::GET | Method::HEAD);
    match text(headers, header::ORIGIN.as_str()) {
        Some(origin) if origin != own => return Some(t!("Other websites can't use Fud AI.")),
        // Browsers always say where a request that changes something comes from.
        None if !reads => return Some(t!("Other websites can't use Fud AI.")),
        _ => {}
    }
    let api = request.uri().path().starts_with("/api/");
    let site = text(headers, "sec-fetch-site");
    if api && site.is_some_and(|site| !matches!(site, "same-origin" | "none")) {
        return Some(t!("Other websites can't use Fud AI."));
    }
    None
}

/// In front of everything private.
pub async fn signed_in(State(app): State<App>, request: Request, next: Next) -> Response {
    if cookie(request.headers()).is_some_and(|cookie| app.sessions.knows(cookie)) {
        return next.run(request).await;
    }
    let message = t!("Open Fud AI again with “fud-ai web” in a terminal.");
    (
        StatusCode::UNAUTHORIZED,
        axum::Json(fail("locked", message)),
    )
        .into_response()
}

fn cookie(headers: &HeaderMap) -> Option<&str> {
    let all = headers
        .get_all(header::COOKIE)
        .iter()
        .filter_map(|value| value.to_str().ok());
    all.flat_map(|line| line.split(';'))
        .find_map(|pair| pair.trim().strip_prefix(COOKIE)?.strip_prefix('='))
}

fn text<'a>(headers: &'a HeaderMap, name: &str) -> Option<&'a str> {
    headers.get(name).map(|value| value.to_str().unwrap_or("?"))
}
