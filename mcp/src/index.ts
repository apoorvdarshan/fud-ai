import { createMcpHandler } from "@modelcontextprotocol/server";
import { appLink, APP_ORIGIN, readMealLink } from "./meal";
import { badLinkPage, mealPage } from "./page";
import { createServer } from "./server";

interface Env { RATE_LIMITER: RateLimit; }

const GUIDE = `${APP_ORIGIN}/guides/log-food-from-ai-chat`;
const MAX_BODY_BYTES = 65_536;
const PHONE = /iPhone|iPad|iPod|Android/i;

// Stateless: each request gets a fresh server, and nothing is kept between them.
const handler = createMcpHandler(({ requestInfo }) => createServer(publicOrigin(new URL(requestInfo!.url))), { responseMode: "json" });

export default {
  async fetch(request, env): Promise<Response> {
    const url = new URL(request.url);
    // Cloudflare supplies this header; never trust client-selected forwarding headers.
    const { success } = await env.RATE_LIMITER.limit({ key: request.headers.get("CF-Connecting-IP") ?? "unknown" });
    if (!success) return Response.json({ error: "Too many requests. Try again in a minute." }, { status: 429, headers: { "Retry-After": "60" } });

    if (url.pathname === "/mcp") return mcp(request);
    if (request.method !== "GET" && request.method !== "HEAD") return new Response("Method not allowed", { status: 405, headers: { Allow: "GET, HEAD" } });
    if (url.pathname === "/add") return openMeal(request, url);
    if (url.pathname === "/") return Response.redirect(GUIDE, 302);
    if (url.pathname === "/robots.txt") return new Response("User-agent: *\nDisallow: /\n");
    return new Response("Not found", { status: 404 });
  },
} satisfies ExportedHandler<Env>;

/** Links are always https, whatever address the AI service was given. */
function publicOrigin(url: URL): string {
  return url.hostname === "localhost" ? url.origin : `https://${url.host}`;
}

async function mcp(request: Request): Promise<Response> {
  if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: { ...cors, "Access-Control-Max-Age": "86400" } });
  // Someone pasted the connector address into a browser: show them what to do with it.
  if (request.method === "GET" && request.headers.get("Accept")?.includes("text/html")) return Response.redirect(GUIDE, 302);
  let forwarded = request;
  if (request.method === "POST") {
    const body = await readBody(request);
    if (!body) return Response.json({ error: "Request is too large." }, { status: 413, headers: cors });
    forwarded = new Request(request.url, { method: "POST", headers: request.headers, body });
  }
  const response = await handler.fetch(forwarded);
  const headers = new Headers(response.headers);
  for (const [name, value] of Object.entries(cors)) headers.set(name, value);
  return new Response(response.body, { status: response.status, headers });
}

// Open to every web client: there are no accounts, cookies, or private data behind this address.
const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, DELETE, OPTIONS",
  "Access-Control-Allow-Headers": "Accept, Authorization, Content-Type, Last-Event-ID, Mcp-Method, Mcp-Name, Mcp-Protocol-Version, Mcp-Session-Id",
  "Access-Control-Expose-Headers": "Mcp-Protocol-Version, Mcp-Session-Id",
};

async function readBody(request: Request): Promise<Uint8Array<ArrayBuffer> | null> {
  if (Number(request.headers.get("Content-Length")) > MAX_BODY_BYTES) return null;
  const body = new Uint8Array(await request.arrayBuffer());
  return body.length > MAX_BODY_BYTES ? null : body;
}

/** A phone goes straight on to the app's own link; a computer gets a code to scan. */
function openMeal(request: Request, url: URL): Response {
  const meal = readMealLink(url);
  if (!meal) return badLinkPage();
  if (!PHONE.test(request.headers.get("User-Agent") ?? "")) return mealPage(meal, publicOrigin(url));
  return new Response(null, { status: 302, headers: { Location: appLink(meal), "Cache-Control": "no-store", "Referrer-Policy": "no-referrer" } });
}
