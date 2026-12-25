// The curve of shared/weight-forecast, drawn from what the diary answers. No dates are
// worked out here: those come from the diary, so every screen says the same.
const KCAL_PER_KG = 7700;

/** kcal that maintenance falls per kg lost, read back from the forecast's own numbers. */
export function slopeOf(forecast) {
  if (forecast.slope > 0) return forecast.slope;
  const span = forecast.levelOffKg - forecast.startKg;
  const slope = Math.abs(span) > 0.01 ? forecast.dailyBalance / span : NaN;
  return Number.isFinite(slope) && slope > 0 ? slope : 13.75;
}

/** Weight `days` from today. `shift` is -1, 0 or 1 maintenance margins; `habit` uses the recent average. */
export function weightAt(forecast, days, { shift = 0, habit = false } = {}) {
  const slope = slopeOf(forecast);
  const source = habit ? forecast.habit : forecast;
  const extra = shift * (forecast.margin || 0);
  const daily = (source.balance ?? source.dailyBalance ?? 0) + extra;
  const today = (source.todayBalance ?? daily - extra) + extra;
  const step = (from, balance, time) => {
    const level = forecast.startKg + balance / slope;
    return level + (from - level) * Math.exp((-slope * time) / KCAL_PER_KG);
  };
  if (days <= 0) return forecast.todayKg;
  const afterToday = step(forecast.todayKg, today, Math.min(days, 1));
  return days <= 1 ? afterToday : step(afterToday, daily, days - 1);
}

/** How many days ahead the chart shows. */
export function horizonDays(forecast) {
  const goal = forecast.goal || {};
  const habitGoal = forecast.habit?.goal || {};
  if (goal.status === "onTrack") {
    let end = goal.latest ?? goal.days;
    if (habitGoal.status === "onTrack") end = Math.max(end, habitGoal.days);
    return Math.min(Math.max(end, 30), 365);
  }
  const next = forecast.next?.latest ?? forecast.next?.days ?? forecast.habit?.next?.days;
  return next ? Math.min(Math.max(next * 3, 30), 180) : 60;
}

/** Points for the plan, its range and the recent average. */
export function curves(forecast, horizon) {
  const step = Math.max(1, Math.floor(horizon / 40));
  const days = [];
  for (let day = 0; day < horizon; day += step) days.push(day);
  days.push(horizon);
  return days.map((day) => {
    const a = weightAt(forecast, day, { shift: -1 });
    const b = weightAt(forecast, day, { shift: 1 });
    return {
      day,
      plan: weightAt(forecast, day),
      low: Math.min(a, b),
      high: Math.max(a, b),
      habit: forecast.habit ? weightAt(forecast, day, { habit: true }) : null,
    };
  });
}
