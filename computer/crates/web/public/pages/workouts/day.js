// One day of training: its exercises with their sets, and the sheets that change it.
import { html, useEffect, useRef, useState, api, attempt, t, format, units, parseNumber, today, addDays, navigate, openSheet, useAppState } from "/lib.js";
import { Button, Card, Chip, Field, Icon, IconButton, IconTile, Menu, NumberField, Row, Sheet, List, confirm, toast } from "/ui.js";
import { SCALES, describe, isCardio, isDone, namesOf } from "/pages/workouts/names.js";
import { clock, startRest } from "/pages/workouts/timer.js";

const act = (name, args, done) => attempt(() => api.act(name, args), done ? { done, undo: true } : {});

/** A number in a set. Saved when the person leaves the box or presses Enter. */
function Cell({ label, value, digits = 0, min = 0, max, placeholder, onSave }) {
  const shown = value === null || value === undefined ? "" : String(+(+value).toFixed(digits));
  const [text, setText] = useState(shown);
  const editing = useRef(false);
  useEffect(() => { if (!editing.current) setText(shown); }, [shown]);
  const number = parseNumber(text);
  const wrong = text.trim() !== "" && (number === null || number < min || number > max);
  const save = () => { editing.current = false; if (wrong) { setText(shown); toast(t("{label} goes from {min} to {max}.", { label, min, max: format.number(max) }), { bad: true }); return; } if (text.trim() !== shown) onSave(text.trim() === "" ? null : number); };
  return html`<input class="wo-cell" inputmode="decimal" autocomplete="off" aria-label=${label} aria-invalid=${wrong ? "true" : undefined} placeholder=${placeholder} value=${text}
    onFocus=${(event) => { editing.current = true; event.currentTarget.select(); }} onInput=${(event) => setText(event.currentTarget.value)} onBlur=${save} onKeyDown=${(event) => { if (event.key === "Enter") event.currentTarget.blur(); if (event.key === "Escape") { editing.current = false; setText(shown); } }} />`;
}

function Sets({ exercise, date, scale, rest }) {
  const unit = units.weight, [least, most] = SCALES[scale] || SCALES.strength;
  const save = (set, changes) => act("workout_set", { exercise_id: exercise.id, id: set.id, ...changes });
  const tick = async (set) => {
    if (!set.reps && !isDone(set)) { toast(t("Enter the reps first."), { bad: true }); return; }
    if (await save(set, { done: !isDone(set) }) && !isDone(set) && date === today()) startRest(rest);
  };
  return html`<div class="wo-sets" role="table" aria-label=${t("Sets of {name}", { name: exercise.name })}>
    <div class="wo-set wo-names" role="row"><span role="columnheader">${t("Set")}</span><span role="columnheader">${unit.unit}</span><span role="columnheader">${t("Reps")}</span><span role="columnheader">${t("RPE")}</span><span role="columnheader"><span class="visually-hidden">${t("Done")}</span></span><span></span></div>
    ${exercise.sets.map((set, i) => html`<div class=${isDone(set) ? "wo-set done" : "wo-set"} role="row" key=${set.id}>
      <span role="rowheader" class="wo-number">${i + 1}</span>
      <${Cell} label=${t("Weight of set {n}", { n: i + 1 })} digits=${1} max=${Math.round(unit.from(1000))} placeholder="–" value=${set.weightKg == null ? null : unit.from(set.weightKg)} onSave=${(n) => save(set, { weightKg: n === null ? null : +unit.to(n).toFixed(3) })} />
      <${Cell} label=${t("Reps of set {n}", { n: i + 1 })} max=${999} placeholder="–" value=${set.reps} onSave=${(n) => save(set, { reps: n })} />
      <${Cell} label=${t("Effort of set {n}", { n: i + 1 })} digits=${1} min=${least} max=${most} placeholder="–" value=${set.effort} onSave=${(n) => save(set, { effort: n })} />
      <button type="button" class="wo-tick" role="checkbox" aria-checked=${isDone(set) ? "true" : "false"} aria-label=${t("Set {n} done", { n: i + 1 })} onClick=${() => tick(set)}><${Icon} name="check" size=${17} /></button>
      <${IconButton} icon="close" size=${15} label=${t("Remove set {n}", { n: i + 1 })} onClick=${() => act("workout_set", { exercise_id: exercise.id, id: set.id, remove: true }, t("Set removed"))} />
    </div>`)}
  </div>`;
}

function TimeSheet({ exercise, date, onClose }) {
  const [minutes, setMinutes] = useState(exercise.minutes ?? null);
  const save = async () => { if (await act("workout_edit", { id: exercise.id, minutes }, t("Saved"))) onClose(); };
  return html`<${Sheet} size="s" title=${exercise.name} onClose=${onClose} footer=${html`<${Button} disabled=${minutes !== null && !(minutes > 0 && minutes <= 1440)} onClick=${save}>${t("Save")}<//>`}>
    <${NumberField} label=${t("Time")} unit=${t("min")} value=${minutes} min=${1} max=${1440} digits=${0} onChange=${setMinutes} /><//>`;
}
function NoteSheet({ exercise, date, onClose }) {
  const [note, setNote] = useState(exercise.note || "");
  const save = async () => { if (await act("workout_note", { id: exercise.id, note: note.trim() || null }, t("Saved"))) onClose(); };
  return html`<${Sheet} size="s" title=${t("Note")} onClose=${onClose} footer=${html`<${Button} onClick=${save}>${t("Save")}<//>`}><${Field} multiline label=${exercise.name} maxlength="500" value=${note} onChange=${setNote} /><//>`;
}

/** Counts on from what the diary knows; the time only counts once it is saved. */
function Stopwatch({ exercise }) {
  const { running, seconds = 0 } = exercise.timer;
  const start = useRef(Date.now()), [, redraw] = useState(0);
  useEffect(() => {
    start.current = Date.now();
    if (!running) return;
    const tick = setInterval(() => redraw((n) => n + 1), 500);
    return () => clearInterval(tick);
  }, [running, seconds]);
  const now = seconds + (running ? Math.floor((Date.now() - start.current) / 1000) : 0);
  const set = (state, done) => act("workout_timer", { id: exercise.id, state }, done);
  return html`<div class="wo-watch"><b class="num" role="timer" aria-label=${t("Time so far")}>${clock(now)}</b>
    <${Button} small kind=${running ? "soft" : "primary"} icon=${running ? "pause" : "play"} onClick=${() => set(running ? "pause" : "start")}>${running ? t("Pause") : now > 0 ? t("Go on") : t("Start")}<//>
    ${now > 0 && html`<${Button} small kind="soft" icon="check" onClick=${() => set("save", t("Time saved"))}>${t("Save time")}<//><${Button} small kind="plain" onClick=${() => set("reset")}>${t("Discard")}<//>`}</div>`;
}

export function ExerciseCard({ exercise, date, scale, rest, at, count }) {
  const [sheet, setSheet] = useState(null);
  const cardio = isCardio(exercise), sets = exercise.sets || [];
  // A new set starts with the reps and weight of the one before it.
  const addSet = () => act("workout_set", { exercise_id: exercise.id, effort: null, done: false });
  const move = (by) => act("workout_move", { id: exercise.id, to: at + by });
  const open = exercise.catalogId ? () => navigate(`/workouts/library/${encodeURIComponent(exercise.catalogId)}`) : undefined;
  return html`<${Card} class="wo-exercise">
    <header><${IconTile} icon=${cardio ? "run" : "workouts"} color="burn" size=${44} />
      <div class="grow">${open ? html`<button type="button" class="wo-title" onClick=${open}>${exercise.name}</button>` : html`<h3>${exercise.name}</h3>`}<p class="muted small">${describe(exercise)}</p></div>
      <${Menu} label=${t("More for {name}", { name: exercise.name })} items=${[
        open && { label: t("History and how to"), icon: "chart", onClick: open }, { label: exercise.note ? t("Change note") : t("Add a note"), icon: "text", onClick: () => setSheet("note") }, { label: exercise.minutes ? t("Change time") : t("Add time"), icon: "clock", onClick: () => setSheet("time") },
        at > 0 && { label: t("Move up"), icon: "chevron-up", onClick: () => move(-1) }, at < count - 1 && { label: t("Move down"), icon: "chevron-down", onClick: () => move(1) }, "-",
        { label: t("Remove"), icon: "trash", danger: true, onClick: () => act("workout_remove", { id: exercise.id }, t("Exercise removed")) }]} />
    </header>
    ${sets.length > 0 && html`<${Sets} exercise=${exercise} date=${date} scale=${scale} rest=${rest} />`}
    ${cardio && exercise.timer && !exercise.minutes && html`<${Stopwatch} exercise=${exercise} />`}
    ${(cardio || exercise.minutes) && !(exercise.timer?.running || exercise.timer?.seconds > 0 && !exercise.minutes) && html`<button type="button" class="wo-time pressable" onClick=${() => setSheet("time")}><${Icon} name="clock" size=${18} /><b class="num">${exercise.minutes ? format.duration(exercise.minutes) : t("Add the time")}</b>${exercise.calories ? html`<span class="muted">${format.kcal(exercise.calories)}</span>` : null}<${Icon} name="edit" size=${15} class="row-arrow" /></button>`}
    ${exercise.note && html`<p class="wo-note muted">${exercise.note}</p>`}
    ${!cardio && html`<div><${Button} small kind="soft" icon="plus" onClick=${addSet}>${t("Add set")}<//></div>`}
    ${sheet === "note" && html`<${NoteSheet} exercise=${exercise} date=${date} onClose=${() => setSheet(null)} />`}
    ${sheet === "time" && html`<${TimeSheet} exercise=${exercise} date=${date} onClose=${() => setSheet(null)} />`}
  <//>`;
}

const ACTIVITIES = () => [["Walking", t("Walking")], ["Running", t("Running")], ["Cycling", t("Cycling")], ["Swimming", t("Swimming")], ["Rowing", t("Rowing")], ["Hiking", t("Hiking")]];
export function CardioSheet({ date, onClose }) {
  const [activity, setActivity] = useState("Walking");
  const [minutes, setMinutes] = useState(30);
  const [calories, setCalories] = useState(null);
  const ok = activity.trim() && minutes > 0 && minutes <= 1440;
  const save = async () => {
    const args = { activity: activity.trim(), minutes, date };
    if (calories !== null) args.calories = Math.round(units.energy.to(calories));
    if (await attempt(() => api.call("log_cardio", args), { done: t("Added"), undo: true })) onClose();
  };
  return html`<${Sheet} title=${t("Add cardio")} onClose=${onClose} footer=${html`<${Button} disabled=${!ok} onClick=${save}>${t("Add")}<//>`}>
    <div class="chips">${ACTIVITIES().map(([key, label]) => html`<${Chip} key=${key} selected=${activity === key} onClick=${() => setActivity(key)}>${label}<//>`)}</div>
    <${Field} label=${t("Activity")} value=${activity} maxlength="60" onChange=${setActivity} />
    <${NumberField} label=${t("Time")} unit=${t("min")} digits=${0} min=${1} max=${1440} value=${minutes} onChange=${setMinutes} />
    <${NumberField} label=${t("Calories burned")} unit=${units.energy.unit} digits=${0} value=${calories} onChange=${setCalories} hint=${t("Leave empty and Fud AI estimates it.")} />
  <//>`;
}

export function CopySheet({ date, history, onClose }) {
  const [from, setFrom] = useState(history[0]?.date?.slice(0, 10) || addDays(date, -7));
  const copy = async () => { if (await act("workout_copy_day", { from, to: date }, t("Copied to {day}", { day: format.date(date, "relative") }))) onClose(); };
  return html`<${Sheet} title=${t("Copy from a day")} onClose=${onClose} footer=${html`<${Button} disabled=${!from || from === date} onClick=${copy}>${t("Copy")}<//>`}>
    ${history.length > 0 && html`<${List} label=${t("Recent workouts")}>${history.slice(0, 5).map((day) => html`<${Row} key=${day.date} title=${format.date(day.date, "medium")} subtitle=${namesOf(day)} selected=${from === day.date.slice(0, 10)} chevron=${false} value=${from === day.date.slice(0, 10) ? html`<${Icon} name="check" size=${18} class="accent" />` : null} onClick=${() => setFrom(day.date.slice(0, 10))} />`)}<//>`}
    <${Field} type="date" label=${t("Or another day")} value=${from} onChange=${setFrom} />
    <p class="muted small">${t("The sets come over with their reps and weights, not done yet.")}</p>
  <//>`;
}

export function PlansSheet({ date, plans, exercises, onClose }) {
  const [name, setName] = useState("");
  const save = async () => { if (await act("workout_plan", { date, name: name.trim() }, t("Plan saved"))) setName(""); };
  const use = async (plan) => { if (await act("workout_plan", { id: plan.id, date }, t("{name} added", { name: plan.name }))) onClose(); };
  const remove = async (plan) => { if (await confirm({ title: t("Delete {name}?", { name: plan.name }), text: t("Workouts you logged with it stay."), danger: true })) act("workout_plan", { id: plan.id, delete: true }, t("Deleted")); };
  return html`<${Sheet} title=${t("Plans")} onClose=${onClose}>
    ${plans.length === 0 && html`<p class="muted">${t("A plan is a list of exercises you can start a day from.")}</p>`}
    ${plans.map((plan) => html`<${Card} key=${plan.id}><div class="line"><div class="grow"><h3>${plan.name}</h3><p class="muted small">${t("{n} exercises", { n: plan.exercises?.length || 0 })}</p></div>
      <${Button} small onClick=${() => use(plan)}>${t("Use")}<//><${IconButton} icon="trash" size=${18} label=${t("Delete {name}", { name: plan.name })} onClick=${() => remove(plan)} /></div>
      <ul class="wo-plan muted small">${(plan.exercises || []).map((one, i) => html`<li key=${i}><span>${one.name}</span><span class="num">${planned(one)}</span></li>`)}</ul><//>`)}
    ${exercises.length > 0 && html`<form class="wo-save" onSubmit=${(event) => { event.preventDefault(); if (name.trim()) save(); }}><${Field} label=${t("Save this day as a plan")} placeholder=${t("Push day")} maxlength="60" value=${name} onChange=${setName} /><${Button} type="submit" kind="soft" disabled=${!name.trim()}>${t("Save")}<//></form>`}
  <//>`;
}
const planned = (one) => {
  if (Array.isArray(one.sets)) return one.sets.length ? `${one.sets.length} × ${one.sets[0].reps ?? "–"}` : format.duration(one.minutes);
  return one.sets ? `${one.sets} × ${one.reps ?? "–"}` : one.minutes ? format.duration(one.minutes) : "";
};

/** What each exercise burned. The AI gives one number for the day, shared out by how much each exercise was. */
export function BurnSheet({ session, onClose }) {
  const state = useAppState();
  const exercises = session.exercises || [];
  const shown = (kcal) => (kcal == null ? null : Math.round(units.energy.from(kcal)));
  const [values, setValues] = useState(() => exercises.map((exercise) => shown(exercise.calories)));
  const [busy, setBusy] = useState(false);
  const ask = async () => {
    setBusy(true);
    const answer = await attempt(async () => { const goals = await api.view("goals").catch(() => null); return api.ai("estimateWorkout", { session, profile: goals?.profile || {} }); });
    setBusy(false);
    if (answer?.calories == null) return;
    const parts = exercises.map((exercise) => exercise.minutes || (exercise.sets || []).filter(isDone).length * 3), all = parts.reduce((sum, part) => sum + part, 0);
    if (all > 0) setValues(parts.map((part) => shown((answer.calories * part) / all)));
  };
  const save = async () => {
    for (const [i, exercise] of exercises.entries()) {
      if (values[i] === shown(exercise.calories)) continue;
      if (!await act("workout_edit", { id: exercise.id, calories: values[i] === null ? null : Math.round(units.energy.to(values[i])) })) return;
    }
    toast(t("Saved")); onClose();
  };
  return html`<${Sheet} title=${t("Calories burned")} onClose=${onClose} footer=${html`<${Button} disabled=${busy} onClick=${save}>${t("Save")}<//>`}>
    <p class="muted">${session.calories == null ? t("Fud AI works this out once a set has reps or an exercise has a time.") : t("Fud AI's estimate for this day is {n}. Type your own numbers if you know better.", { n: format.kcal(session.calories) })}</p>
    ${exercises.map((exercise, i) => html`<${NumberField} key=${exercise.id} label=${exercise.name} unit=${units.energy.unit} digits=${0} min=${0} max=${Math.round(units.energy.from(5000))} placeholder=${t("Fud AI's estimate")} value=${values[i]} onChange=${(value) => setValues((now) => now.map((one, at) => (at === i ? value : one)))} />`)}
    <${Button} kind="soft" icon="ai" busy=${busy} onClick=${state.ai?.ready ? ask : () => openSheet("connect-ai")}>${t("Estimate with AI")}<//>
    <p class="muted small">${t("Burned calories are rough. They don't change your calorie goal.")}</p>
  <//>`;
}
