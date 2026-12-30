/** Signing ChatGPT in: OAuth 2.1 by @cloudflare/workers-oauth-provider. */
import { env } from "cloudflare:workers";
import { OAuthError, OAuthProvider, getOAuthApi, type OAuthHelpers, type OAuthProviderOptions } from "@cloudflare/workers-oauth-provider";
import { authorizePage } from "./authorize";
import { withCopy } from "./chatgpt";
import { linkOf } from "./links";
import { log } from "./log";
import { serveMcp } from "./mcp";
import { SCOPES } from "./tools";

/** Kept only inside the grant and its tokens, encrypted so that only ChatGPT's token opens it. */
export interface SignIn { link: string; key: string }

globalThis.fetch = withCopy(globalThis.fetch.bind(globalThis));

const ORIGIN = new URL(env.ORIGIN).origin;
export const RESOURCE = `${ORIGIN}/mcp`;
/** As long as the server keeps a link whose phone is silent. */
const SIGNED_IN_FOR = 60 * 86_400;

const options: OAuthProviderOptions<Env> = {
  apiRoute: "/mcp",
  apiHandler: { fetch: serveMcp },
  defaultHandler: { fetch: authorizePage },
  authorizeEndpoint: "/authorize",
  tokenEndpoint: "/oauth/token",
  clientRegistrationEndpoint: "/oauth/register",
  clientIdMetadataDocumentEnabled: true,
  scopesSupported: SCOPES,
  // Both from the start: asking for the second one later would need another code from the phone.
  requiredScopes: SCOPES,
  resourceMetadata: { resource: RESOURCE, authorization_servers: [ORIGIN], bearer_methods_supported: ["header"], resource_name: "Fud AI" },
  accessTokenTTL: 3600,
  refreshTokenTTL: SIGNED_IN_FOR,
  refreshTokenIdleTTL: SIGNED_IN_FOR,
  // Throwing invalid_grant also deletes the grant.
  tokenExchangeCallback: async ({ props, env }) => {
    if (!await linkOf(env, (props as SignIn).link).exists()) throw new OAuthError("invalid_grant", { description: "This connection was turned off." });
  },
  onError: ({ code, status, internal }) => log({ event: "oauth_error", status, outcome: code, reason: `${internal.category}/${internal.reason}` }),
};

export const provider = new OAuthProvider<Env>(options);

/**
 * What a client can read about signing in. The library also offers client secrets and signatures. ChatGPT would sign,
 * and checking that needs another file from chatgpt.com at every renewal. PKCE and fixed addresses do without.
 */
export async function aboutSigningIn(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
  const answer = await provider.fetch(request, env, ctx);
  if (!answer.ok || request.method !== "GET") return answer;
  const { token_endpoint_auth_signing_alg_values_supported: _, ...about } = await answer.json<Record<string, unknown>>();
  const headers = new Headers(answer.headers);
  headers.delete("Content-Length");
  return Response.json({ ...about, token_endpoint_auth_methods_supported: ["none"] }, { headers });
}

/** The library's helpers outside a request it handles. */
export function signIns(env: Env): OAuthHelpers { return getOAuthApi(options, env); }

export async function revokeSignIns(env: Env, link: string): Promise<void> {
  const api = signIns(env);
  let cursor: string | undefined;
  do {
    const page = await api.listUserGrants(link, { cursor });
    await Promise.all(page.items.map(({ id }) => api.revokeGrant(id, link)));
    cursor = page.cursor;
  } while (cursor);
}
