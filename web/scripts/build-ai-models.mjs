// Writes ai-models/v1.json: the model lists the phone apps and the computer version download once
// a day, so a retired model can be replaced without an app update. Edit the two source files, never
// the output, and raise `revision` with every change (docs/ai-provider-refresh.md).
import { mkdir, readFile, writeFile } from "node:fs/promises";
import { fileURLToPath } from "node:url";

const repo = new URL("../../", import.meta.url);
export const catalogURL = new URL("ios/calorietracker/Resources/SharedAI/ai_provider_catalog.json", repo);
export const computerURL = new URL("computer/crates/ai/assets/extra_models.json", repo);

// Where a key is sent and what a provider is called ship only inside the apps.
const PRIVATE = ["baseURL", "keyName"];
// These run on the user's own hardware or server.
const LOCAL = /\((On-Device|Local|OpenAI-compatible)\)$/;
const MODEL = /^(?!.*(?:\.\.|\/\/))[A-Za-z0-9][A-Za-z0-9._:/@-]{0,119}$/;
const EFFORTS = ["none", "minimal", "low", "medium", "high", "xhigh", "max"];

function check(entry) {
  const fail = (reason) => { throw new Error(`${entry.id}: ${reason}`); };
  const lists = ["photoModels", "textModels", "models"].map((key) => entry[key] ?? []);
  const offered = new Set(lists.flat());
  for (const list of lists) {
    if (new Set(list).size !== list.length) fail("a model is listed twice");
    for (const model of list) if (!MODEL.test(model)) fail(`not a model name: ${model}`);
  }
  if (!offered.size) fail("no models");
  for (const key of ["replacements", "photoReplacements", "textReplacements"]) {
    for (const [removed, model] of Object.entries(entry[key] ?? {})) {
      if (offered.has(removed) && key === "replacements") fail(`${removed} is offered and replaced`);
      if (!offered.has(model)) fail(`${removed} becomes ${model}, which isn't offered`);
    }
  }
  for (const effort of Object.values(entry.reasoningEffort ?? {})) if (!EFFORTS.includes(effort)) fail(`unknown effort ${effort}`);
  return entry;
}

export function published(catalog, computer) {
  if (!Number.isInteger(catalog.revision) || catalog.revision < 2026122701 || catalog.revision > 2147483647) {
    throw new Error("revision must be the date and a number, such as 2026122701");
  }
  const online = (entries) => entries.filter(({ id }) => !LOCAL.test(id)).map((entry) =>
    check(Object.fromEntries(Object.entries(entry).filter(([key]) => !PRIVATE.includes(key)))));
  return {
    revision: catalog.revision,
    chat: online(catalog.chat),
    speech: online(catalog.speech),
    computer: online(computer.services),
  };
}

export async function build() {
  const [catalog, computer] = await Promise.all(
    [catalogURL, computerURL].map(async (url) => JSON.parse(await readFile(url, "utf8"))));
  return published(catalog, computer);
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const folder = new URL("../ai-models/", import.meta.url);
  await mkdir(folder, { recursive: true });
  const text = JSON.stringify(await build());
  await writeFile(new URL("v1.json", folder), text);
  console.log(`ai-models/v1.json: ${text.length} bytes`);
}
