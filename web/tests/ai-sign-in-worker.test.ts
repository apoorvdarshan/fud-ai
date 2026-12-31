import { expect, it } from "vitest";
import worker, { canonicalRedirect } from "../worker";

function assets() {
  const requests: Request[] = [];
  const env = {
    ASSETS: {
      fetch: async (request: Request) => {
        requests.push(request);
        return new Response("page", { headers: { "Cache-Control": "no-store, no-transform" } });
      },
    },
  } as unknown as Env;
  return { env, requests };
}

it("serves the return page for every provider without passing the code on", async () => {
  for (const provider of ["openrouter", "huggingface", "coros"]) {
    const { env, requests } = assets();
    const url = `https://www.fud-ai.app/ai-sign-in/${provider}?code=secret-code&state=s`;
    expect(canonicalRedirect(new Request(url))).toBeNull();
    const response = await worker.fetch(new Request(url, { headers: { Cookie: "a=b" } }), env);
    expect(response.status).toBe(200);
    expect(response.headers.get("Cache-Control")).toContain("no-store");
    expect(requests.map((request) => request.url)).toEqual(["https://www.fud-ai.app/ai-sign-in"]);
    expect([...requests[0]!.headers]).toEqual([]);
  }
});

it("only answers page loads", async () => {
  const { env, requests } = assets();
  const response = await worker.fetch(
    new Request("https://www.fud-ai.app/ai-sign-in/openrouter", { method: "POST", body: "code=x" }), env,
  );
  expect(response.status).toBe(405);
  expect(requests).toEqual([]);
});

it("leaves other providers and deeper paths to the static assets", async () => {
  for (const path of ["/ai-sign-in/other", "/ai-sign-in/openrouter/more"]) {
    const { env, requests } = assets();
    await worker.fetch(new Request(`https://www.fud-ai.app${path}`), env);
    expect(new URL(requests[0]!.url).pathname).toBe(path);
  }
});

it("reads the Hugging Face client file on the host it was asked on", () => {
  expect(canonicalRedirect(new Request("https://www.fud-ai.app/.well-known/oauth-cimd"))).toBeNull();
});
