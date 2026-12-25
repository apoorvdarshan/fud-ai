//! The app in a real pseudo-terminal: it opens, takes keys, follows the window's size, does nothing
//! while nothing happens, and leaves the terminal as it was, also after a crash.
#![cfg(unix)]

#[allow(dead_code)]
#[path = "../examples/support/mod.rs"]
mod support;

use std::{
    io::{Read, Write},
    sync::{
        Arc, Mutex,
        atomic::{AtomicUsize, Ordering},
    },
    time::{Duration, Instant},
};

use portable_pty::{Child, CommandBuilder, MasterPty, PtySize, native_pty_system};

/// Not a test: the others start this file again with it, inside a terminal.
#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
#[ignore = "started by the other tests"]
async fn the_app() {
    let Ok(folder) = std::env::var("FUD_AI_TEST_FOLDER") else {
        return;
    };
    let (diary, ai) = support::open(folder.as_ref(), support::Kind::Computer)
        .await
        .unwrap();
    fud_tui::run(diary, ai).await.unwrap();
}

struct Window {
    child: Box<dyn Child + Send + Sync>,
    master: Box<dyn MasterPty + Send>,
    keys: Box<dyn Write + Send>,
    screen: Arc<Mutex<vt100::Parser>>,
    raw: Arc<Mutex<Vec<u8>>>,
    bytes: Arc<AtomicUsize>,
    _folder: tempfile::TempDir,
}

fn size(cols: u16, rows: u16) -> PtySize {
    PtySize {
        rows,
        cols,
        pixel_width: 0,
        pixel_height: 0,
    }
}

impl Window {
    fn open(cols: u16, rows: u16, env: &[(&str, &str)]) -> Self {
        let folder = tempfile::tempdir().unwrap();
        let pty = native_pty_system().openpty(size(cols, rows)).unwrap();
        // The shell around it tells how the terminal was left.
        let mut command = CommandBuilder::new("/bin/sh");
        command.args(["-c", r#""$0" --exact the_app --ignored --nocapture; code=$?; stty -a; echo "left with $code"; echo the end"#]);
        command.arg(std::env::current_exe().unwrap());
        for name in [
            "NO_COLOR",
            "TERM_PROGRAM",
            "TMUX",
            "KITTY_WINDOW_ID",
            "COLORFGBG",
        ] {
            command.env_remove(name);
        }
        for (name, value) in [
            ("TERM", "xterm-256color"),
            ("COLORTERM", "truecolor"),
            ("FUD_AI_NO_QUERY", "1"),
            ("RUST_BACKTRACE", "0"),
        ]
        .iter()
        .chain(env)
        {
            command.env(name, value);
        }
        command.env("FUD_AI_HOME", folder.path());
        command.env("FUD_AI_TEST_FOLDER", folder.path());
        let child = pty.slave.spawn_command(command).unwrap();
        drop(pty.slave);
        let mut out = pty.master.try_clone_reader().unwrap();
        let keys = pty.master.take_writer().unwrap();
        let screen = Arc::new(Mutex::new(vt100::Parser::new(
            rows.try_into().unwrap(),
            cols.try_into().unwrap(),
            0,
        )));
        let (raw, bytes) = (Arc::new(Mutex::new(vec![])), Arc::new(AtomicUsize::new(0)));
        let (shown, all, count) = (screen.clone(), raw.clone(), bytes.clone());
        std::thread::spawn(move || {
            let mut part = [0; 65536];
            while let Ok(read @ 1..) = out.read(&mut part) {
                shown.lock().unwrap().process(&part[..read]);
                all.lock().unwrap().extend_from_slice(&part[..read]);
                count.fetch_add(read, Ordering::SeqCst);
            }
        });
        Self {
            child,
            master: pty.master,
            keys,
            screen,
            raw,
            bytes,
            _folder: folder,
        }
    }

    fn text(&self) -> String {
        self.screen.lock().unwrap().screen().contents()
    }

    fn until(&self, text: &str) {
        let start = Instant::now();
        while !self.text().contains(text) {
            assert!(
                start.elapsed() < Duration::from_secs(40),
                "never showed {text:?}:\n{}",
                self.text()
            );
            std::thread::sleep(Duration::from_millis(10));
        }
    }

    fn send(&mut self, keys: &str) {
        self.keys.write_all(keys.as_bytes()).unwrap();
        self.keys.flush().unwrap();
        std::thread::sleep(Duration::from_millis(150));
    }

    /// Checks that the shell has its terminal back.
    fn is_restored(&mut self) -> String {
        self.until("the end");
        self.child.wait().unwrap();
        let text = self.text();
        let raw = String::from_utf8_lossy(&self.raw.lock().unwrap()).into_owned();
        // What `stty` said, as written: a small window has scrolled some of it away.
        let state = raw.rsplit("\x1b[?1049l").next().unwrap();
        assert!(
            state.contains(" icanon") && !state.contains("-icanon") && !state.contains("-echo "),
            "raw mode stayed on:\n{state}"
        );
        for code in ["\x1b[?1049l", "\x1b[?25h", "\x1b[?1000l", "\x1b[?2004l"] {
            assert!(raw.contains(code), "{code:?} is missing");
        }
        assert!(!self.screen.lock().unwrap().screen().hide_cursor());
        text
    }
}

impl Drop for Window {
    fn drop(&mut self) {
        let _ = self.child.kill();
    }
}

#[test]
fn opens_and_quits_at_many_sizes() {
    for (cols, rows) in [(60, 20), (80, 24), (120, 36), (150, 46), (240, 70)] {
        let mut window = Window::open(cols, rows, &[]);
        window.until("What did you eat?");
        window.send("\x1b");
        window.send("2");
        window.until("Log weight");
        window.send("q");
        assert!(
            window.is_restored().contains("left with 0"),
            "{cols}x{rows}"
        );
    }
}

#[test]
fn control_c_quits_from_anywhere() {
    for keys in ["", "2 eggs", "\x0b", "/ai\r", "/goals\r"] {
        let mut window = Window::open(100, 30, &[]);
        window.until("What did you eat?");
        window.send(keys);
        window.send("\x03");
        // Ctrl+C can first clear what was typed.
        if !window.text().contains("the end") {
            window.send("\x03");
        }
        assert!(
            window.is_restored().contains("left with 0"),
            "after {keys:?}"
        );
    }
}

#[test]
#[cfg(debug_assertions)]
fn a_crash_gives_the_terminal_back() {
    let mut window = Window::open(100, 30, &[("FUD_AI_TEST_CRASH", "1")]);
    let text = window.is_restored();
    assert!(
        text.contains("a crash on purpose"),
        "the reason should be readable:\n{text}"
    );
    assert!(!text.contains("left with 0"));
}

#[test]
fn being_told_to_stop_gives_the_terminal_back() {
    let mut window = Window::open(100, 30, &[]);
    window.until("What did you eat?");
    let shell = window.child.process_id().unwrap();
    let found = std::process::Command::new("pgrep")
        .args(["-P", &shell.to_string()])
        .output()
        .unwrap();
    let app = String::from_utf8_lossy(&found.stdout).trim().to_string();
    assert!(
        std::process::Command::new("kill")
            .args(["-TERM", &app])
            .status()
            .unwrap()
            .success()
    );
    window.is_restored();
}

#[test]
fn follows_the_size_of_the_window() {
    let mut window = Window::open(150, 46, &[]);
    window.until("What did you eat?");
    for (cols, rows, text) in [
        (40, 12, "A bit more room"),
        (80, 24, "What did you eat?"),
        (30, 6, "more room"),
        (150, 46, "commands"),
    ] {
        window
            .screen
            .lock()
            .unwrap()
            .screen_mut()
            .set_size(rows.try_into().unwrap(), cols.try_into().unwrap());
        window.master.resize(size(cols, rows)).unwrap();
        window.until(text);
    }
    window.send("\x03");
    window.is_restored();
}

#[test]
fn writes_nothing_while_nothing_happens() {
    let mut window = Window::open(120, 36, &[]);
    window.until("What did you eat?");
    std::thread::sleep(Duration::from_secs(4));
    let before = window.bytes.load(Ordering::SeqCst);
    // The mouse passing over the window is nothing either.
    for x in 1..40 {
        window
            .keys
            .write_all(format!("\x1b[<35;{x};10M").as_bytes())
            .unwrap();
    }
    std::thread::sleep(Duration::from_secs(4));
    assert_eq!(window.bytes.load(Ordering::SeqCst), before);
    window.send("\x03");
    window.is_restored();
}
