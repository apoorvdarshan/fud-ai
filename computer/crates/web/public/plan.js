// The first plan, by the formula of shared/nutrition-goals. The diary works it out again when it saves.
export const ACTIVITIES = [
  ["sedentary", "Sedentary", "Mostly seated, little or no exercise. Under 5,000 steps a day.", 1.2, 0.8],
  ["light", "Light", "Mostly seated, light exercise 1–3 days a week. 5,000–7,499 steps a day.", 1.375, 1.2],
  ["moderate", "Moderate", "Gym, cardio or sport 3–5 days a week. 7,500–9,999 steps a day.", 1.465, 1.6],
  ["active", "Active", "Training most days, or a job on your feet. 10,000–12,499 steps a day.", 1.55, 1.8],
  ["veryActive", "Very active", "Hard training 6–7 days a week, or demanding physical work. 12,500–14,999 steps a day.", 1.725, 2],
  ["extraActive", "Extra active", "Competitive sport, training twice a day, or heavy work plus training. 15,000+ steps a day.", 1.9, 2.2],
];
export const LOWEST_ADVISED = 1200, LOWEST_BMI = 18.5, YOUNGEST = 13;
export function ageOn(birthday, day = new Date()) {
  const [y, m, d] = birthday.split("-").map(Number);
  return day.getFullYear() - y - (day.getMonth() + 1 < m || (day.getMonth() + 1 === m && day.getDate() < d) ? 1 : 0);
}
export function planFor({ sex, age, heightCm, weightKg, activity, goal, weeklyChangeKg, bodyFat = null }) {
  const [, , , factor, perKg] = ACTIVITIES.find(one => one[0] === activity) || ACTIVITIES[2];
  const bmr = bodyFat !== null ? 370 + 21.6 * (1 - bodyFat) * weightKg : 10 * weightKg + 6.25 * heightCm - 5 * age + (sex === "male" ? 5 : -161);
  const daily = Math.trunc(((weeklyChangeKg ?? 0.5) * 7700) / 7), maintenance = bmr * factor;
  const calories = Math.trunc(maintenance) + (goal === "lose" ? -daily : goal === "gain" ? daily : 0);
  const protein = Math.trunc((perKg + (goal === "lose" ? 0.2 : 0)) * weightKg), fat = Math.trunc(0.6 * weightKg);
  return { maintenance: Math.trunc(maintenance), calories, protein, carbs: Math.max(0, Math.trunc((calories - protein * 4 - fat * 9) / 4)), fat };
}
