// Personal info, goals and nutrition, and what is tracked.
import { html, useState, api, attempt, useView, useAppState, t, format, units, today } from "/lib.js";
import { Button, Card, Field, Icon, IconButton, List, NumberField, Row, Segmented, Select, SlantBar, Sheet, Toggle, confirm } from "/ui.js";
import { Waiting, usesPhone } from "/pages/progress/parts.js";
import { EntrySheet } from "/pages/progress/logs.js";
import { Amount, PhoneSays, Switch, Title, save, useSettings } from "/pages/settings/bits.js";

const put = (field, value, done = t("Saved")) => attempt(() => api.call("update_profile", { field, value }), { done });
const sexes = () => ({ male: t("Male"), female: t("Female") });

/** One value of the profile. */
function EditSheet({ title, field, start, kind = "text", unit, min, max, digits = 1, to = (n) => n, hint, onClose }) {
  const [value, setValue] = useState(start ?? (kind === "number" ? null : ""));
  const [busy, setBusy] = useState(false);
  const ok = kind === "number" ? value !== null && value >= min && value <= max : String(value).trim() !== "";
  const go = async () => { if (!ok || busy) return; setBusy(true); const done = await put(field, kind === "number" ? +to(value).toFixed(2) : String(value).trim()); setBusy(false); if (done) onClose(); };
  return html`<${Sheet} size="s" title=${title} onClose=${onClose} footer=${html`<${Button} disabled=${!ok} busy=${busy} onClick=${go}>${t("Save")}<//>`}>
    <form class="stack" onSubmit=${(event) => { event.preventDefault(); go(); }}>
      ${kind === "number" ? html`<${NumberField} label=${title} unit=${unit} min=${min} max=${max} digits=${digits} value=${value} hint=${hint} onChange=${setValue} />` : html`<${Field} label=${title} type=${kind} max=${kind === "date" ? today() : undefined} maxlength="60" value=${value} hint=${hint} onChange=${setValue} />`}
      <button type="submit" hidden></button></form><//>`;
}

/** Feet and inches in two boxes, or centimeters. */
function HeightSheet({ cm, onClose }) {
  const feet = units.length.unit === "in", inches = Math.round((cm || 170) / 2.54);
  const [one, setOne] = useState(feet ? Math.floor(inches / 12) : cm);
  const [two, setTwo] = useState(inches % 12);
  const value = feet ? ((one || 0) * 12 + (two || 0)) * 2.54 : one;
  const ok = value >= 100 && value <= 250;
  const go = async () => { if (ok && await put("height_cm", +value.toFixed(1))) onClose(); };
  return html`<${Sheet} size="s" title=${t("Height")} onClose=${onClose} footer=${html`<${Button} disabled=${!ok} onClick=${go}>${t("Save")}<//>`}>
    ${feet ? html`<div class="cols"><${NumberField} label=${t("Feet")} unit="ft" digits=${0} min=${3} max=${8} value=${one} onChange=${setOne} /><${NumberField} label=${t("Inches")} unit="in" digits=${0} min=${0} max=${11} value=${two} onChange=${setTwo} /></div>` : html`<${NumberField} label=${t("Height")} unit="cm" min=${100} max=${250} value=${one} onChange=${setOne} />`}<//>`;
}

export function ProfileSection() {
  const view = useView("goals", {}, { keep: true });
  const [open, setOpen] = useState(null);
  const person = view.data?.profile;
  if (!person) return html`<${Waiting} view=${view} />`;
  const close = () => setOpen(null), percent = (n) => (n == null ? t("Not set") : `${format.number(n, 1)}%`);
  return html`<${PhoneSays} />
    <${List} label=${t("Personal info")}>
      <${Row} icon="user" title=${t("Name")} value=${person.name || t("Not set")} onClick=${() => setOpen("name")} />
      <${Row} icon="body" color="body" title=${t("Sex")} subtitle=${t("The calorie formula needs it.")} trailing=${html`<${Select} label=${t("Sex")} value=${person.sex} options=${Object.entries(sexes()).map(([value, label]) => ({ value, label }))} onChange=${(sex) => put("sex", sex)} />`} />
      <${Row} icon="calendar" color="fast" title=${t("Birthday")} value=${person.birthday ? format.date(person.birthday, "short") : t("Not set")} onClick=${() => setOpen("birthday")} />
      <${Row} icon="ruler" color="body" title=${t("Height")} value=${person.heightCm ? format.height(person.heightCm) : t("Not set")} onClick=${() => setOpen("height")} />
    <//>
    <${List} label=${t("Body")}>
      <${Row} icon="weight" color="body" title=${t("Weight")} value=${person.weightKg ? format.weight(person.weightKg) : t("Not set")} onClick=${() => setOpen("weight")} />
      <${Row} icon="percent" color="body" title=${t("Body fat")} value=${person.bodyFat === undefined ? t("Log") : percent(person.bodyFat)} onClick=${() => setOpen("body_fat")} />
      <${Row} icon="target" title=${t("Goal body fat")} value=${percent(person.goalBodyFat)} onClick=${() => setOpen("goalFat")} />
    <//>
    <p class="muted small st-says">${t("Age, height, weight and sex go into your calorie goal. A new weight or body fat is added to your log.")}</p>
    ${open === "name" && html`<${EditSheet} title=${t("Name")} field="name" start=${person.name} onClose=${close} />`}
    ${open === "birthday" && html`<${EditSheet} title=${t("Birthday")} field="birthday" kind="date" start=${person.birthday} onClose=${close} />`}
    ${open === "height" && html`<${HeightSheet} cm=${person.heightCm} onClose=${close} />`}
    ${(open === "weight" || open === "body_fat") && html`<${EntrySheet} kind=${open} start=${open === "weight" ? person.weightKg : person.bodyFat} onClose=${close} />`}
    ${open === "goalFat" && html`<${EditSheet} title=${t("Goal body fat")} field="goal_body_fat_percent" kind="number" unit="%" min=${2} max=${75} start=${person.goalBodyFat} hint=${t("Log your body fat once before setting a goal.")} onClose=${close} />`}`;
}

export const ACTIVITY = () => [
  ["sedentary", t("Sedentary"), t("Mostly seated, little or no planned exercise. Under 5,000 steps a day.")],
  ["light", t("Light"), t("Mostly seated, light exercise 1 to 3 days a week. 5,000 to 7,499 steps a day.")],
  ["moderate", t("Moderate"), t("Gym, cardio or sport 3 to 5 days a week. 7,500 to 9,999 steps a day.")],
  ["active", t("Active"), t("Training most days, or a job on your feet. 10,000 to 12,499 steps a day.")],
  ["veryActive", t("Very active"), t("Hard training 6 or 7 days a week, or demanding physical work. 12,500 to 14,999 steps a day.")],
  ["extraActive", t("Extra active"), t("Competitive sport, training twice a day, or heavy manual work plus training. 15,000 steps a day or more.")],
];
function ActivitySheet({ value, onClose }) {
  return html`<${Sheet} title=${t("Activity level")} onClose=${onClose}><${List}>${ACTIVITY().map(([key, name, text]) => html`<${Row} key=${key} title=${name} subtitle=${text} selected=${key === value} chevron=${false} value=${key === value ? html`<${Icon} name="check" class="accent" />` : null} onClick=${async () => { if (await put("activity_level", key)) onClose(); }} />`)}<//><//>`;
}

const KCAL = { protein: 4, carbs: 4, fat: 9 };
const COLOR = { protein: "accent", carbs: "water", fat: "burn" };
const macroNames = () => ({ protein: t("Protein"), carbs: t("Carbs"), fat: t("Fat") });

function Calories({ goals, phone, adaptive }) {
  const now = goals.current || goals, pinned = goals.pinned || [], formula = goals.formula;
  const locked = adaptive;
  const set = (key, value) => value !== null && attempt(() => (phone ? api.call("update_setting", { key: key === "calories" ? "calorie_goal" : `${key}_goal_g`, value }) : api.act("set_goals", { [key]: value })), { done: t("Saved"), undo: !phone });
  const pin = (key) => attempt(() => api.act("set_goals", pinned.includes(key) ? { unpin: key } : { pin: key }));
  const isPinned = (key) => pinned.includes(key);
  const Pin = ({ id, name }) => (goals.pinned && !locked ? html`<${IconButton} icon="lock" size=${17} class="st-pin" pressed=${isPinned(id)} label=${isPinned(id) ? t("Unpin {name}", { name }) : t("Pin {name}", { name })} onClick=${() => pin(id)} />` : null);
  const total = Object.keys(KCAL).reduce((sum, key) => sum + (now[key] || 0) * KCAL[key], 0) || 1;
  const own = goals.custom && Object.values(goals.custom).some((one) => one != null);
  return html`<${Card} class="st-goal">
    <div class="st-calories"><div><span class="field-label">${t("Calories a day")}</span><div class="line"><${Amount} label=${t("Calories")} unit=${units.energy.unit} value=${now.calories == null ? null : units.energy.from(now.calories)} min=${units.energy.from(800)} max=${units.energy.from(10000)} disabled=${locked} onSave=${(n) => set("calories", n === null ? null : Math.round(units.energy.to(n)))} /><${Pin} id="calories" name=${t("Calories")} /></div></div>
      ${goals.maintenance != null && html`<dl><div><dt>${t("Maintenance")}</dt><dd class="num">${format.kcal(goals.maintenance)}</dd></div>${formula && html`<div><dt>${t("From the formula")}</dt><dd class="num">${format.kcal(formula.calories)}</dd></div>`}</dl>`}</div>
    <div class="st-macros">${Object.entries(macroNames()).map(([key, name]) => html`<div key=${key}><div class="line between"><b>${name}</b><span class="muted small num">${now[key] == null ? "" : `${Math.round((now[key] * KCAL[key] * 100) / total)}%`}</span></div>
      <${SlantBar} value=${(now[key] || 0) * KCAL[key]} goal=${total} count=${14} color=${COLOR[key]} />
      <div class="line"><${Amount} label=${name} unit="g" value=${now[key]} max=${1000} disabled=${locked} onSave=${(n) => set(key, n)} /><${Pin} id=${key} name=${name} /></div></div>`)}</div>
    <div class="line between wrap"><p class="muted small st-why">${locked ? t("Adaptive goals set these each week. Turn that off to type your own.") : goals.pinned ? t("Change one and the others follow. Pin up to two macros to keep them as they are.") : t("Change one and the phone works out the others.")}</p>
      ${!phone && !locked && html`<${Button} kind=${own ? "soft" : "plain"} small icon="refresh" onClick=${async () => { if (!own || await confirm({ title: t("Use the formula again?"), text: t("Your own calories and macros are replaced."), action: t("Use the formula") })) attempt(() => api.act("set_goals", { recalculate: true }), { done: t("Worked out again"), undo: true }); }}>${own ? t("Use the formula") : t("Work out again")}<//>`}</div>
  <//>`;
}

function Nutrients({ list, phone }) {
  const groups = [...new Set(list.map((one) => one.group || ""))];
  const set = (one, value) => attempt(() => api.act("set_nutrient_goal", { key: one.key, value }));
  const changed = list.filter((one) => one.default != null && (one.value ?? one.goal) !== one.default);
  return html`<${Title} text=${t("A goal is something to reach, a limit something to stay under.")} action=${changed.length > 0 && html`<${Button} kind="plain" small onClick=${async () => { if (await confirm({ title: t("Reset all nutrient goals?"), text: t("They go back to the usual amounts."), action: t("Reset") })) for (const one of changed) if (!await set(one, null)) return; }}>${t("Reset all")}<//>`}>${t("Other nutrients")}<//>
    <div class="st-columns">${groups.map((group) => html`<${Card} key=${group} title=${group === "Detailed Nutrition" ? t("Fiber, sugar and fats") : group}><div class="st-nutrients">${list.filter((one) => (one.group || "") === group).map((one) => { const value = one.value ?? one.goal; return html`<div key=${one.key}>
      <span class="grow">${one.label} <small class="muted">${one.kind === "limit" ? t("limit") : t("goal")}</small></span>
      ${one.default != null && (one.value ?? one.goal) !== one.default && html`<${IconButton} icon="undo" size=${16} label=${t("Reset {name} to {n}", { name: one.label, n: `${format.number(one.default, 1)} ${one.unit}` })} onClick=${() => set(one, null)} />`}
      ${phone ? html`<b class="num">${format.amount(value, one.unit)}</b>` : html`<${Amount} label=${one.label} unit=${one.unit} digits=${1} value=${value} min=${one.min ?? 0} max=${one.max ?? 100000} onSave=${(n) => set(one, n)} />`}</div>`; })}</div><//>`)}</div>`;
}

export function GoalsSection() {
  const state = useAppState(), phone = usesPhone(state), settings = useSettings();
  const view = useView("goals", {}, { keep: true });
  const [open, setOpen] = useState(null);
  const goals = view.data, person = goals?.profile;
  if (!person) return html`<${Waiting} view=${view} />`;
  const adaptive = settings.value("adaptive_goals") ?? (typeof goals.adaptive === "boolean" ? goals.adaptive : goals.adaptive?.on) ?? false;
  const unit = units.weight, level = ACTIVITY().find(([key]) => key === person.activity);
  const close = () => setOpen(null), lose = person.goal === "lose";
  return html`<${PhoneSays} />
    <${Card} title=${t("Weight goal")}><div class="stack-l"><${Segmented} accent label=${t("Weight goal")} value=${person.goal} onChange=${(goal) => put("goal", goal)} options=${[{ value: "lose", label: t("Lose") }, { value: "maintain", label: t("Maintain") }, { value: "gain", label: t("Gain") }]} />
      <div class="st-lines">
        ${person.goal !== "maintain" && html`<${Row} title=${t("Goal weight")} value=${person.goalWeightKg ? format.weight(person.goalWeightKg) : t("Not set")} onClick=${() => setOpen("weight")} />
          <${Row} title=${t("Weekly change")} trailing=${html`<${Select} label=${t("Weekly change")} value=${person.weeklyChangeKg} onChange=${(kg) => put("weekly_change_kg", kg)} options=${[0.25, 0.5, 1].map((kg) => ({ value: kg, label: `${format.number(unit.from(kg), 2)} ${unit.unit}` }))} />`} />`}
        <${Row} title=${t("Activity level")} subtitle=${level?.[2]} value=${level?.[1]} onClick=${() => setOpen("activity")} />
      </div></div><//>
    <${Calories} goals=${goals} phone=${phone} adaptive=${adaptive} />
    ${settings.of("adaptive_goals") && html`<${List}><${Row} icon="trend-up" color="food" title=${t("Adaptive goals")} subtitle=${t("Each week, your goal follows what you logged and how your weight really changed.")} trailing=${html`<${Toggle} label=${t("Adaptive goals")} value=${adaptive} onChange=${(on) => save("adaptive_goals", on)} />`} /><//>`}
    ${goals.nutrients?.length > 0 && html`<${Nutrients} list=${goals.nutrients} phone=${phone} />`}
    ${open === "activity" && html`<${ActivitySheet} value=${person.activity} onClose=${close} />`}
    ${open === "weight" && html`<${EditSheet} title=${t("Goal weight")} field="goal_weight_kg" kind="number" unit=${unit.unit} start=${person.goalWeightKg == null ? null : +unit.from(person.goalWeightKg).toFixed(1)} to=${unit.to}
      min=${Math.ceil(unit.from(lose || !person.weightKg ? 20 : person.weightKg) * 10) / 10} max=${Math.floor(unit.from(lose && person.weightKg ? person.weightKg : 500) * 10) / 10} hint=${person.weightKg ? (lose ? t("Below your weight now, {n}.", { n: format.weight(person.weightKg) }) : t("Above your weight now, {n}.", { n: format.weight(person.weightKg) })) : undefined} onClose=${close} />`}`;
}

const clockOf = (minute) => `${String(Math.floor(minute / 60)).padStart(2, "0")}:${String(minute % 60).padStart(2, "0")}`;
const choicesOf = (setting) => (setting?.choices || []).map((one) => ({ value: one.value, label: t(one.label) }));

export function TrackingSection() {
  const settings = useSettings(), { of, value } = settings;
  if (!settings.view.data) return html`<${Waiting} view=${settings.view} />`;
  const water = units.water, presets = value("water_presets"), fast = value("fasting_goal_minutes");
  const small = water.unit === "oz" ? 1 : 0;
  return html`<${PhoneSays} />
    <${List} label=${t("Water")}>
      <${Switch} settings=${settings} id="water_tracking" icon="water" color="water" title=${t("Water")} subtitle=${t("Log what you drink and see it next to your food.")} />
      ${value("water_tracking") && of("water_goal_ml") && html`<${Row} title=${t("Daily water goal")} trailing=${html`<${Amount} label=${t("Daily water goal")} unit=${water.unit} value=${water.from(value("water_goal_ml"))} min=${Math.ceil(water.from(250))} max=${Math.floor(water.from(10000))} onSave=${(n) => n !== null && save("water_goal_ml", Math.round(water.to(n)))} />`} />`}
      ${value("water_tracking") && Array.isArray(presets) && html`<div class="row st-presets"><span class="row-text"><span class="row-title">${t("Quick amounts")}</span><span class="row-sub">${t("The three buttons when you add water.")}</span></span>
        <div class="line">${presets.map((ml, i) => html`<${Amount} key=${i} label=${t("Quick amount {n}", { n: i + 1 })} unit=${water.unit} digits=${small} value=${water.from(ml)} min=${1} max=${Math.floor(water.from(5000))} onSave=${(n) => n !== null && attempt(() => api.act("set", { key: "water_presets", value: presets.map((one, at) => (at === i ? Math.round(water.to(n)) : one)) }))} />`)}</div></div>`}
    <//>
    <${List} label=${t("Fasting")}>
      <${Switch} settings=${settings} id="fasting_tracking" icon="fast" color="fast" title=${t("Fasting")} subtitle=${t("Time your fasts and keep a history.")} />
      ${value("fasting_tracking") && of("fasting_goal_minutes") && html`<${Row} title=${t("Usual fast")} trailing=${html`<${Amount} label=${t("Usual fast")} unit=${t("hours")} digits=${1} value=${fast / 60} min=${1} max=${168} onSave=${(n) => n !== null && save("fasting_goal_minutes", Math.round(n * 60))} />`} />`}
    <//>
    ${of("workout_diary") && html`<${List} label=${t("Workouts")}>
      <${Switch} settings=${settings} id="workout_diary" icon="workouts" color="burn" title=${t("Workouts")} subtitle=${t("Sets, cardio, plans and what they burn.")} />
      ${value("workout_diary") && html`
        <${Row} title=${t("Effort scale (RPE)")} trailing=${html`<${Select} label=${t("Effort scale (RPE)")} value=${value("rpe_scale")} options=${choicesOf(of("rpe_scale"))} onChange=${(next) => save("rpe_scale", next)} />`} />
        <${Row} title=${t("Training split")} trailing=${html`<${Select} label=${t("Training split")} value=${value("workout_split")} options=${choicesOf(of("workout_split"))} onChange=${(next) => save("workout_split", next)} />`} />
        <${Row} title=${t("Days a week")} trailing=${html`<${Amount} label=${t("Days a week")} value=${value("workout_days")} min=${1} max=${7} onSave=${(n) => n !== null && save("workout_days", n)} />`} />
        <${Row} title=${t("Workout length")} trailing=${html`<${Amount} label=${t("Workout length")} unit=${t("min")} value=${value("workout_minutes")} min=${5} max=${300} onSave=${(n) => n !== null && save("workout_minutes", n)} />`} />
        <${Row} title=${t("Rest between sets")} trailing=${html`<${Amount} label=${t("Rest between sets")} unit=${t("s")} value=${value("rest_seconds")} max=${600} onSave=${(n) => n !== null && save("rest_seconds", n)} />`} />`}
    <//>`}
    ${of("breakfast_start") && html`<${Title} text=${t("Food you log goes into the meal of its time.")}>${t("Meal times")}<//>
      <${List} label=${t("Meal times")}>${[["breakfast", t("Breakfast")], ["lunch", t("Lunch")], ["dinner", t("Dinner")], ["snack", t("Snack")]].map(([key, name]) => html`<${Row} key=${key} icon=${key} color="food" title=${name} trailing=${html`<input class="st-time" type="time" aria-label=${t("{meal} starts at", { meal: name })} value=${clockOf(value(`${key}_start`))} onChange=${(event) => { const [h, m] = event.currentTarget.value.split(":").map(Number); if (Number.isFinite(h)) save(`${key}_start`, h * 60 + m); }} />`} />`)}<//>`}
    ${(of("show_health_age") || of("prefer_grams")) && html`<${List} label=${t("More")}>
      <${Switch} settings=${settings} id="show_health_age" icon="heart" title=${t("Health age")} />
      <${Switch} settings=${settings} id="show_diet_quality" icon="fork" color="food" title=${t("Diet quality")} />
      <${Switch} settings=${settings} id="prefer_grams" icon="weight" color="body" title=${t("Show amounts in grams")} subtitle=${t("Instead of slices, cups and pieces.")} /><//>`}`;
}
