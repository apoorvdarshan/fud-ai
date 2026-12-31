import { readFileSync } from "node:fs";
import { runInNewContext } from "node:vm";
import { expect, it, vi } from "vitest";

const source = readFileSync(new URL("../visits.js", import.meta.url), "utf8");
const API = "https://visits.apoorvdarshan.com/v1/fud-ai";
const today = "2026-12-15";

// Runs visits.js on a stub page. fetch is a mock, so nothing reaches the live counter.
async function visit({ url = "https://www.fud-ai.app/", lang = "en", saved, storage = true, ok = true, reply = { visits: 1234 } } = {}) {
  const box = { hidden: true, textContent: "" };
  const year = { textContent: "2000" };
  const store = new Map(saved ? [["visit-day", saved]] : []);
  const blocked = () => { throw new Error("SecurityError"); };
  const fetch = vi.fn(async () => {
    if (reply instanceof Error) throw reply;
    return { ok, json: async () => reply };
  });
  const { protocol, hostname } = new URL(url);
  runInNewContext(source, {
    document: { documentElement: { lang }, getElementById: (id) => (id === "visits" ? box : null), querySelectorAll: (selector) => (selector === "[data-year]" ? [year] : []) },
    location: { protocol, hostname },
    localStorage: storage
      ? { getItem: (key) => store.get(key) ?? null, setItem: (key, value) => store.set(key, value) }
      : { getItem: blocked, setItem: blocked },
    fetch,
    Date: class extends Date { constructor() { super(`${today}T12:00:00Z`); } },
  });
  await new Promise((resolve) => setTimeout(resolve));
  const requests = fetch.mock.calls.map(([target, init]) => `${init.method} ${target}`);
  return { box, year, store, requests };
}

it("counts the first visit of the day, remembers the day and shows the total", async () => {
  for (const url of ["https://www.fud-ai.app/", "https://fud-ai.app/privacy"]) {
    const { box, store, requests } = await visit({ url });
    expect(requests).toEqual([`POST ${API}`]);
    expect(store.get("visit-day")).toBe(today);
    expect(box.textContent).toBe("1,234 visitors");
    expect(box.hidden).toBe(false);
  }
});

it("only reads the count after today's visit or when storage is blocked, and counts again the next day", async () => {
  for (const options of [{ saved: today }, { storage: false }]) {
    const { box, requests } = await visit(options);
    expect(requests).toEqual([`GET ${API}`]);
    expect(box.textContent).toBe("1,234 visitors");
  }
  expect((await visit({ saved: "2026-12-14" })).requests).toEqual([`POST ${API}`]);
});

it("uses the singular and the page's language", async () => {
  expect((await visit({ reply: { visits: 1 } })).box).toMatchObject({ lang: "en-US", textContent: "1 visitor" });
  expect((await visit({ lang: "pt-BR" })).box).toMatchObject({ lang: "pt-BR", textContent: "1.234 visitantes" });
  expect((await visit({ lang: "pt-BR", reply: { visits: 1 } })).box.textContent).toBe("1 visitante");
});

it("shows nothing, and doesn't remember the visit, when no count arrives", async () => {
  const failures = [
    { ok: false, reply: { error: "unknown site" } },
    { reply: new TypeError("Failed to fetch") },
    { reply: { visits: 0 } },
    { reply: { visits: "12" } },
    { reply: { visits: 1.5 } },
    { reply: JSON.parse('{"visits": 1e400}') },
    { reply: {} },
    { reply: null },
  ];
  for (const options of failures) {
    const { box, store } = await visit(options);
    expect(box).toEqual({ hidden: true, textContent: "" });
    expect(store.has("visit-day")).toBe(false);
  }
});

it("never contacts the counter outside the live site", async () => {
  const elsewhere = ["http://localhost:8000/", "https://localhost:8443/", "https://127.0.0.1/", "https://[::1]/",
    "http://www.fud-ai.app/", "https://fud-ai.example.workers.dev/", "https://fork.example.com/"];
  for (const url of elsewhere) {
    const { box, requests } = await visit({ url });
    expect(requests).toEqual([]);
    expect(box.hidden).toBe(true);
  }
});

it("sits in the shared footer", () => {
  const footer = readFileSync(new URL("../index.html", import.meta.url), "utf8").match(/<footer class="shell site-footer"[\s\S]+?<\/footer>/)?.[0];
  expect(footer).toContain('<span id="visits" hidden></span></div>');
  expect(footer).toMatch(/<script src="\/visits\.js\?v=\d+" defer><\/script>/);
});

it("keeps the footer's copyright year current, even where visits aren't counted", async () => {
  for (const url of ["https://www.fud-ai.app/", "http://localhost:8787/"]) {
    const { year } = await visit({ url });
    expect(year.textContent).toBe("2026");
  }
});
