/** `/authorize`: asks the person for the code from their phone and signs ChatGPT in. */
import { AuthorizationError, CimdFetchError, type AuthRequest, type OAuthHelpers } from "@cloudflare/workers-oauth-provider";
import { codeName, openWithCode, readCode, sameText } from "./crypto";
import { DEMO_LINK } from "./demo";
import { addressOf, tooFast } from "./limits";
import { linkOf } from "./links";
import { log } from "./log";
import { revokeSignIns, type SignIn } from "./oauth";
import { brokenPage, consentPage, type Trouble } from "./page";
import { languageFor } from "./texts";
import { READ, SCOPES } from "./tools";

type Bindings = Env & { OAUTH_PROVIDER: OAuthHelpers };
const LARGEST_FORM = 5_000;

export async function authorizePage(request: Request, bindings: Env): Promise<Response> {
  const env = bindings as Bindings, url = new URL(request.url);
  if (url.pathname !== "/authorize") return new Response("Not found\n", { status: 404 });
  if (request.method !== "GET" && request.method !== "POST") return new Response("Method not allowed\n", { status: 405, headers: { Allow: "GET, POST" } });
  const language = languageFor(request.headers.get("Accept-Language"));
  const address = await addressOf(request, env);
  if (await tooFast(env.ADDRESS_LIMITER, `page|${address}`)) return html(brokenPage(language, true), 429, { "Retry-After": "60" });

  let asked: AuthRequest;
  try {
    asked = await env.OAUTH_PROVIDER.parseAuthRequest(request.method === "GET" ? request : new Request(request.url, { headers: request.headers }));
    asked.scope = scopes(asked.scope);
    if (request.method === "GET") return await show(env, request, asked, language);
  } catch (error) {
    return refuse(error, language);
  }

  // A form on another site can't be used to try codes in somebody's name.
  if (!isOwnForm(request, url)) return html(brokenPage(language), 403);
  if (Number(request.headers.get("Content-Length") ?? LARGEST_FORM + 1) > LARGEST_FORM) return html(brokenPage(language), 413);
  const form = new URLSearchParams(await request.text());
  const field = (name: string) => form.get(name) ?? "";
  const handle = field("handle");
  const again = (trouble: Trouble, typed: { code?: string; user?: string } = {}) => show(env, request, asked, language, trouble, typed);
  try {
    if (field("choice") === "cancel") {
      const denied = await env.OAUTH_PROVIDER.denyConsent(request, handle);
      log({ event: "sign_in", outcome: "cancelled" });
      return new Response(null, { status: 303, headers: denied.headers });
    }
    const isReviewer = field("choice") === "reviewer";
    const typed = isReviewer ? { user: field("user").slice(0, 100) } : { code: field("code").slice(0, 20) };
    const code = isReviewer ? null : readCode(field("code"));
    if (!isReviewer && !code) return await again(typed.code?.trim() ? "wrong" : "empty", typed);

    const guesses = env.GUESSES.getByName(address);
    if (await tooFast(env.CREATE_LIMITER, `guess|${address}`) || await guesses.begin() > 0) {
      log({ event: "sign_in", outcome: "slowed" });
      return await again("slow", typed);
    }
    const signIn = isReviewer ? await reviewer(env, field("user"), field("password"), request.cf?.timezone as string | undefined) : await openCode(env, code!);
    if (!signIn) {
      log({ event: "sign_in", outcome: "wrong" });
      return await again(isReviewer ? "wrongLogin" : "wrong", typed);
    }
    await guesses.takeBack();
    // First the page, then the code: a page that is too old must not use the code up.
    let approved;
    try {
      approved = await env.OAUTH_PROVIDER.approveConsent(request, handle, { scope: asked.scope });
    } catch (error) {
      if (error instanceof AuthorizationError) return await again("late", typed);
      throw error;
    }
    if (!isReviewer && !await redeem(env, code!, signIn.link)) return await again("wrong", typed);
    // One phone, one ChatGPT. The library would only replace a sign-in of the very same client.
    if (!isReviewer) await revokeSignIns(env, signIn.link);
    const { redirectTo } = await env.OAUTH_PROVIDER.completeAuthorization({
      request: approved.request, userId: signIn.link, metadata: {}, scope: approved.request.scope, props: signIn,
      revokeExistingGrants: false,
    });
    if (!isReviewer) await linkOf(env, signIn.link).connected();
    log({ event: "sign_in", outcome: isReviewer ? "reviewer" : "connected" });
    approved.headers.set("Location", redirectTo);
    approved.headers.set("Referrer-Policy", "no-referrer");
    return new Response(null, { status: 303, headers: approved.headers });
  } catch (error) {
    if (error instanceof AuthorizationError) return await again("late");
    return refuse(error, language);
  }
}

/** Reading comes with everything. A client that names nothing gets both, as the page says. */
function scopes(asked: string[]): string[] {
  const known = SCOPES.filter((scope) => asked.includes(scope));
  return known.length === 0 ? [...SCOPES] : [READ, ...known.filter((scope) => scope !== READ)];
}

async function openCode(env: Env, code: string): Promise<SignIn | null> {
  const open = await env.CODES.getByName(await codeName(env.CODE_SECRET, code)).look();
  return open && { link: open.link, key: await openWithCode(env.CODE_SECRET, code, open.link, open.blob) };
}

/** Uses the code up. False when somebody else was faster, or the phone made a new one or turned the link off. */
async function redeem(env: Env, code: string, link: string): Promise<boolean> {
  const name = await codeName(env.CODE_SECRET, code);
  const taken = await env.CODES.getByName(name).take();
  return taken?.link === link && await linkOf(env, link).redeem(name);
}

async function reviewer(env: Env, user: string, password: string, zone?: string): Promise<SignIn | null> {
  if (!hasDemo(env)) return null;
  const [isUser, isPassword] = await Promise.all([sameText(user.trim(), env.DEMO_USER), sameText(password, env.DEMO_PASSWORD)]);
  if (!isUser || !isPassword) return null;
  await linkOf(env, DEMO_LINK).openDemo(DEMO_LINK, env.DEMO_KEY, zone);
  return { link: DEMO_LINK, key: env.DEMO_KEY };
}

const hasDemo = (env: Env) => Boolean(env.DEMO_USER && env.DEMO_PASSWORD && env.DEMO_KEY);

function isOwnForm(request: Request, url: URL): boolean {
  const site = request.headers.get("Sec-Fetch-Site");
  return request.headers.get("Origin") === url.origin && (site === null || site === "same-origin");
}

async function show(env: Bindings, request: Request, asked: AuthRequest, language: string, trouble?: Trouble, typed?: { code?: string; user?: string }): Promise<Response> {
  const details = await env.OAUTH_PROVIDER.describeConsent(asked);
  const { handle, headers } = await env.OAUTH_PROVIDER.beginConsent(asked);
  const url = new URL(request.url);
  headers.set("Content-Security-Policy", policy(redirectSources(details.redirectUri)));
  const body = consentPage({ language, details, scope: asked.scope, handle, action: url.pathname + url.search, hasDemo: hasDemo(env), trouble, typed });
  return html(body, trouble === "slow" ? 429 : trouble ? 400 : 200, headers);
}

/**
 * Chrome also checks form-action for the redirect that answers the form, and for the redirects after it, so the
 * client's address has to be in it. ChatGPT may pass the sign-in on between its own hosts.
 */
function redirectSources(redirect: string): string {
  const url = new URL(redirect);
  // A policy can't name an IPv6 address.
  if (url.hostname.startsWith("[")) return "http:";
  return /(^|\.)(chatgpt|openai)\.com$/.test(url.hostname) && url.protocol === "https:"
    ? "https://chatgpt.com https://*.chatgpt.com https://openai.com https://*.openai.com" : url.origin;
}

function policy(form = ""): string {
  return `default-src 'none'; style-src 'self'; font-src 'self'; img-src 'self'; base-uri 'none'; form-action 'self' ${form}; frame-ancestors 'none'`;
}

function html(body: string, status: number, more: HeadersInit = {}): Response {
  const headers = new Headers(more);
  if (!headers.has("Content-Security-Policy")) headers.set("Content-Security-Policy", policy());
  const fixed = {
    "Content-Type": "text/html; charset=utf-8", "Cache-Control": "no-store", "X-Frame-Options": "DENY", "X-Content-Type-Options": "nosniff",
    // Not "no-referrer": the browser would then send the form without its Origin.
    "Referrer-Policy": "same-origin", "Permissions-Policy": "camera=(), geolocation=(), microphone=()", Vary: "Accept-Language",
  };
  for (const [name, value] of Object.entries(fixed)) headers.set(name, value);
  return new Response(body, { status, headers });
}

/** Back to the client when its address is known to be its own, otherwise a page that says to start again. */
function refuse(error: unknown, language: string): Response {
  if (error instanceof AuthorizationError && error.redirectTo) {
    return new Response(null, { status: 303, headers: { Location: error.redirectTo, "Cache-Control": "no-store" } });
  }
  if (error instanceof AuthorizationError || error instanceof CimdFetchError) {
    log({ event: "sign_in", outcome: "refused", reason: error instanceof AuthorizationError ? error.code : `client_document/${error.reason}` });
    return html(brokenPage(language), 400);
  }
  throw error;
}
