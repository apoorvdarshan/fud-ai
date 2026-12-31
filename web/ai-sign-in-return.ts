/**
 * Where OpenRouter, Hugging Face and COROS send people back after they sign in for the app
 * (their own accounts, see docs/ai-sign-in.md and shared/coros). Every path shows ai-sign-in.html, whose
 * script opens `fudai://ai-sign-in/<provider>`; `_headers` sets its headers.
 */
const RETURN_PATH = /^\/ai-sign-in\/(?:openrouter|huggingface|coros)$/;

export function isAISignInReturn(pathname: string): boolean {
  return RETURN_PATH.test(pathname);
}

export function handleAISignInReturn(request: Request, env: Pick<Env, "ASSETS">): Promise<Response> {
  if (request.method !== "GET" && request.method !== "HEAD") {
    return Promise.resolve(new Response(null, { status: 405, headers: { Allow: "GET, HEAD" } }));
  }
  // Without the query: the one-time code is for the script on the page only.
  return env.ASSETS.fetch(new Request(new URL("/ai-sign-in", request.url), { method: request.method }));
}
