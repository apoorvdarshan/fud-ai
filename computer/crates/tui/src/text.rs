//! Widths, safe text for a terminal, wrapping and the one-line editor.
use crossterm::event::{KeyCode, KeyEvent, KeyModifiers};
use unicode_segmentation::UnicodeSegmentation;
use unicode_width::UnicodeWidthStr;

/// What terminals disagree about is made simple: joined emoji keep their first part, skin tones and
/// "show as emoji" marks on narrow signs go, and control characters never reach the terminal.
pub fn clean(grapheme: &str) -> Option<String> {
    let first = grapheme.chars().next()?;
    if first.is_control()
        || matches!(first, '\u{200b}'..='\u{200f}' | '\u{202a}'..='\u{202e}' | '\u{2060}'..='\u{2069}' | '\u{feff}')
    {
        return (first == '\t').then(|| " ".into());
    }
    if grapheme.len() == first.len_utf8() {
        return Some(grapheme.into());
    }
    if ('\u{1f1e6}'..='\u{1f1ff}').contains(&first) {
        return Some("🏳".into());
    }
    let simple: String = grapheme
        .chars()
        .take_while(|c| *c != '\u{200d}')
        .filter(|c| {
            !matches!(
                c,
                '\u{fe0e}' | '\u{fe0f}' | '\u{1f3fb}'..='\u{1f3ff}' | '\u{20e3}'
            ) && !c.is_control()
        })
        .collect();
    Some(simple)
}

pub fn pieces(text: &str) -> impl Iterator<Item = (String, u16)> + '_ {
    text.graphemes(true).filter_map(clean).map(|piece| {
        let wide = UnicodeWidthStr::width(piece.as_str()).min(2) as u16;
        (piece, wide)
    })
}

pub fn width(text: &str) -> u16 {
    pieces(text)
        .map(|piece| piece.1 as usize)
        .sum::<usize>()
        .min(u16::MAX as usize) as u16
}

/// Exactly two columns wide in every terminal, for the picture beside a food.
pub fn emoji(text: &str) -> String {
    match pieces(text.trim()).next() {
        Some((piece, 2)) => piece,
        _ => "🍴".into(),
    }
}

pub fn cut(text: &str, max: u16) -> String {
    if width(text) <= max {
        return pieces(text).map(|piece| piece.0).collect();
    }
    let (mut out, mut used) = (String::new(), 0);
    for (piece, wide) in pieces(text) {
        if used + wide + 1 > max {
            break;
        }
        out += &piece;
        used += wide;
    }
    if max > 0 {
        out = out.trim_end().to_string() + "…";
    }
    out
}

pub fn wrap(text: &str, max: u16) -> Vec<String> {
    let max = max.max(4);
    let mut lines = vec![];
    for paragraph in text.lines() {
        let indent: String = paragraph.chars().take_while(|c| *c == ' ').collect();
        let (mut line, mut used) = (indent.clone(), indent.len() as u16);
        for word in paragraph.split_whitespace() {
            let mut wide = width(word);
            let space = u16::from(used > indent.len() as u16);
            if used + space + wide > max && used > indent.len() as u16 {
                lines.push(std::mem::replace(&mut line, indent.clone()));
                used = indent.len() as u16;
            } else if space == 1 {
                line.push(' ');
                used += 1;
            }
            if used + wide > max {
                for (piece, one) in pieces(word) {
                    if used + one > max {
                        lines.push(std::mem::take(&mut line));
                        used = 0;
                    }
                    line += &piece;
                    used += one;
                }
                wide = 0;
            } else {
                line += &pieces(word).map(|piece| piece.0).collect::<String>();
            }
            used += wide;
        }
        lines.push(line);
    }
    lines
}

/// Higher is better, `None` when the letters of `query` aren't in `text` in order.
pub fn fuzzy(query: &str, text: &str) -> Option<i32> {
    let text: Vec<char> = text.to_lowercase().chars().collect();
    let mut total = 0;
    for word in query.to_lowercase().split_whitespace() {
        let word: Vec<char> = word.chars().collect();
        let starts = |at: usize| at == 0 || !text[at - 1].is_alphanumeric();
        let whole = text
            .windows(word.len())
            .enumerate()
            .filter(|(_, part)| *part == word.as_slice());
        if let Some(best) = whole
            .map(|(at, _)| if starts(at) { 100 } else { 60 } - at.min(20) as i32)
            .max()
        {
            total += best;
            continue;
        }
        let (mut at, mut first, mut last, mut score) = (0, None::<usize>, None::<usize>, 0);
        for letter in &word {
            let found = (at..text.len()).find(|i| text[*i] == *letter)?;
            score += if starts(found) { 8 } else { 1 };
            score -= last.map_or(0, |last| (found - last - 1).min(6) as i32);
            first = first.or(Some(found));
            last = Some(found);
            at = found + 1;
        }
        // Letters all over the text are no match.
        let far = last.unwrap_or(0) - first.unwrap_or(0) > word.len() * 2 + 1;
        if score < word.len() as i32 || far {
            return None;
        }
        total += score;
    }
    Some(total - (text.len() as i32) / 8)
}

#[derive(Clone, Debug, Default)]
pub struct Input {
    pub text: String,
    /// Byte position.
    pub at: usize,
}

impl Input {
    pub fn new(text: impl Into<String>) -> Self {
        let text = text.into();
        Self {
            at: text.len(),
            text,
        }
    }

    pub fn set(&mut self, text: impl Into<String>) {
        *self = Self::new(text);
    }

    pub fn take(&mut self) -> String {
        self.at = 0;
        std::mem::take(&mut self.text)
    }

    pub fn insert(&mut self, text: &str) {
        let text: String = text
            .chars()
            .map(|c| {
                if c == '\n' || c == '\r' || c == '\t' {
                    ' '
                } else {
                    c
                }
            })
            .filter(|c| !c.is_control())
            .collect();
        self.text.insert_str(self.at, &text);
        self.at += text.len();
    }

    fn before(&self) -> usize {
        self.text[..self.at]
            .grapheme_indices(true)
            .next_back()
            .map_or(0, |(i, _)| i)
    }

    fn after(&self) -> usize {
        self.text[self.at..]
            .graphemes(true)
            .next()
            .map_or(self.at, |g| self.at + g.len())
    }

    fn word_before(&self) -> usize {
        let trimmed = self.text[..self.at].trim_end();
        trimmed.rfind(char::is_whitespace).map_or(0, |i| i + 1)
    }

    fn word_after(&self) -> usize {
        let rest = &self.text[self.at..];
        let skip = rest.len() - rest.trim_start().len();
        rest[skip..]
            .find(char::is_whitespace)
            .map_or(self.text.len(), |i| self.at + skip + i)
    }

    /// True when the key was used.
    pub fn key(&mut self, key: KeyEvent) -> bool {
        let ctrl = key.modifiers.contains(KeyModifiers::CONTROL);
        let alt = key.modifiers.contains(KeyModifiers::ALT);
        match key.code {
            KeyCode::Char('a') if ctrl => self.at = 0,
            KeyCode::Char('e') if ctrl => self.at = self.text.len(),
            KeyCode::Char('u') if ctrl => {
                self.text.drain(..self.at);
                self.at = 0;
            }
            KeyCode::Char('w') if ctrl => self.cut_to(self.word_before()),
            KeyCode::Backspace if alt || ctrl => self.cut_to(self.word_before()),
            KeyCode::Char('b') if alt => self.at = self.word_before(),
            KeyCode::Char('f') if alt => self.at = self.word_after(),
            KeyCode::Left if alt || ctrl => self.at = self.word_before(),
            KeyCode::Right if alt || ctrl => self.at = self.word_after(),
            // AltGr is Ctrl+Alt on Windows and types real characters there.
            KeyCode::Char(c) if ctrl == alt && !c.is_control() => {
                self.text.insert(self.at, c);
                self.at += c.len_utf8();
            }
            KeyCode::Backspace if self.at > 0 => self.cut_to(self.before()),
            KeyCode::Delete if self.at < self.text.len() => {
                let end = self.after();
                self.text.drain(self.at..end);
            }
            KeyCode::Left if self.at > 0 => self.at = self.before(),
            KeyCode::Right if self.at < self.text.len() => self.at = self.after(),
            KeyCode::Home if !self.text.is_empty() => self.at = 0,
            KeyCode::End if !self.text.is_empty() => self.at = self.text.len(),
            _ => return false,
        }
        true
    }

    fn cut_to(&mut self, start: usize) {
        self.text.drain(start..self.at);
        self.at = start;
    }

    /// The part that fits and where the cursor is in it.
    pub fn window(&self, max: u16) -> (String, u16) {
        let max = max.max(2);
        let mut start = 0;
        while width(&self.text[start..self.at]) >= max {
            start += self.text[start..]
                .graphemes(true)
                .next()
                .map_or(1, str::len);
        }
        let (mut out, mut used) = (String::new(), 0);
        for (piece, wide) in pieces(&self.text[start..]) {
            if used + wide > max {
                break;
            }
            out += &piece;
            used += wide;
        }
        (out, width(&self.text[start..self.at]))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn emoji_are_two_columns_everywhere() {
        for sign in ["🍳", "👩‍🍳", "🌶️", "☕️", "🇮🇳", "🧑🏽‍🌾", "", "x", "❤️‍🔥"]
        {
            assert_eq!(width(&emoji(sign)), 2, "{sign}");
        }
        assert_eq!(emoji("👩‍🍳"), "👩");
        assert_eq!(emoji("☕️"), "☕");
    }

    #[test]
    fn text_never_carries_escape_codes() {
        assert_eq!(cut("a\u{1b}[31mb\u{7}", 20), "a[31mb");
        assert_eq!(width("味噌汁"), 6);
        assert_eq!(cut("味噌汁とご飯", 7), "味噌汁…");
    }

    #[test]
    fn wraps_by_width() {
        assert_eq!(wrap("two eggs and toast", 8), ["two eggs", "and", "toast"]);
        assert_eq!(wrap("味噌汁とご飯", 6), ["味噌汁", "とご飯"]);
        assert_eq!(wrap("a\n\nb", 9), ["a", "", "b"]);
        assert!(
            wrap("supercalifragilistic day", 7)
                .iter()
                .all(|line| width(line) <= 7)
        );
    }

    #[test]
    fn edits_by_whole_characters() {
        let mut input = Input::new("caffè 👩‍🍳");
        input.key(KeyCode::Backspace.into());
        assert_eq!(input.text, "caffè ");
        input.key(KeyEvent::new(KeyCode::Char('w'), KeyModifiers::CONTROL));
        assert_eq!(input.text, "");
    }

    #[test]
    fn fuzzy_prefers_whole_words() {
        assert!(fuzzy("egg", "Boiled eggs") > fuzzy("egg", "Veggie wrap"));
        assert!(fuzzy("gyog", "Greek yogurt").is_some());
        assert!(fuzzy("xyz", "Greek yogurt").is_none());
    }
}
