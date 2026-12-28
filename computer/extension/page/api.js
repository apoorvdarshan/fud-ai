// What `lib.js` uses in the extension instead of a server on this computer: the requests go to
// `worker.js`, and the browser is asked before an AI service is reached for the first time.
window.fudExtension = (() => {
  const waiting = new Map(), events = new EventTarget();
  let port = null, last = 0;

  /** The worker is gone; the next request starts a new one. */
  const lose = () => {
    port = null;
    for (const one of [...waiting.values()]) one.lost(new TypeError("The diary stopped"));
    waiting.clear();
    // Not at once, so a diary that can't open isn't tried over and over.
    setTimeout(() => events.dispatchEvent(new Event("change")), 3000);
  };
  function connect() {
    const worker = new SharedWorker("/worker.js", { type: "module", name: "Fud AI" });
    port = worker.port;
    worker.onerror = lose;
    port.onmessage = ({ data }) => {
      if (data.gone) lose();
      else if (data.change) events.dispatchEvent(new Event("change"));
      else if ("line" in data) waiting.get(data.id)?.line(data.line);
      else { const one = waiting.get(data.id); waiting.delete(data.id); one?.done(data.text); }
    };
    return port;
  }

  function ask(message, { signal, onLine } = {}) {
    return new Promise((done, failed) => {
      if (signal?.aborted) { failed(signal.reason); return; }
      const id = ++last, to = port || connect();
      waiting.set(id, { done, lost: failed, line: onLine });
      signal?.addEventListener("abort", () => { if (waiting.delete(id)) { to.postMessage({ stop: id }); failed(signal.reason); } });
      to.postMessage({ ...message, id }, message.body instanceof ArrayBuffer ? [message.body] : []);
    });
  }

  // MARK: What the browser allows

  const addressesOf = async (provider, address) => JSON.parse(await ask({ path: "addresses", provider, address }));
  const pattern = address => `${address}/*`;
  /** Null when Fud AI may reach all of them, else what to tell the person. The browser asks in a window of its own. */
  async function allow(addresses) {
    const missing = [];
    for (const address of new Set(addresses)) if (!await chrome.permissions.contains({ origins: [pattern(address)] })) missing.push(address);
    if (!missing.length || await chrome.permissions.request({ origins: missing.map(pattern) }).catch(() => false)) return null;
    const names = missing.map(address => new URL(address).host).join(", ");
    return { ok: false, error: "not_allowed", message: `Fud AI may not reach ${names} yet. Try again and choose Allow when the browser asks.` };
  }
  /** What is no longer needed is given back. */
  async function giveBack(before) {
    const still = new Set(await addressesOf());
    const origins = before.filter(address => !still.has(address)).map(pattern);
    if (origins.length) await chrome.permissions.remove({ origins }).catch(() => {});
  }

  // MARK: The same addresses as on a computer

  const json = text => new Response(text, { headers: { "Content-Type": "application/json" } });
  const lines = (path, body, signal) => {
    const coder = new TextEncoder();
    return new Response(new ReadableStream({
      async start(to) {
        try {
          const end = await ask({ path, body }, { signal, onLine: line => to.enqueue(coder.encode(line)) });
          to.enqueue(coder.encode(end)); to.close();
        } catch (error) { to.error(error); }
      },
    }));
  };
  async function ai({ method, args = {} }, body, signal) {
    const isChange = method === "connect" || method === "disconnect";
    const before = isChange ? await addressesOf(args.provider) : [];
    const needed = method === "connect" ? await addressesOf(args.provider, args.baseUrl) : ["refineFood", "estimateWorkout"].includes(method) ? await addressesOf() : [];
    const refused = await allow(needed);
    if (refused) return Response.json(refused);
    const text = await ask({ path: "ai", body }, { signal });
    if (isChange) await giveBack([...before, ...needed]);
    return json(text);
  }
  async function request(path, { body, signal } = {}) {
    const { pathname, searchParams } = new URL(path, location.origin), name = pathname.slice("/api/".length);
    if (name === "photo") return json(await ask({ path: name, body: await body.arrayBuffer() }, { signal }));
    if (name === "ai") return ai(JSON.parse(body), body, signal);
    if (!name.startsWith("ai/")) return json(await ask({ path: name, body }, { signal }));
    const refused = await allow(await addressesOf());
    if (refused) return Response.json(refused, { status: 403 });
    if (name !== "ai/transcribe") return lines(name.slice("ai/".length), body, signal);
    return json(await ask({ path: "transcribe", type: body.type, language: searchParams.get("language"), body: await body.arrayBuffer() }, { signal }));
  }

  /** Tells about changes in another tab, like the server's `/api/events`. */
  class Events extends EventTarget {
    readyState = 1;
    constructor() { super(); events.addEventListener("change", () => this.dispatchEvent(new Event("change"))); }
  }
  return { fetch: request, EventSource: Events };
})();
