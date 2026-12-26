import { beforeAll, describe, expect, it } from "vitest";
import { GEMINI_LIVE_URL } from "../hosted-ai-api";
import { VERTEX_LIVE_URL } from "../hosted-ai-vertex";
import { BASE, USER_ID, call, captureLogs, createHarness, settle, type Harness } from "./hosted-ai-harness";

const TOKEN_URL = "https://sts.googleapis.com/v1/token";
const VERTEX = "https://aiplatform.googleapis.com/";
const GEMINI = "https://generativelanguage.googleapis.com/";

let publicKey: CryptoKey;
/** A new key per test, so no test sees a pass another one fetched. */
async function signingKey(): Promise<string> {
  const pair = (await crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, ["sign", "verify"])) as CryptoKeyPair;
  publicKey = pair.publicKey;
  return JSON.stringify({ ...((await crypto.subtle.exportKey("jwk", pair.privateKey)) as object), kid: "test" });
}

function from(cf: { country: string; colo: string } | undefined, path: string, body: unknown): Request {
  const request = new Request(`${BASE}${path}`, {
    method: "POST",
    headers: { "X-Fud-User-Id": USER_ID, "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
  if (cf) Object.defineProperty(request, "cf", { value: cf });
  return request;
}

const HONG_KONG = { country: "HK", colo: "HKG" };

interface Google {
  token?: { status: number; body: unknown };
  vertex?: { status: number; body: unknown };
}

async function harnessWith(google: Google = {}): Promise<Harness> {
  const harness = createHarness();
  harness.env = { ...harness.env, VERTEX_SIGNING_KEY: await signingKey() };
  const inner = harness.deps.fetch!;
  harness.deps.fetch = async (input, init) => {
    const url = String(input);
    if (url === VERTEX_LIVE_URL) {
      harness.calls.push({ url, init });
      return inner(GEMINI_LIVE_URL);
    }
    const reply = url === TOKEN_URL
      ? google.token ?? { status: 200, body: { access_token: "pass-1", expires_in: 3600 } }
      : url.startsWith(VERTEX)
        ? google.vertex ?? { status: 200, body: { candidates: [{ content: { parts: [{ text: "from vertex" }] } }] } }
        : null;
    if (!reply) return inner(input, init);
    harness.calls.push({ url, init });
    return new Response(JSON.stringify(reply.body), { status: reply.status });
  };
  return harness;
}

const to = (harness: Harness, prefix: string) => harness.calls.filter((c) => c.url.startsWith(prefix));
const decode = (part: string) => JSON.parse(Buffer.from(part, "base64url").toString()) as Record<string, unknown>;

describe("hosted AI in Hong Kong", () => {
  let harness: Harness;
  beforeAll(async () => {
    harness = await harnessWith();
  });

  it("sends a photo scan to Vertex AI with a signed, one-hour pass", async () => {
    const response = await call(harness, from(HONG_KONG, "/generate", { prompt: "what is this", images: ["abcd"] }));
    expect(response.status).toBe(200);
    expect(await response.json()).toEqual({ text: "from vertex" });
    expect(to(harness, GEMINI)).toHaveLength(0);

    const [exchange] = to(harness, TOKEN_URL);
    const statement = (JSON.parse(exchange.init!.body as string) as { subjectToken: string }).subjectToken;
    const [head, claims, signature] = statement.split(".");
    expect(decode(head)).toMatchObject({ alg: "ES256", kid: "test" });
    expect(decode(claims)).toMatchObject({ sub: "fud-ai-hosted" });
    expect((decode(claims).exp as number) - (decode(claims).iat as number)).toBe(3600);
    expect(
      await crypto.subtle.verify(
        { name: "ECDSA", hash: "SHA-256" },
        publicKey,
        Buffer.from(signature, "base64url"),
        new TextEncoder().encode(`${head}.${claims}`)
      )
    ).toBe(true);

    const [scan] = to(harness, VERTEX);
    expect(scan.url).toContain("/models/gemini-3.5-flash-lite:generateContent");
    const headers = scan.init!.headers as Record<string, string>;
    expect(headers.Authorization).toBe("Bearer pass-1");
    expect(headers["X-goog-api-key"]).toBeUndefined();
    const body = JSON.parse(scan.init!.body as string) as { contents: Array<{ role: string; parts: unknown[] }> };
    expect(body.contents[0].role).toBe("user");
    expect(body.contents[0].parts).toHaveLength(2);
  });

  it("uses the same pass for Coach and keeps the roles Coach sent", async () => {
    const contents = [
      { role: "user", parts: [{ text: "hi" }] },
      { role: "model", parts: [{ text: "hello" }] },
      { role: "user", parts: [{ text: "what did I eat" }] },
    ];
    const response = await call(harness, from(HONG_KONG, "/gemini", { requestBody: { contents } }));
    expect(response.status).toBe(200);
    expect(to(harness, TOKEN_URL)).toHaveLength(1);
    const sent = JSON.parse(to(harness, VERTEX).at(-1)!.init!.body as string) as { contents: unknown };
    expect(sent.contents).toEqual(contents);
  });
});

describe("who goes to Vertex AI", () => {
  it.each([
    ["someone abroad routed through Hong Kong", { country: "ID", colo: "HKG" }, true],
    ["someone from Hong Kong on another data center", { country: "HK", colo: "SIN" }, true],
    ["everyone else", { country: "ID", colo: "SIN" }, false],
    ["a request without a location", undefined, false],
  ])("%s", async (_who, cf, vertex) => {
    const harness = await harnessWith();
    expect((await call(harness, from(cf, "/generate", { prompt: "eggs" }))).status).toBe(200);
    expect(to(harness, VERTEX)).toHaveLength(vertex ? 1 : 0);
    expect(to(harness, GEMINI)).toHaveLength(vertex ? 0 : 1);
  });

  it("stays on the Gemini API while the signing key is missing", async () => {
    const harness = await harnessWith();
    harness.env = { ...harness.env, VERTEX_SIGNING_KEY: "" };
    expect((await call(harness, from(HONG_KONG, "/generate", { prompt: "eggs" }))).status).toBe(200);
    expect(to(harness, GEMINI)).toHaveLength(1);
  });
});

describe("Vertex AI failures", () => {
  it.each([
    ["the pass is refused", { token: { status: 400, body: { error: "invalid_grant", error_description: "secret detail" } } }, 503],
    ["the model refuses", { vertex: { status: 403, body: { error: { status: "PERMISSION_DENIED", code: 403, message: "secret detail" } } } }, 502],
    ["Google is busy", { vertex: { status: 429, body: { error: { status: "RESOURCE_EXHAUSTED", code: 429 } } } }, 503],
  ])("gives the scan back when %s, and logs no provider text", async (_why, google, status) => {
    const harness = await harnessWith(google);
    const logs = captureLogs();
    const response = await call(harness, from(HONG_KONG, "/generate", { prompt: "eggs" }));
    logs.restore();
    expect(response.status).toBe(status);
    expect(harness.store.only().daily_used).toBe(0);
    const joined = logs.lines.join("\n");
    expect(joined).toContain('"provider":"vertex"');
    expect(joined).not.toContain("secret detail");
  });

  it("gives the scan back when the signing key can't be read", async () => {
    const harness = await harnessWith();
    harness.env = { ...harness.env, VERTEX_SIGNING_KEY: "not a key" };
    const logs = captureLogs();
    const response = await call(harness, from(HONG_KONG, "/generate", { prompt: "eggs" }));
    logs.restore();
    expect(response.status).toBe(503);
    expect(harness.store.only().daily_used).toBe(0);
    expect(logs.lines.join("\n")).toContain("signing_key_unusable");
  });
});

describe("the voice assistant in Hong Kong", () => {
  const voice = (cf: { country: string; colo: string }): Request => {
    const request = new Request(`${BASE}/live`, { headers: { Upgrade: "websocket", "X-Fud-User-Id": USER_ID } });
    Object.defineProperty(request, "cf", { value: cf });
    return request;
  };

  it("talks to Vertex AI with the pass and the full model name, and picks up again after a drop", async () => {
    const harness = await harnessWith();
    expect((await call(harness, voice(HONG_KONG))).status).toBe(101);
    const [opened] = to(harness, VERTEX_LIVE_URL);
    const headers = opened.init!.headers as Record<string, string>;
    expect(headers).toEqual({ Upgrade: "websocket", Authorization: "Bearer pass-1" });

    const [app, google] = [harness.appSockets.at(-1)!, harness.upstreamSockets.at(-1)!];
    app.receiveJson({ setup: {} });
    const model = "projects/gen-lang-client-0739867291/locations/asia-south1/publishers/google/models/gemini-3.8-live";
    expect(google.sentJson()[0]).toEqual({ setup: { model } });
    google.receiveJson({ setupComplete: {} });
    await settle();
    google.receiveJson({ sessionResumptionUpdate: { newHandle: "h1", resumable: true } });
    await settle();
    const update = app.sentJson().find((m) => "sessionResumptionUpdate" in (m as object)) as { sessionResumptionUpdate: { newHandle: string } };

    await call(harness, voice(HONG_KONG));
    harness.appSockets.at(-1)!.receiveJson({ setup: { sessionResumption: { handle: update.sessionResumptionUpdate.newHandle } } });
    await settle();
    expect(harness.upstreamSockets.at(-1)!.sentJson()[0]).toEqual({ setup: { model, sessionResumption: { handle: "h1" } } });
  });

  it("stays on the Gemini API everywhere else", async () => {
    const harness = await harnessWith();
    expect((await call(harness, voice({ country: "IN", colo: "BOM" }))).status).toBe(101);
    expect(to(harness, VERTEX_LIVE_URL)).toHaveLength(0);
    expect(to(harness, TOKEN_URL)).toHaveLength(0);
  });

  it("answers voice_unavailable without charging when the pass is refused", async () => {
    const harness = await harnessWith({ token: { status: 400, body: { error_description: "secret detail" } } });
    const logs = captureLogs();
    const response = await call(harness, voice(HONG_KONG));
    logs.restore();
    expect(response.status).toBe(503);
    expect(await response.json()).toEqual({ error: "voice_unavailable" });
    expect(harness.store.only().voice_seconds_used).toBe(0);
    expect(logs.lines.join("\n")).not.toContain("secret detail");
  });
});
