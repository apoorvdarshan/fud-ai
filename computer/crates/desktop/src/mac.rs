//! What only macOS has: the menu bar, its messages and the Finder.
use std::{path::Path, sync::Arc};

use block2::RcBlock;
use fud_types::t;
use muda::{Menu, MenuEvent, MenuItem, PredefinedMenuItem as Ready, Submenu};
use objc2::{MainThreadMarker, MainThreadOnly, rc::Retained};
use objc2_app_kit::{
    NSAlert, NSAlertFirstButtonReturn, NSApplication, NSModalResponse, NSWorkspace,
};
use objc2_foundation::{NSArray, NSString, NSURL};
use tao::event_loop::EventLoopProxy;

use crate::app::Said;

/// A button that opens a website.
pub struct Button {
    pub label: String,
    pub url: &'static str,
}

/// macOS keeps the web view's files where it wants, by the app's identifier.
pub fn web_folder() -> Option<std::path::PathBuf> {
    None
}

pub fn menu(proxy: EventLoopProxy<Said>) -> anyhow::Result<Menu> {
    let item = |id: &str, text: String, keys: &str| -> anyhow::Result<MenuItem> {
        let keys = Some(keys).filter(|keys| !keys.is_empty());
        let keys = keys.map(str::parse).transpose()?;
        Ok(MenuItem::with_id(id, text, true, keys))
    };
    let line = Ready::separator;

    let app = Submenu::with_items(
        "Fud AI",
        true,
        &[
            &Ready::about(Some(&t!("About Fud AI")), None),
            &item("updates", t!("Check for Updates…"), "")?,
            &line(),
            &Ready::hide(Some(&t!("Hide Fud AI"))),
            &Ready::hide_others(Some(&t!("Hide Others"))),
            &Ready::show_all(Some(&t!("Show All"))),
            &line(),
            &Ready::quit(Some(&t!("Quit Fud AI"))),
        ],
    )?;
    let edit = Submenu::with_items(
        t!("Edit"),
        true,
        &[
            &Ready::undo(Some(&t!("Undo"))),
            &Ready::redo(Some(&t!("Redo"))),
            &line(),
            &Ready::cut(Some(&t!("Cut"))),
            &Ready::copy(Some(&t!("Copy"))),
            &Ready::paste(Some(&t!("Paste"))),
            &Ready::select_all(Some(&t!("Select All"))),
        ],
    )?;
    let view = Submenu::with_items(
        t!("View"),
        true,
        &[
            &item("reload", t!("Reload"), "Cmd+R")?,
            &line(),
            &item("bigger", t!("Bigger"), "Cmd+=")?,
            &item("smaller", t!("Smaller"), "Cmd+-")?,
            &item("actual", t!("Actual Size"), "Cmd+0")?,
        ],
    )?;
    let window = Submenu::with_items(
        t!("Window"),
        true,
        &[
            &Ready::minimize(Some(&t!("Minimize"))),
            &Ready::maximize(Some(&t!("Zoom"))),
            &line(),
            &Ready::close_window(Some(&t!("Close"))),
        ],
    )?;
    let help = Submenu::with_items(
        t!("Help"),
        true,
        &[
            &item("website", t!("Fud AI Website"), "")?,
            &item("report", t!("Report a Problem"), "")?,
        ],
    )?;
    let menu = Menu::with_items(&[&app, &edit, &view, &window, &help])?;
    menu.init_for_nsapp();
    window.set_as_windows_menu_for_nsapp();
    help.set_as_help_menu_for_nsapp();
    MenuEvent::set_event_handler(Some(Arc::new(move |event: MenuEvent| {
        let _ = proxy.send_event(Said::Menu(event.id.0));
    })));
    Ok(menu)
}

fn alert(title: &str, text: &str, label: Option<&str>) -> Option<Retained<NSAlert>> {
    let alert = NSAlert::new(MainThreadMarker::new()?);
    alert.setMessageText(&NSString::from_str(title));
    alert.setInformativeText(&NSString::from_str(text));
    if let Some(label) = label {
        alert.addButtonWithTitle(&NSString::from_str(label));
        alert.addButtonWithTitle(&NSString::from_str(&t!("Not Now")));
    }
    Some(alert)
}

/// A message on the window. The app goes on.
fn sheet(title: &str, text: &str, label: Option<&str>, press: impl Fn() + 'static) {
    let Some(alert) = alert(title, text, label) else {
        return;
    };
    let app = NSApplication::sharedApplication(alert.window().mtm());
    let window = app
        .windows()
        .iter()
        .find(|window| window.canBecomeMainWindow() && window.attachedSheet().is_none());
    if let Some(window) = window {
        let has_button = label.is_some();
        let done = RcBlock::new(move |response: NSModalResponse| {
            if has_button && response == NSAlertFirstButtonReturn {
                press();
            }
        });
        alert.beginSheetModalForWindow_completionHandler(&window, Some(&done));
    }
}

pub fn tell(title: &str, text: &str, button: Option<Button>) {
    let (label, url) = button.map(|it| (it.label, it.url)).unzip();
    sheet(title, text, label.as_deref(), move || {
        url.into_iter().for_each(crate::links::open_outside)
    });
}

/// Says that there is a newer version, and lets the person put it in place.
pub fn offer_update(title: &str, text: &str, proxy: EventLoopProxy<Said>) {
    sheet(title, text, Some(&t!("Update and Restart")), move || {
        let _ = proxy.send_event(Said::Update);
    });
}

/// A message of its own. Waits for the answer, so not while the window's events run.
pub fn ask(title: &str, text: &str, button: Option<Button>) {
    let label = button.as_ref().map(|button| button.label.as_str());
    if let Some(alert) = alert(title, text, label)
        && alert.runModal() == NSAlertFirstButtonReturn
        && let Some(button) = button
    {
        crate::links::open_outside(button.url);
    }
}

/// Shows a file in the Finder.
pub fn show_file(path: &Path) {
    let file = NSURL::fileURLWithPath(&NSString::from_str(&path.to_string_lossy()));
    NSWorkspace::sharedWorkspace()
        .activateFileViewerSelectingURLs(&NSArray::from_retained_slice(&[file]));
}
