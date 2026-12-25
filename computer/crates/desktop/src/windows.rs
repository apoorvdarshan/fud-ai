//! What only Windows has: one window for all starts, its messages, title bar and Explorer.
#![allow(unsafe_code)] // Windows' own functions

use std::{
    os::windows::process::CommandExt,
    path::{Path, PathBuf},
};

use fud_types::{config_folder, t};
use tao::{platform::windows::WindowExtWindows, window::Window};
use windows::{
    Win32::{
        Foundation::{COLORREF, ERROR_ALREADY_EXISTS, GetLastError, HWND},
        Graphics::Dwm::{DWMWA_CAPTION_COLOR, DwmSetWindowAttribute},
        System::Threading::CreateMutexW,
        UI::WindowsAndMessaging::{
            FindWindowW, IDYES, IsIconic, MB_ICONINFORMATION, MB_OK, MB_SETFOREGROUND, MB_YESNO,
            MessageBoxW, SW_RESTORE, SetForegroundWindow, ShowWindow,
        },
    },
    core::{HSTRING, w},
};

/// Also the name by which a second start finds the window.
pub const WINDOW_CLASS: &str = "FudAiDesktop";

/// A button that opens a website.
pub struct Button {
    pub label: String,
    pub url: &'static str,
}

impl Button {
    pub fn webview2() -> Self {
        Self {
            label: t!("Open Microsoft's download page"),
            url: "https://developer.microsoft.com/microsoft-edge/webview2/",
        }
    }
}

fn own_home() -> bool {
    std::env::var_os("FUD_AI_HOME").is_some_and(|home| !home.is_empty())
}

pub fn web_folder() -> Option<PathBuf> {
    if own_home() {
        return Some(config_folder().join("WebView"));
    }
    let local = std::env::var_os("LOCALAPPDATA").filter(|folder| !folder.is_empty())?;
    Some(PathBuf::from(local).join("Fud AI").join("WebView"))
}

/// Whether Fud AI is open already. Its window then comes to the front. A setup with a folder of
/// its own may be open next to it.
pub fn is_open_already() -> bool {
    if own_home() {
        return false;
    }
    // SAFETY: the texts live as long as the program. The mutex stays until the program ends,
    // which is how the next start sees this one.
    unsafe {
        let ours = CreateMutexW(None, false, w!("Local\\FudAiDesktop"));
        if ours.is_err() || GetLastError() != ERROR_ALREADY_EXISTS {
            return false;
        }
        if let Ok(window) = FindWindowW(w!("FudAiDesktop"), None) {
            if IsIconic(window).as_bool() {
                let _ = ShowWindow(window, SW_RESTORE);
            }
            let _ = SetForegroundWindow(window);
        }
    }
    true
}

/// Windows 11 can colour the title bar. Windows 10 only has light and dark.
pub fn paint_title_bar(window: &Window, (red, green, blue): (u8, u8, u8)) {
    let color = COLORREF(u32::from_le_bytes([red, green, blue, 0]));
    // SAFETY: the window is open, and the size is that of the colour.
    let _ = unsafe {
        DwmSetWindowAttribute(
            HWND(window.hwnd() as _),
            DWMWA_CAPTION_COLOR,
            (&raw const color).cast(),
            size_of::<COLORREF>() as u32,
        )
    };
}

/// A message next to the window. The app goes on.
pub fn tell(title: &str, text: &str, button: Option<Button>) {
    let (title, text) = (title.to_owned(), text.to_owned());
    std::thread::spawn(move || ask(&title, &text, button));
}

/// A message of its own. Waits for the answer.
pub fn ask(title: &str, text: &str, button: Option<Button>) {
    let mut words = title.to_owned();
    for part in [text, button.as_ref().map_or("", |button| &button.label)] {
        if !part.is_empty() {
            words.push_str("\n\n");
            words.push_str(part);
        }
    }
    let mut style = MB_ICONINFORMATION | MB_SETFOREGROUND;
    if button.is_some() {
        words.push('?');
        style |= MB_YESNO;
    } else {
        style |= MB_OK;
    }
    // SAFETY: the texts live until the message is closed.
    let answer = unsafe { MessageBoxW(None, &HSTRING::from(words), w!("Fud AI"), style) };
    if let Some(button) = button
        && answer == IDYES
    {
        crate::links::open_outside(button.url);
    }
}

/// Shows a file in Explorer.
pub fn show_file(path: &Path) {
    // Explorer wants the quotes in the middle of the argument.
    let _ = std::process::Command::new("explorer.exe")
        .raw_arg(format!("/select,\"{}\"", path.display()))
        .spawn();
}
