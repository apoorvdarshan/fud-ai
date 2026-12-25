//! One finished week next to the week before it (shared/weekly-recap).
use std::collections::BTreeMap;

use chrono::NaiveDate;
use fud_types::{Value, json, t};

use crate::{
    days,
    diary::span,
    goals::Macro,
    parse::{num, tenth},
    store::Data,
};

pub struct Diary {
    /// Day, kcal, protein.
    pub foods: Vec<(NaiveDate, i64, f64)>,
    pub workouts: Vec<(NaiveDate, Option<i64>)>,
    /// In order of time.
    pub weights: Vec<(NaiveDate, f64)>,
    pub calorie_goal: i64,
    pub protein_goal: i64,
}

#[derive(Debug, Default, PartialEq)]
pub struct Week {
    pub logged: i64,
    pub on_target: i64,
    pub protein: i64,
    pub average: Option<i64>,
    pub workouts: i64,
    pub burn: i64,
    pub weigh_ins: i64,
    pub change: Option<f64>,
    pub streak: i64,
}

#[derive(Debug, PartialEq)]
pub enum Highlight {
    EveryDay,
    Streak(i64),
    Workouts(i64),
    OnTarget(i64),
    Protein(i64),
    Average,
    Logged(i64),
}

/// The first day of the last week that has fully passed, or of one `offset` weeks earlier.
pub fn week_start(today: NaiveDate, offset: i64, monday: bool) -> NaiveDate {
    let weekday = days::weekday(today);
    let back = if monday { weekday - 1 } else { weekday % 7 };
    days::add(today, -back - 7 * (offset.max(0) + 1))
}

fn on_target(kcal: i64, goal: i64) -> bool {
    goal > 0 && (kcal - goal).abs() * 10 <= goal
}

pub fn week(diary: &Diary, start: NaiveDate) -> Week {
    let days: Vec<NaiveDate> = (0..7).map(|index| days::add(start, index)).collect();
    let mut eaten = BTreeMap::<NaiveDate, (i64, f64)>::new();
    for (day, kcal, protein) in diary.foods.iter().filter(|food| days.contains(&food.0)) {
        let sum = eaten.entry(*day).or_default();
        *sum = (sum.0 + kcal, sum.1 + protein);
    }
    let mut burns = BTreeMap::<NaiveDate, i64>::new();
    for (day, burn) in diary
        .workouts
        .iter()
        .filter(|workout| days.contains(&workout.0))
    {
        let most = burns.entry(*day).or_default();
        *most = (*most).max(burn.unwrap_or(0));
    }
    let weights: Vec<f64> = diary
        .weights
        .iter()
        .filter(|weight| days.contains(&weight.0))
        .map(|weight| weight.1)
        .collect();
    let (mut run, mut streak) = (0, 0);
    for day in &days {
        run = if eaten.contains_key(day) { run + 1 } else { 0 };
        streak = streak.max(run);
    }
    let count =
        |test: &dyn Fn(&(i64, f64)) -> bool| eaten.values().filter(|day| test(day)).count() as i64;
    let sum: i64 = eaten.values().map(|day| day.0).sum();
    Week {
        logged: eaten.len() as i64,
        on_target: count(&|day| on_target(day.0, diary.calorie_goal)),
        protein: count(&|day| {
            diary.protein_goal > 0 && (day.1 + 0.5).floor() as i64 >= diary.protein_goal
        }),
        average: (!eaten.is_empty())
            .then(|| (sum as f64 / eaten.len() as f64 + 0.5).floor() as i64),
        workouts: burns.len() as i64,
        burn: burns.values().sum(),
        weigh_ins: weights.len() as i64,
        change: (weights.len() >= 2).then(|| weights[weights.len() - 1] - weights[0]),
        streak,
    }
}

pub fn highlights(now: &Week, before: &Week, goal: i64) -> Vec<Highlight> {
    let mut list = Vec::new();
    if now.logged == 7 {
        list.push(Highlight::EveryDay);
    } else if now.streak >= 3 {
        list.push(Highlight::Streak(now.streak));
    }
    for (now, before, make) in [
        (
            now.workouts,
            before.workouts,
            Highlight::Workouts as fn(i64) -> Highlight,
        ),
        (now.on_target, before.on_target, Highlight::OnTarget),
        (now.protein, before.protein, Highlight::Protein),
    ] {
        if now > before {
            list.push(make(now - before));
        }
    }
    if now.logged >= 3 && now.average.is_some_and(|average| on_target(average, goal)) {
        list.push(Highlight::Average);
    }
    if now.logged > before.logged && now.logged < 7 {
        list.push(Highlight::Logged(now.logged - before.logged));
    }
    list.truncate(3);
    list
}

fn text(highlight: &Highlight) -> String {
    match highlight {
        Highlight::EveryDay => t!("You logged food every day"),
        Highlight::Streak(days) => t!("You logged food {days} days in a row"),
        Highlight::Workouts(1) => t!("1 more workout day than the week before"),
        Highlight::Workouts(more) => t!("{more} more workout days than the week before"),
        Highlight::OnTarget(1) => t!("1 more day on your calorie target"),
        Highlight::OnTarget(more) => t!("{more} more days on your calorie target"),
        Highlight::Protein(1) => t!("1 more day at your protein goal"),
        Highlight::Protein(more) => t!("{more} more days at your protein goal"),
        Highlight::Average => t!("Your average calories were on target"),
        Highlight::Logged(1) => t!("1 more day with food logged"),
        Highlight::Logged(more) => t!("{more} more days with food logged"),
    }
}

/// Null while neither week has anything in it.
pub fn view(data: &Data, today: NaiveDate) -> Value {
    let start = week_start(today, 0, data.on("week_starts_monday"));
    let before = days::add(start, -7);
    let end = days::add(start, 6);
    let profile = data.profile();
    let (from_id, to_id) = (days::iso(before), days::iso(end));
    let plans = data
        .workouts
        .iter()
        .filter(|plan| plan.id >= from_id && plan.id <= to_id && crate::workouts::done(plan));
    let diary = Diary {
        foods: span(&data.foods, before, end)
            .iter()
            .map(|food| (food.day, food.calories, food.protein))
            .collect(),
        workouts: plans
            .filter_map(|plan| Some((days::parse(&plan.id)?, data.plan_burn(plan))))
            .collect(),
        weights: span(&data.weights, before, end)
            .iter()
            .map(|weight| (weight.day, weight.kg))
            .collect(),
        calorie_goal: profile.calories(today),
        protein_goal: profile.grams(Macro::Protein, today),
    };
    let (now, earlier) = (week(&diary, start), week(&diary, before));
    if now.logged + now.workouts + now.weigh_ins == 0 {
        return Value::Null;
    }
    let row = |week: &Week| {
        json!({
            "loggedDays": week.logged, "averageCalories": week.average, "calorieTargetDays": week.on_target, "proteinGoalDays": week.protein,
            "workouts": week.workouts, "caloriesBurned": week.burn, "weighIns": week.weigh_ins,
            "weightChangeKg": week.change.map(|kg| num(tenth(kg))), "streak": week.streak,
        })
    };
    json!({
        "from": days::iso(start), "to": days::iso(end), "week": row(&now), "previous": row(&earlier),
        "highlights": highlights(&now, &earlier, diary.calorie_goal).iter().map(text).collect::<Vec<_>>(),
    })
}
