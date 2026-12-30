/** The phone API of shared/chatgpt-link/README.md. */
import { CODE_WORKS_FOR } from "./codes";
import { codeName, fromBase64, newCode, sealForCode, toBase64 } from "./crypto";
import { addDays, isDay, utcDay } from "./days";
import { tooFast } from "./limits";
import type { Platform, SyncBody } from "./link";
import { isLink, isToken, linkOf, newLink, newToken } from "./links";
import { revokeSignIns, signIns } from "./oauth";

const MOST_BYTES = 2_000_000;
const MOST_DAYS = 31;
const LARGEST_DAY = 700_000;
const LARGEST_STATE = 20_000;
/** A nonce and a tag around nothing. */
const SMALLEST_BLOB = 28;

function json(body: unknown, status = 200): Response {
  return Response.json(body, { status, headers: { "Cache-Control": "no-store" } });
}
function problem(status: number, error: string, headers: Record<string, string> = {}): Response {
  return Response.json({ error }, { status, headers: { "Cache-Control": "no-store", ...headers } });
}
const slowDown = (seconds: number) => problem(429, "too_many_requests", { "Retry-After": String(seconds) });

/** What the route is called in the logs: the link stays out. */
export function phoneRoute(path: string): string {
  const [, , , , action] = path.split("/");
  return path === "/v1/links" ? "links" : action === "sync" || action === "code" ? `links/${action}` : "links/link";
}

export async function servePhone(request: Request, env: Env, ctx: ExecutionContext, address: string): Promise<Response> {
  const path = new URL(request.url).pathname;
  if (await tooFast(env.ADDRESS_LIMITER, `phone|${address}`)) return slowDown(60);
  if (path === "/v1/links") {
    if (request.method !== "POST") return problem(405, "method_not_allowed", { Allow: "POST" });
    if (await tooFast(env.CREATE_LIMITER, `create|${address}`)) return slowDown(60);
    return create(request, env);
  }
  const match = /^\/v1\/links\/([^/]+)(?:\/(sync|code))?$/.exec(path);
  if (!match) return problem(404, "not_found");
  const [, link = "", action] = match;
  const token = /^Bearer (\S+)$/i.exec(request.headers.get("Authorization") ?? "")?.[1] ?? "";
  if (!isLink(link) || !isToken(token)) return problem(401, "unknown_link");
  if (await tooFast(env.LINK_LIMITER, `phone|${link}`)) return slowDown(60);

  const allowed = action === "sync" ? ["PUT"] : action === "code" ? ["POST"] : ["GET", "DELETE"];
  if (!allowed.includes(request.method)) return problem(405, "method_not_allowed", { Allow: allowed.join(", ") });
  switch (request.method) {
    case "PUT": return sync(request, env, link, token);
    case "POST": return code(request, env, link, token);
    case "GET": return status(env, ctx, link, token);
    default: return remove(env, link, token);
  }
}

async function create(request: Request, env: Env): Promise<Response> {
  const body = await read(request);
  if (body === "too_large") return problem(413, "too_large");
  if (body?.v !== 1 || (body.platform !== "ios" && body.platform !== "android")) return problem(400, "bad_request");
  const link = newLink(), token = newToken();
  await linkOf(env, link).create(link, token, body.platform as Platform);
  return json({ link, token }, 201);
}

async function sync(request: Request, env: Env, link: string, token: string): Promise<Response> {
  const body = await read(request);
  if (body === "too_large") return problem(413, "too_large");
  const checked = body && checkSync(body);
  if (!checked) return problem(400, "bad_request");
  const result = await linkOf(env, link).sync(token, checked);
  if ("problem" in result) return problem(result.problem === "unknown_link" ? 401 : result.problem === "too_large" ? 413 : 400, result.problem);
  return json({ ops: result.ops.map(({ seq, blob }) => ({ seq, blob: toBase64(new Uint8Array(blob)) })), connected: result.connected });
}

function blobOf(value: unknown, largest: number): ArrayBuffer | null {
  const bytes = typeof value === "string" && value.length <= largest ? fromBase64(value) : null;
  return bytes && bytes.length >= SMALLEST_BLOB ? bytes.buffer : null;
}

function checkSync(body: Record<string, unknown>): SyncBody | null {
  const { days = [], state, applied } = body;
  if (!Array.isArray(days) || days.length > MOST_DAYS) return null;
  // Somewhere it may already be tomorrow. A day further ahead means a wrong clock: refusing it makes the phone send it again.
  const last = addDays(utcDay(Date.now()), 1);
  const read: SyncBody = { days: [] };
  const seen = new Set<string>();
  for (const entry of days) {
    const { day, blob } = (entry ?? {}) as Record<string, unknown>;
    const bytes = blobOf(blob, LARGEST_DAY);
    if (!isDay(day) || day > last || seen.has(day) || !bytes) return null;
    seen.add(day);
    read.days.push({ day, blob: bytes });
  }
  if (state !== undefined && state !== null) {
    const bytes = blobOf(state, LARGEST_STATE);
    if (!bytes) return null;
    read.state = bytes;
  }
  if (applied !== undefined && applied !== null) {
    if (!Number.isSafeInteger(applied) || (applied as number) < 0) return null;
    read.applied = applied as number;
  }
  return read;
}

async function code(request: Request, env: Env, link: string, token: string): Promise<Response> {
  const body = await read(request);
  if (body === "too_large") return problem(413, "too_large");
  const key = body?.key;
  if (typeof key !== "string" || fromBase64(key)?.length !== 32) return problem(400, "bad_request");
  const phone = linkOf(env, link);
  if (!await phone.allows(token)) return problem(401, "unknown_link");
  if (await tooFast(env.CREATE_LIMITER, `code|${link}`)) return slowDown(60);
  const expires = Date.now() + CODE_WORKS_FOR;
  for (let tries = 0; tries < 5; tries += 1) {
    const code = newCode(), name = await codeName(env.CODE_SECRET, code), open = env.CODES.getByName(name);
    if (!await open.put({ link, blob: await sealForCode(env.CODE_SECRET, code, link, key), expires })) continue;
    const result = await phone.setCode(token, name);
    if ("problem" in result) {
      await open.drop();
      return problem(401, "unknown_link");
    }
    if (result.before) await env.CODES.getByName(result.before).drop();
    return json({ code, expires_at: `${new Date(expires).toISOString().slice(0, 19)}Z` });
  }
  return problem(503, "try_again", { "Retry-After": "5" });
}

async function status(env: Env, ctx: ExecutionContext, link: string, token: string): Promise<Response> {
  const phone = linkOf(env, link), result = await phone.status(token);
  if ("problem" in result) return problem(401, "unknown_link");
  let { connected } = result;
  // ChatGPT can sign out by itself. A new sign-in may take a minute to show in the list, so it gets five.
  if (connected !== undefined && Date.now() - connected > 5 * 60_000 && (await signIns(env).listUserGrants(link, { limit: 1 })).items.length === 0) {
    ctx.waitUntil(phone.disconnected(connected));
    connected = undefined;
  }
  return json({ connected: connected !== undefined, ...(result.used ? { last_used: `${new Date(result.used).toISOString().slice(0, 19)}Z` } : {}) });
}

async function remove(env: Env, link: string, token: string): Promise<Response> {
  // The copy goes first. From then on no token of this link works, even one the list below doesn't show yet.
  if (!await linkOf(env, link).remove(token)) return problem(401, "unknown_link");
  await revokeSignIns(env, link);
  return new Response(null, { status: 204, headers: { "Cache-Control": "no-store" } });
}

/** A JSON object of at most 2 MB. It stops reading as soon as there is more. */
async function read(request: Request): Promise<Record<string, unknown> | "too_large" | null> {
  if (Number(request.headers.get("Content-Length") ?? 0) > MOST_BYTES) return "too_large";
  const chunks: Uint8Array<ArrayBuffer>[] = [];
  let size = 0;
  for await (const chunk of request.body ?? []) {
    size += chunk.byteLength;
    if (size > MOST_BYTES) return "too_large";
    chunks.push(chunk);
  }
  try {
    const body: unknown = JSON.parse(await new Blob(chunks).text());
    return typeof body === "object" && body !== null && !Array.isArray(body) ? body as Record<string, unknown> : null;
  } catch {
    return null;
  }
}

