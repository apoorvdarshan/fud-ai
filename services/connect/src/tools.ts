/**
 * The seven tools. Names, input fields and most of the wording come straight from the file the phones and the
 * computer program share, so they can't drift apart; only what is different on this server is changed here.
 */
import catalog from "../../../ios/calorietracker/Resources/SharedAI/computer_link_tools.json";
import { DAYS_KEPT } from "./days";
import { MOST_ENTRIES } from "./answers";
import type { Tool } from "./link";

export const READ = "diary:read";
export const WRITE = "diary:write";
export const SCOPES = [READ, WRITE];

type Schema = { [key: string]: unknown; type: "object"; properties: Record<string, unknown>; required?: string[] };

const day = { type: "string", description: "yyyy-MM-dd" };
const notes = { type: "array", items: { type: "string" }, description: "What to know about this answer, such as days that aren't available" };
const synced = { type: "string", description: "Only when the phone hasn't synced for over a day: when it last did, in UTC. Newer entries are missing." };
const kcal = { type: "number", description: "kcal" };
const macros = { protein_g: { type: "number" }, carbs_g: { type: "number" }, fat_g: { type: "number" } };

const shared = Object.fromEntries(catalog.tools.map((tool) => [tool.name, tool]));
const logMeal = shared.log_meal!.parameters as unknown as { properties: { foods: { items: { properties: { nutrients: { properties: Record<string, object> } } } } } };
const nutrientFields = logMeal.properties.foods.items.properties.nutrients.properties;
const nutrients = { type: "object", description: "Known amounts only, in the unit of each field", properties: nutrientFields, additionalProperties: false };

/** Refuses fields it doesn't know at every level, as the server does. */
function closed(value: unknown): unknown {
  if (Array.isArray(value)) return value.map(closed);
  if (typeof value !== "object" || value === null) return value;
  const copy = Object.fromEntries(Object.entries(value).map(([key, part]) => [key, closed(part)]));
  return copy.type === "object" && copy.properties ? { ...copy, additionalProperties: false } : copy;
}

function input(name: Tool, change: Record<string, Record<string, unknown>> = {}): Schema {
  const schema = closed(shared[name]!.parameters) as Schema;
  for (const [field, parts] of Object.entries(change)) schema.properties[field] = { ...(schema.properties[field] as object), ...parts };
  return schema;
}

function output(properties: Record<string, unknown>, optional: string[] = []): Schema {
  return {
    type: "object", properties: { ...properties, phone_last_synced: synced },
    required: Object.keys(properties).filter((key) => key !== "notes" && !optional.includes(key)), additionalProperties: false,
  };
}
function part(properties: Record<string, unknown>, required: string[]): Schema { return { type: "object", properties, required, additionalProperties: false }; }

const entry = part(
  { entry_id: { type: "string" }, name: { type: "string" }, meal: { type: "string" }, date: day, time: { type: "string", description: "HH:mm" }, calories: kcal, grams: { type: "number" }, ...macros, nutrients },
  ["entry_id", "name", "meal", "date", "time", "calories"],
);
const dayTotals = part({ calories: kcal, ...macros, calorie_goal: kcal }, ["calories"]);
const repeated = { type: "boolean", description: "True when the same call came again within a minute and nothing more was logged" };

interface Definition {
  name: Tool; title: string; description: string; inputSchema: Schema; outputSchema: Schema;
  scope: string; destructive: boolean; doing: string; done: string;
}

const wording = (name: Tool) => shared[name]!.description;
const LATER = " The change reaches the phone when Fud AI next syncs.";

const DEFINITIONS: Definition[] = [
  {
    name: "get_food_entries", title: "Read logged food", scope: READ, destructive: false, doing: "Reading your food diary", done: "Read your food diary",
    description: `Individual logged food items (name, meal, time, calories, macros and known nutrients) between two dates, newest first. Only the last ${DAYS_KEPT} days are available. Use for specific meals or dates, for macro breakdowns, and to find the entry_id of a food to change or delete. An amount that is missing isn't known, it is not zero.`,
    inputSchema: input("get_food_entries", { limit: { minimum: 1, description: `Most entries to return, up to ${MOST_ENTRIES}` } }),
    outputSchema: output({ from: day, to: day, today: day, total_entries: { type: "integer" }, entries: { type: "array", items: entry }, notes }),
  },
  {
    name: "get_nutrition_totals", title: "Read nutrition totals", scope: READ, destructive: false, doing: "Adding up your nutrition", done: "Added up your nutrition",
    description: `${wording("get_nutrition_totals")} Only the last ${DAYS_KEPT} days are available.`,
    inputSchema: input("get_nutrition_totals"),
    outputSchema: output({
      from: day, to: day, today: day,
      current_goals: part({ calories: kcal, ...macros, nutrients }, ["nutrients"]),
      days_with_food: { type: "integer" },
      average_per_day_with_food: { ...part({ calories: kcal, ...macros, nutrients }, ["calories", "nutrients"]), description: "Each amount is averaged over the days it is known for" },
      average_leaves_out_today: { type: "boolean" },
      days: { type: "array", items: part({ date: day, foods: { type: "integer", description: "How many foods were logged" }, calories: kcal, ...macros, nutrients }, ["date", "foods", "calories"]) },
      notes,
    }, ["average_per_day_with_food", "average_leaves_out_today"]),
  },
  {
    name: "get_water_history", title: "Read logged water", scope: READ, destructive: false, doing: "Reading your water log", done: "Read your water log",
    description: `${wording("get_water_history")} Only the last ${DAYS_KEPT} days are available.`,
    inputSchema: input("get_water_history"),
    outputSchema: output({
      from: day, to: day, today: day, tracking_on: { type: "boolean" }, goal_ml: { type: "number" }, days_goal_reached: { type: "integer" },
      days_with_water: { type: "integer" }, average_ml: { type: "number" }, average_leaves_out_today: { type: "boolean" },
      days: { type: "array", items: part({ date: day, ml: { type: "number" }, goal_reached: { type: "boolean" } }, ["date", "ml"]) }, notes,
    }, ["goal_ml", "days_goal_reached", "average_ml", "average_leaves_out_today"]),
  },
  {
    name: "log_meal", title: "Log food", scope: WRITE, destructive: false, doing: "Logging your food", done: "Logged your food",
    description: wording("log_meal") + LATER,
    inputSchema: input("log_meal", { date: { description: `yyyy-MM-dd, today or one of the ${DAYS_KEPT - 1} days before. Default today.` } }),
    outputSchema: output({
      entry_ids: { type: "array", items: { type: "string" }, description: "One for each food, in the same order" }, meal: { type: "string" }, date: day,
      time: { type: "string", description: "HH:mm" }, day_totals: dayTotals, already_logged: repeated,
    }, ["already_logged"]),
  },
  {
    name: "update_food_entry", title: "Change logged food", scope: WRITE, destructive: true, doing: "Changing your food", done: "Changed your food",
    description: wording("update_food_entry") + LATER,
    inputSchema: input("update_food_entry", {
      servings: { description: "Multiplier for the whole entry, above 0 and up to 20" },
      date: { description: `yyyy-MM-dd, today or one of the ${DAYS_KEPT - 1} days before` },
    }),
    outputSchema: output({ entry, day_totals: dayTotals }),
  },
  {
    name: "delete_food_entry", title: "Delete logged food", scope: WRITE, destructive: true, doing: "Deleting the food", done: "Deleted the food",
    description: wording("delete_food_entry") + LATER,
    inputSchema: input("delete_food_entry"),
    outputSchema: output({ deleted_entry_id: { type: "string" }, name: { type: "string" }, date: day, day_totals: dayTotals }),
  },
  {
    name: "log_water", title: "Log water", scope: WRITE, destructive: false, doing: "Logging your water", done: "Logged your water",
    description: wording("log_water") + LATER,
    inputSchema: input("log_water", { amount: { exclusiveMinimum: 0 }, unit: { description: "A cup is 240 ml, a glass 250 ml, an oz one US fluid ounce" } }),
    outputSchema: output({ ml: { type: "number" }, date: day, day_total_ml: { type: "number" }, goal_ml: { type: "number" }, already_logged: repeated }, ["goal_ml", "already_logged"]),
  },
];

/** As `tools/list` gives them. */
export const TOOLS = DEFINITIONS.map(({ name, title, description, inputSchema, outputSchema, scope, destructive, doing, done }) => {
  const securitySchemes = [{ type: "oauth2", scopes: [scope] }];
  return {
    name, title, description, inputSchema, outputSchema, securitySchemes,
    annotations: { title, readOnlyHint: scope === READ, destructiveHint: destructive, openWorldHint: false },
    _meta: { securitySchemes, "openai/toolInvocation/invoking": doing, "openai/toolInvocation/invoked": done },
  };
});

export const SCOPE_OF: ReadonlyMap<string, string> = new Map(DEFINITIONS.map(({ name, scope }) => [name, scope]));
