/**
 * Gemini through Vertex AI, for people the Gemini API can't serve.
 *
 * The Gemini API refuses calls that come from Hong Kong (400 FAILED_PRECONDITION, "User
 * location is not supported") and its terms leave Hong Kong out; Google points such apps to
 * Gemini on Google Cloud. A Worker calls Google from the data center the request arrived in,
 * so this covers people in Hong Kong and anyone whose network enters Cloudflare there.
 *
 * There is no Google key: the Worker signs a short statement with its own private key
 * (`VERTEX_SIGNING_KEY`), Google's token service checks it against the public half and returns
 * a pass that lasts an hour. That identity may only call models. Setup:
 * services/hosted-ai/README.md.
 */

const PROJECT_ID = "gen-lang-client-0739867291";
const PROJECT_NUMBER = "975278000582";
const TOKEN_AUDIENCE =
  `//iam.googleapis.com/projects/${PROJECT_NUMBER}/locations/global/workloadIdentityPools/fud-ai-server/providers/cloudflare`;
const TOKEN_ISSUER = "https://www.fud-ai.app/hosted-ai";
const TOKEN_SUBJECT = "fud-ai-hosted";
const TOKEN_URL = "https://sts.googleapis.com/v1/token";
const TOKEN_TIMEOUT_MS = 10_000;
const TOKEN_LIFETIME_S = 3_600;
/** A pass is renewed this long before it ends, so it never runs out during a request. */
const TOKEN_MARGIN_MS = 5 * 60_000;

/** The pass could not be had, so the model was never called. `detail` is safe to log. */
export class VertexTokenError extends Error {
  constructor(
    readonly status: number,
    detail: string
  ) {
    super(detail);
    this.name = "VertexTokenError";
  }
}

/** Whether Google would see this request as coming from Hong Kong. */
export function needsVertex(request: Request): boolean {
  const cf = (request as { cf?: { country?: unknown; colo?: unknown } }).cf;
  return cf?.country === "HK" || cf?.colo === "HKG";
}

export function vertexGenerateUrl(model: string): string {
  return `https://aiplatform.googleapis.com/v1/projects/${PROJECT_ID}/locations/global/publishers/google/models/${model}:generateContent`;
}

/** The voice model isn't on the global endpoint; Mumbai is the closest region to Hong Kong that has it. */
const LIVE_REGION = "asia-south1";
export const VERTEX_LIVE_URL =
  `https://${LIVE_REGION}-aiplatform.googleapis.com/ws/google.cloud.aiplatform.v1.LlmBidiService/BidiGenerateContent`;

export function vertexLiveModel(model: string): string {
  return `projects/${PROJECT_ID}/locations/${LIVE_REGION}/publishers/google/models/${model}`;
}

/** Vertex refuses contents without a role, which the Gemini API reads as the user's. */
export function vertexBody(body: Record<string, unknown>): Record<string, unknown> {
  const contents = body.contents as Array<Record<string, unknown>>;
  return { ...body, contents: contents.map((content) => ({ role: "user", ...content })) };
}

let cached: { signingKey: string; token: string; expiresAt: number } | null = null;

export async function vertexAccessToken(signingKey: string, fetchImpl: typeof fetch, now: number): Promise<string> {
  if (cached && cached.signingKey === signingKey && now < cached.expiresAt - TOKEN_MARGIN_MS) return cached.token;

  let statement: string;
  try {
    statement = await signStatement(signingKey, Math.floor(now / 1000));
  } catch {
    throw new VertexTokenError(503, "signing_key_unusable");
  }

  let response: Response;
  let payload: Record<string, unknown>;
  try {
    response = await fetchImpl(TOKEN_URL, {
      method: "POST",
      signal: AbortSignal.timeout(TOKEN_TIMEOUT_MS),
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        grantType: "urn:ietf:params:oauth:grant-type:token-exchange",
        audience: TOKEN_AUDIENCE,
        scope: "https://www.googleapis.com/auth/cloud-platform",
        requestedTokenType: "urn:ietf:params:oauth:token-type:access_token",
        subjectTokenType: "urn:ietf:params:oauth:token-type:jwt",
        subjectToken: statement,
      }),
    });
    payload = (await response.json()) as Record<string, unknown>;
  } catch {
    throw new VertexTokenError(503, "token_request_failed");
  }
  if (!response.ok || typeof payload.access_token !== "string") {
    throw new VertexTokenError(503, `token_refused status=${response.status}`);
  }

  const lifetime = typeof payload.expires_in === "number" ? payload.expires_in : 0;
  cached = { signingKey, token: payload.access_token, expiresAt: now + lifetime * 1000 };
  return cached.token;
}

async function signStatement(signingKey: string, nowSeconds: number): Promise<string> {
  const jwk = JSON.parse(signingKey) as JsonWebKey & { kid?: string };
  const algorithm = { name: "ECDSA", namedCurve: "P-256" };
  const key = await crypto.subtle.importKey("jwk", jwk, algorithm, false, ["sign"]);
  const text = new TextEncoder();
  const issuedAt = nowSeconds - 30;
  const unsigned = [
    { alg: "ES256", typ: "JWT", kid: jwk.kid },
    { iss: TOKEN_ISSUER, sub: TOKEN_SUBJECT, aud: TOKEN_AUDIENCE, iat: issuedAt, exp: issuedAt + TOKEN_LIFETIME_S },
  ]
    .map((part) => base64Url(text.encode(JSON.stringify(part))))
    .join(".");
  const signature = await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, key, text.encode(unsigned));
  return `${unsigned}.${base64Url(new Uint8Array(signature))}`;
}

function base64Url(bytes: Uint8Array): string {
  return btoa(String.fromCharCode(...bytes)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}
