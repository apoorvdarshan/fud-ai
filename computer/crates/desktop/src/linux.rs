//! What only Linux has: GTK's messages, title bar and keys, and the desktop's file manager.
#![allow(unsafe_code)] // only to set a variable, before there are threads

use std::path::{Path, PathBuf};

use fud_types::{config_folder, t};
use gtk::{
    gdk, gio,
    glib::{self, Variant, variant::ToVariant},
    prelude::*,
};
use tao::{
    event_loop::{EventLoopProxy, EventLoopWindowTarget},
    platform::unix::{EventLoopWindowTargetExtUnix, WindowExtUnix},
    window::Window,
};
use webkit2gtk::{SettingsExt, WebViewExt};
use wry::{WebView, WebViewExtUnix};

use crate::{app::Said, links::open_outside, look::Look};

/// The name of the .desktop file and the icon, and how the desktop tells whose window it is.
pub const ID: &str = "app.fud-ai.computer";

/// A button that opens a website.
pub struct Button {
    pub label: String,
    pub url: &'static str,
}

/// With NVIDIA's own driver, WebKitGTK's faster way of drawing leaves the window empty or ends the
/// app (WebKit bugs 280210 and 324551). This page is light enough for the plain one. Has to come
/// first, while there is one thread.
pub fn avoid_empty_window() {
    const PLAIN: &str = "WEBKIT_DISABLE_DMABUF_RENDERER";
    if std::env::var_os(PLAIN).is_none() && Path::new("/proc/driver/nvidia/version").exists() {
        // SAFETY: nothing else runs yet that could read the variables.
        unsafe { std::env::set_var(PLAIN, "1") };
    }
}

/// Whether windows can be opened. Also gives them their name on Wayland.
pub fn has_screen() -> bool {
    glib::set_prgname(Some(ID));
    glib::set_application_name("Fud AI");
    gtk::init().is_ok()
}

/// The windows' name on X11, which GTK would write with a capital letter.
pub fn name_windows() {
    gdk::set_program_class(ID);
}

/// Then the diary is another one, so it may be open next to the usual one.
pub fn own_home() -> bool {
    std::env::var_os("FUD_AI_HOME").is_some_and(|home| !home.is_empty())
}

pub fn web_folder() -> Option<PathBuf> {
    if own_home() {
        return Some(config_folder().join("WebView"));
    }
    Some(glib::user_data_dir().join("fud-ai").join("WebView"))
}

/// The file that starts the app, which AI apps are told to use. An AppImage is opened in a new
/// folder each time, so there it is the AppImage itself.
pub fn program() -> PathBuf {
    let running = std::env::current_exe().unwrap_or_default();
    let set = |name| std::env::var_os(name).map(PathBuf::from);
    image(&running, set("APPDIR"), set("APPIMAGE")).unwrap_or(running)
}

/// Another app's AppImage passes these on to the programs it starts, so they may not be ours.
fn image(running: &Path, opened: Option<PathBuf>, image: Option<PathBuf>) -> Option<PathBuf> {
    let opened = opened.filter(|folder| folder.is_absolute())?;
    image.filter(|_| running.starts_with(opened))
}

/// The window's icon and keys, and what the web view needs before it loads the page.
pub fn prepare(
    target: &EventLoopWindowTarget<Said>,
    window: &Window,
    view: &WebView,
    proxy: &EventLoopProxy<Said>,
) {
    let window = window.gtk_window();
    // Another start brings this window to the front. Only in this signal does the desktop allow it.
    target.gtk_app().connect_activate({
        let window = window.downgrade();
        move |_| {
            if let Some(window) = window.upgrade() {
                window.present();
            }
        }
    });
    let icon = include_bytes!("../icons/linux/128.png");
    window.set_icon(gtk::gdk_pixbuf::Pixbuf::from_read(&icon[..]).ok().as_ref());
    window.style_context().add_class("fud-ai");

    let tell = proxy.clone();
    window.connect_key_press_event(move |_, event| match key(event) {
        Some(said) => {
            let _ = tell.send_event(said);
            glib::Propagation::Stop
        }
        None => glib::Propagation::Proceed,
    });

    let view = view.webview();
    if let Some(settings) = WebViewExt::settings(&view) {
        settings.set_enable_media_stream(true);
    }
    let tell = proxy.clone();
    view.connect_web_process_terminated(move |_, _| {
        let _ = tell.send_event(Said::Crashed);
    });
    follow_system_look(proxy.clone());
}

/// The keys that a menu bar has on a Mac.
fn key(event: &gdk::EventKey) -> Option<Said> {
    use gdk::keys::constants as keys;
    let held = event.state() & gtk::accelerator_get_default_mod_mask();
    let (key, control) = (event.keyval().to_lower(), gdk::ModifierType::CONTROL_MASK);
    if key == keys::F5 && held.is_empty() {
        return Some(Said::Menu("reload".into()));
    }
    // A plus needs Shift on many keyboards.
    if held != control && held != control | gdk::ModifierType::SHIFT_MASK {
        return None;
    }
    let item = match key {
        keys::plus | keys::equal | keys::KP_Add => "bigger",
        keys::minus | keys::KP_Subtract => "smaller",
        keys::_0 | keys::KP_0 => "actual",
        keys::r => "reload",
        keys::q | keys::w => return Some(Said::Quit),
        _ => return None,
    };
    Some(Said::Menu(item.into()))
}

/// GTK 3 doesn't know the desktop's switch between light and dark, so it is told. The page then
/// sees it too, for the look “System”.
fn follow_system_look(proxy: EventLoopProxy<Said>) {
    const SPACE: &str = "org.freedesktop.appearance";
    const KEY: &str = "color-scheme";
    let take = move |value: &Variant| {
        // Older desktops pack the answer twice.
        let mut value = value.clone();
        while value.type_() == glib::VariantTy::VARIANT {
            value = value.child_value(0);
        }
        // 1 is dark, 2 is light, and 0 is no wish.
        if let (Some(wish @ 1..=2), Some(settings)) = (value.get::<u32>(), gtk::Settings::default())
        {
            settings.set_gtk_application_prefer_dark_theme(wish == 1);
            let _ = proxy.send_event(Said::SystemLook);
        }
    };
    glib::spawn_future_local(async move {
        let portal = gio::DBusProxy::for_bus_future(
            gio::BusType::Session,
            gio::DBusProxyFlags::DO_NOT_LOAD_PROPERTIES,
            None,
            "org.freedesktop.portal.Desktop",
            "/org/freedesktop/portal/desktop",
            "org.freedesktop.portal.Settings",
        );
        let Ok(portal) = portal.await else { return };
        let asked = (SPACE, KEY).to_variant();
        let answer = portal.call_future("Read", Some(&asked), gio::DBusCallFlags::NONE, 5000);
        if let Ok(answer) = answer.await
            && answer.n_children() == 1
        {
            take(&answer.child_value(0));
        }
        portal.connect_local("g-signal", false, move |values| {
            let (name, said) = (values[2].get::<String>(), values[3].get::<Variant>());
            if let (Ok("SettingChanged"), Ok(said)) = (name.as_deref(), said)
                && let Some((SPACE, KEY, value)) = said
                    .get::<(String, String, Variant)>()
                    .as_ref()
                    .map(|(space, key, value)| (space.as_str(), key.as_str(), value))
            {
                take(value);
            }
            None
        });
        // Listens until the app ends.
        std::mem::forget(portal);
    });
}

/// Ends the app properly when the person logs out or a program asks it to end.
pub async fn until_told_to_end(proxy: EventLoopProxy<Said>) {
    use tokio::signal::unix::{SignalKind, signal};
    let on = |kind| signal(kind);
    let (Ok(mut end), Ok(mut stop), Ok(mut gone)) = (
        on(SignalKind::terminate()),
        on(SignalKind::interrupt()),
        on(SignalKind::hangup()),
    ) else {
        return;
    };
    tokio::select! {
        _ = end.recv() => {}
        _ = stop.recv() => {}
        _ = gone.recv() => {}
    }
    let _ = proxy.send_event(Said::Quit);
}

/// The page's colour where GTK draws the title bar, which it does on most Wayland desktops.
/// Elsewhere the desktop draws it, and some of them take the hint for light or dark.
pub fn paint_title_bar(window: &Window, look: Look) {
    thread_local!(static STYLE: gtk::CssProvider = gtk::CssProvider::new());
    let window = window.gtk_window();
    let (red, green, blue) = look.background;
    let text = if look.is_light { "black" } else { "white" };
    let style = format!(
        "window.fud-ai .titlebar {{ background: rgb({red}, {green}, {blue}); color: {text}; border: none; box-shadow: none; text-shadow: none; }}
         window.fud-ai .titlebar button {{ background: none; color: {text}; border: none; box-shadow: none; text-shadow: none; -gtk-icon-shadow: none; }}
         window.fud-ai .titlebar button:hover {{ background: alpha({text}, 0.15); }}"
    );
    STYLE.with(|provider| {
        let _ = provider.load_from_data(style.as_bytes());
        if let Some(screen) = gdk::Screen::default() {
            let place = gtk::STYLE_PROVIDER_PRIORITY_APPLICATION;
            gtk::StyleContext::add_provider_for_screen(&screen, provider, place);
        }
    });
    if let Some(window) = window.window()
        && window.display().backend().is_x11()
    {
        let variant: &[u8] = if look.is_light { b"light" } else { b"dark" };
        gdk::property_change(
            &window,
            &gdk::Atom::intern("_GTK_THEME_VARIANT"),
            &gdk::Atom::intern("UTF8_STRING"),
            8,
            gdk::PropMode::Replace,
            gdk::ChangeData::UChars(variant),
        );
    }
}

/// Right away, because the event loop is over already.
pub fn hide(window: &Window) {
    let window = window.gtk_window();
    window.hide();
    window.display().flush();
}

fn message(title: &str, text: &str, button: &Option<Button>) -> gtk::MessageDialog {
    let window = gio::Application::default()
        .and_downcast::<gtk::Application>()
        .and_then(|app| app.active_window());
    let dialog = gtk::MessageDialog::new(
        window.as_ref(),
        gtk::DialogFlags::DESTROY_WITH_PARENT,
        gtk::MessageType::Info,
        gtk::ButtonsType::None,
        title,
    );
    dialog.set_title("Fud AI");
    dialog.set_secondary_text(Some(text).filter(|text| !text.is_empty()));
    if let Some(button) = button {
        dialog.add_button(&t!("Not Now"), gtk::ResponseType::Cancel);
        dialog.add_button(&button.label, gtk::ResponseType::Accept);
    } else {
        dialog.add_button(&t!("OK"), gtk::ResponseType::Cancel);
    }
    dialog
}

fn answer(response: gtk::ResponseType, button: &Option<Button>) {
    if let Some(button) = button
        && response == gtk::ResponseType::Accept
    {
        open_outside(button.url);
    }
}

/// A message next to the window. The app goes on.
pub fn tell(title: &str, text: &str, button: Option<Button>) {
    let dialog = message(title, text, &button);
    dialog.connect_response(move |dialog, response| {
        answer(response, &button);
        dialog.close();
    });
    dialog.show_all();
}

/// A message of its own. Waits for the answer.
pub fn ask(title: &str, text: &str, button: Option<Button>) {
    eprintln!("{title}\n{text}");
    let dialog = message(title, text, &button);
    answer(dialog.run(), &button);
}

/// Without the desktop's list of folders, the web view would save where the app was started.
pub fn into_downloads(path: &mut PathBuf) {
    let folder = glib::user_special_dir(glib::UserDirectory::Downloads)
        .unwrap_or_else(|| glib::home_dir().join("Downloads"));
    let _ = std::fs::create_dir_all(&folder);
    if let Some(name) = path.file_name() {
        *path = folder.join(name);
    }
}

/// Shows a file in the file manager, or its folder when the file manager can't do that.
pub fn show_file(path: &Path) {
    let folder = path.parent().unwrap_or(path).to_owned();
    let file = gio::File::for_path(path).uri().to_string();
    glib::spawn_future_local(async move {
        let shown = async {
            let bus = gio::bus_get_future(gio::BusType::Session).await?;
            bus.call_future(
                Some("org.freedesktop.FileManager1"),
                "/org/freedesktop/FileManager1",
                "org.freedesktop.FileManager1",
                "ShowItems",
                Some(&(vec![file], "").to_variant()),
                None,
                gio::DBusCallFlags::NONE,
                5000,
            )
            .await
        };
        if shown.await.is_err() {
            let _ = open::that_detached(folder);
        }
    });
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ai_apps_are_told_the_file_that_stays() {
        let at = |path: &str| Some(PathBuf::from(path));
        let mounted = Path::new("/tmp/.mount_Fud-AIx1/usr/bin/fud-ai-desktop");
        let file = at("/home/sam/Fud-AI-linux-x64.AppImage");
        assert_eq!(
            image(mounted, at("/tmp/.mount_Fud-AIx1"), file.clone()),
            file
        );
        // Installed, and started from another app that is an AppImage.
        let installed = Path::new("/usr/bin/fud-ai-desktop");
        assert_eq!(
            image(installed, at("/tmp/.mount_Editor"), file.clone()),
            None
        );
        assert_eq!(image(installed, at(""), file.clone()), None);
        assert_eq!(image(installed, None, file), None);
    }
}
