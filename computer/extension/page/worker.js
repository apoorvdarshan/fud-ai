// The diary and the AI, once for all open tabs and the side panel. It answers what `crates/web`
// answers on a computer; `api.js` in the page sends the requests here.
import "/net.js";
import init, { keepModelsFresh, Saved } from "/engine/fud_extension.js";
import { readAll, readPhoto, removeOldPhotos, save } from "/storage.js";

const MINUTE = 60_000;
const ports = new Set();
const tell = message => { for (const port of ports) port.postMessage(message); };

let engine = null;
async function open() {
  const kept = await readAll(), saved = new Saved();
  for (const [name, data] of kept.files) saved.file(name, data);
  for (const row of kept.rows) saved.row(...row);
  for (const data of kept.undo) saved.undo(data);
  engine = saved.open();
}

/** The saves so far, and reading everything again after one that failed. It never fails itself. */
let saving = Promise.resolve();
const notSaved = () => new Error("The diary was read again");
/** Resolves when the browser has everything that changed so far. When it can't, the diary goes back to what was saved. */
async function keep() {
  const mine = engine, list = mine.takeSaves(), hasNews = mine.hasNews();
  if (list.length) {
    // What was changed in a diary that is gone by now isn't in the new one either.
    const work = saving.then(() => { if (mine !== engine) throw notSaved(); return save(list); });
    saving = work.catch(() => (mine === engine ? open().then(() => tell({ change: true }), broken) : null));
    await work;
  } else await saving;
  if (hasNews) tell({ change: true });
}

/** Gone wrong inside: what is in memory can't be trusted any more. The pages start a new worker, which reads what was saved. */
function broken(error) { console.error(error); tell({ gone: true }); self.close(); }
const isBroken = error => error instanceof WebAssembly.RuntimeError;
self.addEventListener("error", event => { if (isBroken(event.error)) broken(event.error); });
self.addEventListener("unhandledrejection", event => { if (isBroken(event.reason)) broken(event.reason); });

// An old worker may still be saving while a page loads again. Only one has the diary at a time.
const alone = new Promise(done => { navigator.locks.request("diary", () => { done(); return new Promise(() => {}); }); });
const ready = (async () => {
  await Promise.all([alone, init()]);
  await open();
  await keep();
  keepModelsFresh();
  setInterval(() => { engine.tick(); keep().catch(() => {}); }, MINUTE);
  setTimeout(() => removeOldPhotos(engine.photosInUse()).catch(() => {}), MINUTE);
})();
ready.catch(() => {});

async function backup(body) {
  const lent = [];
  try {
    for (const id of engine.photosInUse()) { const data = await readPhoto(id); if (data) { engine.lendPhoto(id, data); lent.push(id); } }
    return await engine.ask("act", body);
  } finally { for (const id of lent) engine.giveBackPhoto(id); }
}

let last = 0;
const isLong = path => path === "food" || path === "coach";
async function answer(message, port, running) {
  const { id, path, body } = message;
  if (isLong(path)) {
    const number = ++last;
    running.set(id, number);
    try { return await engine.stream(number, path, body, line => port.postMessage({ id, line })); } finally { running.delete(id); }
  }
  if (path === "addresses") return JSON.stringify(engine.addresses(message.provider ?? undefined, message.address ?? undefined));
  if (path === "photo") return engine.addPhoto(new Uint8Array(body));
  if (path === "transcribe") return engine.transcribe(new Uint8Array(body), message.type, message.language ?? undefined);
  if (path === "act" && JSON.parse(body).name === "backup") return backup(body);
  return engine.ask(path, body);
}

const problem = (path, code, message) => JSON.stringify(isLong(path) ? { type: "error", code, message } : { ok: false, error: code, message });
async function handle(message, port, running) {
  const { id, path } = message;
  let text;
  try {
    await ready;
    await saving;
    const mine = engine;
    text = await answer(message, port, running);
    // Said to be done only when it is saved.
    try { await keep(); if (mine !== engine) throw notSaved(); } catch (error) {
      text = problem(path, "not_saved", error?.name === "QuotaExceededError" ? "There is no space left on this computer, so that wasn't saved." : "The browser couldn't save that. Try again.");
    }
  } catch (error) {
    text = problem(path, "failed", "Your diary didn't open. Close all Fud AI tabs, then open one again.");
    if (isBroken(error)) broken(error); else console.error(error);
  }
  port.postMessage({ id, text });
}

self.addEventListener("connect", ({ ports: [port] }) => {
  const running = new Map();
  const stop = id => { if (running.has(id)) engine.stop(running.get(id)); };
  ports.add(port);
  port.addEventListener("message", ({ data }) => { if (data.stop) stop(data.stop); else handle(data, port, running); });
  port.addEventListener("close", () => { ports.delete(port); [...running.keys()].forEach(stop); });
  port.start();
});
