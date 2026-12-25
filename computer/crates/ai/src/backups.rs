//! Which AI answers and what happens when one fails (`shared/ai-backups`).
use crate::error::{AiError, Kind};

/// The primary or a backup, as far as the order matters.
#[derive(Clone, Debug, Default)]
pub struct Entry {
    /// Provider, model and server.
    pub same: (String, String, String),
    /// Can't be used at all. A primary is tried anyway, so its reason is shown.
    pub broken: bool,
    /// `None` takes the usual number.
    pub photo_limit: Option<usize>,
}

/// The entries to try, in order; 0 is the primary.
pub fn plan(entries: &[Entry], photos: usize) -> Vec<usize> {
    let mut seen = Vec::new();
    let mut tries = Vec::new();
    for (at, entry) in entries.iter().enumerate() {
        let (provider, model, server) = &entry.same;
        let same = (provider, model, server.trim_end_matches('/'));
        let repeated = seen.contains(&same);
        seen.push(same);
        let takes_them = entry.photo_limit.is_none_or(|limit| photos <= limit);
        if !repeated && takes_them && (at == 0 || !entry.broken) {
            tries.push(at);
        }
    }
    tries
}

/// Goes from one entry to the next until an answer is good.
#[derive(Debug)]
pub struct Tries {
    left: std::vec::IntoIter<usize>,
    pub errors: Vec<AiError>,
}

impl Tries {
    pub fn new(plan: Vec<usize>) -> Self {
        Tries {
            left: plan.into_iter(),
            errors: Vec::new(),
        }
    }

    /// The next entry, and whether more are left after it.
    pub fn next(&mut self) -> Option<(usize, bool)> {
        let entry = self.left.next()?;
        Some((entry, self.left.len() > 0))
    }

    pub fn failed(&mut self, error: AiError) {
        // Another AI can't help with these.
        if matches!(error.kind, Kind::Photo | Kind::Stopped) {
            self.errors.clear();
            self.stop();
        }
        self.errors.push(error);
    }

    pub fn stop(&mut self) {
        self.left = Vec::new().into_iter();
    }
}

/// Which reason to show when all failed. A model on this computer gives its own.
pub fn shown(own: bool, vague: &[bool]) -> usize {
    let last = vague.len().saturating_sub(1);
    if own {
        0
    } else if vague.len() > 2 {
        vague.iter().rposition(|vague| !vague).unwrap_or(last)
    } else {
        last
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::Value;

    fn examples() -> Value {
        let file = std::fs::read(concat!(
            env!("CARGO_MANIFEST_DIR"),
            "/../../../shared/ai-backups/examples.json"
        ))
        .unwrap();
        serde_json::from_slice(&file).unwrap()
    }

    #[test]
    fn plans_follow_the_shared_examples() {
        for case in examples()["plans"].as_array().unwrap() {
            let entry = |row: &Value| {
                let text = |at: usize| row[at].as_str().unwrap().to_owned();
                let listed = |name: &str| {
                    case[name]
                        .as_array()
                        .is_some_and(|list| list.contains(&row[0]))
                };
                Entry {
                    same: (text(0), text(1), text(2)),
                    broken: listed("noKey")
                        || listed("notHere")
                        || listed("unknown")
                        || (text(0) == "custom" && text(2).is_empty()),
                    photo_limit: case["limits"][text(0)]
                        .as_u64()
                        .map(|limit| usize::try_from(limit).unwrap()),
                }
            };
            let mut entries = vec![entry(&case["primary"])];
            entries.extend(case["backups"].as_array().unwrap().iter().map(entry));
            let photos = usize::try_from(case["photos"].as_u64().unwrap()).unwrap();
            assert_eq!(
                serde_json::json!(plan(&entries, photos)),
                case["tries"],
                "{}",
                case["name"]
            );
        }
    }

    #[test]
    fn runs_and_reasons_follow_the_shared_examples() {
        let examples = examples();
        for case in examples["runs"].as_array().unwrap() {
            let answers = case["answers"].as_array().unwrap();
            let mut tries = Tries::new((0..answers.len()).collect());
            let (mut tried, mut name) = (0, "failed");
            while let Some((at, _)) = tries.next() {
                tried += 1;
                match answers[at].as_str().unwrap() {
                    "good" => {
                        name = "good";
                        break;
                    }
                    "failure" => tries.failed(Kind::RateLimit.into()),
                    "bad" => tries.failed(Kind::Unreadable.into()),
                    "cancel" => tries.failed(Kind::Stopped.into()),
                    "photo" => tries.failed(Kind::Photo.into()),
                    other => panic!("{other}"),
                }
            }
            let name = match tries.errors.first().map(|error| error.kind) {
                Some(Kind::Stopped) => "cancelled",
                Some(Kind::Photo) => "photo",
                _ => name,
            };
            assert_eq!(
                (name, tried),
                (
                    case["result"].as_str().unwrap(),
                    case["tried"].as_u64().unwrap()
                ),
                "{}",
                case["name"]
            );
        }
        for case in examples["reasons"].as_array().unwrap() {
            let vague: Vec<bool> = case["vague"]
                .as_array()
                .unwrap()
                .iter()
                .filter_map(Value::as_bool)
                .collect();
            assert_eq!(
                shown(case["onPhone"] == true, &vague) as u64,
                case["shown"].as_u64().unwrap(),
                "{case}"
            );
        }
    }
}
