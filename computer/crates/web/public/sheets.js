// The windows every page can open with openSheet(name, args), the shortcuts, and dropping photos anywhere.
import { html, useState, useEffect, on, t, openSheet, navigate, route, today, addDays } from "/lib.js";
import { Sheet, Icon, Kbd } from "/ui.js";
import { AddSheet, useDroppedPhotos } from "/add.js";
import { FoodSheet, CopySheet, RepeatSheet } from "/food-sheet.js";
import { WaterSheet, WeightSheet, FastSheet, NutritionSheet } from "/day-sheets.js";
import { ConnectAi } from "/connect-ai.js";
import { LinkFlow } from "/link-flow.js";
import { Palette } from "/palette.js";

const mac = /Mac|iPhone|iPad/.test(navigator.platform);
const command = mac ? "⌘" : "Ctrl";
const HELP = [
  [["N"], t("Add food")], [["/"], t("Search foods")], [[command, "K"], t("Find anything")], [["←", "→"], t("Day before or after")], [["T"], t("Today")],
  [["C"], t("Camera")], [["V"], t("Voice")], [["B"], t("Barcode")], [["W"], t("Water")], [["G"], t("Log weight")], [["1", "–", "6"], t("Go to a page")], [["Esc"], t("Close a window")], [["?"], t("This list")],
];
const HelpSheet = ({ onClose }) => html`<${Sheet} size="s" title=${t("Shortcuts")} onClose=${onClose}><dl class="keys">${HELP.map(([keys, text]) => html`<div key=${text}><dt>${keys.map(key => (key === "–" ? "–" : html`<${Kbd} key=${key}>${key}<//>`))}</dt><dd>${text}</dd></div>`)}</dl>
  <p class="muted small">${t("You can also drop or paste a photo of food anywhere.")}</p><//>`;
const AiSheet = ({ onClose }) => html`<${Sheet} title=${t("Connect an AI")} onClose=${onClose}><${ConnectAi} onDone=${onClose} /><//>`;
const LinkSheet = ({ onClose }) => html`<${Sheet} size="s" title=${t("Connect your phone")} onClose=${onClose}><${LinkFlow} onDone=${onClose} /><//>`;

const WINDOWS = { add: AddSheet, food: FoodSheet, copy: CopySheet, repeat: RepeatSheet, water: WaterSheet, weight: WeightSheet, fast: FastSheet, nutrition: NutritionSheet, "connect-ai": AiSheet, link: LinkSheet, help: HelpSheet, search: Palette };
let last = 0;

export function Sheets({ state }) {
  const [open, setOpen] = useState([]);
  useEffect(() => on("sheet", ({ name, args }) => { if (WINDOWS[name]) setOpen(now => (now[now.length - 1]?.name === name && name !== "food" ? now : [...now, { name, args: args || {}, id: ++last }])); }), []);
  // The installed app's own menu opens "/#/?add=text".
  useEffect(() => { const { add } = route().query; if (add && state.onboarded !== false) { navigate("/", { replace: true }); openSheet("add", { mode: add }); } }, []);
  const over = useDroppedPhotos(!!state.ai?.ready);
  return html`${open.map(({ name, args, id }) => html`<${WINDOWS[name]} key=${id} args=${args} onClose=${() => setOpen(now => now.filter(one => one.id !== id))} />`)}
    ${over && html`<div class="drop" aria-hidden="true"><span><${Icon} name="image" size=${34} />${t("Drop to add a photo")}</span></div>`}`;
}

export function Keys({ state }) {
  useEffect(() => {
    const press = event => {
      if (event.defaultPrevented || event.isComposing) return;
      const key = event.key.toLowerCase();
      if ((event.metaKey || event.ctrlKey) && key === "k" && !event.shiftKey && !event.altKey) { event.preventDefault(); openSheet("search"); return; }
      if (event.metaKey || event.ctrlKey || event.altKey) return;
      const at = event.target;
      if (document.querySelector("dialog[open]") || at.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(at.tagName)) return;
      const date = /^\d{4}-\d\d-\d\d$/.test(route().parts[1] || "") ? route().parts[1] : undefined;
      const pages = ["/", "/progress", "/coach", ...(state.features?.workouts === false ? [] : ["/workouts"]), "/health", "/settings"];
      const go = {
        n: () => openSheet("add", { date }), "/": () => openSheet("add", { mode: "search", date }), "?": () => openSheet("help"), c: () => openSheet("add", { mode: "camera", date }), v: () => openSheet("add", { mode: "voice", date }), b: () => openSheet("add", { mode: "barcode", date }),
        w: () => state.features?.water !== false && openSheet("water", { date: date && date <= today() ? date : undefined }), g: () => openSheet("weight"), t: () => navigate("/"),
      }[key] || (/^[1-6]$/.test(key) && pages[key - 1] ? () => navigate(pages[key - 1]) : null);
      if (go) { event.preventDefault(); go(); }
    };
    addEventListener("keydown", press);
    return () => removeEventListener("keydown", press);
  }, [state]);
  return null;
}
