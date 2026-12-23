import { ICON } from "./icon";

export const CARD_URI = "ui://fud-ai/meal.html";
export const CARD_TYPE = "text/html;profile=mcp-app";

/**
 * The meal card shown inside the chat. Speaks the open MCP Apps protocol
 * (JSON-RPC over postMessage), so the same card works in every AI that supports it.
 */
export const CARD_HTML = `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Fud AI meal</title>
<style>
  :root { color-scheme: light dark; --ink: light-dark(#171219, #fff); --muted: light-dark(#66626b, #b7b7bf); --rule: light-dark(#e6e2e8, #3a3a3f); }
  * { box-sizing: border-box; }
  body { margin: 0; padding: 16px; background: transparent; color: var(--ink); font: 15px/1.4 ui-rounded, system-ui, sans-serif; }
  header { display: flex; align-items: center; gap: 8px; font-weight: 700; }
  header img { width: 24px; height: 24px; border-radius: 6px; }
  ul { list-style: none; margin: 12px 0 0; padding: 0; }
  li { display: flex; justify-content: space-between; gap: 12px; padding: 9px 0; border-top: 1px solid var(--rule); }
  li > div { min-width: 0; }
  .name { font-weight: 600; overflow-wrap: anywhere; }
  .kcal { flex: none; font-weight: 700; }
  small { color: var(--muted); font-size: 13px; }
  .add { display: flex; align-items: center; gap: 16px; margin-top: 12px; }
  .add > div:last-child { flex: 1; min-width: 0; }
  button { width: 100%; min-height: 46px; border: 0; border-radius: 23px; background: #ff375f; color: #110b12; font: 700 16px/1 ui-rounded, system-ui, sans-serif; cursor: pointer; }
  button:focus-visible { outline: 3px solid var(--ink); outline-offset: 2px; }
  .note { margin: 8px 0 0; }
  /* The code is for a computer: on a phone the button opens the app itself. */
  .qr { display: none; flex: none; width: 172px; padding: 8px; border-radius: 10px; background: #fff; }
  .qr svg { display: block; width: 100%; height: auto; }
  @media (hover: hover) and (pointer: fine) and (min-width: 380px) {
    .qr:not(:empty) { display: block; }
    .qr:not(:empty) + div .phone { display: none; }
    .qr:not(:empty) + div button { width: auto; min-height: 32px; padding: 0; background: none; color: inherit; font-size: 14px; font-weight: 500; text-decoration: underline; text-underline-offset: 3px; }
    .qr:empty + div .computer { display: none; }
  }
  @media not all and (hover: hover) and (pointer: fine) and (min-width: 380px) { .computer { display: none; } }
</style>
</head>
<body>
<main hidden>
  <header><img src="${ICON}" alt=""><span id="title"></span></header>
  <ul id="foods"></ul>
  <div class="add">
    <div class="qr" id="qr" role="img" aria-label="QR code that opens this meal in Fud AI"></div>
    <div>
      <p class="computer" style="margin:0 0 6px"><b>Scan with your phone</b> to add this meal to Fud AI.</p>
      <button id="add" type="button"><span class="phone">Add to Fud AI</span><span class="computer">Open the link instead</span></button>
      <p class="note phone"><small>You check the meal in the app before it is saved.</small></p>
    </div>
  </div>
</main>
<script>
(() => {
  const $ = (id) => document.getElementById(id);
  const waiting = new Map();
  let lastId = 0, link = "";
  const send = (message) => window.parent.postMessage({ jsonrpc: "2.0", ...message }, "*");
  const request = (method, params) => new Promise((resolve, reject) => {
    waiting.set(++lastId, { resolve, reject });
    send({ id: lastId, method, params });
  });
  const theme = (context) => {
    if (context && (context.theme === "light" || context.theme === "dark")) document.documentElement.style.colorScheme = context.theme;
  };
  const resize = () => send({ method: "ui/notifications/size-changed", params: { height: Math.ceil(document.documentElement.getBoundingClientRect().height) } });
  const text = (tag, value, className) => {
    const node = document.createElement(tag);
    node.textContent = value;
    if (className) node.className = className;
    return node;
  };
  const row = (name, item) => {
    const line = document.createElement("li"), left = document.createElement("div");
    left.append(text("div", name, "name"), text("small", [item.grams && item.grams + " g", item.protein + " g protein", item.carbs + " g carbs", item.fat + " g fat"].filter(Boolean).map((part) => part.replaceAll(" ", "\\u00a0")).join(" · ")));
    line.append(left, text("div", item.calories + " kcal", "kcal"));
    return line;
  };
  const show = (result) => {
    const meal = result && result.structuredContent;
    if (!meal || !Array.isArray(meal.foods)) return;
    const extra = result._meta || {};
    link = extra["fud-ai/appLink"] || meal.url;
    $("title").textContent = meal.meal_type && meal.meal_type !== "other" ? meal.meal_type[0].toUpperCase() + meal.meal_type.slice(1) : "Your meal";
    $("foods").replaceChildren(...meal.foods.map((food) => row(food.name, food)));
    if (meal.foods.length > 1) $("foods").append(row("Total", meal.total));
    $("qr").replaceChildren();
    if (extra["fud-ai/qr"]) {
      const { size, path } = extra["fud-ai/qr"], ns = "http://www.w3.org/2000/svg";
      const svg = document.createElementNS(ns, "svg"), shape = document.createElementNS(ns, "path");
      svg.setAttribute("viewBox", "0 0 " + size + " " + size);
      svg.setAttribute("shape-rendering", "crispEdges");
      shape.setAttribute("d", path);
      svg.append(shape);
      $("qr").append(svg);
    }
    document.querySelector("main").hidden = false;
    resize();
  };
  window.addEventListener("message", (event) => {
    if (event.source !== window.parent) return;
    const message = event.data;
    if (!message || message.jsonrpc !== "2.0") return;
    if (message.method === "ui/notifications/tool-result") show(message.params);
    else if (message.method === "ui/notifications/host-context-changed") theme(message.params);
    else if (message.method && message.id !== undefined) send({ id: message.id, result: {} });
    else if (waiting.has(message.id)) {
      const { resolve, reject } = waiting.get(message.id);
      waiting.delete(message.id);
      message.error ? reject(message.error) : resolve(message.result);
    }
  });
  $("add").addEventListener("click", () => {
    if (!link) return;
    request("ui/open-link", { url: link })
      .then((result) => { if (result && result.isError) throw result; })
      .catch(() => window.open(link, "_blank", "noopener"));
  });
  new ResizeObserver(resize).observe(document.body);
  request("ui/initialize", { appInfo: { name: "fud-ai-meal", version: "1.0.0" }, appCapabilities: { availableDisplayModes: ["inline"] }, protocolVersion: "2026-01-26" })
    .then((result) => { theme(result && result.hostContext); send({ method: "ui/notifications/initialized" }); });
})();
</script>
</body>
</html>`;
