//! A Whisper program on this computer.
use std::{
    path::{Path, PathBuf},
    time::Duration,
};

use super::{Recording, cleaned};
use crate::{
    error::{AiError, Kind, Result},
    programs::{self, Places},
};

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
