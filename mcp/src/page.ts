import { ICON } from "./icon";
import { APP_ORIGIN, appLink, total, type Food, type Meal } from "./meal";
import { mealCode } from "./qr";

const headers = {
  "Cache-Control": "no-store",
  "Content-Security-Policy": `default-src 'none'; style-src ${APP_ORIGIN}/flash.css 'unsafe-inline'; img-src data:; base-uri 'none'; frame-ancestors 'none'; form-action 'none'`,
  "Content-Type": "text/html; charset=utf-8",
  "Referrer-Policy": "no-referrer",
  "X-Content-Type-Options": "nosniff",
  "X-Robots-Tag": "noindex, nofollow, noarchive",
};

/** What a meal link shows on a computer, where the app isn't: the meal and a code for the phone. */
export function mealPage(meal: Meal, origin: string): Response {
  const link = appLink(meal);
  const code = mealCode(meal, origin);
  const row = (name: string, food: Omit<Food, "name">) => `<li><strong>${escapeHtml(name)}</strong><br>${food.calories} kcal · ${food.protein} g protein · ${food.carbs} g carbs · ${food.fat} g fat</li>`;
  return page("Add this meal to Fud AI", 200, `
    <ul>${meal.foods.map((food) => row(food.name, food)).join("")}${meal.foods.length > 1 ? row("Total", total(meal.foods)) : ""}</ul>
    ${code ? `<p>Scan this with your phone’s camera. You check the meal in the app before it is saved.</p>
    <svg role="img" aria-label="QR code that opens this meal in Fud AI" viewBox="0 0 ${code.size} ${code.size}" shape-rendering="crispEdges" style="display:block;width:min(100%,17rem);margin:1rem auto;padding:.5rem;background:#fff;border-radius:.75rem"><path d="${code.path}"/></svg>` : ""}
    <p><a class="button primary" href="${link}">On your phone already? Open Fud AI</a></p>
    <p class="note">This meal is written in the link itself. Fud AI’s server doesn’t save it.</p>`);
}

export function badLinkPage(): Response {
  return page("This meal link doesn’t work", 400, `
    <p>Part of the link is missing. Ask your AI chat to make the Fud AI link again.</p>`);
}

function page(title: string, status: number, body: string): Response {
  return new Response(`<!doctype html><html lang="en"><head><meta charset="utf-8">
    <meta name="viewport" content="width=device-width,initial-scale=1"><title>${title} · Fud AI</title>
    <link rel="stylesheet" href="${APP_ORIGIN}/flash.css?v=11"><link rel="icon" href="${ICON}"></head>
    <body class="utility"><main class="utility-card">
    <a class="brand" href="${APP_ORIGIN}/"><img src="${ICON}" alt="" width="34" height="34">Fud AI</a>
    <h1>${title}</h1>${body}
    <p class="note"><a href="${APP_ORIGIN}/privacy#ai-chats">Privacy</a></p></main></body></html>`, { status, headers });
}

function escapeHtml(value: string): string {
  return value.replace(/[&<>"']/g, (char) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[char]!);
}
