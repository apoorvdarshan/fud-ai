// The days Progress and Health look at: rolling windows with arrows, everything, or chosen dates.
import { html, useState, t, format, today, addDays, dayOf } from "/lib.js";
import { Button, Field, Icon, IconButton, Segmented, Sheet } from "/ui.js";

export const RANGES = [["week", "1W", 7], ["month", "1M", 30], ["quarter", "3M", 90], ["half", "6M", 180], ["year", "1Y", 365], ["all", "All", 3650]];
const names = () => ({ week: t("One week"), month: t("One month"), quarter: t("Three months"), half: t("Six months"), year: t("One year"), all: t("Everything"), custom: t("Choose dates") });
const daysOf = (id) => RANGES.find((range) => range[0] === id)?.[2] ?? 7;
export const countDays = (from, to) => Math.round((dayOf(to) - dayOf(from)) / 864e5) + 1;

let kept = { id: "week", back: 0, custom: null };

/** `{ id, from, to, days, … }`, remembered while the page is open. */
export function useRange() {
  const [state, set] = useState(kept);
  const change = (next) => { kept = { ...kept, ...next }; set(kept); };
  const custom = state.id === "custom" && state.custom;
  const length = daysOf(state.id);
  const to = custom ? custom.to : addDays(today(), -length * state.back);
  const from = custom ? custom.from : addDays(to, 1 - length);
  return { ...state, from, to, days: countDays(from, to), change };
}

function DatesSheet({ range, onClose }) {
  const [from, setFrom] = useState(range.from < addDays(today(), -3000) ? addDays(today(), -29) : range.from);
  const [to, setTo] = useState(range.to);
  const wrong = !from || !to ? t("Choose both dates.") : from > to ? t("The first day has to come before the last.") : to > today() ? t("The last day can't be in the future.") : null;
  const save = () => { if (!wrong) { range.change({ id: "custom", custom: { from, to }, back: 0 }); onClose(); } };
  return html`<${Sheet} size="s" title=${t("Choose dates")} onClose=${onClose} footer=${html`<${Button} disabled=${!!wrong} onClick=${save}>${t("Show these days")}<//>`}>
    <${Field} type="date" label=${t("From")} value=${from} max=${today()} onChange=${setFrom} />
    <${Field} type="date" label=${t("To")} value=${to} max=${today()} onChange=${setTo} error=${from && to ? wrong : null} />
  <//>`;
}

export function RangeBar({ range }) {
  const [open, setOpen] = useState(false);
  const label = names();
  const options = [...RANGES.map(([value, short]) => ({ value, label: short === "All" ? t("All") : short, name: label[value] })), { value: "custom", icon: "calendar", label: "", name: label.custom }];
  const pick = (id) => { if (id === "custom") setOpen(true); else range.change({ id, back: 0 }); };
  const text = range.id === "all" ? t("Everything so far") : `${format.date(range.from)} – ${format.date(range.to)}`;
  const moves = !["all", "custom"].includes(range.id);
  return html`<div class="pg-range">
    <${Segmented} label=${t("Days to show")} options=${options} value=${range.id} onChange=${pick} />
    <div class="pg-period">
      ${moves && html`<${IconButton} icon="chevron-left" label=${t("Earlier")} onClick=${() => range.change({ back: range.back + 1 })} />`}
      ${range.id === "custom" ? html`<button type="button" class="pg-dates pressable" onClick=${() => setOpen(true)}><${Icon} name="calendar" size=${16} />${text}<b class="accent">${t("Edit")}</b></button>` : html`<span class="num" aria-live="polite">${text}</span>`}
      ${moves && html`<${IconButton} icon="chevron-right" label=${t("Later")} disabled=${range.back === 0} onClick=${() => range.change({ back: Math.max(0, range.back - 1) })} />`}
    </div>
    ${open && html`<${DatesSheet} range=${range} onClose=${() => setOpen(false)} />`}
  </div>`;
}
