//! When the next kilogram or pound comes off, and the goal (shared/weight-forecast).
use chrono::NaiveDate;
use fud_types::{Value, json, t};

use crate::{
    days,
    diary::Totals,
    goals::KCAL_PER_KG,
    maintenance::{self, Day, FORMULA_SPREAD, WeighIn, line, per_day},
    parse::POUNDS,
    store::Data,
};

const STEADY: f64 = 50.0;
const HORIZON: i64 = 730;

pub struct Inputs<'a> {
    pub days: &'a [Day],
    pub weights: &'a [WeighIn],
    pub maintenance: f64,
    pub margin: f64,
    pub factor: f64,
    pub plan: f64,
    pub today: f64,
    pub goal: &'a str,
    pub goal_kg: Option<f64>,
    pub pounds: bool,
}

struct Curve {
    start: f64,
    slope: f64,
    today: f64,
}

impl Curve {
    fn level(&self, balance: f64) -> f64 {
        self.start + balance / self.slope
    }

    fn step(&self, kg: f64, balance: f64, days: f64) -> f64 {
        let level = self.level(balance);
        level + (kg - level) * (-self.slope * days / KCAL_PER_KG).exp()
    }

    /// The first day (today is 1) the curve gets to `target`.
    fn crossing(&self, target: f64, first: f64, then: f64) -> Option<i64> {
        let tomorrow = self.step(self.today, first, 1.0);
        if (target - self.today) * (tomorrow - self.today) > 0.0
            && (target - self.today).abs() <= (tomorrow - self.today).abs()
        {
            return Some(1);
        }
        let gap = target - tomorrow;
        let reach = self.level(then) - tomorrow;
        if reach == 0.0 || gap * reach <= 0.0 || gap.abs() >= reach.abs() {
            return None;
        }
        let days = -(KCAL_PER_KG / self.slope) * (1.0 - gap / reach).ln();
        let day = 1 + (days - 1e-9).ceil() as i64;
        (day <= HORIZON).then_some(day)
    }

    fn goal(&self, inputs: &Inputs, first: f64, then: f64, margin: Option<f64>) -> Value {
        let Some(target) = inputs.goal_kg.filter(|_| inputs.goal != "maintain") else {
            return json!({ "status": "none" });
        };
        let losing = inputs.goal == "lose";
        if if losing {
            self.today <= target
        } else {
            self.today >= target
        } {
            return json!({ "status": "reached" });
        }
        let way = direction(then);
        if way != if losing { -1 } else { 1 } {
            return json!({ "status": "away" });
        }
        let d = way as f64;
        if let Some(days) = self.crossing(target, first, then) {
            let mut answer = json!({ "status": "onTrack", "days": days });
            if let Some(margin) = margin {
                let slow = then - d * margin;
                answer["earliest"] =
                    json!(self.crossing(target, first + d * margin, then + d * margin));
                answer["latest"] = json!(if slow * d > 0.0 {
                    self.crossing(target, first - d * margin, slow)
                } else {
                    None
                });
            }
            return answer;
        }
        json!({ "status": if (target - self.level(then)) * d >= 0.0 { "levelsOff" } else { "beyondHorizon" } })
    }
}

fn direction(balance: f64) -> i64 {
    if balance.abs() < STEADY {
        0
    } else {
        balance.signum() as i64
    }
}

/// The answer in the shape of `shared/weight-forecast/examples.json`.
pub fn compute(inputs: &Inputs) -> Value {
    let day = |ago: i64| inputs.days.iter().find(|day| day.ago == ago);
    let recent: Vec<f64> = inputs
        .days
        .iter()
        .filter(|day| day.complete && (1..=21).contains(&day.ago))
        .map(|day| day.calories as f64)
        .collect();
    let points = per_day(
        inputs
            .weights
            .iter()
            .filter(|w| (0..=60).contains(&w.ago))
            .copied(),
        |ago| -ago as f64,
    );
    let locked = json!({
        "status": "locked", "completeDays": recent.len(), "weighInDays": points.len(),
    });
    let Some(last) = points
        .last()
        .filter(|_| recent.len() >= 7 && points.len() >= 2)
    else {
        return locked;
    };
    let habit = recent.iter().sum::<f64>() / recent.len() as f64;
    let trend: Vec<(f64, f64)> = points
        .iter()
        .filter(|point| point.0 >= -21.0)
        .copied()
        .collect();
    let start = if trend.len() >= 3 && trend[trend.len() - 1].0 - trend[0].0 >= 7.0 {
        let (mean_x, mean_y, slope, _) = line(&trend);
        mean_y + slope * (last.0 - mean_x)
    } else {
        last.1
    };
    let mut curve = Curve {
        start,
        slope: 10.0 * inputs.factor,
        today: start,
    };
    for ago in (1..=-last.0 as i64).rev() {
        let eaten = day(ago).map_or(habit, |day| {
            if day.complete {
                day.calories as f64
            } else {
                habit.max(day.calories as f64)
            }
        });
        curve.today = curve.step(curve.today, eaten - inputs.maintenance, 1.0);
    }
    let balance = inputs.plan - inputs.maintenance;
    let first = inputs.today.max(inputs.plan) - inputs.maintenance;
    let margin = inputs.margin;
    let way = direction(balance);

    let next_target = |way: i64| {
        let factor = if inputs.pounds { POUNDS } else { 1.0 };
        let target = ((curve.today * factor + 0.5).floor() + way as f64) / factor;
        let toward = match (inputs.goal, inputs.goal_kg) {
            ("lose", Some(goal)) => way < 0 && goal < curve.today,
            ("gain", Some(goal)) => way > 0 && goal > curve.today,
            _ => false,
        };
        match inputs.goal_kg {
            Some(goal) if toward && (target - goal) * way as f64 > 0.0 => (goal, true),
            _ => (target, false),
        }
    };
    let next = (way != 0).then(|| {
        let (kg, is_goal) = next_target(way);
        let d = way as f64;
        let slow = balance - d * margin;
        let days = curve.crossing(kg, first, balance);
        let earliest = curve.crossing(kg, first + d * margin, balance + d * margin);
        let latest = if slow * d > 0.0 { curve.crossing(kg, first - d * margin, slow) } else { None };
        (kg, days, json!({ "kg": kg, "isGoal": is_goal, "days": days, "earliest": earliest, "latest": latest }), is_goal)
    });
    let goal = curve.goal(inputs, first, balance, Some(margin));

    let reached = match (goal["days"].as_i64(), inputs.goal_kg) {
        (Some(days), Some(kg)) => Some((kg, days, true)),
        _ => next
            .as_ref()
            .and_then(|next| next.1.map(|days| (next.0, days, next.3))),
    };
    let extra = reached.filter(|_| inputs.today > inputs.plan).and_then(|(kg, days, is_goal)| {
        let without = curve.crossing(kg, balance, balance).filter(|without| days > *without)?;
        Some(json!({ "kcal": inputs.today - inputs.plan, "days": days - without, "isGoal": is_goal }))
    });

    let habit_balance = habit - inputs.maintenance;
    let habit_first = inputs.today.max(habit) - inputs.maintenance;
    let habit_way = direction(habit_balance);
    let habit_next = (habit_way != 0).then(|| {
        let (kg, is_goal) = next_target(habit_way);
        json!({ "kg": kg, "isGoal": is_goal, "days": curve.crossing(kg, habit_first, habit_balance) })
    });
    let worse = match inputs.goal {
        "lose" => habit - inputs.plan >= STEADY,
        "gain" => inputs.plan - habit >= STEADY,
        _ => habit_way != 0 && (habit - inputs.plan).abs() >= STEADY,
    };
    let home = if next.as_ref().is_some_and(|next| next.1.is_some()) {
        "plan"
    } else if habit_next
        .as_ref()
        .is_some_and(|next| !next["days"].is_null())
    {
        "habit"
    } else {
        "steady"
    };
    json!({
        "status": "ready", "completeDays": recent.len(), "weighInDays": points.len(), "startKg": start, "startDaysAgo": -last.0 as i64,
        "todayKg": curve.today, "dailyBalance": balance, "todayBalance": first, "margin": margin, "slope": curve.slope,
        "levelOffKg": curve.level(balance), "direction": way, "next": next.as_ref().map(|next| next.2.clone()), "goal": goal,
        "todayExtra": extra,
        "habit": {
            "intake": habit, "balance": habit_balance, "todayBalance": habit_first, "levelOffKg": curve.level(habit_balance),
            "worse": worse, "nextDays": next.as_ref().and_then(|next| curve.crossing(next.0, habit_first, habit_balance)),
            "goal": curve.goal(inputs, habit_first, habit_balance, None), "next": habit_next,
        },
        "home": home,
    })
}

/// What forecasts and the sudden-change note are worked out from.
pub struct Basis {
    pub days: Vec<Day>,
    pub weights: Vec<WeighIn>,
    pub maintenance: f64,
    pub margin: f64,
}

pub fn basis(data: &Data, today: NaiveDate) -> Basis {
    let profile = data.profile();
    let days = maintenance::diary_days(data, &profile, today);
    let weights = maintenance::weigh_ins(data, today);
    let formula = profile.tdee(today);
    let learned = maintenance::estimate(&days, &weights, formula);
    let maintenance = learned.map_or_else(
        || profile.plan_maintenance.unwrap_or(formula as i64),
        |found| found.calories,
    ) as f64;
    let margin = learned.map_or(maintenance * FORMULA_SPREAD, |found| found.margin as f64);
    Basis {
        days,
        weights,
        maintenance,
        margin,
    }
}

fn make(data: &Data, basis: &Basis, today: NaiveDate) -> Value {
    let profile = data.profile();
    compute(&Inputs {
        days: &basis.days,
        weights: &basis.weights,
        maintenance: basis.maintenance,
        margin: basis.margin,
        factor: profile.factor(),
        plan: profile.calories(today) as f64,
        today: Totals::of(data.foods_on(today)).calories as f64,
        goal: &profile.goal,
        goal_kg: profile.goal_weight_kg,
        pounds: !data.metric(),
    })
}

/// The forecast, with how many days the goal date moved in the last week.
pub fn answer(data: &Data, now_basis: &Basis, today: NaiveDate) -> Value {
    let mut answer = make(data, now_basis, today);
    if answer["status"] == "locked" {
        let (food, weights) = (
            answer["completeDays"].as_i64().unwrap_or(0),
            answer["weighInDays"].as_i64().unwrap_or(0),
        );
        answer["locked"] = true.into();
        let mut missing = Vec::new();
        match 7 - food {
            1 => missing.push(t!("Log all your food on 1 more day.")),
            days @ 2.. => missing.push(t!("Log all your food on {days} more days.")),
            _ => {}
        }
        match 2 - weights {
            1 => missing.push(t!("Log your weight on 1 more day.")),
            days @ 2.. => missing.push(t!("Log your weight on {days} more days.")),
            _ => {}
        }
        answer["missing"] = missing.into();
        return answer;
    }
    answer["locked"] = false.into();
    for part in ["next", "goal"] {
        if let Some(date) = answer[part]["days"]
            .as_i64()
            .map(|day| days::iso(days::add(today, day)))
        {
            answer[part]["date"] = date.into();
        }
    }
    answer["goalShiftDays"] = Value::Null;
    if let Some(day) = answer["goal"]["days"].as_i64() {
        let week_ago = days::add(today, -7);
        let before = make(data, &basis(data, week_ago), week_ago);
        if let Some(earlier) = before["goal"]["days"].as_i64() {
            answer["goalShiftDays"] = (day + 7 - earlier).into();
        }
    }
    answer
}
