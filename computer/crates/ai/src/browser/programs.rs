//! An extension can't start programs, so there are none. The same parts as `programs.rs`.
#![allow(dead_code)]
use std::{
    collections::HashMap,
    path::{Path, PathBuf},
};

use fud_types::{Photo, Value};

use crate::{
    error::{Kind, Result},
    wire::Deltas,
};

pub struct Program {
    pub id: &'static str,
    pub name: &'static str,
    pub install: &'static str,
    pub sign_in: &'static str,
    pub models: &'static [(&'static str, &'static str)],
    pub vision: bool,
}

pub const DEFAULT: &str = "default";

pub fn all() -> &'static [Program] {
    &[]
}

pub fn find(_id: &str) -> Option<&'static Program> {
    None
}

impl Program {
    pub fn billed_key(&self, _places: &Places) -> Option<&'static str> {
        None
    }

    pub fn model_name(&self, _id: &str) -> Option<&'static str> {
        None
    }

    pub fn note(&self, _places: &Places) -> String {
        String::new()
    }

    pub fn file(&self, _places: &Places) -> Option<PathBuf> {
        None
    }
}

#[derive(Clone)]
pub struct Places {
    pub env: HashMap<String, String>,
}

impl Places {
    /// The browser's language, so food gets its name in it.
    pub fn system() -> Self {
        let read = |of: &wasm_bindgen::JsValue, name: &str| {
            js_sys::Reflect::get(of, &name.into()).unwrap_or_default()
        };
        let language = read(&read(&js_sys::global(), "navigator"), "language").as_string();
        Places {
            env: language
                .into_iter()
                .map(|language| ("LANG".to_owned(), language))
                .collect(),
        }
    }
}

#[derive(Clone, Debug, Default)]
pub struct State {
    pub version: Option<String>,
    pub signed_in: Option<bool>,
}

pub async fn state(_places: &Places, _program: &Program, _file: &Path) -> State {
    State::default()
}

pub async fn opencode_models(_places: &Places, _file: &Path) -> Vec<Value> {
    Vec::new()
}

pub fn is_model_name(_name: &str) -> bool {
    false
}

pub struct Question<'a> {
    pub model: &'a str,
    pub system: &'a str,
    pub prompt: &'a str,
    pub photos: &'a [Photo],
}

pub async fn ask(
    _places: &Places,
    _program: &'static Program,
    _question: Question<'_>,
    _deltas: Option<&Deltas>,
) -> Result<String> {
    Err(Kind::NotInstalled.into())
}
