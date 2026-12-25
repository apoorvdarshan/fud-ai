//! The colour and look (light or dark) of the page, which the window takes over.
use fud_types::{Value, json};

#[derive(Clone, Copy, Debug, Default, PartialEq)]
pub struct Look {
    /// Red, green and blue. Black until the page says otherwise.
    pub background: (u8, u8, u8),
    pub is_light: bool,
}

impl Look {
    /// From what the page says: `{ background: "rgb(0, 0, 0)", look: "dark" }`. The file has the
    /// same.
    pub fn from_page(said: &Value) -> Option<Self> {
        Some(Self {
            background: color(said["background"].as_str()?)?,
            is_light: said["look"] == "light",
        })
    }

    pub fn to_file(self) -> Value {
        let (red, green, blue) = self.background;
        json!({
            "background": format!("rgb({red}, {green}, {blue})"),
            "look": if self.is_light { "light" } else { "dark" },
        })
    }

    pub fn rgba(self) -> (u8, u8, u8, u8) {
        let (red, green, blue) = self.background;
        (red, green, blue, 255)
    }

    /// Only for Windows. On a Mac it would change the look of the whole app, and with it what the
    /// page takes for the system's own look.
    #[cfg(windows)]
    pub fn theme(self) -> Option<tao::window::Theme> {
        Some(if self.is_light {
            tao::window::Theme::Light
        } else {
            tao::window::Theme::Dark
        })
    }
}

/// None for a colour that can be seen through: the page has no background yet.
fn color(css: &str) -> Option<(u8, u8, u8)> {
    let mut parts = css
        .strip_prefix("rgb(")?
        .strip_suffix(')')?
        .split(',')
        .map(|part| part.trim().parse().ok());
    let color = (parts.next()??, parts.next()??, parts.next()??);
    parts.next().is_none().then_some(color)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn the_window_takes_the_pages_look() {
        let light = json!({ "background": "rgb(244, 235, 224)", "look": "light" });
        let look = Look::from_page(&light).unwrap();
        assert_eq!(look.background, (244, 235, 224));
        assert!(look.is_light);
        assert_eq!(look.to_file(), light);

        for not in ["rgba(0, 0, 0, 0)", "rgb(1, 2)", "rgb(1, 2, 999)", "red", ""] {
            let page = json!({ "background": not, "look": "light" });
            assert_eq!(Look::from_page(&page), None, "{not}");
        }
    }
}
