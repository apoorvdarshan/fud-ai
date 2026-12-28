// Adding, changing and deleting weights, body fat, measurements, water and fasts.
import { html, useEffect, useState, api, attempt, t, format, units, today, addDays, openSheet, ask } from "/lib.js";
import { Button, Chip, Empty, Field, IconButton, NumberField, Row, Select, Sheet, Skeleton, Notice } from "/ui.js";

export const SITES = () => ({ neck: t("Neck"), chest: t("Chest"), waist: t("Waist"), hips: t("Hips"), upperArm: t("Upper arm"), thigh: t("Thigh"), calf: t("Calf"), wrist: t("Wrist") });

const first = (entry, ...keys) => { for (const key of keys) if (entry?.[key] != null) return entry[key]; return null; };
/** What each kind of entry holds, inside always kg, cm, ml and minutes. */
export const KINDS = {
  weight: { title: () => t("Weight"), icon: "weight", color: "body", read: (e) => first(e, "kg", "weight_kg", "value"), show: (n) => format.weight(n), unit: () => units.weight, min: 20, max: 400, digits: 1 },
  body_fat: { title: () => t("Body fat"), icon: "percent", color: "body", read: (e) => first(e, "percent", "body_fat_percent", "value"), show: (n) => `${format.number(n, 1)}%`, unit: () => ({ unit: "%", from: (n) => n, to: (n) => n }), min: 2, max: 75, digits: 1 },
  measurement: { title: () => t("Measurements"), icon: "ruler", color: "body", read: (e) => first(e, "cm", "value"), show: (n) => format.length(n), unit: () => units.length, min: 5, max: 300, digits: 1 },
  water: { title: () => t("Water"), icon: "water", color: "water", read: (e) => first(e, "ml", "amount_ml", "value"), show: (n) => format.water(n), unit: () => units.water, min: 1, max: 5000, digits: 0 },
  fast: { title: () => t("Fasts"), icon: "fast", color: "fast", read: (e) => first(e, "minutes", "duration_minutes") ?? (first(e, "hours", "duration_hours") != null ? first(e, "hours", "duration_hours") * 60 : null), show: (n) => (n == null ? t("Running") : format.duration(n)) },
};
const idOf = (entry) => entry.entry_id ?? entry.id;

const adding = {
  weight: (value, date) => api.call("log_weight", { value, unit: "kg", date }),
  body_fat: (value, date) => api.call("log_body_fat", { percent: value, date }),
  measurement: (value, date, site) => api.call("log_measurement", { site, value, unit: "cm", date }),
  water: (value, date) => api.call("log_water", { amount: value, unit: "ml", date }),
};

/** A new entry, or a change to `entry`. */
export function EntrySheet({ kind, entry, start, site: startSite, onClose }) {
  const about = KINDS[kind], unit = about.unit();
  const begin = entry ? about.read(entry) : start;
  const [value, setValue] = useState(begin == null ? null : +unit.from(begin).toFixed(about.digits));
  const [date, setDate] = useState(entry?.date?.slice(0, 10) || today());
  const [site, setSite] = useState(entry?.site || startSite || "waist");
  const [busy, setBusy] = useState(false);
  const inside = value == null ? null : +unit.to(value).toFixed(3);
  const ok = inside != null && inside >= about.min && inside <= about.max && date && date <= today();
  const save = async () => {
    if (!ok || busy) return;
    setBusy(true);
    const done = await attempt(() => (entry ? api.act("edit_entry", { kind, entry_id: idOf(entry), value: inside, date, ...(kind === "measurement" ? { site } : {}) }) : adding[kind](inside, date, site)), { done: t("Saved"), undo: true });
    setBusy(false);
    if (done) onClose();
  };
  const titles = { weight: t("Log weight"), body_fat: t("Log body fat"), measurement: t("Log a measurement"), water: t("Log water") };
  return html`<${Sheet} size="s" title=${entry ? t("Change entry") : titles[kind]} onClose=${onClose} footer=${html`<${Button} busy=${busy} disabled=${!ok} onClick=${save}>${t("Save")}<//>`}>
    <form class="stack" onSubmit=${(event) => { event.preventDefault(); save(); }}>
      ${kind === "measurement" && html`<${Select} showLabel label=${t("Where")} value=${site} onChange=${setSite} options=${Object.entries(SITES()).map(([key, label]) => ({ value: key, label }))} />`}
      <${NumberField} label=${kind === "measurement" ? SITES()[site] : about.title()} unit=${unit.unit} digits=${about.digits} value=${value} min=${+unit.from(about.min).toFixed(1)} max=${+unit.from(about.max).toFixed(1)} onChange=${setValue} />
      <${Field} type="date" label=${t("Day")} value=${date} max=${today()} onChange=${setDate} />
      <button type="submit" hidden></button>
    </form>
  <//>`;
}

export async function removeEntry(kind, entry) {
  await attempt(() => api.call("delete_entry", { kind, entry_id: idOf(entry) }), { done: t("Deleted"), undo: true });
}

/** Reads without `api.call`, which reloads every view after it. */
async function entriesOf(kind, from) {
  const response = await ask("/api/call", {
    method: "POST", credentials: "same-origin", headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ name: "list_entries", args: { kind, from, to: today() } }),
  });
  const answer = await response.json().catch(() => null);
  if (!response.ok || !answer || answer.ok === false) throw new Error(answer?.message || t("The history couldn't load."));
  return answer.entries || [];
}

/** `version` changes when the diary did. */
function useEntries(kind, from, version) {
  const [state, set] = useState({ key: "", list: null, error: null });
  const key = `${kind} ${from}`;
  useEffect(() => {
    let live = true;
    entriesOf(kind, from).then((list) => live && set({ key, list, error: null }), (error) => live && set({ key, list: null, error }));
    return () => { live = false; };
  }, [key, version]);
  return state.key === key ? state : { list: null, error: null };
}

export function HistorySheet({ kind: opened, kinds, version, onClose }) {
  const [kind, setKind] = useState(opened);
  const [months, setMonths] = useState(3);
  const [editing, setEditing] = useState(null);
  const from = addDays(today(), -31 * months);
  const { list, error } = useEntries(kind, from, version);
  const about = KINDS[kind];
  const groups = [];
  for (const entry of list || []) {
    const month = format.date(entry.date, "month");
    if (groups[groups.length - 1]?.month !== month) groups.push({ month, entries: [] });
    groups[groups.length - 1].entries.push(entry);
  }
  return html`<${Sheet} title=${t("History")} onClose=${onClose} class="pg-history">
    <div class="chips">${kinds.map((id) => html`<${Chip} key=${id} selected=${id === kind} icon=${KINDS[id].icon} color=${KINDS[id].color} onClick=${() => { setKind(id); setMonths(3); }}>${KINDS[id].title()}<//>`)}</div>
    ${error && html`<${Notice} kind="bad">${error.message}<//>`}
    ${!list && !error && html`<${Skeleton} lines=${5} />`}
    ${list && !list.length && html`<${Empty} icon=${about.icon} color=${about.color} title=${t("Nothing in the last {n} months", { n: months })} />`}
    ${groups.map((group) => html`<section key=${group.month} class="stack"><h3>${group.month}</h3><div class="card list">${group.entries.map((entry) => html`<${Row} key=${idOf(entry)}
      title=${html`<span class="num">${about.show(about.read(entry))}</span>`} subtitle=${[kind === "measurement" ? SITES()[entry.site] || entry.site : null, format.date(entry.date, "medium"), entry.time ? format.time(entry.time) : null].filter(Boolean).join(", ")}
      trailing=${html`<span class="line pg-tight">
        <${IconButton} icon="edit" size=${18} label=${t("Change")} onClick=${() => (kind === "fast" ? openSheet("fast", { id: idOf(entry) }) : setEditing(entry))} />
        <${IconButton} icon="trash" size=${18} label=${t("Delete")} onClick=${() => removeEntry(kind, entry)} /></span>`} />`)}</div></section>`)}
    ${list && months < 120 && html`<${Button} kind="soft" onClick=${() => setMonths(months < 12 ? 12 : 120)}>${t("Show older")}<//>`}
    ${editing && html`<${EntrySheet} kind=${kind} entry=${editing} onClose=${() => setEditing(null)} />`}
  <//>`;
}
