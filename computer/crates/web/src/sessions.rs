//! Who may use the app: a key that works once, traded for a cookie this program remembers.
use std::{
    collections::HashMap,
    path::{Path, PathBuf},
    sync::{Mutex, MutexGuard, PoisonError},
    time::{SystemTime, UNIX_EPOCH},
};

use sha2::{Digest, Sha256};

pub const COOKIE: &str = "fud_ai_web";
pub const COOKIE_SECONDS: u64 = 90 * 24 * 60 * 60;
/// Long enough to copy the link by hand.
const KEY_SECONDS: u64 = 30 * 60;

/// Only hashes are kept, in memory and on disk, so the file doesn't let anyone in.
pub struct Sessions {
    file: Option<PathBuf>,
    keys: Mutex<HashMap<String, u64>>,
    cookies: Mutex<HashMap<String, u64>>,
}

impl Sessions {
    pub fn open(file: Option<PathBuf>) -> Self {
        let cookies = file.as_deref().map(read).unwrap_or_default();
        Self {
            file,
            keys: Mutex::default(),
            cookies: Mutex::new(cookies),
        }
    }

    pub fn new_key(&self) -> String {
        let key = secret();
        lock(&self.keys).insert(hash(&key), now() + KEY_SECONDS);
        key
    }

    /// Takes the key, so it can't be used again, and gives a new cookie.
    pub fn trade(&self, key: &str) -> Option<String> {
        let until = lock(&self.keys).remove(&hash(key))?;
        if until < now() {
            return None;
        }
        let cookie = secret();
        let mut cookies = lock(&self.cookies);
        cookies.retain(|_, until| *until > now());
        cookies.insert(hash(&cookie), now() + COOKIE_SECONDS);
        if let Some(file) = &self.file {
            // Without the file this browser only has to be let in again after a restart.
            let _ = write(file, &cookies);
        }
        Some(cookie)
    }

    pub fn knows(&self, cookie: &str) -> bool {
        lock(&self.cookies)
            .get(&hash(cookie))
            .is_some_and(|until| *until > now())
    }
}

fn lock<T>(mutex: &Mutex<T>) -> MutexGuard<'_, T> {
    mutex.lock().unwrap_or_else(PoisonError::into_inner)
}

fn now() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map_or(0, |time| time.as_secs())
}

fn hex(bytes: &[u8]) -> String {
    bytes.iter().map(|byte| format!("{byte:02x}")).collect()
}

fn hash(secret: &str) -> String {
    hex(&Sha256::digest(secret.as_bytes()))
}

fn secret() -> String {
    let mut bytes = [0; 32];
    getrandom::fill(&mut bytes).expect("the computer gives random numbers");
    hex(&bytes)
}

fn read(file: &Path) -> HashMap<String, u64> {
    let text = std::fs::read_to_string(file).unwrap_or_default();
    let mut saved: HashMap<String, u64> = serde_json::from_str(&text).unwrap_or_default();
    saved.retain(|_, until| *until > now());
    saved
}

fn write(file: &Path, cookies: &HashMap<String, u64>) -> std::io::Result<()> {
    use std::io::Write;
    if let Some(folder) = file.parent() {
        let mut builder = std::fs::DirBuilder::new();
        builder.recursive(true);
        #[cfg(unix)]
        std::os::unix::fs::DirBuilderExt::mode(&mut builder, 0o700);
        builder.create(folder)?;
    }
    let new = file.with_extension("new");
    let mut options = std::fs::OpenOptions::new();
    options.write(true).create(true).truncate(true);
    #[cfg(unix)]
    std::os::unix::fs::OpenOptionsExt::mode(&mut options, 0o600);
    options
        .open(&new)?
        .write_all(serde_json::to_string(cookies)?.as_bytes())?;
    std::fs::rename(new, file)
}
