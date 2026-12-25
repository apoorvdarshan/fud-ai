//! The window: opening it, drawing only when something changed, and leaving it as it was.
use std::{
    cell::Cell,
    io::{IsTerminal, Write, stdout},
    sync::{
        Arc, Once,
        atomic::{AtomicBool, Ordering},
    },
    time::{Duration, Instant},
};

use crossterm::{
    cursor::Show,
    event::{
        DisableBracketedPaste, DisableMouseCapture, EnableBracketedPaste, EnableMouseCapture,
        Event, EventStream, MouseEventKind,
    },
    execute,
    terminal::{
        EnterAlternateScreen, LeaveAlternateScreen, SetTitle, disable_raw_mode, enable_raw_mode,
    },
};
use fud_types::{Assistant, Diary, t};
use futures::StreamExt;
use ratatui::{Terminal, backend::CrosstermBackend};
use tokio::sync::{broadcast::error::RecvError, mpsc};

use crate::{
    app::App,
    theme::{Depth, reduce},
};

static OPEN: AtomicBool = AtomicBool::new(false);

thread_local! {
    /// Set while this thread draws or handles a key. A crash there ends the app; one in a background task doesn't.
    static IN_APP: Cell<bool> = const { Cell::new(false) };
}

fn restore() {
    if OPEN.swap(false, Ordering::SeqCst) {
        let _ = execute!(
            stdout(),
            DisableMouseCapture,
            DisableBracketedPaste,
            LeaveAlternateScreen,
            Show
        );
        let _ = disable_raw_mode();
        let _ = stdout().flush();
    }
}

struct Window;

impl Window {
    fn open() -> anyhow::Result<Self> {
        static HOOK: Once = Once::new();
        HOOK.call_once(|| {
            let before = std::panic::take_hook();
            std::panic::set_hook(Box::new(move |info| {
                if !OPEN.load(Ordering::SeqCst) {
                    return before(info);
                }
                if IN_APP.with(Cell::get) {
                    restore();
                    before(info);
                }
            }));
        });
        enable_raw_mode()?;
        OPEN.store(true, Ordering::SeqCst);
        let window = Self;
        execute!(
            stdout(),
            EnterAlternateScreen,
            EnableMouseCapture,
            EnableBracketedPaste,
            SetTitle("Fud AI")
        )?;
        Ok(window)
    }
}

impl Drop for Window {
    fn drop(&mut self) {
        restore();
    }
}

fn inside<T>(work: impl FnOnce() -> T) -> T {
    IN_APP.with(|flag| flag.set(true));
    let value = work();
    IN_APP.with(|flag| flag.set(false));
    value
}

/// Asked before any key is read, since the answer comes in like keys.
fn is_light(depth: Depth) -> bool {
    if depth == Depth::None {
        return false;
    }
    if std::env::var_os("FUD_AI_NO_QUERY").is_some() {
        // Some terminals say it here: "text;background".
        let colors = std::env::var("COLORFGBG").unwrap_or_default();
        return matches!(colors.rsplit(';').next(), Some("7" | "15"));
    }
    let mut options = terminal_colorsaurus::QueryOptions::default();
    options.timeout = Duration::from_millis(300);
    matches!(
        terminal_colorsaurus::theme_mode(options),
        Ok(terminal_colorsaurus::ThemeMode::Light)
    )
}

/// Terminals known to show pictures are asked how; the others get half blocks at once.
fn pictures() -> ratatui_image::picker::Picker {
    use ratatui_image::picker::Picker;
    let var = |name: &str| std::env::var(name).unwrap_or_default().to_lowercase();
    let names = [var("TERM_PROGRAM"), var("TERM"), var("LC_TERMINAL")];
    let known = [
        "kitty", "ghostty", "iterm", "wezterm", "vscode", "foot", "konsole", "mintty", "rio",
        "warp",
    ];
    let can = names
        .iter()
        .any(|name| known.iter().any(|one| name.contains(one)))
        || std::env::var_os("KITTY_WINDOW_ID").is_some()
        || std::env::var_os("WT_SESSION").is_some();
    // tmux only passes pictures on when it is set up for it.
    if !can || std::env::var_os("TMUX").is_some() || std::env::var_os("FUD_AI_NO_QUERY").is_some() {
        return Picker::halfblocks();
    }
    Picker::from_query_stdio().unwrap_or_else(|_| Picker::halfblocks())
}

#[cfg(unix)]
async fn asked_to_stop() {
    use tokio::signal::unix::{SignalKind, signal};
    let (Ok(mut end), Ok(mut hang)) = (
        signal(SignalKind::terminate()),
        signal(SignalKind::hangup()),
    ) else {
        return std::future::pending().await;
    };
    tokio::select! { _ = end.recv() => {}, _ = hang.recv() => {} }
}

#[cfg(not(unix))]
async fn asked_to_stop() {
    std::future::pending::<()>().await;
}

/// In a task of its own: a stream asked twice can miss its wake-up.
async fn listen(heard: mpsc::UnboundedSender<Event>) {
    let mut stream = EventStream::new();
    while let Some(Ok(event)) = stream.next().await {
        // The mouse passing by changes nothing, so nothing is drawn for it.
        let idle = matches!(event, Event::Mouse(mouse) if matches!(mouse.kind, MouseEventKind::Moved | MouseEventKind::Drag(_) | MouseEventKind::Up(_)));
        if !idle && heard.send(event).is_err() {
            break;
        }
    }
}

/// Shows the app until the person quits. The terminal is as before afterwards, whatever happens.
pub async fn run(diary: Arc<dyn Diary>, ai: Arc<dyn Assistant>) -> anyhow::Result<()> {
    if !stdout().is_terminal() || !std::io::stdin().is_terminal() {
        anyhow::bail!(t!("This needs a terminal window."));
    }
    let depth = Depth::detect();
    let window = Window::open()?;
    let (tx, mut messages) = mpsc::unbounded_channel();
    let mut changes = diary.changes();
    let mut app = App::new(diary, ai, tx, depth);
    app.terminal_is_light = is_light(depth);
    let mut terminal = Terminal::new(CrosstermBackend::new(stdout()))?;
    let (heard, mut events) = mpsc::unbounded_channel();
    let mut heard = Some(heard);
    let mut ears = None;
    let mut stop = Box::pin(asked_to_stop());
    let started = Instant::now();
    let mut following = true;
    while !app.quit {
        app.tick = (started.elapsed().as_millis() / 100) as u64;
        let fake_crash = cfg!(debug_assertions)
            && std::env::var_os("FUD_AI_TEST_CRASH").is_some()
            && app.tick > 5;
        inside(|| {
            assert!(!fake_crash, "a crash on purpose, for the tests");
            terminal
                .draw(|frame| {
                    let area = frame.area();
                    let buffer = app.render(area);
                    *frame.buffer_mut() = buffer;
                    app.pictures.draw(frame);
                    reduce(frame.buffer_mut(), depth);
                    if let Some(place) = app.cursor {
                        frame.set_cursor_position(place);
                    }
                })
                .map(|_| ())
        })?;
        // Once there is something to see, and before keys are read, since the answer comes in like keys.
        if (app.missing == 0 || started.elapsed() > Duration::from_millis(150))
            && let Some(heard) = heard.take()
        {
            app.pictures.picker = Some(pictures());
            ears = Some(tokio::spawn(listen(heard)));
        }
        let mut wait = Duration::from_secs(30);
        if heard.is_some() {
            wait = Duration::from_millis(40);
        }
        if let Some(toast) = &app.toast {
            wait = wait.min(toast.until.saturating_duration_since(Instant::now()));
        }
        if app.live {
            wait = wait.min(Duration::from_millis(1000));
        }
        if (app.waiting > 0 || app.spins) && app.anim.on {
            wait = wait.min(Duration::from_millis(100));
        }
        if app.anim.moving {
            wait = wait.min(Duration::from_millis(33));
        }
        if fake_crash_is_due(started) {
            wait = wait.min(Duration::from_millis(200));
        }
        tokio::select! {
            event = events.recv() => match event {
                Some(event) => inside(|| app.event(event)),
                // The window is gone.
                None => break,
            },
            Some(message) = messages.recv() => inside(|| message(&mut app)),
            change = changes.recv(), if following => match change {
                Err(RecvError::Closed) => following = false,
                _ => app.refresh(),
            },
            () = &mut stop => break,
            () = tokio::time::sleep(wait) => {}
        }
        // Everything that is there already goes into one picture.
        while let Ok(message) = messages.try_recv() {
            inside(|| message(&mut app));
        }
        while let Ok(event) = events.try_recv() {
            inside(|| app.event(event));
        }
        if app
            .toast
            .as_ref()
            .is_some_and(|toast| toast.until <= Instant::now())
        {
            app.toast = None;
        }
    }
    if let Some(ears) = ears {
        ears.abort();
        let _ = ears.await;
    }
    drop(terminal);
    drop(window);
    Ok(())
}

fn fake_crash_is_due(started: Instant) -> bool {
    cfg!(debug_assertions)
        && std::env::var_os("FUD_AI_TEST_CRASH").is_some()
        && started.elapsed() < Duration::from_secs(5)
}
