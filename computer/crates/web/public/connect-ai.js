// Choosing the person's own AI: a program that is already here, a local model, or a key.
//   html`<${ConnectAi} onDone=${() => …} />`, or openSheet("connect-ai") for a window.
import { html, useState, useEffect, api, attempt, t, listOf } from "/lib.js";
import { List, Row, Button, Field, Select, Notice, Skeleton, IconButton, Icon, IconTile, Section, Tag, colorOf, toast } from "/ui.js";

let logos = null;
/** The logo of an AI service on a tile, or the icon when there is none. */
export function AiLogo({ id, icon = "ai", color = "accent", size = 36 }) {
  const [, setHere] = useState(!!logos);
  useEffect(() => { if (!logos) import("/ai-logos.js").then(file => { logos = file.logos; }, () => { logos = {}; }).then(() => setHere(true)); }, []);
  const logo = logos?.[id];
  if (logos && !logo) return html`<${IconTile} icon=${icon} color=${color} size=${size} />`;
  const [box, ...shapes] = logo || [];
  return html`<span class="tile" style=${{ "--c": colorOf(color), width: `${size}px`, height: `${size}px`, borderRadius: `${Math.round(size * 0.3)}px` }}><svg viewBox=${box || "0 0 24 24"} width=${Math.round(size * 0.56)} height=${Math.round(size * 0.56)} fill="currentColor" fill-rule="evenodd" aria-hidden="true">${shapes.map((shape, i) => { const [d, opacity] = [shape].flat(); return html`<path key=${i} d=${d} fill-opacity=${opacity} />`; })}</svg></span>`;
}

const iconOf = one => ({ program: "computer", local: "database", key: "key", custom: "link" })[one.kind] || "ai";

export const isNamed = (one, search) => `${one.name} ${one.id}`.toLowerCase().includes(search.trim().toLowerCase());
export const FindAi = props => html`<${Field} label=${t("Find a service")} hideLabel type="search" placeholder=${t("Find a service")} autocomplete="off" spellcheck="false" ...${props} />`;

export function ConnectAi({ onDone }) {
  const [list, setList] = useState(null), [problem, setProblem] = useState(null), [chosen, setChosen] = useState(null), [key, setKey] = useState(""), [url, setUrl] = useState(""), [model, setModel] = useState(null), [busy, setBusy] = useState(null), [all, setAll] = useState(false), [search, setSearch] = useState("");
  const load = () => api.ai("providers").then(answer => { setList(listOf(answer, "providers")); setProblem(null); }, error => setProblem(error.message));
  useEffect(() => { load(); }, []);
  const connect = async (one, more = {}) => {
    setBusy(one.id); setProblem(null);
    try { await api.ai("connect", { provider: one.id, model: more.model || one.defaultModel || undefined, ...more }); toast(t("{name} is connected", { name: one.name })); onDone?.(one); } catch (error) { setProblem(error.message); }
    setBusy(null);
  };
  const open = one => { setChosen(one); setKey(""); setUrl(one.baseUrl || ""); setModel(one.defaultModel || one.models?.[0]?.id || ""); setProblem(null); };
  if (!list) return problem ? html`<${Notice} kind="bad" action=${html`<${Button} kind="plain" small onClick=${load}>${t("Try again")}<//>`}>${problem}<//>` : html`<${Skeleton} lines=${5} />`;
  if (chosen) {
    const custom = chosen.kind === "custom", needs = chosen.needsKey;
    const send = event => { event.preventDefault(); connect(chosen, { key: key.trim() || undefined, baseUrl: url.trim() || undefined, model: model?.trim?.() || undefined }); };
    return html`<form class="stack-l" onSubmit=${send}><div class="line"><${IconButton} icon="chevron-left" kind="round" label=${t("Back")} onClick=${() => setChosen(null)} /><h3>${chosen.name}</h3>${chosen.free && html`<${Tag}>${t("Free to start")}<//>`}</div>
      ${chosen.note && html`<p class="muted">${chosen.note}</p>`}
      ${chosen.keyUrl && html`<p>${t("1. Get a key from their website. 2. Copy it. 3. Paste it here.")} <a href=${chosen.keyUrl} target="_blank" rel="noreferrer">${t("Get a key")}</a></p>`}
      ${(custom || chosen.kind === "local") && html`<${Field} label=${t("Address")} placeholder=${chosen.addressHint || "http://localhost:1234/v1"} value=${url} onChange=${setUrl} autofocus=${custom} autocomplete="off" />`}
      ${(needs || custom) && html`<${Field} label=${needs ? t("Key") : t("Key, if it needs one")} type="password" value=${key} onChange=${setKey} autofocus=${!custom} autocomplete="off" spellcheck="false" hint=${t("Kept on this computer and sent only to {name}.", { name: custom ? t("that address") : chosen.name })} />`}
      ${chosen.models?.length > 1 ? html`<${Select} showLabel label=${t("Model")} options=${chosen.models.map(one => ({ value: one.id, label: one.name + (one.vision === false ? ` (${t("no photos")})` : "") }))} value=${model} onChange=${setModel} />` : !chosen.models?.length && html`<${Field} label=${t("Model")} value=${model || ""} onChange=${setModel} autocomplete="off" />`}
      ${problem && html`<${Notice} kind="bad">${problem}<//>`}
      <${Button} type="submit" busy=${!!busy} disabled=${(needs && !key.trim()) || (custom && !url.trim())}>${busy ? t("Trying it") : t("Connect")}<//></form>`;
  }
  const here = list.filter(one => one.ready && one.kind !== "key" && one.kind !== "custom"), saved = list.filter(one => one.ready && one.kind === "key");
  const free = list.filter(one => !one.ready && one.kind === "key" && one.free), rest = list.filter(one => !one.ready && !free.includes(one)).concat(list.filter(one => one.ready && one.kind === "custom"));
  const row = one => {
    const off = one.kind === "program" && !one.ready;
    return html`<${Row} key=${one.id} thumb=${html`<${AiLogo} id=${one.id} icon=${iconOf(one)} color=${one.ready ? "food" : "muted"} />`} title=${one.name} subtitle=${[one.status, one.note].filter(Boolean).join(". ")} onClick=${off ? undefined : () => (one.ready && one.kind !== "custom" ? connect(one) : open(one))} disabled=${!!busy}
      trailing=${one.ready && one.kind !== "custom" ? html`<${Button} small kind="soft" busy=${busy === one.id} onClick=${() => connect(one)}>${t("Use")}<//>` : off && one.installHint ? html`<code class="hint-code">${one.installHint}</code>` : undefined} />`;
  };
  return html`<div class="stack-l">
    <p class="muted">${t("Fud AI uses an AI of your own for photos, voice, your own words and Coach. Everything else works without one.")}</p>
    ${problem && html`<${Notice} kind="bad">${problem}<//>`}
    ${here.length + saved.length > 0 && html`<${Section} title=${t("Ready on this computer")}><${List}>${[...here, ...saved].map(row)}<//><//>`}
    ${free.length > 0 && html`<${Section} title=${t("With a free key")}><${List}>${free.map(row)}<//><//>`}
    ${all ? html`<${Section} title=${t("Others")}><${FindAi} value=${search} onChange=${setSearch} /><${List}>${rest.filter(one => isNamed(one, search)).map(row)}<//><//>` : html`<${Button} kind="soft" onClick=${() => setAll(true)}>${t("Show {n} more", { n: rest.length })}<//>`}</div>`;
}
