// The rules of the diary inside the extension: what is kept, what comes back, and where a key goes.
//   ./build.py && node --test test/        needs nothing but Node
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import { beforeEach, test } from "node:test";
import { pathToFileURL } from "node:url";

const here = import.meta.dirname;
const folder = path.resolve(here, "../../target/extension/unpacked/engine");
const { initSync, Saved } = await import(pathToFileURL(path.join(folder, "fud_extension.js")));
initSync({ module: fs.readFileSync(path.join(folder, "fud_extension_bg.wasm")) });

/** What `storage.js` keeps, without a browser. */
let kept;
const empty = () => ({ rows: new Map(), undo: new Map(), files: new Map(), photos: new Map() });
beforeEach(() => { kept = empty(); globalThis.fudFetch = () => { throw new Error("Nothing should be asked"); }; });
function open() {
  const saved = new Saved();
  for (const [name, data] of kept.files) saved.file(name, data);
  for (const [key, data] of kept.rows) saved.row(...JSON.parse(key), data);
  for (const data of kept.undo.values()) saved.undo(data);
  return saved.open();
}
function keep(engine) {
  const list = engine.takeSaves(), put = (map, key, data) => (data === null ? map.delete(key) : map.set(key, data));
  for (const [what, ...rest] of list) {
    if (what === "row") put(kept.rows, JSON.stringify(rest.slice(0, 2)), rest[2]);
    else if (what === "no-photos") kept.photos.clear();
    else put({ undo: kept.undo, file: kept.files, photo: kept.photos }[what], ...rest);
  }
  return list.length;
}
async function ask(engine, where, body) { const answer = JSON.parse(await engine.ask(where, JSON.stringify(body))); keep(engine); return answer; }
const days = { from: "2026-08-04", to: "2026-08-08" };
/** The names in an export. An empty diary has nothing to export. */
const names = async engine => { const { text } = await ask(engine, "act", { name: "export", args: { format: "json", ...days } }); return text?.match(/"name": ?"[^"]+"/g) || []; };
const { exports: files } = JSON.parse(fs.readFileSync(path.resolve(here, "../../../shared/diary-files/examples.json")));
const fromPhone = one => (typeof files[one] === "string" ? files[one] : JSON.stringify(files[one]));

/** A pretend service: gives `status` and `answer`, and notes what it was asked. */
function pretend(status, answer) {
  const asked = [];
  globalThis.fudFetch = (method, url, headers, body) => {
    asked.push({ method, url, headers: Object.fromEntries(headers), body: body ? new TextDecoder().decode(body) : "" });
    const parts = [new TextEncoder().encode(JSON.stringify(answer))];
    return { ready: async () => ({ status, headers: [["content-type", "application/json"]] }), read: async () => parts.shift() ?? null, stop() {} };
  };
  return asked;
}

test("a file of either phone app comes in, is kept, and can be undone after a new start", async () => {
  for (const phone of ["ios", "android"]) {
    kept = empty();
    const answer = await ask(open(), "act", { name: "import", args: { text: fromPhone(phone) } });
    assert.equal(answer.ok, true, JSON.stringify(answer));
    const again = open();
    assert.ok((await names(again)).some(name => name.includes("Rice bowl")));
    assert.equal((await ask(again, "act", { name: "undo" })).ok, true);
    assert.deepEqual(await names(open()), []);
  }
});

test("a change that is refused leaves nothing to save", async () => {
  const engine = open();
  keep(engine);
  const answer = JSON.parse(await engine.ask("act", JSON.stringify({ name: "import", args: { text: "{}" } })));
  assert.equal(answer.ok, false);
  assert.equal(keep(engine), 0);
});

test("a backup has the photos and no key, and brings everything back", async () => {
  const jpeg = new Uint8Array([0xff, 0xd8, 0xff, 0xe0, 1, 2, 3]), key = "sk-pretend-123";
  let engine = open();
  await ask(engine, "act", { name: "import", args: { text: fromPhone("ios") } });
  const { id } = JSON.parse(await engine.addPhoto(jpeg));
  keep(engine);
  const [place, row] = [...kept.rows].find(([at]) => JSON.parse(at)[0] === "food");
  kept.rows.set(place, JSON.stringify({ ...JSON.parse(row), photos: [id] }));
  pretend(200, { data: [{ id: "m" }], choices: [{ message: { content: "OK" }, finish_reason: "stop" }] });
  engine = open();
  assert.equal((await ask(engine, "ai", { method: "connect", args: { provider: "openai", key } })).ok, true);
  assert.deepEqual(engine.photosInUse(), [id]);
  engine.lendPhoto(id, kept.photos.get(id));
  const backup = await engine.ask("act", JSON.stringify({ name: "backup" }));
  engine.giveBackPhoto(id);
  assert.ok(!backup.includes(key));
  const { text } = JSON.parse(backup);
  kept = empty();
  engine = open();
  const restored = await ask(engine, "act", { name: "restore", args: { text } });
  assert.equal(restored.ok, true, JSON.stringify(restored));
  assert.deepEqual([...kept.photos.get(id)], [...jpeg]);
  assert.ok((await names(open())).length > 0);
});

test("a key goes to the chosen service only, in a header", async () => {
  const key = "sk-pretend-123", good = { data: [{ id: "m" }], models: [], content: [{ type: "text", text: "OK" }], candidates: [{ content: { parts: [{ text: "OK" }] } }], choices: [{ message: { content: "OK" }, finish_reason: "stop" }] };
  for (const [provider, host] of [["openai", "api.openai.com"], ["anthropic", "api.anthropic.com"], ["gemini", "generativelanguage.googleapis.com"], ["groq", "api.groq.com"]]) {
    kept = empty();
    const engine = open(), asked = pretend(200, good);
    assert.deepEqual(engine.addresses(provider), [`https://${host}`]);
    const answer = await ask(engine, "ai", { method: "connect", args: { provider, key } });
    assert.equal(answer.ok, true, `${provider}: ${JSON.stringify(answer)}`);
    const mine = asked.filter(one => JSON.stringify(one).includes(key));
    assert.ok(mine.length > 0);
    for (const one of mine) { assert.equal(new URL(one.url).host, host); assert.ok(!one.url.includes(key) && !one.body.includes(key)); }
    assert.deepEqual(open().addresses(), [`https://${host}`]);
  }
});

test("a barcode is asked only at Open Food Facts, without a key", async () => {
  const asked = pretend(200, { status: 1, product: { product_name: "Oat drink", nutriments: { "energy-kcal_100g": 46 } } });
  const answer = await ask(open(), "ai", { method: "lookupBarcode", args: { code: "3017620422003" } });
  assert.equal(answer.food?.name, "Oat drink", JSON.stringify(answer));
  assert.deepEqual([...new Set(asked.map(one => new URL(one.url).host))], ["world.openfoodfacts.org"]);
});
