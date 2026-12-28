// The Weight Forecast card: where weight is heading on the calorie goal and at the last three weeks' average.
import { html, useMemo, t, format, units, today, addDays, dayOf } from "/lib.js";
import { Card, Icon, IconTile, ticksFor, useWidth } from "/ui.js";
import { curves, horizonDays } from "/pages/progress/forecast-math.js";

const inDays = (days) => format.date(addDays(today(), Math.round(days)));
/** Whole numbers stay whole; a goal like 75.2 keeps its decimal. */
const weight = (kg) => {
  const shown = units.weight.from(kg);
  return format.weight(kg, { digits: Math.abs(shown - Math.round(shown)) < 0.05 ? 0 : 1 });
};
const between = (earliest, latest) => {
  if (earliest == null) return null;
  if (latest == null) return t("From {date}", { date: inDays(earliest) });
  return earliest === latest ? null : `${inDays(earliest)} – ${inDays(latest)}`;
};
const goalOf = (forecast) => forecast.goal || { status: "none" };

function Chart({ forecast, past, goalKg }) {
  const [box, width] = useWidth();
  const height = 200, top = 8, bottom = 26;
  const horizon = horizonDays(forecast);
  const future = useMemo(() => curves(forecast, horizon), [forecast, horizon]);
  const now = +dayOf(today());
  const dayNumber = (day) => Math.round((+dayOf(day) - now) / 864e5);
  // About a third of the width is for what already happened.
  const back = Math.min(60, Math.max(14, Math.round(horizon / 2)));
  const weighed = past.map((point) => ({ day: dayNumber(point.date), kg: point.kg })).filter((point) => point.day >= -back && point.day <= 0 && point.kg != null);
  const show = units.weight.from;
  const values = [...weighed.map((p) => p.kg), ...future.flatMap((p) => [p.low, p.high, p.habit ?? p.plan]), ...(goalKg ? [goalKg] : [])].map(show);
  const ticks = ticksFor(Math.min(...values), Math.max(...values), 4);
  const low = ticks[0], high = ticks[ticks.length - 1];
  const right = 40, inner = Math.max(60, width - right), tall = height - top - bottom;
  const first = weighed.length ? Math.min(...weighed.map((p) => p.day)) : 0;
  const x = (day) => ((day - first) / (horizon - first)) * (inner - 6) + 3;
  const y = (kg) => top + (1 - (show(kg) - low) / (high - low)) * tall;
  const path = (points, key) => points.map((p, i) => `${i ? "L" : "M"}${x(p.day).toFixed(1)} ${y(p[key]).toFixed(1)}`).join("");
  const band = `${path(future, "high")}${[...future].reverse().map((p) => `L${x(p.day).toFixed(1)} ${y(p.low).toFixed(1)}`).join("")}z`;
  const joined = [...weighed, { day: 0, kg: forecast.todayKg }];
  const next = forecast.next?.days != null && forecast.next.days <= horizon ? forecast.next : null;
  // The date in the middle only when it doesn't run into the others.
  const labels = x(horizon) - x(horizon / 2) < 110 ? [0, horizon] : [0, horizon / 2, horizon];
  const worse = forecast.habit?.worse;
  return html`<div class="chart" ref=${box}><svg width=${width} height=${height} aria-hidden="true">
    ${ticks.map((tick) => { const at = top + (1 - (tick - low) / (high - low)) * tall; return html`<g key=${tick}><line x1="0" x2=${inner} y1=${at} y2=${at} class="grid" /><text x=${width} y=${at + 4} text-anchor="end">${format.number(tick, 1)}</text></g>`; })}
    <path d=${band} class="area" style=${{ fill: "var(--accent)" }} />
    <line x1=${x(0)} x2=${x(0)} y1=${top} y2=${top + tall} class="cross" />
    ${goalKg && html`<line x1="0" x2=${inner} y1=${y(goalKg)} y2=${y(goalKg)} class="goal" />`}
    <g style=${{ color: worse ? "var(--burn)" : "var(--muted)" }}>${forecast.habit && html`<path d=${path(future, "habit")} class="line thin pg-dots" />`}</g>
    <g style=${{ color: "var(--accent)" }}>
      ${weighed.length > 0 && html`<path d=${path(joined, "kg")} class="line" />`}
      <path d=${path(future, "plan")} class="line pg-dash" />
    </g>
    ${next && html`<circle cx=${x(next.days)} cy=${y(next.kg)} r="5.5" class="mark" style=${{ fill: "var(--accent)" }} />`}
    ${labels.map((day, i) => html`<text key=${i} x=${x(day)} y=${height - 5} text-anchor=${day === horizon ? "end" : i === 0 && first > -6 ? "start" : "middle"}>${i === 0 ? t("Today") : inDays(day)}</text>`)}
  </svg></div>`;
}

const Tile = ({ color, title, children }) => html`<div class="pg-tile"><span class="pg-tile-title"><i style=${{ background: color }}></i>${title}</span>${children}</div>`;

const recent = (days, levelsOffKg) => html`<small>${days != null ? t("Recent pace ≈ {date}", { date: inDays(days) })
  : levelsOffKg != null ? t("Recent pace: levels off near {weight}", { weight: weight(levelsOffKg) }) : t("Recent pace: not reached")}</small>`;

function habitGoal(habit) {
  const goal = habit?.goal || {};
  if (goal.status === "onTrack") return recent(goal.days);
  if (goal.status === "levelsOff") return recent(null, habit.levelOffKg);
  return ["away", "beyondHorizon"].includes(goal.status) ? recent(null, null) : null;
}

function habitNext(forecast) {
  const { habit, next } = forecast;
  if (!habit) return null;
  if (habit.nextDays == null && habit.next?.days != null) return html`<small>${t("Recent pace: {weight} ≈ {date}", { weight: weight(habit.next.kg), date: inDays(habit.next.days) })}</small>`;
  return next ? recent(habit.nextDays, null) : null;
}

function NextTile({ forecast }) {
  const { next } = forecast;
  if (next?.days != null) return html`<${Tile} color="var(--accent)" title=${t("Next")}><strong>${weight(next.kg)}</strong><b>≈ ${inDays(next.days)}</b>
    ${between(next.earliest, next.latest) && html`<small>${between(next.earliest, next.latest)}</small>`}${habitNext(forecast)}<//>`;
  const steady = forecast.direction === 0;
  return html`<${Tile} color="var(--accent)" title=${t("Next")}><strong>${weight(steady ? forecast.todayKg : forecast.levelOffKg)}</strong><b>${steady ? t("Holding steady") : t("Levels off here")}</b>${steady && habitNext(forecast)}<//>`;
}

function GoalTile({ forecast, goalKg }) {
  const goal = goalOf(forecast);
  const warnings = { away: forecast.direction === 0 ? t("Not reached at this intake") : t("Heading away from your goal"), levelsOff: t("Levels off near {weight}", { weight: weight(forecast.levelOffKg) }), beyondHorizon: t("Not within 2 years at this intake") };
  return html`<${Tile} color="var(--food)" title=${t("Goal")}><strong>${weight(goalKg)}</strong>
    ${goal.status === "onTrack" && html`<b>≈ ${inDays(goal.days)}</b>${between(goal.earliest, goal.latest) && html`<small>${between(goal.earliest, goal.latest)}</small>`}`}
    ${goal.status === "reached" && html`<span class="pg-state good"><${Icon} name="check-circle" size=${15} />${t("Goal reached")}</span>`}
    ${warnings[goal.status] && html`<span class="pg-state"><${Icon} name="warning" size=${15} />${warnings[goal.status]}</span>`}
    ${habitGoal(forecast.habit)}<//>`;
}

export function ForecastCard({ data, past = [], goalKg }) {
  if (!data) return null;
  if (data.habit && data.habit.intake == null) data = { ...data, habit: { ...data.habit, intake: data.habitIntake } };
  const locked = data.locked || data.status === "locked";
  if (locked) {
    const missing = typeof data.missing === "object" && data.missing ? data.missing : {};
    const food = Math.min(7, data.completeDays ?? missing.completeDays ?? 0), scale = Math.min(2, data.weighInDays ?? missing.weighInDays ?? 0);
    return html`<${Card} title=${t("Weight forecast")}><div class="stack">
      <p class="muted">${t("Log food for 7 days and weigh in on 2 days to see when you'll reach your next weight.")}</p>
      <p class="num"><b>${t("Food logs {food}/7, weigh-ins {scale}/2", { food, scale })}</b></p></div><//>`;
  }
  const { habit, todayExtra } = data;
  const goal = goalOf(data);
  const hasGoal = goalKg && goal.status !== "none";
  const target = todayExtra && (todayExtra.isGoal ? { days: goal.days, kg: goalKg } : data.next);
  const extraKcal = todayExtra?.kilocalories ?? todayExtra?.kcal;
  const plan = habit?.plannedCalories ?? data.plan;
  return html`<${Card} title=${t("Weight forecast")}><div class="stack">
    <${Chart} forecast=${data} past=${past} goalKg=${hasGoal ? goalKg : null} />
    <div class="legend pg-legend"><span><i class="dashed" style=${{ "--c": "var(--accent)" }}></i>${plan ? t("Your calorie goal ({kcal})", { kcal: format.kcal(plan) }) : t("Your calorie goal")}</span>
      ${habit && html`<span><i class="dashed" style=${{ "--c": habit.worse ? "var(--burn)" : "var(--muted)" }}></i>${t("Last 3 weeks ({kcal})", { kcal: format.kcal(habit.intake) })}</span>`}</div>
    <div class="pg-tiles"><${NextTile} forecast=${data} />${hasGoal && html`<${GoalTile} forecast=${data} goalKg=${goalKg} />`}</div>
    ${target?.days != null && todayExtra.days > 0 && html`<div class="pg-note"><${IconTile} icon="fork" color="burn" size=${32} /><p>${t("Today's extra {kcal} moves {weight} from {before} to {after}.", { kcal: format.kcal(extraKcal), weight: weight(target.kg), before: inDays(target.days - todayExtra.days), after: inDays(target.days) })}</p></div>`}
    ${habit?.worse && plan && html`<div class="pg-note"><${IconTile} icon="warning" color="burn" size=${32} /><p>${habit.intake > plan
      ? t("Lately you've averaged {average} a day, over your {goal} goal.", { average: format.kcal(habit.intake), goal: format.kcal(plan) })
      : t("Lately you've averaged {average} a day, under your {goal} goal.", { average: format.kcal(habit.intake), goal: format.kcal(plan) })}</p></div>`}
    <p class="muted small">${t("Both lines count the food logged since your last weigh-in, today included. Water and salt move the scale day to day, so dates are estimates.")}</p>
  </div><//>`;
}
