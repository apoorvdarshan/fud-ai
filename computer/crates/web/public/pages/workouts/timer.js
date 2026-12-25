// The rest timer. It keeps counting while the person is on another page.
import { html, useEffect, useReducer, t } from "/lib.js";
import { Card, IconButton, Button, Ring, toast } from "/ui.js";

let timer = null; // { until, length } while resting
let tick = 0;
const users = new Set();
const tell = () => { for (const user of users) user(); };

export const left = () => (timer ? Math.max(0, Math.ceil((timer.until - Date.now()) / 1000)) : 0);
export function startRest(seconds) {
  clearInterval(tick);
  if (!(seconds > 0)) return;
  timer = { until: Date.now() + seconds * 1000, length: seconds };
  tick = setInterval(() => { if (left() === 0) { stopRest(); toast(t("Rest is over")); } else tell(); }, 250);
  tell();
}
export function stopRest() { clearInterval(tick); timer = null; tell(); }
function add(seconds) { if (timer) { timer = { until: timer.until + seconds * 1000, length: Math.max(timer.length, left() + seconds) }; if (left() === 0) stopRest(); else tell(); } }

export const clock = (seconds) => `${Math.floor(seconds / 60)}:${String(Math.round(seconds % 60)).padStart(2, "0")}`;

export function useRest() {
  const [, redraw] = useReducer((n) => n + 1, 0);
  useEffect(() => { users.add(redraw); return () => users.delete(redraw); }, []);
  return timer;
}

export function RestCard({ seconds, onLength }) {
  const running = useRest();
  const now = running ? left() : seconds;
  return html`<${Card} title=${t("Rest timer")} class=${running ? "wo-rest on" : "wo-rest"}><div class="line wo-rest-line">
    <${Ring} value=${running ? now : 0} goal=${running ? running.length : 1} size=${84} width=${7}><span class="num" role="timer" aria-label=${t("Rest left")}>${clock(now)}</span><//>
    ${running ? html`<div class="stack grow"><div class="line"><${Button} small kind="soft" onClick=${() => add(-15)}>−15 s<//><${Button} small kind="soft" onClick=${() => add(15)}>+15 s<//></div><${Button} small kind="plain" onClick=${stopRest}>${t("Skip")}<//></div>`
      : html`<div class="stack grow"><${Button} small icon="play" onClick=${() => startRest(seconds)}>${t("Start")}<//>
        <div class="line wo-length"><${IconButton} icon="minus" size=${15} label=${t("Shorter")} disabled=${seconds <= 15} onClick=${() => onLength(seconds - 15)} /><span class="muted small">${t("{n} s", { n: seconds })}</span><${IconButton} icon="plus" size=${15} label=${t("Longer")} disabled=${seconds >= 600} onClick=${() => onLength(seconds + 15)} /></div></div>`}
  </div>${!running && html`<p class="muted small wo-hint">${t("Starts by itself when you tick off a set today.")}</p>`}<//>`;
}

/** On a phone the timer stays above the tab bar while it runs. */
export function RestPill() {
  const running = useRest();
  if (!running) return null;
  return html`<div class="wo-pill" role="timer" aria-label=${t("Rest left")}><b class="num">${clock(left())}</b><${Button} small kind="soft" onClick=${() => add(15)}>+15 s<//><${IconButton} icon="close" size=${16} label=${t("Skip rest")} onClick=${stopRest} /></div>`;
}
