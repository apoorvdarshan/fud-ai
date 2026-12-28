//! What a program gets from tokio and the system, and the browser extension from the browser.
//! In the extension nothing here blocks, and there are no files: `kept` collects what has to be saved.
#[cfg(not(target_family = "wasm"))]
pub use std::time::Instant;
#[cfg(not(target_family = "wasm"))]
pub use tokio::{
    task::spawn_blocking,
    time::{sleep, timeout},
};
#[cfg(target_family = "wasm")]
pub use web_time::Instant;

/// Goes on by itself, also when nobody waits for it.
pub fn spawn(work: impl Future<Output = ()> + Send + 'static) {
    #[cfg(not(target_family = "wasm"))]
    tokio::spawn(work);
    #[cfg(target_family = "wasm")]
    wasm_bindgen_futures::spawn_local(work);
}

#[cfg(target_family = "wasm")]
pub use browser::{sleep, spawn_blocking, timeout};

#[cfg(target_family = "wasm")]
mod browser {
    use std::{convert::Infallible, time::Duration};

    use js_sys::{Function, Promise, Reflect};
    use tokio::sync::oneshot;
    use wasm_bindgen::{JsCast, JsValue};
    use wasm_bindgen_futures::{JsFuture, spawn_local};

    pub async fn sleep(time: Duration) {
        // What belongs to JavaScript stays in its own task, so this can be waited for anywhere.
        let (done, wait) = oneshot::channel();
        spawn_local(async move {
            let promise = Promise::new(&mut |resolve, _| {
                let global = js_sys::global();
                let timer = Reflect::get(&global, &"setTimeout".into())
                    .ok()
                    .and_then(|timer| timer.dyn_into::<Function>().ok());
                if let Some(timer) = timer {
                    let after = JsValue::from_f64(time.as_millis() as f64);
                    let _ = timer.call2(&global, &resolve, &after);
                }
            });
            let _ = JsFuture::from(promise).await;
            let _ = done.send(());
        });
        let _ = wait.await;
    }

    #[derive(Debug)]
    pub struct Elapsed;

    pub async fn timeout<F: Future>(time: Duration, work: F) -> Result<F::Output, Elapsed> {
        tokio::select! {
            biased;
            result = work => Ok(result),
            () = sleep(time) => Err(Elapsed),
        }
    }

    /// There is no other thread to do it on.
    pub async fn spawn_blocking<T>(work: impl FnOnce() -> T) -> Result<T, Infallible> {
        Ok(work())
    }
}

/// What the extension still has to save. The worker takes it after every request and answers only
/// when the browser has it.
#[cfg(target_family = "wasm")]
pub mod kept {
    use std::{
        collections::HashMap,
        io,
        path::Path,
        sync::{Mutex, MutexGuard, PoisonError},
    };

    pub enum Save {
        /// A row of the diary. Without data it is deleted.
        Row {
            kind: String,
            id: String,
            data: Option<String>,
        },
        /// A change that undo can take back. Without data it is forgotten.
        Undo {
            seq: i64,
            data: Option<String>,
        },
        /// A small settings file. Without data it is deleted.
        File {
            name: String,
            data: Option<Vec<u8>>,
        },
        Photo {
            id: String,
            data: Vec<u8>,
        },
        NoPhotos,
    }

    static QUEUE: Mutex<Vec<Save>> = Mutex::new(Vec::new());
    static FILES: Mutex<Option<HashMap<String, Vec<u8>>>> = Mutex::new(None);

    fn lock<T>(mutex: &Mutex<T>) -> MutexGuard<'_, T> {
        mutex.lock().unwrap_or_else(PoisonError::into_inner)
    }

    pub fn save(what: Save) {
        lock(&QUEUE).push(what);
    }

    pub fn take() -> Vec<Save> {
        std::mem::take(&mut lock(&QUEUE))
    }

    /// Forgets everything in memory, before the saved state is read again.
    pub fn reset() {
        lock(&QUEUE).clear();
        *lock(&FILES) = None;
    }

    fn name_of(path: &Path) -> String {
        path.file_name()
            .unwrap_or_default()
            .to_string_lossy()
            .into_owned()
    }

    /// Puts a saved file, or a photo for a backup, where `read` finds it.
    pub fn lend(name: &str, data: Vec<u8>) {
        lock(&FILES)
            .get_or_insert_default()
            .insert(name.into(), data);
    }

    pub fn give_back(name: &str) {
        if let Some(files) = lock(&FILES).as_mut() {
            files.remove(name);
        }
    }

    pub fn read(path: impl AsRef<Path>) -> io::Result<Vec<u8>> {
        lock(&FILES)
            .as_ref()
            .and_then(|files| files.get(&name_of(path.as_ref())).cloned())
            .ok_or_else(|| io::ErrorKind::NotFound.into())
    }

    /// Photos are only passed on, so they never pile up in memory.
    pub fn write(path: &Path, data: &[u8]) {
        let name = name_of(path);
        if let Some(id) = name.strip_suffix(".jpg") {
            save(Save::Photo {
                id: id.into(),
                data: data.into(),
            });
            return;
        }
        lend(&name, data.into());
        save(Save::File {
            name,
            data: Some(data.into()),
        });
    }

    pub fn remove_file(path: impl AsRef<Path>) -> io::Result<()> {
        let name = name_of(path.as_ref());
        give_back(&name);
        save(Save::File { name, data: None });
        Ok(())
    }
}
