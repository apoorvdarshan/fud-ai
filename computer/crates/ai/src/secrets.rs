//! Keys live in the system's keychain, or in a file only the person can read.
#[cfg(not(target_family = "wasm"))]
use std::time::Duration;
use std::{
    collections::{BTreeMap, HashMap},
    path::{Path, PathBuf},
    sync::Mutex,
};

use crate::config::{KeyPlace, fs, write_private};

#[cfg(not(target_family = "wasm"))]
const SERVICE: &str = "Fud AI";
/// The system may ask the person first.
#[cfg(not(target_family = "wasm"))]
const PATIENCE: Duration = Duration::from_secs(120);

pub struct Secrets {
    file: PathBuf,
    keychain: bool,
    lock: Mutex<()>,
    /// So the keychain is asked once.
    seen: Mutex<HashMap<String, String>>,
}

impl Secrets {
    pub fn new(folder: &Path, keychain: bool) -> Self {
        Secrets {
            file: folder.join("ai-keys.json"),
            keychain,
            lock: Mutex::default(),
            seen: Mutex::default(),
        }
    }

    fn seen(&self) -> std::sync::MutexGuard<'_, HashMap<String, String>> {
        self.seen.lock().unwrap_or_else(|error| error.into_inner())
    }

    fn read_file(&self) -> BTreeMap<String, String> {
        fs::read(&self.file)
            .ok()
            .and_then(|text| serde_json::from_slice(&text).ok())
            .unwrap_or_default()
    }

    fn change_file(
        &self,
        change: impl FnOnce(&mut BTreeMap<String, String>),
    ) -> std::io::Result<()> {
        let _guard = self.lock.lock().unwrap_or_else(|error| error.into_inner());
        let mut keys = self.read_file();
        change(&mut keys);
        if keys.is_empty() {
            return match fs::remove_file(&self.file) {
                Err(error) if error.kind() != std::io::ErrorKind::NotFound => Err(error),
                _ => Ok(()),
            };
        }
        write_private(&self.file, &serde_json::to_vec(&keys)?)
    }

    pub async fn save(&self, provider: &str, key: &str) -> std::io::Result<KeyPlace> {
        let place = if self.keychain && in_keychain(provider, Some(key)).await.is_some() {
            // An older copy in the file would only be a second place to leak from.
            let _ = self.change_file(|keys| drop(keys.remove(provider)));
            KeyPlace::Keychain
        } else {
            self.change_file(|keys| drop(keys.insert(provider.into(), key.into())))?;
            KeyPlace::File
        };
        self.seen().insert(provider.into(), key.into());
        Ok(place)
    }

    pub async fn load(&self, provider: &str, place: KeyPlace) -> Option<String> {
        if let Some(key) = self.seen().get(provider) {
            return Some(key.clone());
        }
        let key = match place {
            KeyPlace::Keychain => in_keychain(provider, None).await?,
            KeyPlace::File => self.read_file().remove(provider)?,
            KeyPlace::Env | KeyPlace::None => return None,
        };
        self.seen().insert(provider.into(), key.clone());
        Some(key)
    }

    #[cfg_attr(target_family = "wasm", allow(unused_variables))]
    pub async fn remove(&self, provider: &str, place: KeyPlace) {
        self.seen().remove(provider);
        let _ = self.change_file(|keys| drop(keys.remove(provider)));
        #[cfg(not(target_family = "wasm"))]
        if place == KeyPlace::Keychain {
            let provider = provider.to_owned();
            let delete = tokio::task::spawn_blocking(move || {
                keyring::v1::Entry::new(SERVICE, &provider)
                    .and_then(|entry| entry.delete_credential())
            });
            let _ = tokio::time::timeout(PATIENCE, delete).await;
        }
    }
}

/// A browser has none for extensions.
#[cfg(target_family = "wasm")]
async fn in_keychain(_provider: &str, _save: Option<&str>) -> Option<String> {
    None
}

/// Saves and reads back, or only reads.
#[cfg(not(target_family = "wasm"))]
async fn in_keychain(provider: &str, save: Option<&str>) -> Option<String> {
    let (provider, save) = (provider.to_owned(), save.map(str::to_owned));
    let work = tokio::task::spawn_blocking(move || {
        let entry = keyring::v1::Entry::new(SERVICE, &provider)?;
        if let Some(key) = &save {
            entry.set_password(key)?;
        }
        entry.get_password()
    });
    tokio::time::timeout(PATIENCE, work).await.ok()?.ok()?.ok()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[tokio::test]
    async fn a_file_only_the_person_can_read() {
        let folder = tempfile::tempdir().unwrap();
        let secrets = Secrets::new(folder.path(), false);
        assert_eq!(secrets.save("groq", "gsk-1").await.unwrap(), KeyPlace::File);
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            let mode = std::fs::metadata(folder.path().join("ai-keys.json"))
                .unwrap()
                .permissions()
                .mode();
            assert_eq!(mode & 0o777, 0o600);
        }
        let again = Secrets::new(folder.path(), false);
        assert_eq!(
            again.load("groq", KeyPlace::File).await.as_deref(),
            Some("gsk-1")
        );
        again.remove("groq", KeyPlace::File).await;
        assert_eq!(again.load("groq", KeyPlace::File).await, None);
        assert!(!folder.path().join("ai-keys.json").exists());
    }
}
