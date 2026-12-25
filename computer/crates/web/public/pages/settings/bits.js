// What every Settings section uses: the settings by key, saving one, and a few kinds of rows.
import { html, useEffect, useRef, useState, api, attempt, desktop, useView, useAppState, t, format, parseNumber } from "/lib.js";
import { Button, IconButton, Row, Toggle, toast } from "/ui.js";
import { usesPhone } from "/pages/progress/parts.js";

/** { of(key) → setting or undefined, value(key), save(key, value), view } */
export function useSettings() {
  const view = useView("settings", {}, { keep: true });
  const all = Object.fromEntries((view.data?.groups || []).flatMap((group) => group.settings || group.items || []).map((one) => [one.key, one]));
  return { view, of: (key) => all[key], value: (key) => all[key]?.value, save };
}
export const save = (key, value) => attempt(() => api.act("set", { key, value }));

export const Switch = ({ settings, id, title, subtitle, icon, color }) => (settings.of(id) ? html`<${Row} icon=${icon} color=${color} title=${title} subtitle=${subtitle} trailing=${html`<${Toggle} label=${title} value=${settings.value(id)} onChange=${(on) => save(id, on)} />`} />` : null);

/** A number that is saved when the person leaves the box or presses Enter. `value` is what is shown; empty gives null. */
export function Amount({ label, value, unit, min = 0, max, digits = 0, disabled, onSave }) {
  const shown = value === null || value === undefined ? "" : String(+(+value).toFixed(digits));
  const [text, setText] = useState(shown);
  const editing = useRef(false);
  useEffect(() => { if (!editing.current) setText(shown); }, [shown]);
  const number = parseNumber(text);
  const wrong = text.trim() !== "" && (number === null || number < min || number > max);
  const done = () => {
    editing.current = false;
    if (text.trim() === shown) return;
    if (wrong) { setText(shown); toast(t("{label} goes from {min} to {max}.", { label, min: format.number(min, 1), max: format.number(max, 1) }), { bad: true }); return; }
    if (text.trim() === "") setText(shown);
    onSave(text.trim() === "" ? null : number);
  };
  return html`<span class="st-amount"><input inputmode="decimal" autocomplete="off" aria-label=${unit ? `${label}, ${unit}` : label} aria-invalid=${wrong ? "true" : undefined} disabled=${disabled} value=${text} placeholder="–"
    onFocus=${(event) => { editing.current = true; event.currentTarget.select(); }} onInput=${(event) => setText(event.currentTarget.value)} onBlur=${done}
    onKeyDown=${(event) => { if (event.key === "Enter") event.currentTarget.blur(); if (event.key === "Escape") { setText(shown); editing.current = false; } }} />${unit && html`<span aria-hidden="true">${unit}</span>`}</span>`;
}

export async function copyText(text, done = t("Copied")) {
  try { await navigator.clipboard.writeText(text); toast(done); } catch { toast(desktop ? t("Copying didn't work. Select the text instead.") : t("Your browser didn't allow copying. Select the text instead."), { bad: true }); }
}
export const Code = ({ children, label }) => html`<div class="st-code"><code>${children}</code><${IconButton} icon="copy" size=${17} label=${label || t("Copy")} onClick=${() => copyText(children)} /></div>`;

/** Said once above settings that live on the phone. */
export function PhoneSays() {
  const state = useAppState();
  return usesPhone(state) ? html`<p class="muted small st-says">${t("Changes here are made on your phone, which asks first. Settings that aren't here are in Fud AI on the phone.")}</p>` : null;
}
export const Title = ({ children, text, action }) => html`<div class="st-title"><div><h2>${children}</h2>${text && html`<p class="muted small">${text}</p>`}</div>${action}</div>`;
export { Button };
