//! An extension can't start programs.
use super::Recording;
use crate::{
    error::{Kind, Result},
    programs::Places,
};

pub struct Whisper;

pub fn whisper(_places: &Places) -> Option<Whisper> {
    None
}

impl Whisper {
    pub async fn transcribe(
        &self,
        _places: &Places,
        _recording: &Recording,
        _language: Option<&str>,
    ) -> Result<String> {
        Err(Kind::NotInstalled.into())
    }
}
