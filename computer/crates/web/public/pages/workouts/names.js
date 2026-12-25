// Names of muscles, equipment and effort scales, and the small helpers every workout screen uses.
import { t, format, units } from "/lib.js";

export const MUSCLES = () => ({
  chest: t("Chest"), lats: t("Lats"), "middle back": t("Middle back"), "lower back": t("Lower back"), traps: t("Traps"), shoulders: t("Shoulders"), biceps: t("Biceps"), triceps: t("Triceps"), forearms: t("Forearms"),
  abdominals: t("Abdominals"), quadriceps: t("Quadriceps"), hamstrings: t("Hamstrings"), glutes: t("Glutes"), calves: t("Calves"), adductors: t("Adductors"), abductors: t("Abductors"), neck: t("Neck"),
});
export const EQUIPMENT = () => ({
  barbell: t("Barbell"), dumbbell: t("Dumbbell"), machine: t("Machine"), cable: t("Cable"), kettlebells: t("Kettlebells"), "body only": t("Body only"), bands: t("Bands"), "e-z curl bar": t("E-Z curl bar"),
  "medicine ball": t("Medicine ball"), "exercise ball": t("Exercise ball"), "foam roll": t("Foam roll"), other: t("Other"),
});
export const LEVELS = () => ({ beginner: t("Beginner"), intermediate: t("Intermediate"), expert: t("Expert") });
export const SCALES = { strength: [1, 10], cr10: [0, 10], borg: [6, 20] };

const upper = (text) => (text ? text[0].toUpperCase() + text.slice(1) : "");
export const nameIn = (names, key) => names[String(key).toLowerCase()] || upper(String(key));
export const describe = (exercise) => [
  (exercise.muscles || []).slice(0, 2).map((muscle) => nameIn(MUSCLES(), muscle)).join(", "),
  exercise.equipment ? nameIn(EQUIPMENT(), exercise.equipment) : "",
  exercise.level ? nameIn(LEVELS(), exercise.level) : "",
].filter(Boolean).join(" · ");
/** The phone doesn't say which sets were ticked off; there a set with reps is done. */
export const isDone = (set) => set.done ?? set.reps > 0;
export const namesOf = (day) => (Array.isArray(day.exercises) ? day.exercises : day.names || []).map((one) => one?.name || one).join(", ");
export const isCardio = (exercise) => exercise.cardio || String(exercise.category).toLowerCase() === "cardio" || (!exercise.sets?.length && exercise.minutes != null);

/** "60 × 8", or "8 reps" without a weight. */
export const setText = (set) => (!set.reps && set.weightKg ? format.weight(set.weightKg) : (set.weightKg ? `${format.number(units.weight.from(set.weightKg), 1)} ${units.weight.unit} × ${set.reps ?? "–"}` : t("{n} reps", { n: set.reps ?? "–" })));
