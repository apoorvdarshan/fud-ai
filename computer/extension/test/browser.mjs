// Tries the finished extension in a hidden Chrome with a profile of its own, against pretend AI servers.
//   node test/browser.mjs PLAYWRIGHT [PICTURES]      after build.py; PLAYWRIGHT is a folder with playwright-core in node_modules
// Nothing here is a real key, and only the barcode step uses the internet.
import assert from "node:assert/strict";
import fs from "node:fs";
import http from "node:http";
import { createRequire } from "node:module";
import os from "node:os";
import path from "node:path";

const [, , tools, pictures] = process.argv;
const { chromium } = createRequire(path.resolve(tools, "x.js"))("playwright-core");
const built = path.resolve(import.meta.dirname, "../../target/extension/unpacked");
const work = fs.mkdtempSync(path.join(os.tmpdir(), "fud-extension-"));
const KEY = "sk-pretend-1234567890";

// MARK: A pretend AI service that speaks the OpenAI format

const asked = [];
const food = { name: "Pancakes with maple syrup", emoji: "🥞", calories: 520, protein: 12, carbs: 88, fat: 14, serving_size_grams: 240 };
const server = http.createServer((request, response) => {
  let body = "";
  request.on("data", part => { body += part; }).on("end", () => {
    asked.push({ url: request.url, headers: request.headers, body });
    const send = (status, type, text) => { response.writeHead(status, { "content-type": type }); response.end(text); };
    if (request.headers.authorization !== `Bearer ${KEY}`) return send(401, "application/json", '{"error":{"message":"bad key"}}');
    if (request.url.endsWith("/models")) return send(200, "application/json", '{"data":[{"id":"pretend"}]}');
    const { stream, messages = [] } = JSON.parse(body || "{}"), isCoach = /coach/i.test(JSON.stringify(messages[0] || ""));
    const content = isCoach ? "You have plenty of protein left today." : JSON.stringify(food);
    if (!stream) return send(200, "application/json", JSON.stringify({ choices: [{ message: { role: "assistant", content }, finish_reason: "stop" }] }));
    response.writeHead(200, { "content-type": "text/event-stream" });
    for (const piece of content.match(/.{1,12}/gs)) response.write(`data: ${JSON.stringify({ choices: [{ delta: { content: piece } }] })}\n\n`);
    response.end(`data: ${JSON.stringify({ choices: [{ delta: {}, finish_reason: "stop" }] })}\n\ndata: [DONE]\n\n`);
  });
});
await new Promise(done => server.listen(0, "127.0.0.1", done));
const address = `http://127.0.0.1:${server.address().port}`;

// Nobody can answer Chrome's own question here, so the copy that is tested may reach the pretend service from the start.
const extension = path.join(work, "extension");
fs.cpSync(built, extension, { recursive: true });
const manifest = JSON.parse(fs.readFileSync(path.join(extension, "manifest.json")));
fs.writeFileSync(path.join(extension, "manifest.json"), JSON.stringify({ ...manifest, host_permissions: [`${address}/*`] }));

const start = () => chromium.launchPersistentContext(path.join(work, "profile"), {
  channel: "chromium", headless: true, viewport: { width: 1366, height: 768 }, acceptDownloads: true,
  args: [`--disable-extensions-except=${extension}`, `--load-extension=${extension}`],
});
let context = await start();
const problems = [];
const watch = page => { page.on("console", one => one.type() === "error" && problems.push(one.text())); page.on("pageerror", error => problems.push(String(error))); return page; };
const idOf = async () => (context.serviceWorkers()[0] || await context.waitForEvent("serviceworker")).url().split("/")[2];
const home = `chrome-extension://${await idOf()}/index.html`;
context.setDefaultTimeout(8000);
let page = watch(await context.newPage());
const shot = async name => { if (pictures) { fs.mkdirSync(pictures, { recursive: true }); await page.waitForTimeout(500); await page.screenshot({ path: path.join(pictures, `${name}.png`) }); } };
const post = (where, body) => page.evaluate(async ([where, body]) => (await fudExtension.fetch(`/api/${where}`, { method: "POST", body: JSON.stringify(body) })).json(), [where, body]);
const view = (name, args = {}) => post("view", { name, args });
const step = async (name, run) => { try { await run(); console.log("ok  ", name); } catch (error) { await shot("failed").catch(() => {}); console.log("FAIL", name, "\n", error, problems); process.exitCode = 1; await end(); process.exit(); } };
async function end() { await context.close(); server.close(); fs.rmSync(work, { recursive: true, force: true }); }
const button = name => page.getByRole("button", { name, exact: true });

await step("first start", async () => {
  await page.goto(home);
  await page.getByRole("heading", { name: "Your calorie diary, on this computer" }).waitFor();
  assert.equal(await page.getByText(/phone/i).count(), 0);
  await shot("01-first-start");
  await button("Start").click();
  await page.getByText("Lose weight", { exact: true }).click(); await button("Continue").click();
  await page.getByText("Female", { exact: true }).click(); await page.getByLabel("Birthday").fill("1994-05-12"); await button("Continue").click();
  await page.getByLabel("cm and kg").check();
  await page.getByLabel("Height").fill("168"); await page.getByLabel("Weight").fill("72"); await page.keyboard.press("Tab"); await button("Continue").click();
  await page.locator(".choice").nth(1).click(); await button("Continue").click();
  await page.getByLabel("Goal weight").fill("65"); await page.keyboard.press("Tab"); await button("Continue").click();
  await shot("02-plan"); await button("Continue").click();
  await shot("03-connect-ai"); await button("Open my diary").click();
  await page.getByRole("link", { name: "Home" }).first().waitFor();
  assert.equal((await view("state")).onboarded, true);
});
const date = (await view("state")).today;

await step("log a food by hand", async () => {
  await page.evaluate(() => { location.hash = "#/?add=manual"; location.reload(); });
  await page.getByRole("dialog").waitFor();
  await shot("04-by-hand");
  await page.getByLabel("Name", { exact: true }).fill("Oat porridge");
  await page.getByRole("dialog").getByRole("textbox", { name: /^Calories/ }).fill("320");
  await page.keyboard.press("Tab");
  await page.getByRole("dialog").getByRole("button", { name: /^(Add|Save|Log)/ }).last().click();
  await page.getByText("Oat porridge").first().waitFor();
  assert.match(JSON.stringify(await view("home", { date })), /Oat porridge/);
});

await step("water and weight", async () => {
  assert.equal((await post("call", { name: "log_water", args: { amount: 500, unit: "ml" } })).ok, true);
  assert.equal((await post("call", { name: "log_weight", args: { value: 71.4, unit: "kg" } })).ok, true);
});

await step("food search", async () => {
  await page.keyboard.press("/");
  await page.getByRole("dialog").getByRole("textbox").or(page.getByRole("dialog").getByRole("searchbox")).first().fill("banana");
  await page.getByRole("dialog").getByText(/banana/i).nth(1).waitFor();
  await shot("05-search");
  await page.keyboard.press("Escape");
});

await step("barcode", async () => {
  const answer = await post("ai", { method: "lookupBarcode", args: { code: "3017620422003" } });
  assert.match(JSON.stringify(answer), /nutella/i);
  await page.evaluate(() => { location.hash = "#/?add=barcode"; location.reload(); });
  const field = page.getByRole("dialog").getByLabel(/number|barcode/i).last();
  await field.fill("3017620422003"); await field.press("Enter");
  await page.getByRole("dialog").getByText("Check and save").waitFor();
  assert.match(await page.getByRole("dialog").getByRole("textbox").first().inputValue(), /nutella/i);
  await shot("06-barcode");
  await page.keyboard.press("Escape");
});

await step("an AI with a key", async () => {
  const refused = await post("ai", { method: "connect", args: { provider: "custom", baseUrl: `${address}/v1`, key: "wrong", model: "pretend" } });
  assert.equal(refused.ok, false);
  await page.goto(`${home}#/settings/ai`); await page.reload();
  await page.getByText("Free with a key").waitFor();
  assert.equal(await page.getByText(/Claude Code|Codex|Ollama/).count(), 0);
  await shot("07-ai");
  const answer = await post("ai", { method: "connect", args: { provider: "custom", baseUrl: `${address}/v1`, key: KEY, model: "pretend" } });
  assert.equal(answer.ok, true, JSON.stringify(answer));
  await page.goto(`${home}#/`); await page.reload();
  await page.getByRole("button", { name: "Add food" }).first().click();
  await page.getByRole("dialog").getByRole("textbox").first().fill("pancakes with maple syrup");
  await page.keyboard.press("Enter");
  await page.getByRole("dialog").getByText("Check and save").waitFor();
  assert.equal(await page.getByRole("dialog").getByRole("textbox").first().inputValue(), food.name);
  await shot("08-by-words");
  await page.getByRole("dialog").getByRole("button", { name: /^(Add|Save|Log)/ }).last().click();
  await page.getByText("Pancakes with maple syrup").first().waitFor();
  assert.ok(asked.length && asked.every(one => !one.url.includes(KEY) && !one.body.includes(KEY)), "the key is only in a header");
  assert.ok(!JSON.stringify(await post("ai", { method: "providers" })).includes(KEY), "the page never sees the key again");
});

await step("Coach", async () => {
  await page.goto(`${home}#/coach`); await page.reload();
  await page.getByRole("textbox").last().fill("How is my protein?");
  await page.keyboard.press("Enter");
  await page.getByText("You have plenty of protein left today.").first().waitFor();
  await shot("09-coach");
});

await step("a photo", async () => {
  const answer = await page.evaluate(async () => {
    const canvas = new OffscreenCanvas(900, 600), context = canvas.getContext("2d");
    context.fillStyle = "#c63"; context.fillRect(0, 0, 900, 600);
    const { id, url } = await (await fudExtension.fetch("/api/photo", { method: "POST", body: await canvas.convertToBlob({ type: "image/jpeg" }) })).json();
    const sizes = [];
    for (const src of [url, `${url}?small`]) { const image = new Image(); image.src = src; await image.decode(); sizes.push([image.naturalWidth, image.naturalHeight]); }
    return { id, sizes };
  });
  assert.deepEqual(answer.sizes, [[900, 600], [360, 240]]);
});

await step("another tab sees changes", async () => {
  const other = watch(await context.newPage());
  await other.goto(home); await other.getByText("Oat porridge").first().waitFor();
  assert.equal((await post("call", { name: "log_weight", args: { value: 70.2, unit: "kg" } })).ok, true);
  await other.getByText("70.2 kg").first().waitFor();
  assert.equal((await post("act", { name: "undo", args: {} })).ok, true);
  await other.getByText("71.4 kg").first().waitFor();
  await other.close();
});

let saved, exported;
await step("reload and a new start keep the diary", async () => {
  saved = (await view("home", { date }));
  await context.close();
  context = await start(); await idOf(); page = watch(await context.newPage());
  await page.goto(home); await page.getByText("Oat porridge").first().waitFor();
  await shot("10-home");
  assert.deepEqual(await view("home", { date }), saved);
  assert.equal((await view("state")).ai.ready, true);
});

const pick = async (row, file) => { const choosing = page.waitForEvent("filechooser"); await page.locator(".row", { hasText: row }).getByRole("button").click(); await (await choosing).setFiles(file); };
await step("export, delete everything, import", async () => {
  await page.goto(`${home}#/settings/data`); await page.reload();
  await page.getByRole("heading", { name: "Data" }).first().waitFor();
  await shot("11-data");
  const download = async click => { const coming = page.waitForEvent("download"); await click(); const file = path.join(work, `${Math.random()}.json`); await (await coming).saveAs(file); return file; };
  exported = await download(() => button("Export").click());
  const backup = await download(() => page.locator(".row", { hasText: "One file with everything" }).getByRole("button").click());
  assert.ok(!fs.readFileSync(backup, "utf8").includes(KEY), "no key in a backup");
  assert.equal((await post("act", { name: "erase_all", args: { confirm: "DELETE" } })).ok, true);
  assert.doesNotMatch(JSON.stringify(await view("home", { date })), /Oat porridge/);
  await page.goto(`${home}#/`); await page.reload();
  assert.equal((await post("act", { name: "import", args: { text: fs.readFileSync(exported, "utf8") } })).ok, true);
  assert.match(JSON.stringify(await view("home", { date })), /Oat porridge/);
  assert.equal((await post("act", { name: "restore", args: { text: fs.readFileSync(backup, "utf8") } })).ok, true);
  const again = await view("home", { date });
  assert.deepEqual(again.meals ?? again, saved.meals ?? saved);
});

await step("Progress, Workouts, Health, Settings and the side panel's width", async () => {
  for (const [name, at] of [["12-progress", "progress"], ["13-workouts", "workouts"], ["14-health", "health"], ["15-settings", "settings"]]) {
    await page.goto(`${home}#/${at}`); await page.reload(); await page.locator("h1").first().waitFor(); await page.waitForTimeout(400); await shot(name);
  }
  await page.setViewportSize({ width: 360, height: 700 });
  await page.goto(`${home}#/`); await page.reload(); await page.getByText("Oat porridge").first().waitFor();
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), "nothing sticks out");
  await shot("16-side-panel");
});

console.log("Errors in the page:", problems.length ? problems : "none");
await end();
