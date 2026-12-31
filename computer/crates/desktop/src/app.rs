//! The window, the web view in it, and what happens to them.
use std::{cell::RefCell, collections::HashMap, path::PathBuf, rc::Rc};

use anyhow::Context;
use fud_types::{Value, config_folder, json, t};
#[cfg(target_os = "macos")]
use tao::platform::macos::WindowBuilderExtMacOS;
#[cfg(target_os = "linux")]
use tao::platform::unix::EventLoopBuilderExtUnix;
#[cfg(windows)]
use tao::platform::windows::{IconExtWindows, WindowBuilderExtWindows};
use tao::{
    dpi::LogicalSize,
    event::{Event, StartCause, WindowEvent},
    event_loop::{ControlFlow, EventLoopBuilder, EventLoopProxy, EventLoopWindowTarget},
    platform::run_return::EventLoopExtRunReturn,
    window::{Window, WindowBuilder},
};
use wry::{
    NewWindowResponse, PageLoadEvent, PermissionKind, PermissionResponse, WebContext, WebView,
    WebViewBuilder,
};

#[cfg(target_os = "macos")]
use crate::renew::{Installed, Renewal, Step};
use crate::{
    check::Check,
    links::{free_path, is_own, open_outside},
    look::Look,
    place::{Place, SMALLEST, Screen},
    server::Server,
    system::{self, Button},
    update::{self, Newer},
};

/// What the other parts tell the window.
pub enum Said {
    Page(String),
    Loaded,
    /// The web view's own process ended. Windows doesn't tell.
    #[cfg_attr(windows, allow(dead_code))]
    Crashed,
    Newer(Newer),
    Looked(anyhow::Result<Option<Newer>>),
    NotSaved(String),
    /// The person wants the newer version now.
    #[cfg(target_os = "macos")]
    Update,
    #[cfg(target_os = "macos")]
    UpdateStep(Step),
    #[cfg(target_os = "macos")]
    UpdateEnded,
    #[cfg_attr(windows, allow(dead_code))]
    Menu(String),
    /// The system's own look changed, and with it what it gave the title bar.
    #[cfg(target_os = "linux")]
    SystemLook,
    #[cfg(target_os = "linux")]
    Quit,
}

struct App {
    // Goes in this order: the web view before the window it is in.
    view: WebView,
    window: Window,
    _context: WebContext,
    #[cfg(target_os = "macos")]
    _menu: muda::Menu,
    server: Option<Server>,
    proxy: EventLoopProxy<Said>,
    place: Place,
    newer: Option<Newer>,
    #[cfg(target_os = "macos")]
    renewal: Option<(Renewal, Step)>,
    #[cfg(target_os = "macos")]
    installed: Option<Installed>,
    check: Option<Rc<Check>>,
}

/// Runs until the window is closed, and gives the exit code.
pub fn run(check: Option<Check>) -> i32 {
    #[cfg(windows)]
    if check.is_none() && system::is_open_already() {
        return 0;
    }
    #[cfg(windows)]
    if wry::webview_version().is_err() {
        let text = t!(
            "Fud AI needs Microsoft Edge WebView2 to show its window, and it isn't on this computer. It is free. Install it, then open Fud AI again."
        );
        match &check {
            Some(check) => check.failed(&text),
            None => system::ask(&text, "", Some(Button::webview2())),
        }
        return 1;
    }

    #[cfg(target_os = "linux")]
    if !system::has_screen() {
        let text = t!("Fud AI couldn't open a window, because there is no screen here.");
        eprintln!("{text}");
        if let Some(check) = &check {
            check.failed(&text);
        }
        return 1;
    }

    let check = check.map(Rc::new);
    #[allow(unused_mut)]
    let mut builder = EventLoopBuilder::<Said>::with_user_event();
    // With its name, a second start only tells the first one, which then also gets `Init` again.
    #[cfg(target_os = "linux")]
    if check.is_none() && !system::own_home() {
        builder.with_app_id(system::ID);
    }
    #[allow(unused_mut)]
    let mut events = builder.build();
    #[cfg(target_os = "linux")]
    system::name_windows();
    #[cfg(target_os = "macos")]
    if check.is_some() || cfg!(feature = "rehearsal") {
        use tao::platform::macos::EventLoopExtMacOS;
        events.set_activate_ignoring_other_apps(false);
    }
    let proxy = events.create_proxy();
    let mut app = None;
    let mut problem = None;
    let code = events.run_return(|event, target, flow| match event {
        Event::NewEvents(StartCause::Init) if app.is_none() => {
            *flow = ControlFlow::Wait;
            match App::open(target, proxy.clone(), check.clone()) {
                Ok(opened) => app = Some(opened),
                Err(error) => {
                    problem = Some(format!("{error:#}"));
                    *flow = ControlFlow::ExitWithCode(1);
                }
            }
        }
        event => {
            if let Some(app) = &mut app {
                app.on(event, flow);
            }
        }
    });
    // Only now, because a question inside the event loop would block it.
    if let Some(problem) = problem {
        match &check {
            Some(check) => check.failed(&problem),
            None => system::ask(&t!("Fud AI couldn't open"), &problem, None),
        }
    }
    #[cfg(target_os = "macos")]
    if let Some(installed) = app.and_then(|mut app: App| app.installed.take()) {
        installed.open();
    }
    code
}

impl App {
    fn open(
        target: &EventLoopWindowTarget<Said>,
        proxy: EventLoopProxy<Said>,
        check: Option<Rc<Check>>,
    ) -> anyhow::Result<Self> {
        let server = Server::start()?;
        let place = if check.is_some() {
            Place::default()
        } else {
            let main = target.primary_monitor();
            let screens: Vec<Screen> = main
                .iter()
                .chain(&target.available_monitors().collect::<Vec<_>>())
                .map(Screen::of)
                .collect();
            Place::read().on(&screens)
        };
        let window =
            window(&place, check.is_none(), target).context(t!("The window couldn't be opened"))?;
        let mut context = WebContext::new(system::web_folder());
        let view = web_view(
            &window,
            &mut context,
            &server,
            &place,
            proxy.clone(),
            check.is_some(),
        )
        .context(t!("The page couldn't be shown"))?;
        // On Windows the zoom belongs to the web view, which has its own keys for it.
        #[cfg(not(windows))]
        view.zoom(place.zoom)?;
        #[cfg(target_os = "linux")]
        {
            system::prepare(target, &window, &view, &proxy);
            view.load_url(&server.running.link)?;
            server
                .runtime
                .spawn(system::until_told_to_end(proxy.clone()));
        }

        let teller = proxy.clone();
        server.runtime.spawn(update::watch(move |newer| {
            let _ = teller.send_event(Said::Newer(newer));
        }));
        if check.is_none() {
            let models = fud_assistant::keep_models_fresh(config_folder());
            server.runtime.spawn(models);
        }
        let app = Self {
            view,
            window,
            _context: context,
            #[cfg(target_os = "macos")]
            _menu: system::menu(proxy.clone())?,
            server: Some(server),
            proxy,
            place,
            newer: None,
            #[cfg(target_os = "macos")]
            renewal: None,
            #[cfg(target_os = "macos")]
            installed: None,
            check,
        };
        app.paint();
        Ok(app)
    }

    fn on(&mut self, event: Event<'_, Said>, flow: &mut ControlFlow) {
        match event {
            Event::UserEvent(said) => self.hear(said, flow),
            Event::WindowEvent { event, .. } => match event {
                WindowEvent::CloseRequested => *flow = ControlFlow::Exit,
                WindowEvent::Resized(size) => self.place.follow(&self.window, Some(size)),
                WindowEvent::Moved(_) => self.place.follow(&self.window, None),
                _ => {}
            },
            // A click in the Dock.
            Event::Reopen { .. } => self.show(),
            Event::LoopDestroyed => self.close(),
            _ => {}
        }
    }

    fn hear(&mut self, said: Said, flow: &mut ControlFlow) {
        match said {
            Said::Page(message) => {
                let message: Value = serde_json::from_str(&message).unwrap_or_default();
                if let Some(look) = Look::from_page(&message["look"])
                    && look != self.place.look
                {
                    self.place.look = look;
                    self.paint();
                }
                #[cfg(target_os = "macos")]
                match message["update"].as_str() {
                    Some("start") => self.update(),
                    Some("stop")
                        if matches!(self.renewal, Some((_, Step::Download(_)))) =>
                    {
                        self.end_update(flow)
                    }
                    _ => {}
                }
                #[cfg(feature = "rehearsal")]
                if let Some(word) = message["rehearsal"].as_str() {
                    println!("{word}");
                }
                if let Some(check) = &self.check {
                    if let Some(page) = message["page"].as_str() {
                        check.hears(page);
                    }
                    if let Some(page) = message["drawn"].as_str() {
                        check.passed(page);
                        *flow = ControlFlow::Exit;
                    }
                }
            }
            Said::Loaded => {
                self.tell_page();
                #[cfg(feature = "rehearsal")]
                if let Ok(script) = std::env::var("FUD_AI_REHEARSAL_SCRIPT") {
                    let _ = self.view.evaluate_script(&script);
                }
            }
            Said::Crashed => self.reload(),
            Said::Newer(newer) => {
                self.newer = Some(newer);
                self.tell_page();
            }
            #[cfg(target_os = "macos")]
            Said::Update => self.update(),
            #[cfg(target_os = "macos")]
            Said::UpdateStep(step) => {
                if let Some((_, at)) = &mut self.renewal {
                    *at = step;
                    self.tell_page();
                }
            }
            #[cfg(target_os = "macos")]
            Said::UpdateEnded => self.end_update(flow),
            Said::Looked(answer) => self.say_newest(answer),
            Said::NotSaved(name) => self.say(
                &t!("{name} couldn't be saved"),
                &t!(
                    "Fud AI saves in your Downloads folder. Check that there is room, and that Fud AI may use that folder."
                ),
                None,
            ),
            Said::Menu(item) => self.choose(&item),
            #[cfg(target_os = "linux")]
            Said::SystemLook => self.paint(),
            #[cfg(target_os = "linux")]
            Said::Quit => *flow = ControlFlow::Exit,
        }
    }

    fn choose(&mut self, item: &str) {
        let zoom = self.place.zoom;
        match item {
            "updates" => self.look_for_newest(),
            "reload" => self.reload(),
            "bigger" => self.zoom(zoom * 1.1),
            "smaller" => self.zoom(zoom / 1.1),
            "actual" => self.zoom(1.0),
            "website" => open_outside("https://www.fud-ai.app"),
            "report" => open_outside("https://github.com/apoorvdarshan/fud-ai/issues"),
            _ => {}
        }
    }

    fn reload(&self) {
        let _ = self.view.reload();
    }

    fn zoom(&mut self, zoom: f64) {
        // Back to exactly 1 after as many steps up as down.
        self.place.zoom = (zoom.clamp(0.5, 3.0) * 100.0).round() / 100.0;
        let _ = self.view.zoom(self.place.zoom);
    }

    /// The title bar and what is behind the page.
    fn paint(&self) {
        let look = self.place.look;
        self.window.set_background_color(Some(look.rgba()));
        let _ = self.view.set_background_color(look.rgba());
        #[cfg(windows)]
        {
            self.window.set_theme(look.theme());
            system::paint_title_bar(&self.window, look.background);
        }
        #[cfg(target_os = "linux")]
        system::paint_title_bar(&self.window, look);
    }

    fn show(&self) {
        self.window.set_minimized(false);
        self.window.set_focus();
    }

    /// Also after a reload, which forgets it.
    fn tell_page(&self) {
        if let Some(newer) = &self.newer {
            #[allow(unused_mut)]
            let mut update = json!({
                "version": newer.version,
                "url": update::DOWNLOAD,
                "installs": newer.app.is_some(),
            });
            #[cfg(target_os = "macos")]
            {
                update["step"] = match &self.renewal {
                    Some((_, Step::Download(percent))) => json!({ "percent": percent }),
                    Some((_, Step::Check)) => json!({}),
                    None => Value::Null,
                };
            }
            let _ = self.view.evaluate_script(&format!(
                "window.fudDesktop.update = {update}; window.dispatchEvent(new Event('fud-desktop-update'));"
            ));
        }
    }

    #[cfg(target_os = "macos")]
    fn update(&mut self) {
        let (None, Some(server)) = (&self.renewal, &self.server) else {
            return;
        };
        let Some(Newer {
            version,
            app: Some(app),
        }) = self.newer.clone()
        else {
            return;
        };
        let (steps, end) = (self.proxy.clone(), self.proxy.clone());
        let renewal = Renewal::start(
            &server.runtime,
            app,
            version,
            move |step| {
                let _ = steps.send_event(Said::UpdateStep(step));
            },
            move || {
                let _ = end.send_event(Said::UpdateEnded);
            },
        );
        self.renewal = Some((renewal, Step::Download(0)));
        self.tell_page();
    }

    /// Stops the download, or takes what came out of the update.
    #[cfg(target_os = "macos")]
    fn end_update(&mut self, flow: &mut ControlFlow) {
        // The one that says it ended can come after the person stopped it.
        let (Some((renewal, _)), Some(server)) = (self.renewal.take(), &self.server) else {
            return;
        };
        match renewal.end(&server.runtime) {
            Ok(Some(installed)) => {
                self.installed = Some(installed);
                *flow = ControlFlow::Exit;
            }
            Ok(None) => self.tell_page(),
            Err(failure) => {
                failure.log();
                self.tell_page();
                let page = t!("You can also get it from the download page.");
                self.say(
                    &t!("Fud AI couldn't update itself"),
                    &format!("{} {page}", failure.text),
                    Some(download_page()),
                );
            }
        }
    }

    fn look_for_newest(&self) {
        #[cfg(target_os = "macos")]
        if self.renewal.is_some() {
            return self.show();
        }
        if let Some(server) = &self.server {
            let proxy = self.proxy.clone();
            server.runtime.spawn(async move {
                let _ = proxy.send_event(Said::Looked(update::look().await));
            });
        }
    }

    fn say_newest(&mut self, answer: anyhow::Result<Option<Newer>>) {
        let version = update::VERSION;
        match answer {
            Ok(Some(newer)) => {
                let title = t!("Fud AI {} is out", newer.version);
                let text = t!("You have {version}. Your diary stays as it is when you update.");
                let is_replaceable = newer.app.is_some();
                #[cfg(target_os = "macos")]
                if is_replaceable {
                    self.offer_update(&title, &text);
                }
                if !is_replaceable {
                    self.say(&title, &text, Some(download_page()));
                }
                self.newer = Some(newer);
                self.tell_page();
            }
            Ok(None) => self.say(
                &t!("You have the newest version"),
                &t!("Fud AI {version}"),
                None,
            ),
            Err(_) => self.say(
                &t!("Couldn't look for a newer version"),
                &t!("Check your internet connection and try again."),
                None,
            ),
        }
    }

    #[cfg(target_os = "macos")]
    fn offer_update(&self, title: &str, text: &str) {
        self.window.set_minimized(false);
        system::offer_update(title, text, self.proxy.clone());
    }

    fn say(&self, title: &str, text: &str, button: Option<Button>) {
        self.window.set_minimized(false);
        system::tell(title, text, button);
    }

    fn close(&mut self) {
        // Out of sight first, so nobody sees the page lose its server.
        #[cfg(not(target_os = "linux"))]
        self.window.set_visible(false);
        #[cfg(target_os = "linux")]
        system::hide(&self.window);
        if self.check.is_none() {
            self.place.save();
        }
        if let Some(server) = self.server.take() {
            // Quitting stops a download. What is past that is short, and is in place then.
            #[cfg(target_os = "macos")]
            if let Some((renewal, _)) = self.renewal.take() {
                let _ = renewal.end(&server.runtime);
            }
            server.stop();
        }
    }
}

fn download_page() -> Button {
    Button {
        label: t!("Open Download Page"),
        url: update::DOWNLOAD,
    }
}

fn window(
    place: &Place,
    is_focused: bool,
    target: &EventLoopWindowTarget<Said>,
) -> Result<Window, tao::error::OsError> {
    let mut builder = WindowBuilder::new()
        .with_title("Fud AI")
        .with_inner_size(LogicalSize::new(place.size.0, place.size.1))
        .with_min_inner_size(LogicalSize::new(SMALLEST.0, SMALLEST.1))
        .with_maximized(place.is_maximized)
        .with_background_color(place.look.rgba())
        .with_focused(is_focused);
    #[cfg(target_os = "macos")]
    {
        // The title bar is see-through, so it has the window's colour.
        builder = builder
            .with_titlebar_transparent(true)
            .with_title_hidden(true)
            .with_automatic_window_tabbing(false);
        if let Some((x, y)) = place.at {
            builder = builder.with_position(tao::dpi::LogicalPosition::new(x, y));
        }
    }
    #[cfg(windows)]
    {
        use tao::{
            dpi::{PhysicalPosition, PhysicalSize},
            window::Icon,
        };
        builder = builder
            .with_theme(place.look.theme())
            .with_window_classname(system::WINDOW_CLASS)
            .with_window_icon(Icon::from_resource(1, None).ok())
            .with_taskbar_icon(Icon::from_resource(1, Some(PhysicalSize::new(256, 256))).ok());
        if let Some((x, y)) = place.at {
            builder = builder.with_position(PhysicalPosition::new(x, y));
        }
    }
    #[cfg(target_os = "linux")]
    if let Some((x, y)) = place.at {
        builder = builder.with_position(tao::dpi::LogicalPosition::new(x, y));
    }
    builder.build(target)
}

fn web_view(
    window: &Window,
    context: &mut WebContext,
    server: &Server,
    place: &Place,
    proxy: EventLoopProxy<Said>,
    is_check: bool,
) -> wry::Result<WebView> {
    let home = server.running.address();
    #[cfg(not(target_os = "linux"))]
    let program = std::env::current_exe().unwrap_or_default();
    #[cfg(target_os = "linux")]
    let program = system::program();
    let desktop = json!({
        "system": std::env::consts::OS,
        "version": update::VERSION,
        "program": program.to_string_lossy(),
    });
    let script = format!("({})({desktop}, {is_check});", include_str!("page.js"));
    let tell = move |said| {
        let _ = proxy.send_event(said);
    };

    let builder = WebViewBuilder::new_with_web_context(context);
    // On Linux the page may only load once the microphone is switched on, in `system::prepare`.
    #[cfg(not(target_os = "linux"))]
    let builder = builder.with_url(&server.running.link);
    let builder = builder
        .with_initialization_script(script)
        .with_background_color(place.look.rgba())
        .with_focused(!is_check)
        .with_incognito(is_check)
        .with_devtools(cfg!(debug_assertions))
        .with_general_autofill_enabled(false)
        .with_hotkeys_zoom(true)
        .with_ipc_handler({
            let (home, tell) = (home.clone(), tell.clone());
            move |request| {
                if is_own(&request.uri().to_string(), &home) {
                    tell(Said::Page(request.into_body()));
                }
            }
        })
        .with_on_page_load_handler({
            let tell = tell.clone();
            move |event, _| {
                if matches!(event, PageLoadEvent::Finished) {
                    tell(Said::Loaded);
                }
            }
        })
        .with_navigation_handler({
            let home = home.clone();
            move |url| {
                let stays = is_own(&url, &home);
                #[cfg(target_os = "linux")]
                let stays = stays || crate::links::is_own_file(&url, &home);
                if !stays {
                    open_outside(&url);
                }
                stays
            }
        })
        .with_new_window_req_handler(move |url, _| {
            if !is_own(&url, &home) {
                open_outside(&url);
            }
            NewWindowResponse::Deny
        })
        // Only the app's own page is ever shown. The system still asks the person.
        .with_permission_handler(|kind| match kind {
            PermissionKind::Camera
            | PermissionKind::Microphone
            | PermissionKind::AutomaticDownloads => PermissionResponse::Allow,
            _ => PermissionResponse::Default,
        });
    #[cfg(target_os = "macos")]
    let builder = {
        use wry::WebViewBuilderExtDarwin;
        let tell = tell.clone();
        builder
            .with_allow_link_preview(false)
            .with_on_web_content_process_terminate_handler(move || tell(Said::Crashed))
    };
    let builder = with_downloads(builder, tell);
    #[cfg(not(target_os = "linux"))]
    return builder.build(window);
    // The other way only works on X11.
    #[cfg(target_os = "linux")]
    {
        use tao::platform::unix::WindowExtUnix;
        use wry::WebViewBuilderExtUnix;
        let window = window
            .default_vbox()
            .ok_or(wry::Error::UnsupportedWindowHandle)?;
        builder.build_gtk(window)
    }
}

/// Saves in Downloads, next to what is there, and shows the file when it is done.
fn with_downloads(
    builder: WebViewBuilder<'_>,
    tell: impl Fn(Said) + 'static,
) -> WebViewBuilder<'_> {
    let running: Rc<RefCell<HashMap<String, PathBuf>>> = Rc::default();
    builder
        .with_download_started_handler({
            let running = running.clone();
            move |url, path| {
                let mut running = running.borrow_mut();
                #[cfg(target_os = "linux")]
                system::into_downloads(path);
                *path = free_path(path, |path| {
                    path.exists() || running.values().any(|other| other == path)
                });
                running.insert(url, path.clone());
                true
            }
        })
        .with_download_completed_handler(move |url, _, is_saved| {
            let Some(path) = running.borrow_mut().remove(&url) else {
                return;
            };
            if is_saved {
                system::show_file(&path);
            } else {
                let name = path.file_name().unwrap_or_default().to_string_lossy();
                tell(Said::NotSaved(name.into()));
            }
        })
}
