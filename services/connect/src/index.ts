import { addressOf, tooFast } from "./limits";
import { log, logFailure } from "./log";
import { aboutSigningIn, provider } from "./oauth";
import { phoneRoute, servePhone } from "./phone";

export { Guesses, OneTimeCode } from "./codes";
export { Link } from "./link";

const GUIDE = "https://www.fud-ai.app/guides/connect-chatgpt";
/** The routes there are, so a log line never repeats an address somebody made up. */
const ROUTES = new Set(["/", "/authorize", "/mcp", "/oauth/token", "/oauth/register", "/.well-known/oauth-authorization-server", "/.well-known/oauth-protected-resource/mcp", "/.well-known/openai-apps-challenge"]);

export default {
  async fetch(request, env, ctx): Promise<Response> {
    const started = Date.now(), path = new URL(request.url).pathname;
    const route = path.startsWith("/v1/") ? phoneRoute(path) : ROUTES.has(path) ? path : "other";
    let response: Response;
    try {
      response = await serve(request, env, ctx, path);
    } catch (error) {
      logFailure(route, error);
      response = Response.json({ error: "server_error" }, { status: 500, headers: { "Cache-Control": "no-store" } });
    }
    log({ event: "request", route, method: METHODS.has(request.method) ? request.method : "other", status: response.status, ms: Date.now() - started });
    return secured(response, env);
  },
} satisfies ExportedHandler<Env>;

const METHODS = new Set(["GET", "HEAD", "POST", "PUT", "DELETE", "OPTIONS"]);

async function serve(request: Request, env: Env, ctx: ExecutionContext, path: string): Promise<Response> {
  if (path === "/") return Response.redirect(GUIDE, 302);
  if (path === "/.well-known/openai-apps-challenge") {
    return env.OPENAI_CHALLENGE ? new Response(env.OPENAI_CHALLENGE, { headers: { "Content-Type": "text/plain; charset=utf-8", "Cache-Control": "no-store" } }) : new Response("Not found\n", { status: 404 });
  }
  // Without its secret nothing here is safe, so nothing works.
  if (!env.CODE_SECRET || env.CODE_SECRET.length < 32) {
    log({ event: "not_configured" });
    return Response.json({ error: "not_ready" }, { status: 503, headers: { "Retry-After": "600" } });
  }
  if (path.startsWith("/v1/")) return servePhone(request, env, ctx, await addressOf(request, env));
  if (path === "/oauth/register" && await tooFast(env.CREATE_LIMITER, `register|${await addressOf(request, env)}`)) {
    return Response.json({ error: "too_many_requests" }, { status: 429, headers: { "Retry-After": "60" } });
  }
  if (path === "/.well-known/oauth-authorization-server") return aboutSigningIn(request, env, ctx);
  return provider.fetch(request, env, ctx);
}

function secured(response: Response, env: Env): Response {
  const headers = new Headers(response.headers);
  headers.set("X-Content-Type-Options", "nosniff");
  if (env.ORIGIN.startsWith("https:")) headers.set("Strict-Transport-Security", "max-age=31536000");
  return new Response(response.body, { status: response.status, statusText: response.statusText, headers });
}
