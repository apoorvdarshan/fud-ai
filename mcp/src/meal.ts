/** One food as the person's AI chat described it. Grams, except calories (kcal) and sodium (mg). */
export interface Food {
  name: string;
  grams?: number | undefined;
  calories: number;
  protein: number;
  carbs: number;
  fat: number;
  fiber?: number | undefined;
  sugar?: number | undefined;
  saturated_fat?: number | undefined;
  sodium_mg?: number | undefined;
}
export const MEAL_TYPES = ["breakfast", "lunch", "dinner", "snack", "other"] as const;
export type MealType = (typeof MEAL_TYPES)[number];
export interface Meal { foods: Food[]; mealType?: MealType | undefined; }

export const MAX_FOODS = 20;
export const MAX_NAME = 120;
export const MAX_AMOUNT = 100_000;
export const APP_ORIGIN = "https://www.fud-ai.app";

/**
 * The amounts in a link, each written as a number and a unit: "150g,248kcal,46.5P,0C,5.4F".
 * AI chats often retype a link instead of copying it. Plain words and numbers survive that
 * where an encoded blob would not, and the person can see what the link adds.
 */
const UNITS = [
  ["grams", "g"], ["calories", "kcal"], ["protein", "P"], ["carbs", "C"], ["fat", "F"],
  ["fiber", "fiber"], ["sugar", "sugar"], ["saturated_fat", "satfat"], ["sodium_mg", "sodium"],
] as const satisfies readonly (readonly [Exclude<keyof Food, "name">, string])[];
const AMOUNT = /^(\d+(?:\.\d+)?) ?([a-z]+)$/i;

const tidy = (value: number) => Math.round(value * 10) / 10;

/** A link holding the meal itself. Nothing is stored, so it never expires. */
export function mealLink(meal: Meal, origin: string): string {
  const foods = meal.foods.map((food) => {
    const amounts = UNITS.flatMap(([key, unit]) => {
      const value = food[key];
      return value === undefined ? [] : [`${key === "calories" ? Math.round(value) : tidy(value)}${unit}`];
    });
    return `f=${[encodeName(food.name), ...amounts].join(",")}`;
  });
  return `${origin}/add?${[...foods, ...(meal.mealType ? [`meal=${meal.mealType}`] : [])].join("&")}`;
}

/** Reads a link made by `mealLink`, or written by hand by an AI chat. Null when any food is unreadable. */
export function readMealLink(url: URL): Meal | null {
  const written = url.searchParams.getAll("f");
  if (written.length < 1 || written.length > MAX_FOODS) return null;
  const foods: Food[] = [];
  for (const text of written) {
    const food = readFood(text);
    if (!food) return null;
    foods.push(food);
  }
  const mealType = MEAL_TYPES.find((type) => type === url.searchParams.get("meal")?.trim().toLowerCase());
  return { foods, mealType };
}

function readFood(text: string): Food | null {
  const parts = text.split(",").map((part) => part.trim());
  const amounts: Partial<Record<Exclude<keyof Food, "name">, number>> = {};
  // Amounts are read from the end, so a food name can contain commas.
  while (parts.length > 1) {
    const match = AMOUNT.exec(parts.at(-1)!);
    const key = match && UNITS.find(([, unit]) => unit.toLowerCase() === match[2]!.toLowerCase())?.[0];
    if (!key || amounts[key] !== undefined) break;
    const value = Number(match[1]);
    if (value > MAX_AMOUNT) return null;
    amounts[key] = value;
    parts.pop();
  }
  const name = parts.join(", ").trim();
  const { calories, protein, carbs, fat, ...rest } = amounts;
  if (!name || name.length > MAX_NAME) return null;
  if (calories === undefined || protein === undefined || carbs === undefined || fat === undefined) return null;
  return { name, calories, protein, carbs, fat, ...rest };
}

/** The link both apps already open: they show the meal and add it only after the person confirms. */
export function appLink(meal: Meal): string {
  const payload = {
    v: 1,
    meals: meal.foods.map((food) => ({
      name: food.name,
      calories: Math.round(food.calories),
      protein: tidy(food.protein),
      carbs: tidy(food.carbs),
      fat: tidy(food.fat),
      ...(meal.mealType && { mealType: meal.mealType }),
      ...(food.grams && { servingSizeGrams: tidy(food.grams) }),
      ...(food.fiber !== undefined && { fiber: tidy(food.fiber) }),
      ...(food.sugar !== undefined && { sugar: tidy(food.sugar) }),
      ...(food.saturated_fat !== undefined && { saturatedFat: tidy(food.saturated_fat) }),
      ...(food.sodium_mg !== undefined && { sodium: tidy(food.sodium_mg) }),
    })),
  };
  return `${APP_ORIGIN}/add-meal?d=${base64url(new TextEncoder().encode(JSON.stringify(payload)))}`;
}

export function total(foods: readonly Food[]) {
  const sum = (key: "calories" | "protein" | "carbs" | "fat") => foods.reduce((all, food) => all + food[key], 0);
  return { calories: Math.round(sum("calories")), protein: tidy(sum("protein")), carbs: tidy(sum("carbs")), fat: tidy(sum("fat")) };
}

/** Also escapes the characters that end a link early in Markdown or in chat apps. */
function encodeName(name: string): string {
  return encodeURIComponent(name)
    .replace(/%20/g, "+")
    .replace(/[!'()*~]/g, (char) => `%${char.charCodeAt(0).toString(16).toUpperCase()}`);
}

function base64url(bytes: Uint8Array): string {
  return btoa(Array.from(bytes, (byte) => String.fromCharCode(byte)).join(""))
    .replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}
