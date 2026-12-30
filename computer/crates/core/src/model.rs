//! What the diary keeps.
use chrono::NaiveDate;
use serde::{Deserialize, Serialize, de::DeserializeOwned};
use serde_json::Value;

use crate::{
    days,
    nutrients::{self, Amounts},
};

pub const MEALS: [&str; 4] = ["breakfast", "lunch", "dinner", "snack"];
pub const SOURCES: [&str; 5] = [
    "snapFood",
    "nutritionLabel",
    "barcode",
    "textInput",
    "manual",
];

pub fn new_id() -> String {
    uuid::Uuid::new_v4().to_string().to_uppercase()
}

/// Something with an id that is one row of the diary file.
pub trait Record: Serialize + DeserializeOwned + Clone {
    const KIND: &'static str;
    fn id(&self) -> &str;
    fn list(data: &crate::store::Data) -> &Vec<Self>;
    fn list_mut(data: &mut crate::store::Data) -> &mut Vec<Self>;
    /// Lists are kept in this order.
    fn order(&self) -> i64;
    fn prepare(&mut self) {}
}

macro_rules! record {
    ($type:ty, $kind:literal, $list:ident, $id:ident, |$it:ident| $order:expr $(, prepare: $prepare:expr)?) => {
        impl Record for $type {
            const KIND: &'static str = $kind;
            fn id(&self) -> &str {
                &self.$id
            }
            fn list(data: &crate::store::Data) -> &Vec<Self> {
                &data.$list
            }
            fn list_mut(data: &mut crate::store::Data) -> &mut Vec<Self> {
                &mut data.$list
            }
            fn order(&self) -> i64 {
                let $it = self;
                $order
            }
            $(fn prepare(&mut self) {
                let prepare: fn(&mut Self) = $prepare;
                prepare(self);
            })?
        }
    };
}

fn is_empty<T>(list: &[T]) -> bool {
    list.is_empty()
}

fn is_false(value: &bool) -> bool {
    !value
}

#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct ServingUnit {
    pub unit: String,
    pub grams: f64,
}

#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Ingredient {
    pub name: String,
    pub grams: f64,
    pub calories: i64,
    pub protein: f64,
    pub carbs: f64,
    pub fat: f64,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub emoji: Option<String>,
}

#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Food {
    pub id: String,
    pub at: i64,
    pub name: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub brand: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub emoji: Option<String>,
    pub calories: i64,
    pub protein: f64,
    pub carbs: f64,
    pub fat: f64,
    pub meal: String,
    pub source: String,
    #[serde(skip_serializing_if = "Amounts::is_empty")]
    pub nutrients: Amounts,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub grams: Option<f64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub unit: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub quantity: Option<f64>,
    #[serde(skip_serializing_if = "is_empty")]
    pub units: Vec<ServingUnit>,
    #[serde(skip_serializing_if = "is_empty")]
    pub ingredients: Vec<Ingredient>,
    #[serde(skip_serializing_if = "is_empty")]
    pub photos: Vec<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub note: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub barcode: Option<String>,
    #[serde(skip_serializing_if = "is_empty")]
    pub allergens: Vec<String>,
    /// The repeating food that logged it.
    #[serde(skip_serializing_if = "Option::is_none")]
    pub repeating: Option<String>,
    #[serde(skip)]
    pub day: NaiveDate,
}
record!(Food, "food", foods, id, |food| food.at, prepare: |food| {
    food.day = days::day_of(food.at);
    if food.meal.is_empty() {
        food.meal = "other".into();
    }
});

impl Food {
    pub fn key(&self) -> String {
        format!("{}|{}", self.name.to_lowercase(), self.calories)
    }

    pub fn amount(&self, key: &str) -> Option<f64> {
        self.nutrients.get(key).copied()
    }

    /// The same food as a new entry.
    pub fn logged_again(&self, at: i64, meal: &str) -> Food {
        Food {
            id: new_id(),
            at,
            meal: meal.into(),
            repeating: None,
            day: days::day_of(at),
            ..self.clone()
        }
    }

    pub fn scale(&mut self, factor: f64) {
        if factor == 1.0 {
            return;
        }
        self.calories = (self.calories as f64 * factor).round() as i64;
        self.protein *= factor;
        self.carbs *= factor;
        self.fat *= factor;
        self.nutrients = nutrients::scaled(&self.nutrients, factor);
        self.grams = self.grams.map(|grams| grams * factor);
        self.quantity = self.quantity.map(|quantity| quantity * factor);
        for item in &mut self.ingredients {
            item.grams *= factor;
            item.calories = (item.calories as f64 * factor).round() as i64;
            item.protein *= factor;
            item.carbs *= factor;
            item.fat *= factor;
        }
    }

    pub fn serving_text(&self) -> String {
        let grams = self.grams.filter(|grams| *grams > 0.0);
        let unit = self
            .unit
            .as_deref()
            .map(str::trim)
            .filter(|unit| !unit.is_empty());
        if let (Some(unit), Some(quantity)) =
            (unit, self.quantity.filter(|quantity| *quantity > 0.0))
        {
            let amount = format!("{} {unit}", quantity_text(quantity));
            return match grams {
                Some(grams) if !is_gram(unit) => {
                    format!("{amount} ({} g)", crate::parse::amount_text(grams))
                }
                _ => amount,
            };
        }
        grams.map_or_else(
            || "1 serving".into(),
            |grams| format!("{} g", crate::parse::amount_text(grams)),
        )
    }
}

pub fn is_gram(unit: &str) -> bool {
    ["g", "gram", "grams"].contains(&unit.trim().to_lowercase().as_str())
}

pub fn quantity_text(value: f64) -> String {
    let text = format!("{value:.2}");
    text.trim_end_matches('0').trim_end_matches('.').to_string()
}

/// A food kept as a favorite or a saved meal.
#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Saved {
    pub id: String,
    pub added: i64,
    pub food: Food,
}

#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(default)]
pub struct Favorite(pub Saved);
impl Record for Favorite {
    const KIND: &'static str = "favorite";
    fn id(&self) -> &str {
        &self.0.id
    }
    fn list(data: &crate::store::Data) -> &Vec<Self> {
        &data.favorites
    }
    fn list_mut(data: &mut crate::store::Data) -> &mut Vec<Self> {
        &mut data.favorites
    }
    fn order(&self) -> i64 {
        self.0.added
    }
    fn prepare(&mut self) {
        self.0.food.prepare();
    }
}
record!(Saved, "meal", meals, id, |saved| saved.added, prepare: |saved| saved.food.prepare());

#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(default)]
pub struct Water {
    pub id: String,
    pub at: i64,
    pub ml: i64,
    #[serde(skip)]
    pub day: NaiveDate,
}
record!(Water, "water", water, id, |water| water.at, prepare: |water| water.day = days::day_of(water.at));

/// A weight in kg or a body fat share from 0 to 1.
#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(default)]
pub struct Weight {
    pub id: String,
    pub at: i64,
    pub kg: f64,
    #[serde(skip)]
    pub day: NaiveDate,
}
record!(Weight, "weight", weights, id, |weight| weight.at, prepare: |weight| weight.day = days::day_of(weight.at));

#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(default)]
pub struct BodyFat {
    pub id: String,
    pub at: i64,
    pub fraction: f64,
    #[serde(skip)]
    pub day: NaiveDate,
}
record!(BodyFat, "body_fat", body_fat, id, |fat| fat.at, prepare: |fat| fat.day = days::day_of(fat.at));

pub const SITES: [(&str, &str); 8] = [
    ("neck", "Neck"),
    ("waist", "Waist"),
    ("hips", "Hips"),
    ("chest", "Chest"),
    ("upperArm", "Upper Arm"),
    ("thigh", "Thigh"),
    ("calf", "Calf"),
    ("wrist", "Wrist"),
];

#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(default)]
pub struct Measurement {
    pub id: String,
    pub at: i64,
    /// Site → cm.
    pub sites: std::collections::BTreeMap<String, f64>,
    #[serde(skip)]
    pub day: NaiveDate,
}
record!(Measurement, "measurement", measurements, id, |it| it.at, prepare: |it| it.day = days::day_of(it.at));

impl Measurement {
    pub fn cm(&self, site: &str) -> Option<f64> {
        self.sites.get(site).copied()
    }

    pub fn waist_to_hip(&self) -> Option<f64> {
        let hips = self.cm("hips").filter(|hips| *hips > 0.0)?;
        Some(self.cm("waist")? / hips)
    }

    pub fn waist_to_height(&self, height: f64) -> Option<f64> {
        (height > 0.0).then_some(self.cm("waist")? / height)
    }

    /// U.S. Navy estimate in percent.
    pub fn navy_body_fat(&self, female: bool, height: f64) -> Option<f64> {
        let (neck, waist) = (self.cm("neck")?, self.cm("waist")?);
        let inner = if female {
            waist + self.cm("hips")? - neck
        } else {
            waist - neck
        };
        if height <= 0.0 || inner <= 0.0 {
            return None;
        }
        let density = if female {
            1.29579 - 0.35004 * inner.log10() + 0.22100 * height.log10()
        } else {
            1.0324 - 0.19077 * inner.log10() + 0.15456 * height.log10()
        };
        let percent = 495.0 / density - 450.0;
        (2.0..=65.0).contains(&percent).then_some(percent)
    }

    pub fn frame(&self, female: bool, height: f64) -> Option<&'static str> {
        let wrist = self
            .cm("wrist")
            .filter(|wrist| *wrist > 0.0 && height > 0.0)?;
        let (small, medium) = if female { (11.0, 10.1) } else { (10.4, 9.6) };
        let ratio = height / wrist;
        Some(if ratio > small {
            "small"
        } else if ratio >= medium {
            "medium"
        } else {
            "large"
        })
    }
}

#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(default)]
pub struct Fast {
    pub id: String,
    pub start: i64,
    pub end: Option<i64>,
    pub goal: i64,
}
record!(Fast, "fast", fasts, id, |fast| fast.start);

impl Fast {
    pub fn minutes(&self, now: i64) -> i64 {
        (self.end.unwrap_or(now) - self.start).max(0) / 60_000
    }

    pub fn overlaps(&self, other: &Fast) -> bool {
        self.start < other.end.unwrap_or(i64::MAX) && other.start < self.end.unwrap_or(i64::MAX)
    }
}

#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Repeating {
    pub id: String,
    pub food: Food,
    /// 1 = Monday … 7 = Sunday.
    pub weekdays: Vec<i64>,
    pub minute: i64,
    pub paused: bool,
    pub skipped: Vec<String>,
    /// The latest day it was logged on, or counted as logged on.
    pub last: String,
    pub source: Option<String>,
}
record!(Repeating, "repeating", repeating, id, |it| it.minute);

// Workouts

#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Set {
    pub id: String,
    /// As typed, in `unit`.
    pub weight: Option<f64>,
    pub unit: Option<String>,
    pub reps: Option<i64>,
    pub rpe: Option<f64>,
    pub scale: Option<String>,
    /// Ticked off by the person. A set with reps counts as performed, as on the phone.
    #[serde(skip_serializing_if = "Option::is_none")]
    pub done: Option<bool>,
}

impl Set {
    pub fn kg(&self) -> Option<f64> {
        let weight = self.weight?;
        Some(if self.unit.as_deref() == Some("lbs") {
            weight / crate::parse::POUNDS
        } else {
            weight
        })
    }

    pub fn performed(&self) -> bool {
        self.reps.is_some_and(|reps| reps > 0) && self.done != Some(false)
    }
}

#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Exercise {
    pub id: String,
    pub catalog: String,
    pub name: String,
    pub category: String,
    pub equipment: String,
    pub muscles: Vec<String>,
    pub sets: Vec<Set>,
    /// Saved time.
    pub seconds: Option<f64>,
    pub intensity: Option<String>,
    /// Metres (shared/cardio). Only set for an exercise that has a distance.
    #[serde(skip_serializing_if = "Option::is_none")]
    pub distance: Option<f64>,
    /// A running or paused stopwatch: the time before `running`.
    pub elapsed: f64,
    pub running: Option<i64>,
    /// Calories the person gave, instead of the estimate.
    #[serde(skip_serializing_if = "Option::is_none")]
    pub calories: Option<i64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub note: Option<String>,
}

impl Exercise {
    pub fn is_cardio(&self) -> bool {
        self.category.eq_ignore_ascii_case("cardio")
    }

    pub fn has_work(&self) -> bool {
        self.saved_seconds() > 0.0 || (!self.is_cardio() && self.sets.iter().any(Set::performed))
    }

    pub fn saved_seconds(&self) -> f64 {
        self.seconds
            .filter(|seconds| seconds.is_finite() && *seconds > 0.0 && self.running.is_none())
            .unwrap_or(0.0)
    }

    /// `distance_km` as the AI gets it.
    pub fn distance_km(&self) -> Option<f64> {
        self.distance.map(|metres| (metres / 10.0).round() / 100.0)
    }

    pub fn elapsed_seconds(&self, now: i64) -> f64 {
        self.elapsed.max(0.0)
            + self
                .running
                .map_or(0.0, |since| ((now - since) as f64 / 1000.0).max(0.0))
    }
}

/// The workout diary of one day.
#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct DayPlan {
    /// yyyy-MM-dd
    pub id: String,
    pub exercises: Vec<Exercise>,
    pub started: i64,
    pub updated: i64,
}
record!(DayPlan, "workout", workouts, id, |plan| days::parse(
    &plan.id
)
.map_or(0, |day| i64::from(chrono::Datelike::num_days_from_ce(
    &day
))));

/// A named list of exercises to start a day from.
#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Routine {
    pub id: String,
    pub name: String,
    pub exercises: Vec<Exercise>,
    pub created: i64,
}
record!(Routine, "routine", routines, id, |routine| routine.created);

/// An exercise of the library, built in or the person's own.
#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct LibraryItem {
    pub id: String,
    pub name: String,
    pub category: String,
    pub equipment: String,
    pub level: String,
    pub force: String,
    pub mechanic: String,
    pub muscles: Vec<String>,
    pub secondary: Vec<String>,
    pub instructions: Vec<String>,
    /// Paths in the dataset, or none.
    pub images: Vec<String>,
}
record!(LibraryItem, "exercise", exercises, id, |_item| 0);

#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
#[serde(default)]
pub struct Thread {
    pub id: String,
    pub title: String,
    pub at: i64,
    pub messages: Vec<Value>,
}
record!(Thread, "coach", threads, id, |thread| thread.at);

// The person

#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Profile {
    pub name: Option<String>,
    /// `male`, `female`, or `other` for old profiles that never chose.
    pub sex: String,
    /// yyyy-MM-dd
    pub birthday: String,
    pub height_cm: f64,
    pub weight_kg: f64,
    pub activity: String,
    pub goal: String,
    pub body_fat: Option<f64>,
    pub goal_body_fat: Option<f64>,
    pub weekly_change_kg: Option<f64>,
    pub goal_weight_kg: Option<f64>,
    pub custom_calories: Option<i64>,
    pub custom_protein: Option<i64>,
    pub custom_carbs: Option<i64>,
    pub custom_fat: Option<i64>,
    pub calories_locked: bool,
    pub locked: Vec<String>,
    pub plan_maintenance: Option<i64>,
    pub plan_from_logs: Option<bool>,
    pub allergens: Vec<String>,
    #[serde(skip_serializing_if = "is_false")]
    pub trains_elsewhere: bool,
}

impl Default for Profile {
    fn default() -> Self {
        Profile {
            name: None,
            sex: "male".into(),
            birthday: String::new(),
            height_cm: 175.0,
            weight_kg: 70.0,
            activity: "moderate".into(),
            goal: "maintain".into(),
            body_fat: None,
            goal_body_fat: None,
            weekly_change_kg: None,
            goal_weight_kg: None,
            custom_calories: None,
            custom_protein: None,
            custom_carbs: None,
            custom_fat: None,
            calories_locked: false,
            locked: Vec::new(),
            plan_maintenance: None,
            plan_from_logs: None,
            allergens: Vec::new(),
            trains_elsewhere: false,
        }
    }
}
