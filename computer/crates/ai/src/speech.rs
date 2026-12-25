//! Turns a recording into text, with a service or a Whisper program on this computer.
use std::{
    path::{Path, PathBuf},
    time::Duration,
};

use reqwest::{
    Client, Response,
    multipart::{Form, Part},
};
use serde_json::{Value, json};

use crate::{
    error::{AiError, Kind, Result},
    http,
    programs::{self, Places},
    wire::{Target, signed},
};

/// Services that can do it, best first, with their usual model.
pub const SERVICES: [(&str, &str); 8] = [
    ("groq", "whisper-large-v3-turbo"),
    ("openai", "gpt-transcribe"),
    ("gemini", "gemini-3.5-transcribe"),
    ("mistral", "voxtral-mini-transcribe-3-0"),
    ("xai", "grok-voice-transcribe-2.0"),
    ("deepgram", "nova-3"),
    ("elevenlabs", "scribe_v2"),
    ("assemblyai", "assemblyai-stt-3-7"),
];
pub const LOCAL: &str = "whisper";

const PATIENCE: Duration = Duration::from_secs(120);

pub struct Recording {
    pub data: Vec<u8>,
    /// Without parameters: `audio/webm`.
    pub mime: String,
}

impl Recording {
    pub fn new(data: Vec<u8>, mime: &str) -> Self {
        let plain = mime
            .split(';')
            .next()
            .unwrap_or_default()
            .trim()
            .to_lowercase();
        let mime = match plain.as_str() {
            "audio/x-m4a" | "audio/m4a" | "audio/aac" | "video/mp4" => "audio/mp4",
            "audio/x-wav" | "audio/wave" | "audio/vnd.wave" => "audio/wav",
            "audio/mp3" => "audio/mpeg",
            "video/webm" | "" => "audio/webm",
            other => other,
        };
        Recording {
            data,
            mime: mime.into(),
        }
    }

    fn file_name(&self) -> &'static str {
        match self.mime.as_str() {
            "audio/mp4" => "recording.m4a",
            "audio/wav" => "recording.wav",
            "audio/mpeg" => "recording.mp3",
            "audio/ogg" => "recording.ogg",
            "audio/flac" => "recording.flac",
            _ => "recording.webm",
        }
    }
}

/// `language` is a code such as `en` or `pt-BR`.
pub async fn transcribe(
    client: &Client,
    target: &Target,
    recording: &Recording,
    language: Option<&str>,
) -> Result<String> {
    let language = language.map(str::trim).filter(|code| {
        !code.is_empty() && code.chars().all(|c| c.is_ascii_alphanumeric() || c == '-')
    });
    let text = match target.provider.id {
        "gemini" => gemini(client, target, recording, language).await?,
        "deepgram" => deepgram(client, target, recording, language).await?,
        "assemblyai" => assembly(client, target, recording, language).await?,
        _ => form(client, target, recording, language).await?,
    };
    cleaned(&text)
}

fn cleaned(text: &str) -> Result<String> {
    let text = text.trim();
    if text.is_empty() {
        Err(Kind::Unreadable.into())
    } else {
        Ok(text.to_owned())
    }
}

async fn checked(request: reqwest::RequestBuilder) -> Result<Response> {
    let response = request
        .timeout(PATIENCE)
        .send()
        .await
        .map_err(|error| http::network(&error))?;
    if response.status().is_success() {
        Ok(response)
    } else {
        Err(http::failure(response).await)
    }
}

async fn form(
    client: &Client,
    target: &Target,
    recording: &Recording,
    language: Option<&str>,
) -> Result<String> {
    let file = Part::bytes(recording.data.clone())
        .file_name(recording.file_name())
        .mime_str(&recording.mime)
        .map_err(|_| Kind::Generic)?;
    let (path, model, spoken) = match target.provider.id {
        "xai" => ("stt", "model", "language"),
        "elevenlabs" => ("speech-to-text", "model_id", "language_code"),
        _ => ("audio/transcriptions", "model", "language"),
    };
    let mut form = Form::new().text(model, target.model.clone());
    // These want two letters.
    if let Some(code) = language
        .and_then(|code| code.split('-').next())
        .filter(|code| code.len() == 2)
    {
        form = form.text(spoken, code.to_lowercase());
    }
    if target.provider.id == "elevenlabs" {
        // Otherwise it writes (laughter) and such.
        form = form.text("tag_audio_events", "false");
    }
    // Grok wants the file last.
    let form = form.part("file", file);
    let request =
        signed(client.post(format!("{}/{path}", target.base_url)), target).multipart(form);
    let answer = http::read_json(checked(request).await?).await?;
    Ok(answer["text"].as_str().unwrap_or_default().to_owned())
}

async fn gemini(
    client: &Client,
    target: &Target,
    recording: &Recording,
    language: Option<&str>,
) -> Result<String> {
    let base = &target.base_url;
    let upload_base = base.replacen("/v1beta", "/upload/v1beta", 1);
    let start = signed(client.post(format!("{upload_base}/files")), target)
        .header("X-Goog-Upload-Protocol", "resumable")
        .header("X-Goog-Upload-Command", "start")
        .header("X-Goog-Upload-Header-Content-Length", recording.data.len())
        .header("X-Goog-Upload-Header-Content-Type", &recording.mime)
        .json(&json!({ "file": { "display_name": "fud-ai-speech" } }));
    let started = checked(start).await?;
    let address = started
        .headers()
        .get("x-goog-upload-url")
        .and_then(|url| url.to_str().ok())
        .ok_or(Kind::Unreadable)?;
    let upload = client
        .post(address)
        .header("X-Goog-Upload-Offset", "0")
        .header("X-Goog-Upload-Command", "upload, finalize")
        .body(recording.data.clone());
    let file = http::read_json(checked(upload).await?).await?;
    let (uri, name) = (
        file["file"]["uri"].as_str().ok_or(Kind::Unreadable)?,
        file["file"]["name"].as_str().ok_or(Kind::Unreadable)?,
    );

    let codes: Vec<&str> = language.into_iter().collect();
    let ask = signed(client.post(format!("{base}/interactions")), target).json(&json!({
        "model": target.model, "store": false, "input": [{ "type": "audio", "uri": uri, "mime_type": recording.mime }],
        "generation_config": { "transcription_config": { "language_codes": codes, "mode": { "type": "verbatim" } } } }));
    let answer = async { http::read_json(checked(ask).await?).await }.await;
    // The recording shouldn't stay there.
    let _ = checked(signed(client.delete(format!("{base}/{name}")), target)).await;
    let answer = answer?;
    let first = |list: &Value| {
        list.as_array().into_iter().flatten().find_map(|part| {
            part["text"]
                .as_str()
                .filter(|text| !text.is_empty())
                .map(str::to_owned)
        })
    };
    let text = answer["output_text"]
        .as_str()
        .filter(|text| !text.trim().is_empty())
        .map(str::to_owned);
    text.or_else(|| first(&answer["outputs"]))
        .or_else(|| {
            answer["steps"]
                .as_array()?
                .iter()
                .find_map(|step| first(&step["content"]))
        })
        .ok_or_else(|| Kind::Unreadable.into())
}

async fn deepgram(
    client: &Client,
    target: &Target,
    recording: &Recording,
    language: Option<&str>,
) -> Result<String> {
    let request = client
        .post(format!("{}/listen", target.base_url))
        .query(&[
            ("model", target.model.as_str()),
            ("smart_format", "true"),
            ("punctuate", "true"),
        ])
        .query(&[language.map_or(("detect_language", "true"), |code| ("language", code))])
        .header("content-type", &recording.mime)
        .body(recording.data.clone());
    let answer = http::read_json(checked(signed(request, target)).await?).await?;
    Ok(
        answer["results"]["channels"][0]["alternatives"][0]["transcript"]
            .as_str()
            .unwrap_or_default()
            .to_owned(),
    )
}

async fn assembly(
    client: &Client,
    target: &Target,
    recording: &Recording,
    language: Option<&str>,
) -> Result<String> {
    let base = &target.base_url;
    let upload = client
        .post(format!("{base}/upload"))
        .header("content-type", "application/octet-stream")
        .body(recording.data.clone());
    let file = http::read_json(checked(signed(upload, target)).await?).await?;
    let mut body = json!({ "audio_url": file["upload_url"], "speech_models": [target.model, "universal-2"], "disfluencies": false });
    match language {
        Some(code) => body["language_code"] = code.replace('-', "_").to_lowercase().into(),
        None => body["language_detection"] = true.into(),
    }
    let job = http::read_json(
        checked(signed(client.post(format!("{base}/transcript")), target).json(&body)).await?,
    )
    .await?;
    let id = job["id"].as_str().ok_or(Kind::Unreadable)?;
    for _ in 0..90 {
        let state = http::read_json(
            checked(signed(
                client.get(format!("{base}/transcript/{id}")),
                target,
            ))
            .await?,
        )
        .await?;
        match state["status"].as_str() {
            Some("completed") => return Ok(state["text"].as_str().unwrap_or_default().to_owned()),
            Some("error") => return Err(Kind::Generic.into()),
            _ => tokio::time::sleep(Duration::from_secs(1)).await,
        }
    }
    Err(Kind::Timeout.into())
}

/// Whisper on this computer: whisper.cpp with a model file, or OpenAI's Python program.
pub struct Whisper {
    program: PathBuf,
    /// Only whisper.cpp needs one.
    model: Option<PathBuf>,
    converter: Option<PathBuf>,
}

pub fn whisper(places: &Places) -> Option<Whisper> {
    let converter = places.find("ffmpeg");
    if let Some(program) = places.find("whisper-cli")
        && let Some(model) = find_model(places)
    {
        return Some(Whisper {
            program,
            model: Some(model),
            converter,
        });
    }
    // This one needs ffmpeg itself.
    converter.as_ref()?;
    Some(Whisper {
        program: places.find("whisper")?,
        model: None,
        converter,
    })
}

fn find_model(places: &Places) -> Option<PathBuf> {
    if let Some(file) = places
        .env
        .get("WHISPER_MODEL")
        .map(PathBuf::from)
        .filter(|file| file.is_file())
    {
        return Some(file);
    }
    let home = PathBuf::from(
        places
            .env
            .get("HOME")
            .or_else(|| places.env.get("USERPROFILE"))?,
    );
    let folders = [
        home.join(".cache/whisper.cpp"),
        home.join(".cache/whisper"),
        home.join("whisper.cpp/models"),
        "/opt/homebrew/share/whisper-cpp".into(),
        "/usr/local/share/whisper-cpp".into(),
    ];
    let files = folders
        .iter()
        .filter_map(|folder| std::fs::read_dir(folder).ok())
        .flatten()
        .flatten()
        .map(|entry| entry.path());
    let is_model = |file: &PathBuf| {
        let name = file.file_name().unwrap_or_default().to_string_lossy();
        name.starts_with("ggml-")
            && name.ends_with(".bin")
            && !name.contains("for-tests")
            && !name.contains("vad")
    };
    // The largest understands best.
    files
        .filter(is_model)
        .max_by_key(|file| file.metadata().map_or(0, |about| about.len()))
}

impl Whisper {
    pub async fn transcribe(
        &self,
        places: &Places,
        recording: &Recording,
        language: Option<&str>,
    ) -> Result<String> {
        let folder = tempfile::tempdir().map_err(|_| Kind::Generic)?;
        let mut file = folder.path().join(recording.file_name());
        std::fs::write(&file, &recording.data).map_err(|_| Kind::Generic)?;
        let code = language
            .and_then(|code| code.split('-').next())
            .filter(|code| code.len() == 2 && code.chars().all(|c| c.is_ascii_alphabetic()));
        let slow = Duration::from_secs(300);
        let path = |file: &Path| file.to_string_lossy().into_owned();

        let Some(model) = &self.model else {
            let out = path(folder.path());
            let input = path(&file);
            let mut args = vec![
                input.as_str(),
                "--model",
                "base",
                "--output_format",
                "txt",
                "--output_dir",
                &out,
                "--verbose",
                "False",
            ];
            args.extend(code.into_iter().flat_map(|code| ["--language", code]));
            run(places, &self.program, &args, slow).await?;
            return cleaned(
                &std::fs::read_to_string(file.with_extension("txt"))
                    .map_err(|_| Kind::Unreadable)?,
            );
        };
        if !matches!(
            recording.mime.as_str(),
            "audio/wav" | "audio/mpeg" | "audio/flac"
        ) {
            let converter = self.converter.as_ref().ok_or(Kind::Unreadable)?;
            let wav = folder.path().join("converted.wav");
            run(
                places,
                converter,
                &[
                    "-loglevel",
                    "error",
                    "-i",
                    &path(&file),
                    "-ar",
                    "16000",
                    "-ac",
                    "1",
                    &path(&wav),
                ],
                slow,
            )
            .await?;
            file = wav;
        }
        let text = run(
            places,
            &self.program,
            &[
                "-m",
                &path(model),
                "-f",
                &path(&file),
                "-l",
                code.unwrap_or("auto"),
                "-nt",
                "-np",
            ],
            slow,
        )
        .await?;
        cleaned(&text.split_whitespace().collect::<Vec<_>>().join(" "))
    }
}

async fn run(places: &Places, program: &Path, args: &[&str], patience: Duration) -> Result<String> {
    match programs::output(places, program, args, patience).await {
        Some((true, text)) => Ok(text),
        Some(_) => Err(Kind::Generic.into()),
        None => Err(AiError::from(Kind::Timeout)),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn recordings_have_one_name_per_kind() {
        for (mime, plain, file) in [
            ("audio/webm;codecs=opus", "audio/webm", "recording.webm"),
            ("audio/x-m4a", "audio/mp4", "recording.m4a"),
            ("audio/wave", "audio/wav", "recording.wav"),
        ] {
            let recording = Recording::new(Vec::new(), mime);
            assert_eq!(
                (recording.mime.as_str(), recording.file_name()),
                (plain, file)
            );
        }
    }
}
