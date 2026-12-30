/** Checks a change ChatGPT asks for, by the same limits as the phone (ComputerLinkActions), and makes it ready for the phone. */
import { isDay, addDays, loggedTime, minutesOf } from "./days";
import {
  MACROS, MEALS, NUTRIENTS, milliliters, rounded,
  type Amounts, type Change, type Diary, type FoodUpdate, type NewFood,
} from "./diary";

/** Something to tell ChatGPT in plain words. The text is ours and never repeats what was sent, except a field's name. */
export class Refusal extends Error {}

type Fields = Record<string, unknown>;

/** The arguments without the empty ones. An unknown one is refused, so nothing is dropped silently. */
export function given(value: unknown, allowed: readonly string[], where = ""): Fields {
  if (typeof value !== "object" || value === null || Array.isArray(value)) throw new Refusal(`${where || "The arguments"} must be an object.`);
  const entries = Object.entries(value).filter(([, part]) => part !== undefined && part !== null);
  if (entries.some(([key]) => !allowed.includes(key))) throw new Refusal(`${where ? `${where}: only` : "Only"} these fields are known: ${allowed.join(", ")}.`);
  return Object.fromEntries(entries);
}

function number(value: unknown, label: string, low: number, high: number, above = false): number {
  if (typeof value !== "number" || !Number.isFinite(value) || value < low || value > high || (above && value === low)) {
    throw new Refusal(`${label} must be a number ${above ? "above" : "from"} ${low} ${above ? "and up to" : "to"} ${high}.`);
  }
  return value;
}

function name(value: unknown, label: string): string {
  const text = typeof value === "string" ? value.replace(/\p{Cc}+/gu, " ").trim() : "";
  if (!text) throw new Refusal(`${label} must be a text.`);
  return [...text].slice(0, 120).join("");
}

function meal(value: unknown): string | undefined {
  if (value === undefined) return undefined;
  if (typeof value !== "string" || !(MEALS as readonly string[]).includes(value)) throw new Refusal("meal must be breakfast, lunch, dinner or snack.");
  return value;
}

function time(value: unknown): string | undefined {
  if (value === undefined) return undefined;
  if (minutesOf(value) === null) throw new Refusal("time must be HH:mm, 24-hour.");
  return value as string;
}

function date(value: unknown, diary: Diary, first = diary.firstDay): string | undefined {
  if (value === undefined) return undefined;
  if (!isDay(value)) throw new Refusal("date must be yyyy-MM-dd.");
  if (value > diary.today) throw new Refusal(`date can't be after today, ${diary.today}. Food for later days can only be planned in the Fud AI app.`);
  if (value < first) throw new Refusal(`date can't be before ${first}.`);
  return value;
}

function nutrients(value: unknown, where: string): Amounts | undefined {
  if (value === undefined) return undefined;
  const values = given(value, [...NUTRIENTS], where);
  const read = Object.fromEntries(Object.entries(values).map(([key, amount]) => [key, rounded(number(amount, `${where}.${key}`, 0, 100_000))]));
  return Object.keys(read).length ? read : undefined;
}

function isOneEmoji(value: unknown): value is string {
  return typeof value === "string" && value.length <= 32 && [...new Intl.Segmenter().segment(value)].length === 1;
}

function newFood(value: unknown, index: number): NewFood {
  const where = `foods[${index}]`;
  const food = given(value, ["name", "calories", ...MACROS, "grams", "emoji", "nutrients"], where);
  const more = nutrients(food.nutrients, `${where}.nutrients`);
  return {
    name: name(food.name, `${where}.name`),
    calories: Math.round(number(food.calories, `${where}.calories`, 0, 10_000)),
    protein_g: rounded(number(food.protein_g, `${where}.protein_g`, 0, 1000)),
    carbs_g: rounded(number(food.carbs_g, `${where}.carbs_g`, 0, 1000)),
    fat_g: rounded(number(food.fat_g, `${where}.fat_g`, 0, 1000)),
    ...(food.grams === undefined ? {} : { grams: Math.max(0.01, rounded(number(food.grams, `${where}.grams`, 0, 10_000, true))) }),
    // The phone picks its own when this isn't one emoji.
    ...(isOneEmoji(food.emoji) ? { emoji: food.emoji } : {}),
    ...(more ? { nutrients: more } : {}),
  };
}

export function readChange(tool: Change["name"], raw: unknown, diary: Diary, now: number): Change {
  const at = `${new Date(now).toISOString().slice(0, 19)}Z`;
  switch (tool) {
    case "log_meal": {
      const args = given(raw, ["foods", "meal", "date", "time"]);
      if (!Array.isArray(args.foods) || args.foods.length < 1 || args.foods.length > 20) throw new Refusal("Give 1 to 20 foods.");
      const foods = args.foods.map(newFood), chosen = meal(args.meal), day = date(args.date, diary) ?? diary.today;
      return {
        name: tool, at,
        arguments: {
          foods, ...(chosen ? { meal: chosen } : {}), date: day, time: loggedTime(diary.moment, day, time(args.time)),
          entry_ids: foods.map(() => crypto.randomUUID()),
        },
      };
    }
    case "update_food_entry": {
      const args = given(raw, ["entry_id", "name", "calories", ...MACROS, "nutrients", "servings", "meal", "date", "time"]);
      const change: FoodUpdate = { entry_id: entry(args.entry_id, diary) };
      if (args.name !== undefined) change.name = name(args.name, "name");
      if (args.calories !== undefined) change.calories = Math.round(number(args.calories, "calories", 0, 10_000));
      for (const macro of MACROS) if (args[macro] !== undefined) change[macro] = rounded(number(args[macro], macro, 0, 1000));
      const more = nutrients(args.nutrients, "nutrients");
      if (more) change.nutrients = more;
      if (args.servings !== undefined) change.servings = number(args.servings, "servings", 0, 20, true);
      const chosen = meal(args.meal), day = date(args.date, diary), clock = time(args.time);
      if (chosen) change.meal = chosen;
      if (day) change.date = day;
      if (clock) change.time = clock;
      if (Object.keys(change).length === 1) throw new Refusal("Give at least one field to change.");
      return { name: tool, at, arguments: change };
    }
    case "delete_food_entry":
      return { name: tool, at, arguments: { entry_id: entry(given(raw, ["entry_id"]).entry_id, diary) } };
    case "log_water": {
      const args = given(raw, ["amount", "unit", "date"]);
      if (!diary.state.water) throw new Refusal("Water tracking is off in Fud AI. It can be turned on in the app's Settings.");
      const ml = typeof args.amount === "number" && typeof args.unit === "string" ? milliliters(args.amount, args.unit) : null;
      if (ml === null || ml > 10_000) throw new Refusal("Give a positive amount with unit ml, l, oz, cup or glass, up to 10 liters.");
      const day = date(args.date, diary, addDays(diary.today, -1)) ?? diary.today;
      return {
        name: tool, at,
        arguments: { amount: args.amount as number, unit: args.unit as string, date: day, time: loggedTime(diary.moment, day, undefined), entry_id: crypto.randomUUID() },
      };
    }
  }
}

function entry(value: unknown, diary: Diary): string {
  const id = typeof value === "string" ? value.trim().toLowerCase() : "";
  if (!diary.find(id)) throw new Refusal("No logged food has that entry_id. Get the ids from get_food_entries.");
  return id;
}

/** The same call always gives the same text, whatever order its fields came in. */
export function sameCall(value: unknown): string {
  if (Array.isArray(value)) return `[${value.map(sameCall).join()}]`;
  if (typeof value !== "object" || value === null) return JSON.stringify(value) ?? "null";
  return `{${Object.entries(value).filter(([, part]) => part !== undefined && part !== null).sort(([a], [b]) => (a < b ? -1 : 1))
    .map(([key, part]) => `${JSON.stringify(key)}:${sameCall(part)}`).join()}}`;
}
