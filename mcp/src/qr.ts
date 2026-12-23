import { encode } from "uqr";
import { appLink, mealLink, type Meal } from "./meal";

/** Past this the code gets too dense to scan off a screen. */
const EASY = 330;
const MAX = 1000;

export interface QR { size: number; path: string; }

/**
 * A code that opens the meal on a phone. A small meal gets the app's own link, which opens
 * Fud AI straight away; a bigger one gets the shorter readable link, which leads to it.
 */
export function mealCode(meal: Meal, origin: string): QR | undefined {
  const direct = appLink(meal);
  const link = direct.length <= EASY ? direct : mealLink(meal, origin);
  if (link.length > MAX) return undefined;
  const { data, size } = encode(link, { ecc: "L", border: 2 });
  let path = "";
  // One SVG path, a run of squares at a time.
  data.forEach((row, y) => {
    for (let x = 0; x < size; x++) {
      if (!row[x]) continue;
      const start = x;
      while (x < size && row[x]) x++;
      path += `M${start} ${y}h${x - start}v1h${start - x}z`;
    }
  });
  return { size, path };
}
