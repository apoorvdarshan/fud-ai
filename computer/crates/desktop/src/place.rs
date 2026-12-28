//! Where the window was and how big, kept between starts in `window.json`.
use std::path::PathBuf;

use fud_link::files::{read_json, write_privately};
use fud_types::{Value, config_folder, json};
use tao::{dpi::PhysicalSize, monitor::MonitorHandle, window::Window};

use crate::look::Look;

const SIZE: (f64, f64) = (1180.0, 820.0);
pub const SMALLEST: (f64, f64) = (380.0, 560.0);
/// Room for the title bar and the menu or task bar.
const BARS: f64 = 80.0;

/// Places are in points on a Mac and on Linux and in pixels on Windows, as their systems count over
/// several screens. Sizes are always in points.
#[derive(Clone, Debug, PartialEq)]
pub struct Place {
    pub at: Option<(f64, f64)>,
    pub size: (f64, f64),
    pub is_maximized: bool,
    pub zoom: f64,
    pub look: Look,
}

impl Default for Place {
    fn default() -> Self {
        Self {
            at: None,
            size: SIZE,
            is_maximized: false,
            zoom: 1.0,
            look: Look::default(),
        }
    }
}

/// One screen: where it is, in the units of places, and its size in points.
#[derive(Clone, Copy, Debug)]
pub struct Screen {
    at: (f64, f64),
    size: (f64, f64),
    /// Units of places in a point.
    scale: f64,
}

impl Screen {
    pub fn of(monitor: &MonitorHandle) -> Self {
        let scale = monitor.scale_factor();
        let size = monitor.size().to_logical::<f64>(scale);
        let units = if cfg!(windows) { scale } else { 1.0 };
        let at = monitor.position();
        Self {
            at: (
                f64::from(at.x) / scale * units,
                f64::from(at.y) / scale * units,
            ),
            size: (size.width, size.height),
            scale: units,
        }
    }

    /// Whether enough of a window's title bar is on this screen to take hold of it.
    fn shows(&self, at: (f64, f64), width: f64) -> bool {
        let overlap = |from: f64, length: f64, start: f64, room: f64| {
            (from + length).min(start + room) - from.max(start)
        };
        let of = |points: f64| points * self.scale;
        overlap(at.0, of(width), self.at.0, of(self.size.0)) >= of(120.0)
            && (self.at.1 - of(1.0)..self.at.1 + of(self.size.1 - BARS)).contains(&at.1)
    }
}

fn file() -> PathBuf {
    config_folder().join("window.json")
}

impl Place {
    pub fn read() -> Self {
        Self::from_file(&read_json(&file()))
    }

    fn from_file(saved: &Value) -> Self {
        let number = |key: &str| {
            saved[key]
                .as_f64()
                .filter(|number| number.abs() < 100_000.0)
        };
        let normal = Self::default();
        Self {
            at: number("x").zip(number("y")),
            size: number("width").zip(number("height")).unwrap_or(normal.size),
            is_maximized: saved["maximized"] == true,
            zoom: number("zoom")
                .filter(|zoom| (0.5..=3.0).contains(zoom))
                .unwrap_or(normal.zoom),
            look: Look::from_page(&saved["look"]).unwrap_or_default(),
        }
    }

    pub fn save(&self) {
        // Without the file the window only opens in its first place again.
        let _ = write_privately(&file(), &self.to_file().to_string());
    }

    fn to_file(&self) -> Value {
        json!({
            "x": self.at.map(|at| at.0), "y": self.at.map(|at| at.1),
            "width": self.size.0, "height": self.size.1,
            "maximized": self.is_maximized, "zoom": self.zoom, "look": self.look.to_file(),
        })
    }

    /// The same place, or a good one when its screen is gone or smaller now. The first screen is
    /// the main one.
    pub fn on(mut self, screens: &[Screen]) -> Self {
        let there = self
            .at
            .and_then(|at| screens.iter().find(|screen| screen.shows(at, self.size.0)));
        if there.is_none() {
            self.at = None;
        }
        let (width, height) = there.or(screens.first()).map_or(SIZE, |screen| screen.size);
        self.size = (
            self.size.0.min(width).max(SMALLEST.0),
            self.size.1.min(height - BARS).max(SMALLEST.1),
        );
        self
    }

    /// Takes over where the window is now, and its new size when it has one. On Windows a
    /// maximized window keeps the place it had before.
    #[cfg(not(target_os = "linux"))]
    pub fn follow(&mut self, window: &Window, size: Option<PhysicalSize<u32>>) {
        if window.is_minimized() || window.fullscreen().is_some() {
            return;
        }
        self.is_maximized = cfg!(windows) && window.is_maximized();
        if self.is_maximized {
            return;
        }
        let scale = window.scale_factor();
        // Not `window.inner_size()`, which never changes on a Mac once the web view is there.
        if let Some(size) = size {
            self.size = size.to_logical::<f64>(scale).into();
        }
        if let Ok(at) = window.outer_position() {
            let units = if cfg!(windows) { 1.0 } else { scale };
            self.at = Some((f64::from(at.x) / units, f64::from(at.y) / units));
        }
    }

    /// The same on Linux, where a maximized window also keeps the place it had before. GTK is asked
    /// itself, because the sizes in the events include the frame it draws on Wayland.
    #[cfg(target_os = "linux")]
    pub fn follow(&mut self, window: &Window, _: Option<PhysicalSize<u32>>) {
        use gtk::prelude::*;
        use tao::platform::unix::WindowExtUnix;
        if window.is_minimized() || window.fullscreen().is_some() {
            return;
        }
        let window = window.gtk_window();
        self.is_maximized = window.is_maximized();
        if self.is_maximized {
            return;
        }
        let pair = |(first, second): (i32, i32)| (f64::from(first), f64::from(second));
        self.size = pair(window.size());
        // On Wayland no app knows where its windows are, or may say so.
        let is_told = !window.display().backend().is_wayland();
        self.at = is_told.then(|| pair(window.position()));
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const LAPTOP: Screen = Screen {
        at: (0.0, 0.0),
        size: (1440.0, 900.0),
        scale: 1.0,
    };
    const BESIDE: Screen = Screen {
        at: (1440.0, -200.0),
        size: (2560.0, 1440.0),
        scale: 1.0,
    };

    fn at(x: f64, y: f64) -> Place {
        Place {
            at: Some((x, y)),
            ..Place::default()
        }
    }

    #[test]
    fn a_window_comes_back_where_it_was() {
        let place = Place {
            is_maximized: true,
            zoom: 1.25,
            ..at(1700.0, -100.0)
        };
        assert_eq!(Place::from_file(&place.to_file()), place);
        assert_eq!(place.clone().on(&[LAPTOP, BESIDE]), place);
    }

    #[test]
    fn a_window_is_never_lost() {
        // The second screen is gone, or the title bar is above, below or beside every screen.
        for lost in [
            at(1700.0, -100.0),
            at(100.0, -40.0),
            at(100.0, 880.0),
            at(-1100.0, 50.0),
        ] {
            assert_eq!(lost.on(&[LAPTOP]).at, None);
        }
        assert_eq!(at(-300.0, 50.0).on(&[LAPTOP]).at, Some((-300.0, 50.0)));
        let huge = Place {
            size: (5000.0, 3000.0),
            ..Place::default()
        };
        assert_eq!(huge.on(&[LAPTOP]).size, (1440.0, 820.0));
        let tiny = Place {
            size: (10.0, 10.0),
            ..Place::default()
        };
        assert_eq!(tiny.on(&[]).size, SMALLEST);
        for broken in [
            Value::Null,
            json!({ "x": "a", "width": -1e12, "zoom": 900, "look": 3 }),
        ] {
            assert_eq!(Place::from_file(&broken), Place::default());
        }
    }

    #[test]
    fn pixels_of_a_sharp_screen_are_counted() {
        let sharp = Screen {
            at: (0.0, 0.0),
            size: (1280.0, 720.0),
            scale: 2.0,
        };
        assert_eq!(at(2000.0, 900.0).on(&[sharp]).at, Some((2000.0, 900.0)));
        assert_eq!(at(2500.0, 100.0).on(&[sharp]).at, None);
    }
}
