//! `--check`: opens the window, waits until the page has drawn, and says how it went. Used
//! before a release, so nobody has to be there to look.
use std::{
    path::PathBuf,
    sync::{Arc, Mutex, PoisonError},
    time::{Duration, Instant},
};

const PATIENCE: Duration = Duration::from_secs(60);

pub struct Check {
    file: Option<PathBuf>,
    began: Instant,
    /// The last thing the page said about itself.
    page: Arc<Mutex<String>>,
}

impl Check {
    pub fn start(file: Option<PathBuf>) -> Self {
        let check = Self {
            file,
            began: Instant::now(),
            page: Arc::default(),
        };
        let (file, page) = (check.file.clone(), check.page.clone());
        // Not in the event loop, which may be what hangs.
        std::thread::spawn(move || {
            std::thread::sleep(PATIENCE);
            let page = page.lock().unwrap_or_else(PoisonError::into_inner);
            write(
                &file,
                &format!("failed: nothing was drawn in 60 seconds\n{page}"),
            );
            std::process::exit(1);
        });
        check
    }

    pub fn hears(&self, page: &str) {
        *self.page.lock().unwrap_or_else(PoisonError::into_inner) = page.into();
    }

    pub fn passed(&self, page: &str) {
        let time = self.began.elapsed().as_millis();
        write(&self.file, &format!("ok: drawn after {time} ms\n{page}"));
    }

    pub fn failed(&self, reason: &str) {
        write(&self.file, &format!("failed: {reason}"));
    }
}

fn write(file: &Option<PathBuf>, text: &str) {
    println!("{text}");
    if let Some(file) = file
        && let Err(error) = std::fs::write(file, format!("{text}\n"))
    {
        eprintln!("{}: {error}", file.display());
    }
}
