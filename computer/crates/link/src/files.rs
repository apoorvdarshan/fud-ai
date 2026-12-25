//! Small files only the person's own user can read, written so that another copy of the program
//! (also the older JavaScript one) never sees half a file.
use std::{
    fs, io,
    path::Path,
    sync::atomic::{AtomicU64, Ordering},
};

use fud_types::Value;

static DRAFTS: AtomicU64 = AtomicU64::new(0);

pub fn private_folder(folder: &Path) -> io::Result<()> {
    let mut builder = fs::DirBuilder::new();
    builder.recursive(true);
    #[cfg(unix)]
    std::os::unix::fs::DirBuilderExt::mode(&mut builder, 0o700);
    builder.create(folder)
}

pub fn write_privately(file: &Path, text: &str) -> io::Result<()> {
    if let Some(folder) = file.parent() {
        private_folder(folder)?;
    }
    let mut draft = file.as_os_str().to_owned();
    draft.push(format!(
        ".{}-{}.tmp",
        std::process::id(),
        DRAFTS.fetch_add(1, Ordering::Relaxed)
    ));
    let written = (|| {
        let mut options = fs::OpenOptions::new();
        options.write(true).create(true).truncate(true);
        #[cfg(unix)]
        std::os::unix::fs::OpenOptionsExt::mode(&mut options, 0o600);
        io::Write::write_all(&mut options.open(&draft)?, text.as_bytes())?;
        fs::rename(&draft, file)
    })();
    if written.is_err() {
        let _ = fs::remove_file(&draft);
    }
    written
}

/// Null when it isn't there or can't be read.
pub fn read_json(file: &Path) -> Value {
    fs::read(file)
        .ok()
        .and_then(|bytes| serde_json::from_slice(&bytes).ok())
        .unwrap_or_default()
}
