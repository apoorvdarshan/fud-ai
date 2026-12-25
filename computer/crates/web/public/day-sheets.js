// Water, fasts, weight and the day's nutrition.
import { html, useState, useEffect, api, attempt, t, format, units, useView, today, addDays, openSheet, listOf } from "/lib.js";
import { Sheet, Button, IconButton, Field, NumberField, Chip, Card, List, Row, Stats, Ring, Notice, Skeleton, SlantBar, LineChart, Segmented, FoodThumb, Empty, Icon, IconTile } from "/ui.js";
import { nutrientInfo } from "/food.js";

/** One setting of the `settings` view, wherever it is grouped. */
export const settingOf = (view, key) => (view?.groups || []).flatMap(group => group.settings || []).find(one => one.key === key)?.value;
export const presetsOf = view => { const list = settingOf(view, "water_presets"); return Array.isArray(list) && list.length ? list.map(one => one.ml ?? one).filter(ml => ml > 0) : units.water.unit === "oz" ? [237, 355, 473] : [250, 500, 750]; };
export const logWater = (ml, date) => attempt(() => api.call("log_water", { amount: +ml.toFixed(1), unit: "ml", ...(date ? { date } : {}) }), { done: t("Added {amount} of water", { amount: format.water(ml) }), undo: true });

export function WaterSheet({ args, onClose }) {
  const date = args.date || today();
  const { data } = useView("home", { date }), { data: settings } = useView("settings", {});
  const [amount, setAmount] = useState(null);
  const drinks = (data?.meals || []).flatMap(meal => meal.items).filter(item => item.type === "water").sort((a, b) => (a.at < b.at ? 1 : -1));
  const ml = amount ? units.water.to(amount) : 0, water = data?.water;
  const add = async () => { if (ml > 0 && ml <= 5000 && (await logWater(ml, date))) setAmount(null); };
  return html`<${Sheet} size="s" title=${date === today() ? t("Water") : t("Water on {day}", { day: format.date(date) })} onClose=${onClose}>
    ${water && html`<div class="center"><${Ring} size=${148} width=${13} color="water" value=${water.ml} goal=${water.goal}><span class="ring-text"><b>${format.water(water.ml, { unit: false })}</b><small>${t("of {goal}", { goal: format.water(water.goal) })}</small></span><//></div>`}
    <div class="presets">${presetsOf(settings).slice(0, 4).map(one => html`<${Button} key=${one} kind="soft" class="water" onClick=${() => logWater(one, date)}>+${format.water(one)}<//>`)}</div>
    <form class="line end" onSubmit=${event => { event.preventDefault(); add(); }}><div class="grow"><${NumberField} label=${t("Another amount")} unit=${units.water.unit} digits=${0} value=${amount} max=${Math.round(units.water.from(5000))} min=${1} onChange=${setAmount} /></div><${Button} type="submit" disabled=${!(ml > 0 && ml <= 5000)}>${t("Add")}<//></form>
    ${drinks.length > 0 && html`<${List} label=${t("Water today")}>${drinks.map(item => html`<${Row} key=${item.id} icon="water" color="water" title=${format.water(item.ml)} subtitle=${format.time(item.at)} trailing=${html`<${IconButton} icon="trash" size=${18} label=${t("Delete {amount}", { amount: format.water(item.ml) })} onClick=${() => attempt(() => api.call("delete_entry", { kind: "water", entry_id: item.id }), { done: t("Deleted"), undo: true })} />`} />`)}<//>`}<//>`;
}

export function WeightSheet({ args, onClose }) {
  const { data: goals } = useView("goals", {}), { data: home } = useView("home", { date: today() }), { data: progress } = useView("progress", { from: addDays(today(), -29), to: today() });
  const [value, setValue] = useState(null), [date, setDate] = useState(args.date && args.date <= today() ? args.date : today()), [busy, setBusy] = useState(false);
  const last = home?.weight?.kg ?? goals?.profile?.weightKg;
  const shown = value ?? (last ? +units.weight.from(last).toFixed(1) : null), kg = shown ? units.weight.to(shown) : 0, ok = kg >= 20 && kg <= 400;
  const save = async () => { if (!ok || busy) return; setBusy(true); const done = await attempt(() => api.call("log_weight", { value: +kg.toFixed(3), unit: "kg", date }), { done: t("Weight saved"), undo: true }); setBusy(false); if (done) onClose(); };
  const points = progress?.weight?.points || [];
  return html`<${Sheet} size="s" title=${t("Log weight")} onClose=${onClose} footer=${html`<${Button} busy=${busy} disabled=${!ok} onClick=${save}>${t("Save")}<//>`}>
    <form class="stack-l" onSubmit=${event => { event.preventDefault(); save(); }}>
      <div class="big-step"><${IconButton} icon="minus" kind="round" label=${t("Less")} disabled=${!shown} onClick=${() => setValue(+(shown - 0.1).toFixed(1))} /><${NumberField} label=${t("Weight")} hideLabel autofocus unit=${units.weight.unit} value=${shown} min=${Math.round(units.weight.from(20))} max=${Math.round(units.weight.from(400))} onChange=${setValue} /><${IconButton} icon="plus" kind="round" label=${t("More")} disabled=${!shown} onClick=${() => setValue(+(shown + 0.1).toFixed(1))} /></div>
      <${Field} type="date" label=${t("Day")} value=${date} max=${today()} onChange=${next => next && setDate(next)} /><button type="submit" hidden></button></form>
    ${points.length > 1 && html`<${Card} title=${t("Last 30 days")}><${LineChart} label=${t("Weight")} height=${130} legend=${false} format=${kg => format.weight(kg, { unit: false })} series=${[{ label: t("Weight"), points: points.map(one => ({ date: one.date, y: one.kg })), area: true }]} /><//>`}<//>`;
}

const localTime = iso => { const at = new Date(iso); return new Date(at - at.getTimezoneOffset() * 60000).toISOString().slice(0, 16); };
export function FastSheet({ args, onClose }) {
  const { data } = useView("fasting", {});
  const old = args.id ? listOf(data, "history").find(one => one.id === args.id) : null;
  const [hours, setHours] = useState(null), [from, setFrom] = useState(null), [to, setTo] = useState(null), [busy, setBusy] = useState(false), [, tick] = useState(0);
  useEffect(() => { const every = setInterval(() => tick(n => n + 1), 30_000); return () => clearInterval(every); }, []);
  if (!data) return html`<${Sheet} size="s" title=${t("Fast")} onClose=${onClose}><${Skeleton} lines=${4} /><//>`;
  const run = async (work, done, stay) => { setBusy(true); const answer = await attempt(work, { done, undo: true }); setBusy(false); if (answer && !stay) onClose(); };
  if (old) {
    const start = from || localTime(old.startedAt), end = to || localTime(old.endedAt), minutes = (new Date(end) - new Date(start)) / 60000, ok = minutes > 0 && new Date(end) <= new Date();
    return html`<${Sheet} size="s" title=${t("Change fast")} onClose=${onClose} footer=${html`<${Button} kind="danger" busy=${busy} onClick=${() => run(() => api.call("delete_entry", { kind: "fast", entry_id: old.id }), t("Deleted"))}>${t("Delete")}<//><${Button} busy=${busy} disabled=${!ok} onClick=${() => run(() => api.act("edit_entry", { kind: "fast", entry_id: old.id, startedAt: new Date(start).toISOString(), endedAt: new Date(end).toISOString() }), t("Saved"))}>${t("Save")}<//>`}>
      <${Field} type="datetime-local" label=${t("Started")} value=${start} onChange=${setFrom} /><${Field} type="datetime-local" label=${t("Ended")} value=${end} onChange=${setTo} error=${ok ? null : t("The end has to be after the start and not in the future.")} /><p class="muted">${t("Length: {time}", { time: ok ? format.duration(minutes) : "–" })}</p><//>`;
  }
  const active = data.active, goal = hours ?? active?.goalHours ?? data.goalHours ?? 16;
  if (active) {
    const minutes = (Date.now() - new Date(active.startedAt)) / 60000, whole = active.goalHours * 60;
    return html`<${Sheet} size="s" title=${t("Fasting")} onClose=${onClose} footer=${html`<${Button} busy=${busy} onClick=${() => run(() => api.call("end_fast"), t("Fast ended"))}>${t("End fast")}<//>`}>
      <div class="center"><${Ring} size=${176} width=${14} color="fast" value=${minutes} goal=${whole}><span class="ring-text"><b>${format.duration(minutes)}</b><small>${minutes >= whole ? t("Goal reached") : t("{time} left", { time: format.duration(whole - minutes) })}</small></span><//></div>
      <p class="muted center">${t("Started {day} at {time}. The goal is {n} hours.", { day: format.date(active.startedAt, "relative").toLowerCase(), time: format.time(active.startedAt), n: active.goalHours })}</p><//>`;
  }
  return html`<${Sheet} size="s" title=${t("Start a fast")} onClose=${onClose} footer=${html`<${Button} icon="play" busy=${busy} onClick=${() => run(() => api.call("start_fast", { goal_hours: goal }), t("Fast started"))}>${t("Start {n} hours", { n: goal })}<//>`}>
    <div class="chips center-chips">${[12, 14, 16, 18, 20, 24].map(n => html`<${Chip} key=${n} selected=${goal === n} onClick=${() => setHours(n)}>${t("{n} h", { n })}<//>`)}</div>
    <${NumberField} label=${t("Goal")} unit=${t("hours")} digits=${0} min=${1} max=${168} value=${goal} onChange=${n => n >= 1 && n <= 168 && setHours(n)} />
    <p class="muted small">${t("Until you end it, food can be planned but not logged.")}</p>
    ${data.history?.length > 0 && html`<${Stats} items=${[{ label: t("Streak"), value: t("{n} days", { n: data.streak || 0 }) }, { label: t("Average"), value: format.duration(data.average?.minutes) }, { label: t("Longest"), value: format.duration(data.longest?.minutes) }]} />`}<//>`;
}

export function NutritionSheet({ args, onClose }) {
  const date = args.date || today();
  const [open, setOpen] = useState(null);
  const { data, error } = useView("nutrition", { date }), { data: foods } = useView("nutrition", open ? { date, nutrient: open } : null);
  const amount = row => (row.key === "calories" ? format.kcal(row.value) : format.amount(row.value, row.unit)), goal = row => (row.key === "calories" ? format.kcal(row.goal) : format.amount(row.goal, row.unit));
  const list = listOf(foods, "foods").filter(food => food.value > 0), top = list.reduce((most, food) => Math.max(most, food.value), 0);
  return html`<${Sheet} size="l" class="nutrition" title=${t("Nutrition, {day}", { day: format.date(date, "relative") })} onClose=${onClose}>
    ${error && !data ? html`<${Notice} kind="bad">${error.message}<//>` : !data ? html`<${Skeleton} lines=${8} />` : html`<p class="muted small">${t("Press a row to see which foods it came from. A dash means no food says.")}</p>
    <div class="nutrition-groups">${(data.groups || []).map(group => html`<${Card} key=${group.title} title=${t(group.title)}>${group.rows.map(row => { const over = row.kind === "limit" && row.value > row.goal && row.goal > 0; return html`<div key=${row.key} class="nutri"><button type="button" class="pressable" aria-expanded=${open === row.key} disabled=${!(row.value > 0)} onClick=${() => setOpen(open === row.key ? null : row.key)}>
        <span class="nutri-line"><b>${row.label}</b><span class="num">${amount(row)}</span>${row.goal > 0 && html`<small class=${over ? "over" : ""}>${row.kind === "limit" ? t("limit {goal}", { goal: goal(row) }) : t("of {goal}", { goal: goal(row) })}</small>`}</span>
        ${row.goal > 0 && html`<${SlantBar} count=${16} height=${6} value=${row.value || 0} goal=${row.goal} color=${over ? "burn" : row.kind === "limit" ? "muted" : "accent"} />`}</button>
        ${open === row.key && html`<div class="nutri-foods">${!foods ? html`<${Skeleton} lines=${2} />` : list.length ? list.slice(0, 8).map(food => html`<button type="button" key=${food.id} onClick=${() => openSheet("food", { id: food.id })}><${FoodThumb} item=${food} size=${30} /><span>${food.name}</span><i style=${{ width: `${(food.value / top) * 100}%` }}></i><em>${amount({ ...row, value: food.value })}</em></button>`) : html`<p class="muted small">${t("No food says how much.")}</p>`}</div>`}</div>`; })}<//>`)}</div>`}<//>`;
}
