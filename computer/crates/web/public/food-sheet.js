// One food of the diary: everything about it, ready to change, copy, move, repeat or delete.
import { html, useState, useEffect, api, attempt, t, format, openSheet, useView, addDays, today, mealName, MEALS, dayText } from "/lib.js";
import { Sheet, Button, IconButton, Menu, Field, Card, Skeleton, Notice, Empty, Chip, confirm, toast } from "/ui.js";
import { FoodEditor, WhenFields, readFood, forSaving, whenFor, atIso, LAST_DAY } from "/food.js";

export const removeFood = item => attempt(() => api.call("delete_food_entry", { entry_id: item.id }), { done: t("Deleted {name}", { name: item.name }), undo: true });
export const heart = (item, on) => attempt(() => api.call("favorite_food", { entry_id: item.id, favorite: on }), { done: on ? t("Added to favorites") : t("Removed from favorites") });
/** Copies foods to a day; without a day, to now. */
export const copyFoods = (ids, to = {}) => { const when = whenFor(to); return attempt(() => api.act("copy_foods", { ids, date: when.date, meal: when.meal, time: when.time }), { done: when.date > today() ? t("Planned {n} foods", { n: ids.length }) : t("Added {n} foods", { n: ids.length }), undo: true }); };
export const foodMenu = item => [
  { label: t("Log again now"), icon: "plus", onClick: () => copyFoods([item.id]) },
  { label: t("Copy to…"), icon: "copy", onClick: () => openSheet("copy", { ids: [item.id] }) },
  { label: t("Move to…"), icon: "move", onClick: () => openSheet("copy", { ids: [item.id], move: true, meal: item.meal }) },
  { label: t("Repeat…"), icon: "repeat", onClick: () => openSheet("repeat", { item }) },
  "-", { label: t("Delete"), icon: "trash", danger: true, onClick: () => removeFood(item) },
];

export function FoodSheet({ args, onClose }) {
  const { data, error } = useView("food", { id: args.id });
  const [food, setFood] = useState(null), [when, setWhen] = useState(null), [note, setNote] = useState(""), [start, setStart] = useState(null), [busy, setBusy] = useState(false);
  useEffect(() => {
    if (!data || start) return;
    const read = readFood(data), at = new Date(data.at), day = data.date || dayText(at), time = data.time || `${String(at.getHours()).padStart(2, "0")}:${String(at.getMinutes()).padStart(2, "0")}`;
    const first = { date: day, time, meal: data.meal };
    setFood(read); setWhen(first); setNote(data.note || ""); setStart(JSON.stringify([forSaving(read), first, data.note || ""]));
  }, [data]);
  const dirty = food && JSON.stringify([forSaving(food), when, note]) !== start;
  const save = async () => {
    if (!food.name.trim()) { toast(t("Give the food a name first."), { bad: true }); return; }
    setBusy(true);
    const done = await attempt(() => api.act("edit_food", { id: args.id, ...forSaving({ ...food, note: note.trim() || null }), meal: when.meal, date: when.date, time: when.time, at: atIso(when), was_on: data.date }), { done: t("Saved"), undo: true });
    setBusy(false);
    if (done) onClose();
  };
  const saveMeal = () => attempt(() => api.act("save_meal", { id: args.id, name: food.name, foods: [forSaving(food)] }), { done: t("Saved for next time") });
  const guard = () => { if (!dirty || busy) return true; confirm({ title: t("Leave without saving?"), text: t("Your changes to this food are lost."), action: t("Leave"), danger: true }).then(yes => yes && onClose()); return false; };
  const item = data && { ...data, id: args.id };
  const title = data ? (data.planned ? t("Planned food") : mealName(data.meal)) : t("Food");
  const leading = item && html`<div class="line tight"><${IconButton} icon=${data.favorite ? "health" : "heart"} kind=${data.favorite ? "accent" : undefined} pressed=${!!data.favorite} label=${data.favorite ? t("Remove from favorites") : t("Add to favorites")} onClick=${() => heart(item, !data.favorite)} />
    <${Menu} items=${foodMenu(item).flatMap(one => (one.icon === "repeat" ? [one, { label: t("Save as a meal"), icon: "bookmark", onClick: saveMeal }] : one.danger ? [{ ...one, onClick: async () => { if (await removeFood(item)) onClose(); } }] : [one]))} /></div>`;
  return html`<${Sheet} size="l" class="food left-menu" title=${title} label=${data?.name} leading=${leading} onClose=${onClose} guard=${guard}
    footer=${food && html`<div class="save-bar"><${WhenFields} compact when=${when} onChange=${setWhen} /><${Button} busy=${busy} disabled=${!dirty || data.waiting} onClick=${save}>${t("Save changes")}<//></div>`}>
    ${error && !data ? html`<${Empty} icon="warning" color="warn" title=${t("This food didn't open")} text=${error.message} />` : !food ? html`<${Skeleton} lines=${6} />` : html`
      ${data.waiting && html`<${Notice} icon="clock">${t("This waits for your phone. You can change it once Fud AI is open there.")}<//>`}
      <${FoodEditor} food=${food} onChange=${setFood}><${Card}><div class="stack"><div class="cols"><${Field} type="date" label=${t("Day")} value=${when.date} max=${LAST_DAY()} onChange=${date => date && setWhen({ ...when, date })} /><${Field} type="time" label=${t("Time")} value=${when.time} onChange=${time => time && setWhen({ ...when, time })} /></div>
        <${Field} label=${t("Note")} multiline rows=${2} value=${note} onChange=${setNote} placeholder=${t("Where, with whom, how it felt")} /></div><//><//>`}<//>`;
}

export function CopySheet({ args, onClose }) {
  const [when, setWhen] = useState(() => ({ date: args.date || today(), meal: args.meal || whenFor().meal, time: null })), [busy, setBusy] = useState(false);
  const go = async () => {
    setBusy(true);
    const done = args.move
      ? await attempt(async () => { for (const id of args.ids) await api.act("move_food", { id, date: when.date, meal: when.meal }); }, { done: t("Moved to {day}", { day: format.date(when.date, "relative") }), undo: args.ids.length === 1 })
      : await copyFoods(args.ids, { date: when.date, meal: args.keepMeals ? undefined : when.meal });
    setBusy(false);
    if (done) onClose();
  };
  const quick = [[t("Yesterday"), -1], [t("Today"), 0], [t("Tomorrow"), 1]];
  return html`<${Sheet} size="s" title=${args.move ? t("Move to") : t("Copy to")} onClose=${onClose} footer=${html`<${Button} busy=${busy} onClick=${go}>${args.move ? t("Move") : when.date > today() ? t("Plan {n} foods", { n: args.ids.length }) : t("Copy {n} foods", { n: args.ids.length })}<//>`}>
    <div class="chips">${quick.map(([label, n]) => html`<${Chip} key=${n} selected=${when.date === addDays(today(), n)} onClick=${() => setWhen({ ...when, date: addDays(today(), n) })}>${label}<//>`)}</div>
    <${Field} type="date" label=${t("Day")} value=${when.date} max=${LAST_DAY()} onChange=${date => date && setWhen({ ...when, date })} hint=${t("Up to 14 days ahead.")} />
    <${WhenFields} compact when=${when} onChange=${next => setWhen({ ...when, meal: next.meal })} /><//>`;
}

export function RepeatSheet({ args, onClose }) {
  const { item } = args, names = Array.from({ length: 7 }, (_, i) => new Date(2024, 0, i + 1));
  const [days, setDays] = useState([1, 2, 3, 4, 5, 6, 7]), [time, setTime] = useState(item.time || "08:00"), [busy, setBusy] = useState(false);
  const go = async () => {
    setBusy(true);
    const [hour, minute] = time.split(":").map(Number);
    const done = await attempt(() => api.act("repeat_food", { id: item.id, weekdays: days, time, minute: hour * 60 + minute }), { done: t("{name} repeats now", { name: item.name }), undo: true });
    setBusy(false);
    if (done) onClose();
  };
  return html`<${Sheet} size="s" title=${t("Repeat")} onClose=${onClose} footer=${html`<${Button} busy=${busy} disabled=${!days.length} onClick=${go}>${t("Save")}<//>`}>
    <p class="muted">${t("{name} is logged by itself on these days, as {meal}.", { name: item.name, meal: mealName(item.meal) })}</p>
    <div class="weekdays" role="group" aria-label=${t("Days")}>${names.map((date, i) => html`<button type="button" key=${i} class=${days.includes(i + 1) ? "on" : ""} aria-pressed=${days.includes(i + 1)} aria-label=${date.toLocaleDateString("en-US", { weekday: "long" })} onClick=${() => setDays(days.includes(i + 1) ? days.filter(day => day !== i + 1) : [...days, i + 1].sort())}>${date.toLocaleDateString("en-US", { weekday: "narrow" })}</button>`)}</div>
    <${Field} type="time" label=${t("Time")} value=${time} onChange=${value => value && setTime(value)} /><//>`;
}
