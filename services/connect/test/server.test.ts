import { Validator } from "@cfworker/json-schema";
import { env, exports } from "cloudflare:workers";
import { runDurableObjectAlarm, runInDurableObject } from "cloudflare:test";
import { beforeEach, describe, expect, it, vi } from "vitest";
import catalog from "../../../ios/calorietracker/Resources/SharedAI/computer_link_tools.json";
import { CHATGPT, withCopy } from "../src/chatgpt";
import { codeName } from "../src/crypto";
import { DAY, HOUR } from "../src/link";
import plugin from "../plugin/plugin.json";
import { TOOLS } from "../src/tools";
import { ChatGPT, Phone, STATE, type Json } from "./players";

const ORIGIN = "https://connect.fud-ai.app";
const send = (request: Request) => exports.default.fetch(request);
const dayAgo = (days: number) => new Date(Date.now() - days * DAY).toISOString().slice(0, 10);
const TODAY = dayAgo(0);
const RICE = { id: "11111111-1111-4111-8111-111111111111", name: "Secret rice", meal: "lunch", time: "00:00", calories: 300, protein_g: 6, carbs_g: 60, fat_g: 1, grams: 200, nutrients: { fiber: 2 } };
const MEAL = { foods: [{ name: "Quiet soup", calories: 120, protein_g: 5, carbs_g: 14, fat_g: 4 }] };

const newPhone = () => new Phone(ORIGIN, send).turnOn();
const newChat = () => new ChatGPT(ORIGIN, send);
async function together(days: Record<string, unknown> = { [TODAY]: { foods: [RICE], water_ml: 500 } }, state: Json = STATE) {
  const phone = await newPhone();
  await phone.sync(days, { state });
  return { phone, chat: await newChat().connect({ code: await phone.code() }) };
}
const record = (phone: Phone, change: Json) => runInDurableObject(env.LINKS.getByName(phone.link), (_, { storage }) => storage.kv.put("link", { ...storage.kv.get<Json>("link"), ...change }));

let lines: string[] = [];
beforeEach(() => {
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
  lines = [];
  for (const kind of ["log", "error"] as const) vi.spyOn(console, kind).mockImplementation((...parts) => { lines.push(parts.join(" ")); });
});

describe("the phone API", () => {
  it("checks what it gets", async () => {
    const phone = await newPhone(), sync = `/${phone.link}/sync`, blob = btoa("x".repeat(40));
    const status = async (method: string, path: string, body?: unknown, token?: string) => (await phone.call(method, path, body, token)).status;
    expect(phone.link).toMatch(/^lnk_[\w-]{22}$/);
    expect(phone.token).toMatch(/^[\w-]{43}$/);
    for (const body of [{}, { v: 2, platform: "ios" }, { v: 1, platform: "web" }, "[]", "{"]) expect(await status("POST", "", body)).toBe(400);
    for (const body of [
      "{", "[1]", { days: "x" }, { days: [{ day: TODAY }] }, { days: [{ day: "2026-02-30", blob }] }, { days: [{ day: dayAgo(-2), blob }] },
      { days: [{ day: TODAY, blob }, { day: TODAY, blob }] }, { days: [{ day: TODAY, blob: "AA==" }] }, { days: Array(32).fill({ day: TODAY, blob }) },
      { state: "?" }, { applied: -1 }, { applied: 1.5 }, { applied: 1 },
    ]) expect(await status("PUT", sync, body), JSON.stringify(body)).toBe(400);
    expect(await status("PUT", sync, `"${"x".repeat(2_000_001)}"`)).toBe(413);
    expect(await status("PUT", sync, {}, "A".repeat(43))).toBe(401);
    expect(await status("PUT", `/lnk_${"A".repeat(22)}/sync`, {})).toBe(401);
    expect(await status("POST", sync, {})).toBe(405);
    expect(await status("POST", `/${phone.link}/code`, { key: "AAAA" })).toBe(400);
    expect(await status("PUT", sync, {})).toBe(200);
  });

  it("turns off, also twice, and then doesn't know the link", async () => {
    const phone = await newPhone();
    expect((await phone.call("DELETE", `/${phone.link}`, undefined, "A".repeat(43))).status).toBe(401);
    expect((await phone.turnOff()).status).toBe(204);
    expect((await phone.turnOff()).status).toBe(204);
    const answer = await phone.call("PUT", `/${phone.link}/sync`, {});
    expect([answer.status, await answer.json()]).toEqual([401, { error: "unknown_link" }]);
  });

  it("slows down who makes many links", async () => {
    const phone = new Phone(ORIGIN, send);
    const answers = await Promise.all(Array.from({ length: 14 }, () => phone.call("POST", "", { v: 1, platform: "ios" })));
    const slowed = answers.filter(({ status }) => status === 429);
    expect(slowed.length).toBeGreaterThan(0);
    expect(slowed[0]!.headers.get("Retry-After")).toBe("60");
  });
});

describe("one-time codes", () => {
  it("work once, and only the newest", async () => {
    const phone = await newPhone();
    const [old, code] = [await phone.code(), await phone.code()];
    await expect(newChat().connect({ code: old })).rejects.toThrow("sign-in 400");
    await newChat().connect({ code: `${code.slice(0, 4).toLowerCase()} ${code.slice(4)}` });
    await expect(newChat().connect({ code })).rejects.toThrow("sign-in 400");
  });

  it("run out after 10 minutes, and disappear", async () => {
    const phone = await newPhone(), code = await phone.code();
    const open = env.CODES.getByName(await codeName(env.CODE_SECRET, code));
    await runInDurableObject(open, (_, { storage }) => storage.kv.put("code", { ...storage.kv.get<Json>("code"), expires: Date.now() - 1 }));
    await expect(newChat().connect({ code })).rejects.toThrow("sign-in 400");
    expect(await runDurableObjectAlarm(open)).toBe(true);
    expect(await runInDurableObject(open, (_, { storage }) => [...storage.kv.list()])).toEqual([]);
  });

  it("never put the phone's key or the code in storage", async () => {
    const phone = await newPhone(), code = await phone.code();
    const readable = (values: unknown[]) => values.map((value) => JSON.stringify(value, (_, part) => (part instanceof ArrayBuffer ? `${[...new Uint8Array(part)]} ${new TextDecoder("latin1").decode(part)}` : part))).join("\n");
    const stored = await runInDurableObject(env.CODES.getByName(await codeName(env.CODE_SECRET, code)), (_, { storage }) => readable([...storage.kv.list()]))
      + await runInDurableObject(env.LINKS.getByName(phone.link), (_, { storage }) => readable([...storage.kv.list()]));
    expect(stored).toContain(phone.link);
    for (const secret of [code, phone.key, [...atob(phone.key)].map((letter) => letter.charCodeAt(0)).join(), atob(phone.key), phone.token]) expect(stored.includes(secret)).toBe(false);
  });

  it("are given to one of two who type them at once", async () => {
    const code = await (await newPhone()).code();
    const results = await Promise.allSettled([newChat().connect({ code }), newChat().connect({ code })]);
    expect(results.map(({ status }) => status).sort()).toEqual(["fulfilled", "rejected"]);
  });

  it("make a guesser wait, even with a right code", async () => {
    const chat = await newChat().register(), code = await (await newPhone()).code();
    let { form } = await chat.openPage();
    for (let guess = 0; guess < 5; guess += 1) {
      const page = await chat.submit(form, { code: "22222222" });
      expect(page.html).toContain("This code is wrong");
      form = page.form;
    }
    const page = await chat.submit(form, { code });
    expect(page.answer.status).toBe(429);
    expect(page.html).toContain("Too many tries");
  });
});

describe("signing in", () => {
  it("tells clients what it can do", async () => {
    const about = async (path: string) => (await send(new Request(`${ORIGIN}/.well-known/${path}`))).json() as Promise<Json>;
    expect(await about("oauth-authorization-server")).toMatchObject({
      issuer: ORIGIN, authorization_endpoint: `${ORIGIN}/authorize`, token_endpoint: `${ORIGIN}/oauth/token`, code_challenge_methods_supported: ["S256"], token_endpoint_auth_methods_supported: ["none"],
      client_id_metadata_document_supported: true, authorization_response_iss_parameter_supported: true, scopes_supported: ["diary:read", "diary:write"],
    });
    expect(await about("oauth-protected-resource/mcp")).toMatchObject({ resource: `${ORIGIN}/mcp`, authorization_servers: [ORIGIN], scopes_supported: ["diary:read", "diary:write"] });
    const answer = await newChat().post({});
    expect(answer.status).toBe(401);
    expect(answer.headers.get("WWW-Authenticate")).toContain(`resource_metadata="${ORIGIN}/.well-known/oauth-protected-resource/mcp"`);
  });

  it("shows a locked-down page with the client's name as plain text", async () => {
    const chat = newChat();
    const made = await send(new Request(`${ORIGIN}/oauth/register`, {
      method: "POST", headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ client_name: "<script>alert(1)</script>", redirect_uris: [chat.redirect], token_endpoint_auth_method: "none" }),
    }));
    chat.clientId = (await made.json() as Json).client_id;
    const { answer, html } = await chat.openPage({}, { "Accept-Language": "ar" });
    expect(html).toContain('<html lang="ar" dir="rtl">');
    expect(html).not.toContain("<script");
    expect(answer.headers.get("Cache-Control")).toBe("no-store");
    expect(answer.headers.get("X-Frame-Options")).toBe("DENY");
    expect(answer.headers.get("Content-Security-Policy")).toBe(
      "default-src 'none'; style-src 'self'; font-src 'self'; img-src 'self'; base-uri 'none'; form-action 'self' https://chatgpt.com https://*.chatgpt.com https://openai.com https://*.openai.com; frame-ancestors 'none'");
  });

  it("refuses other sites, other addresses, plain PKCE and another resource", async () => {
    const chat = await newChat().register(), code = await (await newPhone()).code();
    const { form } = await chat.openPage();
    expect((await chat.submit(form, { code }, { Origin: "https://evil.example", "Sec-Fetch-Site": "cross-site" })).answer.status).toBe(403);
    expect((await newChat().submit(form, { code })).answer.status).toBe(400);
    expect((await chat.openPage({ redirect_uri: "https://evil.example/" })).answer.status).toBe(400);
    const outcome = async (change: Record<string, string | null>) => {
      const { answer } = await chat.openPage(change), back = new URL(answer.headers.get("Location")!);
      return [answer.status, back.origin, back.searchParams.get("error"), back.searchParams.get("iss")];
    };
    expect(await outcome({ code_challenge_method: "plain" })).toEqual([303, "https://chatgpt.com", "invalid_request", ORIGIN]);
    expect(await outcome({ code_challenge: null })).toEqual([303, "https://chatgpt.com", "invalid_request", ORIGIN]);
    expect(await outcome({ resource: "https://evil.example/mcp" })).toEqual([303, "https://chatgpt.com", "invalid_target", ORIGIN]);
    // None of that used the code up.
    expect((await chat.submit(form, { code })).answer.status).toBe(303);
  });

  it("knows ChatGPT by its published file, and by a copy when chatgpt.com refuses", async () => {
    const chatgpt = async (answer: () => Response) => {
      const asked = vi.fn(async () => answer());
      vi.stubGlobal("fetch", withCopy(asked));
      const phone = await newPhone(), chat = newChat();
      await phone.sync({}, { state: STATE });
      chat.clientId = CHATGPT;
      const { answer: { status }, html } = await chat.openPage();
      if (status !== 200) return status;
      expect(html).toContain("<bdi>ChatGPT</bdi>");
      // Its name is backed by its domain, so there is no warning.
      expect(html).not.toContain("chose its own name");
      await chat.connect({ code: await phone.code() });
      expect((await chat.renew()).status).toBe(200);
      expect((await chat.rpc("tools/list")).result.tools).toHaveLength(7);
      expect(asked).toHaveBeenCalled();
      return status;
    };
    for (const status of [403, 404, 500]) expect(await chatgpt(() => new Response("no", { status }))).toBe(200);
    // A connection's own file, as OpenAI's dashboard uses.
    const own = await withCopy(async () => new Response("no", { status: 403 }))("https://chatgpt.com/oauth/qTrkut6KeeyV/client.json");
    expect(await own.json()).toMatchObject({ client_id: "https://chatgpt.com/oauth/qTrkut6KeeyV/client.json", redirect_uris: ["https://chatgpt.com/connector/oauth/qTrkut6KeeyV"] });
    expect((await withCopy(async () => new Response("no", { status: 403 }))("https://chatgpt.com/oauth/a/b/client.json")).status).toBe(403);
    // As it was on December 30, 2026.
    const published = {
      client_id: CHATGPT, client_uri: "https://chatgpt.com/", client_name: "ChatGPT", redirect_uris: ["https://chatgpt.com/connector_platform_oauth_redirect"],
      token_endpoint_auth_method: "private_key_jwt", token_endpoint_auth_methods_supported: ["none", "private_key_jwt"], token_endpoint_auth_signing_alg: "RS256",
      grant_types: ["authorization_code", "refresh_token", "urn:ietf:params:oauth:grant-type:jwt-bearer"], response_types: ["code"], jwks_uri: "https://chatgpt.com/oauth/jwks.json",
    };
    expect(await chatgpt(() => Response.json(published, { headers: { "Cache-Control": "no-store" } }))).toBe(200);
    expect(await chatgpt(() => new Response(null, { status: 410 }))).toBe(400);
  });

  it("goes back without access after Cancel", async () => {
    const chat = await newChat().register(), { form } = await chat.openPage();
    const { answer } = await chat.submit(form, { choice: "cancel" });
    const back = new URL(answer.headers.get("Location")!);
    expect([answer.status, back.searchParams.get("error"), back.searchParams.get("iss")]).toEqual([303, "access_denied", ORIGIN]);
  });

  it("renews, and stops at once when the phone turns the link off", async () => {
    const { phone, chat } = await together();
    expect(await phone.status()).toMatchObject({ connected: true });
    expect((await chat.renew()).status).toBe(200);
    expect((await chat.tool("get_food_entries", { from: TODAY, to: TODAY })).structuredContent.total_entries).toBe(1);
    await phone.turnOff();
    const answer = await chat.post({ jsonrpc: "2.0", id: 1, method: "tools/list" });
    expect(answer.status).toBe(401);
    expect(answer.headers.get("WWW-Authenticate")).toContain('error="invalid_token"');
    expect(await chat.renew()).toMatchObject({ status: 400, body: { error: "invalid_grant" } });
    expect((await env.OAUTH_KV.list({ prefix: `grant:${phone.link}` })).keys).toEqual([]);
  });

  it("answers 401 even while a token still looks good", async () => {
    const { phone, chat } = await together();
    // The sign-ins are in a store that can take a minute to follow. Here they are never revoked.
    await env.LINKS.getByName(phone.link).remove(phone.token);
    expect((await chat.post({ jsonrpc: "2.0", id: 1, method: "tools/list" })).status).toBe(401);
    expect(await chat.renew()).toMatchObject({ status: 400, body: { error: "invalid_grant" } });
  });

  it("replaces an earlier ChatGPT of the same phone", async () => {
    const { phone, chat } = await together();
    const second = await newChat().connect({ code: await phone.code() });
    expect((await second.tool("get_food_entries", { from: TODAY, to: TODAY })).isError).toBeFalsy();
    expect((await chat.post({ jsonrpc: "2.0", id: 1, method: "tools/list" })).status).toBe(401);
  });
});

describe("the tools", () => {
  it("are the shared ones, with the hints the plugin rules ask for", async () => {
    const { chat } = await together();
    const { tools } = (await chat.rpc("tools/list")).result as Json;
    expect(tools.map((tool: Json) => [tool.name, tool.annotations.readOnlyHint, tool.annotations.destructiveHint, tool.annotations.openWorldHint, tool.securitySchemes[0].scopes[0]])).toEqual([
      ["get_food_entries", true, false, false, "diary:read"], ["get_nutrition_totals", true, false, false, "diary:read"], ["get_water_history", true, false, false, "diary:read"],
      ["log_meal", false, false, false, "diary:write"], ["update_food_entry", false, true, false, "diary:write"], ["delete_food_entry", false, true, false, "diary:write"], ["log_water", false, false, false, "diary:write"],
    ]);
    for (const tool of tools) {
      const original = catalog.tools.find(({ name }) => name === tool.name)!.parameters as Json;
      expect(Object.keys(tool.inputSchema.properties)).toEqual(Object.keys(original.properties));
      expect(tool.inputSchema.required).toEqual(original.required);
      expect(tool.outputSchema.type).toBe("object");
    }
  });

  it("answer in the shape they promise, and a change waits for the phone", async () => {
    const { phone, chat } = await together({ [dayAgo(1)]: { foods: [{ ...RICE, id: "2", calories: 500, nutrients: {} }], water_ml: 2600 }, [TODAY]: { foods: [RICE], water_ml: 500 } });
    const { tools } = (await chat.rpc("tools/list")).result as Json;
    const use = async (name: string, args: Json) => {
      const { isError, content, structuredContent } = await chat.tool(name, args);
      expect(isError, content[0].text).toBeFalsy();
      const checked = new Validator(tools.find((tool: Json) => tool.name === name).outputSchema, "2020-12", false).validate(structuredContent);
      expect(checked.errors).toEqual([]);
      return structuredContent as Json;
    };
    const both = { from: dayAgo(1), to: TODAY };
    expect(await use("get_food_entries", both)).toMatchObject({ total_entries: 2, entries: [{ entry_id: RICE.id, date: TODAY }, { entry_id: "2" }] });
    const totals = await use("get_nutrition_totals", both);
    expect(totals).toMatchObject({ days_with_food: 2, average_leaves_out_today: true, average_per_day_with_food: { calories: 500, nutrients: {} }, current_goals: STATE.goals });
    expect(totals.average_per_day_with_food.nutrients).toEqual({});
    expect(await use("get_water_history", both)).toMatchObject({ goal_ml: 2500, days_goal_reached: 1, days_with_water: 2 });

    const logged = await use("log_meal", MEAL);
    expect(logged.day_totals).toMatchObject({ calories: 420, calorie_goal: 2200 });
    // The same call again gives the first answer.
    expect(await use("log_meal", MEAL)).toMatchObject({ entry_ids: logged.entry_ids, already_logged: true });
    expect(await use("update_food_entry", { entry_id: RICE.id, servings: 2 })).toMatchObject({ entry: { calories: 600, grams: 400 }, day_totals: { calories: 720 } });
    expect(await use("delete_food_entry", { entry_id: logged.entry_ids[0] })).toMatchObject({ name: "Quiet soup", day_totals: { calories: 600 } });
    expect(await use("log_water", { amount: 1, unit: "glass" })).toMatchObject({ ml: 250, day_total_ml: 750 });
    expect((await use("get_food_entries", { from: TODAY, to: TODAY })).entries).toMatchObject([{ entry_id: RICE.id, calories: 600 }]);

    const { ops } = await phone.sync();
    expect(ops.map(({ seq, name }: Json) => [seq, name])).toEqual([[1, "log_meal"], [2, "update_food_entry"], [3, "delete_food_entry"], [4, "log_water"]]);
    expect(ops[0]).toMatchObject({ arguments: { date: TODAY, time: expect.stringMatching(/^\d\d:\d\d$/), entry_ids: logged.entry_ids }, at: expect.stringMatching(/Z$/) });
    // The phone made the first two and sends the day again; the others still show on top.
    const after = await phone.sync({ [TODAY]: { foods: [{ ...RICE, calories: 600 }], water_ml: 500 } }, { applied: 2 });
    expect(after.ops.map(({ seq }: Json) => seq)).toEqual([3, 4]);
    expect((await use("get_water_history", { from: TODAY, to: TODAY })).days[0].ml).toBe(750);
    expect((await phone.sync({ [TODAY]: { foods: [], water_ml: 750 } }, { applied: 4 })).ops).toEqual([]);
    expect((await use("get_water_history", { from: TODAY, to: TODAY })).days[0].ml).toBe(750);
  });

  it("say what is wrong in plain words", async () => {
    const phone = await newPhone(), chat = await newChat().connect({ code: await phone.code() });
    const problem = async (name: string, args: Json = {}) => {
      const { isError, content } = await chat.tool(name, args);
      expect(isError).toBe(true);
      return content[0].text as string;
    };
    expect(await problem("get_food_entries", { from: TODAY, to: TODAY })).toContain("Nothing has been copied from the phone yet");
    await phone.sync({}, { state: { ...STATE, writes: false, water: undefined } });
    expect(await problem("log_meal", MEAL)).toContain("Let ChatGPT Make Changes");
    await phone.sync({}, { state: { ...STATE, water: undefined } });
    expect(await problem("log_water", { amount: 1, unit: "glass" })).toContain("Water tracking is off");
    expect(await problem("log_meal", { ...MEAL, date: dayAgo(-1) })).toContain("can't be after today");
    expect(await problem("log_meal", { foods: [{ name: "x" }] })).toContain("calories must be a number");
    expect(await problem("delete_food_entry", { entry_id: "nope" })).toContain("get_food_entries");
    expect(await problem("get_food_entries", { from: "yesterday", to: TODAY })).toContain("yyyy-MM-dd");
    expect(await problem("no_such_tool")).toContain("no tool");
    expect((await phone.sync()).ops).toEqual([]);
  });

  it("need the right permission", async () => {
    const phone = await newPhone();
    await phone.sync({}, { state: STATE });
    const chat = newChat();
    chat.scope = "diary:read";
    await chat.connect({ code: await phone.code() });
    expect((await chat.tool("get_food_entries", { from: TODAY, to: TODAY })).isError).toBeFalsy();
    const refused = await chat.tool("log_meal", MEAL);
    expect(refused.isError).toBe(true);
    expect(refused._meta["mcp/www_authenticate"][0]).toContain('error="insufficient_scope"');
  });

  it("say when the phone has been silent", async () => {
    const { phone, chat } = await together();
    await record(phone, { synced: Date.now() - 2 * DAY });
    const answer = await chat.tool("get_food_entries", { from: TODAY, to: TODAY });
    expect(answer.structuredContent.phone_last_synced).toMatch(new RegExp(`^${dayAgo(2)}T`));
    expect(answer.content[0].text).toContain("The phone last synced");
  });

  it("only ever see their own phone's diary", async () => {
    const one = await together(), two = await together({ [TODAY]: { foods: [{ ...RICE, id: "other", name: "Other food" }] } });
    const { entries } = (await two.chat.tool("get_food_entries", { from: TODAY, to: TODAY })).structuredContent;
    expect(entries.map(({ name }: Json) => name)).toEqual(["Other food"]);
    expect((await two.chat.tool("delete_food_entry", { entry_id: RICE.id })).isError).toBe(true);
    expect((await one.phone.call("PUT", `/${two.phone.link}/sync`, {})).status).toBe(401);
    expect((await one.phone.call("DELETE", `/${two.phone.link}`)).status).toBe(401);
  });

  it("also speak the 2026-07-28 protocol", async () => {
    const { chat } = await together();
    const _meta = { "io.modelcontextprotocol/protocolVersion": "2026-07-28", "io.modelcontextprotocol/clientInfo": { name: "test", version: "1" }, "io.modelcontextprotocol/clientCapabilities": {} };
    const answer = await chat.post({ jsonrpc: "2.0", id: 1, method: "tools/call", params: { name: "get_food_entries", arguments: { from: TODAY, to: TODAY }, _meta } },
      { "MCP-Protocol-Version": "2026-07-28", "Mcp-Method": "tools/call", "Mcp-Name": "get_food_entries" });
    expect(answer.status).toBe(200);
    expect((await answer.json() as Json).result.structuredContent.total_entries).toBe(1);
  });

  it("keep every change when many come at once with syncs", async () => {
    const { phone, chat } = await together();
    const logs = Array.from({ length: 60 }, (_, index) => chat.tool("log_meal", { foods: [{ ...MEAL.foods[0], name: `Soup ${index}` }] }));
    const [answers] = await Promise.all([Promise.all(logs), phone.sync(), phone.sync({ [dayAgo(3)]: { foods: [] } })]);
    expect(answers.every(({ isError }) => !isError)).toBe(true);
    const seen: Json[] = [];
    for (let applied: number | undefined; ;) {
      const { ops } = await phone.sync({}, { applied });
      if (!ops.length) break;
      expect(ops.length).toBeLessThanOrEqual(50);
      seen.push(...ops);
      applied = ops.at(-1).seq;
    }
    expect(seen.map(({ seq }) => seq)).toEqual(Array.from({ length: 60 }, (_, index) => index + 1));
    expect(new Set(seen.map((op) => op.arguments.foods[0].name)).size).toBe(60);
  });
});

describe("what goes by itself", () => {
  const alarm = (phone: Phone) => runDurableObjectAlarm(env.LINKS.getByName(phone.link));

  it("a link nobody joined, after 24 hours", async () => {
    const phone = await newPhone();
    await phone.sync({}, { state: STATE });
    expect(await alarm(phone)).toBe(true);
    expect((await phone.call("GET", `/${phone.link}`)).status).toBe(200);
    await record(phone, { created: Date.now() - 25 * HOUR });
    await alarm(phone);
    expect((await phone.call("GET", `/${phone.link}`)).status).toBe(401);
  });

  it("a link whose phone is silent for 60 days, with its sign-in", async () => {
    const { phone, chat } = await together();
    await record(phone, { created: Date.now() - 70 * DAY, synced: Date.now() - 59 * DAY });
    await alarm(phone);
    expect((await phone.call("GET", `/${phone.link}`)).status).toBe(200);
    await record(phone, { synced: Date.now() - 61 * DAY });
    await alarm(phone);
    expect((await phone.call("GET", `/${phone.link}`)).status).toBe(401);
    expect((await env.OAUTH_KV.list({ prefix: `grant:${phone.link}` })).keys).toEqual([]);
    expect((await chat.post({ jsonrpc: "2.0", id: 1, method: "tools/list" })).status).toBe(401);
  });

  it("days older than 90 days", async () => {
    const { phone } = await together({ [dayAgo(90)]: { foods: [RICE] }, [TODAY]: { foods: [] } });
    const days = () => runInDurableObject(env.LINKS.getByName(phone.link), (_, { storage }) => storage.sql.exec("SELECT day FROM days ORDER BY day").toArray().map(({ day }) => day));
    expect(await days()).toEqual([dayAgo(90), TODAY]);
    await phone.sync({ [dayAgo(95)]: { foods: [RICE] } });
    expect(await days()).toEqual([dayAgo(90), TODAY]);
    await runInDurableObject(env.LINKS.getByName(phone.link), (_, { storage }) => { storage.sql.exec("UPDATE days SET day = ? WHERE day = ?", dayAgo(91), dayAgo(90)); });
    await alarm(phone);
    expect(await days()).toEqual([TODAY]);
  });
});

describe("the reviewers' diary", () => {
  const LOGIN = { choice: "reviewer", user: "reviewer", password: "test-only-password" };

  it("needs the right name and password", async () => {
    await expect(newChat().connect({ ...LOGIN, password: "wrong" })).rejects.toThrow("sign-in 400");
    await expect(newChat().connect({ ...LOGIN, user: "" })).rejects.toThrow("sign-in 400");
  });

  it("has a month of food, takes changes and is fresh again the next day", async () => {
    const [one, two] = [await newChat().connect(LOGIN), await newChat().connect(LOGIN)];
    const month = { from: dayAgo(35), to: dayAgo(-1) };
    const before = (await one.tool("get_nutrition_totals", month)).structuredContent;
    expect(before.days_with_food).toBe(30);
    const today = before.today as string;
    const { entry_ids } = (await one.tool("log_meal", MEAL)).structuredContent;
    const read = async () => (await two.tool("get_food_entries", { from: today, to: today })).structuredContent.entries.map(({ name }: Json) => name) as string[];
    expect(await read()).toContain("Quiet soup");
    expect((await two.tool("delete_food_entry", { entry_id: entry_ids[0] })).isError).toBeFalsy();
    expect(await read()).not.toContain("Quiet soup");
    await one.tool("log_meal", MEAL);
    await runInDurableObject(env.LINKS.getByName("demo"), (_, { storage }) => storage.kv.put("link", { ...storage.kv.get<Json>("link"), demo: "2026-01-01" }));
    expect(await read()).not.toContain("Quiet soup");
  });
});

describe("the plugin", () => {
  it("has test cases that work on the reviewers' diary and use every tool", async () => {
    const { positive, negative } = plugin.extensions["com.openai"].review.test_cases;
    const used = new Set(positive.flatMap(({ tools_triggered }) => tools_triggered.split(", ")));
    expect([...used].sort()).toEqual(TOOLS.map(({ name }) => name).sort());
    expect([positive.length, negative.length]).toEqual([5, 3]);

    // The zone comes from the reviewer's own address, so yesterday is their yesterday.
    await env.LINKS.getByName("demo").openDemo("demo", env.DEMO_KEY, "Pacific/Auckland");
    const chat = await newChat().connect({ choice: "reviewer", user: "reviewer", password: "test-only-password" });
    const use = async (name: string, args: Json) => (await chat.tool(name, args)).structuredContent as Json;
    const { today } = await use("get_food_entries", { from: dayAgo(1), to: TODAY });
    expect(today).toBe(new Intl.DateTimeFormat("en-CA", { timeZone: "Pacific/Auckland" }).format());
    const before = (days: number) => new Date(Date.parse(today) - days * DAY).toISOString().slice(0, 10), yesterday = { from: before(1), to: before(1) };
    const { entries } = await use("get_food_entries", yesterday);
    const [dinner, lunch] = ["dinner", "lunch"].map((meal) => entries.find((entry: Json) => entry.meal === meal));
    expect(dinner && lunch).toBeTruthy();
    const totals = await use("get_nutrition_totals", { from: before(13), to: today });
    expect([totals.current_goals.protein_g, totals.average_per_day_with_food.protein_g > 50]).toEqual([130, true]);
    expect((await use("log_meal", { ...MEAL, meal: "lunch" })).date).toBe(today);
    expect((await use("update_food_entry", { entry_id: dinner.entry_id, servings: 0.5 })).entry.calories).toBe(Math.round(dinner.calories / 2));
    expect((await use("delete_food_entry", { entry_id: lunch.entry_id })).name).toBe(lunch.name);
    expect((await use("log_water", { amount: 300, unit: "ml" })).day_total_ml).toBe(800);
    const water = await use("get_water_history", { from: before(6), to: today });
    expect([water.goal_ml, water.days_goal_reached >= 1]).toEqual([2000, true]);
  });
});

describe("the rest", () => {
  it("answers OpenAI's domain check, sends people to the guide and knows no other pages", async () => {
    const get = (path: string) => send(new Request(ORIGIN + path, { redirect: "manual" }));
    const challenge = await get("/.well-known/openai-apps-challenge");
    expect([await challenge.text(), challenge.headers.get("Content-Type")]).toEqual(["test-challenge", "text/plain; charset=utf-8"]);
    expect((await get("/")).headers.get("Location")).toBe("https://www.fud-ai.app/guides/connect-chatgpt");
    expect((await get("/admin")).status).toBe(404);
  });

  it("logs nothing about the person", async () => {
    const { phone, chat } = await together();
    const code = await phone.code();
    await chat.tool("log_meal", MEAL);
    await chat.tool("delete_food_entry", { entry_id: "secret-entry" });
    await chat.renew();
    await newChat().connect({ code: "33333333" }).catch(() => undefined);
    await send(new Request(`${ORIGIN}/private-path?code=${code}`, { headers: { "CF-Connecting-IP": phone.address } }));
    await phone.turnOff();
    const written = lines.join("\n");
    expect(lines.length).toBeGreaterThan(10);
    for (const secret of ["rice", "soup", "secret", "private-path", "http", phone.link, phone.token, phone.key, phone.address, chat.address, chat.access, chat.refresh, chat.clientId, code, RICE.id]) {
      expect(written.toLowerCase(), "a private value is in the logs").not.toContain(secret.toLowerCase());
    }
  });
});
