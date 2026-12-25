//! Maintenance from food and weigh-ins, and the running balance (shared/maintenance).
use chrono::NaiveDate;

use crate::{
    days,
    diary::{Totals, span},
    goals::KCAL_PER_KG,
    model::Profile,
    store::Data,
};

pub const FORMULA_SPREAD: f64 = 0.12;
const WINDOWS: [i64; 4] = [28, 42, 56, 90];
const LOOKBACK: i64 = 90;

/// One finished day of the diary.
#[derive(Clone, Copy, Debug)]
pub struct Day {
    /// 1 is yesterday.
    pub ago: i64,
    pub calories: i64,
    pub complete: bool,
}

#[derive(Clone, Copy, Debug)]
pub struct WeighIn {
    pub ago: i64,
    pub kg: f64,
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Estimate {
    pub calories: i64,
    pub from_data_alone: i64,
    pub margin: i64,
    pub window: i64,
    pub complete_days: usize,
    pub weigh_in_days: usize,
    pub weekly_kg: f64,
}

/// Average reading of each day as (days from the oldest side, kg), in order of time.
pub fn per_day(weights: impl Iterator<Item = WeighIn>, x: impl Fn(i64) -> f64) -> Vec<(f64, f64)> {
    let mut days = std::collections::BTreeMap::<i64, (f64, f64)>::new();
    for weight in weights {
        let day = days.entry(-weight.ago).or_default();
        *day = (day.0 + weight.kg, day.1 + 1.0);
    }
    days.into_iter()
        .map(|(before, (sum, count))| (x(-before), sum / count))
        .collect()
}

/// Least squares: mean x, mean y, slope, spread of x.
pub fn line(points: &[(f64, f64)]) -> (f64, f64, f64, f64) {
    let n = points.len() as f64;
    let mean_x = points.iter().map(|p| p.0).sum::<f64>() / n;
    let mean_y = points.iter().map(|p| p.1).sum::<f64>() / n;
    let spread: f64 = points.iter().map(|p| (p.0 - mean_x).powi(2)).sum();
    let shared: f64 = points.iter().map(|p| (p.0 - mean_x) * (p.1 - mean_y)).sum();
    (
        mean_x,
        mean_y,
        if spread > 0.0 { shared / spread } else { 0.0 },
        spread,
    )
}

pub fn estimate(days: &[Day], weights: &[WeighIn], formula: f64) -> Option<Estimate> {
    if formula <= 0.0 {
        return None;
    }
    let mut best: Option<(f64, f64, f64, Estimate)> = None;
    for window in WINDOWS {
        let x = |ago: i64| (window - ago) as f64;
        let points = per_day(
            weights
                .iter()
                .filter(|w| (0..=window).contains(&w.ago))
                .copied(),
            x,
        );
        let (Some(first), Some(last)) = (points.first(), points.last()) else {
            continue;
        };
        if points.len() < 5 || last.0 - first.0 < (window as f64 * 0.7).max(14.0) {
            continue;
        }
        let complete: Vec<f64> = days
            .iter()
            .filter(|day| {
                day.complete
                    && (1..=window).contains(&day.ago)
                    && (first.0..=last.0).contains(&x(day.ago))
            })
            .map(|day| day.calories as f64)
            .collect();
        let count = complete.len() as f64;
        if complete.len() < 14 || count < (last.0 - first.0 + 1.0) * 0.6 {
            continue;
        }
        let (mean_x, mean_y, slope, spread) = line(&points);
        if spread <= 0.0 {
            continue;
        }
        let residual: f64 = points
            .iter()
            .map(|p| (p.1 - (mean_y + slope * (p.0 - mean_x))).powi(2))
            .sum();
        let scatter = (residual / (points.len() as f64 - 2.0)).max(0.15 * 0.15);
        let intake = complete.iter().sum::<f64>() / count;
        let variance = complete
            .iter()
            .map(|kcal| (kcal - intake).powi(2))
            .sum::<f64>()
            / (count - 1.0).max(1.0);
        let slope_error = (scatter / spread).sqrt() * KCAL_PER_KG;
        let error = (variance / count + slope_error * slope_error).sqrt();
        let score = error.hypot(window as f64);
        if best.as_ref().is_none_or(|best| score < best.0) {
            let found = Estimate {
                calories: 0,
                from_data_alone: 0,
                margin: 0,
                window,
                complete_days: complete.len(),
                weigh_in_days: points.len(),
                weekly_kg: (slope * 700.0).round() / 100.0,
            };
            best = Some((score, error, intake - slope * KCAL_PER_KG, found));
        }
    }
    let (_, error, tdee, found) = best?;
    if error > 300.0 || !(0.6..=1.7).contains(&(tdee / formula)) {
        return None;
    }
    let (data, prior) = (
        1.0 / (error * error),
        1.0 / (formula * FORMULA_SPREAD).powi(2),
    );
    let tens = |value: f64| (value / 10.0).round() as i64 * 10;
    Some(Estimate {
        calories: tens((tdee * data + formula * prior) / (data + prior)),
        from_data_alone: tens(tdee),
        margin: tens((1.0 / (data + prior)).sqrt()).max(10),
        ..found
    })
}

/// What a full day of eating is measured against: the calorie goal, unless the goal itself is off.
fn full_day(logged: &[(usize, i64)], goal: i64, bmr: i64) -> i64 {
    let mut usual: Vec<i64> = logged
        .iter()
        .filter(|day| day.0 >= 2)
        .map(|day| day.1)
        .collect();
    usual.sort_unstable();
    if usual.len() < 14 {
        return goal;
    }
    let middle = usual[usual.len() / 2];
    if middle >= bmr && (middle as f64) < goal as f64 * 0.65 {
        middle
    } else {
        goal
    }
}

fn is_complete(count: usize, calories: i64, goal: i64) -> bool {
    let goal = goal.max(800) as f64;
    calories >= (goal * 0.85).round() as i64
        || (count >= 2 && calories >= ((goal * 0.65).round() as i64).max(800))
}

/// The 90 days before `today`, those with something logged.
pub fn diary_days(data: &Data, profile: &Profile, today: NaiveDate) -> Vec<Day> {
    let foods = span(
        &data.foods,
        days::add(today, -LOOKBACK),
        days::add(today, -1),
    );
    let days: Vec<(i64, usize, i64)> = foods
        .chunk_by(|a, b| a.day == b.day)
        .map(|day| {
            (
                days::between(day[0].day, today),
                day.len(),
                Totals::of(day).calories,
            )
        })
        .collect();
    let logged: Vec<(usize, i64)> = days.iter().map(|day| (day.1, day.2)).collect();
    let goal = full_day(&logged, profile.calories(today), profile.bmr(today) as i64);
    days.into_iter()
        .map(|(ago, count, calories)| Day {
            ago,
            calories,
            complete: is_complete(count, calories, goal),
        })
        .collect()
}

pub fn weigh_ins(data: &Data, today: NaiveDate) -> Vec<WeighIn> {
    let before = data.weights.iter().filter(|weight| weight.day <= today);
    before
        .map(|weight| WeighIn {
            ago: days::between(weight.day, today),
            kg: weight.kg,
        })
        .collect()
}

/// The estimate from the logs, or `None` while they say too little.
pub fn learned(data: &Data, today: NaiveDate) -> Option<Estimate> {
    let profile = data.profile();
    estimate(
        &diary_days(data, &profile, today),
        &weigh_ins(data, today),
        profile.tdee(today),
    )
}

/// The maintenance Home and Settings show, and whether it comes from the logs.
pub fn shown(data: &Data, today: NaiveDate) -> (i64, Option<i64>, bool) {
    let profile = data.profile();
    if let Some(planned) = profile.plan_maintenance {
        return (planned, None, profile.plan_from_logs.unwrap_or(false));
    }
    match learned(data, today) {
        Some(found) => (found.calories, Some(found.margin), true),
        None => (profile.tdee(today) as i64, None, false),
    }
}

/// Days with food still needed before the logs can say something.
pub fn days_needed(data: &Data, today: NaiveDate) -> i64 {
    let recent = diary_days(data, &data.profile(), today)
        .iter()
        .filter(|day| day.complete && day.ago <= 28)
        .count();
    (14 - recent as i64).max(0)
}

pub struct Balance {
    /// Each counted day and the total up to it. Positive is a deficit.
    pub points: Vec<(NaiveDate, i64)>,
    pub total: i64,
    pub kg: f64,
    pub maintenance: i64,
    pub remaining: Option<i64>,
}

pub fn balance(
    logged: &[(NaiveDate, i64)],
    maintenance: i64,
    own: impl Fn(NaiveDate) -> Option<i64>,
    goal: &str,
    current: Option<f64>,
    target: Option<f64>,
) -> Balance {
    let mut logged: Vec<_> = logged.iter().filter(|day| day.1 > 0).copied().collect();
    logged.sort();
    let (mut total, mut sum) = (0, 0);
    let mut points = Vec::with_capacity(logged.len());
    for (day, calories) in logged {
        let burned = own(day).unwrap_or(maintenance);
        sum += burned;
        total += burned - calories;
        points.push((day, total));
    }
    let to_go = current.zip(target).filter(|_| goal != "maintain");
    let to_go = to_go.map(|(current, target)| {
        if goal == "lose" {
            current - target
        } else {
            target - current
        }
    });
    Balance {
        maintenance: if points.is_empty() {
            maintenance
        } else {
            sum / points.len() as i64
        },
        points,
        total,
        kg: total as f64 / KCAL_PER_KG,
        remaining: to_go
            .filter(|kg| *kg > 0.0)
            .map(|kg| (kg * KCAL_PER_KG).round() as i64),
    }
}
