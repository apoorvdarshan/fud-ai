#!/usr/bin/env node
// Lets the AI on this computer use the Fud AI app on your phone, over your own Wi-Fi or Tailscale.
// An MCP server over standard input and output. No packages, no account, no server of ours.
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { createInterface } from "node:readline";
import { configFolder, writePrivately } from "./lib/files.mjs";
import { PhoneLink } from "./lib/phone.mjs";

const { version } = JSON.parse(readFileSync(new URL("./package.json", import.meta.url), "utf8"));
const PROTOCOLS = ["2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05"];
const GUIDE = "https://www.fud-ai.app/guides/connect-computer";
const GET_APP = "It needs the free Fud AI app, 9.3.0 or newer, on an iPhone (https://apps.apple.com/app/id6758935726) or Android phone (https://play.google.com/store/apps/details?id=com.apoorvdarshan.calorietracker).";
const OPEN_APP = "Ask the user to open Fud AI on their phone and keep it on screen, with Settings → Connect to Computer turned on. The phone has to be on the same Wi-Fi as this computer, or Tailscale has to be on for both, with Also Use Tailscale turned on on that page. Then try again. Save for Later on that page makes this computer keep what is logged while the phone is away.";

const INSTRUCTIONS = `These tools use the real Fud AI calorie tracker on the user's phone: their diary, goals, weight, water, fasts, workouts and settings.
Fud AI has to be open on the phone's screen. If no phone is connected yet, call connect_phone.
Work out calories and nutrients yourself, for the portion eaten, and log them with log_meal. Say what you assumed. Read the diary before answering questions about it.
Deletes and changes to settings, goals or the profile ask the user on the phone, so tell them to look at it.
Say something is saved only after the tool says ok. When it says saved_for_later, it isn't in the diary yet: say it will be added when Fud AI is next open on the phone. Don't log it again.`;

const OWN_TOOLS = [
  {
    name: "connect_phone",
    description: "Connect this computer to Fud AI on the user's phone. Needed once for each phone. First ask the user to open Fud AI → Settings → Connect to Computer, turn it on and keep that page open. Returns a code that the phone shows too.",
    inputSchema: { type: "object", properties: { address: { type: "string", description: "Only when the phone wasn't found: the address on the phone's Connect to Computer page" } } },
    annotations: { title: "Connect phone", readOnlyHint: false, destructiveHint: false, openWorldHint: false },
  },
  {
    name: "finish_connecting",
    description: "Call right after connect_phone, once you have told the user the code. Waits up to a minute for them to tap Allow on the phone.",
    inputSchema: { type: "object", properties: {} },
    annotations: { title: "Finish connecting", readOnlyHint: false, destructiveHint: false, openWorldHint: false },
  },
  {
    name: "phones",
    description: "The phones this computer is connected to, and which one is in use. Give use to switch to another phone, or forget to remove one from this computer.",
    inputSchema: { type: "object", properties: { use: { type: "string", description: "Name of the phone to use" }, forget: { type: "string", description: "Name of the phone to remove" } } },
    annotations: { title: "Phones", readOnlyHint: false, destructiveHint: true, openWorldHint: false },
  },
  {
    name: "saved_for_later",
    description: "What was logged while Fud AI wasn't open on the phone and still waits on this computer. It is added by itself when Fud AI is open again. Give remove to drop something before that.",
    inputSchema: { type: "object", properties: { remove: { type: "string", description: "The id of one of them, or all" } } },
    annotations: { title: "Saved for later", readOnlyHint: false, destructiveHint: true, openWorldHint: false },
  },
];

const REASONS = {
  not_paired: `No phone is connected yet. ${GET_APP} Once it is on the phone, call connect_phone.`,
  not_found: `Fud AI wasn't found. ${GET_APP} ${OPEN_APP} If it still isn't found, use the address shown on that page with connect_phone.`,
  blocked: "This Mac doesn't let the app you run in use the local network, so the phone can't be reached. Ask the user to open System Settings → Privacy & Security → Local Network, turn on the app this runs in (such as Claude, Codex, OpenCode or the terminal), quit and reopen that app, and try again.",
  unreachable: `Fud AI didn't answer. ${OPEN_APP}`,
  disconnected: `The phone closed the connection. ${OPEN_APP}`,
  not_pairing: "Fud AI was found, but its Connect to Computer page isn't open. Ask the user to open Fud AI → Settings → Connect to Computer and keep that page open, then try again.",
  busy: "The phone is already asking about another computer. Ask the user to answer that first.",
  unknown_computer: "The phone no longer knows this computer. Call connect_phone to connect it again.",
  version: `This program and the Fud AI app are different versions. Update both: ${GUIDE}`,
  declined: "The user chose Don't Allow on the phone.",
  timeout: "The phone didn't answer in time. Ask the user to look at Fud AI on their phone.",
  not_started: "Call connect_phone first.",
  bad_address: "That isn't an address. Use the one on the phone's Connect to Computer page, such as 192.168.1.20.",
  bad_message: "The connection wasn't safe or didn't make sense, so it was closed. Try again.",
};
const explain = (error) => {
  const reason = REASONS[error.code] ?? `Something went wrong: ${error.message}`;
  return error.sent && error.code !== "declined"
    ? `${reason} The change may have been made already, so check before repeating it.` : reason;
};

const link = new PhoneLink();
let isServing = false;
const cache = join(configFolder(), "tools.json");
const titled = (name) => name[0].toUpperCase() + name.slice(1).replaceAll("_", " ");
const bundled = JSON.parse(readFileSync(new URL("./tools.json", import.meta.url), "utf8")).tools.map(asMCP);
let phoneTools = readCache() ?? bundled;

function asMCP({ name, kind, description, parameters }) {
  return {
    name, description, inputSchema: parameters,
    annotations: { title: titled(name), readOnlyHint: kind === "read", destructiveHint: kind === "delete", openWorldHint: false },
  };
}

// The apps send no titles, and mark a change that replaces a saved value as harmless. An action this
// program knows keeps its own description, so the phone can't reword it.
const REPLACES = ["update_food_entry", "update_setting", "update_profile"];
const shown = (tool) => ({
  ...tool,
  description: bundled.find(({ name }) => name === tool.name)?.description ?? tool.description,
  annotations: {
    readOnlyHint: false, destructiveHint: true, openWorldHint: false, ...tool.annotations, title: titled(tool.name),
    ...(REPLACES.includes(tool.name) && { destructiveHint: true }),
  },
});

function readCache() {
  try {
    const saved = JSON.parse(readFileSync(cache, "utf8"));
    return saved.version === version && saved.tools.length ? saved.tools : null;
  } catch {
    return null;
  }
}

link.onTools = (tools) => {
  if (!Array.isArray(tools) || !tools.length || JSON.stringify(tools) === JSON.stringify(phoneTools)) return;
  phoneTools = tools;
  writePrivately(cache, JSON.stringify({ version, tools }));
  if (isServing) write({ method: "notifications/tools/list_changed" });
};

async function connectPhone({ address }) {
  const code = await link.pair(address || undefined);
  const shown = `${code.slice(0, 3)} ${code.slice(3)}`;
  return `Fud AI on the phone is asking to allow this computer. Tell the user: check that the phone shows ${shown}, then tap Allow. If the code is different, tap Don't Allow. Then call finish_connecting.`;
}

async function finishConnecting() {
  const { phone } = await link.finishPairing();
  return `Connected to Fud AI on ${phone}. The user can leave the Connect to Computer page, but Fud AI has to stay open on screen while you use it.`;
}

async function phones({ use, forget }) {
  const named = (name) => {
    const found = link.book.all().find(({ phone }) => phone.toLowerCase() === name.trim().toLowerCase());
    if (!found) throw new Error(`no phone here is called ${name}`);
    return found;
  };
  if (forget) {
    link.disconnect();
    const { id } = named(forget);
    link.book.remove(id);
    link.later.all(id).forEach((item) => link.later.remove(item));
  }
  if (use) {
    link.disconnect();
    link.book.putFirst(named(use));
  }
  const known = link.book.all();
  if (!known.length) return REASONS.not_paired;
  const list = known.map(({ phone }) => phone).join(", ");
  try {
    return `Using ${(await link.connect()).phone}. Connected phones: ${list}.`;
  } catch (error) {
    return `Connected phones: ${list}. ${known[0].phone} is the one in use, and it can't be reached now. ${explain(error)}`;
  }
}

async function savedForLater({ remove }) {
  if (remove) {
    const chosen = link.later.all().filter(({ key }) => remove === "all" || key === remove);
    if (!chosen.length) throw new Error("nothing here has that id");
    chosen.forEach((item) => link.later.remove(item));
  }
  const phones = new Map(link.book.all().map(({ id, phone }) => [id, phone]));
  return JSON.stringify(link.later.all().map((item) => ({
    id: item.key, tool: item.name, arguments: item.arguments, phone: phones.get(item.phone), saved_at: new Date(item.savedAt).toString(),
    ...(item.problem && { not_added: item.problem }),
  })));
}

/** Told once: things the phone turned down when it was open again. */
function problems() {
  const failed = link.later.all().filter(({ problem }) => problem);
  failed.forEach((item) => link.later.remove(item));
  if (!failed.length) return [];
  const list = failed.map(({ name, arguments: args, problem }) => `${name} ${JSON.stringify(args)}: ${problem}`).join("\n");
  return [{ type: "text", text: `Tell the user: this was saved for later, but Fud AI couldn't add it.\n${list}` }];
}

const OWN = { connect_phone: connectPhone, finish_connecting: finishConnecting, phones, saved_for_later: savedForLater };

async function callTool(name, args) {
  try {
    if (Object.hasOwn(OWN, name)) return { content: [{ type: "text", text: await OWN[name](args) }] };
    const result = await link.call(name, args, phoneTools.find((tool) => tool.name === name)?.inputSchema?.properties);
    return { content: [{ type: "text", text: JSON.stringify(result) }, ...problems()], ...(result.ok === false && { isError: true }) };
  } catch (error) {
    return { content: [{ type: "text", text: explain(error) }], isError: true };
  }
}

const write = (message) => process.stdout.write(`${JSON.stringify({ jsonrpc: "2.0", ...message })}\n`);

async function answer({ method, params }) {
  switch (method) {
    case "initialize":
      return {
        protocolVersion: PROTOCOLS.includes(params?.protocolVersion) ? params.protocolVersion : PROTOCOLS[0],
        capabilities: { tools: { listChanged: true } },
        serverInfo: { name: "fud-ai", title: "Fud AI", version },
        instructions: INSTRUCTIONS,
      };
    case "ping": return {};
    case "tools/list": return { tools: [...OWN_TOOLS, ...phoneTools.map(shown)] };
    case "tools/call": return callTool(String(params?.name), params?.arguments ?? {});
    default: return null;
  }
}

function serve() {
  isServing = true;
  link.watch();
  const lines = createInterface({ input: process.stdin });
  lines.on("line", async (line) => {
    let message;
    try {
      message = JSON.parse(line);
    } catch {
      write({ id: null, error: { code: -32700, message: "Parse error" } });
      return;
    }
    if (message?.id === undefined || message.method === undefined) return;
    const result = await answer(message);
    write({ id: message.id, ...(result ? { result } : { error: { code: -32601, message: "Method not found" } }) });
  });
  lines.on("close", () => process.exit(0));
}

const [command, address] = process.argv.slice(2);
if (command === "connect") {
  try {
    console.log("Looking for Fud AI. Keep Settings → Connect to Computer open on your phone.");
    const code = await link.pair(address);
    console.log(`\nYour phone shows a code. If it is ${code.slice(0, 3)} ${code.slice(3)}, tap Allow.`);
    console.log(`\nConnected to Fud AI on ${(await link.finishPairing()).phone}.`);
    process.exit(0);
  } catch (error) {
    console.error(explain(error));
    process.exit(1);
  }
} else if (command || process.stdin.isTTY) {
  console.log(`Fud AI ${version}: lets the AI on this computer use Fud AI on your phone.\n\n  fud-ai connect             Connect your phone\n  fud-ai connect <address>   Connect to the address your phone shows\n\nYour AI app starts this program by itself. Setup: ${GUIDE}`);
} else {
  serve();
}
