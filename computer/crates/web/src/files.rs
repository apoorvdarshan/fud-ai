//! The page's own files: packed into the program in a release, read from `public/` in a debug build.
use std::borrow::Cow;

use axum::{
    body::{Body, Bytes},
    http::{HeaderMap, StatusCode, Uri, header},
    response::{IntoResponse, Response},
};
use fud_types::t;

/// `build.rs` writes a list of these.
#[cfg_attr(not(packed), allow(dead_code))]
struct Packed {
    name: &'static str,
    tag: &'static str,
    plain: &'static [u8],
    brotli: Option<&'static [u8]>,
    gzip: Option<&'static [u8]>,
}
static PACKED: &[Packed] = include!(concat!(env!("OUT_DIR"), "/public.rs"));

struct File {
    tag: Cow<'static, str>,
    data: Bytes,
    encoding: Option<&'static str>,
}

pub async fn file(uri: Uri, headers: HeaderMap) -> Response {
    let path = uri.path().trim_start_matches('/');
    let path = if path.is_empty() { "index.html" } else { path };
    let accepted = headers
        .get(header::ACCEPT_ENCODING)
        .and_then(|value| value.to_str().ok())
        .unwrap_or_default();
    let Some(file) = find(path, accepted) else {
        return (StatusCode::NOT_FOUND, t!("Not found")).into_response();
    };
    let tag = format!("W/\"{}\"", file.tag);
    // Asked for again each time, so a new version shows at once; unchanged files cost nothing.
    let basics = [
        (header::CACHE_CONTROL, "no-cache"),
        (header::ETAG, &tag),
        (header::VARY, "accept-encoding"),
    ];
    if headers
        .get(header::IF_NONE_MATCH)
        .is_some_and(|sent| sent.as_bytes() == tag.as_bytes())
    {
        return (StatusCode::NOT_MODIFIED, basics).into_response();
    }
    let encoding = file.encoding.map(|name| [(header::CONTENT_ENCODING, name)]);
    (
        basics,
        [(header::CONTENT_TYPE, kind_of(path))],
        encoding,
        Body::from(file.data),
    )
        .into_response()
}

fn find(path: &str, accepted: &str) -> Option<File> {
    if !cfg!(packed) {
        return from_disk(path);
    }
    let file = PACKED.iter().find(|file| file.name == path)?;
    let takes = |name: &str| accepted.split(',').any(|one| one.trim() == name);
    let (data, encoding) = match (file.brotli, file.gzip) {
        (Some(data), _) if takes("br") => (data, Some("br")),
        (_, Some(data)) if takes("gzip") => (data, Some("gzip")),
        _ => (file.plain, None),
    };
    Some(File {
        tag: file.tag.into(),
        data: Bytes::from_static(data),
        encoding,
    })
}

fn from_disk(path: &str) -> Option<File> {
    use sha2::{Digest, Sha256};
    use std::path::{Component, Path};
    if !Path::new(path)
        .components()
        .all(|part| matches!(part, Component::Normal(_)))
    {
        return None;
    }
    let data = std::fs::read(
        Path::new(env!("CARGO_MANIFEST_DIR"))
            .join("public")
            .join(path),
    )
    .ok()?;
    let tag = Sha256::digest(&data)[..8]
        .iter()
        .map(|byte| format!("{byte:02x}"))
        .collect::<String>();
    Some(File {
        tag: tag.into(),
        data: data.into(),
        encoding: None,
    })
}

fn kind_of(path: &str) -> &'static str {
    match path.rsplit('.').next().unwrap_or_default() {
        "html" => "text/html; charset=utf-8",
        "js" => "text/javascript; charset=utf-8",
        "css" => "text/css; charset=utf-8",
        "webmanifest" => "application/manifest+json",
        "png" => "image/png",
        "webp" => "image/webp",
        "woff2" => "font/woff2",
        "txt" => "text/plain; charset=utf-8",
        _ => "application/octet-stream",
    }
}
