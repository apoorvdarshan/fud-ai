//! Screens drawn into memory with the made-up diary of the example, at many sizes.
#[path = "../examples/support/mod.rs"]
mod support;

use std::time::{Duration, Instant};

use crossterm::event::{
    Event, KeyCode, KeyEvent, KeyModifiers, MouseButton, MouseEvent, MouseEventKind,
};
use fud_types::json;
use ratatui::{Terminal, backend::TestBackend, layout::Rect};
use support::Kind;
use tokio::sync::mpsc;

use crate::{
    app::{App, Msg, Screen},
    theme::{Depth, reduce},
};

struct Window {
    app: App,
    messages: mpsc::UnboundedReceiver<Msg>,
    changes: tokio::sync::broadcast::Receiver<()>,
    terminal: Terminal<TestBackend>,
    _folder: tempfile::TempDir,
}

impl Window {
    async fn open(kind: Kind, w: u16, h: u16) -> Self {
        Self::with(kind, w, h, Depth::True).await
    }

    async fn with(kind: Kind, w: u16, h: u16, depth: Depth) -> Self {
        let folder = tempfile::tempdir().unwrap();
        let (diary, ai) = support::open(folder.path(), kind).await.unwrap();
        let (tx, messages) = mpsc::unbounded_channel();
        let changes = diary.changes();
        let mut app = App::new(diary, ai, tx, depth);
        app.anim.on = false;
        let mut window = Self {
            app,
            messages,
            changes,
            terminal: Terminal::new(TestBackend::new(w, h)).unwrap(),
            _folder: folder,
        };
        window.settle().await;
        window
    }

    fn draw(&mut self) {
        let app = &mut self.app;
        self.terminal
            .draw(|frame| {
                *frame.buffer_mut() = app.render(frame.area());
                app.pictures.draw(frame);
                reduce(frame.buffer_mut(), app.depth);
            })
            .unwrap();
    }

    /// Until every answer is in and drawn.
    async fn settle(&mut self) {
        self.draw();
        while let Ok(Some(message)) =
            tokio::time::timeout(Duration::from_millis(120), self.messages.recv()).await
        {
            message(&mut self.app);
            while let Ok(message) = self.messages.try_recv() {
                message(&mut self.app);
            }
            if self.changes.try_recv().is_ok() {
                self.app.refresh();
            }
            self.draw();
        }
    }

    async fn until(&mut self, text: &str) {
        let start = Instant::now();
        while !self.text().contains(text) {
            assert!(
                start.elapsed() < Duration::from_secs(20),
                "never showed {text:?}:\n{}",
                self.text()
            );
            self.app.refresh();
            self.settle().await;
        }
    }

    async fn press(&mut self, code: KeyCode) {
        self.app
            .event(Event::Key(KeyEvent::new(code, KeyModifiers::NONE)));
        self.settle().await;
    }

    /// Without waiting for answers.
    fn tap(&mut self, code: KeyCode) {
        self.app
            .event(Event::Key(KeyEvent::new(code, KeyModifiers::NONE)));
        self.draw();
    }

    async fn ctrl(&mut self, letter: char) {
        self.app.event(Event::Key(KeyEvent::new(
            KeyCode::Char(letter),
            KeyModifiers::CONTROL,
        )));
        self.settle().await;
    }

    async fn write(&mut self, text: &str) {
        for letter in text.chars() {
            self.app.event(Event::Key(KeyEvent::new(
                KeyCode::Char(letter),
                KeyModifiers::NONE,
            )));
        }
        self.settle().await;
    }

    fn text(&self) -> String {
        let buffer = self.terminal.backend().buffer();
        let mut out = String::new();
        for y in 0..buffer.area.height {
            let mut skip = 0;
            for x in 0..buffer.area.width {
                if skip > 0 {
                    skip -= 1;
                    continue;
                }
                let sign = buffer[(x, y)].symbol();
                skip = crate::text::width(sign).saturating_sub(1);
                out.push_str(sign);
            }
            out.push('\n');
        }
        out
    }

    /// Clicks the first place with this text.
    async fn click(&mut self, text: &str) {
        let shown = self.text();
        let (y, x) = shown
            .lines()
            .enumerate()
            .find_map(|(y, line)| Some((y, crate::text::width(&line[..line.find(text)?]))))
            .unwrap_or_else(|| panic!("no {text:?} in\n{shown}"));
        self.app.event(Event::Mouse(MouseEvent {
            kind: MouseEventKind::Down(MouseButton::Left),
            column: x + 1,
            row: y as u16,
            modifiers: KeyModifiers::NONE,
        }));
        self.settle().await;
    }

    fn eaten(&mut self) -> f64 {
        let args = json!({ "date": crate::format::today() });
        self.app.view("home", args)["calories"]["eaten"]
            .as_f64()
            .unwrap_or(-1.0)
    }
}

const SIZES: [(u16, u16); 7] = [
    (60, 20),
    (80, 24),
    (100, 30),
    (111, 40),
    (150, 46),
    (220, 60),
    (300, 90),
];

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn every_screen_at_every_size() {
    for (w, h) in SIZES {
        let mut window = Window::open(Kind::Computer, w, h).await;
        for (screen, words) in [
            (Screen::Home, "Goal"),
            (Screen::Progress, "Log weight"),
            (Screen::Health, "Health age"),
            (Screen::Coach, "Ask"),
            (Screen::Workouts, "Add exercise"),
            (Screen::Settings, "Daily goals"),
        ] {
            window.app.go(screen);
            window.settle().await;
            let shown = window.text();
            assert!(
                shown.contains(words),
                "{screen:?} at {w}x{h} has no {words:?}:\n{shown}"
            );
            // To the end of a long page and back.
            window.app.typing = false;
            for _ in 0..20 {
                window.tap(KeyCode::PageDown);
            }
            window.tap(KeyCode::Char('g'));
        }
    }
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn every_sheet_at_every_size() {
    let commands = [
        "add",
        "water",
        "weight",
        "fast",
        "photo",
        "barcode",
        "enter",
        "nutrition",
        "day",
        "copyday",
        "bodyfat",
        "measure",
        "workout",
        "goals",
        "ai",
        "phone",
        "theme",
        "export",
        "help",
    ];
    for (w, h) in [(60, 20), (80, 24), (150, 46), (56, 17)] {
        let mut window = Window::open(Kind::Computer, w, h).await;
        for command in commands {
            window.app.go(Screen::Home);
            // Today can still be empty.
            window
                .app
                .set_date(crate::format::shift(&crate::format::today(), -1));
            window.settle().await;
            assert!(
                crate::sheets::commands::run(&mut window.app, command),
                "{command}"
            );
            window.settle().await;
            assert!(
                !window.app.sheets.is_empty(),
                "/{command} opened nothing at {w}x{h}"
            );
            for _ in 0..12 {
                window.tap(KeyCode::Down);
            }
            for _ in 0..4 {
                window.tap(KeyCode::Esc);
            }
            assert!(
                window.app.sheets.is_empty(),
                "/{command} stayed open at {w}x{h}"
            );
        }
    }
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn a_small_window_says_so() {
    for (w, h) in [(1, 1), (10, 3), (30, 10), (40, 18), (55, 40), (90, 12)] {
        let window = Window::open(Kind::Computer, w, h).await;
        if w >= 30 {
            assert!(window.text().contains("A bit more room"), "{w}x{h}");
        }
    }
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn type_review_log_and_undo() {
    let mut window = Window::open(Kind::Computer, 150, 46).await;
    let before = window.eaten();
    window.write("2 eggs and toast").await;
    assert!(window.text().contains("2 eggs and toast"));
    window.press(KeyCode::Enter).await;
    window.until("Check and log").await;
    let shown = window.text();
    assert!(
        shown.contains("Scrambled eggs")
            && shown.contains("Sourdough toast")
            && shown.contains("Log 318 kcal"),
        "{shown}"
    );
    window.press(KeyCode::Enter).await;
    window.until("Logged 2 foods").await;
    window.app.refresh();
    window.settle().await;
    assert_eq!(window.eaten(), before + 318.0);
    window.ctrl('z').await;
    window.app.refresh();
    window.settle().await;
    assert_eq!(window.eaten(), before);
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn a_failed_estimate_keeps_the_words() {
    let mut window = Window::open(Kind::Computer, 100, 30).await;
    window.write("fail please").await;
    window.press(KeyCode::Enter).await;
    window.until("Try again").await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn slash_commands_log() {
    let mut window = Window::open(Kind::Computer, 100, 30).await;
    window.write("/water 500").await;
    window.press(KeyCode::Enter).await;
    window.until("500 ml").await;
    window.write("/weight 70.5").await;
    window.press(KeyCode::Enter).await;
    window.until("70.5 kg").await;
    window.write("/nonsense").await;
    window.press(KeyCode::Enter).await;
    window.until("There is no command").await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn the_mouse_opens_things() {
    let mut window = Window::open(Kind::Computer, 150, 46).await;
    window.click("Progress").await;
    window.until("Energy balance").await;
    window.click("Settings").await;
    window.until("Meal Times").await;
    window.click("Theme Color").await;
    window.until("Mocha Brown").await;
    window.click("Mint").await;
    window.until("● Mint").await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn new_people_get_a_plan() {
    let mut window = Window::open(Kind::New, 100, 32).await;
    window.until("Set up here").await;
    window.press(KeyCode::Enter).await;
    window.until("About you").await;
    for (step, text) in [(1, "Sam"), (2, "1994-06-30"), (1, "180"), (1, "82")] {
        for _ in 0..step {
            window.press(KeyCode::Tab).await;
        }
        window.write(text).await;
    }
    window.press(KeyCode::Enter).await;
    window.press(KeyCode::Enter).await;
    window.until("Where to?").await;
    window.press(KeyCode::Tab).await;
    window.write("76").await;
    for _ in 0..3 {
        window.press(KeyCode::Enter).await;
    }
    window.until("would keep your weight").await;
    window.press(KeyCode::Enter).await;
    window.until("Choose an AI").await;
    window.press(KeyCode::Esc).await;
    window.until("Nothing logged yet").await;
    assert!(window.text().contains("No AI connected") || window.app.narrow);
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn the_phones_diary_skips_setup_and_says_how_old_it_is() {
    for (w, h) in [(60, 20), (80, 24), (150, 46)] {
        let window = Window::open(Kind::PhoneAway, w, h).await;
        let shown = window.text();
        assert!(!shown.contains("Set up here"));
        assert!(
            shown.contains("Sam's iPhone") && shown.contains("Last updated 2:30 PM"),
            "{w}x{h}:\n{shown}"
        );
    }
    let window = Window::open(Kind::Phone, 150, 46).await;
    assert!(window.text().contains("Sam's iPhone") && !window.text().contains("Last updated"));
    let mut window = Window::open(Kind::PhoneAway, 150, 90).await;
    window
        .app
        .set_date(crate::format::shift(&crate::format::today(), -1));
    window.until("aiting").await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn linking_ends_with_the_choice() {
    let mut window = Window::open(Kind::Computer, 100, 32).await;
    window.write("/phone").await;
    window.press(KeyCode::Enter).await;
    window.until("Find my phone").await;
    window.press(KeyCode::Down).await;
    window.press(KeyCode::Enter).await;
    window.until("Does your phone show this code?").await;
    window.until("Which diary should this computer use?").await;
    window.press(KeyCode::Enter).await;
    window.until("Add 214 entries").await;
    // Nothing is added without a yes.
    window.press(KeyCode::Right).await;
    window.press(KeyCode::Enter).await;
    window.until("Sam's iPhone").await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn coach_asks_before_a_change() {
    let mut window = Window::open(Kind::Computer, 120, 40).await;
    // The demo has more water later in the day.
    let text = window.text();
    let shown = text.split("Water ").nth(1).unwrap();
    let water: u32 = shown[..shown.find(' ').unwrap()]
        .replace(',', "")
        .parse()
        .unwrap();
    window.app.go(Screen::Coach);
    window.settle().await;
    window.write("log some water").await;
    window.press(KeyCode::Enter).await;
    window.until("Coach suggests").await;
    window.until("Confirm").await;
    window.ctrl('y').await;
    window.app.go(Screen::Home);
    let more = crate::format::thousands(f64::from(water + 300));
    window.until(&format!("Water {more}")).await;
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn the_list_of_ais_stops_asking() {
    let mut window = Window::open(Kind::Computer, 120, 40).await;
    window.write("/ai").await;
    window.press(KeyCode::Enter).await;
    window.until("Looking around").await;
    assert!(window.app.spins);
    let start = Instant::now();
    while window.app.spins {
        assert!(start.elapsed() < Duration::from_secs(10));
        window.settle().await;
        tokio::time::sleep(Duration::from_millis(100)).await;
    }
    assert!(window.text().contains("not installed") && !window.text().contains("Looking around"));
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn few_colours_and_none() {
    use ratatui::style::Color;
    for depth in [Depth::Indexed, Depth::Basic, Depth::None] {
        let window = Window::with(Kind::Computer, 120, 36, depth).await;
        for cell in window.terminal.backend().buffer().content() {
            for color in [cell.fg, cell.bg] {
                let fine = match depth {
                    Depth::None => color == Color::Reset,
                    _ => !matches!(color, Color::Rgb(..)),
                };
                assert!(fine, "{color:?} with {depth:?}");
            }
        }
    }
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn drawing_is_fast_and_idle_when_still() {
    let mut window = Window::open(Kind::Computer, 200, 60).await;
    let start = Instant::now();
    for _ in 0..50 {
        window.app.render(Rect::new(0, 0, 200, 60));
    }
    // Generous, since this also runs unoptimized and beside other work.
    assert!(
        start.elapsed() / 50 < Duration::from_millis(60),
        "{:?}",
        start.elapsed() / 50
    );
    assert!(
        !window.app.live && !window.app.spins && !window.app.anim.moving && window.app.waiting == 0
    );
}
