//! `ai.json`: which AI answers. Keys are never in it.
#[cfg(not(target_family = "wasm"))]
pub use std::fs;
use std::{
    collections::BTreeMap,
    path::{Path, PathBuf},
    sync::Mutex,
};

#[cfg(target_family = "wasm")]
pub use fud_types::platform::kept as fs;
use serde::{Deserialize, Serialize};

#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Choice {
    pub provider: String,
    pub model: String,
}

/// Where the key of a provider is.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum KeyPlace {
    #[default]
    None,
    Keychain,
    File,
    /// An environment variable, read each time and never copied.
    Env,
}

#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Account {
    pub key: KeyPlace,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub base_url: Option<String>,
    #[serde(skip_serializing_if = "String::is_empty")]
    pub model: String,
}

#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Config {
    pub selected: Option<Choice>,
    pub backups: Vec<Choice>,
    pub speech: Option<Choice>,
    pub accounts: BTreeMap<String, Account>,
    /// The person's own words for every request, such as a diet or a region.
    #[serde(skip_serializing_if = "String::is_empty")]
    pub context: String,
    /// USDA reference values for estimates; off as on the phone.
    pub reference_foods: bool,
}

pub struct Store {
    file: PathBuf,
    lock: Mutex<()>,
}

impl Store {
    pub fn new(folder: &Path) -> Self {
        Store {
            file: folder.join("ai.json"),
            lock: Mutex::new(()),
        }
    }

    /// Read again each time: the web and the terminal app can be open together.
    pub fn load(&self) -> Config {
        fs::read(&self.file)
            .ok()
            .and_then(|text| serde_json::from_slice(&text).ok())
            .unwrap_or_default()
    }

    pub fn update<T>(&self, change: impl FnOnce(&mut Config) -> T) -> std::io::Result<T> {
        let _guard = self.lock.lock().unwrap_or_else(|error| error.into_inner());
        let mut config = self.load();
        let result = change(&mut config);
        write_private(&self.file, &serde_json::to_vec_pretty(&config)?)?;
        Ok(result)
    }
}

/// The worker of the extension saves it.
#[cfg(target_family = "wasm")]
pub fn write_private(file: &Path, content: &[u8]) -> std::io::Result<()> {
    fs::write(file, content);
    Ok(())
}

/// Replaces a file in one step; only the person can read it.
#[cfg(not(target_family = "wasm"))]
pub fn write_private(file: &Path, content: &[u8]) -> std::io::Result<()> {
    use std::io::Write;
    let folder = file.parent().unwrap_or(Path::new("."));
    if !folder.exists() {
        fs::create_dir_all(folder)?;
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            fs::set_permissions(folder, fs::Permissions::from_mode(0o700))?;
        }
    }
    // Created with 0600 on Unix.
    let mut temporary = tempfile::NamedTempFile::new_in(folder)?;
    temporary.write_all(content)?;
    temporary.as_file().sync_all()?;
    temporary.persist(file).map_err(|error| error.error)?;
    Ok(())
}
