/** Per 100 g, from the USDA list the apps ship. See shared/reference-foods/README.md. */
interface Entry {
  name: string;
  amounts: Record<Amount, number | undefined>;
  core: string[];
  aside: string[];
  head: string[];
}
const COLUMNS = {
  calories: "kcal", protein: "protein", carbs: "carbs", fat: "fat",
  fiber: "fiber", sugar: "sugar", saturated_fat: "saturated_fat",
} as const;
type Amount = keyof typeof COLUMNS;
const AMOUNTS = Object.keys(COLUMNS) as Amount[];

export interface FoundFood {
  name: string; grams: number; calories: number; protein: number; carbs: number; fat: number;
  fiber?: number; sugar?: number; saturated_fat?: number;
}

export function readFoods(tsv: string): (query: string, grams: number, limit: number) => FoundFood[] {
  const [header = "", ...lines] = tsv.split("\n").filter(Boolean);
  const names = header.split("\t");
  const nameColumn = names.indexOf("description");
  const columns = AMOUNTS.map((key) => [key, names.indexOf(COLUMNS[key])] as const);
  if (nameColumn < 0 || columns.some(([, index]) => index < 0)) throw new Error("Unexpected food list columns");

  const uses = new Map<string, number>();
  const entries = lines.map((line): Entry => {
    const cells = line.split("\t");
    const name = cells[nameColumn]!;
    const plain = name.replace(/\([^)]*\)?/g, " ");
    const [group = "", kind = ""] = plain.split(",");
    const core = tokens(plain);
    const every = tokens(name);
    for (const token of new Set(every)) uses.set(token, (uses.get(token) ?? 0) + 1);
    return {
      name,
      amounts: Object.fromEntries(columns.map(([key, index]) => [key, cells[index] ? Number(cells[index]) : undefined])) as Entry["amounts"],
      core,
      aside: every.filter((token) => !core.includes(token)),
      head: tokens(GROUPS.test(group) ? kind : group),
    };
  });

  // Rare words say more about which food is meant than common ones like "raw".
  const weight = (token: string) => Math.log(1 + entries.length / (uses.get(token) ?? entries.length));

  return (query, grams, limit) => {
    const wanted = [...new Set(tokens(query))].filter((token) => uses.has(token));
    if (!wanted.length) return [];
    const ranked = [];
    for (const entry of entries) {
      const found = wanted.filter((token) => entry.core.includes(token) || entry.aside.includes(token));
      if (!found.length) continue;
      ranked.push({
        entry,
        score: found.reduce((all, token) => all + weight(token), 0),
        // "Apples, raw" is an apple; "Rose-apples, raw" and "Pie, apple" are something else.
        headed: entry.head.every((token) => wanted.includes(token)) ? 0 : entry.head.some((token) => wanted.includes(token)) ? 1 : 2,
        extras: new Set(entry.core.filter((token) => !wanted.includes(token))).size,
        position: found.reduce((all, token) => all + (entry.core.indexOf(token) + 1 || entry.core.length + 1), 0),
      });
    }
    const best = Math.max(...ranked.map(({ score }) => score));
    return ranked
      // Foods that miss an important word are noise next to foods that have it.
      .filter(({ score }) => score >= best * 0.75)
      .sort((a, b) => b.score - a.score || a.headed - b.headed || a.extras - b.extras || a.position - b.position)
      .slice(0, limit)
      .map(({ entry }) => ({
        name: entry.name.replace(/ \(Includes foods for USDA's[^)]*\)/, ""),
        grams,
        ...Object.fromEntries(AMOUNTS.flatMap((key) => {
          const per100 = entry.amounts[key];
          if (per100 === undefined) return [];
          const amount = per100 * grams / 100;
          return [[key, key === "calories" ? Math.round(amount) : Math.round(amount * 10) / 10]];
        })),
      }) as FoundFood);
  };
}

/** USDA files these under a group first: "Nuts, almonds" and "Beverages, coffee, brewed". */
const GROUPS = /^(alcoholic beverage|beverages|crustaceans|fish|fruit|game meat|mollusks|nuts|seeds|snacks|spices)$/i;
const STOPWORDS = new Set(["and", "or", "of", "the", "a"]);

/** The word rules of the apps' `ReferenceFoodCatalog`, plus "crème" reading as "creme". */
export function tokens(text: string): string[] {
  return (text.normalize("NFD").replace(/\p{M}/gu, "").toLowerCase().match(/[a-z0-9]+/g) ?? []).filter((token) => !STOPWORDS.has(token)).map((token) => {
    if (token.length <= 3) return token;
    if (token.endsWith("ies")) return `${token.slice(0, -3)}y`;
    if (token.endsWith("oes")) return token.slice(0, -2);
    if (token.endsWith("s") && !token.endsWith("ss") && !token.endsWith("us")) return token.slice(0, -1);
    return token;
  });
}
