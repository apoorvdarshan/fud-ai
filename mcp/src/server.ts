import { McpServer } from "@modelcontextprotocol/server";
import * as z from "zod/v4";
import foodList from "../../ios/calorietracker/Resources/ReferenceFoods/reference_foods.tsv";
import { CARD_HTML, CARD_TYPE, CARD_URI } from "./card";
import { readFoods } from "./foods";
import { appLink, APP_ORIGIN, MAX_AMOUNT, MAX_FOODS, MAX_NAME, mealLink, MEAL_TYPES, total } from "./meal";
import { mealCode } from "./qr";

// Read while the Worker starts, so no request waits for it or pays its CPU time.
const search = readFoods(foodList);

const amount = (about: string) => z.number().min(0).max(MAX_AMOUNT).describe(about);
const nutrition = {
  calories: amount("Calories (kcal) in the whole portion"),
  protein: amount("Protein in grams"),
  carbs: amount("Total carbohydrates in grams"),
  fat: amount("Total fat in grams"),
};
const food = z.object({
  name: z.string().trim().min(1).max(MAX_NAME).describe("Short food name in the person's language, for example \"Grilled chicken breast\""),
  grams: amount("Weight of the portion in grams").optional(),
  ...nutrition,
  fiber: amount("Fiber in grams").optional(),
  sugar: amount("Sugar in grams").optional(),
  saturated_fat: amount("Saturated fat in grams").optional(),
  sodium_mg: amount("Sodium in milligrams").optional(),
});
const mealType = z.enum(MEAL_TYPES);

// Both actions only calculate an answer: nothing is saved, sent on, or changed.
const annotations = { readOnlyHint: true, destructiveHint: false, idempotentHint: true, openWorldHint: false };

export function createServer(origin: string): McpServer {
  const server = new McpServer({
    name: "fud-ai",
    title: "Fud AI",
    version: "1.0.0",
    description: "Turn a meal from your chat into an entry for the Fud AI calorie tracker.",
    websiteUrl: APP_ORIGIN,
    icons: [{ src: `${APP_ORIGIN}/assets/fud-app-icon-180.png`, mimeType: "image/png", sizes: ["180x180"] }],
  }, {
    instructions: "Fud AI is a calorie tracker app for iPhone and Android. When the person wants to log food in it, work out each food's portion and nutrition from their words or photo, then call create_meal_link. The meal is saved only after they open the link and confirm it in the app, so never say it is already logged. This connection can't read their diary.",
  });

  server.registerTool("search_foods", {
    title: "Look up a food",
    description: "Look up calories, protein, carbs, fat, fiber and sugar for a plain food such as \"rice white cooked\" or \"egg boiled\". Uses USDA FoodData Central, in English. It has no brands or restaurant meals: use the label or your own estimate for those. Returns the closest foods, so choose the one that matches how the food was prepared, or use your own estimate when none does.",
    inputSchema: z.object({
      query: z.string().trim().min(2).max(100).describe("One food in English, with how it was prepared, for example \"chicken breast roasted\""),
      grams: z.number().positive().max(10_000).default(100).describe("Portion weight. The amounts returned are for this weight."),
    }),
    outputSchema: z.object({
      foods: z.array(z.object({
        name: z.string(), grams: z.number(), calories: z.number(), protein: z.number(), carbs: z.number(), fat: z.number(),
        fiber: z.number().optional(), sugar: z.number().optional(), saturated_fat: z.number().optional(),
      })),
      source: z.string(),
    }),
    annotations,
    _meta: { "openai/toolInvocation/invoking": "Looking up the food", "openai/toolInvocation/invoked": "Food looked up" },
  }, async ({ query, grams }) => {
    const foods = search(query, grams, 8);
    const text = foods.length
      ? foods.map((found) => `${found.name}: ${found.calories} kcal, ${found.protein} g protein, ${found.carbs} g carbs, ${found.fat} g fat (${found.grams} g)`).join("\n")
      : `No plain food matches "${query}". Try fewer or simpler English words, or use your own estimate.`;
    return { content: [{ type: "text", text }], structuredContent: { foods, source: "USDA FoodData Central, SR Legacy" } };
  });

  server.registerTool("create_meal_link", {
    title: "Make a Fud AI meal link",
    description: "Make a link that opens a meal in the Fud AI app, ready to add to the food diary. Use it when the person wants to log or track what they ate in Fud AI. Give every food its nutrition for the portion eaten, not per 100 g. The person checks the meal in the app and confirms it there. Always include the link in your reply, exactly as returned.",
    inputSchema: z.object({
      foods: z.array(food).min(1).max(MAX_FOODS).describe("What they ate. Each food becomes its own diary entry, so give a mixed dish as one food."),
      meal_type: mealType.optional().describe("Only when the person said which meal it was. The app picks one from the time of day otherwise."),
    }),
    outputSchema: z.object({
      url: z.string(),
      foods: z.array(food),
      total: z.object(nutrition),
      meal_type: mealType.optional(),
    }),
    annotations,
    _meta: {
      ui: { resourceUri: CARD_URI },
      "openai/toolInvocation/invoking": "Preparing your meal",
      "openai/toolInvocation/invoked": "Meal ready",
    },
  }, async ({ foods, meal_type }) => {
    const meal = { foods, mealType: meal_type };
    const url = mealLink(meal, origin);
    const direct = appLink(meal);
    const sum = total(foods);
    const code = mealCode(meal, origin);
    return {
      content: [{
        type: "text",
        text: `${sum.calories} kcal, ${sum.protein} g protein, ${sum.carbs} g carbs, ${sum.fat} g fat.\n\n[Add to Fud AI](${url})\n\nIt is not logged yet: the person opens this link and confirms the meal in the app.`,
      }],
      structuredContent: { url, foods, total: sum, ...(meal_type && { meal_type }) },
      // Only the card reads these.
      _meta: { "fud-ai/appLink": direct, ...(code && { "fud-ai/qr": code }) },
    };
  });

  server.registerResource("meal-card", CARD_URI, { title: "Fud AI meal card", mimeType: CARD_TYPE }, async () => ({
    contents: [{
      uri: CARD_URI,
      mimeType: CARD_TYPE,
      text: CARD_HTML,
      _meta: {
        ui: { csp: { connectDomains: [], resourceDomains: [] }, prefersBorder: true },
        "openai/widgetCSP": { connect_domains: [], resource_domains: [], redirect_domains: [APP_ORIGIN, origin] },
        "openai/widgetDescription": "Shows the meal with its calories and a button or code that opens it in Fud AI. Don't repeat the numbers.",
      },
    }],
  }));
  return server;
}
