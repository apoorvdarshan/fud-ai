import { Client, StreamableHTTPClientTransport } from "@modelcontextprotocol/client";
import { describe, expect, it, vi } from "vitest";
import worker from "../src/index";
import { appLink, mealLink, readMealLink, type Meal } from "../src/meal";

const ORIGIN = "https://mcp.fud-ai.app";
const limit = vi.fn(async (_: { key: string }) => ({ success: true }));
const fetchWorker = (request: Request) =>
  worker.fetch!(request as Parameters<NonNullable<typeof worker.fetch>>[0], { RATE_LIMITER: { limit } });
const get = (path: string, headers: Record<string, string> = {}) => fetchWorker(new Request(`${ORIGIN}${path}`, { headers }));

async function connect() {
  const client = new Client({ name: "test", version: "1.0.0" });
  await client.connect(new StreamableHTTPClientTransport(new URL(`${ORIGIN}/mcp`), {
    fetch: async (input, init) => fetchWorker(new Request(input, init)),
  }));
  return client;
}
function payload(link: string) {
  const data = new URL(link).searchParams.get("d")!.replace(/-/g, "+").replace(/_/g, "/");
  return JSON.parse(new TextDecoder().decode(Uint8Array.from(atob(data), (char) => char.charCodeAt(0))));
}
const chicken = { name: "Grilled chicken, no skin", grams: 150, calories: 247.5, protein: 46.52, carbs: 0, fat: 5.4, sodium_mg: 111 };
const meal: Meal = { foods: [chicken, { name: "Jalapeño (raw) & 50% \"crème\"", calories: 30, protein: 1, carbs: 2, fat: 2, fiber: 0.5 }], mealType: "dinner" };

describe("meal links", () => {
  it("keeps every amount, commas and symbols in names included", () => {
    const link = mealLink(meal, ORIGIN);
    expect(link).toContain("/add?f=Grilled+chicken%2C+no+skin,150g,248kcal,46.5P,0C,5.4F,111sodium&f=");
    expect(link).toMatch(/&meal=dinner$/);
    expect(link).not.toMatch(/[()"\s]/);
    expect(readMealLink(new URL(link))).toEqual({
      mealType: "dinner",
      foods: [{ ...chicken, calories: 248, protein: 46.5 }, meal.foods[1]],
    });
  });

  it("makes the payload both apps import", () => {
    expect(appLink(meal)).toMatch(/^https:\/\/www\.fud-ai\.app\/add-meal\?d=[A-Za-z0-9_-]+$/);
    expect(payload(appLink(meal))).toEqual({ v: 1, meals: [
      { name: "Grilled chicken, no skin", calories: 248, protein: 46.5, carbs: 0, fat: 5.4, mealType: "dinner", servingSizeGrams: 150, sodium: 111 },
      { name: "Jalapeño (raw) & 50% \"crème\"", calories: 30, protein: 1, carbs: 2, fat: 2, mealType: "dinner", fiber: 0.5 },
    ] });
  });

  it("reads links an AI chat wrote by hand", () => {
    expect(readMealLink(new URL(`${ORIGIN}/add?f=Rice, cooked, 200 G, 260 kcal, 5p, 56c, 0.6f&meal=Lunch`))).toEqual({
      mealType: "lunch", foods: [{ name: "Rice, cooked", grams: 200, calories: 260, protein: 5, carbs: 56, fat: 0.6 }],
    });
  });

  it.each(["", "f=Rice", "f=Rice,200kcal,5P,40C", "f=,200kcal,5P,40C,1F", "f=Rice,-5kcal,5P,40C,1F", "f=Rice,1e9kcal,5P,40C,1F",
    "f=Rice,999999999kcal,5P,40C,1F", "f=Rice,200kcal,5P,40C,1F&f=Beans", Array(21).fill("f=Rice,200kcal,5P,40C,1F").join("&")])(
    "refuses a broken link instead of logging something wrong: %s", async (query) => {
      const response = await get(`/add?${query}`, { "User-Agent": "iPhone" });
      expect(response.status).toBe(400);
      expect(response.headers.get("Location")).toBeNull();
    });

  it("sends a phone to the app and shows a computer a code to scan", async () => {
    const path = mealLink(meal, "");
    const phone = await get(path, { "User-Agent": "Mozilla/5.0 (iPhone; CPU iPhone OS 27_0 like Mac OS X)" });
    expect(phone.status).toBe(302);
    expect(phone.headers.get("Location")).toBe(appLink(meal));
    const computer = await get(path, { "User-Agent": "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7)" });
    expect(computer.status).toBe(200);
    expect(computer.headers.get("Cache-Control")).toBe("no-store");
    expect(await computer.text()).toContain("<svg role=\"img\"");
  });

  it("escapes names on the page", async () => {
    const html = await (await get(mealLink({ foods: [{ ...chicken, name: "<script>alert(1)</script>" }] }, ""))).text();
    expect(html).toContain("&lt;script&gt;");
    expect(html).not.toContain("<script>");
  });
});

describe("connector", () => {
  it("offers two actions, both marked as changing nothing", async () => {
    const { tools } = await (await connect()).listTools();
    expect(tools.map(({ name }) => name).sort()).toEqual(["create_meal_link", "search_foods"]);
    for (const tool of tools) {
      expect(tool.annotations).toMatchObject({ readOnlyHint: true, destructiveHint: false, openWorldHint: false });
      expect(tool.outputSchema).toBeDefined();
    }
  });

  it("looks up a food for the weight asked", async () => {
    const result = await (await connect()).callTool({ name: "search_foods", arguments: { query: "eggs hard boiled", grams: 50 } });
    const { foods } = result.structuredContent as { foods: { name: string; grams: number; calories: number; protein: number }[] };
    expect(foods[0]).toMatchObject({ name: "Egg, whole, cooked, hard-boiled", grams: 50, calories: 78, protein: 6.3 });
    const none = await (await connect()).callTool({ name: "search_foods", arguments: { query: "zzqx" } });
    expect(none.isError).toBeFalsy();
    expect(none.structuredContent).toMatchObject({ foods: [] });
  });

  it.each([["apple", "Apples, raw"], ["coffee brewed", "Beverages, coffee, brewed"], ["almonds", "Nuts, almonds"], ["white rice cooked", "Rice, white"]])(
    "puts the plain food first: %s", async (query, start) => {
      const result = await (await connect()).callTool({ name: "search_foods", arguments: { query } });
      expect((result.structuredContent as { foods: { name: string }[] }).foods[0]!.name.startsWith(start)).toBe(true);
    });

  it("makes a link and a card that open the same meal", async () => {
    const client = await connect();
    const result = await client.callTool({ name: "create_meal_link", arguments: { foods: meal.foods, meal_type: "dinner" } });
    const { url, total } = result.structuredContent as { url: string; total: object };
    expect(total).toEqual({ calories: 278, protein: 47.5, carbs: 2, fat: 7.4 });
    expect((result.content as { text: string }[])[0]!.text).toContain(`(${url})`);
    expect(result._meta?.["fud-ai/appLink"]).toBe(appLink(meal));
    expect(payload((await get(url.slice(ORIGIN.length), { "User-Agent": "Android" })).headers.get("Location")!))
      .toEqual(payload(appLink(meal)));

    const tool = (await client.listTools()).tools.find(({ name }) => name === "create_meal_link")!;
    const { resourceUri } = tool._meta!.ui as { resourceUri: string };
    const [card] = (await client.readResource({ uri: resourceUri })).contents;
    expect(card).toMatchObject({ uri: resourceUri, mimeType: "text/html;profile=mcp-app" });
  });

  it("refuses impossible amounts", async () => {
    const result = await (await connect()).callTool({ name: "create_meal_link", arguments: { foods: [{ ...chicken, calories: -5 }] } })
      .catch((error: unknown) => ({ isError: true, error }));
    expect(result.isError).toBe(true);
  });

  it("limits size and speed, and allows web clients", async () => {
    const post = (body: string) => fetchWorker(new Request(`${ORIGIN}/mcp`, { method: "POST", body, headers: { "Content-Type": "application/json" } }));
    expect((await post("x".repeat(70_000))).status).toBe(413);
    limit.mockResolvedValueOnce({ success: false });
    expect((await post("{}")).status).toBe(429);
    const preflight = await fetchWorker(new Request(`${ORIGIN}/mcp`, { method: "OPTIONS" }));
    expect(preflight.headers.get("Access-Control-Allow-Origin")).toBe("*");
    expect((await get("/mcp", { Accept: "text/html" })).status).toBe(302);
  });
});
