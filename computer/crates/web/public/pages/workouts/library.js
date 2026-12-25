// The exercise library: search and filters on the left, the chosen exercise on the right.
import { html, useEffect, useState, api, attempt, useView, useWide, t, format, units, navigate, today } from "/lib.js";
import { Button, Card, Chip, Empty, Field, IconButton, IconTile, LineChart, Select, Sheet, Stats, confirm } from "/ui.js";
import { EQUIPMENT, LEVELS, MUSCLES, describe, nameIn, setText } from "/pages/workouts/names.js";
import { Waiting } from "/pages/progress/parts.js";

const STEP = 60;
const Photo = ({ url, size }) => { const [bad, setBad] = useState(false); return url && !bad ? html`<img class="wo-photo" src=${url} alt="" loading="lazy" style=${{ width: `${size}px`, height: `${size}px` }} onError=${() => setBad(true)} />` : html`<${IconTile} icon="workouts" color="burn" size=${size} />`; };

/** The two or four pictures of an exercise, as large as they fit. */
function Photos({ urls }) {
  const [bad, setBad] = useState([]);
  const good = urls.filter((url) => !bad.includes(url));
  return good.length ? html`<div class="wo-photos">${good.slice(0, 4).map((url) => html`<img key=${url} src=${url} alt="" loading="lazy" onError=${() => setBad((now) => [...now, url])} />`)}</div>` : null;
}

function CustomSheet({ onClose, onAdded }) {
  const muscles = MUSCLES(), equipment = EQUIPMENT();
  const [name, setName] = useState("");
  const [picked, setPicked] = useState([]);
  const [tool, setTool] = useState("other");
  const [cardio, setCardio] = useState("strength");
  const [how, setHow] = useState("");
  const save = async () => {
    const answer = await attempt(() => api.act("add_exercise", { name: name.trim(), muscles: picked, equipment: tool, category: cardio, instructions: how.split("\n").map((line) => line.trim()).filter(Boolean) }), { done: t("Added to your library") });
    if (answer) { onClose(); if (answer.id) onAdded(answer.id); }
  };
  return html`<${Sheet} title=${t("Your own exercise")} onClose=${onClose} guard=${() => !name.trim() && !how.trim() || window.confirm(t("Close without saving?"))} footer=${html`<${Button} disabled=${!name.trim() || (!picked.length && cardio !== "cardio")} onClick=${save}>${t("Add")}<//>`}>
    <${Field} label=${t("Name")} maxlength="80" value=${name} onChange=${setName} />
    <div class="cols"><${Select} showLabel label=${t("Kind")} value=${cardio} onChange=${setCardio} options=${[{ value: "strength", label: t("Strength") }, { value: "cardio", label: t("Cardio") }, { value: "stretching", label: t("Stretching") }]} />
      <${Select} showLabel label=${t("Equipment")} value=${tool} onChange=${setTool} options=${Object.entries(equipment).map(([value, label]) => ({ value, label }))} /></div>
    <div class="stack"><span class="field-label">${t("Muscles")}</span><div class="chips">${Object.entries(muscles).map(([key, label]) => html`<${Chip} key=${key} selected=${picked.includes(key)} onClick=${() => setPicked(picked.includes(key) ? picked.filter((one) => one !== key) : [...picked, key])}>${label}<//>`)}</div></div>
    <${Field} multiline label=${t("How to do it (optional)")} hint=${t("One step per line.")} value=${how} onChange=${setHow} />
  <//>`;
}

function Detail({ id, date, onAdd, onBack }) {
  const view = useView("exercise", { id });
  const { data } = view;
  if (!data) return html`<${Waiting} view=${view} height=${220} />`;
  const history = [...(data.history || [])].sort((a, b) => a.date.localeCompare(b.date));
  const top = history.map((day) => ({ date: day.date, y: Math.max(...(day.sets || []).map((set) => set.weightKg || 0)) })).filter((point) => point.y > 0).map((point) => ({ ...point, y: units.weight.from(point.y) }));
  const best = data.best || data.personalBest, muscles = MUSCLES();
  const remove = async () => { if (await confirm({ title: t("Delete {name}?", { name: data.name }), text: t("It leaves your library. Logged workouts keep their history."), danger: true }) && await attempt(() => api.act("add_exercise", { id, delete: true }), { done: t("Deleted"), undo: true })) onBack(); };
  return html`<div class="stack-l">
    <${Card}><div class="stack-l">
      <div class="wo-detail-head"><div class="grow"><h2>${data.name}</h2><p class="muted">${[data.equipment && nameIn(EQUIPMENT(), data.equipment), data.level && nameIn(LEVELS(), data.level)].filter(Boolean).join(" · ")}</p></div>${data.custom && html`<${IconButton} icon="trash" label=${t("Delete exercise")} onClick=${remove} />`}</div>
      ${data.photos?.length > 0 && html`<${Photos} key=${id} urls=${data.photos} />`}
      <div class="chips wo-muscles">${(data.muscles || []).map((key) => html`<span class="tag" style=${{ "--c": "var(--accent)" }} key=${key}>${nameIn(muscles, key)}</span>`)}${(data.secondaryMuscles || data.secondary || []).map((key) => html`<span class="tag" style=${{ "--c": "var(--muted)" }} key=${key}>${nameIn(muscles, key)}</span>`)}</div>
      <${Button} icon="plus" onClick=${() => onAdd(data)}>${date === today() ? t("Add to today's workout") : t("Add to {day}", { day: format.date(date, "medium") })}<//>
    </div><//>
    <${Card} title=${t("Your history")}>${!history.length && !data.timed?.length ? html`<p class="muted">${t("Nothing logged with this exercise yet.")}</p>` : html`<div class="stack-l">
      ${(best?.weightKg || best?.reps) && html`<${Stats} items=${[{ label: t("Best set"), value: setText(best) }, best.oneRepMaxKg && { label: t("Estimated one-rep max"), value: format.weight(best.oneRepMaxKg) }, best.date && { label: t("On"), value: format.date(best.date) }].filter(Boolean)} />`}
      ${top.length > 1 && html`<${LineChart} label=${t("Heaviest set")} height=${170} legend=${false} series=${[{ label: t("Heaviest set"), color: "accent", dots: true, points: top }]} />`}
      <dl class="pg-facts">${(data.timed || []).slice(0, 8).map((day) => html`<div key=${`t${day.date}`}><dt>${format.date(day.date, "medium")}</dt><dd class="num">${format.duration(day.minutes)}</dd></div>`)}${[...history].reverse().slice(0, 8).map((day) => html`<div key=${day.date}><dt>${format.date(day.date, "medium")}</dt><dd class="num">${(day.sets || []).map(setText).join(", ")}</dd></div>`)}</dl></div>`}<//>
    ${data.instructions?.length > 0 && html`<${Card} title=${t("How to do it")}><ol class="wo-steps">${data.instructions.map((step, i) => html`<li key=${i}>${step}</li>`)}</ol><//>`}
  </div>`;
}

export function Library({ id, date }) {
  const wide = useWide(1000);
  const [typed, setTyped] = useState("");
  const [query, setQuery] = useState("");
  const [muscle, setMuscle] = useState(null);
  const [equipment, setEquipment] = useState(null);
  const [limit, setLimit] = useState(STEP);
  const [custom, setCustom] = useState(false);
  useEffect(() => { const wait = setTimeout(() => { setQuery(typed.trim()); setLimit(STEP); }, 180); return () => clearTimeout(wait); }, [typed]);
  const view = useView("exercises", { query, muscle, equipment, limit, offset: 0 }, { keep: true });
  const items = view.data?.items || [];
  const chosen = id || (wide ? items[0]?.id : null);
  const single = !wide && !!id; // a small window shows the list or one exercise
  const show = (next) => navigate(next ? `/workouts/library/${encodeURIComponent(next)}?date=${date}` : `/workouts/library?date=${date}`);
  const add = async (exercise) => { if (await attempt(() => api.act("workout_add", { date, catalogId: exercise.id, name: exercise.name }), { done: t("{name} added", { name: exercise.name }), undo: true })) navigate(`/workouts?date=${date}`); };
  const choices = (all, names) => [{ value: "", label: all }, ...Object.entries(names).map(([value, label]) => ({ value, label }))];
  const list = html`<div class="stack-l wo-list">
    <div class="wo-search"><${Field} type="search" hideLabel label=${t("Search exercises")} placeholder=${t("Search exercises")} value=${typed} onChange=${setTyped} /></div>
    <div class="line wrap"><${Select} label=${t("Muscle")} value=${muscle || ""} onChange=${(value) => { setMuscle(value || null); setLimit(STEP); }} options=${choices(t("All muscles"), MUSCLES())} /><${Select} label=${t("Equipment")} value=${equipment || ""} onChange=${(value) => { setEquipment(value || null); setLimit(STEP); }} options=${choices(t("All equipment"), EQUIPMENT())} />
      <span class="muted small num wo-count" role="status">${view.data ? t("{n} exercises", { n: format.number(view.data.total ?? items.length) }) : ""}</span></div>
    ${!view.data ? html`<${Waiting} view=${view} />` : !items.length ? html`<${Card}><${Empty} icon="search" title=${t("No exercise found")} text=${t("Try another word, or add your own.")} action=${html`<${Button} kind="soft" icon="plus" onClick=${() => setCustom(true)}>${t("Your own exercise")}<//>`} /><//>` : html`<div class="card list">${items.map((item) => html`<div key=${item.id} class=${item.id === chosen && wide ? "row wo-item on" : "row wo-item"}>
      <button type="button" class="row-hit" aria-current=${item.id === chosen ? "true" : undefined} onClick=${() => show(item.id)}><${Photo} key=${item.id} url=${item.photo} size=${46} /><span class="row-text"><span class="row-title">${item.name}</span><span class="row-sub">${describe(item)}</span></span></button>
      <${IconButton} icon="plus" label=${t("Add {name}", { name: item.name })} class="round" onClick=${() => add(item)} /></div>`)}</div>`}
    ${items.length >= limit && (view.data.total ?? 0) > items.length && html`<${Button} kind="soft" onClick=${() => setLimit(limit + 120)}>${t("Show more")}<//>`}
  </div>`;
  return html`<div class="page wide wo-library">
    <header class="page-head"><div class="line"><${IconButton} icon="arrow-left" kind="round" label=${single ? t("Back to the library") : t("Back to workouts")} onClick=${() => (single ? show(null) : navigate(`/workouts?date=${date}`))} /><h1 tabindex="-1">${single ? t("Exercise") : t("Exercise library")}</h1></div>${!single && html`<${Button} kind="soft" icon="plus" onClick=${() => setCustom(true)}>${t("Your own exercise")}<//>`}</header>
    <div class="wo-split">${(wide || !id) && list}${chosen && html`<div class="wo-side"><${Detail} key=${chosen} id=${chosen} date=${date} onAdd=${add} onBack=${() => show(null)} /></div>`}</div>
    ${custom && html`<${CustomSheet} onClose=${() => setCustom(false)} onAdded=${show} />`}
  </div>`;
}
