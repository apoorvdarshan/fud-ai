/** The plain contents of shared/chatgpt-link/README.md, and what a waiting change does to them. */
import catalog from "../../../ios/calorietracker/Resources/SharedAI/computer_link_tools.json";
import { DAYS_KEPT, addDays, diaryMoment, knownTimeZone, minutesOf, type Moment } from "./days";

export const NUTRIENTS: ReadonlySet<string> = new Set([...catalog.nutrients.fields, ...catalog.nutrients.supplemental]);
export const MEALS = ["breakfast", "lunch", "dinner", "snack"] as const;
export const MACROS = ["protein_g", "carbs_g", "fat_g"] as const;
export type Macro = (typeof MACROS)[number];
export type Amounts = Record<string, number>;

export interface Food {
  id: string; name: string; meal: string; time: string; calories: number;
  grams?: number; protein_g?: number; carbs_g?: number; fat_g?: number;
  nutrients: Amounts;
}
export interface Day { foods: Food[]; water_ml?: number }
export interface State {
  time_zone: string; day_start_minutes: number; writes: boolean;
  goals: { calories?: number; protein_g?: number; carbs_g?: number; fat_g?: number; nutrients: Amounts };
  water?: { goal_ml?: number };
}

/** A change waiting for the phone. Its arguments were checked before it was stored. */
export type Change = { at: string } & (
  | { name: "log_meal"; arguments: LoggedMeal }
  | { name: "update_food_entry"; arguments: FoodUpdate }
  | { name: "delete_food_entry"; arguments: { entry_id: string } }
  | { name: "log_water"; arguments: { amount: number; unit: string; date: string; time: string; entry_id: string } }
);
export interface NewFood { name: string; calories: number; protein_g: number; carbs_g: number; fat_g: number; grams?: number; emoji?: string; nutrients?: Amounts }
export interface LoggedMeal { foods: NewFood[]; meal?: string; date: string; time: string; entry_ids: string[] }
export interface FoodUpdate {
  entry_id: string; name?: string; calories?: number; protein_g?: number; carbs_g?: number; fat_g?: number;
  nutrients?: Amounts; servings?: number; meal?: string; date?: string; time?: string;
}

export function rounded(value: number, digits = 2): number {
  const scale = 10 ** digits;
  return Math.round((value + Number.EPSILON) * scale) / scale;
}

// MARK: Reading what the phone sent. A part that isn't as agreed is left out.

type Fields = Record<string, unknown>;
function fields(value: unknown): Fields { return typeof value === "object" && value !== null && !Array.isArray(value) ? value as Fields : {}; }
function amount(value: unknown): number | undefined { return typeof value === "number" && Number.isFinite(value) && value >= 0 ? value : undefined; }
function amounts(value: unknown): Amounts {
  return Object.fromEntries(Object.entries(fields(value)).filter((entry): entry is [string, number] => NUTRIENTS.has(entry[0]) && amount(entry[1]) !== undefined));
}
/** Leaves out what isn't known, so it can't be taken for zero. */
function known<T extends object>(value: T): T {
  return Object.fromEntries(Object.entries(value).filter(([, part]) => part !== undefined)) as T;
}

export function readDay(value: unknown): Day {
  const { foods, water_ml } = fields(value);
  const read = (Array.isArray(foods) ? foods : []).map(fields).flatMap((food): Food[] => {
    if (typeof food.id !== "string" || typeof food.name !== "string") return [];
    return [known({
      id: food.id.toLowerCase(), name: food.name, meal: typeof food.meal === "string" ? food.meal : "other",
      time: minutesOf(food.time) === null ? "12:00" : food.time as string, calories: amount(food.calories) ?? 0,
      grams: amount(food.grams), protein_g: amount(food.protein_g), carbs_g: amount(food.carbs_g), fat_g: amount(food.fat_g),
      nutrients: amounts(food.nutrients),
    })];
  });
  return known({ foods: read, water_ml: amount(water_ml) });
}

export function readState(value: unknown): State {
  const state = fields(value), goals = fields(state.goals);
  return known({
    time_zone: knownTimeZone(state.time_zone), day_start_minutes: amount(state.day_start_minutes) ?? 0, writes: state.writes === true,
    goals: known({
      calories: amount(goals.calories), protein_g: amount(goals.protein_g), carbs_g: amount(goals.carbs_g), fat_g: amount(goals.fat_g),
      nutrients: amounts(goals.nutrients),
    }),
    water: state.water === undefined ? undefined : known({ goal_ml: amount(fields(state.water).goal_ml) }),
  });
}

/** The copy with the waiting changes on top, as ChatGPT sees it. */
export class Diary {
  readonly moment: Moment;
  readonly firstDay: string;

  constructor(readonly state: State, readonly days: Map<string, Day>, now: number) {
    this.moment = diaryMoment(now, state.time_zone, state.day_start_minutes);
    this.firstDay = addDays(this.moment.today, 1 - DAYS_KEPT);
  }

  get today(): string { return this.moment.today; }
  day(date: string): Day { return this.days.get(date) ?? { foods: [] }; }

  find(id: string): { date: string; food: Food } | null {
    for (const [date, day] of this.days) {
      const food = day.foods.find((food) => food.id === id);
      if (food) return { date, food };
    }
    return null;
  }

  /** The days between the two that the diary has something for, oldest first. */
  between(from: string, to: string): [string, Day][] {
    return [...this.days].filter(([date]) => date >= from && date <= to).sort(([a], [b]) => (a < b ? -1 : 1));
  }

  /** Does to the copy what the phone will do to the diary. Returns the days it touched. */
  apply(change: Change): Set<string> {
    const touched = new Set<string>();
    switch (change.name) {
      case "log_meal": {
        const { foods, meal, date, time, entry_ids } = change.arguments;
        foods.forEach(({ emoji: _, ...food }, index) => {
          const id = entry_ids[index];
          if (!id || this.find(id)) return;
          this.add(date, { ...food, id, meal: meal ?? mealAt(time), time, nutrients: food.nutrients ?? {} });
          touched.add(date);
        });
        break;
      }
      case "update_food_entry": {
        const found = this.find(change.arguments.entry_id);
        if (!found) break;
        const date = change.arguments.date ?? found.date;
        this.remove(found.date, found.food.id);
        this.add(date, updated(found.food, change.arguments));
        touched.add(found.date).add(date);
        break;
      }
      case "delete_food_entry": {
        const found = this.find(change.arguments.entry_id);
        if (!found) break;
        this.remove(found.date, found.food.id);
        touched.add(found.date);
        break;
      }
      case "log_water": {
        const { amount, unit, date } = change.arguments;
        const day = this.day(date);
        this.days.set(date, { ...day, water_ml: (day.water_ml ?? 0) + (milliliters(amount, unit) ?? 0) });
        touched.add(date);
      }
    }
    return touched;
  }

  private add(date: string, food: Food): void {
    const day = this.day(date);
    this.days.set(date, { ...day, foods: [...day.foods, food].sort((a, b) => (a.time < b.time ? -1 : a.time > b.time ? 1 : 0)) });
  }
  private remove(date: string, id: string): void {
    const day = this.day(date);
    this.days.set(date, { ...day, foods: day.foods.filter((food) => food.id !== id) });
  }
}

/** servings multiplies the whole entry first; the numbers that were given then replace the result. */
export function updated(food: Food, change: FoodUpdate): Food {
  const { servings = 1 } = change;
  const times = (value: number | undefined) => (value === undefined ? undefined : rounded(value * servings));
  return known({
    ...food,
    name: change.name ?? food.name, meal: change.meal ?? food.meal, time: change.time ?? food.time,
    calories: change.calories ?? Math.round(food.calories * servings),
    grams: times(food.grams),
    protein_g: change.protein_g ?? times(food.protein_g), carbs_g: change.carbs_g ?? times(food.carbs_g), fat_g: change.fat_g ?? times(food.fat_g),
    nutrients: { ...Object.fromEntries(Object.entries(food.nutrients).map(([key, value]) => [key, rounded(value * servings)])), ...change.nutrients },
  });
}

/** The meal the phone picks by itself, with the meal times it starts out with. */
export function mealAt(time: string): string {
  const minutes = minutesOf(time) ?? 0;
  if (minutes < 300 || minutes >= 1380) return "snack";
  return minutes < 720 ? "breakfast" : minutes < 1080 ? "lunch" : "dinner";
}

const MILLILITERS: Record<string, number> = { ml: 1, l: 1000, oz: 29.5735295625, cup: 240, glass: 250 };
export function milliliters(amount: number, unit: string): number | null {
  const factor = Object.hasOwn(MILLILITERS, unit) ? MILLILITERS[unit]! : 0;
  const total = Math.round(amount * factor);
  return Number.isFinite(total) && total > 0 ? total : null;
}
