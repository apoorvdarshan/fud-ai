// Workouts: one day of training, with the rest timer, plans and history beside it.
import { html, useState, api, attempt, useView, useAppState, useWide, t, format, units, today, addDays, dayOf, navigate, listOf } from "/lib.js";
import { Button, Card, Empty, IconButton, Menu, Page, Stats } from "/ui.js";
import { BurnSheet, CardioSheet, CopySheet, ExerciseCard, PlansSheet } from "/pages/workouts/day.js";
import { Library } from "/pages/workouts/library.js";
import { isDone, namesOf } from "/pages/workouts/names.js";
import { RestCard, RestPill } from "/pages/workouts/timer.js";
import { AwayNote, OnPhone, Waiting, usesPhone } from "/pages/progress/parts.js";

const DAY = /^\d{4}-\d\d-\d\d$/;
/** Settings by key. */
const valuesOf = (data) => Object.fromEntries(listOf(data, "groups").flatMap((group) => group.settings || group.items || []).map((setting) => [setting.key, setting.value]));

function Week({ date, week, startsMonday, onPick }) {
  const day = dayOf(date).getDay();
  const start = addDays(date, -(startsMonday ? (day + 6) % 7 : day));
  const trained = new Set((week || []).filter((one) => one.done ?? one.trained ?? one.logged).map((one) => one.date));
  return html`<div class="wo-week"><${IconButton} icon="chevron-left" label=${t("Week before")} onClick=${() => onPick(addDays(date, -7))} />
    ${Array.from({ length: 7 }, (_, i) => addDays(start, i)).map((one) => html`<button type="button" key=${one} class=${one === date ? "on" : one === today() ? "today" : ""} aria-pressed=${one === date} aria-label=${`${format.date(one, "long")}${trained.has(one) ? `, ${t("trained")}` : ""}`} onClick=${() => onPick(one)}>
      <span>${format.date(one, "weekday").slice(0, 2)}</span><b class="num">${dayOf(one).getDate()}</b><i class=${trained.has(one) ? "yes" : ""}></i></button>`)}
    <${IconButton} icon="chevron-right" label=${t("Week after")} onClick=${() => onPick(addDays(date, 7))} /></div>`;
}

const HistoryCard = ({ history, onPick }) => html`<${Card} title=${t("Recent workouts")}>${!history.length ? html`<p class="muted">${t("Days you train show up here.")}</p>` : html`<div class="wo-history">${history.slice(0, 6).map((day) => html`<button type="button" key=${day.date} class="pressable" onClick=${() => onPick(day.date.slice(0, 10))}>
  <span class="line between"><b>${format.date(day.date, "relative")}</b><span class="muted small num">${[day.sets && t("{n} sets", { n: day.sets }), day.calories != null && format.kcal(day.calories)].filter(Boolean).join(" · ")}</span></span><span class="muted small">${namesOf(day)}</span></button>`)}</div>`}<//>`;

function Totals({ stats }) {
  const rows = [[t("This week"), stats.thisWeek != null && stats.goalPerWeek ? t("{n} of {goal}", { n: stats.thisWeek, goal: stats.goalPerWeek }) : stats.thisWeek ?? stats.weekSessions], [t("Last 28 days"), stats.last28Days], [t("Burned in 28 days"), stats.calories28Days ? format.kcal(stats.calories28Days) : null], [t("Workouts"), stats.total ?? stats.sessions], [t("Sets"), stats.sets], [t("Weight lifted"), stats.volumeKg == null ? null : `${format.number(units.weight.from(stats.volumeKg))} ${units.weight.unit}`], [t("Time"), stats.minutes == null ? null : format.duration(stats.minutes)], [t("Weeks in a row"), stats.streakWeeks]].filter(([, value]) => value !== null && value !== undefined);
  return rows.length ? html`<${Card} title=${t("Your training")}><dl class="pg-facts">${rows.map(([label, value]) => html`<div key=${label}><dt>${label}</dt><dd class="num">${typeof value === "number" ? format.number(value) : value}</dd></div>`)}</dl><//>` : null;
}

function Day({ date }) {
  const state = useAppState(), wide = useWide(1100);
  const view = useView("workouts", { date }, { keep: true });
  const settings = valuesOf(useView("settings", {}, { keep: true }).data);
  const [sheet, setSheet] = useState(null);
  const { data } = view;
  const go = (day) => navigate(`/workouts?date=${day}`, { replace: true });
  const library = () => navigate(`/workouts/library?date=${date}`);
  const session = data?.session || { exercises: [], calories: null }, exercises = session.exercises || [];
  const plans = data?.routines || (data?.plans || []).filter((plan) => plan.id && plan.name), history = data?.history || [];
  const sets = exercises.flatMap((exercise) => exercise.sets || []), done = sets.filter(isDone);
  const rest = settings.rest_seconds ?? 90;
  const close = () => setSheet(null);
  const restCard = html`<${RestCard} seconds=${rest} onLength=${(seconds) => attempt(() => api.act("set", { key: "rest_seconds", value: seconds }))} />`;
  const aside = data && html`${wide && restCard}
    <${Card} title=${t("Plans")} action=${html`<${Button} kind="plain" small onClick=${() => setSheet("plans")}>${plans.length ? t("See all") : t("Add")}<//>`}>${!plans.length ? html`<p class="muted">${t("Save a day as a plan and start from it next time.")}</p>` : html`<div class="wo-history">${plans.slice(0, 4).map((plan) => html`<button type="button" key=${plan.id} class="pressable" onClick=${() => setSheet("plans")}><b>${plan.name}</b><span class="muted small">${(plan.exercises || []).map((one) => one.name).join(", ")}</span></button>`)}</div>`}<//>
    <${HistoryCard} history=${history} onPick=${go} />${data.stats && html`<${Totals} stats=${data.stats} />`}`;
  const add = html`<div class="wo-add"><${Button} icon="plus" onClick=${library}>${t("Add exercise")}<//><${Button} kind="soft" icon="run" onClick=${() => setSheet("cardio")}>${t("Add cardio")}<//></div>`;
  return html`<${Page} title=${t("Workouts")} class="wo" aside=${aside} actions=${html`
      <${Button} kind="soft" icon="book" onClick=${library}>${t("Exercise library")}<//>
      <${Menu} kind="round" items=${[{ label: t("Copy from a day"), icon: "copy", onClick: () => setSheet("copy") }, { label: t("Plans"), icon: "list", onClick: () => setSheet("plans") }, { label: t("Training preferences"), icon: "sliders", onClick: () => navigate("/settings/tracking") }]} />`}>
    <${AwayNote} updatedAt=${data?.updatedAt} />
    <${Week} date=${date} week=${data?.week} startsMonday=${state.weekStartsOn !== 0 && settings.week_starts_monday !== false} onPick=${go} />
    ${!data ? html`<${Waiting} view=${view} />` : data.session === null && usesPhone(state) ? html`<${Card}><${OnPhone} /><//>` : html`
      <div class="wo-day-head"><h2>${format.date(date, "relative")}</h2>${date !== today() && html`<${Button} kind="plain" small onClick=${() => go(today())}>${t("Go to today")}<//>`}</div>
      ${exercises.length > 0 && html`<${Card} class="wo-stats"><${Stats} items=${[{ label: t("Sets done"), value: `${done.length}/${sets.length}` }, { label: t("Exercises"), value: exercises.length }, { label: t("Reps"), value: done.reduce((sum, set) => sum + (set.reps || 0), 0) }, { label: t("Burned"), value: html`<button type="button" class="wo-burn" onClick=${() => setSheet("burn")} aria-label=${t("Calories burned: {n}. Change", { n: format.kcal(session.calories) })}>${format.kcal(session.calories)}</button>` }]} /><//>`}
      ${exercises.map((exercise, i) => html`<${ExerciseCard} key=${exercise.id} exercise=${exercise} date=${date} scale=${settings.rpe_scale} rest=${rest} at=${i} count=${exercises.length} />`)}
      ${exercises.length ? add : html`<${Card}><${Empty} icon="workouts" color="burn" title=${date > today() ? t("Nothing planned for this day") : t("No workout on this day")} text=${t("Pick exercises, start from a plan, or copy a day you did before.")}
        action=${html`<div class="line wrap wo-start">${add}${plans.length > 0 && html`<${Button} kind="soft" icon="list" onClick=${() => setSheet("plans")}>${t("Use a plan")}<//>`}<${Button} kind="soft" icon="copy" onClick=${() => setSheet("copy")}>${t("Copy from a day")}<//></div>`} /><//>`}
      ${!wide && html`${restCard}<${RestPill} />`}`}
    ${sheet === "cardio" && html`<${CardioSheet} date=${date} onClose=${close} />`}
    ${sheet === "copy" && html`<${CopySheet} date=${date} history=${history.filter((day) => day.date.slice(0, 10) !== date)} onClose=${close} />`}
    ${sheet === "plans" && html`<${PlansSheet} date=${date} plans=${plans} exercises=${exercises} onClose=${close} />`}
    ${sheet === "burn" && html`<${BurnSheet} session=${session} onClose=${close} />`}
  <//>`;
}

export default function WorkoutsPage({ route }) {
  const asked = route?.query?.date, date = DAY.test(asked || "") ? asked : today();
  if (route?.parts?.[1] === "library") return html`<${Library} id=${route.parts[2] ? decodeURIComponent(route.parts[2]) : null} date=${date} />`;
  return html`<${Day} date=${date} />`;
}
