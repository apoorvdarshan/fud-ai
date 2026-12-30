/** What the tools answer, from the copy with the waiting changes on top. */
import { Refusal, given } from "./changes";
import { DAYS_KEPT, dayCount, isDay } from "./days";
import { MACROS, milliliters, rounded, type Amounts, type Change, type Day, type Diary, type Food } from "./diary";

/** `text` is the short version for people; `data` is what the output schema describes. */
export interface Answer { text: string; data: Record<string, unknown> }

export const MOST_ENTRIES = 300;
const DAYS_WITH_NUTRIENTS = 31;

interface Range { from: string; to: string; notes: string[] }

/** The two days asked for, cut to what the copy has. Days the wrong way round are swapped, as on the phone. */
function range(args: Record<string, unknown>, diary: Diary): Range {
  if (!isDay(args.from) || !isDay(args.to)) throw new Refusal("from and to must be yyyy-MM-dd.");
  const [from, to] = args.from <= args.to ? [args.from, args.to] : [args.to, args.from];
  const notes: string[] = [];
  if (from < diary.firstDay) notes.push(`Only the last ${DAYS_KEPT} days are available, from ${diary.firstDay}.`);
  if (to > diary.today) notes.push(`Today is ${diary.today}. Food planned for later days isn't available.`);
  const clamp = (day: string) => (day < diary.firstDay ? diary.firstDay : day > diary.today ? diary.today : day);
  return { from: clamp(from), to: clamp(to), notes };
}

/** `outside` is true when the whole range lies before or after what the copy has. */
function isOutside(args: Record<string, unknown>, diary: Diary): boolean {
  const [a, b] = [args.from as string, args.to as string];
  return (a < diary.firstDay && b < diary.firstDay) || (a > diary.today && b > diary.today);
}

function entryData(date: string, food: Food) {
  return {
    entry_id: food.id, name: food.name, meal: food.meal, date, time: food.time, calories: Math.round(food.calories),
    ...(food.grams === undefined ? {} : { grams: rounded(food.grams, 1) }),
    ...Object.fromEntries(MACROS.flatMap((macro) => (food[macro] === undefined ? [] : [[macro, rounded(food[macro], 1)]]))),
    ...(Object.keys(food.nutrients).length ? { nutrients: food.nutrients } : {}),
  };
}

export function foodEntries(raw: unknown, diary: Diary): Answer {
  const args = given(raw, ["from", "to", "limit"]);
  const { from, to, notes } = range(args, diary);
  if (args.limit !== undefined && (!Number.isInteger(args.limit) || (args.limit as number) < 1)) throw new Refusal("limit must be a whole number from 1.");
  const limit = Math.min(args.limit as number | undefined ?? MOST_ENTRIES, MOST_ENTRIES);
  const all = isOutside(args, diary) ? [] : diary.between(from, to).reverse()
    .flatMap(([date, day]) => [...day.foods].reverse().map((food) => entryData(date, food)));
  const entries = all.slice(0, limit);
  if (entries.length < all.length) notes.push(`These are the newest ${entries.length} of ${all.length} entries. Ask for fewer days to get the rest.`);
  return {
    text: `${all.length} food ${all.length === 1 ? "entry" : "entries"} from ${from} to ${to}.`,
    data: { from, to, today: diary.today, total_entries: all.length, entries, ...(notes.length ? { notes } : {}) },
  };
}

interface Totals { calories: number; macros: Amounts; nutrients: Amounts }

/** Sums of what is known. An amount no food of the day has stays out. */
function totals(day: Day): Totals {
  const sum: Totals = { calories: 0, macros: {}, nutrients: {} };
  for (const food of day.foods) {
    sum.calories += food.calories;
    for (const macro of MACROS) if (food[macro] !== undefined) sum.macros[macro] = (sum.macros[macro] ?? 0) + food[macro];
    for (const [key, value] of Object.entries(food.nutrients)) sum.nutrients[key] = (sum.nutrients[key] ?? 0) + value;
  }
  return sum;
}

function oneDecimal(values: Amounts): Amounts { return Object.fromEntries(Object.entries(values).map(([key, value]) => [key, rounded(value, 1)])); }

/** Each amount's average over the days it is known for. */
function averages(days: Amounts[]): Amounts {
  const sums: Record<string, [total: number, days: number]> = {};
  for (const day of days) for (const [key, value] of Object.entries(day)) {
    const [total, count] = sums[key] ?? [0, 0];
    sums[key] = [total + value, count + 1];
  }
  return oneDecimal(Object.fromEntries(Object.entries(sums).map(([key, [total, count]]) => [key, total / count])));
}

export function nutritionTotals(raw: unknown, diary: Diary): Answer {
  const args = given(raw, ["from", "to"]);
  const { from, to, notes } = range(args, diary);
  const days = (isOutside(args, diary) ? [] : diary.between(from, to))
    .filter(([, day]) => day.foods.length > 0).map(([date, day]) => ({ date, foods: day.foods.length, ...totals(day) }));
  const perDay = dayCount(from, to) <= DAYS_WITH_NUTRIENTS;
  // Today isn't over yet, so it only counts when it is all there is.
  const others = days.filter((day) => day.date !== diary.today);
  const averaged = others.length ? others : days;
  const goals = diary.state.goals;
  const average = averaged.length ? {
    calories: Math.round(averaged.reduce((sum, day) => sum + day.calories, 0) / averaged.length),
    ...averages(averaged.map((day) => day.macros)), nutrients: averages(averaged.map((day) => day.nutrients)),
  } : undefined;
  return {
    text: average ? `${days.length} ${days.length === 1 ? "day" : "days"} with food from ${from} to ${to}, ${average.calories} kcal a day on average.` : `No food logged from ${from} to ${to}.`,
    data: {
      from, to, today: diary.today, current_goals: goals, days_with_food: days.length,
      ...(average ? { average_per_day_with_food: average, average_leaves_out_today: averaged.length < days.length } : {}),
      days: days.map(({ date, foods, calories, macros, nutrients }) => ({
        date, foods, calories: Math.round(calories), ...oneDecimal(macros), ...(perDay && Object.keys(nutrients).length ? { nutrients: oneDecimal(nutrients) } : {}),
      })),
      ...(notes.length ? { notes } : {}),
    },
  };
}

export function waterHistory(raw: unknown, diary: Diary): Answer {
  const args = given(raw, ["from", "to"]);
  const { from, to, notes } = range(args, diary);
  const water = diary.state.water;
  if (!water) return { text: "Water tracking is off in Fud AI.", data: { from, to, today: diary.today, tracking_on: false, days_with_water: 0, days: [], ...(notes.length ? { notes } : {}) } };
  const goal = water.goal_ml;
  const days = (isOutside(args, diary) ? [] : diary.between(from, to)).flatMap(([date, { water_ml }]) => (
    water_ml ? [{ date, ml: Math.round(water_ml), ...(goal ? { goal_reached: water_ml >= goal } : {}) }] : []
  ));
  const others = days.filter((day) => day.date !== diary.today);
  const averaged = others.length ? others : days;
  const average = averaged.length ? Math.round(averaged.reduce((sum, day) => sum + day.ml, 0) / averaged.length) : undefined;
  return {
    text: average === undefined ? `No water logged from ${from} to ${to}.` : `${days.length} ${days.length === 1 ? "day" : "days"} with water from ${from} to ${to}, ${average} ml a day on average.`,
    data: {
      from, to, today: diary.today, tracking_on: true, ...(goal ? { goal_ml: goal, days_goal_reached: days.filter((day) => day.goal_reached).length } : {}),
      days_with_water: days.length, ...(average === undefined ? {} : { average_ml: average, average_leaves_out_today: averaged.length < days.length }),
      days, ...(notes.length ? { notes } : {}),
    },
  };
}

function dayTotals(date: string, diary: Diary) {
  const { calories, macros } = totals(diary.day(date));
  const goal = diary.state.goals.calories;
  return { calories: Math.round(calories), ...oneDecimal(macros), ...(goal === undefined ? {} : { calorie_goal: goal }) };
}

/** What a change did. `before` is the food as it was, for a delete. */
export function changed(change: Change, diary: Diary, before: { date: string; food: Food } | null): Answer {
  switch (change.name) {
    case "log_meal": {
      const { entry_ids, date, time, foods } = change.arguments;
      const meal = diary.find(entry_ids[0]!)!.food.meal;
      return {
        text: `Logged ${foods.length} ${foods.length === 1 ? "food" : "foods"} as ${meal} on ${date}.`,
        data: { entry_ids, meal, date, time, day_totals: dayTotals(date, diary) },
      };
    }
    case "update_food_entry": {
      const { date, food } = diary.find(change.arguments.entry_id)!;
      return { text: "Changed the food.", data: { entry: entryData(date, food), day_totals: dayTotals(date, diary) } };
    }
    case "delete_food_entry": {
      const { date, food } = before!;
      return { text: "Deleted the food.", data: { deleted_entry_id: food.id, name: food.name, date, day_totals: dayTotals(date, diary) } };
    }
    case "log_water": {
      const { amount, unit, date } = change.arguments, goal = diary.state.water?.goal_ml;
      const ml = milliliters(amount, unit)!;
      return { text: `Logged ${ml} ml of water on ${date}.`, data: { ml, date, day_total_ml: Math.round(diary.day(date).water_ml ?? 0), ...(goal ? { goal_ml: goal } : {}) } };
    }
  }
}
