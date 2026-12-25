import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { mkdtempSync, readFileSync, rmSync, statSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { createInterface } from "node:readline";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import { encodeQuery, isTailscale, readAnswers, readTailscale } from "../lib/discover.mjs";
import { dated } from "../lib/later.mjs";
import { parseAddress } from "../lib/phone.mjs";
import * as secure from "../lib/secure.mjs";
import { fakePhone } from "./fake-phone.mjs";

const program = fileURLToPath(new URL("../fud-ai.mjs", import.meta.url));

/** The program as an AI app runs it. */
function start(t) {
  const home = mkdtempSync(join(tmpdir(), "fud-ai-test-"));
  const child = spawn(process.execPath, [program], { env: { ...process.env, FUD_AI_HOME: home, FUD_AI_TAILSCALE: join(home, "none") }, stdio: ["pipe", "pipe", "inherit"] });
  const waiting = new Map();
  const notes = [];
  createInterface({ input: child.stdout }).on("line", (line) => {
    const message = JSON.parse(line);
    if (message.id === undefined) notes.push(message.method);
    else waiting.get(message.id)(message);
  });
  let next = 1;
  const ask = (method, params) => new Promise((resolve) => {
    waiting.set(next, resolve);
    child.stdin.write(`${JSON.stringify({ jsonrpc: "2.0", id: next++, method, params })}\n`);
  });
  const call = async (name, args = {}) => {
    const { result } = await ask("tools/call", { name, arguments: args });
    return { text: result.content[0].text, isError: result.isError === true };
  };
  t.after(() => { child.kill(); rmSync(home, { recursive: true, force: true }); });
  return { ask, call, notes, home };
}

test("the worked example matches shared/computer-link/examples.json", () => {
  const example = JSON.parse(readFileSync(new URL("../../../../shared/computer-link/examples.json", import.meta.url), "utf8"));
  const from = (text) => Buffer.from(text, "base64");
  const computer = secure.newKey(from(example.computerPrivateKey));
  const phone = secure.newKey(from(example.phonePrivateKey));
  assert.equal(secure.b64(computer.getPublicKey()), example.computerKey);
  assert.equal(secure.b64(phone.getPublicKey()), example.phoneKey);
  const shared = phone.computeSecret(computer.getPublicKey());
  const { pair, session } = example;
  assert.equal(secure.b64(secure.commitment(phone.getPublicKey(), computer.getPublicKey(), from(pair.phoneNonce))), pair.commit);
  assert.equal(secure.pairingCode(computer.getPublicKey(), phone.getPublicKey(), from(pair.computerNonce), from(pair.phoneNonce)), pair.code);
  for (const [part, input, info] of [[pair, shared, "fudai pair"], [session, Buffer.concat([shared, from(session.secret)]), "fudai session"]]) {
    const keys = secure.directionKeys(input, secure.sha256(...part.plain), info);
    assert.deepEqual(keys.map(secure.b64), [part.toPhone, part.toComputer]);
  }
  for (const { counter, plain, sealed } of session.sealed) {
    assert.equal(secure.b64(secure.seal(from(session.toPhone), BigInt(counter), Buffer.from(plain))), sealed);
    assert.equal(secure.open(from(session.toPhone), BigInt(counter), from(sealed)).toString(), plain);
  }
});

test("an AI app connects a phone, uses it, and keeps the approval", async (t) => {
  const calls = [];
  const phone = await fakePhone({
    tools: [{ name: "log_water", description: "Log water.", inputSchema: { type: "object" } }],
    onCall: (params) => (calls.push(params), params.name === "delete_entry" ? { ok: false, error: "declined" } : { ok: true, day_total_ml: 500 }),
  });
  t.after(phone.close);
  const { ask, call, notes, home } = start(t);

  const hello = (await ask("initialize", { protocolVersion: "2025-06-18", capabilities: {}, clientInfo: { name: "t", version: "1" } })).result;
  assert.equal(hello.protocolVersion, "2025-06-18");
  const before = (await ask("tools/list")).result.tools.map((tool) => tool.name);
  assert.ok(before.includes("connect_phone") && before.includes("log_meal"), "works before a phone is connected");
  assert.match((await call("log_water", { amount: 1, unit: "l" })).text, /connect_phone/);

  const started = await call("connect_phone", { address: phone.address });
  const code = phone.codes[0];
  assert.ok(started.text.includes(`${code.slice(0, 3)} ${code.slice(3)}`), "both sides show the same code");
  assert.match((await call("finish_connecting")).text, /Connected to Fud AI on Test phone/);
  assert.deepEqual(notes, ["notifications/tools/list_changed"]);
  assert.deepEqual((await ask("tools/list")).result.tools.slice(4).map((tool) => tool.name), ["log_water"]);
  const [listed] = (await ask("tools/list")).result.tools.slice(4);
  assert.equal(listed.annotations.title, "Log water", "the phone's list has readable names too");

  assert.deepEqual(JSON.parse((await call("log_water", { amount: 500, unit: "ml" })).text), { ok: true, day_total_ml: 500 });
  const { key, ...sent } = calls[0];
  assert.ok(key);
  assert.deepEqual(sent, { name: "log_water", arguments: { amount: 500, unit: "ml" } });
  assert.equal((await call("delete_entry")).isError, true);
  if (process.platform !== "win32") assert.equal(statSync(join(home, "phones.json")).mode & 0o777, 0o600);

  // The phone was locked and opened again.
  phone.drop();
  await new Promise((resolve) => setTimeout(resolve, 50));
  assert.equal((await call("log_water", { amount: 1, unit: "l" })).isError, false);

  phone.computers.clear();
  phone.drop();
  await new Promise((resolve) => setTimeout(resolve, 50));
  assert.match((await call("log_water", { amount: 1, unit: "l" })).text, /no longer knows this computer/);
});

test("nothing is saved when the person says no or the page is closed", async (t) => {
  const phone = await fakePhone({ approve: () => false });
  t.after(phone.close);
  const { call } = start(t);
  await call("connect_phone", { address: phone.address });
  assert.match((await call("finish_connecting")).text, /Don't Allow/);
  assert.match((await call("phones")).text, /No phone is connected/);
  phone.pairing = false;
  assert.match((await call("connect_phone", { address: phone.address })).text, /page isn't open/);
});

test("addresses and network announcements", () => {
  assert.deepEqual(parseAddress(" 192.168.1.20 "), { host: "192.168.1.20", port: 47820 });
  assert.deepEqual(parseAddress("192.168.1.20:5000"), { host: "192.168.1.20", port: 5000 });
  assert.throws(() => parseAddress("http://x/"));
  assert.deepEqual(readAnswers(encodeQuery("_fudai._tcp.local", 12)), []);
  assert.deepEqual(readAnswers(Buffer.from([1, 2, 3])), []);
  // One A record whose name is a pointer to itself must not loop forever.
  const loop = Buffer.from("000084000000000100000000c00c00010001000000780004c0a80114", "hex");
  assert.deepEqual(readAnswers(loop), []);
});

test("a phone that left the Wi-Fi is reached at its Tailscale address", async (t) => {
  const phone = await fakePhone({ onCall: () => ({ ok: true }) });
  t.after(phone.close);
  phone.tailscale = phone.address;
  const { call, home } = start(t);
  await call("connect_phone", { address: phone.address });
  await call("finish_connecting");

  const file = join(home, "phones.json");
  const saved = JSON.parse(readFileSync(file, "utf8")).phones[0];
  assert.deepEqual(saved.tailscale, parseAddress(phone.address));
  // Port 1 on this computer refuses, like an address the phone no longer has.
  writeFileSync(file, JSON.stringify({ phones: [{ ...saved, address: { host: "127.0.0.1", port: 1 } }] }));
  phone.drop();
  await new Promise((resolve) => setTimeout(resolve, 50));
  assert.equal((await call("log_water", { amount: 1, unit: "l" })).isError, false);
  assert.deepEqual(JSON.parse(readFileSync(file, "utf8")).phones[0].address, saved.tailscale);
});

test("only phones that are on in the Tailscale network are tried", () => {
  const status = { Peer: {
    a: { OS: "iOS", Online: true, TailscaleIPs: ["fd7a:115c:a1e0::1", "100.100.1.2"] },
    b: { OS: "android", Online: false, TailscaleIPs: ["100.100.1.3"] },
    c: { OS: "linux", Online: true, TailscaleIPs: ["100.100.1.4"] },
    d: { OS: "android", Online: true, TailscaleIPs: ["100.127.1.5"] },
    e: { OS: "iOS", Online: true },
  } };
  assert.deepEqual(readTailscale(JSON.stringify(status)).map(({ host }) => host), ["100.100.1.2", "100.127.1.5"]);
  assert.deepEqual(readTailscale("Tailscale is stopped."), []);
  assert.deepEqual(["100.63.0.1", "100.64.0.1", "100.127.0.1", "100.128.0.1", "192.168.1.4"].map(isTailscale), [false, true, true, false, false]);
});

test("Save for Later keeps what is logged while the phone is locked, and adds it once", async (t) => {
  const calls = [];
  const phone = await fakePhone({
    tools: ["log_water", "log_weight", "get_diary"].map((name) => ({ name, description: name, inputSchema: { type: "object", properties: { date: {} } } })),
    onCall: (params) => (calls.push(params), params.name === "log_weight" ? { ok: false, error: "invalid_arguments", message: "Too heavy." } : { ok: true }),
  });
  t.after(phone.close);
  const { call } = start(t);
  await call("connect_phone", { address: phone.address });
  await call("finish_connecting");

  // Off until the person turns it on.
  await phone.lock();
  assert.equal((await call("log_water", { amount: 1 })).isError, true);
  assert.equal((await call("saved_for_later")).text, "[]");

  phone.later = true;
  await phone.unlock();
  await call("get_diary");
  await phone.lock();
  const kept = await call("log_water", { amount: 2 });
  assert.equal(JSON.parse(kept.text).saved_for_later, true);
  await call("log_water", { amount: 3 });
  await call("log_weight", { value: 900 });
  assert.equal((await call("get_diary")).isError, true, "only logging waits");
  const waiting = JSON.parse((await call("saved_for_later")).text);
  assert.deepEqual(waiting.map((item) => item.arguments.amount), [2, 3, undefined]);
  assert.match(waiting[0].arguments.date, /^\d{4}-\d\d-\d\d$/);
  await call("saved_for_later", { remove: waiting[1].id });

  // The phone had saved the first one before it was locked. Nobody asks for anything now.
  phone.saved.add(waiting[0].id);
  calls.length = 0;
  await phone.unlock();
  await new Promise((resolve) => setTimeout(resolve, 8000));
  assert.deepEqual(calls.map(({ name }) => name), ["log_weight"]);
  assert.equal(phone.open.size, 0, "a connection made only for this is closed");
  assert.match((await call("get_diary")).text, /ok/);
  assert.equal((await call("saved_for_later")).text, "[]", "a problem is told once");
});

test("something saved for later keeps the day and time it was said", () => {
  const now = new Date(2026, 11, 24, 6, 5);
  const both = { date: {}, time: {} };
  assert.deepEqual(dated({ a: 1 }, both, now), { a: 1, date: "2026-12-24", time: "06:05" });
  assert.deepEqual(dated({ a: 1 }, { date: {} }, now), { a: 1, date: "2026-12-24" });
  assert.deepEqual(dated({ date: "2026-12-23" }, both, now), { date: "2026-12-23" });
  assert.deepEqual(dated({ time: "05:00" }, both, now), { time: "05:00", date: "2026-12-24" });
  assert.deepEqual(dated({ a: 1 }, undefined, now), { a: 1 });
});
