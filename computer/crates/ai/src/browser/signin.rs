//! Signing in through a page needs a server on this computer, so the extension only takes keys.
use crate::{
    error::{Kind, Result},
    net::Client,
};

pub struct SignIn {
    pub url: String,
}

pub async fn start(_site: &str) -> Result<SignIn> {
    Err(Kind::Generic.into())
}

impl SignIn {
    pub async fn wait(&self) -> Result<String> {
        Err(Kind::Generic.into())
    }

    pub async fn key(&self, _client: &Client, _base_url: &str, _code: &str) -> Result<String> {
        Err(Kind::Generic.into())
    }
}

pub fn open_browser(_url: &str) -> bool {
    false
}
