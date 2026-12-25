//! What several answers and screens need from the diary.
use std::ops::Range;

use chrono::NaiveDate;
use fud_types::{Value, fail, json, t};

use crate::{
    days::{self, Now},
    model::{Food, Record},
    parse::{num, tenth},
    store::{Data, Stop},
};

pub const DAYS_AHEAD: i64 = 14;

#[derive(Clone, Copy, Debug, Default)]
pub struct Totals {
    pub calories: i64,
    pub protein: f64,
    pub carbs: f64,
    pub fat: f64,
    pub count: usize,
}

impl Totals {
    pub fn of(foods: &[Food]) -> Totals {
        let mut totals = Totals {
            count: foods.len(),
            ..Totals::default()
        };
        for food in foods {
            totals.add(food);
        }
        totals
    }

    pub fn add(&mut self, food: &Food) {
        self.calories += food.calories;
        self.protein += food.protein;
        self.carbs += food.carbs;
        self.fat += food.fat;
    }
}

/// The part of a list sorted by time that lies on the days given, both included.
pub fn span<T: Record>(list: &[T], from: NaiveDate, to: NaiveDate) -> &[T] {
    let (start, end) = (days::start(from), days::start(days::add(to, 1)));
    let range: Range<usize> =
        list.partition_point(|it| it.order() < start)..list.partition_point(|it| it.order() < end);
    if range.start < range.end {
        &list[range]
    } else {
        &[]
    }
}

pub fn no(code: &str, message: impl Into<String>) -> Stop {
    Stop::Answer(fail(code, message))
}

pub fn invalid(message: impl Into<String>) -> Stop {
    no("invalid_arguments", message)
}

pub fn not_found(message: impl Into<String>) -> Stop {
    no("not_found", message)
}

pub fn unsupported(message: impl Into<String>) -> Stop {
    no("unsupported", message)
}

pub fn beyond_planning() -> Stop {
    invalid(t!(
        "Food can be planned up to {DAYS_AHEAD} days after today."
    ))
}

impl Data {
    pub fn foods_on(&self, day: NaiveDate) -> &[Food] {
        span(&self.foods, day, day)
    }

    /// Everything up to and including today: what lies later is planned, not eaten.
    pub fn eaten(&self, today: NaiveDate) -> &[Food] {
        let end = days::start(days::add(today, 1));
        &self.foods[..self.foods.partition_point(|food| food.at < end)]
    }

    pub fn water_on(&self, day: NaiveDate) -> i64 {
        span(&self.water, day, day)
            .iter()
            .map(|water| water.ml)
            .sum()
    }

    pub fn is_favorite(&self, food: &Food) -> bool {
        let key = food.key();
        self.favorites
            .iter()
            .any(|favorite| favorite.0.food.key() == key)
    }

    /// Days in a row with food, up to `day`.
    pub fn streak_to(&self, day: NaiveDate) -> i64 {
        let mut next = day;
        let mut count = 0;
        for food in self.eaten(day).iter().rev() {
            if food.day == next {
                count += 1;
                next = days::add(next, -1);
            } else if food.day < next {
                return count;
            }
        }
        for older in self.older_days.iter().rev() {
            if *older == next {
                count += 1;
                next = days::add(next, -1);
            } else if *older < next {
                break;
            }
        }
        count
    }

    /// Before the first food of the day the run up to yesterday still stands.
    pub fn streak(&self, today: NaiveDate) -> (i64, bool) {
        match self.streak_to(today) {
            0 => (self.streak_to(days::add(today, -1)), false),
            count => (count, true),
        }
    }

    pub fn body_weight(&self) -> f64 {
        self.weights
            .last()
            .map_or_else(|| self.profile().weight_kg, |weight| weight.kg)
    }

    pub fn totals_answer(&self, day: NaiveDate, now: &Now) -> Value {
        let totals = Totals::of(self.foods_on(day));
        let mut answer = json!({
            "date": days::iso(day), "calories": totals.calories, "protein_g": num(tenth(totals.protein)),
            "carbs_g": num(tenth(totals.carbs)), "fat_g": num(tenth(totals.fat)), "foods_logged": totals.count,
        });
        if day > now.date_naive() {
            answer["planned"] = true.into();
            return answer;
        }
        if self.on("water_tracking") {
            answer["water_ml"] = self.water_on(day).into();
        }
        if self.on("workout_diary")
            && let Some(burned) = self.burned_on(day)
        {
            answer["workout_calories_burned"] = burned.into();
        }
        answer
    }
}

pub fn food_answer(food: &Food) -> Value {
    json!({
        "entry_id": food.id, "name": food.name, "calories": food.calories, "protein_g": num(tenth(food.protein)),
        "carbs_g": num(tenth(food.carbs)), "fat_g": num(tenth(food.fat)), "serving": food.serving_text(),
        "meal": food.meal, "date": days::iso(food.day), "time": days::clock(food.at),
    })
}
