//! Every setting, with its choices and usual value.
use fud_types::{Value, json, t};

use crate::{parse, store::Data};

pub enum Kind {
    Toggle(bool),
    Choice(&'static str, &'static [(&'static str, &'static str)]),
    /// Usual value, least, most, unit.
    Number(i64, i64, i64, &'static str),
    /// Minutes after midnight.
    Time(i64),
    Json(fn() -> Value),
}

pub struct Setting {
    pub key: &'static str,
    pub label: &'static str,
    pub group: &'static str,
    pub kind: Kind,
}

const fn s(group: &'static str, key: &'static str, label: &'static str, kind: Kind) -> Setting {
    Setting {
        key,
        label,
        group,
        kind,
    }
}

pub struct Theme {
    pub key: &'static str,
    pub name: &'static str,
    pub start: &'static str,
    pub end: &'static str,
}

const fn c(key: &'static str, name: &'static str, start: &'static str, end: &'static str) -> Theme {
    Theme {
        key,
        name,
        start,
        end,
    }
}

pub static THEMES: [Theme; 18] = [
    c("fudPink", "Fud Pink", "#FF375F", "#FF6B8A"),
    c("red", "Red", "#FF3B30", "#FF6961"),
    c("orange", "Orange", "#FF9500", "#FFB340"),
    c("green", "Green", "#34C759", "#62D46F"),
    c("mint", "Mint", "#00C7BE", "#66D4CF"),
    c("teal", "Teal", "#30B0C7", "#64D2FF"),
    c("blue", "Blue", "#0A84FF", "#5EAEFF"),
    c("purple", "Purple", "#AF52DE", "#BF5AF2"),
    c("yellow", "Yellow", "#FFCC00", "#FFD60A"),
    c("coral", "Coral", "#FF7F50", "#FFA382"),
    c("roseGold", "Rose Gold", "#C9807C", "#E8B4B0"),
    c("mochaBrown", "Mocha Brown", "#A2845E", "#C9A57E"),
    c("indigo", "Indigo", "#5856D6", "#7D7AFF"),
    c("lavender", "Lavender", "#B57EDC", "#D0A9F5"),
    c("skyCyan", "Sky Cyan", "#32ADE6", "#70CFFF"),
    c("graphite", "Graphite", "#8E8E93", "#B8B8BE"),
    c("babyPink", "Baby Pink", "#FF8FAB", "#FFB3C6"),
    c("lime", "Lime", "#A0D911", "#C3E956"),
];

const COLORS: &[(&str, &str)] = &[
    ("fudPink", "Fud Pink"),
    ("red", "Red"),
    ("orange", "Orange"),
    ("green", "Green"),
    ("mint", "Mint"),
    ("teal", "Teal"),
    ("blue", "Blue"),
    ("purple", "Purple"),
    ("yellow", "Yellow"),
    ("coral", "Coral"),
    ("roseGold", "Rose Gold"),
    ("mochaBrown", "Mocha Brown"),
    ("indigo", "Indigo"),
    ("lavender", "Lavender"),
    ("skyCyan", "Sky Cyan"),
    ("graphite", "Graphite"),
    ("babyPink", "Baby Pink"),
    ("lime", "Lime"),
];

const APP: &str = "App";
const UNITS: &str = "Units";
const TRACKING: &str = "Tracking";
const MEALS: &str = "Meal Times";
const GOALS: &str = "Goals";
const WORKOUT: &str = "Workout";

pub static ALL: &[Setting] = &[
    s(
        APP,
        "appearance",
        "Appearance",
        Kind::Choice(
            "system",
            &[
                ("system", "System"),
                ("light", "Light"),
                ("dark", "Dark"),
                ("darkGray", "Dark gray"),
            ],
        ),
    ),
    s(
        APP,
        "theme_color",
        "Theme Color",
        Kind::Choice("fudPink", COLORS),
    ),
    s(
        APP,
        "week_starts_monday",
        "Week Starts on Monday",
        Kind::Toggle(true),
    ),
    s(APP, "show_health_age", "Health Age", Kind::Toggle(true)),
    s(
        APP,
        "show_diet_quality",
        "Diet Quality Score",
        Kind::Toggle(true),
    ),
    s(
        APP,
        "diary",
        "Diary",
        Kind::Choice(
            "computer",
            &[("computer", "This Computer"), ("phone", "Phone")],
        ),
    ),
    s(
        UNITS,
        "weight_unit",
        "Weight",
        Kind::Choice("kg", &[("kg", "Kilograms"), ("lb", "Pounds")]),
    ),
    s(
        UNITS,
        "height_unit",
        "Height",
        Kind::Choice("cm", &[("cm", "Centimeters"), ("ftin", "Feet and Inches")]),
    ),
    s(
        UNITS,
        "water_unit",
        "Water",
        Kind::Choice("ml", &[("ml", "Milliliters"), ("oz", "Fluid Ounces")]),
    ),
    s(
        UNITS,
        "energy_unit",
        "Energy Unit",
        Kind::Choice("kcal", &[("kcal", "Calories"), ("kJ", "Kilojoules")]),
    ),
    s(
        TRACKING,
        "water_tracking",
        "Water Tracking",
        Kind::Toggle(false),
    ),
    s(
        TRACKING,
        "water_goal_ml",
        "Daily Water Goal",
        Kind::Number(2000, 250, 10_000, "ml"),
    ),
    s(
        TRACKING,
        "water_presets",
        "Quick Water Amounts",
        Kind::Json(|| json!([250, 500, 750])),
    ),
    s(
        TRACKING,
        "fasting_tracking",
        "Fasting Tracking",
        Kind::Toggle(false),
    ),
    s(
        TRACKING,
        "fasting_goal_minutes",
        "Fasting Goal",
        Kind::Number(960, 60, 10_080, "min"),
    ),
    s(TRACKING, "workout_diary", "Workouts", Kind::Toggle(true)),
    s(MEALS, "breakfast_start", "Breakfast", Kind::Time(300)),
    s(MEALS, "lunch_start", "Lunch", Kind::Time(720)),
    s(MEALS, "dinner_start", "Dinner", Kind::Time(1080)),
    s(MEALS, "snack_start", "Snack", Kind::Time(1380)),
    s(
        GOALS,
        "adaptive_goals",
        "Adaptive Goals",
        Kind::Toggle(false),
    ),
    s(
        GOALS,
        "prefer_grams",
        "Default to Grams",
        Kind::Toggle(false),
    ),
    s(
        WORKOUT,
        "rpe_scale",
        "RPE Scale",
        Kind::Choice(
            "strength",
            &[
                ("strength", "Strength 1–10"),
                ("cr10", "CR10 0–10"),
                ("borg", "Borg 6–20"),
            ],
        ),
    ),
    s(
        WORKOUT,
        "workout_split",
        "Training Split",
        Kind::Choice(
            "fullBody",
            &[
                ("fullBody", "Full body"),
                ("upperLower", "Upper / Lower"),
                ("pushPullLegs", "Push / Pull / Legs"),
                ("broSplit", "Body-part split"),
                ("arnold", "Arnold split"),
                ("pushPull", "Push / Pull"),
                ("antagonistSplit", "Antagonist split"),
                ("hybridSplit", "Hybrid split"),
            ],
        ),
    ),
    s(
        WORKOUT,
        "workout_days",
        "Days a Week",
        Kind::Number(3, 1, 7, ""),
    ),
    s(
        WORKOUT,
        "workout_minutes",
        "Workout Length",
        Kind::Number(60, 5, 300, "min"),
    ),
    s(
        WORKOUT,
        "rest_seconds",
        "Rest Timer",
        Kind::Number(90, 0, 600, "s"),
    ),
    s(
        WORKOUT,
        "workout_muscles",
        "Target Muscles",
        Kind::Json(|| json!([])),
    ),
    s(
        WORKOUT,
        "workout_equipment",
        "Equipment",
        Kind::Json(|| json!([])),
    ),
    s(
        WORKOUT,
        "workout_issues",
        "Injuries or Issues",
        Kind::Json(|| json!([])),
    ),
    s(
        WORKOUT,
        "workout_strength",
        "Strength Numbers",
        Kind::Json(|| json!({})),
    ),
];

pub fn find(key: &str) -> Option<&'static Setting> {
    ALL.iter().find(|setting| setting.key == key)
}

impl Setting {
    pub fn usual(&self) -> Value {
        match &self.kind {
            Kind::Toggle(on) => json!(on),
            Kind::Choice(value, _) => json!(value),
            Kind::Number(value, ..) | Kind::Time(value) => json!(value),
            Kind::Json(make) => make(),
        }
    }

    /// A choice by its name.
    pub fn shown(&self, value: &Value) -> Value {
        match &self.kind {
            Kind::Choice(_, choices) => choices
                .iter()
                .find(|(key, _)| value == key)
                .map_or_else(|| value.clone(), |(_, name)| json!(name)),
            _ => value.clone(),
        }
    }

    /// The value to keep, or what is wrong with it.
    pub fn read(&self, value: &Value) -> Result<Value, String> {
        let label = self.label;
        match &self.kind {
            Kind::Toggle(_) => parse::boolean(value)
                .map(Value::from)
                .ok_or_else(|| t!("{label} needs true or false.")),
            Kind::Choice(_, choices) => {
                let text = parse::string(value).unwrap_or_default();
                let found = choices.iter().find(|(key, name)| {
                    key.eq_ignore_ascii_case(&text) || name.eq_ignore_ascii_case(&text)
                });
                found.map(|(key, _)| json!(key)).ok_or_else(|| {
                    let all: Vec<&str> = choices.iter().map(|(key, _)| *key).collect();
                    t!("{label} must be one of {}.", all.join(", "))
                })
            }
            Kind::Number(_, least, most, _) => match parse::number(value).map(f64::round) {
                Some(number) if number >= *least as f64 && number <= *most as f64 => {
                    Ok(json!(number as i64))
                }
                _ => Err(t!("{label} must be between {least} and {most}.")),
            },
            Kind::Time(_) => {
                let minute = match parse::time(value) {
                    Ok(Some(time)) => Some(i64::from(
                        chrono::Timelike::num_seconds_from_midnight(&time) / 60,
                    )),
                    _ => parse::number(value).map(|number| number as i64),
                };
                minute
                    .filter(|minute| (0..1440).contains(minute))
                    .map(Value::from)
                    .ok_or_else(|| t!("{label} must be a time such as 07:30."))
            }
            Kind::Json(_) => match self.key {
                "water_presets" => {
                    let mut list: Vec<i64> = value
                        .as_array()
                        .into_iter()
                        .flatten()
                        .filter_map(parse::number)
                        .map(|ml| ml.round() as i64)
                        .collect();
                    list.sort_unstable();
                    if list.len() == 3 && list.iter().all(|ml| (1..=5000).contains(ml)) {
                        Ok(json!(list))
                    } else {
                        Err(t!("Give three amounts from 1 to 5,000 ml."))
                    }
                }
                "workout_strength" if value.is_object() => Ok(value.clone()),
                "workout_strength" => Err(t!("{label} can't be read.")),
                _ if value
                    .as_array()
                    .is_some_and(|list| list.iter().all(Value::is_string)) =>
                {
                    Ok(value.clone())
                }
                _ => Err(t!("{label} needs a list.")),
            },
        }
    }
}

impl Data {
    pub fn setting(&self, key: &str) -> Value {
        self.settings
            .get(key)
            .cloned()
            .unwrap_or_else(|| find(key).map_or(Value::Null, Setting::usual))
    }

    pub fn on(&self, key: &str) -> bool {
        self.setting(key).as_bool().unwrap_or(false)
    }

    pub fn int(&self, key: &str) -> i64 {
        self.setting(key).as_i64().unwrap_or(0)
    }

    pub fn word(&self, key: &str) -> String {
        self.setting(key).as_str().unwrap_or_default().into()
    }

    pub fn metric(&self) -> bool {
        self.word("weight_unit") == "kg"
    }

    pub fn theme(&self) -> &'static Theme {
        let color = self.word("theme_color");
        THEMES
            .iter()
            .find(|theme| theme.key == color)
            .unwrap_or(&THEMES[0])
    }

    /// When breakfast, lunch, dinner and snacks start.
    pub fn meal_starts(&self) -> [i64; 4] {
        let starts = [
            "breakfast_start",
            "lunch_start",
            "dinner_start",
            "snack_start",
        ]
        .map(|key| self.int(key));
        if starts.windows(2).all(|pair| pair[0] < pair[1]) {
            starts
        } else {
            [300, 720, 1080, 1380]
        }
    }

    pub fn meal_at(&self, minute: i64) -> &'static str {
        let [breakfast, lunch, dinner, snack] = self.meal_starts();
        match minute {
            minute if minute < breakfast || minute >= snack => "snack",
            minute if minute < lunch => "breakfast",
            minute if minute < dinner => "lunch",
            _ => "dinner",
        }
    }
}
