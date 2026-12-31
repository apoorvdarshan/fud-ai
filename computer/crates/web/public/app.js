// The shell: signing in with the opening link, the menu, the pages, and the sheets every page can open.
import { html, render, useState, useEffect, useRef, api, t, emit, on, listen, route, navigate, useRoute, useAppState, useView, applyLook, setAppState, prefetch, dayText, openSheet, refresh, format, desktop, extension, useUpdate } from "/lib.js";
import { Icon, IconButton, Spinner, Empty, Button, Skeleton, Mascot, UpdateAction, toast } from "/ui.js";
import { Sheets, Keys } from "/sheets.js";

const PAGES = {
  home: () => import("/pages/home.js"), ui: () => import("/pages/ui.js"), welcome: () => import("/pages/onboarding.js"),
  progress: () => import("/pages/progress.js"), health: () => import("/pages/health.js"), coach: () => import("/pages/coach.js"), workouts: () => import("/pages/workouts.js"), settings: () => import("/pages/settings.js"),
};
const STYLED = ["progress", "health", "coach", "workouts", "settings"];
const MENU = [["home", t("Home")], ["progress", t("Progress")], ["coach", t("Coach")], ["workouts", t("Workouts")], ["health", t("Health")], ["settings", t("Settings")]];
const TABS = ["home", "progress", "coach", "workouts", "settings"];

const loaded = {}, coming = {};
const fetchPage = name => (coming[name] ||= Promise.all([PAGES[name](), STYLED.includes(name) && styles(`/pages/${name}.css`)]).then(([module]) => { loaded[name] = module.default; }).catch(error => { delete coming[name]; throw error; }));
function LazyPage({ name, args }) {
  const [, redraw] = useState(0);
  const [failed, setFailed] = useState(null);
  useEffect(() => {
    let here = true;
    setFailed(null);
    if (!loaded[name]) fetchPage(name).then(() => { if (here) redraw(n => n + 1); }).catch(error => { console.error(error); if (here) setFailed(error); });
    return () => { here = false; };
  }, [name]);
  if (failed) return html`<div class="page"><${Empty} icon="warning" color="warn" title=${t("This page didn't open")} text=${t("Reload to try again.")} action=${html`<${Button} kind="soft" icon="refresh" onClick=${() => location.reload()}>${t("Reload")}<//>`} /></div>`;
  const View = loaded[name];
  return View ? html`<${View} ...${args} />` : html`<div class="page"><${Skeleton} lines=${4} /></div>`;
}
const styles = href => new Promise(done => { const link = document.createElement("link"); link.rel = "stylesheet"; link.href = href; link.onload = link.onerror = done; document.head.append(link); });

/** Which diary is open, and whether the phone is there. */
function DiaryState({ state }) {
  const phone = state.diary === "phone" ? state.phone || {} : null;
  const away = phone && !phone.connected;
  const line = !phone ? t("On this computer") : away ? (phone.updatedAt ? t("Last updated {time}", { time: sameDay(phone.updatedAt) }) : t("Not connected right now")) : t("Connected");
  return html`<a class="diary-state" href=${extension ? "#/settings/data" : "#/settings/phone"} title=${extension ? t("Export, import and backups") : t("Choose which diary is used")}>
    <span class="diary-icon"><${Icon} name=${phone ? "phone" : "computer"} size=${20} />${phone && html`<i class=${away ? "away" : ""}></i>`}</span>
    <span class="row-text"><b>${phone ? phone.name || t("Your phone") : t("This computer's diary")}</b><small>${line}</small></span></a>`;
}
const sameDay = at => (format.date(at, "relative") === t("Today") ? format.time(at) : `${format.date(at)}, ${format.time(at)}`);

/** Draws the note about a newer desktop app, until it is closed for that version. */
function useUpdateNote() {
  const update = useUpdate();
  const [closed, setClosed] = useState(() => { try { return localStorage.getItem("update-closed"); } catch { return null; } });
  const close = () => { setClosed(update.version); try { localStorage.setItem("update-closed", update.version); } catch { /* until the next start */ } };
  return () => update && (update.step || update.version !== closed) && html`<div class="update" role="status"><b>${t("Fud AI {version} is out", { version: update.version })}</b><${UpdateAction} update=${update} kind="soft" />${!update.step && html`<${IconButton} icon="close" size=${15} label=${t("Close")} onClick=${close} />`}</div>`;
}

function Shell({ state }) {
  const updateNote = useUpdateNote();
  const at = useRoute();
  const name = at.parts[0] === "home" || !at.parts.length ? "home" : at.parts[0];
  const main = useRef();
  const page = PAGES[name] && name !== "welcome" ? name : "home";
  const menu = MENU.filter(([key]) => key !== "workouts" || state.features?.workouts !== false);
  useEffect(() => { scrollTo(0, 0); document.title = page === "home" ? "Fud AI" : `${MENU.find(([key]) => key === page)?.[1] || ""} · Fud AI`; }, [page]);
  const link = ([key, label]) => html`<a key=${key} href=${key === "home" ? "#/" : `#/${key}`} class=${page === key ? "on" : ""} aria-current=${page === key ? "page" : undefined}><${Icon} name=${key} size=${23} /><span>${label}</span></a>`;
  return html`<div class="shell">
    <a class="skip" href="#main" onClick=${event => { event.preventDefault(); main.current.focus(); }}>${t("Skip to content")}</a>
    <nav class="side" aria-label=${t("Main")}>
      <a class="brand" href="#/"><img src="/img/icon-72.png" alt="" width="34" height="34" /><b>Fud AI</b></a>
      <button type="button" class="btn primary side-add" onClick=${() => openSheet("add")}><${Icon} name="plus" size=${19} /><span>${t("Add food")}</span><kbd>N</kbd></button>
      <div class="side-links">${menu.map(link)}</div>
      <div class="side-end">
        ${updateNote()}
        ${state.ai?.ready === false && html`<button type="button" class="connect-ai" onClick=${() => openSheet("connect-ai")}><${Icon} name="ai" size=${20} /><span class="row-text"><b>${t("Connect an AI")}</b><small>${t("For photos, voice and text")}</small></span></button>`}
        <${DiaryState} state=${state} />
      </div>
    </nav>
    <main id="main" ref=${main} tabindex="-1"><div class="top-state"><${DiaryState} state=${state} /><a class="top-health" href="#/health" aria-current=${page === "health" ? "page" : undefined}><${Icon} name="health" size=${17} />${t("Health")}</a></div>${updateNote()}<${LazyPage} name=${page} args=${{ route: at }} key=${page} /></main>
    <nav class="tabs" aria-label=${t("Main")}>${menu.filter(([key]) => TABS.includes(key)).map(link)}</nav>
  </div>`;
}

function Locked({ message }) {
  return html`<div class="alone"><${Mascot} name="teddy" size=${120} /><h1>${t("Open Fud AI again")}</h1>
    ${desktop ? html`<p class="muted">${t("Your diary didn't open. Close Fud AI and open it again.")}</p>` : html`<p class="muted">${message || t("This browser isn't let in yet. Run this in a terminal and use the link it opens:")}</p><code>fud-ai web</code>`}
    <${Button} kind="soft" icon="refresh" onClick=${() => location.reload()}>${t("Try again")}<//></div>`;
}

function App() {
  const [locked, setLocked] = useState(false);
  const [here, setHere] = useState(true);
  useEffect(() => { const a = on("locked", () => setLocked(true)), b = on("connection", setHere); return () => { a(); b(); }; }, []);
  if (locked) return html`<${Locked} />`;
  return html`<${Ready} />${!here && html`<div class="offline" role="status"><${Icon} name="cloudoff" size=${18} />${extension ? t("Fud AI stopped. Reload this page.") : desktop ? t("Fud AI stopped. Close it and open it again.") : t("Fud AI stopped. Start it again with “fud-ai web”.")}</div>`}`;
}

function Ready() {
  const { data, error } = useView("state", {}, { keep: true });
  const at = useRoute();
  useEffect(() => { if (data) { setAppState(data); applyLook(data.theme); } }, [data]);
  useEffect(() => { const look = matchMedia("(prefers-color-scheme: light)"); const change = () => applyLook(data?.theme); look.addEventListener("change", change); return () => look.removeEventListener("change", change); }, [data]);
  if (!data && error?.code === "locked") return html`<${Locked} />`;
  if (!data) return error ? html`<div class="alone"><${Empty} icon="warning" color="warn" title=${t("Your diary didn't open")} text=${error.message} action=${html`<${Button} kind="soft" onClick=${refresh}>${t("Try again")}<//>`} /></div>` : html`<div class="alone"><${Spinner} size=${28} label=${t("Loading")} /></div>`;
  setAppState(data);
  // The phone has the profile, so its diary never needs onboarding.
  const fresh = data.onboarded === false && data.diary !== "phone" && at.parts[0] !== "ui";
  return html`${fresh ? html`<${LazyPage} name="welcome" args=${{ state: data }} />` : html`<${Shell} state=${data} /><${Keys} state=${data} />`}<${Sheets} state=${data} />`;
}

async function start() {
  const root = document.getElementById("app");
  const key = /^#k=([0-9a-f]+)$/.exec(location.hash)?.[1];
  if (key) {
    // Out of the address bar and the history before anything else.
    history.replaceState(null, "", "/#/");
    try { await api.session(key); } catch (error) { if (error.code === "offline") toast(error.message, { bad: true }); }
  }
  // Asked for together, not one after the other.
  prefetch("state");
  if (/^(#\/?)?$/.test(location.hash)) { const now = new Date(); prefetch("home", { date: dayText(now) }); }
  render(html`<${App} />`, root);
  if (!(await prefetch("state"))) return; // the app itself says why
  listen();
  // The other pages come while nothing else happens, so the first switch is quick too.
  const idle = window.requestIdleCallback || (run => setTimeout(run, 600));
  setTimeout(() => idle(() => Object.keys(PAGES).filter(name => name !== "ui" && name !== "welcome").forEach(name => fetchPage(name).catch(() => {}))), 700);
}
start();
