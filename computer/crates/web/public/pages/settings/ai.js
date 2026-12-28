// AI: the programs already on this computer, free services, keys, local models, backups and speech.
import { html, useEffect, useRef, useState, api, attempt, extension, listOf, on, useAppState, t } from "/lib.js";
import { Button, Card, Empty, Field, Icon, IconButton, List, Menu, Notice, Row, Select, Sheet, Skeleton, Spinner, Tag, Toggle, confirm, toast } from "/ui.js";
import { AiLogo, FindAi, isNamed } from "/connect-ai.js";
import { Code, Title } from "/pages/settings/bits.js";

/** Whisper needs no connecting: it works when it is on this computer. */
const WHISPER = "whisper";
const onlySpeech = (one) => one.chat === false;
/** The code itself, or the one inside an address that has it. */
const codeIn = (text) => { try { return new URL(text).searchParams.get("code") || text; } catch { return text; } };
const isLink = (text) => /^https:\/\//.test(text || "");
const nameOfModel = (provider, id) => provider?.models?.find((one) => one.id === id)?.name || id || "";

function useAI() {
  const [found, setFound] = useState({ providers: null, status: null, error: null });
  const latest = useRef(0), timer = useRef(0);
  // Programs and servers still being checked are asked about again until they answered.
  const load = async (tries = 0) => {
    const mine = ++latest.current;
    clearTimeout(timer.current);
    try {
      const [providers, status] = await Promise.all([api.ai("providers"), api.ai("status")]);
      if (mine !== latest.current) return;
      const list = listOf(providers, "providers");
      setFound({ providers: list, status, error: null });
      if (tries < 60 && list.some((one) => one.checking || one.loadingModels)) timer.current = setTimeout(() => load(tries + 1), 300);
    } catch (error) { if (mine === latest.current) setFound((now) => ({ ...now, error })); }
  };
  useEffect(() => { load(); const off = on("ai-changed", () => load()); return () => { off(); latest.current++; clearTimeout(timer.current); }; }, []);
  return { ...found, load: () => load() };
}

/** A model from the list, or one the person types. */
function ModelField({ provider, value, onChange }) {
  const models = provider.models || [], known = !value || models.some((one) => one.id === value);
  const [typing, setTyping] = useState(!models.length || !known);
  if (typing) return html`<${Field} label=${t("Model")} value=${value} placeholder=${provider.kind === "local" ? "gemma4" : ""} autocapitalize="off" autocorrect="off" spellcheck="false" onChange=${onChange} hint=${models.length ? undefined : t("The exact name the service uses.")} trailing=${models.length > 0 && html`<${Button} kind="plain" small onClick=${() => { setTyping(false); onChange(provider.defaultModel || models[0].id); }}>${t("List")}<//>`} />`;
  return html`<${Select} showLabel label=${t("Model")} value=${value} options=${[...models.map((one) => ({ value: one.id, label: one.vision === false ? t("{name} (no photos)", { name: one.name }) : one.name })), { value: "__other", label: t("Another model") }]} onChange=${(id) => { if (id === "__other") { setTyping(true); onChange(""); } else onChange(id); }} />`;
}

function ConnectSheet({ provider, onClose, onDone }) {
  const [key, setKey] = useState("");
  const [address, setAddress] = useState(provider.baseUrl || "");
  const [model, setModel] = useState(provider.defaultModel || provider.models?.[0]?.id || "");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const custom = provider.kind === "custom", local = provider.kind === "local", speech = onlySpeech(provider), program = provider.kind === "program", browser = provider.signIn === "browser";
  const [signIn, setSignIn] = useState(null); // the page to sign in on
  const [code, setCode] = useState("");
  const open = useRef(true);
  useEffect(() => () => { open.current = false; }, []);
  const ok = (!provider.needsKey || key.trim() || provider.env) && (!custom || (/^https?:\/\/\S+$/.test(address.trim()) && model.trim()));
  const go = async () => {
    if (!ok || busy) return;
    connect({ ...(key.trim() ? { key: key.trim() } : provider.env ? { useEnv: true } : {}), ...(address.trim() && address.trim() !== provider.baseUrl ? { baseUrl: address.trim() } : {}) });
  };
  const connect = async (extra) => {
    setBusy(true); setError(null);
    const args = { provider: provider.id, ...(model.trim() ? { model: model.trim() } : {}), ...extra };
    try {
      const answer = await api.ai("connect", args);
      if (!open.current) { onDone(); return; }
      if (program) await api.ai("use", { provider: provider.id, model: answer.model || args.model });
      setKey(""); onDone(answer.warning ? { provider, warning: answer.warning } : null); onClose();
      if (!answer.warning) toast(t("{name} is connected", { name: provider.name }));
    } catch (problem) { if (open.current) { setError(problem.message); setSignIn(null); } }
    if (open.current) setBusy(false);
  };
  const viaBrowser = async () => {
    setError(null);
    try {
      const { signIn: page } = await api.ai("connect", { provider: provider.id, signIn: "start" });
      setSignIn(page.url); window.open(page.url, "_blank", "noopener");
      connect({ signIn: "wait" });
    } catch (problem) { setError(problem.message); }
  };
  return html`<${Sheet} title=${provider.name} onClose=${onClose} footer=${html`<${Button} busy=${busy} disabled=${!ok} onClick=${go}>${busy ? (signIn ? t("Waiting") : t("Checking")) : program ? t("Use {name}", { name: provider.name }) : t("Connect")}<//>`}>
    <form class="stack-l" onSubmit=${(event) => { event.preventDefault(); go(); }}>
      ${provider.note && html`<${Notice} kind=${provider.billsKey ? "warn" : "info"}>${provider.note}<//>`}
      ${provider.env && html`<p class="muted small">${t("A key was found in {name} on this computer. Leave the key empty to use it.", { name: provider.env })}</p>`}
      ${browser && (signIn ? html`<div class="stack"><p>${t("Say yes on the page that opened, then come back here.")} <a href=${signIn} target="_blank" rel="noreferrer">${t("Open it again")}</a></p>
          <${Field} label=${t("Nothing happens? Paste the address of the last page")} autocomplete="off" spellcheck="false" value=${code} onChange=${setCode} trailing=${html`<${Button} kind="plain" small disabled=${!code.trim()} onClick=${() => connect({ code: codeIn(code.trim()) })}>${t("Use it")}<//>`} /></div>`
        : html`<div class="stack"><${Button} wide icon="external" disabled=${busy} onClick=${viaBrowser}>${t("Sign in with {name}", { name: provider.name })}<//><p class="muted small st-or">${t("No key to copy. Or use a key:")}</p></div>`)}
      ${provider.needsKey && !signIn && isLink(provider.keyUrl) && html`<div class="st-step"><span class="st-n">1</span><div class="grow"><b>${provider.free ? t("Get a free key") : t("Get a key")}</b><p class="muted small">${t("Sign in on their page, make a key and copy it.")}</p></div><${Button} kind="soft" small icon="external" href=${provider.keyUrl}>${t("Open the page")}<//></div>`}
      ${(provider.needsKey || custom) && !signIn && html`<div class="st-step"><span class="st-n">${custom ? 1 : 2}</span><div class="grow stack">
        ${custom && html`<${Field} label=${t("Address")} type="url" placeholder=${provider.addressHint || "http://localhost:8000/v1"} value=${address} onChange=${setAddress} hint=${t("Any server that speaks the OpenAI format.")} />`}
        <${Field} label=${custom ? t("Key (if it needs one)") : t("Paste the key here")} type="password" autocomplete="off" spellcheck="false" autofocus=${!custom && !browser} value=${key} onChange=${(text) => { setKey(text); setError(null); }} />
        <p class="muted small line"><${Icon} name="lock" size=${15} />${t("Kept on this computer only. It is never shown again.")}</p></div></div>`}
      ${local && html`<${Field} label=${t("Address")} type="url" placeholder=${t("Found by itself")} value=${address} onChange=${setAddress} hint=${t("Only needed when it runs somewhere else.")} />`}
      ${!speech && html`<${ModelField} provider=${provider} value=${model} onChange=${setModel} />`}
      ${error && html`<${Notice} kind="bad">${error}<//>`}
      <button type="submit" hidden></button></form><//>`;
}

/** How to get a program that isn't here, or isn't signed in. */
function InstallSheet({ provider, onClose, onDone }) {
  const signIn = provider.installed && provider.signedIn === false && provider.signIn, hint = signIn || provider.installHint;
  return html`<${Sheet} title=${provider.name} onClose=${onClose} footer=${html`<${Button} onClick=${() => { onDone(); onClose(); }}>${t("Look again")}<//>`}>
    <p>${provider.status}</p>
    ${hint && (isLink(hint) ? html`<${Button} kind="soft" icon="external" href=${hint}>${t("Open the page")}<//>` : html`<div class="stack"><p class="muted">${signIn ? t("Sign in once with this command in a terminal:") : t("Run this in a terminal, then open the program once and sign in:")}</p><${Code}>${hint}<//></div>`)}
    ${provider.note && html`<${Notice}>${provider.note}<//>`}<//>`;
}

function InUse({ status, provider, reload }) {
  const [busy, setBusy] = useState(false);
  const [answer, setAnswer] = useState(null);
  useEffect(() => setAnswer(null), [status.provider, status.model]);
  if (!status.ready || !provider) return html`<${Card}><${Empty} icon="ai" title=${t("No AI connected yet")} text=${t("Pick one below. Fud AI uses it to read photos and descriptions of food, and for Coach. Everything else works without it.")} /><//>`;
  const test = async () => {
    setBusy(true); setAnswer(null);
    const start = performance.now();
    try { const { warning } = await api.ai("connect", { provider: provider.id, model: status.model }); setAnswer(warning ? { warn: true, text: warning } : { text: t("It answered in {n} seconds.", { n: ((performance.now() - start) / 1000).toFixed(1) }) }); } catch (error) { setAnswer({ bad: true, text: error.message }); }
    setBusy(false);
  };
  const choose = async (model) => { if (model && await attempt(() => api.ai("use", { provider: provider.id, model }), { done: t("Saved") })) reload(); };
  return html`<${Card} class="st-inuse"><div class="line st-now"><${AiLogo} id=${provider.id} size=${52} /><div class="grow"><span class="muted small">${t("In use")}</span><h2>${provider.name}</h2><p class="muted small">${provider.status}</p></div><${Button} kind="soft" busy=${busy} onClick=${test}>${t("Test")}<//></div>
    ${answer && html`<${Notice} icon=${answer.bad || answer.warn ? "warning" : "check-circle"} kind=${answer.bad ? "bad" : answer.warn ? "warn" : "info"}>${answer.text}<//>`}
    ${status.billsKey && provider.note && html`<${Notice} icon="warning" kind="warn">${provider.note}<//>`}
    <div class="st-lines">${provider.models?.length > 1 ? html`<${Row} title=${t("Model")} trailing=${html`<${Select} label=${t("Model")} value=${status.model} options=${provider.models.map((one) => ({ value: one.id, label: one.name }))} onChange=${choose} />`} />` : html`<${Row} title=${t("Model")} value=${nameOfModel(provider, status.model)} />`}
      <${Row} title=${t("Reads photos")} value=${status.vision === false ? t("No, choose another model for photos") : t("Yes")} /></div><//>`;
}

function Backups({ status, ready, reload }) {
  const list = (status.backups || []).map((one) => (typeof one === "string" ? { provider: one } : one));
  const find = (id) => ready.find((one) => one.id === id);
  const put = async (next) => { if (await attempt(() => api.ai("use", { backups: next }))) reload(); };
  const more = ready.filter((one) => one.id !== status.provider && !list.some((used) => used.provider === one.id));
  return html`<${Title} text=${t("When your AI is out of use or doesn't answer, these take over in this order.")}>${t("Backups")}<//>
    ${list.length > 0 && html`<${List} label=${t("Backups")}>${list.map((one, i) => html`<${Row} key=${one.provider} thumb=${html`<span class="st-n">${i + 1}</span>`} title=${find(one.provider)?.name || one.name || one.provider} subtitle=${nameOfModel(find(one.provider), one.model)} trailing=${html`<span class="line">${i > 0 && html`<${IconButton} icon="chevron-up" label=${t("Earlier")} onClick=${() => { const next = [...list]; [next[i - 1], next[i]] = [next[i], next[i - 1]]; put(next); }} />`}<${IconButton} icon="close" label=${t("Remove")} onClick=${() => put(list.filter((_, at) => at !== i))} /></span>`} />`)}<//>`}
    ${more.length > 0 ? html`<div class="chips">${more.map((one) => html`<${Button} key=${one.id} small kind="soft" icon="plus" onClick=${() => put([...list, { provider: one.id, model: one.model || one.defaultModel || one.models?.[0]?.id || "" }])}>${one.name}<//>`)}</div>` : !list.length && html`<p class="muted small st-says">${t("Connect a second AI and it can be a backup.")}</p>`}`;
}

/** What every request tells the AI, and where nutrients come from. */
function About({ status, reload }) {
  const [text, setText] = useState(status.context || "");
  useEffect(() => setText(status.context || ""), [status.context]);
  const put = async (args) => { if (await attempt(() => api.ai("use", args), { done: t("Saved") })) reload(); };
  return html`<${Title}>${t("Food answers")}<//>
    <${Card}><form class="stack" onSubmit=${(event) => { event.preventDefault(); put({ context: text.trim() }); }}><${Field} multiline label=${t("What your AI should know")} placeholder=${t("I cook with little oil. My cups hold 300 ml.")} value=${text} maxlength="4000" onChange=${setText} hint=${t("Sent with every food you describe or photograph.")} />
      ${text.trim() !== (status.context || "") && html`<div><${Button} type="submit" small>${t("Save")}<//></div>`}</form><//>
    <${List}><${Row} icon="book" color="food" title=${t("Compare with the USDA food tables")} subtitle=${t("Uses measured values for simple foods where they match. The tables are part of Fud AI.")} trailing=${html`<${Toggle} label=${t("Compare with the USDA food tables")} value=${!!status.referenceFoods} onChange=${(on) => put({ referenceFoods: on })} />`} /><//>`;
}

export function AISection() {
  const state = useAppState();
  const { providers, status, error, load } = useAI();
  const [sheet, setSheet] = useState(null);
  const [all, setAll] = useState(false);
  const [others, setOthers] = useState(false);
  const [search, setSearch] = useState("");
  const [warning, setWarning] = useState(null);
  const done = (found) => { setWarning(found?.warning ? found : null); load(); };
  useEffect(() => { load(); }, [state.ai?.ready, state.ai?.provider]);
  if (!providers || !status) return error ? html`<${Card}><${Empty} icon="warning" color="burn" title=${t("The AI list couldn't load")} text=${error.message} action=${html`<${Button} onClick=${load}>${t("Try again")}<//>`} /><//>` : html`<div class="stack-l"><p class="muted small st-says" role="status">${t("Looking for AI on this computer")}</p><${Skeleton} height=${170} /><${Skeleton} height=${280} /></div>`;
  const chat = providers.filter((one) => !onlySpeech(one));
  const current = chat.find((one) => one.id === status.provider);
  const use = async (one) => { if (await attempt(() => api.ai("use", { provider: one.id, model: one.model || one.defaultModel || one.models?.[0]?.id || "" }), { done: t("Fud AI uses {name} now", { name: one.name }) })) load(); };
  const forget = async (one) => { if (await confirm({ title: t("Disconnect {name}?", { name: one.name }), text: one.needsKey ? t("Its key is deleted from this computer.") : t("You can connect it again at any time."), danger: true, action: t("Disconnect") }) && await attempt(() => api.ai("disconnect", { provider: one.id }), { done: t("Disconnected") })) load(); };
  const line = (one) => {
    const inUse = status.ready && one.id === status.provider;
    // A program that was never used here shows what it costs first.
    const fresh = one.kind === "program" && one.ready && !one.model;
    const setup = () => setSheet({ kind: (one.kind === "program" && !one.ready) || (one.kind === "local" && !one.ready) ? "install" : "connect", one });
    const end = one.checking ? html`<span role="status" aria-label=${t("Checking")}><${Spinner} /></span>` : onlySpeech(one) && one.ready ? html`<${Tag} icon="check">${t("Connected")}<//>` : inUse ? html`<${Tag} icon="check">${t("In use")}<//>` : one.ready ? html`<${Button} small kind="soft" onClick=${() => (fresh ? setup() : use(one))}>${t("Use")}<//>` : html`<${Button} small kind="soft" onClick=${setup}>${one.kind === "program" || one.kind === "local" ? t("Set up") : t("Connect")}<//>`;
    const more = one.ready && !fresh ? html`<${Menu} label=${t("More for {name}", { name: one.name })} items=${[one.kind !== "program" && { label: one.needsKey ? t("Replace the key") : t("Change"), icon: "key", onClick: () => setSheet({ kind: "connect", one }) }, { label: t("Disconnect"), icon: "trash", danger: true, onClick: () => forget(one) }].filter(Boolean)} />` : null;
    return html`<${Row} key=${one.id} thumb=${html`<${AiLogo} id=${one.id} icon=${{ program: "computer", local: "database", custom: "link" }[one.kind] || "key"} color=${one.ready ? "food" : "muted"} />`} title=${one.name} subtitle=${html`${(one.kind !== "key" || one.ready || one.env) && html`<span class="st-state">${one.status}</span>`}${!inUse && one.note && html`<span class="st-note">${one.note}</span>`}`} trailing=${html`<span class="line">${end}${more}</span>`} />`;
  };
  const part = (title, text, list, extra, above) => (list.length || above ? html`<section class="stack"><${Title} text=${text}>${title}<//>${above}<${List} label=${title}>${list.map(line)}<//>${extra}</section>` : null);
  const first = (list) => [...list].sort((a, b) => !!b.ready - !!a.ready);
  const programs = first(chat.filter((one) => one.kind === "program")), here = programs.filter((one) => one.installed ?? one.ready), away = programs.filter((one) => !here.includes(one));
  const free = first(chat.filter((one) => one.kind === "key" && one.free)), paid = first(chat.filter((one) => one.kind === "key" && !one.free));
  const shown = all ? paid.filter((one) => isNamed(one, search)) : paid.slice(0, 6);
  const freeOnes = part(t("Free with a key"), t("Free to start, with a daily limit."), free);
  const speakers = providers.filter((one) => one.speech);
  const speech = typeof status.speech === "string" ? status.speech : status.speech?.provider || "";
  return html`
    ${warning && html`<${Notice} icon="warning" kind="warn">${warning.provider.name}: ${warning.warning}<//>`}
    <${InUse} status=${status} provider=${current} reload=${load} />
    <div class="st-ai">
      ${extension ? html`<div class="stack-l">${freeOnes}</div>` : html`<div class="stack-l">
        ${part(t("Already on this computer"), t("Uses the plan you already pay for. No key needed."), here)}
        ${away.length > 0 && !others && html`<div><${Button} kind="plain" small onClick=${() => setOthers(true)}>${here.length ? t("Other programs ({n})", { n: away.length }) : t("Programs that work with your own plan ({n})", { n: away.length })}<//></div>`}
        ${others && part(t("Other programs"), t("Install one and sign in, and it shows up above."), away)}
        ${part(t("Runs on this computer"), t("Private and free. Needs a fast computer."), first(chat.filter((one) => one.kind === "local")))}
      </div>`}
      <div class="stack-l">
        ${!extension && freeOnes}
        ${part(t("With your own key"), t("You pay the service for what you use. A photo usually costs less than a cent."), shown, paid.length > 6 && html`<div><${Button} kind="plain" small onClick=${() => { setAll(!all); setSearch(""); }}>${all ? t("Show fewer") : t("Show all {n}", { n: paid.length })}<//></div>`, all && html`<${FindAi} value=${search} onChange=${setSearch} />`)}
        ${part(t("Your own server"), null, chat.filter((one) => one.kind === "custom"))}
      </div>
    </div>
    ${status.ready && html`<${Backups} status=${status} ready=${chat.filter((one) => one.ready)} reload=${load} />`}
    <${About} status=${status} reload=${load} />
    <${Title} text=${t("For the microphone in Add food and Coach.")}>${t("Speech")}<//>
    <${List} label=${t("Speech")}><${Row} icon="mic" title=${t("Turn speech into text with")} trailing=${html`<${Select} label=${t("Speech")} value=${speech} options=${[{ value: "", label: t("The best one connected") }, ...speakers.filter((one) => one.ready).map((one) => ({ value: one.id, label: one.name })), ...(extension ? [] : [{ value: WHISPER, label: t("Whisper on this computer") }])]} onChange=${async (id) => { if (await attempt(() => api.ai("use", { speech: id ? { provider: id } : null }), { done: t("Saved") })) load(); }} />`} />
      ${providers.filter(onlySpeech).map(line)}<//>
    ${!status.speech && html`<p class="muted small st-says">${t("Connect Groq or Google Gemini for free, and the microphone works.")}</p>`}
    ${sheet?.kind === "connect" && html`<${ConnectSheet} provider=${providers.find((one) => one.id === sheet.one.id) || sheet.one} onClose=${() => setSheet(null)} onDone=${done} />`}
    ${sheet?.kind === "install" && html`<${InstallSheet} provider=${sheet.one} onClose=${() => setSheet(null)} onDone=${load} />`}`;
}
