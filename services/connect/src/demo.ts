/** The made-up diary behind the reviewer sign-in: the last 30 days, counted from today. */
import { addDays, knownTimeZone } from "./days";
import type { Amounts, Day, Food, State } from "./diary";

export const DEMO_LINK = "demo";
const DAYS = 30;

type Dish = [name: string, grams: number, calories: number, protein: number, carbs: number, fat: number, nutrients: Amounts];

const BREAKFASTS: Dish[] = [
  ["Oatmeal with blueberries", 320, 345, 12, 58, 7.5, { fiber: 8.4, sugar: 14, sodium: 95, potassium: 390, calcium: 210, iron: 2.6 }],
  ["Greek yogurt with honey and walnuts", 260, 380, 21, 34, 18, { fiber: 1.8, sugar: 29, sodium: 80, saturatedFat: 4.6, calcium: 260 }],
  ["Two scrambled eggs on wholegrain toast", 190, 365, 21, 27, 19, { fiber: 4.2, sugar: 3.4, sodium: 520, cholesterol: 372, saturatedFat: 5.4, iron: 3.1 }],
  ["Banana peanut butter smoothie", 400, 410, 17, 52, 16, { fiber: 6.1, sugar: 31, sodium: 190, potassium: 880 }],
];
const LUNCHES: Dish[] = [
  ["Chicken burrito bowl", 460, 640, 43, 68, 21, { fiber: 12.5, sugar: 6, sodium: 1080, saturatedFat: 5.8, potassium: 960, iron: 4.4 }],
  ["Lentil soup with bread", 480, 455, 23, 71, 8.5, { fiber: 15.2, sugar: 9, sodium: 890, potassium: 840, iron: 6.2 }],
  ["Tuna salad sandwich", 250, 480, 31, 45, 19, { fiber: 4.8, sugar: 6.5, sodium: 940, saturatedFat: 3.1, omega3: 0.6 }],
  // A food whose other nutrients nobody knows.
  ["Vegetable curry from the canteen", 420, 590, 15, 82, 21, {}],
  ["Quinoa salad with feta", 340, 470, 17, 49, 23, { fiber: 7.6, sugar: 7, sodium: 610, saturatedFat: 7.2, calcium: 240, magnesium: 120 }],
];
const DINNERS: Dish[] = [
  ["Salmon with potatoes and broccoli", 450, 610, 41, 44, 29, { fiber: 7.2, sugar: 4.5, sodium: 420, saturatedFat: 5.6, omega3: 3.1, potassium: 1420, vitaminC: 96, vitaminD: 14 }],
  ["Spaghetti with tomato sauce and parmesan", 430, 650, 24, 101, 16, { fiber: 8.1, sugar: 12, sodium: 760, saturatedFat: 5.2, calcium: 230 }],
  ["Tofu stir-fry with rice", 440, 560, 26, 74, 17, { fiber: 6.4, sugar: 9.5, sodium: 980, calcium: 310, iron: 4.9 }],
  ["Homemade beef chili", 420, 590, 42, 46, 25, { fiber: 13.4, sugar: 10, sodium: 870, saturatedFat: 8.7, iron: 6.8, zinc: 8.1 }],
  ["Margherita pizza", 330, 830, 34, 104, 30, { fiber: 6.3, sugar: 9, sodium: 1650, saturatedFat: 13.5, calcium: 520 }],
];
const SNACKS: Dish[] = [
  ["Apple", 180, 94, 0.5, 25, 0.3, { fiber: 4.3, sugar: 19, sodium: 2, potassium: 190, vitaminC: 8 }],
  ["Handful of almonds", 30, 174, 6.4, 6.5, 15, { fiber: 3.8, sugar: 1.3, sodium: 0, saturatedFat: 1.1, magnesium: 81, vitaminE: 7.7 }],
  ["Protein bar", 60, 215, 20, 21, 7.5, { fiber: 5.5, sugar: 2.4, sodium: 180, saturatedFat: 3.4 }],
  ["Cottage cheese with cucumber", 200, 150, 22, 8, 3.6, { sugar: 6, sodium: 560, calcium: 170 }],
];

/** "Today" is the reviewer's own, so what they ask about yesterday is there. */
export function demoState(timeZone = "America/Los_Angeles"): State {
  return {
    time_zone: knownTimeZone(timeZone), day_start_minutes: 0, writes: true,
    goals: { calories: 2100, protein_g: 130, carbs_g: 230, fat_g: 70, nutrients: { fiber: 30, sodium: 2300 } },
    water: { goal_ml: 2000 },
  };
}

export function demoDays(today: string): Map<string, Day> {
  const days = new Map<string, Day>();
  for (let ago = 0; ago < DAYS; ago += 1) {
    const day = addDays(today, -ago);
    // The date picks the dishes, so a day keeps its food when the diary is made again tomorrow.
    const seed = Math.round(Date.parse(`${day}T00:00:00Z`) / 86_400_000);
    const pick = (dishes: Dish[]) => dishes[seed % dishes.length]!;
    const foods: Food[] = [];
    const add = ([name, grams, calories, protein_g, carbs_g, fat_g, nutrients]: Dish, meal: string, time: string) => foods.push({
      id: `00000000-0000-4000-8000-${day.replace(/-/g, "")}${String(foods.length + 1).padStart(4, "0")}`,
      name, meal, time, grams, calories, protein_g, carbs_g, fat_g, nutrients,
    });
    add(pick(BREAKFASTS), "breakfast", "07:40");
    // Today isn't over yet.
    if (ago > 0) {
      add(pick(LUNCHES), "lunch", "12:35");
      if (seed % 3 !== 0) add(pick(SNACKS), "snack", "16:10");
      add(pick(DINNERS), "dinner", "19:20");
    }
    days.set(day, { foods, water_ml: ago === 0 ? 500 : 1250 + (seed % 5) * 250 });
  }
  return days;
}
