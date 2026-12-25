// A pretend phone with sample data, for trying the computer program without the Fud AI app.
//   node plugins/fud-ai/server/test/demo-phone.mjs
// It knows only a few actions. The real app has them all.
import { readFileSync } from "node:fs";
import { createInterface } from "node:readline/promises";
import { fakePhone } from "./fake-phone.mjs";

const SUPPORTED = ["get_app_state", "get_food_entries", "log_meal", "log_water", "delete_food_entry"];
const all = JSON.parse(readFileSync(new URL("../tools.json", import.meta.url), "utf8")).tools;
const tools = all.filter(({ name }) => SUPPORTED.includes(name)).map(({ name, kind, description, parameters }) => ({
  name, description, inputSchema: parameters,
  annotations: { readOnlyHint: kind === "read", destructiveHint: kind === "delete", openWorldHint: false },
}));

const keyboard = createInterface({ input: process.stdin, output: process.stdout });
const allows = async (question) => /^y/i.test(await keyboard.question(`${question} Allow? (y/n) `));

let foods = [{ entry_id: "sample-1", name: "Oats with banana (sample)", calories: 350, protein_g: 12, carbs_g: 60, fat_g: 7 }];
let last = 1;
let water = 500;
const ML = { ml: 1, l: 1000, oz: 29.5735, cup: 240, glass: 250 };
const totals = () => Object.fromEntries(["calories", "protein_g", "carbs_g", "fat_g"].map((key) => [key, foods.reduce((sum, food) => sum + (Number(food[key]) || 0), 0)]));

const actions = {
  get_app_state: () => ({ sample_data: true, day_totals: totals(), goals: { calories: 2000, protein_g: 120, carbs_g: 220, fat_g: 65 }, water_ml: water }),
  get_food_entries: () => ({ sample_data: true, entries: foods }),
  log_meal: (args) => {
    const added = args.foods.map((food) => ({ entry_id: `sample-${++last}`, ...food }));
    foods.push(...added);
    return { entry_ids: added.map(({ entry_id }) => entry_id), day_totals: totals() };
  },
  log_water: (args) => ({ day_total_ml: (water += Math.round(args.amount * ML[args.unit])) }),
  delete_food_entry: async ({ entry_id }) => {
    if (!foods.some((food) => food.entry_id === entry_id)) return { ok: false, error: "not_found", message: "No food has that entry_id." };
    if (!(await allows(`Delete ${entry_id}?`))) return { ok: false, error: "declined", message: "The user chose Don't Allow." };
    foods = foods.filter((food) => food.entry_id !== entry_id);
    return { day_totals: totals() };
  },
};

const phone = await fakePhone({
  name: "Demo phone",
  tools,
  approve: () => allows(`${phone.names.at(-1)} wants to connect. Code: ${phone.codes.at(-1)}.`),
  onCall: async ({ name, arguments: args }) => {
    console.log(`${name} ${JSON.stringify(args)}`);
    return actions[name] ? { ok: true, ...(await actions[name](args ?? {})) } : { ok: false, error: "unsupported", message: "The demo phone can't do this." };
  },
});
console.log(`Demo phone is on. Tell your AI: "Connect to Fud AI at ${phone.address}". Press Ctrl-C to stop.`);
