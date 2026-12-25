// The open conversation. It lives outside the page, so an answer keeps coming in while the person looks elsewhere.
import { api, t, useEffect, useReducer } from "/lib.js";

const users = new Set();
const empty = () => ({ id: null, messages: [], busy: false, doing: null, error: null, unsaved: false });
let chat = empty();
let turn = 0, stopper = null;
let serial = 0;
const newId = () => (crypto.randomUUID ? crypto.randomUUID() : `c${Date.now()}${++serial}`);

const change = (next) => { chat = { ...chat, ...next }; for (const user of users) user(); };
const changeLast = (edit) => change({ messages: chat.messages.map((message, i) => (i === chat.messages.length - 1 ? edit(message) : message)) });

export function useChat() {
  const [, redraw] = useReducer((n) => n + 1, 0);
  useEffect(() => { users.add(redraw); return () => users.delete(redraw); }, []);
  return chat;
}

export const textOf = (message) => (typeof message.content === "string" ? message.content : message.text || "");
/** What is kept: no photo data, only the ids of saved photos. */
const kept = (messages) => messages.filter((message) => textOf(message) || message.proposals?.length || message.photos?.length)
  .map(({ role, content, at, photos, proposals, stopped }) => ({
    role, content, at, ...(photos?.length ? { photos: photos.filter((photo) => photo.id).map(({ id }) => ({ id })) } : {}),
    ...(proposals?.length ? { proposals } : {}), ...(stopped ? { stopped } : {}),
  }));

async function save() {
  const messages = kept(chat.messages);
  if (!chat.id || !messages.length) return;
  const id = chat.id;
  const first = textOf(messages.find((message) => message.role === "user") || {}) || t("Photo");
  const title = first.length > 60 ? `${first.slice(0, 57).trimEnd()}…` : first;
  try {
    await api.act("coach_save", { thread: { id, title, at: new Date().toISOString() }, messages });
    if (chat.id === id) change({ unsaved: false });
  } catch { if (chat.id === id) change({ unsaved: true }); }
}

export function stop() { stopper?.abort(); }
export function startNew() { stop(); turn += 1; chat = empty(); change({}); }
export function open(id, messages) { stop(); turn += 1; chat = { ...empty(), id, messages: (messages || []).map((message) => ({ ...message, content: textOf(message) })) }; change({}); }

/** Only the words, and what became of each suggested change, go back to the AI. Photos go once, with their message. */
const forAi = (messages) => kept(messages).map(({ role, content, proposals }, i, all) => {
  const outcomes = (proposals || []).map((one) => `[${one.state === "done" ? "The person confirmed and it was saved" : one.state === "declined" ? "The person said not now" : "Not confirmed yet"}: ${one.summary}]`);
  const message = { role, content: [content, ...outcomes].filter(Boolean).join("\n") };
  if (i === all.length - 1) {
    const photos = (messages[messages.length - 1].photos || []).filter((photo) => photo.data).map(({ data, type }) => ({ data, type }));
    if (photos.length) message.photos = photos;
  }
  return message;
});

async function answer() {
  const mine = ++turn;
  const live = () => mine === turn;
  stopper = new AbortController();
  const { signal } = stopper;
  const sent = forAi(chat.messages);
  change({ busy: true, doing: null, error: null, messages: [...chat.messages, { role: "assistant", content: "", at: new Date().toISOString(), looked: [] }] });
  try {
    const result = await api.stream("coach", { messages: sent }, (event) => {
      if (!live()) return;
      if (event.type === "text") { changeLast((message) => ({ ...message, content: message.content + event.delta })); if (chat.doing) change({ doing: null }); }
      if (event.type === "progress") change({ doing: event.text });
      if (event.type === "tool") { change({ doing: event.label }); changeLast((message) => ({ ...message, looked: [...new Set([...(message.looked || []), event.label])] })); }
      if (event.type === "proposal") changeLast((message) => ({ ...message, proposals: [...(message.proposals || []), { id: newId(), name: event.name, args: event.args, summary: event.summary, state: "open" }] }));
    }, signal);
    if (!live()) return;
    const last = chat.messages[chat.messages.length - 1];
    if (!last.content && (result?.text || result?.message)) changeLast((message) => ({ ...message, content: result.text || result.message }));
    else if (!last.content && !last.proposals?.length) change({ error: t("The AI gave an empty answer. Try again.") });
  } catch (error) {
    if (!live()) return;
    if (error.name === "AbortError") changeLast((message) => ({ ...message, stopped: true }));
    else change({ error: error.message });
  }
  // An answer that never started leaves no empty bubble.
  const last = chat.messages[chat.messages.length - 1];
  change({ busy: false, doing: null, messages: last.content || last.proposals?.length ? chat.messages : chat.messages.slice(0, -1) });
  save();
}

/** `photos` are `{ id?, url, data, type }`. */
export function send(text, photos = []) {
  if (chat.busy) return;
  change({ id: chat.id || newId(), messages: [...chat.messages, { role: "user", content: text, at: new Date().toISOString(), photos }] });
  answer();
}
/** Asks the last question again. */
export function retry() {
  if (chat.busy) return;
  const at = chat.messages.map((message) => message.role).lastIndexOf("user");
  if (at < 0) return;
  change({ messages: chat.messages.slice(0, at + 1) });
  answer();
}

const setProposal = (id, next) => change({ messages: chat.messages.map((message) => (message.proposals?.some((one) => one.id === id) ? { ...message, proposals: message.proposals.map((one) => (one.id === id ? { ...one, ...next } : one)) } : message)) });

export async function decide(proposal, yes) {
  const now = chat.messages.flatMap((message) => message.proposals || []).find((one) => one.id === proposal.id);
  // Two quick clicks must not log a meal twice.
  if (!now || !["open", "failed"].includes(now.state)) return;
  if (!yes) { setProposal(proposal.id, { state: "declined", problem: null }); save(); return; }
  setProposal(proposal.id, { state: "running", problem: null });
  try {
    await api.call(now.name, now.args || {});
    setProposal(proposal.id, { state: "done" });
  } catch (error) {
    setProposal(proposal.id, { state: "failed", problem: error.message });
  }
  save();
}
