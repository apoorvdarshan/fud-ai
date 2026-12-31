// What every page uses: preact, the server, live data, going to pages, and numbers as text.
//
//   import { html, useState, api, useView, attempt, navigate, t, format, units, openSheet } from "/lib.js";
//
//   const { data, error, reload } = useView("progress", { from, to });   // null args = don't load yet
//     Loads again by itself when the diary changes. `data` is null until the first answer.
//   await api.call("log_water", { amount: 250, unit: "ml" });            // the phone's 43 actions
//   await api.act("set", { key, value });                                 // computer-only actions
//   await api.ai("status");  api.ai("connect", { provider, key });        // the plain AI methods
//   await api.stream("coach", { messages }, event => …, signal);          // {type:"text"|"tool"|"proposal"…}; resolves with the result
//     All of them give the answer, or throw an Error with .code and a .message a person can read.
//   await attempt(() => api.act(…), { done: t("Saved"), undo: true });    // toasts the error or the result; gives null when it failed
//   openSheet("weight") · "water" · "fast" · "add" {mode,date,meal,text} · "food" {id} · "nutrition" {date} · "connect-ai" · "help"
//   format.weight(77.4) → "77.4 kg" or "170.6 lb"; units.weight.to(170.6) → kg. Inside, everything is kg, cm, ml and kcal.
import {
  h, html, render, Component, createContext, useState, useReducer, useEffect, useLayoutEffect, useRef, useMemo, useCallback, useContext,
} from "/vendor/preact-htm.js";
import { t, setWords } from "/i18n.js";

export {
  h, html, render, Component, createContext, useState, useReducer, useEffect, useLayoutEffect, useRef, useMemo, useCallback, useContext,
  t, setWords,
};

// MARK: The desktop app

/** { system: "macos" | "windows" | "linux", version, program } in the desktop app's own window, null in a browser. */
export const desktop = window.fudDesktop || null;
if (desktop) document.documentElement.dataset.desktop = desktop.system;
/** The newer desktop app there is, { version, url, installs, step }, or null. It can come at any time.
 *  With `installs` the app can put it in place itself. While it does, `step` is { percent }, or {} after the download. */
export function useUpdate() {
  const [update, set] = useState(() => desktop?.update || null);
  useEffect(() => { const look = () => set(window.fudDesktop?.update || null); look(); addEventListener("fud-desktop-update", look); return () => removeEventListener("fud-desktop-update", look); }, []);
  return update;
}

// MARK: The browser extension

/** Set by `computer/extension/page/api.js`, null everywhere else. It answers instead of the server, and can't reach the phone or programs on this computer. */
export const extension = window.fudExtension || null;

// MARK: Server

export class ApiError extends Error {
  constructor(code, message, answer) { super(message); this.code = code; this.answer = answer; }
}

const offline = () => new ApiError("offline", extension ? t("Fud AI stopped working. Reload this page.") : desktop ? t("Fud AI stopped working. Close it and open it again.") : t("Fud AI on this computer isn't running. Start it with “fud-ai web” in a terminal."));

/** `fetch` for everything under /api. */
export const ask = (path, options) => (extension || window).fetch(path, options);

async function post(path, body, options = {}) {
  let response;
  try {
    response = await ask(path, {
      method: "POST",
      headers: options.raw ? { "Content-Type": options.type || "application/octet-stream" } : { "Content-Type": "application/json" },
      body: options.raw ? body : JSON.stringify(body),
      signal: options.signal,
      credentials: "same-origin",
    });
  } catch (error) {
    if (error.name === "AbortError") throw error;
    emit("connection", false);
    throw offline();
  }
  emit("connection", true);
  if (response.status === 401) { emit("locked", true); throw new ApiError("locked", t("This page isn't connected any more.")); }
  if (options.stream && response.ok) return response;
  let answer;
  try { answer = await response.json(); } catch { throw new ApiError("bad_answer", t("Something went wrong. Try again.")); }
  if (!response.ok || (answer && answer.ok === false)) {
    // The server names the terminal here, but in its own window Fud AI is what macOS asks about.
    if (desktop?.system === "macos" && answer?.error === "blocked") answer.message = t("This Mac doesn't let Fud AI use the local network. Turn on Fud AI in System Settings, Privacy & Security, Local Network, then close Fud AI and open it again.");
    throw new ApiError(answer?.error || `http_${response.status}`, answer?.message || t("Something went wrong. Try again."), answer);
  }
  return answer;
}

export const api = {
  view: (name, args = {}, signal) => post("/api/view", { name, args }, { signal }),
  call: (name, args = {}) => post("/api/call", { name, args }).then(changed),
  act: (name, args = {}) => post("/api/act", { name, args }).then(changed),
  ai: (method, args = {}, signal) => { const answer = post("/api/ai", { method, args }, { signal }); return ["connect", "disconnect", "use"].includes(method) ? answer.then(changed) : answer; },
  /** Trades the one-time key of the opening link for a cookie. */
  session: key => post("/api/session", { key }),
  /** A Blob; gives {id, url}. */
  addPhoto: blob => post("/api/photo", blob, { raw: true, type: blob.type || "image/jpeg" }),
  transcribe: (blob, language) => post(`/api/ai/transcribe${language ? `?language=${encodeURIComponent(language)}` : ""}`, blob, { raw: true, type: blob.type || "audio/webm" }),
  /** kind: "food" or "coach". Calls onEvent for every event and resolves with the last one's result. */
  async stream(kind, body, onEvent = () => {}, signal) {
    const response = await post(`/api/ai/${kind}`, body, { signal, stream: true });
    const reader = response.body.getReader();
    const decoder = new TextDecoder();
    let rest = "";
    let result = null;
    const take = line => {
      if (!line.trim()) return;
      const event = JSON.parse(line);
      if (event.type === "error") throw new ApiError(event.code, event.message);
      if (event.type === "done") result = event.result;
      onEvent(event);
    };
    try {
      for (;;) {
        const { value, done } = await reader.read();
        if (done) break;
        rest += decoder.decode(value, { stream: true });
        const lines = rest.split("\n");
        rest = lines.pop();
        lines.forEach(take);
      }
      take(rest);
    } catch (error) {
      reader.cancel().catch(() => {});
      if (error instanceof TypeError) throw offline();
      throw error;
    }
    return result;
  },
};

/** Some answers are a bare list and some keep it under a name. */
export const listOf = (answer, ...names) => {
  if (Array.isArray(answer)) return answer;
  for (const name of [...names, "items", "foods", "list", "result", "data"]) if (Array.isArray(answer?.[name])) return answer[name];
  return [];
};

// MARK: Small events

const bus = new Map();
export function on(name, handler) {
  if (!bus.has(name)) bus.set(name, new Set());
  bus.get(name).add(handler);
  return () => bus.get(name).delete(handler);
}
export function emit(name, value) { for (const handler of [...(bus.get(name) || [])]) handler(value); }

/** Opens one of the sheets the whole app has; see the list at the top. */
export const openSheet = (name, args = {}) => emit("sheet", { name, args });

// MARK: Live data

const views = new Map(); // key -> { name, args, data, text, error, users:Set, at, asking }
const keyOf = (name, args) => `${name} ${JSON.stringify(args || {})}`;
const KEPT_MS = 5 * 60_000;

function entryOf(name, args) {
  const key = keyOf(name, args);
  if (!views.has(key)) views.set(key, { key, name, args, data: null, text: "", error: null, users: new Set(), at: 0, turn: 0, asking: null });
  return views.get(key);
}
function load(entry) {
  const turn = ++entry.turn;
  const asking = (async () => {
    let data = null, error = null;
    try { data = await api.view(entry.name, entry.args || {}); } catch (problem) { error = problem; }
    if (entry.turn !== turn) return;
    entry.asking = null; entry.at = Date.now();
    // The same answer again draws nothing again.
    const text = data ? JSON.stringify(data) : "";
    if (data && text === entry.text && entry.data && !entry.error) return;
    if (data) { entry.data = data; entry.text = text; }
    entry.error = error;
    for (const user of [...entry.users]) user();
  })();
  return (entry.asking = asking);
}
/** Kept for a while, so going back is instant, but private data doesn't pile up. */
const letGo = entry => setTimeout(() => { if (!entry.users.size && views.get(entry.key) === entry && Date.now() - entry.at >= KEPT_MS) views.delete(entry.key); }, KEPT_MS + 1000);
/** Asks for a view before its page is there; gives its data, or null. */
export function prefetch(name, args = {}) { const entry = entryOf(name, args); if (!entry.asking && Date.now() - entry.at > 2000) { load(entry); letGo(entry); } return Promise.resolve(entry.asking).then(() => entry.data); }

/** A view of the diary that stays up to date: { data, error, loading, reload }. `keep` shows the old data while new args load. */
export function useView(name, args, { keep = false } = {}) {
  const [, redraw] = useReducer(n => n + 1, 0);
  const skip = args === null;
  const last = useRef(null);
  const entry = skip ? null : entryOf(name, args);
  useEffect(() => {
    if (skip) return;
    entry.users.add(redraw);
    // It may have come between drawing and now.
    if (entry.data !== last.current || entry.error) redraw();
    if (!entry.asking && Date.now() - entry.at > 1000) load(entry);
    return () => { entry.users.delete(redraw); letGo(entry); };
  }, [entry]);
  if (entry?.data) last.current = entry.data;
  const data = entry?.data || (keep ? last.current : null);
  return { data, error: entry?.error || null, loading: !skip && !entry?.data && !entry?.error, reload: () => load(entry) };
}

let soon = 0, quiet = 0;
export function refresh() {
  clearTimeout(soon);
  soon = setTimeout(() => {
    const unseen = [];
    for (const entry of views.values()) if (entry.users.size) load(entry); else { entry.data = null; entry.text = ""; entry.at = 0; entry.turn++; entry.asking = null; unseen.push(entry); }
    // The pages seen last are read again quietly, so going back to them never shows old numbers or a blank.
    clearTimeout(quiet);
    quiet = setTimeout(() => unseen.slice(-5).forEach(entry => { if (views.has(entry.key) && !entry.at && !entry.asking) load(entry); }), 400);
  }, 40);
}
const changed = answer => { refresh(); return answer; };

/** Listens for changes by the terminal app, an AI app or another window. */
export function listen() {
  let source, before = false;
  const open = () => {
    source = new (extension || window).EventSource("/api/events");
    source.addEventListener("change", refresh);
    source.onopen = () => { emit("connection", true); if (before) refresh(); before = true; };
    source.onerror = () => { emit("connection", false); if (source.readyState === EventSource.CLOSED) setTimeout(open, 4000); };
  };
  open();
  let left = 0;
  document.addEventListener("visibilitychange", () => { if (document.hidden) left = Date.now(); else if (Date.now() - left > 60_000) refresh(); });
  // A page left open moves on to the new day by itself.
  let day = dayText(new Date());
  setInterval(() => { const now = dayText(new Date()); if (now !== day) { day = now; refresh(); } }, 20_000);
}

// MARK: State of the app, for units and switches

let current = { units: { weight: "kg", height: "cm", water: "ml", energy: "kcal" }, features: {}, theme: {}, ai: {}, today: null };
export const appState = () => current;
/** The `state` view. The shell loads it before any page, so it is always there. */
export function useAppState() {
  const { data } = useView("state", {}, { keep: true });
  if (data) setAppState(data);
  return data || current;
}
export function setAppState(state) { current = { ...state, units: { ...current.units, ...state.units }, features: state.features || {}, theme: state.theme || {}, ai: state.ai || {} }; }

// MARK: Pages

export function route() {
  const [path, query] = (location.hash.replace(/^#/, "") || "/").split("?");
  return { path, parts: path.split("/").filter(Boolean), query: Object.fromEntries(new URLSearchParams(query || "")) };
}
export function navigate(to, { replace = false } = {}) {
  const hash = to.startsWith("#") ? to : `#${to}`;
  if (replace) history.replaceState(null, "", hash); else history.pushState(null, "", hash);
  dispatchEvent(new HashChangeEvent("hashchange"));
}
export function useRoute() {
  const [at, set] = useState(route);
  useEffect(() => {
    const go = () => set(route());
    addEventListener("hashchange", go); addEventListener("popstate", go);
    return () => { removeEventListener("hashchange", go); removeEventListener("popstate", go); };
  }, []);
  return at;
}

// MARK: Units and numbers

const KJ = 4.184, LB = 0.45359237, OZ = 29.5735295625, INCH = 2.54;
const same = value => value;
/** What a person sees and types: `unit`, `from` (kg → shown) and `to` (typed → kg). */
export const units = {
  get weight() { return current.units.weight === "lb" ? { unit: "lb", from: kg => kg / LB, to: lb => lb * LB, digits: 1 } : { unit: "kg", from: same, to: same, digits: 1 }; },
  get water() { return current.units.water === "oz" ? { unit: "oz", from: ml => ml / OZ, to: oz => oz * OZ, digits: 0 } : { unit: "ml", from: same, to: same, digits: 0 }; },
  get energy() { return current.units.energy === "kJ" ? { unit: "kJ", from: kcal => kcal * KJ, to: kj => kj / KJ, digits: 0 } : { unit: "kcal", from: same, to: same, digits: 0 }; },
  get length() { return current.units.height === "ftin" ? { unit: "in", from: cm => cm / INCH, to: inch => inch * INCH, digits: 1 } : { unit: "cm", from: same, to: same, digits: 1 }; },
};

const formats = new Map();
const formatter = (kind, options) => {
  const key = kind + JSON.stringify(options);
  if (!formats.has(key)) formats.set(key, kind === "n" ? new Intl.NumberFormat("en-US", options) : new Intl.DateTimeFormat("en-US", options));
  return formats.get(key);
};
const none = "–";
const known = value => value !== null && value !== undefined && Number.isFinite(+value);
/** "yyyy-MM-dd" as a local day. */
export const dayOf = text => { const [y, m, d] = String(text).slice(0, 10).split("-").map(Number); return new Date(y, m - 1, d); };
export const dayText = date => `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;
export const addDays = (day, n) => { const date = dayOf(day); date.setDate(date.getDate() + n); return dayText(date); };
export const today = () => current.today || dayText(new Date());

export const format = {
  /** 1,149.5 with up to `digits` decimals; "–" when unknown. */
  number: (value, digits = 0) => (known(value) ? formatter("n", { maximumFractionDigits: digits }).format(value) : none),
  /** Energy in the unit of choice: "1,149 kcal", or "1,149" with { unit: false }. */
  kcal: (value, { unit = true } = {}) => (known(value) ? format.number(units.energy.from(value)) + (unit ? ` ${units.energy.unit}` : "") : none),
  /** "17 g", "11.5 g". */
  grams: (value, unit = "g") => (known(value) ? `${format.number(value, 1)} ${unit}` : none),
  /** Any nutrient amount: two decimals below 1, one below 100. */
  amount: (value, unit = "") => (known(value) ? `${format.number(value, value < 1 ? 2 : value < 100 ? 1 : 0)}${unit ? ` ${unit}` : ""}` : none),
  weight: (kg, { unit = true, digits = 1, sign = false } = {}) => {
    if (!known(kg)) return none;
    const text = formatter("n", { minimumFractionDigits: digits, maximumFractionDigits: digits, signDisplay: sign ? "exceptZero" : "auto" }).format(units.weight.from(kg));
    return unit ? `${text} ${units.weight.unit}` : text;
  },
  water: (ml, { unit = true } = {}) => (known(ml) ? format.number(units.water.from(ml)) + (unit ? ` ${units.water.unit}` : "") : none),
  length: (cm, { unit = true } = {}) => (known(cm) ? format.number(units.length.from(cm), 1) + (unit ? ` ${units.length.unit}` : "") : none),
  height: cm => {
    if (!known(cm)) return none;
    if (current.units.height !== "ftin") return `${format.number(cm)} cm`;
    const inches = Math.round(cm / INCH);
    return `${Math.floor(inches / 12)} ft ${inches % 12} in`;
  },
  /** style: "short" Dec 24 · "long" Thursday, December 24 · "full" adds the year · "weekday" · "month" December 2026 · "relative" Today, Yesterday, else short. */
  date: (day, style = "short") => {
    if (!day) return none;
    const date = day instanceof Date ? day : String(day).length > 10 ? new Date(day) : dayOf(day);
    if (style === "relative") {
      const text = dayText(date), now = today();
      if (text === now) return t("Today");
      if (text === addDays(now, -1)) return t("Yesterday");
      if (text === addDays(now, 1)) return t("Tomorrow");
      style = "medium";
    }
    const year = date.getFullYear() !== dayOf(today()).getFullYear() ? { year: "numeric" } : {};
    const options = {
      short: { month: "short", day: "numeric", ...year },
      medium: { weekday: "short", month: "short", day: "numeric", ...year },
      long: { weekday: "long", month: "long", day: "numeric", ...year },
      full: { weekday: "long", month: "long", day: "numeric", year: "numeric" },
      weekday: { weekday: "short" },
      month: { month: "long", year: "numeric" },
    }[style];
    return formatter("d", options).format(date);
  },
  /** From ISO, Date or "HH:mm": "8:20 AM", as the computer shows time. */
  time: value => {
    if (!value) return none;
    let date = value;
    if (!(value instanceof Date)) {
      if (/^\d\d?:\d\d/.test(value)) { const [h, m] = value.split(":").map(Number); date = new Date(2000, 0, 1, h, m); } else date = new Date(value);
    }
    return new Intl.DateTimeFormat(undefined, { hour: "numeric", minute: "2-digit" }).format(date);
  },
  /** Minutes as "12h 5m". */
  duration: minutes => {
    if (!known(minutes)) return none;
    const total = Math.max(0, Math.round(minutes)), hours = Math.floor(total / 60), rest = total % 60;
    return hours ? (rest ? `${hours}h ${rest}m` : `${hours}h`) : `${rest}m`;
  },
};

/** What someone typed as a number: "1,5", "1.5" and "1 200" all work. Null when it isn't one. */
export function parseNumber(text) {
  let clean = String(text ?? "").trim().replace(/[\s\u00a0']/g, "");
  if (!clean) return null;
  if (clean.includes(",") && clean.includes(".")) clean = clean.replace(/,/g, "");
  else if (/^\d{1,3}(,\d{3})+$/.test(clean)) clean = clean.replace(/,/g, "");
  else clean = clean.replace(",", ".");
  const value = Number(clean);
  return Number.isFinite(value) && value >= 0 ? value : null;
}

/** The meal of a time of day, as on the phone: breakfast from 5, lunch from 12, dinner from 18, snack from 23. */
export function mealAt(date = new Date()) {
  const hour = date.getHours();
  return hour < 5 || hour >= 23 ? "snack" : hour < 12 ? "breakfast" : hour < 18 ? "lunch" : "dinner";
}
export const mealName = key => ({ breakfast: t("Breakfast"), lunch: t("Lunch"), dinner: t("Dinner"), snack: t("Snack") })[key] || t("Other");
export const MEALS = ["breakfast", "lunch", "dinner", "snack"];

// MARK: Look

export const THEMES = {
  fudPink: ["Fud Pink", "#FF375F", "#FF6B8A"], red: ["Red", "#FF3B30", "#FF6961"], orange: ["Orange", "#FF9500", "#FFB340"],
  green: ["Green", "#34C759", "#62D46F"], mint: ["Mint", "#00C7BE", "#66D4CF"], teal: ["Teal", "#30B0C7", "#64D2FF"],
  blue: ["Blue", "#0A84FF", "#5EAEFF"], purple: ["Purple", "#AF52DE", "#BF5AF2"], yellow: ["Yellow", "#FFCC00", "#FFD60A"],
  coral: ["Coral", "#FF7F50", "#FFA382"], roseGold: ["Rose Gold", "#C9807C", "#E8B4B0"], mochaBrown: ["Mocha Brown", "#A2845E", "#C9A57E"],
  indigo: ["Indigo", "#5856D6", "#7D7AFF"], lavender: ["Lavender", "#B57EDC", "#D0A9F5"], skyCyan: ["Sky Cyan", "#32ADE6", "#70CFFF"],
  graphite: ["Graphite", "#8E8E93", "#B8B8BE"], babyPink: ["Baby Pink", "#FF8FAB", "#FFB3C6"], lime: ["Lime", "#A0D911", "#C3E956"],
};
const PALE = ["yellow", "lime", "skyCyan", "babyPink", "lavender", "mint"];

const rgb = hex => [1, 3, 5].map(at => parseInt(hex.slice(at, at + 2), 16));
const light = hex => { const [r, g, b] = rgb(hex).map(v => { v /= 255; return v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4; }); return 0.2126 * r + 0.7152 * g + 0.0722 * b; };
const contrast = (a, b) => { const [x, y] = [light(a), light(b)].sort((m, n) => n - m); return (x + 0.05) / (y + 0.05); };
const mix = (hex, to, part) => `#${rgb(hex).map((v, i) => Math.round(v + (rgb(to)[i] - v) * part).toString(16).padStart(2, "0")).join("")}`;
/** The colour, moved towards black or white until small text in it can be read on `on`. */
function readable(hex, on) {
  const to = light(on) > 0.4 ? "#000000" : "#FFFFFF";
  let part = 0, out = hex;
  while (contrast(out, on) < 4.5 && part < 0.8) { part += 0.05; out = mix(hex, to, part); }
  return out;
}

// The least friendly surface small coloured text is on: a filled field, with a little of the colour itself.
const surfaces = { dark: "#262629", darkGray: "#37383E", light: "#E9DED2" };
let applied = "";
export function applyLook(theme = {}) {
  const [, start, end] = THEMES[theme.color] || THEMES.fudPink;
  const accent = theme.start || start, accent2 = theme.end || end;
  const chosen = theme.appearance || "dark";
  const look = chosen === "system" ? (matchMedia("(prefers-color-scheme: light)").matches ? "light" : "dark") : chosen;
  const vars = {
    "--accent": accent, "--accent-2": accent2,
    "--accent-text": readable(accent, mix(surfaces[look] || surfaces.dark, accent, look === "light" ? 0.05 : 0.1)),
    "--on-accent": PALE.includes(theme.color) ? "#1b1b1d" : "#ffffff",
  };
  const now = JSON.stringify([look, vars]);
  if (now === applied) return;
  applied = now;
  const root = document.documentElement;
  root.dataset.look = look;
  for (const [name, value] of Object.entries(vars)) root.style.setProperty(name, value);
  document.querySelector('meta[name="theme-color"]')?.setAttribute("content", { dark: "#000000", darkGray: "#202124", light: "#F4EBE0" }[look]);
  try { localStorage.setItem("look", JSON.stringify({ look: chosen, vars })); } catch { /* private windows */ }
}

/** True while the window is at least this wide. */
export function useWide(px = 900) {
  const query = useMemo(() => matchMedia(`(min-width: ${px}px)`), [px]);
  const [wide, set] = useState(query.matches);
  useEffect(() => { const change = () => set(query.matches); change(); query.addEventListener("change", change); return () => query.removeEventListener("change", change); }, [query]);
  return wide;
}

// MARK: Trying something

let toaster = () => {};
export const setToaster = show => { toaster = show; };
/** Runs it, shows what happened, and gives the answer or null. `undo: true` offers the diary's own undo. */
export async function attempt(work, { done, undo } = {}) {
  try {
    const answer = await work();
    if (done) toaster(done, undo ? { undo: undo === true ? () => attempt(() => api.act("undo"), { done: t("Undone") }) : undo } : {});
    return answer ?? true;
  } catch (error) {
    if (error.name !== "AbortError") toaster(error.message || t("Something went wrong. Try again."), { bad: true });
    return null;
  }
}
