// The parts every page is made of. They look like the iPhone app; see them all at #/ui.
//
//   import { Page, Card, Row, Button, Sheet, toast, confirm } from "/ui.js";
//
// A page:
//   html`<${Page} title=${t("Progress")} actions=${html`<${Button} kind="soft" icon="plus">…<//>`} aside=${second column}>…cards…<//>`
//     `aside` is the second column on wide windows and follows the content on a phone. `wide` lets the page use the whole width.
// Cards and rows:
//   <${Card} title value action onClick selected>…<//>       title left, value (accent number) or action right
//   <${Section} title action>…<//>                            a title above a group of cards
//   <${List}>…<${Row} icon color title subtitle value onClick trailing thumb href/>…<//>   grouped rows with lines between them
//     color: "accent" "food" "water" "fast" "body" "burn" "warn" or any CSS colour. A Row with onClick gets a chevron (chevron=${false} hides it).
//   <${Stats} items=${[{ label, value }]}/>                   numbers side by side, the first in the accent colour
// Controls (all give the value itself, not an event):
//   <${Button} kind="primary|soft|plain|danger" icon busy disabled wide small onClick>  ·  <${IconButton} icon label onClick/>
//   <${Segmented} label options=${["a", { value, label, icon }]} value onChange accent/>  ·  <${Chip} selected icon onClick>
//   <${Toggle} label value onChange/>  ·  <${Select} label options value onChange/>  ·  <${Stepper} label value min max step onChange format/>
//   <${Field} label unit value onChange hint error multiline placeholder type autofocus/>   text
//   <${NumberField} label unit value onChange min max digits/>                              gives a number, or null when empty
//   <${Menu} label icon items=${[{ label, icon, danger, onClick }, "-"]}/>                  a small menu behind a button
// Windows:
//   <${Sheet} open title onClose footer size="s|m|l">…<//>    a dialog; from the bottom on a phone. Esc and a click outside close it.
//   await confirm({ title, text, action, danger }) → true/false   ·   toast("Deleted", { undo: () => … })   ·   toast(message, { bad: true })
// Showing numbers:
//   <${Gauge} value goal label caption/>  ·  <${SlantBar} value goal color count/>  ·  <${MacroBar} label value goal unit color wide/>  ·  <${Ring} value goal color size>…<//>
//   <${LineChart} label series=${[{ label, color, points: [{ date, y }], area, dashed, dots, faint }]} goal range=${[min, max]} format=${n => …} height/>
//   <${BarChart} label bars=${[{ date, label, value, color }]} goal line=${[y…]} format height onSelect/>
//     Dates give the x axis; null values leave a gap. Both answer the pointer and the arrow keys.
// Small things: Icon{name,size} IconTile{icon,color,size} FoodThumb{item,size} Emoji Tag{icon,color} Notice{icon,kind} Empty{icon,title,text,action,mascot} Skeleton{height,lines} Spinner Kbd Mascot{name}
import { html, render, useEffect, useLayoutEffect, useRef, useState, useMemo, desktop, t, format, dayOf, parseNumber, on, setToaster } from "/lib.js";
import { icons } from "/icons.js";

const cx = (...names) => names.filter(Boolean).join(" ");
let lastId = 0;
const useId = () => useMemo(() => `u${++lastId}`, []);
const COLORS = { accent: "var(--accent)", food: "var(--food)", water: "var(--water)", fast: "var(--fast)", body: "var(--body)", burn: "var(--burn)", warn: "var(--burn)", good: "var(--food)", muted: "var(--muted)" };
export const colorOf = name => COLORS[name] || name || "var(--accent)";

// MARK: Small things

export function Icon({ name, size = 20, class: extra }) {
  const shape = icons[name] || icons.info;
  const [fill, line] = Array.isArray(shape) ? shape : [null, shape];
  return html`<svg class=${cx("icon", extra)} width=${size} height=${size} viewBox="0 0 24 24" aria-hidden="true">
    ${fill && html`<path d=${fill} fill="currentColor" fill-rule="evenodd" />`}
    ${line && html`<path d=${line} fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />`}
  </svg>`;
}

export const IconTile = ({ icon, color = "accent", size = 36 }) => html`<span class="tile" style=${{ "--c": colorOf(color), width: `${size}px`, height: `${size}px`, borderRadius: `${Math.round(size * 0.3)}px` }}><${Icon} name=${icon} size=${Math.round(size * 0.52)} /></span>`;
export const Emoji = ({ children, size = 27 }) => html`<span class="emoji" aria-hidden="true" style=${{ fontSize: `${size}px` }}>${children}</span>`;

/** A food's photo, else its emoji, else a fork; water and fasts get their icon. */
export function FoodThumb({ item = {}, size = 52 }) {
  const [broken, setBroken] = useState(false);
  const whole = String(item.photo || "").includes("/") ? item.photo : `/api/photo/${item.photo}`;
  const photo = item.photo && !broken ? (whole.startsWith("/api/photo/") && !whole.includes("?") ? `${whole}?small` : whole) : null;
  const box = { width: `${size}px`, height: `${size}px`, borderRadius: `${Math.round(size * 0.24)}px` };
  if (item.type === "water") return html`<${IconTile} icon="water" color="water" size=${size} />`;
  if (item.type === "fast") return html`<${IconTile} icon="fast" color="fast" size=${size} />`;
  if (photo) return html`<img class="thumb" src=${photo} alt="" width=${size} height=${size} loading="lazy" decoding="async" style=${box} onError=${() => setBroken(true)} />`;
  if (item.emoji) return html`<span class="thumb" style=${box}><${Emoji} size=${size * 0.52}>${item.emoji}<//></span>`;
  return html`<${IconTile} icon="fork" color="food" size=${size} />`;
}

export const Tag = ({ icon, color = "good", children }) => html`<span class="tag" style=${{ "--c": colorOf(color) }}>${icon && html`<${Icon} name=${icon} size=${14} />`}${children}</span>`;
export const Kbd = ({ children }) => html`<kbd>${children}</kbd>`;
export const Spinner = ({ size = 20, label }) => html`<span class="spinner" role=${label ? "status" : undefined} aria-label=${label} style=${{ width: `${size}px`, height: `${size}px` }}></span>`;
export const Mascot = ({ name = "jam", size = 96 }) => html`<img class="mascot" src=${`/img/${name}.webp`} alt="" style=${{ width: `${size}px` }} />`;
export const Notice = ({ icon = "info", kind = "info", children, action }) => html`<div class=${cx("notice", kind)} role=${kind === "bad" ? "alert" : undefined}><${Icon} name=${kind === "info" ? icon : "warning"} size=${18} /><div class="grow">${children}</div>${action}</div>`;

export function Skeleton({ height, lines = 3 }) {
  if (height) return html`<div class="skeleton" aria-hidden="true" style=${{ height: `${height}px` }}></div>`;
  return html`<div class="stack" role="status" aria-label=${t("Loading")}>${Array.from({ length: lines }, (_, i) => html`<div class="skeleton" key=${i} style=${{ height: "18px", width: `${[92, 70, 84, 58][i % 4]}%` }}></div>`)}</div>`;
}

export const Empty = ({ icon = "info", color = "accent", title, text, action, mascot }) => html`<div class="empty">
  ${mascot ? html`<${Mascot} name=${mascot} />` : html`<${IconTile} icon=${icon} color=${color} size=${56} />`}
  <div><h3>${title}</h3>${text && html`<p>${text}</p>`}</div>${action}
</div>`;

// MARK: Page and cards

export const Page = ({ title, heading, actions, aside, wide, children, class: extra }) => html`<div class=${cx("page", aside && "with-aside", wide && "wide", extra)}>
  ${(title || heading) && html`<header class="page-head">${heading || html`<h1 tabindex="-1">${title}</h1>`}${actions && html`<div class="page-actions">${actions}</div>`}</header>`}
  <div class="page-main">${children}</div>
  ${aside && html`<aside class="page-aside">${aside}</aside>`}
</div>`;

export function Card({ title, value, action, onClick, selected, flush, children, class: extra, label, style }) {
  const head = (title || value || action) && html`<div class="card-head">${title && html`<h2>${title}</h2>`}${value && html`<span class="card-value">${value}</span>`}${action}</div>`;
  const names = cx("card", flush && "flush", selected && "selected", onClick && "pressable", extra);
  if (onClick) return html`<button type="button" class=${names} onClick=${onClick} aria-pressed=${selected === undefined ? undefined : !!selected} aria-label=${label} style=${style}>${head}${children}</button>`;
  return html`<section class=${names} aria-label=${label} style=${style}>${head}${children}</section>`;
}
export const Section = ({ title, action, children }) => html`<section class="section">${title && html`<div class="section-head"><h2>${title}</h2>${action}</div>`}${children}</section>`;
export const List = ({ children, label, class: extra }) => html`<div class=${cx("card list", extra)} role="group" aria-label=${label}>${children}</div>`;

export function Row({ icon, color, thumb, title, subtitle, value, trailing, onClick, href, chevron, danger, disabled, selected, class: extra }) {
  const inner = html`
    ${thumb || (icon && html`<${IconTile} icon=${icon} color=${danger ? "var(--bad)" : color} />`)}
    <span class="row-text"><span class="row-title">${title}</span>${subtitle && html`<span class="row-sub">${subtitle}</span>`}</span>
    ${value !== undefined && value !== null && html`<span class="row-value">${value}</span>`}`;
  const arrow = chevron ?? (!!(onClick || href) && !trailing && !danger);
  const end = arrow && html`<${Icon} name=${href && /^https?:/.test(href) ? "external" : "chevron-right"} size=${15} class="row-arrow" />`;
  const names = cx("row", danger && "danger", extra);
  if (href) return html`<a class=${cx(names, "pressable")} href=${href} target=${/^https?:/.test(href) ? "_blank" : undefined} rel="noreferrer">${inner}${end}</a>`;
  if (onClick && !trailing) return html`<button type="button" class=${cx(names, "pressable")} onClick=${onClick} disabled=${disabled} aria-pressed=${selected}>${inner}${end}</button>`;
  // With its own control at the end, the row's text is the button and the control stays separate.
  if (onClick) return html`<div class=${names}><button type="button" class="row-hit pressable" onClick=${onClick} disabled=${disabled}>${inner}</button>${trailing}${end}</div>`;
  return html`<div class=${names}>${inner}${trailing}${end}</div>`;
}

export const Stats = ({ items }) => html`<dl class="stats">${items.map(item => html`<div key=${item.label}><dd>${item.value}</dd><dt>${item.label}</dt></div>`)}</dl>`;

// MARK: Buttons and controls

export const Button = ({ kind = "primary", icon, busy, disabled, wide, small, children, onClick, type = "button", href, class: extra, ...rest }) => {
  const names = cx("btn", kind, wide && "wide", small && "small", extra);
  const inner = html`${busy ? html`<${Spinner} size=${18} />` : icon && html`<${Icon} name=${icon} size=${small ? 16 : 18} />`}${children && html`<span>${children}</span>`}`;
  if (href) return html`<a class=${names} href=${href} target="_blank" rel="noreferrer" ...${rest}>${inner}</a>`;
  return html`<button type=${type} class=${names} disabled=${disabled || busy} aria-busy=${busy ? "true" : undefined} onClick=${onClick} ...${rest}>${inner}</button>`;
};
/** What can be done about a newer desktop app, or how far it is with that. */
export const UpdateAction = ({ update, kind }) => {
  if (!update.step) return update.installs ? html`<${Button} small kind=${kind} onClick=${desktop.startUpdate}>${t("Update and Restart")}<//>` : html`<${Button} small kind=${kind} icon="download" href=${update.url}>${t("Download")}<//>`;
  const { percent } = update.step;
  if (percent == null) return html`<span class="update-step">${t("Checking it. Fud AI opens again by itself.")}</span>`;
  return html`<span class="update-step">${t("Downloading…")} <span aria-hidden="true">${percent}%</span></span><${Button} small kind="soft" onClick=${desktop.stopUpdate}>${t("Cancel")}<//>`;
};
export const IconButton = ({ icon, name, label, onClick, size = 20, kind, disabled, pressed, class: extra, ...rest }) => html`<button type="button" class=${cx("icon-btn", kind, extra)} aria-label=${label} title=${label} aria-pressed=${pressed} disabled=${disabled} onClick=${onClick} ...${rest}><${Icon} name=${icon || name} size=${size} /></button>`;
export const Chip = ({ selected, icon, color, onClick, children }) => html`<button type="button" class=${cx("chip", selected && "on")} aria-pressed=${!!selected} onClick=${onClick}>${icon && html`<span style=${{ color: selected ? undefined : colorOf(color) }}><${Icon} name=${icon} size=${16} /></span>`}${children}</button>`;

const option = item => (typeof item === "object" ? item : { value: item, label: item });
export function Segmented({ options, value, onChange, label, accent, class: extra }) {
  const id = useId();
  return html`<div class=${cx("segmented", accent && "accent", extra)} role="radiogroup" aria-label=${label}>
    ${options.map(option).map(item => html`<label key=${String(item.value)} class=${item.value === value ? "on" : ""}>
      <input type="radio" name=${id} checked=${item.value === value} onChange=${() => onChange(item.value)} aria-label=${item.name || item.label} />
      ${item.icon && html`<${Icon} name=${item.icon} size=${16} />`}<span>${item.label}</span></label>`)}
  </div>`;
}
export const Toggle = ({ value, checked, onChange, label, disabled }) => html`<input type="checkbox" role="switch" class="toggle" checked=${!!(value ?? checked)} aria-label=${label} disabled=${disabled} onChange=${event => onChange?.(event.currentTarget.checked)} />`;
export const Select = ({ options, value, onChange, label, disabled, showLabel }) => {
  const control = html`<span class="select"><select aria-label=${label} disabled=${disabled} value=${String(value ?? "")} onChange=${event => onChange(options.map(option).find(item => String(item.value) === event.currentTarget.value)?.value)}>
    ${options.map(option).map(item => html`<option key=${String(item.value)} value=${String(item.value)} selected=${item.value === value}>${item.label}</option>`)}
  </select><${Icon} name="up-down" size=${15} /></span>`;
  return showLabel ? html`<div class="field"><span class="field-label">${label}</span>${control}</div>` : control;
};

export function Field({ label, unit, value, onChange, onInput, hint, error, multiline, rows = 3, type = "text", inputRef, autofocus, hideLabel, class: extra, trailing, ...rest }) {
  const id = useId();
  const own = useRef();
  const ref = inputRef || own;
  useEffect(() => { if (autofocus) ref.current?.focus(); }, []);
  const change = event => { onInput?.(event); onChange?.(event.currentTarget.value); };
  const shared = { id, value: value ?? "", onInput: change, ref, "aria-invalid": error ? "true" : undefined, "aria-describedby": hint || error ? `${id}-hint` : undefined, "aria-label": hideLabel ? label : undefined, ...rest };
  return html`<div class=${cx("field", error && "bad", extra)}>
    ${label && !hideLabel && html`<label class="field-label" for=${id}>${label}</label>`}
    <span class="field-box">${multiline ? html`<textarea rows=${rows} ...${shared}></textarea>` : html`<input type=${type} ...${shared} />`}${unit && html`<span class="field-unit">${unit}</span>`}${trailing}</span>
    ${(error || hint) && html`<span class="field-hint" id=${`${id}-hint`}>${error || hint}</span>`}
  </div>`;
}

const typed = (value, digits) => (value === null || value === undefined || !Number.isFinite(+value) ? "" : String(+(+value).toFixed(digits)));
/** Keeps what is typed while it is being typed, so "1." doesn't become "1". */
export function NumberField({ value, onChange, min, max, digits = 1, error, ...rest }) {
  const [text, setText] = useState(typed(value, digits));
  const shown = parseNumber(text);
  useEffect(() => { if (typed(shown, digits) !== typed(value, digits)) setText(typed(value, digits)); }, [value]);
  const wrong = text.trim() && (shown === null || (min !== undefined && shown < min) || (max !== undefined && shown > max));
  const range = min !== undefined && max !== undefined ? t("Enter a number from {min} to {max}.", { min: format.number(min, 1), max: format.number(max, 1) }) : t("Enter a number.");
  return html`<${Field} ...${rest} inputmode="decimal" autocomplete="off" value=${text} error=${error || (wrong ? range : null)}
    onChange=${next => { setText(next); const number = parseNumber(next); if (next.trim() === "" || number !== null) onChange(next.trim() === "" ? null : number); }} />`;
}

export function Stepper({ label, value, onChange, min = 0, max = Infinity, step = 1, format: show = String }) {
  const set = next => onChange(Math.min(max, Math.max(min, +next.toFixed(3))));
  return html`<div class="stepper" role="group" aria-label=${label}>
    <${IconButton} icon="minus" label=${t("Less")} size=${16} disabled=${value <= min} onClick=${() => set(value - step)} />
    <output aria-live="polite">${show(value)}</output>
    <${IconButton} icon="plus" label=${t("More")} size=${16} disabled=${value >= max} onClick=${() => set(value + step)} />
  </div>`;
}

/** items: [{label, icon, danger, onClick, disabled}] or "-" for a line. `button` replaces the three dots. */
export function Menu({ items, label = t("More"), icon = "more", button, kind }) {
  const [open, setOpen] = useState(false);
  const root = useRef(), list = useRef();
  useEffect(() => {
    if (!open) return;
    const close = event => { if (!root.current?.contains(event.target)) setOpen(false); };
    addEventListener("pointerdown", close, true);
    list.current?.querySelector("button:not(:disabled)")?.focus();
    // Up instead of down when there is no room below.
    const box = list.current?.getBoundingClientRect();
    if (box && box.bottom > innerHeight - 8) list.current.classList.add("up");
    return () => removeEventListener("pointerdown", close, true);
  }, [open]);
  const back = () => { setOpen(false); root.current?.querySelector("button")?.focus(); };
  const keys = event => {
    if (!open) return;
    const all = [...list.current.querySelectorAll("button:not(:disabled)")];
    const at = all.indexOf(document.activeElement);
    const go = { ArrowDown: all[(at + 1) % all.length], ArrowUp: all[(at - 1 + all.length) % all.length], Home: all[0], End: all[all.length - 1] }[event.key];
    if (go) { event.preventDefault(); event.stopPropagation(); go.focus(); }
    if (event.key === "Escape") { event.preventDefault(); event.stopPropagation(); back(); }
    if (event.key === "Tab") setOpen(false);
  };
  const toggle = event => { event.stopPropagation(); setOpen(!open); };
  return html`<div class="menu" ref=${root} onKeyDown=${keys}>
    ${button ? html`<${Button} kind=${kind || "plain"} small icon=${icon} aria-haspopup="menu" aria-expanded=${open} onClick=${toggle}>${button}<//>` : html`<${IconButton} icon=${icon} kind=${kind} label=${label} aria-haspopup="menu" aria-expanded=${open} onClick=${toggle} />`}
    ${open && html`<div class="menu-list" role="menu" ref=${list} aria-label=${label}>${items.filter(Boolean).map((item, i) => (item === "-" ? html`<hr key=${i} />` : html`<button key=${item.label} type="button" role="menuitem" class=${item.danger ? "danger" : ""} disabled=${item.disabled} onClick=${event => { event.stopPropagation(); back(); item.onClick(); }}>${item.icon && html`<${Icon} name=${item.icon} size=${17} />`}<span>${item.label}</span>${item.selected && html`<${Icon} name="check" size=${16} />`}</button>`))}</div>`}
  </div>`;
}

// MARK: Windows on top

export function Sheet({ open = true, onClose, title, children, footer, size = "m", leading, label, class: extra, guard }) {
  const ref = useRef();
  const close = useRef(onClose); close.current = onClose;
  useLayoutEffect(() => {
    if (!open) return;
    const dialog = ref.current;
    const before = document.activeElement;
    if (!dialog.open) dialog.showModal();
    // The first field, else the window itself: not its close button.
    const first = dialog.querySelector("[autofocus], .sheet-body input:not([type=radio]):not([type=checkbox]):not([type=file]), .sheet-body textarea");
    if (matchMedia("(pointer: fine)").matches && first) first.focus(); else dialog.focus();
    return () => { if (dialog.open) dialog.close(); if (before?.isConnected) before.focus?.({ preventScroll: true }); if (toasts.length) setTimeout(drawToasts); /* a message in this window outlives it */ };
  }, [open]);
  if (!open) return null;
  const ask = () => { if (!guard || guard()) close.current?.(); };
  return html`<dialog ref=${ref} class=${cx("sheet", size, extra)} tabindex="-1" aria-label=${label || (typeof title === "string" ? title : undefined)}
    onCancel=${event => { if (event.target !== ref.current) return; event.preventDefault(); ask(); }}
    onPointerDown=${event => { ref.current.dataset.out = event.target === ref.current ? "1" : ""; }}
    onClick=${event => { if (event.target === ref.current && ref.current.dataset.out) ask(); }}>
    <div class="sheet-in">
      <header class="sheet-head">${leading || html`<span></span>`}<h2>${title}</h2><${IconButton} icon="close" label=${t("Close")} onClick=${ask} kind="round" size=${17} /></header>
      <div class="sheet-body">${children}</div>
      ${footer && html`<footer class="sheet-foot">${footer}</footer>`}
    </div>
  </dialog>`;
}

const layer = (() => { let box; return () => { if (!box) { box = document.createElement("div"); document.body.append(box); } return box; }; })();
const windows = new Map();
const drawWindows = () => render(html`${[...windows].map(([id, view]) => html`<${view} key=${id} />`)}`, layer());

/** Asks before something that can't be undone. */
export function confirm({ title, text, action, danger, cancel }) {
  return new Promise(resolve => {
    const id = ++lastId;
    const done = answer => { windows.delete(id); drawWindows(); resolve(answer); };
    windows.set(id, () => html`<${Sheet} size="s" title=${title} class="confirm" onClose=${() => done(false)}
      footer=${html`<${Button} kind="soft" onClick=${() => done(false)}>${cancel || t("Cancel")}<//><${Button} kind=${danger ? "danger" : "primary"} onClick=${() => done(true)}>${action || (danger ? t("Delete") : t("Continue"))}<//>`}>
      <p class="muted">${text}</p><//>`);
    drawWindows();
  });
}

let toasts = [], toastBox;
function drawToasts() {
  if (!toastBox) {
    toastBox = document.createElement("div");
    toastBox.className = "toasts"; toastBox.setAttribute("popover", "manual"); toastBox.setAttribute("role", "status"); toastBox.setAttribute("aria-live", "polite");
    document.body.append(toastBox);
  }
  render(html`${toasts.map(item => html`<div class=${cx("toast", item.bad && "bad")} key=${item.id}>
    <${Icon} name=${item.bad ? "warning" : "check-circle"} size=${18} /><span>${item.text}</span>
    ${item.undo && html`<button type="button" onClick=${() => { drop(item.id); item.undo(); }}>${t("Undo")}</button>`}
    ${item.action && html`<button type="button" onClick=${() => { drop(item.id); item.action.onClick(); }}>${item.action.label}</button>`}
    <button type="button" class="toast-close" aria-label=${t("Close")} onClick=${() => drop(item.id)}><${Icon} name="close" size=${15} /></button></div>`)}`, toastBox);
  // Opened again each time, so it stays above a sheet that opened later.
  try { toastBox.hidePopover(); } catch { /* wasn't open */ }
  if (toasts.length) { const dialog = [...document.querySelectorAll("dialog[open]")].pop(); (dialog || document.body).append(toastBox); toastBox.showPopover?.(); }
}
function drop(id) { toasts = toasts.filter(item => item.id !== id); drawToasts(); }
export function toast(text, options = {}) {
  const id = ++lastId;
  toasts = [...toasts.filter(item => item.text !== text).slice(-2), { id, text, ...options }];
  drawToasts();
  setTimeout(() => drop(id), options.undo || options.bad || options.action ? 8000 : 3500);
}
setToaster(toast);

// MARK: Numbers as pictures

const reduced = () => matchMedia("(prefers-reduced-motion: reduce)").matches;
/** Runs from the number shown to the new one. */
function useGlide(target, ms = 700) {
  const [shown, set] = useState(reduced() ? target : 0);
  const from = useRef(shown);
  useEffect(() => {
    if (reduced() || document.hidden) { from.current = target; set(target); return; }
    const start = performance.now(), begin = from.current;
    let frame;
    const step = now => {
      const part = Math.min(1, Math.max(0, now - start) / ms), eased = 1 - (1 - part) ** 3;
      from.current = begin + (target - begin) * eased; set(from.current);
      if (part < 1) frame = requestAnimationFrame(step);
    };
    frame = requestAnimationFrame(step);
    return () => cancelAnimationFrame(frame);
  }, [target]);
  return shown;
}

/** The arc of ticks. `value` and `goal` are kcal; `caption` replaces the line under the number. */
export function Gauge({ value = 0, goal, label, caption, format: show, size = 212 }) {
  const part = useGlide(goal > 0 ? Math.min(1, value / goal) : 0, 900);
  const ticks = 36, r = 100, inner = 88;
  const all = useMemo(() => Array.from({ length: ticks }, (_, i) => {
    const angle = Math.PI * (1 - (i + 0.5) / ticks), half = 0.0195;
    const at = (radius, a) => `${(106 + radius * Math.cos(a)).toFixed(2)} ${(106 - radius * Math.sin(a)).toFixed(2)}`;
    return `M${at(r, angle + half)}L${at(r, angle - half)}L${at(inner, angle - half * 1.1)}L${at(inner, angle + half * 1.1)}z`;
  }), []);
  const energy = show || (n => format.kcal(n, { unit: false }));
  const left = goal - value;
  const line = caption || (goal > 0 ? html`${t("Goal {goal}", { goal: energy(goal) })}<i>·</i><b>${Math.round(left) === 0 ? t("Goal reached") : left > 0 ? t("{n} left", { n: energy(left) }) : t("{n} over", { n: energy(-left) })}</b>` : t("No goal"));
  return html`<div class="gauge" style=${{ width: `${size}px`, fontSize: `${size / 212}rem` }}>
    <svg viewBox="4 4 204 104" aria-hidden="true">${all.map((d, i) => html`<path key=${i} d=${d} class=${(i + 0.5) / ticks <= part ? "on" : ""} />`)}</svg>
    <div class="gauge-text"><span class="gauge-label">${label || t("Calories")}</span><strong>${energy(value)}</strong><span class="gauge-line">${line}</span></div>
  </div>`;
}

export function SlantBar({ value = 0, goal, color, count = 10, height = 7, whole }) {
  const [box, width] = useWidth(180);
  let part = useGlide(goal > 0 ? Math.min(1, Math.max(0, value / goal)) : 0);
  if (whole) part = Math.floor(part * count + 0.001) / count;
  const gap = 3, skew = height * 0.55, one = Math.max(1, (width - skew - gap * (count - 1)) / count);
  const id = useId();
  const path = Array.from({ length: count }, (_, i) => { const x = i * (one + gap); return `M${x + skew} 0h${one}l${-skew} ${height}h${-one}z`; }).join("");
  return html`<div class="slant" ref=${box} style=${{ height: `${height}px`, "--c": colorOf(color) }} aria-hidden="true"><svg width=${width} height=${height}>
    <defs><clipPath id=${id}><rect width=${width * part} height=${height} /></clipPath></defs><path d=${path} class="track" /><path d=${path} class="fill" clip-path=${`url(#${id})`} /></svg></div>`;
}

export function MacroBar({ label, value, goal, unit = "g", color, wide, count, onClick, show }) {
  const amount = show || (n => format.number(n, unit === "g" && n < 100 ? 1 : n < 10 ? 1 : 0));
  const left = goal - (value || 0);
  // Whole numbers from 10 up, or it doesn't fit beside the amount in a narrow window.
  const rest = show || (n => format.number(n, n < 10 ? 1 : 0));
  const status = !(goal > 0) ? t("No goal") : Math.abs(left) < 0.05 ? t("Goal reached") : left > 0 ? t("{n}{unit} left", { n: rest(left), unit }) : t("{n}{unit} over", { n: rest(-left), unit });
  const inner = html`<span class="macro-line"><span class="macro-name">${label}</span><b>${value === null || value === undefined ? "–" : amount(value)}</b><span class=${cx("macro-left", left < -0.05 && goal > 0 && "over")}>${status}</span></span><${SlantBar} value=${value || 0} goal=${goal} color=${color} count=${count || (wide ? 21 : 10)} />`;
  return onClick ? html`<button type="button" class=${cx("macro pressable", wide && "span")} onClick=${onClick}>${inner}</button>` : html`<div class=${cx("macro", wide && "span")}>${inner}</div>`;
}

export function Ring({ value = 0, goal = 1, color, size = 72, width = 8, children }) {
  const part = useGlide(goal > 0 ? Math.min(1, value / goal) : 0);
  const r = (size - width) / 2, length = 2 * Math.PI * r;
  return html`<div class="ring" style=${{ width: `${size}px`, height: `${size}px`, "--c": colorOf(color) }}><svg width=${size} height=${size} aria-hidden="true"><circle cx=${size / 2} cy=${size / 2} r=${r} stroke-width=${width} class="track" /><circle cx=${size / 2} cy=${size / 2} r=${r} stroke-width=${width} class="fill" stroke-dasharray=${`${length * part} ${length}`} transform=${`rotate(-90 ${size / 2} ${size / 2})`} visibility=${part > 0.004 ? "visible" : "hidden"} /></svg><div>${children}</div></div>`;
}

// MARK: Charts

export function useWidth(start = 600) {
  const ref = useRef();
  const [width, set] = useState(start);
  useLayoutEffect(() => {
    if (!ref.current) return;
    const measure = () => { const now = ref.current?.clientWidth; if (now) set(now); };
    measure();
    const watch = new ResizeObserver(measure);
    watch.observe(ref.current);
    return () => watch.disconnect();
  }, []);
  return [ref, width];
}

/** Round steps that cover min…max. */
export function ticksFor(min, max, want = 4) {
  if (!(max > min)) { max = min + 1; }
  const rough = (max - min) / want, power = 10 ** Math.floor(Math.log10(rough));
  const step = [1, 2, 2.5, 5, 10].map(n => n * power).find(n => n >= rough) || power * 10;
  const out = [];
  for (let at = Math.floor(min / step) * step; at <= max + step * 0.999; at += step) out.push(+at.toFixed(6));
  return out;
}

const dateTicks = (first, last, width) => {
  const days = Math.round((last - first) / 864e5), want = Math.max(2, Math.min(days + 1, Math.floor(width / 84)));
  return Array.from({ length: want }, (_, i) => { const date = new Date(first); date.setDate(date.getDate() + Math.round((days * i) / Math.max(1, want - 1))); return date; });
};
const textWidth = text => String(text).length * 7.1;

function Tip({ x, width, title, rows }) {
  const side = x > width * 0.62;
  return html`<div class="tip" style=${{ left: side ? undefined : `${x + 12}px`, right: side ? `${width - x + 12}px` : undefined }}><b>${title}</b>${rows.map(row => html`<span key=${row.label}><i style=${{ background: colorOf(row.color) }}></i>${row.label}<em>${row.value}</em></span>`)}</div>`;
}
const Legend = ({ items }) => html`<div class="legend">${items.map(item => html`<span key=${item.label}><i class=${cx(item.dashed && "dashed", item.dots && "dots")} style=${{ "--c": colorOf(item.color), opacity: item.faint ? 0.45 : 1 }}></i>${item.label}</span>`)}</div>`;

export function LineChart({ series = [], goal, goalLabel, range, format: show = n => format.number(n, 1), height = 220, label, legend = true }) {
  const [box, width] = useWidth();
  const [at, setAt] = useState(null);
  const time = point => +(point.x instanceof Date ? point.x : dayOf(point.date ?? point.x));
  const lines = series.map(line => ({ ...line, points: (line.points || []).map(point => ({ ...point, time: time(point), y: point.y ?? point.value ?? point.kg ?? null })) }));
  const known = lines.flatMap(line => line.points).filter(point => point.y !== null);
  if (!known.length) return html`<div ref=${box} class="chart-empty" style=${{ height: `${height}px` }}>${t("Nothing to show for these days yet.")}</div>`;
  const values = known.map(point => point.y).concat(goal > 0 ? [goal] : []);
  let [min, max] = range || [Math.min(...values), Math.max(...values)];
  if (!range && max - min < Math.abs(max) * 0.02) { min -= Math.max(1, max * 0.01); max += Math.max(1, max * 0.01); }
  const ticks = ticksFor(min, max), low = ticks[0], high = ticks[ticks.length - 1];
  const right = Math.max(...ticks.map(tick => textWidth(show(tick)))) + 12, bottom = 26, top = 8;
  const first = Math.min(...known.map(point => point.time)), last = Math.max(...known.map(point => point.time));
  const inner = Math.max(40, width - right), tall = height - bottom - top;
  const px = when => (last === first ? inner / 2 : 6 + ((when - first) / (last - first)) * (inner - 12));
  const py = y => top + (1 - (y - low) / (high - low)) * tall;
  const days = [...new Set(known.map(point => point.time))].sort((a, b) => a - b);
  const pathOf = points => { let open = false; return points.map(point => { if (point.y === null) { open = false; return ""; } const step = `${open ? "L" : "M"}${px(point.time).toFixed(1)} ${py(point.y).toFixed(1)}`; open = true; return step; }).join(""); };
  const pick = event => { const box = event.currentTarget.getBoundingClientRect(), x = event.clientX - box.left; setAt(days.reduce((best, day) => (Math.abs(px(day) - x) < Math.abs(px(best) - x) ? day : best), days[0])); };
  const keys = event => {
    const step = { ArrowLeft: -1, ArrowRight: 1 }[event.key];
    if (!step) return;
    event.preventDefault(); event.stopPropagation();
    setAt(days[Math.min(days.length - 1, Math.max(0, (at === null ? (step > 0 ? -1 : days.length) : days.indexOf(at)) + step))]);
  };
  const here = at === null ? [] : lines.map(line => ({ label: line.label, color: line.color, point: line.points.find(point => point.time === at) })).filter(row => row.point && row.point.y !== null);
  const summary = `${label || ""}. ${lines.map(line => { const some = line.points.filter(point => point.y !== null); return some.length ? `${line.label}: ${show(some[0].y)} – ${show(some[some.length - 1].y)}` : ""; }).filter(Boolean).join(". ")}`;
  return html`<div class="chart" ref=${box}>
    <svg width=${width} height=${height} role="img" tabindex="0" aria-label=${summary} onPointerMove=${pick} onPointerDown=${pick} onPointerLeave=${() => setAt(null)} onBlur=${() => setAt(null)} onKeyDown=${keys}>
      ${ticks.map(tick => html`<g key=${tick}><line x1="0" x2=${inner} y1=${py(tick)} y2=${py(tick)} class="grid" /><text x=${width} y=${py(tick) + 4} text-anchor="end">${show(tick)}</text></g>`)}
      ${dateTicks(first, last, inner).map((date, i, all) => html`<text key=${i} x=${px(+date)} y=${height - 5} text-anchor=${all.length > 1 && i === 0 ? "start" : all.length > 1 && i === all.length - 1 ? "end" : "middle"}>${format.date(date)}</text>`)}
      ${lines.map((line, i) => { const some = line.points.filter(point => point.y !== null); return line.area && some.length > 1 && html`<path key=${`a${i}`} d=${`${pathOf(some)}L${px(some[some.length - 1].time)} ${top + tall}L${px(some[0].time)} ${top + tall}z`} class="area" style=${{ fill: colorOf(line.color) }} />`; })}
      ${goal > 0 && goal >= low && goal <= high && html`<line x1="0" x2=${inner} y1=${py(goal)} y2=${py(goal)} class="goal" />`}
      ${lines.map((line, i) => html`<g key=${i} style=${{ color: colorOf(line.color), opacity: line.faint ? 0.45 : 1 }}>
        ${line.line !== false && html`<path d=${pathOf(line.points)} class=${cx("line", line.dashed && "dashed")} />`}
        ${(line.dots || line.points.filter(point => point.y !== null).length === 1) && line.points.filter(point => point.y !== null).map(point => html`<circle key=${point.time} cx=${px(point.time)} cy=${py(point.y)} r="3" fill="currentColor" />`)}</g>`)}
      ${here.length > 0 && html`<line x1=${px(at)} x2=${px(at)} y1=${top} y2=${top + tall} class="cross" />${here.map((row, i) => html`<circle key=${i} cx=${px(at)} cy=${py(row.point.y)} r="5" class="mark" style=${{ fill: colorOf(row.color) }} />`)}`}
    </svg>
    ${here.length > 0 && html`<div aria-live="polite"><${Tip} x=${px(at)} width=${width} title=${format.date(new Date(at), "medium")} rows=${here.map(row => ({ label: row.label, color: row.color, value: show(row.point.y) }))} /></div>`}
    ${legend && (lines.length > 1 || goal > 0) && html`<${Legend} items=${[...lines.filter(line => line.label), ...(goal > 0 ? [{ label: goalLabel || t("Goal"), color: "food", dashed: true }] : [])]} />`}
  </div>`;
}

export function BarChart({ bars = [], goal, line, lineLabel, format: show = n => format.number(n), height = 200, color, label, onSelect, goalLabel, selected }) {
  const [box, width] = useWidth();
  const [at, setAt] = useState(null);
  const values = bars.map(bar => bar.value || 0).concat(goal > 0 ? [goal] : [], (line || []).filter(n => n !== null));
  if (!bars.length) return html`<div ref=${box} class="chart-empty" style=${{ height: `${height}px` }}>${t("Nothing to show for these days yet.")}</div>`;
  const ticks = ticksFor(0, Math.max(...values, 1), 3), high = ticks[ticks.length - 1];
  const right = Math.max(...ticks.map(tick => textWidth(show(tick)))) + 12, bottom = 26, top = 8;
  const inner = Math.max(40, width - right), tall = height - bottom - top, slot = inner / bars.length;
  const thick = Math.max(1.5, Math.min(34, slot * (bars.length > 45 ? 0.72 : 0.62)));
  const py = y => top + (1 - y / high) * tall;
  const name = bar => bar.label ?? (bars.length <= 7 ? format.date(bar.date, "weekday") : format.date(bar.date));
  const every = Math.max(1, Math.ceil(bars.length / Math.max(1, Math.floor(inner / (bars.length <= 7 ? 34 : 66)))));
  const pick = event => { const box = event.currentTarget.getBoundingClientRect(); setAt(Math.min(bars.length - 1, Math.max(0, Math.floor((event.clientX - box.left) / slot)))); };
  const keys = event => {
    const step = { ArrowLeft: -1, ArrowRight: 1 }[event.key];
    if (step) { event.preventDefault(); event.stopPropagation(); setAt(Math.min(bars.length - 1, Math.max(0, (at ?? (step > 0 ? -1 : bars.length)) + step))); }
    if (event.key === "Enter" && at !== null) onSelect?.(bars[at], at);
  };
  const linePath = line && line.map((y, i) => (y === null ? "" : `${i && line[i - 1] !== null ? "L" : "M"}${(slot * (i + 0.5)).toFixed(1)} ${py(y).toFixed(1)}`)).join("");
  const some = bars.filter(bar => bar.value !== null && bar.value !== undefined);
  return html`<div class="chart" ref=${box}>
    <svg width=${width} height=${height} role="img" tabindex="0" class=${onSelect ? "clickable" : ""} aria-label=${`${label || ""}. ${some.length ? some.slice(-14).map(bar => `${name(bar)}: ${show(bar.value)}`).join(", ") : t("No data")}`} onPointerMove=${pick} onPointerDown=${pick} onPointerLeave=${() => setAt(null)} onBlur=${() => setAt(null)} onKeyDown=${keys} onClick=${() => at !== null && onSelect?.(bars[at], at)}>
      ${ticks.map(tick => html`<g key=${tick}><line x1="0" x2=${inner} y1=${py(tick)} y2=${py(tick)} class="grid" /><text x=${width} y=${py(tick) + 4} text-anchor="end">${show(tick)}</text></g>`)}
      ${bars.map((bar, i) => { const tallness = Math.max(0, tall - (py(bar.value || 0) - top)), r = Math.min(thick / 2, 6, tallness); const x = slot * (i + 0.5) - thick / 2, y = py(bar.value || 0);
        return html`<g key=${bar.date || i}>${tallness > 0 && html`<path d=${`M${x} ${top + tall}V${y + r}a${r} ${r} 0 0 1 ${r} ${-r}h${thick - 2 * r}a${r} ${r} 0 0 1 ${r} ${r}V${top + tall}z`} style=${{ fill: colorOf(bar.color || color) }} opacity=${at === null ? (selected === undefined || selected === bar.date ? 1 : 0.45) : at === i ? 1 : 0.45} />`}
          ${(bars.length - 1 - i) % every === 0 && html`<text x=${slot * (i + 0.5)} y=${height - 5} text-anchor="middle">${name(bar)}</text>`}</g>`; })}
      ${goal > 0 && html`<line x1="0" x2=${inner} y1=${py(goal)} y2=${py(goal)} class="goal" />`}
      ${linePath && html`<path d=${linePath} class="line thin" style=${{ color: "var(--text)" }} />`}
    </svg>
    ${at !== null && html`<div aria-live="polite"><${Tip} x=${slot * (at + 0.5)} width=${width} title=${bars[at].date ? format.date(bars[at].date, "medium") : bars[at].label} rows=${[{ label: label || t("Value"), color: bars[at].color || color, value: bars[at].value === null || bars[at].value === undefined ? "–" : show(bars[at].value) }, ...(goal > 0 ? [{ label: goalLabel || t("Goal"), color: "food", value: show(goal) }] : []), ...(line?.[at] ? [{ label: lineLabel || t("Average"), color: "var(--text)", value: show(line[at]) }] : [])]} /></div>`}
  </div>`;
}

on("toast", ({ text, ...options }) => toast(text, options));
