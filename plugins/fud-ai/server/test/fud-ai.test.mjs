import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { mkdtempSync, readFileSync, rmSync, statSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { createInterface } from "node:readline";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import { encodeQuery, readAnswers } from "../lib/discover.mjs";
import { parseAddress } from "../lib/phone.mjs";
import * as secure from "../lib/secure.mjs";
import { fakePhone } from "./fake-phone.mjs";

const program = fileURLToPath(new URL("../fud-ai.mjs", import.meta.url));

/** The program as an AI app runs it. */
function start(t) {
  const home = mkdtempSync(join(tmpdir(), "fud-ai-test-"));
  const child = spawn(process.execPath, [program], { env: { ...process.env, FUD_AI_HOME: home }, stdio: ["pipe", "pipe", "inherit"] });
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
  assert.deepEqual((await ask("tools/list")).result.tools.slice(3).map((tool) => tool.name), ["log_water"]);

  assert.deepEqual(JSON.parse((await call("log_water", { amount: 500, unit: "ml" })).text), { ok: true, day_total_ml: 500 });
  assert.deepEqual(calls[0], { name: "log_water", arguments: { amount: 500, unit: "ml" } });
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
