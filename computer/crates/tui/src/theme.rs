//! Colours. Everything is drawn in RGB; `Depth` turns it into what the terminal can show at the end.
use fud_types::Value;
use ratatui::{
    buffer::Buffer,
    style::{Color, Modifier, Style},
};

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Depth {
    True,
    Indexed,
    Basic,
    None,
}

impl Depth {
    pub fn detect() -> Self {
        Self::from_env(|name| std::env::var(name).ok())
    }

    pub fn from_env(var: impl Fn(&str) -> Option<String>) -> Self {
        let get = |name: &str| var(name).unwrap_or_default().to_lowercase();
        match get("FUD_AI_COLORS").as_str() {
            "truecolor" | "24bit" => return Self::True,
            "256" => return Self::Indexed,
            "16" => return Self::Basic,
            "none" => return Self::None,
            _ => {}
        }
        if !get("NO_COLOR").is_empty() {
            return Self::None;
        }
        let (term, program, color) = (get("TERM"), get("TERM_PROGRAM"), get("COLORTERM"));
        if term == "dumb" {
            return Self::None;
        }
        if color.contains("truecolor") || color.contains("24bit") {
            return Self::True;
        }
        let known = [
            "iterm.app",
            "ghostty",
            "wezterm",
            "vscode",
            "rio",
            "warpterminal",
        ];
        if known.contains(&program.as_str())
            || ["kitty", "ghostty", "alacritty", "direct", "foot"]
                .iter()
                .any(|name| term.contains(name))
            || !get("WT_SESSION").is_empty()
        {
            return Self::True;
        }
        if term.contains("256") || program == "apple_terminal" {
            return Self::Indexed;
        }
        if cfg!(windows) {
            Self::True
        } else {
            Self::Basic
        }
    }

    /// Cards are drawn with lines instead of a background.
    pub fn flat(self) -> bool {
        matches!(self, Self::Basic | Self::None)
    }
}

#[derive(Clone, Copy, Debug)]
pub struct Pal {
    pub bg: Color,
    pub card: Color,
    pub card2: Color,
    pub line: Color,
    pub text: Color,
    pub muted: Color,
    pub faint: Color,
    pub accent: Color,
    pub on_accent: Color,
    pub water: Color,
    pub teal: Color,
    pub green: Color,
    pub orange: Color,
    pub indigo: Color,
    pub red: Color,
    pub flat: bool,
    pub mono: bool,
}

pub const fn hex(value: u32) -> Color {
    Color::Rgb((value >> 16) as u8, (value >> 8) as u8, value as u8)
}

fn parse(text: &str) -> Option<Color> {
    u32::from_str_radix(text.trim_start_matches('#'), 16)
        .ok()
        .filter(|_| text.len() == 7)
        .map(hex)
}

/// The phone's 18 colours: key, name, start, end.
pub const COLORS: [(&str, &str, u32, u32); 18] = [
    ("fudPink", "Fud Pink", 0xFF375F, 0xFF6B8A),
    ("red", "Red", 0xFF3B30, 0xFF6961),
    ("orange", "Orange", 0xFF9500, 0xFFB340),
    ("green", "Green", 0x34C759, 0x62D46F),
    ("mint", "Mint", 0x00C7BE, 0x66D4CF),
    ("teal", "Teal", 0x30B0C7, 0x64D2FF),
    ("blue", "Blue", 0x0A84FF, 0x5EAEFF),
    ("purple", "Purple", 0xAF52DE, 0xBF5AF2),
    ("yellow", "Yellow", 0xFFCC00, 0xFFD60A),
    ("coral", "Coral", 0xFF7F50, 0xFFA382),
    ("roseGold", "Rose Gold", 0xC9807C, 0xE8B4B0),
    ("mochaBrown", "Mocha Brown", 0xA2845E, 0xC9A57E),
    ("indigo", "Indigo", 0x5856D6, 0x7D7AFF),
    ("lavender", "Lavender", 0xB57EDC, 0xD0A9F5),
    ("skyCyan", "Sky Cyan", 0x32ADE6, 0x70CFFF),
    ("graphite", "Graphite", 0x8E8E93, 0xB8B8BE),
    ("babyPink", "Baby Pink", 0xFF8FAB, 0xFFB3C6),
    ("lime", "Lime", 0xA0D911, 0xC3E956),
];

impl Pal {
    /// `theme` is the `theme` of the diary's `state` view.
    pub fn new(theme: &Value, terminal_is_light: bool, depth: Depth) -> Self {
        let key = theme["color"].as_str().unwrap_or("fudPink");
        let known = COLORS
            .iter()
            .find(|color| color.0 == key)
            .unwrap_or(&COLORS[0]);
        let accent = theme["start"]
            .as_str()
            .and_then(parse)
            .unwrap_or(hex(known.2));
        let appearance = theme["appearance"].as_str().unwrap_or("dark");
        let light = match appearance {
            "light" => true,
            "system" => terminal_is_light,
            _ => false,
        };
        let base = |bg, card, card2, line, text, muted, faint| Self {
            bg: hex(bg),
            card: hex(card),
            card2: hex(card2),
            line: hex(line),
            text: hex(text),
            muted: hex(muted),
            faint: hex(faint),
            accent,
            on_accent: if luma(accent) > 0.62 {
                hex(0x1C1C1E)
            } else {
                hex(0xFFFFFF)
            },
            water: hex(0x0A84FF),
            teal: hex(0x0AC4D4),
            green: hex(0x30D158),
            orange: hex(0xFF9F0A),
            indigo: hex(0x7D7AFF),
            red: hex(0xFF453A),
            flat: depth.flat(),
            mono: depth == Depth::None,
        };
        if light {
            let mut pal = base(
                0xF4EBE0, 0xFDF8F0, 0xEFE3D3, 0xDCCDB9, 0x1C1917, 0x766B60, 0xB5A897,
            );
            (pal.green, pal.teal, pal.orange) = (hex(0x1E9E43), hex(0x0891A0), hex(0xD97706));
            (pal.indigo, pal.red) = (hex(0x5856D6), hex(0xD92D20));
            pal
        } else if appearance == "darkGray" {
            base(
                0x202124, 0x303136, 0x3E3F45, 0x4A4B52, 0xF5F5F7, 0xA5A5AD, 0x6C6D75,
            )
        } else {
            base(
                0x000000, 0x1C1C1E, 0x2E2E31, 0x38383B, 0xF5F5F7, 0x98989F, 0x5C5C62,
            )
        }
    }
}

fn rgb(color: Color) -> (f32, f32, f32) {
    match color {
        Color::Rgb(r, g, b) => (r as f32, g as f32, b as f32),
        _ => (0.0, 0.0, 0.0),
    }
}

pub fn luma(color: Color) -> f32 {
    let (r, g, b) = rgb(color);
    (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
}

/// `amount` of `over` on `under`.
pub fn mix(over: Color, under: Color, amount: f32) -> Color {
    let (a, b) = (rgb(over), rgb(under));
    let one = |x: f32, y: f32| (x * amount + y * (1.0 - amount)).round().clamp(0.0, 255.0) as u8;
    Color::Rgb(one(a.0, b.0), one(a.1, b.1), one(a.2, b.2))
}

pub fn fg(color: Color) -> Style {
    Style::new().fg(color)
}

pub fn bold(color: Color) -> Style {
    Style::new().fg(color).add_modifier(Modifier::BOLD)
}

fn indexed(color: Color) -> Color {
    let (r, g, b) = rgb(color);
    let step = |v: f32| -> usize {
        const LEVELS: [f32; 6] = [0.0, 95.0, 135.0, 175.0, 215.0, 255.0];
        (0..6)
            .min_by(|a, b| (LEVELS[*a] - v).abs().total_cmp(&(LEVELS[*b] - v).abs()))
            .unwrap_or(0)
    };
    let level = |i: usize| if i == 0 { 0.0 } else { 55.0 + 40.0 * i as f32 };
    let (ri, gi, bi) = (step(r), step(g), step(b));
    let far = |x: f32, y: f32, z: f32| (x - r).powi(2) + (y - g).powi(2) + (z - b).powi(2);
    let cube = far(level(ri), level(gi), level(bi));
    let gray = (((r + g + b) / 3.0 - 8.0) / 10.0).round().clamp(0.0, 23.0);
    let shade = 8.0 + 10.0 * gray;
    if far(shade, shade, shade) < cube {
        Color::Indexed(232 + gray as u8)
    } else {
        Color::Indexed((16 + 36 * ri + 6 * gi + bi) as u8)
    }
}

fn basic(color: Color, background: bool) -> Color {
    let (r, g, b) = rgb(color);
    let (high, low) = (r.max(g).max(b), r.min(g).min(b));
    if high - low < 48.0 {
        // Neutral colours follow the terminal's own, so it works on dark and light ones.
        return match background {
            true => Color::Reset,
            false if (100.0..190.0).contains(&high) => Color::DarkGray,
            false if (45.0..100.0).contains(&high) => Color::DarkGray,
            false => Color::Reset,
        };
    }
    let half = (high + low) / 2.0;
    let bits = (r > half, g > half, b > half);
    if background && high < 110.0 {
        return Color::Reset;
    }
    match bits {
        (true, false, false) => Color::LightRed,
        (false, true, false) => Color::Green,
        (false, false, true) => Color::LightBlue,
        (true, true, false) => Color::Yellow,
        (true, false, true) => Color::LightMagenta,
        (false, true, true) => Color::Cyan,
        _ => Color::Reset,
    }
}

/// Turns the RGB picture into what the terminal can show.
pub fn reduce(buffer: &mut Buffer, depth: Depth) {
    if depth == Depth::True {
        return;
    }
    for cell in &mut buffer.content {
        match depth {
            Depth::True => {}
            Depth::Indexed => {
                for color in [&mut cell.fg, &mut cell.bg] {
                    if matches!(color, Color::Rgb(..)) {
                        *color = indexed(*color);
                    }
                }
            }
            Depth::Basic => {
                if matches!(cell.fg, Color::Rgb(..)) {
                    cell.fg = basic(cell.fg, false);
                }
                if matches!(cell.bg, Color::Rgb(..)) {
                    cell.bg = basic(cell.bg, true);
                    if cell.bg != Color::Reset {
                        cell.fg = Color::Black;
                    }
                }
            }
            Depth::None => {
                // A coloured background is the only sign of what is chosen, so it becomes reversed.
                if matches!(basic(cell.bg, true), color if color != Color::Reset)
                    && matches!(cell.bg, Color::Rgb(..))
                {
                    cell.modifier.insert(Modifier::REVERSED);
                }
                (cell.fg, cell.bg) = (Color::Reset, Color::Reset);
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn finds_the_colour_depth() {
        let with = |pairs: &'static [(&str, &str)]| {
            Depth::from_env(|name| {
                pairs
                    .iter()
                    .find(|pair| pair.0 == name)
                    .map(|pair| pair.1.to_string())
            })
        };
        assert_eq!(
            with(&[
                ("TERM", "xterm-256color"),
                ("TERM_PROGRAM", "Apple_Terminal")
            ]),
            Depth::Indexed
        );
        assert_eq!(
            with(&[("TERM", "xterm-256color"), ("COLORTERM", "truecolor")]),
            Depth::True
        );
        assert_eq!(with(&[("TERM", "xterm-ghostty")]), Depth::True);
        assert_eq!(
            with(&[("TERM", "xterm-kitty"), ("NO_COLOR", "1")]),
            Depth::None
        );
        assert_eq!(with(&[("TERM", "dumb")]), Depth::None);
    }

    #[test]
    fn card_and_background_stay_apart_in_256_colours() {
        assert_ne!(indexed(hex(0x1C1C1E)), indexed(hex(0x000000)));
        assert_ne!(indexed(hex(0x1C1C1E)), indexed(hex(0x2E2E31)));
        assert_eq!(indexed(hex(0xFF375F)), Color::Indexed(203));
    }
}
