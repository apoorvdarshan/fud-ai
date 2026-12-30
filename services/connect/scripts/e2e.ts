/**
 * Plays a phone and ChatGPT against a running server, over real HTTP:
 *   npm run dev      (in one terminal, with .dev.vars)
 *   npm run e2e      (in another)
 * The tests cover more; this shows that the pieces also work together outside of them.
 */
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { ChatGPT, Phone, STATE, seal, unseal } from "../test/players.ts";

const ORIGIN = process.env.ORIGIN ?? "http://localhost:8787";
assert(/^http:\/\/(localhost|127\.0\.0\.1):/.test(ORIGIN), "This script is only for a server on this computer.");
const send = (request: Request) => fetch(request);
const examples = JSON.parse(readFileSync(new URL("../../../shared/chatgpt-link/examples.json", import.meta.url), "utf8"));
const day = (ago: number) => new Date(Date.now() - ago * 86_400_000).toISOString().slice(0, 10);
const today = day(0), range = { from: day(30), to: today };
const food = (id: string, name: string, calories: number) => ({ id, name, meal: "lunch", time: "00:00", calories, protein_g: 5, carbs_g: 10, fat_g: 2, nutrients: { fiber: 3 } });
const meal = (name: string) => ({ foods: [{ name, calories: 120, protein_g: 5, carbs_g: 14, fat_g: 4 }] });
const read = async (chat: ChatGPT) => (await chat.tool("get_food_entries", range)).structuredContent.entries.map(({ name }: { name: string }) => name);

async function step(name: string, work: () => Promise<void>) {
  const started = performance.now();
  await work();
  console.log(`ok  ${name} (${Math.round(performance.now() - started)} ms)`);
}

const phone = new Phone(ORIGIN, send), chat = new ChatGPT(ORIGIN, send);
await step("this script encrypts as shared/chatgpt-link/examples.json does", async () => {
  for (const { kind, text, blob } of examples.blobs) {
    const nonce = Uint8Array.from(atob(blob), (letter: string) => letter.charCodeAt(0)).slice(0, 12);
    assert.equal(await seal(examples.key, examples.link, kind, text, nonce), blob);
    assert.equal(await unseal(examples.key, examples.link, kind, blob), text);
  }
});
await step("the phone turns on and sends 90 days", async () => {
  await phone.turnOn();
  for (let ago = 89; ago >= 0; ago -= 30) {
    await phone.sync(Object.fromEntries(Array.from({ length: 30 }, (_, index) => [day(ago - index), { foods: [food(`id-${ago - index}`, `Food ${ago - index}`, 400)], water_ml: 1500 }])), { state: STATE });
  }
  assert.equal((await phone.status()).connected, false);
});
await step("a new code replaces the old one, and ChatGPT signs in with PKCE", async () => {
  const old = await phone.code(), code = await phone.code();
  await assert.rejects(new ChatGPT(ORIGIN, send).connect({ code: old }), /sign-in 400/);
  await chat.connect({ code });
  assert.equal((await phone.status()).connected, true);
  await assert.rejects(new ChatGPT(ORIGIN, send).connect({ code }), /sign-in 400/);
});
await step("ChatGPT lists the tools and reads", async () => {
  const start = (await chat.rpc("initialize", { protocolVersion: "2025-11-25", capabilities: {}, clientInfo: { name: "e2e", version: "1" } })).result;
  assert.equal(start.serverInfo.name, "fud-ai");
  assert.equal((await chat.rpc("tools/list")).result.tools.length, 7);
  assert.equal((await read(chat)).length, 31);
  assert.equal((await chat.tool("get_nutrition_totals", range)).structuredContent.average_per_day_with_food.calories, 400);
});
await step("a change shows at once, reaches the phone and stays after the phone made it", async () => {
  const { entry_ids } = (await chat.tool("log_meal", meal("Soup"))).structuredContent;
  assert((await read(chat)).includes("Soup"));
  const { ops } = await phone.sync();
  assert.deepEqual(ops.map(({ seq, name }: { seq: number; name: string }) => [seq, name]), [[1, "log_meal"]]);
  await phone.sync({ [today]: { foods: [food("id-0", "Food 0", 400), food(entry_ids[0], "Soup", 120)], water_ml: 1500 } }, { applied: 1 });
  assert.equal((await read(chat)).filter((name: string) => name === "Soup").length, 1);
});
await step("30 changes and 10 syncs at once lose nothing", async () => {
  await Promise.all([...Array.from({ length: 30 }, (_, index) => chat.tool("log_meal", meal(`Snack ${index}`))), ...Array.from({ length: 10 }, () => phone.sync())]);
  const { ops } = await phone.sync();
  assert.deepEqual(ops.map(({ seq }: { seq: number }) => seq), Array.from({ length: 30 }, (_, index) => index + 2));
});
await step("the sign-in renews", async () => {
  assert.equal((await chat.renew()).status, 200);
  assert((await read(chat)).length > 0);
});
await step("another phone's ChatGPT sees nothing of this one", async () => {
  const other = await new Phone(ORIGIN, send).turnOn();
  await other.sync({ [today]: { foods: [food("x", "Other food", 1)] } }, { state: STATE });
  const otherChat = await new ChatGPT(ORIGIN, send).connect({ code: await other.code() });
  assert.deepEqual(await read(otherChat), ["Other food"]);
  assert.equal((await other.call("PUT", `/${phone.link}/sync`, {})).status, 401);
  await other.turnOff();
});
await step("turning off signs ChatGPT out", async () => {
  assert.equal((await phone.turnOff()).status, 204);
  assert.equal((await chat.post({ jsonrpc: "2.0", id: 1, method: "tools/list" })).status, 401);
  assert.equal((await chat.renew()).body.error, "invalid_grant");
  assert.equal((await phone.call("PUT", `/${phone.link}/sync`, {})).status, 401);
});
