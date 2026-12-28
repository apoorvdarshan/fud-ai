// The only way the diary reaches the internet: `crates/ai/src/browser/net.rs` calls it for the AI
// services, the list of AI models, and Open Food Facts for a barcode. No cookies are sent, and no
// redirect is followed, so a key can't end up elsewhere.
const named = (name, message) => new DOMException(message, name);

/** `ready()` gives { status, headers }, then every `read()` a piece of the answer, and null at the end. */
globalThis.fudFetch = (method, url, headers, body, milliseconds) => {
  const control = new AbortController();
  const timer = setTimeout(() => control.abort(named("TimeoutError", "It took too long")), milliseconds);
  const stop = () => { clearTimeout(timer); control.abort(); };
  const asked = fetch(url, { method, headers, body: body ?? undefined, signal: control.signal, redirect: "manual", credentials: "omit", cache: "no-store", referrerPolicy: "no-referrer" });
  asked.catch(() => clearTimeout(timer));
  let reader = null;
  return {
    stop,
    async ready() {
      let answer;
      try { answer = await asked; } catch (error) { throw error.name === "TypeError" && navigator.onLine === false ? named("OfflineError", "Not connected") : error; }
      if (answer.type === "opaqueredirect") { stop(); throw named("RedirectError", "Sent somewhere else"); }
      reader = answer.body?.getReader() || null;
      return { status: answer.status, headers: [...answer.headers] };
    },
    async read() {
      const part = reader ? await reader.read() : { done: true };
      if (part.done) { clearTimeout(timer); return null; }
      return part.value;
    },
  };
};
