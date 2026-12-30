/** The MCP server for ChatGPT: stateless Streamable HTTP, both the 2026-07-28 protocol and the older ones. */
import { Server, createMcpHandler } from "@modelcontextprotocol/server";
import { tooFast } from "./limits";
import type { CallResult, Tool } from "./link";
import { linkOf } from "./links";
import { DEMO_LINK } from "./demo";
import { log, logFailure } from "./log";
import type { SignIn } from "./oauth";
import { SCOPE_OF, TOOLS } from "./tools";

const LARGEST_CALL = 200_000;
const INSTRUCTIONS = "The person's Fud AI food diary: what they logged in the last 90 days, water, and calorie, nutrient and water goals. "
  + "It has no weight, body, workout or fasting data. Days follow the person's own time zone. Numbers for foods you log are estimates unless they come from a label.";

interface Caller { signIn: SignIn; scope: readonly string[]; env: Env; metadata: string }

const origin = (env: Env) => new URL(env.ORIGIN).origin;
const quoted = (parts: Record<string, string>) => `Bearer ${Object.entries(parts).map(([key, value]) => `${key}="${value}"`).join(", ")}`;

export async function serveMcp(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
  const signIn = ctx.props as unknown as SignIn;
  const auth = (ctx as unknown as { auth: { scope: string[] } }).auth;
  const metadata = `${origin(env)}/.well-known/oauth-protected-resource/mcp`;
  // Only a page in a browser sends an Origin, and no page has business here.
  const from = request.headers.get("Origin");
  if (from !== null && from !== origin(env) && from !== "https://chatgpt.com") return Response.json({ error: "forbidden_origin" }, { status: 403 });

  const gone = signIn.link === DEMO_LINK ? env.DEMO_KEY !== signIn.key : !await linkOf(env, signIn.link).exists();
  if (gone) return signedOut(metadata);
  if (await tooFast(env.LINK_LIMITER, `mcp|${signIn.link}`)) {
    return Response.json({ error: "too_many_requests" }, { status: 429, headers: { "Retry-After": "60" } });
  }
  const caller: Caller = { signIn, scope: auth.scope, env, metadata };
  const handler = createMcpHandler(() => serverFor(caller), {
    responseMode: "json", maxRequestBodySize: LARGEST_CALL, maxSubscriptions: 1, onerror: () => log({ event: "mcp_error" }), logger: { debug: () => {}, warn: () => {} },
  });
  return handler.fetch(request);
}

function signedOut(metadata: string): Response {
  const description = "Fud AI was disconnected on the phone. Connect it again.";
  return Response.json({ error: "invalid_token", error_description: description }, {
    status: 401,
    headers: { "Cache-Control": "no-store", "WWW-Authenticate": quoted({ realm: "OAuth", error: "invalid_token", error_description: description, resource_metadata: metadata }) },
  });
}

function serverFor(caller: Caller): Server {
  const server = new Server({ name: "fud-ai", title: "Fud AI", version: "1.0.0", websiteUrl: "https://www.fud-ai.app" }, {
    capabilities: { tools: {} }, instructions: INSTRUCTIONS,
    // The tools are the same for everybody and only change with a new version of this server.
    cacheHints: { "tools/list": { ttlMs: 3_600_000, cacheScope: "public" }, "server/discover": { ttlMs: 3_600_000, cacheScope: "public" } },
  });
  server.setRequestHandler("tools/list", () => ({ tools: TOOLS as never }));
  server.setRequestHandler("tools/call", async ({ params }) => call(caller, params.name, params.arguments ?? {}) as never);
  return server;
}

const text = (value: string) => [{ type: "text", text: value }];
const failed = (value: string, meta?: Record<string, unknown>) => ({ content: text(value), isError: true, ...(meta ? { _meta: meta } : {}) });

async function call({ signIn, scope, env, metadata }: Caller, name: string, args: unknown) {
  const needed = SCOPE_OF.get(name);
  if (!needed) return failed("There is no tool with that name.");
  const started = Date.now();
  const done = (outcome: string) => log({ event: "tool", tool: name, outcome, ms: Date.now() - started });
  if (!scope.includes(needed)) {
    done("scope");
    const description = "Fud AI needs permission for this.";
    return failed(description, { "mcp/www_authenticate": [quoted({ resource_metadata: metadata, error: "insufficient_scope", error_description: description, scope: needed })] });
  }
  let result: CallResult;
  try {
    result = await (linkOf(env, signIn.link).call(signIn.key, name as Tool, args) as unknown as Promise<CallResult>);
  } catch (error) {
    logFailure(`tool/${name}`, error);
    return failed("Something went wrong on Fud AI's server. Try again in a moment.");
  }
  if ("gone" in result) {
    done("gone");
    const description = "Fud AI was disconnected on the phone. Connect it again.";
    return failed(description, { "mcp/www_authenticate": [quoted({ resource_metadata: metadata, error: "invalid_token", error_description: description })] });
  }
  if ("refused" in result) {
    done("refused");
    return failed(result.refused);
  }
  done("ok");
  return { content: text(result.text), structuredContent: result.data };
}
