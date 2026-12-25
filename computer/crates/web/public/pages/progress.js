// Progress: weight, forecast, calories, balance, macros and body over a chosen stretch of days.
import { html, useMemo, useState, useView, useAppState, t, format, units, today, addDays, dayOf } from "/lib.js";
import { Page, Card, List, Row, Button, Chip, Empty, IconTile, LineChart, BarChart, MacroBar, Stats, Select } from "/ui.js";
import { RangeBar, useRange } from "/pages/progress/range.js";
import { ForecastCard } from "/pages/progress/forecast.js";
import { EntrySheet, HistorySheet, KINDS, SITES } from "/pages/progress/logs.js";
import { AwayNote, OnPhone, Waiting, usesPhone } from "/pages/progress/parts.js";

const num = (value) => (value === null || value === undefined || !Number.isFinite(+value) ? null : +value);
const mean = (list) => (list.length ? list.reduce((sum, n) => sum + n, 0) / list.length : null);
const LogButton = ({ onClick, children }) => html`<${Button} kind="plain" small icon="plus-circle" onClick=${onClick}>${children}<//>`;

/** Days as bars; long ranges as the average of each week or month, so the bars stay readable. */
function grouped(days, read) {
  const known = days.filter((day) => read(day) !== null);
  if (!known.length) return { bars: [], by: "day" };
  const kept = days.filter((day) => day.date >= known[0].date);
  const by = kept.length <= 92 ? "day" : kept.length <= 400 ? "week" : "month";
  if (by === "day") return { by, bars: kept.map((day) => ({ date: day.date, value: read(day) })) };
  const groups = new Map();
  for (const day of kept) {
    const start = by === "month" ? `${day.date.slice(0, 7)}-01` : addDays(day.date, -((dayOf(day.date).getDay() + 6) % 7));
    if (!groups.has(start)) groups.set(start, []);
    if (read(day) !== null) groups.get(start).push(read(day));
  }
  return { by, bars: [...groups].map(([date, values]) => ({ date, value: mean(values) })) };
}
const groupNote = (by) => (by === "week" ? t("Each bar is the average day of one week.") : by === "month" ? t("Each bar is the average day of one month.") : null);

function WeightCard({ data, onLog }) {
  const weight = data.weight || {};
  const points = (weight.points || []).filter((point) => num(point.kg) !== null);
  const trend = (weight.trend || []).filter((point) => num(point.kg) !== null && points.length && point.date >= points[0].date && point.date <= points[points.length - 1].date);
  const from = units.weight.from, goal = num(weight.goalKg);
  const change = points.length > 1 ? points[points.length - 1].kg - points[0].kg : null;
  const stats = [
    { label: t("Current"), value: format.weight(weight.latestKg) },
    goal !== null && { label: t("Goal"), value: format.weight(goal) },
    { label: t("Net change"), value: change === null ? "–" : format.weight(change, { sign: true }) },
    { label: t("Average"), value: format.weight(mean(points.map((point) => point.kg))) },
  ].filter(Boolean);
  const plot = (list) => list.map((point) => ({ date: point.date, y: from(point.kg) }));
  const series = trend.length > 1
    ? [{ label: t("Weigh-ins"), color: "accent", faint: true, dots: points.length <= 14, points: plot(points) }, { label: t("Trend"), color: "accent", area: true, points: plot(trend) }]
    : [{ label: t("Weight"), color: "accent", dots: true, area: true, points: plot(points) }];
  return html`<${Card} title=${t("Weight")} action=${html`<${LogButton} onClick=${onLog}>${t("Log weight")}<//>`}>
    ${!points.length ? html`<${Empty} icon="weight" color="body" title=${weight.latestKg == null ? t("Log your first weight to see trends") : t("No weigh-ins in this period")} />` : html`<div class="stack-l">
      <${Stats} items=${stats} />
      ${data.suddenChange && html`<div class="pg-note"><${IconTile} icon="water" color="water" size=${32} /><p>${data.suddenChange.title && html`<b>${data.suddenChange.title}</b><br />`}${data.suddenChange.text}</p></div>`}
      <${LineChart} label=${t("Weight")} height=${270} series=${series} goal=${goal === null ? 0 : from(goal)} format=${(n) => format.number(n, 1)} />
      ${num(weight.perWeekKg) !== null && Math.abs(weight.perWeekKg) >= 0.05 && html`<p class="muted small">${weight.perWeekKg < 0 ? t("The trend is going down about {n} a week.", { n: format.weight(-weight.perWeekKg) }) : t("The trend is going up about {n} a week.", { n: format.weight(weight.perWeekKg) })}</p>`}
    </div>`}
  <//>`;
}

function BodyFatCard({ data, onLog }) {
  const points = (data.bodyFat?.points || []).map((point) => ({ date: point.date, y: num(point.percent ?? point.value) })).filter((point) => point.y !== null);
  const goal = num(data.bodyFat?.goal), show = (n) => (n === null ? "–" : `${format.number(n, 1)}%`);
  return html`<${Card} title=${t("Body fat")} action=${html`<${LogButton} onClick=${onLog}>${t("Log body fat")}<//>`}>
    ${!points.length ? html`<${Empty} icon="percent" color="body" title=${t("Log your body fat to see trends")} />` : html`<div class="stack-l">
      <${Stats} items=${[{ label: t("Current"), value: show(points[points.length - 1].y) }, goal !== null && { label: t("Goal"), value: show(goal) }, { label: t("Net change"), value: points.length > 1 ? `${points[points.length - 1].y > points[0].y ? "+" : ""}${show(points[points.length - 1].y - points[0].y)}` : "–" }, { label: t("Average"), value: show(mean(points.map((point) => point.y))) }].filter(Boolean)} />
      <${LineChart} label=${t("Body fat")} height=${270} series=${[{ label: t("Body fat"), color: "accent", area: true, dots: points.length <= 14, points }]} goal=${goal || 0} format=${show} />
    </div>`}<//>`;
}

function MeasurementsCard({ data, onLog }) {
  const names = SITES(), sites = Object.entries(data.measurements || {}).filter(([, list]) => list?.length);
  const [picked, setPicked] = useState(null);
  const site = sites.some(([key]) => key === picked) ? picked : (sites.find(([key]) => key === "waist") || sites[0])?.[0];
  const points = (sites.find(([key]) => key === site)?.[1] || []).filter((point) => num(point.cm) !== null);
  const last = points[points.length - 1];
  return html`<${Card} title=${t("Measurements")} action=${html`<${LogButton} onClick=${() => onLog(site)}>${t("Log")}<//>`}>
    ${!points.length ? html`<${Empty} icon="ruler" color="body" title=${t("Log a tape measurement to see trends")} />` : html`<div class="stack-l">
      <div class="line between wrap"><${Select} label=${t("Where")} value=${site} onChange=${setPicked} options=${sites.map(([key]) => ({ value: key, label: names[key] || key }))} />
        <span class="num"><b class="accent">${format.length(last.cm)}</b>${points.length > 1 && html` <span class="muted">${t("{n} in this period", { n: `${last.cm > points[0].cm ? "+" : ""}${format.length(last.cm - points[0].cm)}` })}</span>`}</span></div>
      <${LineChart} label=${names[site]} height=${230} series=${[{ label: names[site], color: "accent", area: true, dots: points.length <= 14, points: points.map((point) => ({ date: point.date, y: units.length.from(point.cm) })) }]} format=${(n) => format.number(n, 1)} />
    </div>`}<//>`;
}

function CaloriesCard({ data }) {
  const days = data.calories?.days || [];
  const eaten = (day) => (num(day.eaten) > 0 ? units.energy.from(day.eaten) : null);
  const { bars, by } = grouped(days, eaten);
  const last = [...days].reverse(), goal = num(last.find((day) => num(day.goal))?.goal ?? data.calories?.averageGoal);
  const maintenance = num(data.maintenance?.kcal);
  // One maintenance per bar, the one of its own day where the diary has it.
  const line = by === "day" && bars.length ? bars.map((bar) => { const kcal = num(days.find((day) => day.date === bar.date)?.maintenance ?? maintenance); return kcal === null ? null : units.energy.from(kcal); }) : null;
  const average = num(data.calories?.average);
  return html`<${Card} title=${t("Calories")} value=${average === null ? null : t("Average {kcal}", { kcal: format.kcal(average) })}>
    ${!bars.length ? html`<${Empty} icon="fork" color="food" title=${t("No food logged in this period")} />` : html`<div class="stack">
      <${BarChart} label=${t("Eaten")} bars=${bars} goal=${goal ? units.energy.from(goal) : 0} line=${line?.some((n) => n !== null) ? line : null} lineLabel=${t("Maintenance")} height=${230} />
      <div class="legend pg-legend">${goal && html`<span><i class="dashed" style=${{ "--c": "var(--food)" }}></i>${t("Goal {kcal}", { kcal: format.kcal(goal) })}</span>`}
        ${maintenance && html`<span><i style=${{ "--c": "var(--text)" }}></i>${t("Maintenance {kcal}", { kcal: format.kcal(maintenance) })}</span>`}</div>
      ${maintenance && html`<p class="muted small">${data.maintenance.source === "diary"
        ? (num(data.maintenance.margin) ? t("Maintenance is worked out from your food and weigh-ins, give or take {n}.", { n: format.kcal(data.maintenance.margin) }) : t("Maintenance is worked out from your food and weigh-ins."))
        : num(data.maintenance.daysNeeded) > 0 ? t("Maintenance is a formula for now. After {n} more logged days it comes from your own diary.", { n: data.maintenance.daysNeeded }) : t("Maintenance is a formula from your profile.")}</p>`}
      ${groupNote(by) && html`<p class="muted small">${groupNote(by)}</p>`}
    </div>`}<//>`;
}

function BalanceCard({ data }) {
  const days = (data.calories?.days || []).filter((day) => num(day.eaten) > 0 && num(day.maintenance) !== null);
  let sum = 0;
  const points = days.map((day) => { sum += day.maintenance - day.eaten; return { date: day.date, y: units.energy.from(sum) }; });
  if (points.length < 2) return null;
  const kg = Math.abs(sum) / 7700;
  return html`<${Card} title=${sum >= 0 ? t("Total deficit") : t("Total surplus")} value=${format.kcal(Math.abs(sum))}><div class="stack">
    <p class="muted">${t("About {weight} of body fat over {n} logged days", { weight: format.weight(kg), n: days.length })}</p>
    <${LineChart} label=${t("Running total")} legend=${false} height=${200} series=${[{ label: sum >= 0 ? t("Deficit") : t("Surplus"), color: "accent", area: true, dots: points.length <= 14, points }]} format=${(n) => format.number(n)} />
    <p class="muted small">${t("What you burned minus what you ate, added up day by day. Days without food are left out.")}</p></div><//>`;
}

function MacrosCard({ data }) {
  const macros = data.macros || {}, averages = macros.averages || macros, goals = macros.goals || {};
  const names = { protein: t("Protein"), carbs: t("Carbs"), fat: t("Fat"), fiber: t("Fiber") };
  const rows = Object.entries(names).map(([key, label]) => {
    const item = averages[key], value = num(item?.average ?? item?.eaten ?? item?.value ?? item), goal = num(item?.goal ?? goals[key]);
    return { key, label, value, goal };
  }).filter((row) => row.value !== null);
  if (!rows.length) return null;
  return html`<${Card} title=${t("Average macros")}><div class="stack-l">${rows.map((row) => html`<${MacroBar} key=${row.key} wide label=${row.label} value=${row.value} goal=${row.goal || 0} count=${20} />`)}</div><//>`;
}

function WaterCard({ data, onLog }) {
  const days = data.water?.days || [];
  const { bars, by } = grouped(days, (day) => (num(day.ml) > 0 ? units.water.from(day.ml) : null));
  const goal = num(data.water?.goal ?? data.water?.goalMl ?? days[days.length - 1]?.goal);
  const drunk = days.filter((day) => num(day.ml) > 0), average = mean(drunk.map((day) => day.ml));
  return html`<${Card} title=${t("Water")} action=${html`<${LogButton} onClick=${onLog}>${t("Log water")}<//>`}>
    ${!bars.length ? html`<${Empty} icon="water" color="water" title=${t("No water logged in this period")} />` : html`<div class="stack">
      <p class="muted">${t("Average {n} on days with water", { n: format.water(average) })}</p>
      <${BarChart} label=${t("Water")} color="water" bars=${bars} goal=${goal ? units.water.from(goal) : 0} height=${180} />
      ${groupNote(by) && html`<p class="muted small">${groupNote(by)}</p>`}</div>`}<//>`;
}

/** The streak and last week next to the one before it. */
function RecapCard({ data }) {
  const streak = num(data.streak?.days ?? data.streak?.current ?? data.streak), recap = data.recap;
  const week = recap?.week || recap?.current || recap;
  const logged = num(week?.loggedDays ?? week?.daysLogged ?? week?.days);
  if (streak === null && logged === null) return null;
  const facts = week ? [
    logged !== null && [t("Days logged"), `${logged}/7`],
    num(week.averageCalories ?? week.calories) !== null && [t("Average calories"), format.kcal(week.averageCalories ?? week.calories)],
    num(week.averageProtein ?? week.protein) !== null && [t("Average protein"), format.grams(week.averageProtein ?? week.protein)],
    num(week.onTargetDays ?? week.calorieTargetDays) !== null && [t("Days on the calorie goal"), `${week.onTargetDays ?? week.calorieTargetDays}/7`],
    num(week.proteinDays ?? week.proteinGoalDays) !== null && [t("Days at the protein goal"), `${week.proteinDays ?? week.proteinGoalDays}/7`],
    num(week.workoutDays ?? week.workouts) !== null && [t("Workout days"), week.workoutDays ?? week.workouts],
    num(week.weightChangeKg) !== null && [t("Weight change"), format.weight(week.weightChangeKg, { sign: true })],
  ].filter(Boolean) : [];
  const good = (recap?.highlights || []).map((item) => (typeof item === "string" ? item : item.text)).filter(Boolean);
  return html`<${Card} class="pg-recap"><div class="stack-l">
    ${streak !== null && html`<div class="line"><${IconTile} icon="flame" color="burn" size=${48} /><div><h2 class="num">${streak === 0 ? t("No streak yet") : t("{n} days", { n: format.number(streak) })}</h2><p class="muted small">${streak === 0 ? t("Log food today to start one") : t("in a row with food logged")}</p></div></div>`}
    ${facts.length > 0 && html`<div class="stack"><h3>${t("Last week")}</h3><dl class="pg-facts">${facts.map(([label, value]) => html`<div key=${label}><dt>${label}</dt><dd class="num">${value}</dd></div>`)}</dl>
      ${good.map((text) => html`<p class="pg-state good" key=${text}>${text}</p>`)}</div>`}
  </div><//>`;
}

export default function ProgressPage() {
  const state = useAppState();
  const range = useRange();
  const view = useView("progress", { from: range.from, to: range.to }, { keep: true });
  // The forecast always starts from the last two months, whatever range is shown.
  const recent = useView("progress", { from: addDays(today(), -60), to: today() }, { keep: true });
  const [metric, setMetric] = useState("weight");
  const [sheet, setSheet] = useState(null);
  const { data } = view;
  const water = state.features?.water;
  const kinds = ["weight", "body_fat", "measurement", water && "water", state.features?.fasting && "fast"].filter(Boolean);
  const past = useMemo(() => recent.data?.weight?.points || [], [recent.data]);
  const log = (kind, more = {}) => setSheet({ type: "log", kind, ...more });
  const latest = { weight: data?.weight?.latestKg, body_fat: data?.bodyFat?.points?.[data.bodyFat.points.length - 1]?.percent };
  const metrics = { weight: html`<${WeightCard} data=${data} onLog=${() => log("weight")} />`, body_fat: html`<${BodyFatCard} data=${data} onLog=${() => log("body_fat")} />`, measurement: html`<${MeasurementsCard} data=${data} onLog=${(site) => log("measurement", { site })} />` };
  const missing = { weight: data?.weight, body_fat: data?.bodyFat, measurement: data?.measurements };
  return html`<${Page} wide title=${t("Progress")} class="pg">
    <${AwayNote} updatedAt=${data?.updatedAt} />
    <${RangeBar} range=${range} />
    ${!data ? html`<${Waiting} view=${view} />` : html`<div class="pg-cols" aria-busy=${view.loading ? "true" : undefined}>
      <div class="pg-col">
        <div class="stack pg-metric" style=${{ order: 1 }}>
          <div class="chips" role="group" aria-label=${t("What to show")}>${Object.keys(metrics).map((id) => html`<${Chip} key=${id} selected=${metric === id} icon=${KINDS[id].icon} color=${KINDS[id].color} onClick=${() => setMetric(id)}>${KINDS[id].title()}<//>`)}</div>
          ${missing[metric] === null && usesPhone(state) ? html`<${Card} title=${KINDS[metric].title()}><${OnPhone} /><//>` : metrics[metric]}
        </div>
        ${data.calories && html`<div style=${{ order: 4 }}><${CaloriesCard} data=${data} /></div>`}
        ${data.calories && html`<div style=${{ order: 5 }}><${BalanceCard} data=${data} /></div>`}
        ${water && data.water && html`<div style=${{ order: 7 }}><${WaterCard} data=${data} onLog=${() => log("water")} /></div>`}
      </div>
      <div class="pg-col">
        <div style=${{ order: 2 }}><${List}><${Row} icon="list" color="body" title=${t("History")} subtitle=${t("See, change or delete what you logged")} onClick=${() => setSheet({ type: "history" })} /><//></div>
        ${(recent.data || data).forecast && html`<div style=${{ order: 3 }}><${ForecastCard} data=${(recent.data || data).forecast} past=${past} goalKg=${num(data.weight?.goalKg)} /></div>`}
        <div style=${{ order: 6 }}><${MacrosCard} data=${data} /></div>
        <div style=${{ order: 8 }}><${RecapCard} data=${data} /></div>
      </div>
    </div>`}
    ${sheet?.type === "log" && html`<${EntrySheet} kind=${sheet.kind} site=${sheet.site} start=${latest[sheet.kind]} onClose=${() => setSheet(null)} />`}
    ${sheet?.type === "history" && html`<${HistorySheet} kind=${metric} kinds=${kinds} version=${data} onClose=${() => setSheet(null)} />`}
  <//>`;
}
