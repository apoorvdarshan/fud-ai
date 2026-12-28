// Coach: conversations with the person's own AI about their diary. Changes wait for a Confirm.
import { html, useEffect, useLayoutEffect, useRef, useState, useView, useAppState, useWide, api, attempt, desktop, extension, t, format, openSheet, navigate, listOf } from "/lib.js";
import { Button, Empty, Icon, IconButton, IconTile, Menu, Notice, Sheet, Spinner, confirm, toast } from "/ui.js";
import { Markdown } from "/pages/coach/markdown.js";
import { decide, open, retry, send, startNew, stop, textOf, useChat } from "/pages/coach/chat.js";
import { AwayNote } from "/pages/progress/parts.js";

function questions(goal, workouts) {
  const all = {
    lose: [t("What's my expected weight in 30 days?"), t("Am I eating too much?"), t("What should I eat for dinner?"), t("How do I lose weight faster safely?")],
    gain: [t("What's my expected weight in 30 days?"), t("Am I eating enough?"), t("High-protein foods I can add?"), t("How do I gain weight healthily?")],
    maintain: [t("Am I holding my weight?"), t("What's my average intake?"), t("How's my trend?"), t("Macro suggestions?")],
  }[goal] || [t("How was my week?"), t("What should I eat for dinner?"), t("What's my average intake?"), t("How's my trend?")];
  return workouts ? [all[0], t("Analyze my last 4 weeks of training"), ...all.slice(1, 3)] : all;
}

const ICONS = [[/food|meal|nutri|calorie/, "fork", "food"], [/water/, "water", "water"], [/fast/, "fast", "fast"], [/workout|cardio|exercise|training/, "workouts", "burn"], [/weight|body|measure|profile/, "weight", "body"]];
const iconOf = (name = "") => ICONS.find(([pattern]) => pattern.test(name))?.slice(1) || ["settings", "accent"];

function Proposal({ proposal }) {
  const { state, name = "", args = {}, summary, problem } = proposal;
  const [icon, color] = iconOf(name);
  const removes = /^delete|erase/.test(name);
  const foods = (Array.isArray(args.foods) ? args.foods : []).filter((food) => food?.name);
  const waiting = ["open", "failed", "running"].includes(state);
  return html`<div class="ch-proposal" role="group" aria-label=${t("Suggested change")}>
    <div class="line"><${IconTile} icon=${icon} color=${color} size=${40} /><b class="grow">${summary || t("Change your diary")}</b></div>
    ${foods.length > 0 && html`<ul class="ch-foods">${foods.map((food, i) => html`<li key=${i}><span>${food.name}</span><span class="num muted">${format.kcal(food.calories)}</span></li>`)}</ul>`}
    ${problem && html`<p class="ch-problem" role="alert">${problem}</p>`}
    ${waiting ? html`<div class="ch-choose"><${Button} small kind=${removes ? "danger" : "primary"} busy=${state === "running"} onClick=${() => decide(proposal, true)}>${state === "failed" ? t("Try again") : removes ? t("Delete") : t("Confirm")}<//>
      <${Button} small kind="soft" disabled=${state === "running"} onClick=${() => decide(proposal, false)}>${t("Not now")}<//></div>`
      : html`<p class=${`ch-outcome ${state}`} role="status"><${Icon} name=${state === "done" ? "check-circle" : "close"} size=${17} />${state === "done" ? t("Done") : t("Not now")}</p>`}
  </div>`;
}

async function copy(text) {
  try { await navigator.clipboard.writeText(text); toast(t("Copied")); } catch { toast(desktop ? t("Copying didn't work.") : t("Your browser didn't allow copying."), { bad: true }); }
}

function Message({ message, live, doing }) {
  const text = textOf(message);
  if (message.role === "user") return html`<div class="ch-row me"><div class="ch-mine">
    ${message.photos?.length > 0 && html`<div class="ch-photos">${message.photos.map((photo, i) => html`<img key=${i} src=${photo.url || `/api/photo/${photo.id}`} alt=${t("Your photo")} />`)}</div>`}
    ${text && html`<div class="ch-bubble mine">${text}</div>`}</div></div>`;
  return html`<div class="ch-row"><${IconTile} icon="ai" size=${32} /><div class="ch-answer">
    ${!live && message.looked?.length > 0 && html`<p class="muted small ch-looked">${message.looked.join(" · ")}</p>`}
    ${text && html`<div class="ch-bubble"><${Markdown} text=${text} /></div>`}
    ${live && (doing || !text) && html`<p class="ch-doing" role="status"><${Spinner} size=${15} />${doing || t("Thinking")}</p>`}
    ${message.proposals?.map((proposal) => html`<${Proposal} key=${proposal.id} proposal=${proposal} />`)}
    ${message.stopped && html`<p class="muted small">${t("Stopped")}</p>`}
    ${text && !live && html`<div class="ch-tools"><${IconButton} icon="copy" size=${16} label=${t("Copy answer")} onClick=${() => copy(text)} /></div>`}
  </div></div>`;
}

const LARGEST = 1600;
/** A smaller JPEG, which also leaves out the place the photo was taken. */
async function prepare(file) {
  const picture = await createImageBitmap(file, { imageOrientation: "from-image" });
  const scale = Math.min(1, LARGEST / Math.max(picture.width, picture.height));
  const canvas = Object.assign(document.createElement("canvas"), { width: Math.round(picture.width * scale), height: Math.round(picture.height * scale) });
  canvas.getContext("2d").drawImage(picture, 0, 0, canvas.width, canvas.height);
  picture.close();
  const url = canvas.toDataURL("image/jpeg", 0.85);
  return { url, data: url.slice(url.indexOf(",") + 1), type: "image/jpeg" };
}

function Composer({ busy, sees, prompts, draft, setDraft }) {
  const [photos, setPhotos] = useState([]);
  const input = useRef(), files = useRef();
  useLayoutEffect(() => { const box = input.current; box.style.height = "auto"; box.style.height = `${Math.min(180, box.scrollHeight)}px`; }, [draft]);
  const add = async (list) => {
    const pictures = [...list].filter((file) => file.type.startsWith("image/")).slice(0, 4 - photos.length);
    const ready = await Promise.all(pictures.map((file) => prepare(file).catch(() => null)));
    if (ready.includes(null)) toast(t("That photo can't be read. Use a JPEG, PNG or WebP."), { bad: true });
    setPhotos((now) => [...now, ...ready.filter(Boolean)].slice(0, 4));
  };
  const go = async (text = draft.trim()) => {
    if (busy || (!text && !photos.length)) return;
    setDraft(""); setPhotos([]);
    // Saved with the conversation where the diary can keep photos; the question goes out either way.
    const saved = await Promise.all(photos.map(async (photo) => {
      const blob = new Blob([Uint8Array.from(atob(photo.data), (letter) => letter.charCodeAt(0))], { type: photo.type });
      return { ...photo, id: (await api.addPhoto(blob).catch(() => null))?.id };
    }));
    send(text, saved);
  };
  return html`<div class="ch-composer">
    ${prompts.length > 0 && html`<div class="ch-prompts" role="group" aria-label=${t("Suggested questions")}>${prompts.map((prompt) => html`<button type="button" class="chip" key=${prompt} disabled=${busy} onClick=${() => go(prompt)}>${prompt}</button>`)}</div>`}
    ${photos.length > 0 && html`<div class="ch-adding">${photos.map((photo, i) => html`<span key=${i}><img src=${photo.url} alt=${t("Photo {n}", { n: i + 1 })} /><${IconButton} icon="close" size=${13} label=${t("Remove photo {n}", { n: i + 1 })} onClick=${() => setPhotos(photos.filter((_, at) => at !== i))} /></span>`)}</div>`}
    <form class="ch-box" onSubmit=${(event) => { event.preventDefault(); go(); }}>
      ${sees && html`<${IconButton} icon="camera" label=${t("Add a photo")} kind="accent" disabled=${photos.length >= 4} onClick=${() => files.current.click()} />
        <input type="file" accept="image/*" multiple hidden ref=${files} onChange=${(event) => { add(event.currentTarget.files); event.currentTarget.value = ""; }} />`}
      <textarea ref=${input} rows="1" value=${draft} aria-label=${t("Ask Coach")} placeholder=${t("Ask Coach")}
        onInput=${(event) => setDraft(event.currentTarget.value)}
        onPaste=${(event) => { const pasted = [...event.clipboardData.files]; if (sees && pasted.length) { event.preventDefault(); add(pasted); } }}
        onKeyDown=${(event) => { if (event.key === "Enter" && !event.shiftKey && !event.isComposing) { event.preventDefault(); go(); } }}></textarea>
      ${busy ? html`<${IconButton} icon="stop" kind="solid" label=${t("Stop")} onClick=${stop} />` : html`<${IconButton} icon="send" kind="solid" type="submit" label=${t("Send")} disabled=${!draft.trim() && !photos.length} onClick=${(event) => { event.preventDefault(); go(); }} />`}
    </form>
  </div>`;
}

function Threads({ threads, current, onPick, onNew }) {
  const remove = async (thread) => {
    if (!await confirm({ title: t("Delete this conversation?"), text: t("“{title}” is removed from this computer. Your diary stays as it is.", { title: thread.title }), danger: true })) return;
    if (await attempt(() => api.act("coach_delete", { thread: thread.id }), { done: t("Deleted") }) && thread.id === current) startNew();
  };
  return html`<nav class="ch-threads" aria-label=${t("Conversations")}>
    <${Button} kind="soft" icon="plus" wide onClick=${onNew}>${t("New conversation")}<//>
    ${threads.length === 0 && html`<p class="muted small ch-none">${t("Your conversations are kept here, on this computer.")}</p>`}
    <ul>${threads.map((thread) => html`<li key=${thread.id} class=${thread.id === current ? "on" : ""}>
      <button type="button" aria-current=${thread.id === current ? "true" : undefined} onClick=${() => onPick(thread)}><b>${thread.title || t("Conversation")}</b><span>${format.date(thread.at, "relative")}</span></button>
      <${Menu} label=${t("More for {title}", { title: thread.title })} items=${[{ label: t("Delete"), icon: "trash", danger: true, onClick: () => remove(thread) }]} /></li>`)}</ul>
  </nav>`;
}

const stamp = (at) => (typeof at === "number" ? new Date(at).toISOString() : at);

export default function CoachPage() {
  const state = useAppState();
  const chat = useChat();
  const wide = useWide(1100);
  const list = useView("coach", {}, { keep: true });
  const goals = useView("goals", {}, { keep: true });
  const [status, setStatus] = useState(null);
  const [draft, setDraft] = useState("");
  // "default" is a program's own model; its name says more.
  const model = status?.model || state.ai?.model, provider = status?.provider || state.ai?.provider || "";
  const modelName = (status || state.ai)?.modelName || (model && model !== "default" && model) || status?.name || provider.split("-").map((word) => word.charAt(0).toUpperCase() + word.slice(1)).join(" ");
  const [history, setHistory] = useState(false);
  const follow = useRef(true);
  const ready = !!state.ai?.ready;
  useEffect(() => { let on = true; api.ai("status").then((answer) => on && setStatus(answer), () => {}); return () => { on = false; }; }, [state.ai?.provider, state.ai?.model, ready]);
  // Stays at the newest words unless the person scrolled up to read.
  useEffect(() => {
    const look = () => { follow.current = innerHeight + scrollY > document.documentElement.scrollHeight - 160; };
    addEventListener("scroll", look, { passive: true });
    return () => removeEventListener("scroll", look);
  }, []);
  const last = chat.messages[chat.messages.length - 1];
  useEffect(() => { follow.current = true; }, [chat.id, chat.busy]);
  useLayoutEffect(() => { if (chat.messages.length && follow.current) scrollTo({ top: document.documentElement.scrollHeight }); }, [last, chat.doing, chat.error]);
  const threads = listOf(list.data, "threads").map((thread) => ({ ...thread, at: stamp(thread.at) })).sort((a, b) => String(b.at).localeCompare(String(a.at)));
  const pick = async (thread) => {
    setHistory(false);
    if (thread.id === chat.id) return;
    const answer = await attempt(() => api.view("coach", { thread: thread.id }));
    if (answer) open(thread.id, answer.messages || []);
  };
  const fresh = () => { setHistory(false); startNew(); };
  const person = goals.data?.profile || {};
  const prompts = questions(person.goal, state.features?.workouts);
  const started = chat.messages.length > 0;
  const panel = html`<${Threads} threads=${threads} current=${chat.id} onPick=${pick} onNew=${fresh} />`;
  return html`<div class="page wide ch">
    <header class="page-head"><h1 tabindex="-1">${t("Coach")}</h1><div class="page-actions">
      ${ready && html`<button type="button" class="ch-model pressable" onClick=${() => navigate("/settings/ai")} aria-label=${t("AI: {name}. Change it in Settings.", { name: modelName })}><${Icon} name="ai" size=${15} />${modelName}</button>`}
      ${!wide && html`<${IconButton} icon="clock" kind="round" label=${t("Conversations")} onClick=${() => setHistory(true)} />${started && html`<${IconButton} icon="plus" kind="round" label=${t("New conversation")} onClick=${fresh} />`}`}
    </div></header>
    <div class="ch-cols">
      ${wide && html`<aside class="ch-side">${panel}</aside>`}
      <div class="ch-main">
        <${AwayNote} />
        ${!started && !ready && html`<div class="ch-start"><${Empty} icon="ai" title=${t("Connect an AI to talk to Coach")}
          text=${extension ? t("Coach uses your own AI, with a key from its website. There are free options too.") : t("Coach uses your own AI. If Claude Code, Codex or another AI program is on this computer, it can use that. There are free options too.")}
          action=${html`<div class="line wrap ch-center"><${Button} onClick=${() => openSheet("connect-ai")}>${t("Connect an AI")}<//><${Button} kind="soft" onClick=${() => navigate("/settings/ai")}>${t("See all options")}<//></div>`} /></div>`}
        ${!started && ready && html`<div class="ch-start"><${Empty} icon="ai" title=${t("Ask about your food, weight and training")}
          text=${t("Coach can look things up in your diary. When it wants to change something, it asks you first.")} />
          <div class="ch-first card list">${prompts.map((prompt) => html`<button type="button" class="row pressable" key=${prompt} onClick=${() => send(prompt)}><span class="row-text row-title">${prompt}</span><${Icon} name="arrow-right" size=${16} class="row-arrow" /></button>`)}</div></div>`}
        ${started && html`<div class="ch-log" role="log" aria-label=${t("Conversation")} aria-busy=${chat.busy ? "true" : undefined}>
          ${chat.messages.map((message, i) => html`<${Message} key=${i} message=${message} live=${chat.busy && i === chat.messages.length - 1} doing=${chat.doing} />`)}
          ${chat.error && html`<${Notice} kind="bad" action=${html`<${Button} small kind="soft" onClick=${retry}>${t("Try again")}<//>`}>${chat.error}<//>`}
          ${chat.unsaved && html`<p class="muted small">${t("This conversation couldn't be saved. It is gone when you close the page.")}</p>`}
        </div>`}
        ${(ready || started) && html`<div class="ch-dock"><${Composer} busy=${chat.busy} sees=${!!status?.vision} prompts=${started && !chat.busy ? prompts : []} draft=${draft} setDraft=${setDraft} />
          <p class="ch-note">${t("Coach can be wrong. It isn't medical advice.")}</p></div>`}
      </div>
    </div>
    ${history && !wide && html`<${Sheet} title=${t("Conversations")} onClose=${() => setHistory(false)}>${panel}<//>`}
  </div>`;
}
