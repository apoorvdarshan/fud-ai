//! Calorie and macro targets (shared/nutrition-goals).
use chrono::NaiveDate;

use crate::{days, model::Profile};

pub const KCAL_PER_KG: f64 = 7700.0;
pub const MACROS: [Macro; 3] = [Macro::Protein, Macro::Carbs, Macro::Fat];

pub const ACTIVITIES: [(&str, &str, &str, f64, f64); 6] = [
    (
        "sedentary",
        "Sedentary",
        "Mostly seated; little or no planned exercise. Under 5,000 steps a day.",
        1.2,
        0.8,
    ),
    (
        "light",
        "Light",
        "Mostly seated; light exercise 1–3 days a week. 5,000–7,499 steps a day.",
        1.375,
        1.2,
    ),
    (
        "moderate",
        "Moderate",
        "Gym, cardio or sport 3–5 days a week. 7,500–9,999 steps a day.",
        1.465,
        1.6,
    ),
    (
        "active",
        "Active",
        "Training most days, or a job on your feet. 10,000–12,499 steps a day.",
        1.55,
        1.8,
    ),
    (
        "veryActive",
        "Very Active",
        "Hard training 6–7 days a week, or demanding physical work. 12,500–14,999 steps a day.",
        1.725,
        2.0,
    ),
    (
        "extraActive",
        "Extra Active",
        "Competitive sport, training twice a day, or heavy manual work plus training. 15,000+ steps a day.",
        1.9,
        2.2,
    ),
];

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Macro {
    Protein,
    Carbs,
    Fat,
}

impl Macro {
    pub fn name(self) -> &'static str {
        match self {
            Macro::Protein => "protein",
            Macro::Carbs => "carbs",
            Macro::Fat => "fat",
        }
    }

    pub fn from_name(name: &str) -> Option<Macro> {
        MACROS.into_iter().find(|one| one.name() == name)
    }

    pub fn kcal(self) -> i64 {
        if self == Macro::Fat { 9 } else { 4 }
    }
}

fn activity(name: &str) -> (f64, f64) {
    let found = ACTIVITIES
        .iter()
        .find(|level| level.0 == name)
        .unwrap_or(&ACTIVITIES[2]);
    (found.3, found.4)
}

impl Profile {
    pub fn age(&self, today: NaiveDate) -> i64 {
        days::parse(&self.birthday).map_or(25, |birthday| days::age(birthday, today))
    }

    pub fn factor(&self) -> f64 {
        activity(&self.activity).0
    }

    pub fn bmr(&self, today: NaiveDate) -> f64 {
        if let Some(fat) = self.body_fat {
            return 370.0 + 21.6 * (1.0 - fat) * self.weight_kg;
        }
        let base =
            10.0 * self.weight_kg + 6.25 * self.height_cm - 5.0 * self.age(today) as f64 - 161.0;
        if self.sex == "male" {
            base + 166.0
        } else {
            base
        }
    }

    pub fn tdee(&self, today: NaiveDate) -> f64 {
        self.bmr(today) * self.factor()
    }

    pub fn adjustment(&self) -> i64 {
        let daily = (self.weekly_change_kg.unwrap_or(0.5) * KCAL_PER_KG / 7.0) as i64;
        match self.goal.as_str() {
            "lose" => -daily,
            "gain" => daily,
            _ => 0,
        }
    }

    pub fn daily_calories(&self, today: NaiveDate) -> i64 {
        self.tdee(today) as i64 + self.adjustment()
    }

    fn formula(&self, one: Macro, today: NaiveDate) -> i64 {
        let boost = if self.goal == "lose" { 0.2 } else { 0.0 };
        let protein = ((activity(&self.activity).1 + boost) * self.weight_kg) as i64;
        let fat = (0.6 * self.weight_kg) as i64;
        match one {
            Macro::Protein => protein,
            Macro::Fat => fat,
            Macro::Carbs => ((self.daily_calories(today) - protein * 4 - fat * 9) / 4).max(0),
        }
    }

    pub fn formula_grams(&self, one: Macro, today: NaiveDate) -> i64 {
        self.formula(one, today)
    }

    pub fn custom(&self, one: Macro) -> Option<i64> {
        match one {
            Macro::Protein => self.custom_protein,
            Macro::Carbs => self.custom_carbs,
            Macro::Fat => self.custom_fat,
        }
    }

    fn set_custom(&mut self, one: Macro, grams: Option<i64>) {
        let grams = grams.map(|grams| grams.max(0));
        match one {
            Macro::Protein => self.custom_protein = grams,
            Macro::Carbs => self.custom_carbs = grams,
            Macro::Fat => self.custom_fat = grams,
        }
    }

    pub fn calories(&self, today: NaiveDate) -> i64 {
        self.custom_calories
            .unwrap_or_else(|| self.daily_calories(today))
    }

    /// Grams to follow: the person's own, or a share of the calories that are left.
    pub fn grams(&self, one: Macro, today: NaiveDate) -> i64 {
        if let Some(grams) = self.custom(one) {
            return grams;
        }
        let pinned: i64 = MACROS
            .iter()
            .filter_map(|m| self.custom(*m).map(|grams| grams * m.kcal()))
            .sum();
        let remaining = (self.calories(today) - pinned).max(0);
        let free: Vec<Macro> = MACROS
            .into_iter()
            .filter(|m| self.custom(*m).is_none())
            .collect();
        if free.len() == 1 {
            return remaining / one.kcal();
        }
        let total: i64 = free
            .iter()
            .map(|m| self.formula(*m, today) * m.kcal())
            .sum();
        if total <= 0 {
            return self.formula(one, today);
        }
        remaining * self.formula(one, today) * one.kcal() / total / one.kcal()
    }

    pub fn is_locked(&self, one: Macro) -> bool {
        self.locked.iter().any(|name| name == one.name())
    }

    /// At most two macros can be locked, so one stays free to balance.
    pub fn set_locked(&mut self, one: Macro, on: bool) -> bool {
        if on == self.is_locked(one) {
            return true;
        }
        if on && self.locked.len() >= 2 {
            return false;
        }
        if on {
            self.locked.push(one.name().into());
        } else {
            self.locked.retain(|name| name != one.name());
        }
        true
    }

    /// Turns the values shown now into the person's own, so an edit changes only what it should.
    fn materialize(&mut self, today: NaiveDate) {
        let grams = MACROS.map(|one| self.grams(one, today));
        self.custom_calories = Some(self.calories(today));
        for (one, grams) in MACROS.into_iter().zip(grams) {
            self.set_custom(one, Some(grams));
        }
    }

    fn total(&self, today: NaiveDate) -> i64 {
        MACROS
            .iter()
            .map(|one| self.grams(*one, today) * one.kcal())
            .sum()
    }

    fn distribute(&mut self, target: i64, among: &[Macro], today: NaiveDate) {
        let target = target.max(0);
        let weights: Vec<f64> = among
            .iter()
            .map(|one| {
                let current = self.grams(*one, today) * one.kcal();
                (if current > 0 {
                    current
                } else {
                    (self.formula(*one, today) * one.kcal()).max(1)
                }) as f64
            })
            .collect();
        let total: f64 = weights.iter().sum();
        let mut assigned = 0;
        for (index, one) in among.iter().enumerate() {
            let kcal = if index + 1 == among.len() {
                (target - assigned).max(0) as f64
            } else {
                target as f64 * weights[index] / total
            };
            let grams = (kcal / one.kcal() as f64).round() as i64;
            self.set_custom(*one, Some(grams));
            assigned += grams * one.kcal();
        }
    }

    pub fn edit_calories(&mut self, calories: i64, today: NaiveDate) {
        self.materialize(today);
        let target = calories.max(0);
        let (locked, free): (Vec<Macro>, Vec<Macro>) =
            MACROS.into_iter().partition(|one| self.is_locked(*one));
        let held: i64 = locked
            .iter()
            .map(|one| self.grams(*one, today) * one.kcal())
            .sum();
        self.distribute(target - held, &free, today);
        self.custom_calories = Some(target);
    }

    /// False when nothing else may give way.
    pub fn edit_macro(&mut self, one: Macro, grams: i64, today: NaiveDate) -> bool {
        let others = || MACROS.into_iter().filter(move |other| *other != one);
        let absorbers: Vec<Macro> = others().filter(|other| !self.is_locked(*other)).collect();
        if self.calories_locked && absorbers.is_empty() {
            return false;
        }
        self.materialize(today);
        let grams = grams.max(0);
        if !self.calories_locked {
            self.set_custom(one, Some(grams));
            self.custom_calories = Some(self.total(today));
            return true;
        }
        let held: i64 = others()
            .filter(|other| self.is_locked(*other))
            .map(|other| self.grams(other, today) * other.kcal())
            .sum();
        let available = (self.calories(today) - held).max(0);
        let kcal = (grams * one.kcal()).min(available);
        self.set_custom(one, Some(kcal / one.kcal()));
        self.distribute(available - kcal, &absorbers, today);
        true
    }

    pub fn reset_macro(&mut self, one: Macro, today: NaiveDate) {
        self.materialize(today);
        self.set_locked(one, false);
        let others: i64 = MACROS
            .iter()
            .filter(|other| **other != one)
            .map(|other| self.grams(*other, today) * other.kcal())
            .sum();
        self.set_custom(
            one,
            Some((self.calories(today) - others).max(0) / one.kcal()),
        );
    }

    pub fn reset_calories(&mut self, today: NaiveDate) {
        self.materialize(today);
        self.calories_locked = false;
        self.custom_calories = Some(self.total(today));
    }

    /// New targets around `maintenance` (from the logs), or from the formula alone.
    pub fn recalculate(&mut self, maintenance: Option<i64>, today: NaiveDate) {
        self.plan_maintenance = maintenance;
        self.plan_from_logs = maintenance.map(|_| true);
        self.custom_protein = None;
        self.custom_carbs = None;
        self.custom_fat = None;
        self.calories_locked = false;
        self.locked.clear();
        self.custom_calories = Some(match maintenance {
            Some(maintenance) => (maintenance + self.adjustment()).clamp(800, 6000),
            None => self.daily_calories(today),
        });
    }
}
