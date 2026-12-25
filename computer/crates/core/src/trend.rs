//! The weight trend line and sudden changes (shared/weight-trend).
use chrono::NaiveDate;

use crate::{
    days,
    forecast::Basis,
    goals::KCAL_PER_KG,
    maintenance::{WeighIn, line, per_day},
    store::Data,
};

const REACH: f64 = 21.0;

/// (days ago, kg) for each day weighed; empty with too few days.
pub fn smooth(weights: &[WeighIn]) -> Vec<(i64, f64)> {
    let points = per_day(weights.iter().copied(), |ago| -ago as f64);
    if points.len() < 5 || points[points.len() - 1].0 - points[0].0 < 14.0 {
        return Vec::new();
    }
    let (mut first, mut end) = (0, 0);
    let mut result = Vec::with_capacity(points.len());
    for (x, _) in &points {
        while x - points[first].0 > REACH {
            first += 1;
        }
        while end < points.len() && points[end].0 - x <= REACH {
            end += 1;
        }
        result.push((-*x as i64, fit(&points[first..end], *x)));
    }
    result
}

fn fit(points: &[(f64, f64)], at: f64) -> f64 {
    let (mut total, mut sum_x, mut sum_y) = (0.0, 0.0, 0.0);
    let weigh = |x: f64| (-0.5 * ((x - at) / 7.0).powi(2)).exp();
    for (x, y) in points {
        let w = weigh(*x);
        total += w;
        sum_x += w * x;
        sum_y += w * y;
    }
    let (mean_x, mean_y) = (sum_x / total, sum_y / total);
    let (mut spread, mut shared) = (0.0, 0.0);
    for (x, y) in points {
        let w = weigh(*x);
        spread += w * (x - mean_x).powi(2);
        shared += w * (x - mean_x) * (y - mean_y);
    }
    if spread < 1e-9 {
        mean_y
    } else {
        mean_y + shared / spread * (at - mean_x)
    }
}

/// Change per week over the last 21 days.
pub fn weekly(weights: &[WeighIn]) -> Option<f64> {
    let points = per_day(
        weights
            .iter()
            .filter(|w| (0..=21).contains(&w.ago))
            .copied(),
        |ago| -ago as f64,
    );
    let long = points.len() >= 3 && points[points.len() - 1].0 - points[0].0 >= 7.0;
    long.then(|| line(&points).2 * 7.0)
}

#[derive(Debug, PartialEq)]
pub struct Jump {
    pub kg: f64,
    pub days: usize,
    pub food_opposes: bool,
}

/// `calories` is each day from the earlier weigh-in to yesterday, `None` when it isn't complete.
pub fn jump(
    from: f64,
    to: f64,
    calories: &[Option<i64>],
    maintenance: f64,
    margin: f64,
    goal: &str,
) -> Option<Jump> {
    let change = to - from;
    let away = match goal {
        "lose" => change > 0.0,
        "gain" => change < 0.0,
        _ => true,
    };
    let sudden = (1..=7).contains(&calories.len())
        && change.abs() >= 0.5 - 1e-9
        && change.abs() <= from * 0.03 + 1e-9;
    if !away || !sudden {
        return None;
    }
    let eaten = calories.iter().copied().collect::<Option<Vec<i64>>>()?;
    let sum: f64 = eaten.iter().map(|kcal| *kcal as f64 - maintenance).sum();
    let food = change.signum() * sum / KCAL_PER_KG;
    if food + margin * eaten.len() as f64 / KCAL_PER_KG > change.abs() / 2.0 {
        return None;
    }
    Some(Jump {
        kg: change,
        days: eaten.len(),
        food_opposes: food <= 0.0,
    })
}

pub fn jump_today(data: &Data, basis: &Basis, today: NaiveDate) -> Option<Jump> {
    let latest = data
        .weights
        .iter()
        .rev()
        .find(|weight| weight.day <= today)
        .filter(|weight| weight.day == today)?;
    let earlier = data
        .weights
        .iter()
        .rev()
        .find(|weight| weight.day < today)?;
    let gap = days::between(earlier.day, today);
    if gap > 7 {
        return None;
    }
    let eaten = |ago: i64| {
        basis
            .days
            .iter()
            .find(|day| day.ago == ago)
            .filter(|day| day.complete)
            .map(|day| day.calories)
    };
    let calories: Vec<Option<i64>> = (1..=gap).rev().map(eaten).collect();
    jump(
        earlier.kg,
        latest.kg,
        &calories,
        basis.maintenance,
        basis.margin,
        &data.profile().goal,
    )
}
