//! The wording both phone apps send (`shared/ai-prompts`). `assets/ai_prompts.json` is a copy of
//! the one in `ios/calorietracker/Resources/SharedAI`.
use std::{collections::HashMap, sync::LazyLock};

use serde::Deserialize;

static TEMPLATES: LazyLock<HashMap<String, String>> = LazyLock::new(|| {
    #[derive(Deserialize)]
    struct File {
        templates: HashMap<String, Vec<String>>,
    }
    let file: File = serde_json::from_str(include_str!("../assets/ai_prompts.json"))
        .expect("the bundled prompts are valid");
    file.templates
        .into_iter()
        .map(|(name, lines)| (name, lines.join("\n")))
        .collect()
});

/// Fills a template. Values go in as they are and are never searched for slots.
pub fn text(name: &str, values: &[(&str, &str)]) -> String {
    let mut result = String::new();
    let mut rest = TEMPLATES.get(name).map_or("", String::as_str);
    while let Some((before, after)) = rest.split_once("{{") {
        let (slot, after) = after.split_once("}}").unwrap_or((after, ""));
        result.push_str(before);
        match slot.strip_prefix("> ") {
            Some(other) => result.push_str(&text(other, values)),
            None => {
                let value = values.iter().find(|(name, _)| *name == slot);
                debug_assert!(value.is_some(), "{name} needs {slot}");
                result.push_str(value.map_or("", |(_, value)| value));
            }
        }
        rest = after;
    }
    result + rest
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn every_template_matches_the_shared_examples() {
        let file = std::fs::read(concat!(
            env!("CARGO_MANIFEST_DIR"),
            "/../../../shared/ai-prompts/examples.json"
        ))
        .unwrap();
        let examples: serde_json::Value = serde_json::from_slice(&file).unwrap();
        let cases = examples["cases"].as_array().unwrap();
        assert!(cases.len() >= TEMPLATES.len());
        for case in cases {
            let samples: Vec<(&str, &str)> = case["values"]
                .as_object()
                .unwrap()
                .iter()
                .map(|(name, value)| (name.as_str(), value.as_str().unwrap()))
                .collect();
            let expected: Vec<&str> = case["expected"]
                .as_array()
                .unwrap()
                .iter()
                .filter_map(|line| line.as_str())
                .collect();
            assert_eq!(
                text(case["template"].as_str().unwrap(), &samples),
                expected.join("\n"),
                "{}",
                case["template"]
            );
        }
    }
}
