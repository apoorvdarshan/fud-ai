//! What nobody should wait for goes on in a second, invisible copy of this program after the
//! command is done: reading the phone again, and asking for a newer version.
use std::process::{Command, Stdio};

use fud_types::{Diary, Value, json};

use crate::{Context, update};

/// Starts it and doesn't look back.
pub fn start(args: &[&str]) {
    let Ok(program) = std::env::current_exe() else {
        return;
    };
    let mut command = Command::new(program);
    command
        .arg("quietly")
        .args(args)
        .stdin(Stdio::null())
        .stdout(Stdio::null())
        .stderr(Stdio::null());
    // Ctrl+C in this terminal isn't for that one, and it gets no window.
    #[cfg(unix)]
    std::os::unix::process::CommandExt::process_group(&mut command, 0);
    #[cfg(windows)]
    std::os::windows::process::CommandExt::creation_flags(&mut command, 0x0800_0000);
    let _ = command.spawn();
}

pub async fn work(context: &Context, view: Option<String>, args: Option<String>) {
    let Some(view) = view else {
        return update::ask().await;
    };
    let args: Value = args
        .and_then(|args| serde_json::from_str(&args).ok())
        .unwrap_or_default();
    if let Some(phone) = context.phone()
        && phone.refresh().await.is_ok()
    {
        context.current.view("state", json!({})).await;
        context.current.view(&view, args).await;
    }
}
