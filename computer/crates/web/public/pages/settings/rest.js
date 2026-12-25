// The phone, AI apps, appearance and units, data, about and support.
import { html, useState, api, attempt, openSheet, useAppState, applyLook, desktop, useUpdate, t, format, today, addDays, THEMES } from "/lib.js";
import { Button, Card, Empty, Field, Icon, IconTile, List, Notice, Row, Segmented, Select, Sheet, Spinner, confirm, toast } from "/ui.js";
import { Waiting, moment, phoneName, usesPhone } from "/pages/progress/parts.js";
import { Code, PhoneSays, Switch, Title, save, useSettings } from "/pages/settings/bits.js";
import { LINKS } from "/pages/settings/catalog.js";

// MARK: Phone

export function PhoneSection() {
  const state = useAppState(), phone = state.phone, onPhone = usesPhone(state);
  // The window belongs to the shell, so it stays when the diary changes.
  const connect = () => openSheet("link");
  const use = (diary) => state.diary !== diary && attempt(() => api.act("link_use", { diary }), { done: diary === "phone" ? t("You see your phone's diary now") : t("You see this computer's diary now") });
  const [busy, setBusy] = useState(false);
  const move = async () => {
    setBusy(true);
    const plan = await attempt(() => api.act("link_move"));
    setBusy(false);
    if (!plan) return;
    const n = plan.add?.total;
    if (n === 0) { toast(t("Your phone has all of them already")); return; }
    if (!await confirm({ title: t("Copy this computer's entries to the phone?"), text: [n ? t("{n} entries are added to your phone's diary. This computer keeps its own too.", { n: format.number(n) }) : t("They are added to your phone's diary. This computer keeps its own too."), ...(plan.stays || [])].join(" "), action: t("Copy") })) return;
    setBusy(true);
    const answer = await attempt(() => api.act("link_move", { confirm: true }));
    setBusy(false);
    if (answer) toast(answer.message || t("Copied to your phone"), { bad: answer.finished === false });
  };
  const forget = async () => { if (await confirm({ title: t("Disconnect {phone}?", { phone: phoneName(state) }), text: t("Both diaries stay where they are. This computer shows its own diary again."), action: t("Disconnect"), danger: true })) attempt(() => api.act("link_forget"), { done: t("Disconnected") }); };
  const seen = moment(phone?.updatedAt);
  const choice = (diary, icon, title, text, off) => html`<button type="button" role="radio" class=${state.diary === diary ? "card st-diary selected" : "card st-diary pressable"} aria-checked=${state.diary === diary ? "true" : "false"} disabled=${off} onClick=${() => use(diary)}><${IconTile} icon=${icon} size=${48} color=${state.diary === diary ? "accent" : "muted"} /><b>${title}</b><span class="muted small">${text}</span><${Icon} name=${state.diary === diary ? "check-circle" : "plus-circle"} size=${22} class=${state.diary === diary ? "accent st-on" : "st-off"} /></button>`;
  return html`
    ${phone ? html`<${Card}><div class="line st-now"><${IconTile} icon="phone" size=${52} color=${phone.connected ? "food" : "muted"} /><div class="grow"><h2>${phoneName(state)}</h2><p class="muted small">${phone.connected ? t("Connected") : seen ? t("Away. Last seen {time}.", { time: seen }) : t("Away")}</p></div><${Button} kind="soft" small onClick=${connect}>${t("Connect another")}<//></div>
        ${!phone.connected && html`<p class="muted small st-hint">${t("Open Fud AI on it, on the same Wi-Fi as this computer. With Tailscale on both, it also works from anywhere.")}</p>`}<//>`
      : html`<${Card}><${Empty} icon="phone" title=${t("Use the diary on your phone here")} text=${t("See and log everything from your phone on this computer. It connects directly over your own Wi-Fi, encrypted, with no account.")} action=${html`<${Button} icon="link" onClick=${connect}>${t("Connect your phone")}<//>`} /><//>
        <${Card} title=${t("How it works")}><ol class="st-steps"><li>${t("On the phone, open Fud AI, then Settings, Connect to Computer, and turn it on.")}</li><li>${t("Choose Connect your phone here.")}</li><li>${t("Check that both screens show the same code, then tap Allow on the phone.")}</li></ol><//>`}
    <${Title} text=${t("You can change this at any time. Nothing is deleted.")}>${t("Diary in use")}<//>
    <div class="st-diaries" role="radiogroup" aria-label=${t("Diary in use")}>
      ${choice("phone", "phone", t("My phone's diary"), phone ? t("Read from and saved on {phone}.", { phone: phoneName(state) }) : t("Connect a phone first."), !phone)}
      ${choice("computer", "computer", t("This computer's diary"), t("Kept only here, separate from the phone."))}</div>
    ${phone && html`<${List}><${Row} icon="copy" color="water" title=${t("Copy this computer's entries to the phone")} subtitle=${t("Adds what you logged here to the phone's diary.")} trailing=${busy ? html`<${Spinner} />` : undefined} onClick=${busy ? undefined : move} /><${Row} icon="trash" danger title=${t("Disconnect {phone}", { phone: phoneName(state) })} onClick=${forget} /><//>`}`;
}

// MARK: AI apps

// The desktop app is its own MCP server, since there may be no `fud-ai` command.
const PROGRAM = desktop?.program || "fud-ai", WINDOWS = desktop?.system === "windows";
const JSON_TEXT = JSON.stringify({ mcpServers: { "fud-ai": { command: PROGRAM, args: ["mcp"] } } }, null, 2);
/** The same for a terminal. PowerShell drops a bare -- on its way to programs that npm installed. */
const START = desktop ? `${WINDOWS ? `"--" "${PROGRAM}"` : `-- "${PROGRAM.replace(/["\\$`]/g, "\\$&")}"`} mcp` : "-- fud-ai mcp";
/** Opened on the disk image, or from the hidden place macOS puts an app that was never moved: gone later. */
const WONT_LAST = desktop?.system === "macos" && /^\/Volumes\/|\/AppTranslocation\//.test(PROGRAM);
export const AppsSection = () => (WONT_LAST ? html`<${Card}><${Empty} icon="move" title=${t("Move Fud AI to Applications first")} text=${t("AI apps have to find Fud AI in a place that stays. Close it, drag it to your Applications folder and open it from there. Then come back to this page.")} /><//>` : html`
  <p class="muted st-says">${t("Add Fud AI to the AI you already talk to. Then say “I had two eggs and toast” there, and it lands in the diary in use here.")}</p>
  <div class="st-groups">
    ${[["Claude Code", `claude mcp add --scope user fud-ai ${START}`], ["Codex", `codex mcp add fud-ai ${START}`], ["OpenCode", `opencode mcp add fud-ai --global ${START}`]].map(([name, command]) => html`<${Card} key=${name}><div class="stack"><div class="line"><${IconTile} icon="computer" size=${40} /><h3>${name}</h3></div><p class="muted small">${t("Run this once in a terminal:")}</p><${Code} label=${t("Copy the command for {name}", { name })}>${command}<//></div><//>`)}
    <${Card}><div class="stack"><div class="line"><${IconTile} icon="computer" size=${40} /><h3>${t("Claude Desktop and others")}</h3></div><p class="muted small">${t("Add this to the app's MCP settings:")}</p><${Code} label=${t("Copy the settings")}>${JSON_TEXT}<//></div><//>
  </div>
  <${Notice}>${t("Start a new chat in the app afterwards. It can read your diary and add to it, so only add it to an AI you trust.")}<//>`);

// MARK: Appearance and units

export function AppearanceSection() {
  const state = useAppState(), settings = useSettings(), { of, value } = settings;
  if (!settings.view.data) return html`<${Waiting} view=${settings.view} />`;
  const look = value("appearance") || state.theme?.appearance || "dark", color = value("theme_color") || state.theme?.color || "fudPink";
  // Shown at once; a change that isn't saved goes back.
  const change = async (key, next) => { const theme = { appearance: look, color, [key === "appearance" ? "appearance" : "color"]: next }; applyLook(theme); if (!await save(key, next)) applyLook(state.theme); };
  const looks = { system: t("System"), light: t("Light"), dark: t("Dark"), darkGray: t("Dark gray") };
  const pick = (key, title) => (of(key) ? html`<${Row} title=${title} trailing=${html`<${Select} label=${title} value=${value(key)} options=${of(key).choices.map((one) => ({ value: one.value, label: t(one.label) }))} onChange=${(next) => save(key, next)} />`} />` : null);
  return html`<${PhoneSays} />
    <div class="st-looks" role="radiogroup" aria-label=${t("Appearance")}>${(of("appearance")?.choices || Object.keys(looks).map((one) => ({ value: one }))).map(({ value: one }) => html`<button type="button" role="radio" key=${one} aria-checked=${look === one ? "true" : "false"} class=${look === one ? "on" : ""} onClick=${() => change("appearance", one)}><span class=${`st-look ${one}`} aria-hidden="true"><i></i><i></i><i></i></span><span>${looks[one] || one}</span></button>`)}</div>
    <${Card} title=${t("Theme color")} value=${THEMES[color]?.[0] && t(THEMES[color][0])}><div class="st-colors" role="radiogroup" aria-label=${t("Theme color")}>${Object.entries(THEMES).map(([key, [name, start]]) => html`<button type="button" role="radio" key=${key} aria-checked=${color === key ? "true" : "false"} aria-label=${t(name)} title=${t(name)} style=${{ "--c": start }} onClick=${() => change("theme_color", key)}>${color === key && html`<${Icon} name="check" size=${22} />`}</button>`)}</div><//>
    <${Title}>${t("Units")}<//>
    <${List} label=${t("Units")}>${pick("units", t("Weight, height and water"))}${pick("weight_unit", t("Weight"))}${pick("height_unit", t("Height"))}${pick("water_unit", t("Water"))}${pick("energy_unit", t("Energy"))}
      <${Switch} settings=${settings} id="week_starts_monday" title=${t("Week starts on Monday")} /><//>`;
}

// MARK: Data

const download = (text, name, type) => {
  const url = URL.createObjectURL(new Blob([text], { type })), link = document.createElement("a");
  link.href = url; link.download = name; link.click();
  setTimeout(() => URL.revokeObjectURL(url), 10_000);
};
/** The file inside an answer: its text, or the answer itself. */
const textOf = (answer) => { const text = answer.text ?? answer.content ?? answer.backup ?? answer.data; if (typeof text === "string") return text; const { ok, ...rest } = answer; return JSON.stringify(text ?? rest, null, 2); };
const FORMATS = { json: ["application/json", "JSON"], csv: ["text/csv", "CSV"], md: ["text/markdown", "Markdown"] };

function pickFile(accept) {
  return new Promise((resolve) => { const input = document.createElement("input"); input.type = "file"; input.accept = accept; input.hidden = true;
    const done = (file) => { input.remove(); resolve(file); };
    input.onchange = () => done(input.files[0] || null); input.oncancel = () => done(null);
    // Safari's engine only tells about Cancel when the field is in the page.
    document.body.append(input); input.click(); });
}

function EraseSheet({ onClose }) {
  const [typed, setTyped] = useState("");
  const ok = typed.trim() === "DELETE";
  const go = async () => { if (ok && await attempt(() => api.act("erase_all", { confirm: "DELETE" }), { done: t("Everything is deleted") })) { onClose(); location.hash = "#/"; } };
  return html`<${Sheet} size="s" title=${t("Delete all data?")} onClose=${onClose} footer=${html`<${Button} kind="danger" disabled=${!ok} onClick=${go}>${t("Delete everything")}<//>`}>
    <p>${t("Every food, weight, workout, chat and setting in this computer's diary is deleted. This can't be undone. The diary on your phone stays.")}</p>
    <form onSubmit=${(event) => { event.preventDefault(); go(); }}><${Field} label=${t("Type DELETE to go on")} autocomplete="off" spellcheck="false" value=${typed} onChange=${setTyped} /></form><//>`;
}

export function DataSection() {
  const state = useAppState(), phone = usesPhone(state);
  const [kind, setKind] = useState("json");
  const [range, setRange] = useState("all");
  const [erase, setErase] = useState(false);
  const [busy, setBusy] = useState("");
  const run = async (name, work) => { setBusy(name); await work(); setBusy(""); };
  const exportNow = () => run("export", async () => {
    const args = { format: kind };
    if (range !== "all") { args.from = addDays(today(), 1 - range); args.to = today(); }
    const answer = await attempt(() => api.act("export", args));
    if (answer) download(textOf(answer), answer.name || `fud-ai-${today()}.${kind}`, FORMATS[kind][0]);
  });
  const importNow = () => run("import", async () => {
    const file = await pickFile(".json,.csv,.md,.txt");
    if (!file) return;
    if (file.size > 40_000_000) { toast(t("That file is too large to be a diary."), { bad: true }); return; }
    const answer = await attempt(async () => api.act("import", { text: await file.text() }));
    if (answer) { const n = answer.added ?? answer.imported ?? answer.count; toast(n === 0 ? t("Everything in that file is here already") : typeof n === "number" ? t("{n} entries added", { n: format.number(n) }) : t("Imported"), { undo: () => attempt(() => api.act("undo"), { done: t("Undone") }) }); }
  });
  const backup = () => run("backup", async () => { const answer = await attempt(() => api.act("backup")); if (answer) download(textOf(answer), `fud-ai-backup-${today()}.json`, "application/json"); });
  const restore = () => run("restore", async () => {
    const file = await pickFile(".json");
    if (!file || !await confirm({ title: t("Restore this backup?"), text: t("{file} replaces everything in this computer's diary.", { file: file.name }), action: t("Restore"), danger: true })) return;
    await attempt(async () => api.act("restore", { text: await file.text() }), { done: t("Restored") });
  });
  const go = (name, label, work) => html`<${Button} kind="soft" small busy=${busy === name} disabled=${!!busy && busy !== name} onClick=${work}>${label}<//>`;
  return html`
    ${phone && html`<${Notice} icon="phone">${t("Your diary is on {phone}. Export, back up or import it in Fud AI there, under Settings, Data.", { phone: phoneName(state) })}<//>`}
    ${!phone && html`<${Card} title=${t("Export")}><div class="stack-l"><p class="muted">${t("A copy of your diary to read, share or open in another app.")}</p>
      <div class="line wrap between"><${Segmented} label=${t("File type")} value=${kind} onChange=${setKind} options=${Object.entries(FORMATS).map(([value, [, label]]) => ({ value, label }))} /><${Select} label=${t("Period")} value=${range} onChange=${setRange} options=${[{ value: "all", label: t("Everything") }, { value: 7, label: t("Last 7 days") }, { value: 30, label: t("Last 30 days") }, { value: 90, label: t("Last 90 days") }, { value: 365, label: t("Last year") }]} />
      <${Button} icon="download" busy=${busy === "export"} onClick=${exportNow}>${t("Export")}<//></div></div><//>`}
    ${!phone && html`<${List} label=${t("Data")}>
      <${Row} icon="upload" color="water" title=${t("Import")} subtitle=${t("Add a diary file from Fud AI on a phone or another computer.")} trailing=${go("import", t("Choose file"), importNow)} />
      <${Row} icon="download" color="food" title=${t("Backup")} subtitle=${t("One file with everything except AI keys. Keep it somewhere safe.")} trailing=${go("backup", t("Save"), backup)} />
      <${Row} icon="undo" color="burn" title=${t("Restore")} subtitle=${t("Go back to a backup file.")} trailing=${go("restore", t("Choose file"), restore)} /><//>
      <${List} label=${t("Delete")}><${Row} icon="trash" danger title=${t("Delete all data")} subtitle=${t("Deletes this computer's diary. The phone's stays.")} onClick=${() => setErase(true)} /><//>`}
    <p class="muted small st-says">${t("Everything stays on this computer. Only what you send to your own AI leaves it.")}</p>
    ${erase && html`<${EraseSheet} onClose=${() => setErase(false)} />`}`;
}

// MARK: About and support

const Links = ({ label, rows }) => html`<${List} label=${label}>${rows.map(([icon, title, href, subtitle, color]) => html`<${Row} key=${href} icon=${icon} color=${color} title=${title} subtitle=${subtitle} href=${href} />`)}<//>`;

export function AboutSection() {
  const state = useAppState(), update = useUpdate(), version = desktop?.version || state.version;
  return html`
    <${Card}><div class="line st-now"><img src="/img/icon-192.png" alt="" width="64" height="64" /><div class="grow"><h2>Fud AI</h2><p class="muted">${version ? t("Version {n} on this computer", { n: version }) : t("On this computer")}</p><p class="muted small">${t("Free and open source. No account, no ads, nothing to buy.")}</p></div></div>
      ${update && html`<div class="st-update"><b>${t("Fud AI {version} is out", { version: update.version })}</b><${Button} small icon="download" href=${update.url}>${t("Download")}<//></div>`}<//>
    <div class="st-groups">
      <${Links} label=${t("Help")} rows=${[["warning", t("Report a bug"), LINKS.bug, t("On GitHub"), "burn"], ["plus-circle", t("Request a feature"), LINKS.feature, t("On GitHub"), "food"], ["support", "Discord", LINKS.discord, t("Ask questions and meet others"), "fast"], ["text", t("Contact"), LINKS.contact, "apoorv@fud-ai.app", "water"]]} />
      <${Links} label=${t("Phone apps")} rows=${[["phone", t("Fud AI for iPhone"), LINKS.ios, "App Store"], ["phone", t("Fud AI for Android"), LINKS.android, "Google Play", "food"], ["star", t("Star Fud AI on GitHub"), LINKS.source, t("The source code is there too"), "burn"]]} />
      <${Links} label=${t("Follow")} rows=${[["globe", t("Website"), LINKS.website, "fud-ai.app"], ["user", "X", LINKS.x, "@fudaiapp", "muted"], ["camera", "Instagram", LINKS.instagram, "@fudaiapp"]]} />
      <${Links} label=${t("Legal")} rows=${[["lock", t("Privacy"), LINKS.privacy, null, "food"], ["book", t("Terms"), LINKS.terms, null, "muted"]]} />
    </div>`;
}

export const SupportSection = () => html`
  <${Card}><${Empty} mascot="teddy" title=${t("Fud AI is free")} text=${t("Every feature, on the phone and here. If it helps you, a small amount keeps it going.")} action=${html`<div class="line wrap st-support"><${Button} icon="heart" href=${LINKS.sponsors}>${t("GitHub Sponsors")}<//><${Button} kind="soft" icon="support" href=${LINKS.kofi}>${t("Ko-fi")}<//></div>`} /><//>
  <${Links} label=${t("Other ways to help")} rows=${[["star", t("Star Fud AI on GitHub"), LINKS.source, t("Helps others find it"), "burn"], ["share", t("Tell a friend"), LINKS.website, "fud-ai.app"]]} />`;
