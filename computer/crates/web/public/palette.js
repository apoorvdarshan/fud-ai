// Cmd/Ctrl+K: every action, page and food from one field.
import { html, useState, useEffect, useRef, useLayoutEffect, api, attempt, t, format, openSheet, navigate, useView, useAppState, listOf, today, addDays, extension } from "/lib.js";
import { Icon, IconTile, FoodThumb } from "/ui.js";
import { logWater } from "/day-sheets.js";

const fold = text => text.toLowerCase().normalize("NFD").replace(/[\u0300-\u036f]/g, "");

export function Palette({ onClose }) {
  const state = useAppState(), [text, setText] = useState(""), [late, setLate] = useState(""), [at, setAt] = useState(0);
  const dialog = useRef(), list = useRef(), close = useRef(onClose);
  useLayoutEffect(() => { const before = document.activeElement; dialog.current.showModal(); dialog.current.querySelector("input").focus(); return () => before?.isConnected && before.focus?.(); }, []);
  useEffect(() => { const wait = setTimeout(() => setLate(text.trim()), 140); setAt(0); return () => clearTimeout(wait); }, [text]);
  const { data } = useView("library", late.length > 1 ? { query: late, tab: "recent" } : null, { keep: true });
  const { features = {} } = state, set = (key, value, done) => () => attempt(() => api.act("set", { key, value }), { done });
  const actions = [
    [t("Add food"), "plus", () => openSheet("add"), "N"], [t("Take a photo"), "camera", () => openSheet("add", { mode: "camera" }), "C"], [t("Say what you ate"), "mic", () => openSheet("add", { mode: "voice" }), "V"],
    [t("Scan a barcode"), "barcode", () => openSheet("add", { mode: "barcode" }), "B"], [t("Photo of a nutrition label"), "label", () => openSheet("add", { mode: "label" })], [t("Enter food by hand"), "edit", () => openSheet("add", { mode: "manual" })],
    features.water !== false && [t("Log water"), "water", () => openSheet("water"), "W"], features.water !== false && [t("Add {amount} of water", { amount: format.water(250) }), "water", () => logWater(250)],
    [t("Log weight"), "weight", () => openSheet("weight"), "G"], features.fasting !== false && [t("Start or end a fast"), "fast", () => openSheet("fast")], [t("Nutrition of today"), "gauge", () => openSheet("nutrition")],
    [t("Plan food for tomorrow"), "calendar", () => openSheet("add", { date: addDays(today(), 1) })],
    [t("Go to today"), "home", () => navigate("/"), "T"], [t("Go to yesterday"), "calendar", () => navigate(`/home/${addDays(today(), -1)}`)], [t("Progress"), "progress", () => navigate("/progress")], [t("Coach"), "coach", () => navigate("/coach")],
    features.workouts !== false && [t("Workouts"), "workouts", () => navigate("/workouts")], [t("Health"), "health", () => navigate("/health")], [t("Settings"), "settings", () => navigate("/settings")],
    [t("Connect an AI"), "ai", () => openSheet("connect-ai")], !extension && [t("Connect your phone"), "phone", () => openSheet("link")],
    [t("Light look"), "appearance", set("appearance", "light")], [t("Dark look"), "appearance", set("appearance", "dark")], [t("Dark gray look"), "appearance", set("appearance", "darkGray")], [t("Same look as the computer"), "appearance", set("appearance", "system")],
    [t("Undo the last change"), "undo", () => attempt(() => api.act("undo"), { done: t("Undone") })], [t("Shortcuts"), "info", () => openSheet("help"), "?"],
  ].filter(Boolean).map(([label, icon, run, key]) => ({ label, icon, run, key }));
  const words = fold(text).split(/\s+/).filter(Boolean);
  const found = actions.filter(one => words.every(word => fold(one.label).includes(word))).slice(0, words.length ? 7 : 9);
  const foods = late.length > 1 ? listOf(data, "items", "foods").slice(0, 7).map(item => ({ label: item.name, food: item, note: format.kcal(item.calories), run: () => openSheet("add", { item }) })) : [];
  const ask = text.trim() && { label: state.ai?.ready ? t("Work out “{text}” with your AI", { text: text.trim() }) : t("Search foods for “{text}”", { text: text.trim() }), icon: state.ai?.ready ? "ai" : "search", run: () => openSheet("add", { text: text.trim(), go: !!state.ai?.ready }) };
  const all = [...found, ...foods, ...(ask ? [ask] : [])], now = Math.min(at, all.length - 1);
  useEffect(() => { list.current?.children[now]?.scrollIntoView({ block: "nearest" }); }, [now]);
  const run = one => { close.current(); setTimeout(one.run, 0); };
  const keys = event => {
    const step = { ArrowDown: 1, ArrowUp: -1 }[event.key];
    if (step) { event.preventDefault(); setAt((now + step + all.length) % all.length); }
    if (event.key === "Enter" && all[now] && !event.isComposing) { event.preventDefault(); run(all[now]); }
  };
  return html`<dialog class="sheet palette" ref=${dialog} aria-label=${t("Find anything")} onCancel=${event => { event.preventDefault(); onClose(); }} onClick=${event => event.target === dialog.current && onClose()}><div class="sheet-in">
    <div class="palette-field"><${Icon} name="search" size=${20} /><input type="text" role="combobox" aria-expanded="true" aria-controls="palette-list" aria-activedescendant=${`palette-${now}`} aria-label=${t("Find an action, a page or a food")} placeholder=${t("Find an action, a page or a food")} autocomplete="off" spellcheck="false" value=${text} onInput=${event => setText(event.currentTarget.value)} onKeyDown=${keys} /><kbd>Esc</kbd></div>
    <div class="palette-list" id="palette-list" role="listbox" ref=${list} aria-label=${t("Results")}>${all.map((one, i) => html`<div key=${one.food ? one.food.id : one.label} id=${`palette-${i}`} role="option" aria-selected=${i === now} class=${i === now ? "on" : ""} onPointerMove=${() => i !== now && setAt(i)} onClick=${() => run(one)}>${one.food ? html`<${FoodThumb} item=${one.food} size=${34} />` : html`<${IconTile} icon=${one.icon} color=${i === now ? "accent" : "muted"} size=${34} />`}<span>${one.label}</span>${one.note && html`<small>${one.note}</small>`}${one.key && html`<kbd>${one.key}</kbd>`}</div>`)}</div></div></dialog>`;
}
