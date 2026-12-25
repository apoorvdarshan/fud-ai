//! Photos: from a path, from a file dropped on the window, from the clipboard, and shown in the
//! terminal as real pictures where it can, else as half blocks.
use std::{collections::HashMap, io::Cursor, path::PathBuf};

use fud_types::{Photo, t};
use image::{DynamicImage, ImageFormat, ImageReader};
use ratatui::{Frame, layout::Rect};
use ratatui_image::{
    Resize, StatefulImage,
    picker::{Picker, ProtocolType},
    protocol::StatefulProtocol,
};

use crate::app::App;

/// Pixels along the longer side. No photo is shown larger.
const SIDE: u32 = 480;

#[derive(Clone)]
pub struct Shot {
    pub key: String,
    pub name: String,
    pub photo: Photo,
}

#[derive(Default)]
pub struct Pictures {
    pub picker: Option<Picker>,
    ready: HashMap<String, Option<StatefulProtocol>>,
    /// Where pictures go in the frame being drawn.
    pub places: Vec<(Rect, String)>,
}

impl Pictures {
    pub fn known(&self, key: &str) -> bool {
        self.ready.contains_key(key)
    }

    /// False while it isn't there or can't be read.
    pub fn has(&self, key: &str) -> bool {
        self.ready.get(key).is_some_and(Option::is_some)
    }

    pub fn add(&mut self, key: &str, picture: Option<DynamicImage>) {
        let picker = self.picker.get_or_insert_with(Picker::halfblocks);
        self.ready.insert(
            key.into(),
            picture.map(|picture| picker.new_resize_protocol(picture)),
        );
    }

    pub fn wait(&mut self, key: &str) {
        self.ready.insert(key.into(), None);
    }

    /// Draws those with a place. The others are dropped, unless they wait to be logged.
    pub fn draw(&mut self, frame: &mut Frame) {
        let places = std::mem::take(&mut self.places);
        self.ready.retain(|key, picture| {
            picture.is_none()
                || key.starts_with("shot-")
                || places.iter().any(|place| place.1 == *key)
        });
        for (place, key) in places {
            if let Some(Some(protocol)) = self.ready.get_mut(&key) {
                frame.render_stateful_widget(
                    StatefulImage::default().resize(Resize::Fit(None)),
                    place,
                    protocol,
                );
            }
        }
    }

    /// Photos that were logged or put away.
    pub fn forget_shots(&mut self) {
        self.ready.retain(|key, _| !key.starts_with("shot-"));
    }
}

/// A photo of the diary, loaded once. Gives its key when it is ready to be drawn.
pub fn show(app: &mut App, id: &str) -> Option<String> {
    if !app.prefs.pictures || app.depth.flat() {
        return None;
    }
    let id = id.rsplit('/').next().unwrap_or(id).to_string();
    if app.pictures.has(&id) {
        return Some(id);
    }
    if !app.pictures.known(&id) {
        app.pictures.wait(&id);
        let diary = app.diary.clone();
        let asked = id.clone();
        // Blocks show less than the small copy has. Real pictures are worth the whole one.
        let blocks = app
            .pictures
            .picker
            .as_ref()
            .is_none_or(|picker| picker.protocol_type() == ProtocolType::Halfblocks);
        app.spawn(
            async move {
                let small = match blocks {
                    true => diary.photo(&format!("{asked}?small")).await,
                    false => None,
                };
                let photo = match small {
                    Some(photo) => photo,
                    None => diary.photo(&asked).await?,
                };
                tokio::task::spawn_blocking(move || {
                    image::load_from_memory(&photo.data)
                        .ok()
                        .map(|picture| picture.thumbnail(SIDE, SIDE))
                })
                .await
                .ok()?
            },
            move |app, picture| app.pictures.add(&id, picture),
        );
    }
    None
}

/// The path in a paste, when the whole paste is one photo.
pub fn dropped(text: &str) -> Option<PathBuf> {
    let text = text.trim();
    if text.is_empty() || text.contains('\n') || text.len() > 4096 {
        return None;
    }
    let path = to_path(text);
    let kind = path.extension()?.to_str()?.to_lowercase();
    let photo = ["jpg", "jpeg", "png", "webp", "heic", "heif"].contains(&kind.as_str());
    (photo && path.is_file()).then_some(path)
}

/// Terminals quote dropped paths in their own ways.
pub fn to_path(text: &str) -> PathBuf {
    let text = text.trim();
    let quoted = ['\'', '"']
        .iter()
        .any(|quote| text.len() > 1 && text.starts_with(*quote) && text.ends_with(*quote));
    let mut plain = if quoted {
        text[1..text.len() - 1].to_string()
    } else {
        text.to_string()
    };
    if let Some(rest) = plain.strip_prefix("file://") {
        let mut bytes = vec![];
        let raw = rest.as_bytes();
        let mut i = 0;
        while i < raw.len() {
            let code = (raw[i] == b'%')
                .then(|| raw.get(i + 1..i + 3))
                .flatten()
                .and_then(|hex| u8::from_str_radix(std::str::from_utf8(hex).ok()?, 16).ok());
            bytes.push(code.unwrap_or(raw[i]));
            i += if code.is_some() { 3 } else { 1 };
        }
        plain = String::from_utf8_lossy(&bytes).into_owned();
    } else if !quoted && !cfg!(windows) {
        let mut out = String::new();
        let mut letters = plain.chars();
        while let Some(letter) = letters.next() {
            out.extend(if letter == '\\' {
                letters.next()
            } else {
                Some(letter)
            });
        }
        plain = out;
    }
    if let (Some(rest), Some(home)) = (plain.strip_prefix("~/"), std::env::var_os("HOME")) {
        return PathBuf::from(home).join(rest);
    }
    plain.into()
}

fn prepare(picture: DynamicImage) -> Option<(DynamicImage, Photo)> {
    let picture = if picture.width().max(picture.height()) > 1600 {
        picture.thumbnail(1600, 1600)
    } else {
        picture
    };
    let mut data = Cursor::new(vec![]);
    DynamicImage::ImageRgb8(picture.to_rgb8())
        .write_to(&mut data, ImageFormat::Jpeg)
        .ok()?;
    let small = picture.thumbnail(SIDE, SIDE);
    Some((
        small,
        Photo {
            data: data.into_inner(),
            mime: "image/jpeg".into(),
        },
    ))
}

fn read(path: PathBuf) -> Result<(DynamicImage, Photo), String> {
    let cant = || t!("That photo can't be read");
    if std::fs::metadata(&path)
        .map_err(|_| t!("There is no file at that path"))?
        .len()
        > 60_000_000
    {
        return Err(t!("That photo is too large"));
    }
    let kind = path
        .extension()
        .and_then(|kind| kind.to_str())
        .unwrap_or("")
        .to_lowercase();
    if kind == "heic" || kind == "heif" {
        if !cfg!(target_os = "macos") {
            return Err(t!("HEIC photos can't be read here. Save it as JPEG first"));
        }
        // macOS comes with a converter.
        let target = std::env::temp_dir().join(format!("fud-ai-{}.jpg", std::process::id()));
        let done = std::process::Command::new("/usr/bin/sips")
            .args(["-s", "format", "jpeg"])
            .arg(&path)
            .arg("--out")
            .arg(&target)
            .output();
        let picture = done
            .ok()
            .filter(|done| done.status.success())
            .and_then(|_| image::open(&target).ok());
        let _ = std::fs::remove_file(&target);
        return prepare(picture.ok_or_else(cant)?).ok_or_else(cant);
    }
    let mut reader = ImageReader::open(&path)
        .map_err(|_| cant())?
        .with_guessed_format()
        .map_err(|_| cant())?;
    reader.no_limits();
    let mut limits = image::Limits::default();
    limits.max_alloc = Some(800_000_000);
    reader.limits(limits);
    let mut decoder = reader.into_decoder().map_err(|_| cant())?;
    let turn = image::ImageDecoder::orientation(&mut decoder)
        .unwrap_or(image::metadata::Orientation::NoTransforms);
    let mut picture = DynamicImage::from_decoder(decoder).map_err(|_| cant())?;
    picture.apply_orientation(turn);
    prepare(picture).ok_or_else(cant)
}

fn added(app: &mut App, name: String, found: Result<(DynamicImage, Photo), String>) {
    app.waiting = app.waiting.saturating_sub(1);
    match found {
        Ok((picture, photo)) => {
            let key = format!("shot-{}-{}", photo.data.len(), name);
            app.pictures.add(&key, Some(picture));
            app.shots.push(Shot { key, name, photo });
            app.typing = true;
        }
        Err(problem) => app.bad(problem),
    }
}

pub fn attach(app: &mut App, path: PathBuf) {
    if app.shots.len() >= 4 {
        return app.bad(t!("Four photos at most"));
    }
    app.waiting += 1;
    let name = path
        .file_name()
        .map_or_else(|| t!("Photo"), |name| name.to_string_lossy().into_owned());
    app.spawn(
        async move {
            tokio::task::spawn_blocking(move || read(path))
                .await
                .unwrap_or_else(|_| Err(t!("That photo can't be read")))
        },
        move |app, found| {
            added(app, name, found);
        },
    );
}

/// The clipboard: a picture, a path to one, or text.
pub fn paste(app: &mut App) {
    app.waiting += 1;
    enum Found {
        Picture(Box<(DynamicImage, Photo)>),
        Text(String),
        Nothing,
    }
    let look = || {
        let Ok(mut board) = arboard::Clipboard::new() else {
            return Found::Nothing;
        };
        if let Ok(raw) = board.get_image() {
            let (w, h) = (raw.width as u32, raw.height as u32);
            if let Some(found) = image::RgbaImage::from_raw(w, h, raw.bytes.into_owned())
                .and_then(|raw| prepare(DynamicImage::ImageRgba8(raw)))
            {
                return Found::Picture(Box::new(found));
            }
        }
        board.get_text().map_or(Found::Nothing, Found::Text)
    };
    app.spawn(
        async move {
            tokio::task::spawn_blocking(look)
                .await
                .unwrap_or(Found::Nothing)
        },
        |app, found| {
            app.waiting = app.waiting.saturating_sub(1);
            match found {
                Found::Picture(found) => {
                    app.waiting += 1;
                    added(app, t!("Copied photo"), Ok(*found));
                }
                Found::Text(text) => app.paste(&text),
                Found::Nothing => app.bad(t!("The clipboard has no photo or text")),
            }
        },
    );
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn reads_dropped_paths() {
        let folder = tempfile::tempdir().unwrap();
        let path = folder.path().join("my lunch.png");
        DynamicImage::new_rgb8(8, 8).save(&path).unwrap();
        let shown = path.to_string_lossy().into_owned();
        assert_eq!(dropped(&format!("'{shown}' ")).as_ref(), Some(&path));
        assert_eq!(
            dropped(&format!("file://{}", shown.replace(' ', "%20"))).as_ref(),
            Some(&path)
        );
        if !cfg!(windows) {
            assert_eq!(dropped(&shown.replace(' ', "\\ ")).as_ref(), Some(&path));
        }
        assert_eq!(dropped("2 eggs and toast"), None);
        let (_, photo) = read(path).unwrap();
        assert_eq!(photo.mime, "image/jpeg");
        assert_eq!(&photo.data[..2], [0xFF, 0xD8]);
    }
}
