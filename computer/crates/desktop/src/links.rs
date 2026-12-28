//! Which addresses stay in the window, which open in the browser, and where downloads go.
use std::path::{Path, PathBuf};

/// `home` is the app's own address without a slash at the end, such as `http://127.0.0.1:4897`.
pub fn is_own(url: &str, home: &str) -> bool {
    url.strip_prefix(home)
        .is_some_and(|rest| rest.is_empty() || rest.starts_with('/'))
}

/// A file the page made itself, to save. WebKitGTK asks about it like about a page.
#[cfg(any(target_os = "linux", test))]
pub fn is_own_file(url: &str, home: &str) -> bool {
    url.strip_prefix("blob:")
        .is_some_and(|url| is_own(url, home))
}

/// Opens a website in the person's browser, or an email address in their mail app. Anything else,
/// such as a file or another program's link, is left alone.
pub fn open_outside(url: &str) {
    if may_open(url) {
        let _ = open::that_detached(url);
    }
}

fn may_open(url: &str) -> bool {
    ["https://", "http://", "mailto:"].iter().any(|start| {
        url.get(..start.len())
            .is_some_and(|its| its.eq_ignore_ascii_case(start))
    }) && !url
        .chars()
        .any(|letter| letter.is_control() || letter == ' ')
}

/// The same name, or "name (1).json" and so on when there is such a file already.
pub fn free_path(wanted: &Path, is_taken: impl Fn(&Path) -> bool) -> PathBuf {
    let name = wanted.file_stem().unwrap_or_default().to_string_lossy();
    let end = wanted
        .extension()
        .map(|end| format!(".{}", end.to_string_lossy()))
        .unwrap_or_default();
    std::iter::once(wanted.to_owned())
        .chain((1..).map(|number| wanted.with_file_name(format!("{name} ({number}){end}"))))
        .find(|path| !is_taken(path))
        .unwrap_or_else(|| wanted.to_owned())
}

#[cfg(test)]
mod tests {
    use super::*;

    const HOME: &str = "http://127.0.0.1:4897";

    #[test]
    fn only_the_own_address_stays_in_the_window() {
        for own in ["", "/", "/#/settings/ai", "/api/photo/1"] {
            assert!(is_own(&format!("{HOME}{own}"), HOME), "{own}");
        }
        for other in [
            "http://127.0.0.1:48970/",
            "http://127.0.0.1:4897@example.com/",
            "http://127.0.0.1:4877/",
            "https://127.0.0.1:4897/",
            "http://localhost:4897/",
            "blob:http://127.0.0.1:4897/1",
            "about:blank",
        ] {
            assert!(!is_own(other, HOME), "{other}");
        }
    }

    #[test]
    fn only_files_of_the_page_itself_are_saved() {
        assert!(is_own_file("blob:http://127.0.0.1:4897/0b9c-11", HOME));
        for not in [
            "blob:http://127.0.0.1:48970/0b9c-11",
            "blob:https://example.com/0b9c-11",
            "http://127.0.0.1:4897/",
        ] {
            assert!(!is_own_file(not, HOME), "{not}");
        }
    }

    #[test]
    fn only_websites_and_mail_open_outside() {
        for good in [
            "https://www.fud-ai.app",
            "http://example.com/a?b=c",
            "HTTPS://X.ORG",
            "mailto:apoorv@fud-ai.app?subject=Fud%20AI",
        ] {
            assert!(may_open(good), "{good}");
        }
        for other in [
            "file:///etc/hosts",
            "javascript:alert(1)",
            "ms-settings:",
            "https:/x",
            "mailto",
            "https://a b",
            "-a",
            "",
            "é",
        ] {
            assert!(!may_open(other), "{other}");
        }
    }

    #[test]
    fn a_download_never_replaces_a_file() {
        let there = ["/d/diary.json", "/d/diary (1).json", "/d/notes"].map(Path::new);
        let free = |name: &str| free_path(Path::new(name), |path| there.contains(&path));
        assert_eq!(free("/d/new.csv"), Path::new("/d/new.csv"));
        assert_eq!(free("/d/diary.json"), Path::new("/d/diary (2).json"));
        assert_eq!(free("/d/notes"), Path::new("/d/notes (1)"));
    }
}
